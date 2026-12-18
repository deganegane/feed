package hr.deganegane.feed.data

import android.text.Html
import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.InputStream
import java.text.SimpleDateFormat
import java.time.OffsetDateTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

object RssParser {

    data class Raw(
        val title: String,
        val link: String,
        val time: Long,
        val image: String?,
        val sourceName: String?,
        val sourceUrl: String?,
    )

    /** Dovoljno za feed; veliki RSS-ovi (stotine članaka) ne čitaju se do kraja. */
    private const val MAX_ITEMS = 40

    private val imgRegex = Regex("""<img[^>]+src\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)

    fun parse(input: InputStream): List<Raw> {
        val p = Xml.newPullParser()
        p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        p.setInput(input, null)

        val out = mutableListOf<Raw>()
        var inItem = false
        var title = ""
        var link = ""
        var date = ""
        var image: String? = null
        var html = ""
        var src: String? = null
        var srcUrl: String? = null

        var event = p.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                val n = p.name.lowercase(Locale.ROOT)
                if (n == "item" || n == "entry") {
                    inItem = true
                    title = ""; link = ""; date = ""; image = null; html = ""; src = null; srcUrl = null
                } else if (inItem) {
                    when (n) {
                        "title" -> title = text(p)
                        "link" -> {
                            val href = p.getAttributeValue(null, "href")
                            if (href != null) {
                                val rel = p.getAttributeValue(null, "rel")
                                val type = p.getAttributeValue(null, "type")
                                if (rel == "enclosure") {
                                    if (image == null && type?.startsWith("image") == true) image = href
                                } else if ((rel == null || rel == "alternate") && link.isEmpty()) {
                                    link = href
                                }
                            } else {
                                val t = text(p)
                                if (t.isNotBlank()) link = t
                            }
                        }
                        "pubdate", "published", "updated", "dc:date" -> if (date.isEmpty()) date = text(p)
                        "media:content", "media:thumbnail" -> {
                            val u = p.getAttributeValue(null, "url")
                            val medium = p.getAttributeValue(null, "medium")
                            val type = p.getAttributeValue(null, "type")
                            if (u != null && image == null &&
                                (medium == null || medium == "image") &&
                                (type == null || type.startsWith("image"))
                            ) image = u
                        }
                        "enclosure" -> {
                            val u = p.getAttributeValue(null, "url")
                            val type = p.getAttributeValue(null, "type")
                            if (u != null && image == null && (type == null || type.startsWith("image"))) image = u
                        }
                        "description", "summary", "content:encoded", "content" -> {
                            val t = text(p)
                            if (html.isEmpty() || n == "content:encoded") html = t
                        }
                        "source" -> {
                            srcUrl = p.getAttributeValue(null, "url")
                            src = text(p)
                        }
                    }
                }
            } else if (event == XmlPullParser.END_TAG) {
                val n = p.name.lowercase(Locale.ROOT)
                if ((n == "item" || n == "entry") && inItem) {
                    inItem = false
                    if (title.isNotBlank() && link.isNotBlank()) {
                        val source = src?.trim()?.ifBlank { null }
                        out += Raw(
                            title = cleanTitle(title, source),
                            link = link.trim(),
                            time = parseDate(date.trim()),
                            image = image?.let { decodeAmp(it) } ?: imgFromHtml(html),
                            sourceName = source,
                            sourceUrl = srcUrl,
                        )
                        if (out.size >= MAX_ITEMS) return out
                    }
                }
            }
            event = p.next()
        }
        return out
    }

    private fun text(p: XmlPullParser): String = try {
        p.nextText() ?: ""
    } catch (e: Exception) {
        ""
    }

    private fun decodeAmp(s: String) = s.replace("&amp;", "&").trim()

    private fun imgFromHtml(html: String): String? =
        imgRegex.find(html)?.groupValues?.get(1)?.let { decodeAmp(it) }
            ?.takeIf { it.startsWith("http") }

    private fun cleanTitle(raw: String, source: String?): String {
        var t = Html.fromHtml(raw, Html.FROM_HTML_MODE_LEGACY).toString().trim()
        if (source != null && t.endsWith(" - $source")) t = t.removeSuffix(" - $source").trim()
        return t
    }

    private val legacyFormats = listOf(
        "EEE, dd MMM yyyy HH:mm:ss zzz",
        "EEE, d MMM yyyy HH:mm:ss zzz",
        "EEE, dd MMM yyyy HH:mm zzz",
        "dd MMM yyyy HH:mm:ss zzz",
        "yyyy-MM-dd'T'HH:mm:ssXXX",
        "yyyy-MM-dd HH:mm:ss",
    )

    fun parseDate(s: String): Long {
        if (s.isEmpty()) return 0L
        try {
            return ZonedDateTime.parse(s, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()
        } catch (_: Exception) {}
        try {
            return OffsetDateTime.parse(s).toInstant().toEpochMilli()
        } catch (_: Exception) {}
        for (f in legacyFormats) {
            try {
                val d = SimpleDateFormat(f, Locale.ENGLISH).parse(s)
                if (d != null) return d.time
            } catch (_: Exception) {}
        }
        return 0L
    }
}
