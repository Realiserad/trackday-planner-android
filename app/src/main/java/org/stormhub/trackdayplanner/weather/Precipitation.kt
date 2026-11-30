package org.stormhub.trackdayplanner.weather

import org.json.JSONObject
import java.time.Duration
import java.time.Instant

data class PrecipInterval(val start: Instant, val end: Instant, val mmPerHour: Double) {
    fun contains(t: Instant) = !t.isBefore(start) && t.isBefore(end)
}

/**
 * The weather at a forecast time. [sunny] is for the period starting then: one hour, or six hours further
 * ahead where the forecast has 6-hour steps.
 */
data class Weather(
    val time: Instant,
    val celsius: Double,
    val windMetresPerSecond: Double = 0.0,
    val humidityPercent: Double = 0.0,
    val sunny: Boolean = false,
) {
    val windKmh: Double get() = windMetresPerSecond * 3.6
}

/**
 * Precipitation from MET Norway (yr.no). [nowcast] is radar-based with 5-minute steps for the next
 * couple of hours (Nordic countries only); [forecast] covers the following days, hourly at first and
 * then in 6-hour steps. Where the nowcast has data it takes priority. [weather] is the rest of the
 * forecast (temperature, wind, humidity and sun), sorted by time.
 */
class PrecipitationForecast(
    val nowcast: List<PrecipInterval>,
    val forecast: List<PrecipInterval>,
    val weather: List<Weather> = emptyList(),
) {
    /**
     * The weather at [t], or null outside the forecast. Temperature, wind and humidity are interpolated between
     * forecast times; sun is taken from the period [t] is in.
     */
    fun weatherAt(t: Instant): Weather? {
        val after = weather.indexOfFirst { !it.time.isBefore(t) }
        if (after == -1) return null
        val b = weather[after]
        if (b.time == t) return b
        if (after == 0) return null
        val a = weather[after - 1]
        val fraction = Duration.between(a.time, t).seconds.toDouble() / Duration.between(a.time, b.time).seconds
        fun mix(x: Double, y: Double) = x + (y - x) * fraction
        return Weather(
            time = t,
            celsius = mix(a.celsius, b.celsius),
            windMetresPerSecond = mix(a.windMetresPerSecond, b.windMetresPerSecond),
            humidityPercent = mix(a.humidityPercent, b.humidityPercent),
            sunny = a.sunny,
        )
    }

    /** The rain at [t] in mm/h, or null if the forecast doesn't cover it. */
    fun rateAt(t: Instant): Double? =
        (nowcast.firstOrNull { it.contains(t) } ?: forecast.firstOrNull { it.contains(t) })?.mmPerHour

    /** The heaviest rain in [from, to), or null if the forecast doesn't cover any of it. */
    fun maxRate(from: Instant, to: Instant): Double? {
        var max: Double? = null
        var t = from
        while (t.isBefore(to)) {
            val rate = rateAt(t)
            if (rate != null) max = maxOf(max ?: rate, rate)
            t = t.plus(STEP)
        }
        return max
    }

    val coveredFrom: Instant? get() = (nowcast + forecast).minOfOrNull { it.start }

    val coveredUntil: Instant? get() = (nowcast + forecast).maxOfOrNull { it.end }

    companion object {
        private val STEP: Duration = Duration.ofMinutes(5)
    }
}

object MetParser {
    /** Parses locationforecast/2.0/compact. */
    fun parseLocationforecast(json: String): List<PrecipInterval> {
        val series = JSONObject(json).getJSONObject("properties").getJSONArray("timeseries")
        val result = mutableListOf<PrecipInterval>()
        for (i in 0 until series.length()) {
            val entry = series.getJSONObject(i)
            val time = Instant.parse(entry.getString("time"))
            val data = entry.getJSONObject("data")
            val oneHour = data.optJSONObject("next_1_hours")?.optJSONObject("details")
            val sixHours = data.optJSONObject("next_6_hours")?.optJSONObject("details")
            when {
                oneHour?.has("precipitation_amount") == true ->
                    result += PrecipInterval(time, time.plus(Duration.ofHours(1)), oneHour.getDouble("precipitation_amount"))
                sixHours?.has("precipitation_amount") == true -> {
                    // Skip 6-hour steps that overlap the hourly part.
                    if (result.isEmpty() || !time.isBefore(result.last().end)) {
                        result += PrecipInterval(time, time.plus(Duration.ofHours(6)), sixHours.getDouble("precipitation_amount") / 6)
                    }
                }
            }
        }
        return result
    }

    /**
     * Parses temperature, wind, humidity and sun from locationforecast/2.0/compact. It counts as sunny when the
     * weather symbol is clear sky or fair weather in daylight.
     */
    fun parseWeather(json: String): List<Weather> {
        val series = JSONObject(json).getJSONObject("properties").getJSONArray("timeseries")
        val result = mutableListOf<Weather>()
        for (i in 0 until series.length()) {
            val entry = series.getJSONObject(i)
            val data = entry.getJSONObject("data")
            val details = data.optJSONObject("instant")?.optJSONObject("details")
            if (details == null || !details.has("air_temperature")) continue
            val symbol = (data.optJSONObject("next_1_hours") ?: data.optJSONObject("next_6_hours"))
                ?.optJSONObject("summary")?.optString("symbol_code")
            result += Weather(
                time = Instant.parse(entry.getString("time")),
                celsius = details.getDouble("air_temperature"),
                windMetresPerSecond = details.optDouble("wind_speed", 0.0),
                humidityPercent = details.optDouble("relative_humidity", 0.0),
                sunny = symbol in SUNNY_SYMBOLS,
            )
        }
        return result.sortedBy { it.time }
    }

    private val SUNNY_SYMBOLS = setOf("clearsky_day", "fair_day")

    /** Parses nowcast/2.0/complete. Returns nothing when there's no radar coverage. */
    fun parseNowcast(json: String): List<PrecipInterval> {
        val properties = JSONObject(json).getJSONObject("properties")
        val coverage = properties.optJSONObject("meta")?.optString("radar_coverage")
        if (coverage != null && coverage != "ok") return emptyList()
        val series = properties.getJSONArray("timeseries")
        val times = List(series.length()) { Instant.parse(series.getJSONObject(it).getString("time")) }
        val result = mutableListOf<PrecipInterval>()
        for (i in 0 until series.length()) {
            val details = series.getJSONObject(i).getJSONObject("data").optJSONObject("instant")?.optJSONObject("details")
            if (details == null || !details.has("precipitation_rate")) continue
            val end = times.getOrNull(i + 1) ?: times[i].plus(Duration.ofMinutes(5))
            result += PrecipInterval(times[i], end, details.getDouble("precipitation_rate"))
        }
        return result
    }
}
