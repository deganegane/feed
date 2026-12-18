package hr.deganegane.feed.data

import org.json.JSONObject
import java.net.URLEncoder

object Topics {
    const val HR = "Hrvatska"
    const val AI = "AI"
    const val PHONES = "Mobiteli"
    const val TECH = "Tech"
    const val MINE = "Moje"
    val order = listOf(HR, AI, PHONES, TECH, MINE)
}

data class Source(
    val id: String,
    val name: String,
    val url: String,
    val enabled: Boolean = true,
    val custom: Boolean = false,
    val topic: String = "",
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("name", name).put("url", url)
        .put("enabled", enabled).put("custom", custom).put("topic", topic)

    companion object {
        fun fromJson(o: JSONObject) = Source(
            id = o.getString("id"),
            name = o.getString("name"),
            url = o.getString("url"),
            enabled = o.optBoolean("enabled", true),
            custom = o.optBoolean("custom", false),
            topic = o.optString("topic", ""),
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
    val sourceId: String = "",
    val topic: String = "",
    val icon: String? = null,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("title", title).put("link", link).put("source", source).put("time", time)
        .put("imageUrl", imageUrl ?: JSONObject.NULL)
        .put("imageFile", imageFile ?: JSONObject.NULL)
        .put("sourceId", sourceId).put("topic", topic)
        .put("icon", icon ?: JSONObject.NULL)

    companion object {
        private fun JSONObject.str(key: String): String? =
            if (isNull(key)) null else optString(key).ifEmpty { null }

        fun fromJson(o: JSONObject) = FeedItem(
            title = o.getString("title"),
            link = o.getString("link"),
            source = o.optString("source"),
            time = o.optLong("time"),
            imageUrl = o.str("imageUrl"),
            imageFile = o.str("imageFile"),
            sourceId = o.optString("sourceId", ""),
            topic = o.optString("topic", ""),
            icon = o.str("icon"),
        )
    }
}

object Presets {
    fun googleNews(query: String, english: Boolean = false): String {
        val locale = if (english) "hl=en-US&gl=US&ceid=US:en" else "hl=hr&gl=HR&ceid=HR:hr"
        return "https://news.google.com/rss/search?q=" + URLEncoder.encode(query, "UTF-8") + "&" + locale
    }

    /** Hacker News priče s dovoljno bodova; poveznica vodi na izvorni članak. */
    private fun hackerNews(query: String, points: Int): String =
        "https://hnrss.org/newest?points=$points&q=" + URLEncoder.encode(query, "UTF-8")

    // Adrese su provjerene 18. 12. 2026.
    val defaults = listOf(
        Source("index", "Index.hr", "https://www.index.hr/rss", topic = Topics.HR),
        Source("telegram", "Telegram.hr", "https://www.telegram.hr/feed/", topic = Topics.HR),
        Source("n1", "N1 Hrvatska", "https://n1info.hr/feed/", topic = Topics.HR),
        Source("mnovine", "Međimurske novine", "https://www.mnovine.hr/feed/", topic = Topics.HR),
        Source("emedjimurje", "eMeđimurje", "https://emedjimurje.net.hr/feed/", topic = Topics.HR),
        Source("medjimurjepress", "Međimurje Press", "https://medjimurjepress.net/feed/", enabled = false, topic = Topics.HR),
        Source("jutarnji", "Jutarnji list", "https://www.jutarnji.hr/feed", enabled = false, topic = Topics.HR),
        Source("24sata", "24sata", "https://www.24sata.hr/feeds/news.xml", enabled = false, topic = Topics.HR),
        Source("vecernji", "Večernji list", "https://www.vecernji.hr/feeds/latest", enabled = false, topic = Topics.HR),

        Source("gn-claude", "Claude i Anthropic", googleNews("Anthropic Claude when:7d", english = true), topic = Topics.AI),
        Source("hn-ai", "Hacker News: Claude i lokalni modeli",
            hackerNews("Claude OR Anthropic OR Ollama OR llama.cpp OR \"local LLM\"", 40), topic = Topics.AI),
        Source("hn-agents", "Hacker News: AI agenti",
            hackerNews("\"AI agent\" OR \"coding agent\" OR MCP OR agentic", 50), topic = Topics.AI),
        Source("simonw", "Simon Willison", "https://simonwillison.net/atom/everything/", topic = Topics.AI),
        Source("ollama", "Ollama", "https://ollama.com/blog/rss.xml", topic = Topics.AI),
        Source("hf", "Hugging Face", "https://huggingface.co/blog/feed.xml", topic = Topics.AI),
        Source("latentspace", "Latent Space", "https://www.latent.space/feed", topic = Topics.AI),
        Source("decoder", "The Decoder", "https://the-decoder.com/feed/", topic = Topics.AI),
        Source("verge-ai", "The Verge AI", "https://www.theverge.com/rss/ai-artificial-intelligence/index.xml", topic = Topics.AI),
        Source("tc-ai", "TechCrunch AI", "https://techcrunch.com/category/artificial-intelligence/feed/", topic = Topics.AI),
        Source("ars-ai", "Ars Technica AI", "https://arstechnica.com/ai/feed/", topic = Topics.AI),
        Source("openai", "OpenAI", "https://openai.com/news/rss.xml", topic = Topics.AI),
        Source("mittr-ai", "MIT Technology Review AI",
            "https://www.technologyreview.com/topic/artificial-intelligence/feed", enabled = false, topic = Topics.AI),

        Source("9to5google", "9to5Google", "https://9to5google.com/feed/", topic = Topics.PHONES),
        Source("androidauthority", "Android Authority", "https://www.androidauthority.com/feed/", topic = Topics.PHONES),
        Source("androidpolice", "Android Police", "https://www.androidpolice.com/feed/", topic = Topics.PHONES),
        Source("androidcentral", "Android Central", "https://www.androidcentral.com/feeds.xml", topic = Topics.PHONES),
        Source("phonearena", "PhoneArena", "https://www.phonearena.com/feed", topic = Topics.PHONES),
        Source("9to5mac", "9to5Mac", "https://9to5mac.com/feed/", topic = Topics.PHONES),
        Source("gn-mobiteli", "Novi mobiteli (HR)", googleNews("novi mobitel OR \"pametni telefon\" when:7d"), topic = Topics.PHONES),
        Source("macrumors", "MacRumors", "https://feeds.macrumors.com/MacRumors-All", enabled = false, topic = Topics.PHONES),

        Source("bug", "Bug.hr", "https://www.bug.hr/rss", topic = Topics.TECH),
        Source("netokracija", "Netokracija", "https://www.netokracija.com/feed", topic = Topics.TECH),
        Source("verge", "The Verge", "https://www.theverge.com/rss/index.xml", topic = Topics.TECH),
        Source("ars", "Ars Technica", "https://feeds.arstechnica.com/arstechnica/index", enabled = false, topic = Topics.TECH),
        Source("engadget", "Engadget", "https://www.engadget.com/rss.xml", enabled = false, topic = Topics.TECH),
    )

    val byId: Map<String, Source> = defaults.associateBy { it.id }
}
