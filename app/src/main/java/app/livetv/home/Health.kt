package app.livetv.home

import android.content.Context
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

/** Remembers which channels work, so working ones can be shown first and dead ones last. */
object Health {
    private const val RECHECK = 12 * 3600_000L
    private val checked = ConcurrentHashMap<String, Long>() // > 0: worked at that time, < 0: failed at that time
    private val tried = ConcurrentHashMap<String, Long>() // also counts checks that could not tell
    private lateinit var file: File

    fun init(context: Context) {
        file = File(context.filesDir, "status.txt")
        runCatching { file.forEachLine { l -> l.split(' ', limit = 2).let { checked[it[1]] = it[0].toLong() } } }
    }

    fun works(c: Channel): Boolean? = checked[c.url]?.let { it > 0 }
    fun rank(c: Channel) = when (works(c)) { true -> 0; null -> 1; false -> 2 }
    fun mark(c: Channel, ok: Boolean) { checked[c.url] = System.currentTimeMillis().let { if (ok) it else -it } }
    fun save() { runCatching { file.writeText(checked.entries.joinToString("\n") { "${it.value} ${it.key}" }) } }

    /** Asks each channel for the first few bytes of its playlist; no video is downloaded. */
    suspend fun check(channels: List<Channel>) = coroutineScope {
        val old = System.currentTimeMillis() - RECHECK
        val gate = Semaphore(12)
        channels.filter { it.url.startsWith("http") && Math.abs(checked[it.url] ?: 0) < old && (tried[it.url] ?: 0) < old }
            .map { c -> launch(Dispatchers.IO) { gate.withPermit { if (Repo.online()) { tried[c.url] = System.currentTimeMillis(); probe(c)?.let { mark(c, it) } } } } }.joinAll()
        save()
    }

    private val rows = Semaphore(6)

    /** For a channel someone is looking at in a list and that was not checked yet, such as those in the long world list. */
    suspend fun look(c: Channel): Boolean? = withContext(Dispatchers.IO) {
        rows.withPermit { if (works(c) == null && Repo.online() && (tried[c.url] ?: 0) < System.currentTimeMillis() - RECHECK) { tried[c.url] = System.currentTimeMillis(); probe(c)?.let { mark(c, it) } } }
        works(c)
    }

    /** true: answers like a stream, false: clearly refused, null: could not tell. Slow is not dead: such channels often still play. */
    private fun probe(c: Channel): Boolean? = try {
        val http = URL(c.url).openConnection() as HttpURLConnection
        try {
            http.connectTimeout = 7000; http.readTimeout = 7000
            http.setRequestProperty("User-Agent", c.userAgent ?: Streams.USER_AGENT)
            c.referrer?.let { http.setRequestProperty("Referer", it) }
            if (http.responseCode !in 200..299) false
            else if (!c.url.contains(".m3u8")) true
            else {
                val head = ByteArray(256)
                val n = http.inputStream.read(head)
                n > 0 && String(head, 0, n).contains("#EXTM3U")
            }
        } finally { http.disconnect() }
    } catch (e: Exception) {
        val refused = e is java.net.UnknownHostException || e is java.net.ConnectException || e is javax.net.ssl.SSLException
        if (refused && Repo.online()) false else null
    }
}
