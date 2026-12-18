package hr.deganegane.feed.data

import android.content.Context
import org.json.JSONObject
import java.io.File

/** Članci koji su već bili na ekranu. Pri osvježavanju idu iza onih koje još nisi vidio. */
class SeenStore(context: Context) {
    private val file = File(context.applicationContext.filesDir, "seen.json")

    fun links(): Set<String> = synchronized(LOCK) { read().keys.toSet() }

    fun add(links: Collection<String>) {
        if (links.isEmpty()) return
        synchronized(LOCK) {
            val now = System.currentTimeMillis()
            val map = read()
            var changed = false
            for (link in links) {
                if (link !in map) {
                    map[link] = now
                    changed = true
                }
            }
            if (!changed) return
            val out = JSONObject()
            for ((link, time) in map) {
                if (now - time < KEEP) out.put(link, time)
            }
            file.writeText(out.toString())
        }
    }

    private fun read(): HashMap<String, Long> {
        val map = HashMap<String, Long>()
        try {
            val json = JSONObject(file.readText())
            for (key in json.keys()) map[key] = json.optLong(key)
        } catch (e: Exception) {
            // Nema datoteke ili je oštećena: kreni ispočetka.
        }
        return map
    }

    companion object {
        private val LOCK = Any()
        private const val KEEP = 7 * 24 * 3_600_000L
    }
}
