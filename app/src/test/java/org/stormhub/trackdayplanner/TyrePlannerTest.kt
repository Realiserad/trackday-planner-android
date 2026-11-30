package org.stormhub.trackdayplanner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.stormhub.trackdayplanner.model.WetRule
import org.stormhub.trackdayplanner.plan.TrackDrying
import org.stormhub.trackdayplanner.plan.Tyre
import org.stormhub.trackdayplanner.plan.TyrePlanner
import org.stormhub.trackdayplanner.weather.MetParser
import org.stormhub.trackdayplanner.weather.PrecipInterval
import org.stormhub.trackdayplanner.weather.PrecipitationForecast
import org.stormhub.trackdayplanner.weather.Weather
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset

private fun at(time: String) = LocalDateTime.of(LocalDate.of(2026, 6, 1), LocalTime.parse(time)).toInstant(ZoneOffset.UTC)
private fun rain(from: String, to: String, rate: Double) = PrecipInterval(at(from), at(to), rate)

/** Constant weather from 07:00 to 19:00. */
private fun weather(celsius: Double, windKmh: Double, sunny: Boolean, humidity: Double = 60.0) =
    (7..19).map { Weather(at("%02d:00".format(it)), celsius, windKmh / 3.6, humidity, sunny) }

class TyrePlannerTest {
    private val rule = WetRule(thresholdMmPerHour = 0.1)

    @Test
    fun workedExampleDriesInAbout53Minutes() {
        // 4 mm of rain, 22 °C, 15 km/h wind, sun and bikes circulating.
        val weather = Weather(at("12:00"), celsius = 22.0, windMetresPerSecond = 15 / 3.6, humidityPercent = 60.0, sunny = true)
        assertEquals(2.1, TrackDrying.effectiveDepth(4.0), 1e-9)
        assertEquals(2.38, TrackDrying.evaporationMmPerHour(weather, bikesOnTrack = true), 0.01)
        assertEquals(53.0, TrackDrying.dryingMinutes(2.1, weather, bikesOnTrack = true), 0.5)
    }

    @Test
    fun mostRainAboveTheWaterFilmRunsOff() {
        assertEquals(1.0, TrackDrying.effectiveDepth(1.0), 1e-9)
        assertEquals(2.9, TrackDrying.effectiveDepth(20.0), 1e-9)
        // Rain on a track that is still partly wet fills the film first.
        assertEquals(2.05, TrackDrying.addRain(1.5, 1.5), 1e-9)
    }

    @Test
    fun evaporationDependsOnSunTrafficHumidityAndFrost() {
        val base = Weather(at("12:00"), celsius = 20.0, windMetresPerSecond = 0.0, humidityPercent = 60.0, sunny = false)
        val overcast = TrackDrying.evaporationMmPerHour(base, bikesOnTrack = false)
        assertEquals(0.38 * 0.7, overcast, 1e-9)
        assertEquals(0.38 * 1.8, TrackDrying.evaporationMmPerHour(base.copy(sunny = true), false), 1e-9)
        assertEquals(overcast * 1.15, TrackDrying.evaporationMmPerHour(base, bikesOnTrack = true), 1e-9)
        assertEquals(overcast / 1.5, TrackDrying.evaporationMmPerHour(base.copy(humidityPercent = 90.0), false), 1e-9)
        assertEquals(0.08 * 0.7, TrackDrying.evaporationMmPerHour(base.copy(celsius = -5.0), false), 1e-9)
    }

    @Test
    fun trackStaysWetUntilTheWaterHasEvaporated() {
        // 4 mm of rain ends at 09:00, so the track holds 2.1 mm when the day starts.
        val forecast = PrecipitationForecast(
            nowcast = emptyList(),
            forecast = listOf(rain("08:00", "09:00", 4.0)) +
                (9 until 19).map { rain("%02d:00".format(it), "%02d:00".format(it + 1), 0.0) },
            weather = weather(celsius = 22.0, windKmh = 15.0, sunny = true),
        )
        val rows = TyrePlanner.plan(trackday(), "Green", forecast, rule, ZoneOffset.UTC)
        assertEquals(
            listOf(Tyre.RAIN, Tyre.SLICK, Tyre.SLICK, Tyre.SLICK, null, Tyre.SLICK, Tyre.SLICK, Tyre.SLICK),
            rows.map { it.tyre },
        )
        assertEquals(2.1, rows[0].waterMm!!, 1e-9)
        // Bikes are on track 09:00–09:15, 09:25–09:40 and 09:50–10:05, which speeds up drying.
        assertEquals(at("10:00"), rows[0].dryAt)
        assertEquals(0.0, rows[0].maxRate!!, 0.0)
        assertEquals(50, rows[0].dryingMinutes)
    }

    @Test
    fun warmTrackDriesFasterThanColdTrack() {
        fun firstSession(weather: List<Weather>) = TyrePlanner.plan(
            trackday(hasLunch = false),
            "Green",
            PrecipitationForecast(
                nowcast = emptyList(),
                forecast = listOf(rain("07:00", "08:00", 0.0), rain("08:00", "08:30", 1.2), rain("08:30", "10:00", 0.0)),
                weather = weather,
            ),
            rule,
            ZoneOffset.UTC,
        ).first()
        // The rain stops 30 minutes before the 09:00 session.
        assertEquals(Tyre.SLICK, firstSession(weather(celsius = 30.0, windKmh = 18.0, sunny = true)).tyre)
        val cold = firstSession(weather(celsius = 10.0, windKmh = 0.0, sunny = false, humidity = 90.0))
        assertEquals(Tyre.RAIN, cold.tyre)
        assertEquals(null, cold.dryAt)
    }

    @Test
    fun rainBelowTheThresholdDoesNotWetTheTrack() {
        val forecast = PrecipitationForecast(
            nowcast = emptyList(),
            forecast = (7 until 19).map { rain("%02d:00".format(it), "%02d:00".format(it + 1), 0.3) },
            weather = weather(celsius = 5.0, windKmh = 0.0, sunny = false),
        )
        val rows = TyrePlanner.plan(trackday(), "Green", forecast, WetRule(thresholdMmPerHour = 0.5), ZoneOffset.UTC)
        assertEquals(Tyre.SLICK, rows.first().tyre)
    }

    @Test
    fun weatherIsInterpolatedBetweenForecastTimes() {
        val forecast = PrecipitationForecast(
            nowcast = emptyList(),
            forecast = emptyList(),
            weather = listOf(Weather(at("09:00"), 10.0, 2.0, 80.0, true), Weather(at("10:00"), 20.0, 4.0, 60.0, false)),
        )
        assertEquals(10.0, forecast.weatherAt(at("09:00"))!!.celsius, 1e-9)
        assertEquals(Weather(at("09:30"), 15.0, 3.0, 70.0, true), forecast.weatherAt(at("09:30")))
        assertEquals(20.0, forecast.weatherAt(at("10:00"))!!.celsius, 1e-9)
        assertNull(forecast.weatherAt(at("08:59")))
        assertNull(forecast.weatherAt(at("10:01")))
    }

    @Test
    fun parsesWeatherFromLocationforecast() {
        val json = """
            {"properties":{"timeseries":[
              {"time":"2026-06-01T09:00:00Z","data":{"instant":{"details":{"air_temperature":12.3,"wind_speed":4.5,"relative_humidity":71.2}},
                "next_1_hours":{"summary":{"symbol_code":"fair_day"}},"next_6_hours":{"summary":{"symbol_code":"cloudy"}}}},
              {"time":"2026-06-01T10:00:00Z","data":{"instant":{"details":{}}}},
              {"time":"2026-06-01T12:00:00Z","data":{"instant":{"details":{"air_temperature":-1.5}},
                "next_6_hours":{"summary":{"symbol_code":"clearsky_night"}}}}
            ]}}
        """.trimIndent()
        assertEquals(
            listOf(Weather(at("09:00"), 12.3, 4.5, 71.2, sunny = true), Weather(at("12:00"), -1.5, 0.0, 0.0, sunny = false)),
            MetParser.parseWeather(json),
        )
    }

    @Test
    fun nowcastOverridesForecastWhereItHasData() {
        val forecast = PrecipitationForecast(
            nowcast = (0 until 12).map { rain("11:%02d".format(it * 5), if (it == 11) "12:00" else "11:%02d".format(it * 5 + 5), 0.0) } +
                (0 until 12).map { rain("12:%02d".format(it * 5), if (it == 11) "13:00" else "12:%02d".format(it * 5 + 5), 0.0) },
            forecast = listOf(rain("11:00", "13:00", 2.0)),
        )
        val row = TyrePlanner.plan(trackday(hasLunch = false), "Green", forecast, rule, ZoneOffset.UTC)
            .first { it.slot.start.toString() == "12:45" }
        assertEquals(Tyre.SLICK, row.tyre)
    }

    @Test
    fun sessionsOutsideTheForecastAreUnknown() {
        val forecast = PrecipitationForecast(emptyList(), listOf(rain("08:00", "10:00", 0.0)))
        val rows = TyrePlanner.plan(trackday(hasLunch = false), "Green", forecast, rule, ZoneOffset.UTC)
        assertEquals(Tyre.SLICK, rows[0].tyre)
        assertEquals(Tyre.UNKNOWN, rows[1].tyre)
    }

    @Test
    fun parsesLocationforecastHourlyThenSixHourly() {
        val json = """
            {"properties":{"timeseries":[
              {"time":"2026-06-01T09:00:00Z","data":{"next_1_hours":{"details":{"precipitation_amount":0.4}},"next_6_hours":{"details":{"precipitation_amount":3.0}}}},
              {"time":"2026-06-01T10:00:00Z","data":{"next_1_hours":{"details":{"precipitation_amount":0.0}},"next_6_hours":{"details":{"precipitation_amount":1.0}}}},
              {"time":"2026-06-01T12:00:00Z","data":{"next_6_hours":{"details":{"precipitation_amount":6.0}}}}
            ]}}
        """.trimIndent()
        val intervals = MetParser.parseLocationforecast(json)
        assertEquals(listOf(rain("09:00", "10:00", 0.4), rain("10:00", "11:00", 0.0), rain("12:00", "18:00", 1.0)), intervals)
    }

    @Test
    fun parsesNowcastAndIgnoresMissingRadar() {
        val ok = """
            {"properties":{"meta":{"radar_coverage":"ok"},"timeseries":[
              {"time":"2026-06-01T09:00:00Z","data":{"instant":{"details":{"precipitation_rate":0.5}}}},
              {"time":"2026-06-01T09:05:00Z","data":{"instant":{"details":{"precipitation_rate":0.0}}}}
            ]}}
        """.trimIndent()
        assertEquals(listOf(rain("09:00", "09:05", 0.5), rain("09:05", "09:10", 0.0)), MetParser.parseNowcast(ok))
        val noRadar = ok.replace("\"ok\"", "\"temporarily unavailable\"")
        assertEquals(emptyList<PrecipInterval>(), MetParser.parseNowcast(noRadar))
    }

    @Test
    fun targetDateMovesToTomorrowAfterFivePm() {
        assertEquals(LocalDate.of(2026, 6, 1), MainViewModel.computeTargetDate(LocalDateTime.of(2026, 6, 1, 16, 59)))
        assertEquals(LocalDate.of(2026, 6, 2), MainViewModel.computeTargetDate(LocalDateTime.of(2026, 6, 1, 17, 0)))
    }
}
