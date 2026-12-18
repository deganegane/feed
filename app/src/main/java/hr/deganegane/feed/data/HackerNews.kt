package hr.deganegane.feed.data

import org.json.JSONObject
import java.io.InputStream
import java.net.URLEncoder

/**
 * Hacker News priče preko službene pretrage (hn.algolia.com). Izvor je zapisan kao
 * "hn:<min. bodova>:<pojam>|<pojam>…"; svaki pojam je zaseban upit po naslovu.
 */
object HackerNews {
    const val SCHEME = "hn:"

    fun url(points: Int, vararg terms: String): String = SCHEME + points + ":" + terms.joinToString("|")

    fun queries(sourceUrl: String): List<String> {
        val rest = sourceUrl.removePrefix(SCHEME)
        val points = rest.substringBefore(":").toIntOrNull() ?: 40
        return rest.substringAfter(":").split("|").map { it.trim() }.filter { it.isNotEmpty() }.map { term ->
            "https://hn.algolia.com/api/v1/search_by_date?tags=story&hitsPerPage=12" +
                "&restrictSearchableAttributes=title&typoTolerance=false" +
                "&numericFilters=points%3E$points&query=" + URLEncoder.encode(term, "UTF-8")
        }
    }

    fun parse(input: InputStream): List<RssParser.Raw> {
        val root = JSONObject(input.bufferedReader().readText())
        val hits = root.optJSONArray("hits") ?: return emptyList()
        val out = ArrayList<RssParser.Raw>()
        for (i in 0 until hits.length()) {
            val hit = hits.optJSONObject(i) ?: continue
            val title = hit.optString("title").trim()
            if (title.isEmpty()) continue
            val url = if (hit.isNull("url")) "" else hit.optString("url").trim()
            out += RssParser.Raw(
                title = title,
                // Bez poveznice (Ask HN i slično) vodi na raspravu.
                link = url.ifEmpty { "https://news.ycombinator.com/item?id=" + hit.optString("objectID") },
                time = hit.optLong("created_at_i") * 1000L,
                image = null,
                sourceName = null,
                sourceUrl = null,
            )
        }
        return out
    }
}
