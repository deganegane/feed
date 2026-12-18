package hr.deganegane.feed.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

class Prefs(context: Context) {
    private val sp = context.applicationContext.getSharedPreferences("feed", Context.MODE_PRIVATE)

    var sources: List<Source>
        get() {
            val raw = sp.getString("sources", null) ?: return Presets.defaults
            val stored = try {
                val arr = JSONArray(raw)
                (0 until arr.length()).map { Source.fromJson(arr.getJSONObject(it)) }
            } catch (e: Exception) {
                return Presets.defaults
            }
            // Ugrađeni izvori prate popis u aplikaciji (adresa, naziv, tema), a korisnik
            // zadržava samo to je li izvor uključen. Novi ugrađeni izvori se dodaju.
            val known = stored.map { it.id }.toSet()
            val synced = stored.mapNotNull { s ->
                if (s.custom) {
                    if (s.topic.isEmpty()) s.copy(topic = Topics.MINE) else s
                } else {
                    Presets.byId[s.id]?.let { p -> s.copy(name = p.name, url = p.url, topic = p.topic) }
                }
            }
            return synced + Presets.defaults.filter { it.id !in known }
        }
        set(value) {
            val arr = JSONArray()
            value.forEach { arr.put(it.toJson()) }
            sp.edit().putString("sources", arr.toString()).putBoolean("dirty", true).apply()
        }

    /** Izvori su promijenjeni, feed treba osvježiti. */
    var dirty: Boolean
        get() = sp.getBoolean("dirty", false)
        set(value) = sp.edit().putBoolean("dirty", value).apply()

    /** Poluprozirna pozadina feeda sa zamućenim početnim zaslonom iza. */
    var glass: Boolean
        get() = sp.getBoolean("glass", true)
        set(value) = sp.edit().putBoolean("glass", value).apply()

    /** Naslov feeda: 0 pozdrav, 1 datum, 2 vrijeme, 3 vlastiti tekst, 4 bez naslova. */
    var headerStyle: Int
        get() = sp.getInt("headerStyle", 0)
        set(value) = sp.edit().putInt("headerStyle", value).apply()

    var headerText: String
        get() = sp.getString("headerText", "Danas") ?: "Danas"
        set(value) = sp.edit().putString("headerText", value).apply()

    var intervalMin: Int
        get() = sp.getInt("interval", 60)
        set(value) = sp.edit().putInt("interval", value).apply()

    var lastUpdate: Long
        get() = sp.getLong("lastUpdate", 0L)
        set(value) = sp.edit().putLong("lastUpdate", value).apply()

    /** 0 = zaobljeno, 1 = prozirno, 2 = ravno */
    var widgetStyle: Int
        get() = sp.getInt("widgetStyle", 0)
        set(value) = sp.edit().putInt("widgetStyle", value).apply()

    var city: String
        get() = sp.getString("city", "Čakovec") ?: "Čakovec"
        set(value) = sp.edit().putString("city", value).apply()

    var lat: Double
        get() = sp.getFloat("lat", 46.3844f).toDouble()
        set(value) = sp.edit().putFloat("lat", value.toFloat()).apply()

    var lon: Double
        get() = sp.getFloat("lon", 16.4339f).toDouble()
        set(value) = sp.edit().putFloat("lon", value.toFloat()).apply()

    var weather: WeatherNow?
        get() {
            if (!sp.contains("w_temp")) return null
            return WeatherNow(
                sp.getInt("w_temp", 0), sp.getInt("w_code", 0),
                sp.getBoolean("w_day", true), sp.getLong("w_time", 0L),
            )
        }
        set(value) {
            val e = sp.edit()
            if (value == null) e.remove("w_temp") else e.putInt("w_temp", value.temp)
                .putInt("w_code", value.code).putBoolean("w_day", value.isDay).putLong("w_time", value.time)
            e.apply()
        }

    fun weatherText(): String? = weather?.let { "${Weather.icon(it.code, it.isDay)} ${it.temp}°" }

    fun statuses(): Map<String, String> {
        val raw = sp.getString("statuses", null) ?: return emptyMap()
        return try {
            val o = JSONObject(raw)
            o.keys().asSequence().associateWith { o.getString(it) }
        } catch (e: Exception) {
            emptyMap()
        }
    }

    fun setStatuses(map: Map<String, String>) {
        val o = JSONObject()
        map.forEach { (k, v) -> o.put(k, v) }
        sp.edit().putString("statuses", o.toString()).apply()
    }
}
