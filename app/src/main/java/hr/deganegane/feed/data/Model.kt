package hr.deganegane.feed.data

import org.json.JSONObject
import java.net.URLEncoder

data class Source(
    val id: String,
    val name: String,
    val url: String,
    val enabled: Boolean = true,
    val custom: Boolean = false,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("name", name).put("url", url)
        .put("enabled", enabled).put("custom", custom)

    companion object {
        fun fromJson(o: JSONObject) = Source(
            id = o.getString("id"),
            name = o.getString("name"),
            url = o.getString("url"),
            enabled = o.optBoolean("enabled", true),
            custom = o.optBoolean("custom", false),
        )
    }
}

data class FeedItem(
    val title: String,
    val link: String,
    val source: String,
    val time: Long,
    val imageUrl: String?,
    val imageFile: String?,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("title", title).put("link", link).put("source", source).put("time", time)
        .put("imageUrl", imageUrl ?: JSONObject.NULL)
        .put("imageFile", imageFile ?: JSONObject.NULL)

    companion object {
        fun fromJson(o: JSONObject) = FeedItem(
            title = o.getString("title"),
            link = o.getString("link"),
            source = o.optString("source"),
            time = o.optLong("time"),
            imageUrl = if (o.isNull("imageUrl")) null else o.optString("imageUrl"),
            imageFile = if (o.isNull("imageFile")) null else o.optString("imageFile"),
        )
    }
}

object Presets {
    fun googleNews(query: String): String =
        "https://news.google.com/rss/search?q=" + URLEncoder.encode(query, "UTF-8") +
            "&hl=hr&gl=HR&ceid=HR:hr"

    val defaults = listOf(
        Source("index", "Index.hr", "https://www.index.hr/rss"),
        Source("telegram", "Telegram.hr", "https://www.telegram.hr/feed/"),
        Source("n1", "N1 Hrvatska", "https://n1info.hr/feed/"),
        Source("jutarnji", "Jutarnji list", "https://www.jutarnji.hr/feed", enabled = false),
        Source("mnovine", "Međimurske novine", "https://www.mnovine.hr/feed/"),
        Source("9to5google", "9to5Google", "https://9to5google.com/feed/"),
        Source("androidauthority", "Android Authority", "https://www.androidauthority.com/feed/"),
        Source("verge", "The Verge", "https://www.theverge.com/rss/index.xml", enabled = false),
    )
}
