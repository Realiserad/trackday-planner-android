package org.stormhub.trackdayplanner.plan

import org.stormhub.trackdayplanner.weather.PrecipitationForecast
import org.stormhub.trackdayplanner.weather.Weather
import java.time.Duration
import java.time.Instant
import kotlin.math.max
import kotlin.math.min

/**
 * How fast a wet track dries on a motorcycle trackday: a simplified Penman evaporation model for asphalt.
 * The drying time in minutes is the effective water depth (mm) divided by the evaporation rate (mm/h), times 60.
 */
object TrackDrying {
    /** Water film the asphalt holds before runoff equals rainfall, in mm. */
    const val FILM_MM = 2.0

    /** Share of the rain above [FILM_MM] that stays as puddles in flat braking zones and dips. */
    private const val PUDDLE_SHARE = 0.05
    private const val SUN_FACTOR = 1.8
    private const val OVERCAST_FACTOR = 0.7
    private const val BIKES_FACTOR = 1.15
    private const val EMPTY_TRACK_FACTOR = 1.0

    /** At or above this relative humidity the air is close to saturated and drying takes 1.5 times as long. */
    const val HUMID_PERCENT = 85.0
    private const val HUMID_SLOWDOWN = 1.5

    /** Water left on a dry track after [rainMm] of rain: D_eff = min(R, 2.0) + max(0, (R − 2.0) × 0.05). */
    fun effectiveDepth(rainMm: Double): Double = addRain(0.0, rainMm)

    /** Water on a track that holds [waterMm] after [rainMm] more rain. */
    fun addRain(waterMm: Double, rainMm: Double): Double {
        val held = min(rainMm, max(0.0, FILM_MM - waterMm))
        return waterMm + held + (rainMm - held) * PUDDLE_SHARE
    }

    /**
     * Evaporation in mm/h: (0.015 × T + 0.08) × (1 + 0.12 × wind) × sun × traffic, with the temperature in °C
     * (at least 0) and the wind in km/h.
     */
    fun evaporationMmPerHour(weather: Weather, bikesOnTrack: Boolean): Double {
        val rate = (0.015 * max(weather.celsius, 0.0) + 0.08) *
            (1 + 0.12 * weather.windKmh) *
            (if (weather.sunny) SUN_FACTOR else OVERCAST_FACTOR) *
            (if (bikesOnTrack) BIKES_FACTOR else EMPTY_TRACK_FACTOR)
        return if (weather.humidityPercent >= HUMID_PERCENT) rate / HUMID_SLOWDOWN else rate
    }

    /** Minutes for [waterMm] of water to dry in [weather]. */
    fun dryingMinutes(waterMm: Double, weather: Weather, bikesOnTrack: Boolean): Double =
        waterMm / evaporationMmPerHour(weather, bikesOnTrack) * 60
}

/**
 * Water on the track over time, simulated in 5-minute steps through the forecast. The track is assumed dry
 * where the forecast starts. Rain at or above the threshold wets the track; otherwise the water evaporates.
 */
class TrackWater private constructor(private val start: Instant, private val levels: DoubleArray) {
    /** Water on the track at [t] in mm, or null after the end of the forecast. */
    fun at(t: Instant): Double? = levels.getOrNull(index(t))

    /** The first time at or after [t] when the track is dry, or null if it stays wet to the end of the forecast. */
    fun dryFrom(t: Instant): Instant? {
        for (i in index(t) until levels.size) {
            if (levels[i] <= 0.0) return start.plus(STEP.multipliedBy(i.toLong()))
        }
        return null
    }

    private fun index(t: Instant): Int =
        max(0L, Math.floorDiv(Duration.between(start, t).seconds, STEP.seconds)).toInt()

    companion object {
        private val STEP: Duration = Duration.ofMinutes(5)
        private const val STEP_HOURS = 5 / 60.0

        /** How long before [align] to start the simulation, if the forecast reaches that far back. */
        private val LOOKBACK: Duration = Duration.ofHours(48)

        /** How long after [until] to keep simulating, to find when the track dries. */
        private val LOOKAHEAD: Duration = Duration.ofHours(24)

        /**
         * Simulates the water on the track up to [until] and a while after. [align] is put on a step so that
         * the water is exact there, e.g. at the first session. [bikesOnTrack] tells when bikes are circulating.
         */
        fun simulate(
            forecast: PrecipitationForecast,
            thresholdMmPerHour: Double,
            align: Instant,
            until: Instant,
            bikesOnTrack: (Instant) -> Boolean,
        ): TrackWater {
            val coveredFrom = forecast.coveredFrom ?: return TrackWater(align, DoubleArray(0))
            val stepsBack = min(
                LOOKBACK.seconds / STEP.seconds,
                Math.floorDiv(Duration.between(coveredFrom, align).seconds, STEP.seconds),
            )
            val start = align.minus(STEP.multipliedBy(stepsBack))
            val end = until.plus(LOOKAHEAD)
            val levels = mutableListOf(0.0)
            var water = 0.0
            var weather: Weather? = null
            var t = start
            while (t.isBefore(end)) {
                val rate = forecast.rateAt(t) ?: break
                weather = forecast.weatherAt(t) ?: weather ?: forecast.weather.firstOrNull()
                water = when {
                    rate >= thresholdMmPerHour -> TrackDrying.addRain(water, rate * STEP_HOURS)
                    weather != null ->
                        max(0.0, water - TrackDrying.evaporationMmPerHour(weather, bikesOnTrack(t)) * STEP_HOURS)
                    else -> water
                }
                levels += water
                t = t.plus(STEP)
            }
            return TrackWater(start, levels.toDoubleArray())
        }
    }
}
