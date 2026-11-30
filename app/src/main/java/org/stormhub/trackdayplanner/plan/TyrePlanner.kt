package org.stormhub.trackdayplanner.plan

import org.stormhub.trackdayplanner.model.Trackday
import org.stormhub.trackdayplanner.model.WetRule
import org.stormhub.trackdayplanner.schedule.LunchBreak
import org.stormhub.trackdayplanner.schedule.Scheduler
import org.stormhub.trackdayplanner.schedule.Session
import org.stormhub.trackdayplanner.schedule.Slot
import org.stormhub.trackdayplanner.weather.PrecipitationForecast
import org.stormhub.trackdayplanner.weather.Weather
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.roundToInt

enum class Tyre { RAIN, SLICK, UNKNOWN }

data class PlanRow(
    val slot: Slot,
    /** Null for lunch. */
    val tyre: Tyre?,
    /** Heaviest rain during the session, in mm/h. */
    val maxRate: Double?,
    /** Weather at the start of the session, if forecast. */
    val weather: Weather? = null,
    /** Minutes a soaked track takes to dry in the weather at the start of the session, with bikes on track. */
    val dryingMinutes: Int? = null,
    /** Water on the track at the start of the session, in mm. */
    val waterMm: Double? = null,
    /** When the track is dry again, if it's wet at the start of the session and dries within the forecast. */
    val dryAt: Instant? = null,
)

object TyrePlanner {
    /**
     * A session needs rain tyres if it rains at least the threshold during the session, or if the track is still
     * wet from earlier rain when the session starts (see [TrackDrying]).
     */
    fun plan(
        td: Trackday,
        group: String,
        forecast: PrecipitationForecast?,
        rule: WetRule,
        zone: ZoneId,
    ): List<PlanRow> {
        fun instant(time: LocalTime) = td.date.atTime(time).atZone(zone).toInstant()
        val onTrack = Scheduler.fullDay(td).filterIsInstance<Session>().map { instant(it.start) to instant(it.end) }
        fun bikesOnTrack(t: Instant) = onTrack.any { (start, end) -> !t.isBefore(start) && t.isBefore(end) }
        val water = forecast?.let {
            TrackWater.simulate(it, rule.thresholdMmPerHour, onTrack.first().first, onTrack.last().second, ::bikesOnTrack)
        }
        return Scheduler.forGroup(td, group).map { slot ->
            when (slot) {
                is LunchBreak -> PlanRow(slot, null, null)
                is Session -> {
                    val start = instant(slot.start)
                    val rate = forecast?.maxRate(start, instant(slot.end))
                    val weather = forecast?.weatherAt(start)
                    val waterMm = if (rate == null) null else water?.at(start)
                    val tyre = when {
                        rate == null -> Tyre.UNKNOWN
                        rate >= rule.thresholdMmPerHour -> Tyre.RAIN
                        waterMm != null && waterMm > 0.0 -> Tyre.RAIN
                        else -> Tyre.SLICK
                    }
                    PlanRow(
                        slot = slot,
                        tyre = tyre,
                        maxRate = rate,
                        weather = weather,
                        dryingMinutes = weather?.let { TrackDrying.dryingMinutes(TrackDrying.FILM_MM, it, true).roundToInt() },
                        waterMm = waterMm,
                        dryAt = if (waterMm != null && waterMm > 0.0) water?.dryFrom(start) else null,
                    )
                }
            }
        }
    }
}
