package hr.deganegane.feed.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlin.random.Random

class FeedRepository(context: Context) {
    private val ctx = context.applicationContext
    private val prefs = Prefs(ctx)
    private val itemsFile = File(ctx.filesDir, "items.json")
    private val imgDir = File(ctx.cacheDir, "img").apply { mkdirs() }
    private val iconDir = File(ctx.filesDir, "icons").apply { mkdirs() }
    private val seen = SeenStore(ctx)

    fun load(): List<FeedItem> = try {
        val arr = JSONArray(itemsFile.readText())
        (0 until arr.length()).map { FeedItem.fromJson(arr.getJSONObject(it)) }
    } catch (e: Exception) {
        emptyList()
    }

    private fun save(items: List<FeedItem>) {
        val arr = JSONArray()
        items.forEach { arr.put(it.toJson()) }
        val tmp = File(ctx.filesDir, "items.json.tmp")
        tmp.writeText(arr.toString())
        tmp.renameTo(itemsFile)
    }

    /** Isključuje izvor i miče njegove članke iz spremljenog feeda. */
    fun hideSource(id: String): List<FeedItem> {
        prefs.sources = prefs.sources.map { if (it.id == id) it.copy(enabled = false) else it }
        prefs.dirty = false
        val left = load().filter { it.sourceId != id }
        save(left)
        return left
    }

    suspend fun refreshWeather() = withContext(Dispatchers.IO) {
        runCatching { Weather.fetch(prefs.lat, prefs.lon) }.getOrNull()?.let { prefs.weather = it }
    }

    fun markSeen(links: Collection<String>) = seen.add(links)

    /** Već viđene članke seli na kraj popisa, bez dohvaćanja s mreže. */
    fun demoteSeen(): List<FeedItem> {
        val items = load()
        val seenLinks = seen.links()
        val (old, fresh) = items.partition { it.link in seenLinks }
        if (old.isEmpty() || fresh.isEmpty()) return items
        val out = fresh + old
        save(out)
        return out
    }

    /**
     * Dohvaća sve uključene izvore. Popis se sprema čim je složen (onProgress), a slike
     * koje još nisu na disku stižu nakon toga u skupinama. Vraća broj članaka.
     */
    suspend fun refresh(onProgress: (suspend () -> Unit)? = null): Int = withContext(Dispatchers.IO) {
        lock.withLock { doRefresh(onProgress) }
    }

    private suspend fun doRefresh(onProgress: (suspend () -> Unit)?): Int = coroutineScope {
        val now = System.currentTimeMillis()
        prefs.dirty = false
        val sources = prefs.sources.filter { it.enabled }
        val old = load()
        val oldByLink = old.associateBy { it.link }

        val weatherJob = async { runCatching { Weather.fetch(prefs.lat, prefs.lon) }.getOrNull() }

        val results = sources.map { s ->
            async {
                s to runCatching { fetchSource(s) }
            }
        }.awaitAll()

        val statuses = mutableMapOf<String, String>()
        val fresh = mutableListOf<FeedItem>()
        val hosts = HashMap<String, String>()
        for ((s, r) in results) {
            r.onSuccess { raws ->
                statuses[s.id] = "OK · ${raws.size} članaka"
                raws.take(PER_SOURCE).forEachIndexed { i, raw ->
                    val linkHost = host(raw.link)
                    // Hacker News vodi na izvorni članak, pa je izvor stranica članka.
                    val name = raw.sourceName ?: if (s.id.startsWith("hn-") && linkHost != null) linkHost else s.name
                    fresh += FeedItem(
                        title = raw.title,
                        link = raw.link,
                        source = name,
                        time = if (raw.time > 0) raw.time else now - i * 60_000L,
                        imageUrl = raw.image,
                        imageFile = null,
                        sourceId = s.id,
                        topic = s.topic.ifEmpty { Topics.MINE },
                    )
                    val iconHost = host(raw.sourceUrl) ?: linkHost
                    if (iconHost != null && iconHost != GOOGLE_NEWS) hosts[raw.link] = iconHost
                }
            }.onFailure { e ->
                statuses[s.id] = "Greška: ${e.message ?: e.javaClass.simpleName}"
            }
        }

        weatherJob.await()?.let { prefs.weather = it }
        prefs.setStatuses(statuses)

        // Ako ništa nije stiglo (npr. nema mreže), zadrži stare vijesti.
        if (fresh.isEmpty()) return@coroutineScope old.size

        // 1) Popis je spreman odmah, sa slikama i ikonama koje su već na disku.
        val current = mix(fresh, now, seen.links()).map { item ->
            val prev = oldByLink[item.link]
            val file = prev?.imageFile?.takeIf { it.endsWith(IMG_SUFFIX) && File(it).exists() }
            item.copy(
                imageUrl = item.imageUrl ?: prev?.imageUrl,
                imageFile = file,
                imageTried = file != null || prev?.imageTried == true,
                icon = hosts[item.link]?.let { iconPath(it) },
            )
        }.toMutableList()
        save(current)
        prefs.lastUpdate = now
        onProgress?.invoke()

        // 2) Ikone stranica i slike koje nedostaju, redom od vrha.
        val sem = Semaphore(6)
        val iconJob = async {
            current.mapNotNull { hosts[it.link] }.distinct().filter { iconPath(it) == null }.map { h ->
                async { sem.withPermit { runCatching { downloadIcon(h) } } }
            }.awaitAll()
        }
        fun applyIcons() {
            for (i in current.indices) {
                val item = current[i]
                if (item.icon == null) {
                    val path = hosts[item.link]?.let { iconPath(it) }
                    if (path != null) current[i] = item.copy(icon = path)
                }
            }
        }
        val missing = current.indices.filter { !current[it].imageTried }
        for (chunk in missing.chunked(8)) {
            val done = chunk.map { index ->
                val item = current[index]
                async { sem.withPermit { index to resolveImage(item, index) } }
            }.awaitAll()
            for ((index, item) in done) current[index] = item
            applyIcons()
            save(current)
            onProgress?.invoke()
        }
        iconJob.await()
        applyIcons()
        save(current)

        val keep = current.mapNotNull { it.imageFile }.toSet()
        imgDir.listFiles()?.forEach { if (it.absolutePath !in keep) it.delete() }
        current.size
    }

    private fun resolveImage(item: FeedItem, index: Int): FeedItem {
        var url = item.imageUrl
        if (url == null) {
            // Preduboko u popisu ili Google News: ostaje neoznačeno, pa se pokuša kad dođe na red.
            val canScrape = index < OG_LIMIT && host(item.link) != GOOGLE_NEWS
            if (!canScrape) return item
            url = runCatching { ogImage(item.link) }.getOrNull()
        }
        val file = url?.let { runCatching { downloadImage(it) }.getOrNull() }
        return item.copy(imageUrl = url, imageFile = file, imageTried = true)
    }

    /**
     * Teme se izmjenjuju (Hrvatska, AI, Mobiteli, Tech…). Unutar teme prvo idu članci koje
     * još nisi vidio, svježiji ispred starijih, a unutar istog razdoblja izmiješano da jedan
     * portal ne drži vrh. Isti izvor ne dolazi dvaput zaredom.
     */
    private fun mix(all: List<FeedItem>, now: Long, seenLinks: Set<String>): List<FeedItem> {
        val byTopic = all
            .filter { it.time <= now + HOUR && now - it.time < MAX_AGE }
            .distinctBy { it.link }
            .distinctBy { it.title.lowercase() }
            .groupBy { it.topic }
        val order = Topics.order + byTopic.keys.filter { it !in Topics.order }
        val queues = order.mapNotNull { topic ->
            byTopic[topic]?.let { list ->
                val (old, fresh) = list.partition { it.link in seenLinks }
                ArrayDeque(spread(rank(fresh, now)) + spread(rank(old, now)))
            }
        }
        val out = ArrayList<FeedItem>()
        while (out.size < MAX_TOTAL && queues.any { it.isNotEmpty() }) {
            for (q in queues) {
                val item = q.removeFirstOrNull() ?: continue
                out += item
                if (out.size >= MAX_TOTAL) break
            }
        }
        return out
    }

    private fun rank(items: List<FeedItem>, now: Long): List<FeedItem> =
        items.sortedWith(compareBy<FeedItem>({ bucket(now - it.time) }, { shuffleKey(it.link) }))

    private fun bucket(age: Long): Int = when {
        age < 4 * HOUR -> 0
        age < 12 * HOUR -> 1
        age < 24 * HOUR -> 2
        age < 48 * HOUR -> 3
        else -> 4
    }

    /** Stalan nasumičan poredak po članku: isti između osvježavanja, pa slike ostaju na disku. */
    private fun shuffleKey(link: String): Int = Random(link.hashCode().toLong()).nextInt()

    private fun spread(sorted: List<FeedItem>): List<FeedItem> {
        val rest = sorted.toMutableList()
        val out = ArrayList<FeedItem>(rest.size)
        var last: String? = null
        while (rest.isNotEmpty()) {
            val found = rest.indexOfFirst { it.sourceId != last }
            val item = rest.removeAt(if (found < 0) 0 else found)
            out += item
            last = item.sourceId
        }
        return out
    }

    private fun fetchSource(s: Source): List<RssParser.Raw> {
        if (!s.url.startsWith(HackerNews.SCHEME)) return fetch(s.url) { RssParser.parse(it) }
        val found = HackerNews.queries(s.url)
            .flatMap { query -> runCatching { fetch(query) { HackerNews.parse(it) } }.getOrDefault(emptyList()) }
            .distinctBy { it.link }
            .sortedByDescending { it.time }
        if (found.isEmpty()) throw IOException("Nema rezultata")
        return found
    }

    private fun host(url: String?): String? {
        if (url.isNullOrBlank()) return null
        return try {
            URL(url).host.removePrefix("www.").ifBlank { null }
        } catch (e: Exception) {
            null
        }
    }

    private fun <T> fetch(url: String, block: (InputStream) -> T): T {
        val c = open(url)
        try {
            return c.inputStream.use(block)
        } finally {
            c.disconnect()
        }
    }

    private fun open(url: String): HttpURLConnection {
        var current = url
        var redirects = 0
        while (true) {
            val c = URL(current).openConnection() as HttpURLConnection
            c.connectTimeout = 10_000
            c.readTimeout = 15_000
            c.instanceFollowRedirects = true
            c.setRequestProperty("User-Agent", UA)
            c.setRequestProperty("Accept-Language", "hr,en;q=0.8")
            val code = c.responseCode
            if (code in 300..399 && redirects < 5) {
                val loc = c.getHeaderField("Location")
                c.disconnect()
                if (loc == null) throw IOException("Preusmjeravanje bez adrese")
                current = URL(URL(current), loc).toString()
                redirects++
                continue
            }
            if (code !in 200..299) {
                c.disconnect()
                throw IOException("HTTP $code")
            }
            return c
        }
    }

    private fun readAll(input: InputStream, limit: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val n = input.read(buf)
            if (n <= 0) break
            out.write(buf, 0, n)
            total += n
            if (total > limit) throw IOException("Prevelika datoteka")
        }
        return out.toByteArray()
    }

    private fun ogImage(pageUrl: String): String? {
        val head = fetch(pageUrl) { input ->
            val buf = ByteArray(256 * 1024)
            var total = 0
            while (total < buf.size) {
                val n = input.read(buf, total, buf.size - total)
                if (n <= 0) break
                total += n
                if (String(buf, 0, total, Charsets.UTF_8).contains("</head>", ignoreCase = true)) break
            }
            String(buf, 0, total, Charsets.UTF_8)
        }
        for (r in metaRegexes) {
            val m = r.find(head) ?: continue
            val v = m.groupValues[1].replace("&amp;", "&").trim()
            if (v.isNotEmpty()) return URL(URL(pageUrl), v).toString()
        }
        return null
    }

    private fun downloadImage(url: String): String? {
        val bytes = fetch(url) { readAll(it, 10 * 1024 * 1024) }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth < 200 || bounds.outHeight < 100) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= TARGET_W) sample *= 2
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size,
            BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        // Prozirne slike su obično logotipi; u JPEG-u postanu crne.
        if (bmp.hasAlpha() && isMostlyTransparent(bmp)) return null
        val scaled = if (bmp.width > TARGET_W) {
            Bitmap.createScaledBitmap(bmp, TARGET_W, bmp.height * TARGET_W / bmp.width, true)
        } else bmp
        val flat = if (scaled.hasAlpha()) {
            val out = Bitmap.createBitmap(scaled.width, scaled.height, Bitmap.Config.ARGB_8888)
            Canvas(out).apply {
                drawColor(Color.WHITE)
                drawBitmap(scaled, 0f, 0f, null)
            }
            out
        } else scaled
        val file = File(imgDir, sha1(url) + IMG_SUFFIX)
        file.outputStream().use { flat.compress(Bitmap.CompressFormat.JPEG, 82, it) }
        return file.absolutePath
    }

    private fun iconFile(host: String) = File(iconDir, host.replace(Regex("[^A-Za-z0-9.-]"), "_") + ".png")

    private fun iconPath(host: String): String? =
        iconFile(host).takeIf { it.exists() && it.length() > 0 }?.absolutePath

    /** Ikona stranice (favicon); sprema se trajno jer se rijetko mijenja. */
    private fun downloadIcon(host: String) {
        val file = iconFile(host)
        if (file.exists() && file.length() > 0) return
        val bytes = fetch("https://www.google.com/s2/favicons?sz=64&domain=$host") { readAll(it, 512 * 1024) }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth >= 24) file.writeBytes(bytes)
    }

    private fun isMostlyTransparent(b: Bitmap): Boolean {
        var clear = 0
        var total = 0
        val stepX = maxOf(1, b.width / 20)
        val stepY = maxOf(1, b.height / 20)
        var y = 0
        while (y < b.height) {
            var x = 0
            while (x < b.width) {
                if ((b.getPixel(x, y) ushr 24) < 200) clear++
                total++
                x += stepX
            }
            y += stepY
        }
        return total > 0 && clear * 4 > total
    }

    private fun sha1(s: String): String =
        MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    companion object {
        private val lock = Mutex()
        private const val TARGET_W = 720
        private const val IMG_SUFFIX = "-v2.jpg"
        private const val PER_SOURCE = 25
        private const val MAX_TOTAL = 100
        private const val OG_LIMIT = 60
        private const val HOUR = 3_600_000L
        private const val MAX_AGE = 5 * 24 * HOUR
        private const val GOOGLE_NEWS = "news.google.com"
        private const val UA =
            "Mozilla/5.0 (Linux; Android 16; Pixel 10 Pro) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36"
        private val metaRegexes = listOf(
            Regex("""<meta[^>]+property\s*=\s*["']og:image(?::secure_url)?["'][^>]*content\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE),
            Regex("""<meta[^>]+content\s*=\s*["']([^"']+)["'][^>]*property\s*=\s*["']og:image["']""", RegexOption.IGNORE_CASE),
            Regex("""<meta[^>]+name\s*=\s*["']twitter:image["'][^>]*content\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE),
        )
    }
}
