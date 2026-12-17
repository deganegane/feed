package hr.deganegane.feed.data

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class WeatherNow(val temp: Int, val code: Int, val isDay: Boolean, val time: Long)

object Weather {
    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = 10_000
        try {
            if (c.responseCode !in 200..299) throw java.io.IOException("HTTP ${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    fun fetch(lat: Double, lon: Double): WeatherNow {
        val o = JSONObject(
            get("https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
                "&current=temperature_2m,weather_code,is_day&timezone=auto")
        ).getJSONObject("current")
        return WeatherNow(
            temp = Math.round(o.getDouble("temperature_2m")).toInt(),
            code = o.getInt("weather_code"),
            isDay = o.optInt("is_day", 1) == 1,
            time = System.currentTimeMillis(),
        )
    }

    /** Vraća (naziv, lat, lon) ili null. */
    fun geocode(name: String): Triple<String, Double, Double>? {
        val o = JSONObject(
            get("https://geocoding-api.open-meteo.com/v1/search?count=1&language=hr&name=" +
                URLEncoder.encode(name, "UTF-8"))
        )
        val r = o.optJSONArray("results")?.optJSONObject(0) ?: return null
        return Triple(r.getString("name"), r.getDouble("latitude"), r.getDouble("longitude"))
    }

    fun icon(code: Int, isDay: Boolean): String = when (code) {
        0 -> if (isDay) "☀️" else "🌙"
        1, 2 -> if (isDay) "🌤️" else "☁️"
        3 -> "☁️"
        45, 48 -> "🌫️"
        51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82 -> "🌧️"
        71, 73, 75, 77, 85, 86 -> "🌨️"
        95, 96, 99 -> "⛈️"
        else -> "🌡️"
    }

    fun label(code: Int): String = when (code) {
        0 -> "Vedro"
        1 -> "Pretežno vedro"
        2 -> "Djelomično oblačno"
        3 -> "Oblačno"
        45, 48 -> "Magla"
        51, 53, 55, 56, 57 -> "Rosulja"
        61, 63, 65, 66, 67 -> "Kiša"
        80, 81, 82 -> "Pljuskovi"
        71, 73, 75, 77, 85, 86 -> "Snijeg"
        95, 96, 99 -> "Grmljavina"
        else -> ""
    }
}
