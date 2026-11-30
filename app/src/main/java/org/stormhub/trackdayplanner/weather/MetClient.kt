package org.stormhub.trackdayplanner.weather

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/** Client for the MET Norway API, which provides the forecasts shown on yr.no. */
class MetClient(private val userAgent: String) {

    suspend fun fetch(latitude: Double, longitude: Double): PrecipitationForecast = withContext(Dispatchers.IO) {
        // MET asks for at most 4 decimals so that responses can be cached.
        val query = "lat=%.4f&lon=%.4f".format(Locale.ROOT, latitude, longitude)
        val forecastJson = get("$BASE/locationforecast/2.0/compact?$query")
        // Nowcast only covers the Nordic countries; outside them the forecast alone is used.
        val nowcast = runCatching { MetParser.parseNowcast(get("$BASE/nowcast/2.0/complete?$query")) }
            .getOrDefault(emptyList())
        PrecipitationForecast(nowcast, MetParser.parseLocationforecast(forecastJson), MetParser.parseWeather(forecastJson))
    }

    private fun get(url: String): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.setRequestProperty("User-Agent", userAgent)
            connection.connectTimeout = 15_000
            connection.readTimeout = 15_000
            val code = connection.responseCode
            if (code !in 200..299) throw WeatherHttpException(code)
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        private const val BASE = "https://api.met.no/weatherapi"
    }
}

class WeatherHttpException(val code: Int) : IOException("Weather service answered HTTP $code")
