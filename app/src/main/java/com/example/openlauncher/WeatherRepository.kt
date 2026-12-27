package com.example.openlauncher

import android.content.Context
import androidx.annotation.DrawableRes
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.roundToInt

data class WeatherSnapshot(
    val temperatureC: Int,
    val weatherCode: Int,
    val updatedAtMs: Long
) {
    @DrawableRes
    fun iconRes(): Int = when (weatherCode) {
        0 -> R.drawable.ic_weather_sun
        in 51..67, in 80..82, in 95..99 -> R.drawable.ic_weather_rain
        in 71..77, in 85..86 -> R.drawable.ic_weather_snow
        else -> R.drawable.ic_weather_cloud
    }

    fun shortCondition(): String = when (weatherCode) {
        0 -> "Clear"
        1, 2 -> "Partly cloudy"
        3 -> "Cloudy"
        45, 48 -> "Fog"
        in 51..57 -> "Drizzle"
        in 61..67, in 80..82 -> "Rain"
        in 71..77, in 85..86 -> "Snow"
        in 95..99 -> "Storm"
        else -> "Cloudy"
    }

    fun formattedSummary(): String = "${temperatureC}°C · ${shortCondition()}"
}

class WeatherRepository(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadCached(): WeatherSnapshot? {
        if (!prefs.getBoolean(KEY_HAS_CACHE, false)) return null
        return WeatherSnapshot(
            temperatureC = prefs.getInt(KEY_TEMP_C, 0),
            weatherCode = prefs.getInt(KEY_WEATHER_CODE, 3),
            updatedAtMs = prefs.getLong(KEY_UPDATED_AT, 0L)
        )
    }

    fun isStale(cached: WeatherSnapshot?): Boolean {
        if (cached == null) return true
        return System.currentTimeMillis() - cached.updatedAtMs >= CACHE_TTL_MS
    }

    fun fetchCurrentWeather(): WeatherSnapshot? {
        return try {
            val coords = fetchApproxCoords() ?: return null
            val url = "https://api.open-meteo.com/v1/forecast" +
                "?latitude=${coords.first}&longitude=${coords.second}" +
                "&current=temperature_2m,weather_code&timezone=auto"
            val body = httpGet(url) ?: return null
            val current = JSONObject(body).optJSONObject("current") ?: return null
            val temp = current.optDouble("temperature_2m", Double.NaN)
            if (temp.isNaN()) return null
            val code = current.optInt("weather_code", 3)
            val snapshot = WeatherSnapshot(
                temperatureC = temp.roundToInt(),
                weatherCode = code,
                updatedAtMs = System.currentTimeMillis()
            )
            saveCache(snapshot)
            snapshot
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchApproxCoords(): Pair<Double, Double>? {
        val body = httpGet("https://get.geojs.io/v1/ip/geo.json") ?: return null
        val json = JSONObject(body)
        val lat = json.optString("latitude").toDoubleOrNull() ?: return null
        val lon = json.optString("longitude").toDoubleOrNull() ?: return null
        return lat to lon
    }

    private fun httpGet(urlString: String): String? {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 5000
                requestMethod = "GET"
                setRequestProperty("User-Agent", "OpenLauncher/1.0")
            }
            if (connection.responseCode != HttpURLConnection.HTTP_OK) return null
            connection.inputStream.bufferedReader().use { it.readText() }
        } catch (_: Exception) {
            null
        } finally {
            connection?.disconnect()
        }
    }

    private fun saveCache(snapshot: WeatherSnapshot) {
        prefs.edit()
            .putBoolean(KEY_HAS_CACHE, true)
            .putInt(KEY_TEMP_C, snapshot.temperatureC)
            .putInt(KEY_WEATHER_CODE, snapshot.weatherCode)
            .putLong(KEY_UPDATED_AT, snapshot.updatedAtMs)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "open_launcher_prefs"
        private const val KEY_HAS_CACHE = "weather_has_cache"
        private const val KEY_TEMP_C = "weather_temp_c"
        private const val KEY_WEATHER_CODE = "weather_code"
        private const val KEY_UPDATED_AT = "weather_updated_at"
        private const val CACHE_TTL_MS = 30L * 60L * 1000L
    }
}
