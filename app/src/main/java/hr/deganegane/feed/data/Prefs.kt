package hr.deganegane.feed.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

class Prefs(context: Context) {
    private val sp = context.applicationContext.getSharedPreferences("feed", Context.MODE_PRIVATE)

    var sources: List<Source>
        get() {
            val raw = sp.getString("sources", null) ?: return Presets.defaults
            return try {
                val arr = JSONArray(raw)
                (0 until arr.length()).map { Source.fromJson(arr.getJSONObject(it)) }
            } catch (e: Exception) {
                Presets.defaults
            }
        }
        set(value) {
            val arr = JSONArray()
            value.forEach { arr.put(it.toJson()) }
            sp.edit().putString("sources", arr.toString()).apply()
        }

    var intervalMin: Int
        get() = sp.getInt("interval", 60)
        set(value) = sp.edit().putInt("interval", value).apply()

    var lastUpdate: Long
        get() = sp.getLong("lastUpdate", 0L)
        set(value) = sp.edit().putLong("lastUpdate", value).apply()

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
