package app.livetv.home

import android.app.Application
import android.app.job.JobScheduler
import android.content.Context
import android.content.pm.PackageManager
import android.net.*
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import coil.ImageLoader
import coil.ImageLoaderFactory
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URL

class App : Application(), ImageLoaderFactory {
    override fun onCreate() {
        super.onCreate()
        TV = packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
        Store.init(this); Health.init(this)
        // Before Repo starts its work in the background: Compose crashes now and then on a state that is made there while a screen is being drawn.
        listOf(Profiles, Options, Mine)
        Repo.start(this)
    }
    override fun newImageLoader() = ImageLoader.Builder(this).respectCacheHeaders(false).okHttpClient {
        // Also after a link that leads on to another one. Behind a proxy only the proxy's own address is seen here, which may well be at home.
        OkHttpClient.Builder().addNetworkInterceptor { chain ->
            val route = chain.connection()?.route()
            if (route?.proxy?.type() == Proxy.Type.DIRECT && route.socketAddress.address?.let(AtHome::device) == true) throw IOException("a device at home")
            chain.proceed(chain.request())
        }.build()
    }.build()
}

/** The channel lists: shown from the phone at once, then brought in step with iptv-org each time the app is opened. Nothing runs while it is closed. */
object Repo {
    enum class Status { CHECKING, FRESH, OFFLINE }

    private const val BASE = "https://iptv-org.github.io/iptv/"
    private data class Source(val link: String, val file: String, val atLeast: Int)
    private val HINDI = Source(BASE + "languages/hin.m3u", "hindi.m3u", 50)
    private val GUJARATI_LIST = Source(BASE + "languages/guj.m3u", "gujarati.m3u", 1)
    private val MAITHILI_LIST = Source(BASE + "languages/mai.m3u", "maithili.m3u", 1)
    private val WORLD_LIST = Source(BASE + "index.m3u", "world.m3u", 3000) // about 2.5 MB, the others are tiny
    /** A list the person added. */
    private fun own(link: String) = Source(link, "own-${link.hashCode().toUInt()}.m3u", 1)
    private const val LONGEST = 5_000_000 // twice the world list; shortcut: a longer one is refused, read it line by line when someone needs that
    private const val EVERY = 10 * 60_000L

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    class Lists(val hindi: List<Channel>, val elsewhere: Map<String, List<Channel>>)
    /** All there is. What is shown is in [channels] and [elsewhere], without the ones the person has hidden. */
    val all = MutableStateFlow(Lists(emptyList(), emptyMap()))
    /** Hindi only. The slides, the popular channels and all ordinary categories come from here. */
    val channels = MutableStateFlow<List<Channel>>(emptyList())
    /** The other channels, by the one category each of them is shown in. */
    val elsewhere = MutableStateFlow<Map<String, List<Channel>>>(emptyMap())
    private val lists = java.util.concurrent.ConcurrentHashMap<Source, List<Channel>>()
    val status = MutableStateFlow(Status.CHECKING)
    private val lock = Mutex()
    @Volatile var lastCheck = 0L
        private set
    private lateinit var app: Context
    private val network get() = app.getSystemService(ConnectivityManager::class.java)

    fun start(context: Context) {
        app = context.applicationContext
        File(app.filesDir, "channels.m3u").delete() // the all-countries list of version 1.0
        // Until version 2.8 the list was also refreshed every six hours. Android remembers that, so it has to be told to stop.
        app.getSystemService(JobScheduler::class.java).cancelAll()
        scope.launch { lock.withLock { load() } }
        // Everything that uses the internet happens only while the app is on the screen.
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) { open = true; network.registerDefaultNetworkCallback(online) }
            override fun onStop(owner: LifecycleOwner) { open = false; network.unregisterNetworkCallback(online); checking?.cancel(); Health.save() }
        })
    }

    /** Whether the app is on the screen. */
    @Volatile var open = false
        private set
    private var complete = true
    private var checking: Job? = null

    /** Reconnects by itself as soon as the internet is back. */
    private val online = object : ConnectivityManager.NetworkCallback() {
        private var working = false
        override fun onAvailable(n: Network) { scope.launch { refresh() } }
        override fun onCapabilitiesChanged(n: Network, now: NetworkCapabilities) {
            val before = working
            working = now.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            if (working && !before) scope.launch { refresh() } // the Wi-Fi was there all along, now its internet is too
        }
    }

    /** Whether the internet really answers. With only a Wi-Fi that has none, every channel would look dead. */
    fun online() = network.getNetworkCapabilities(network.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
    fun byKey(keys: List<String>, hindi: List<Channel> = channels.value, others: Map<String, List<Channel>> = elsewhere.value): List<Channel> {
        val map = HashMap<String, Channel>()
        for (list in listOf(hindi) + others.values) Catalog.best(list, Health::rank).forEach { map.getOrPut(it.key) { it } }
        return keys.mapNotNull { map[it] }
    }

    /** The list that [c] is in. */
    fun alongside(c: Channel): List<Channel> = if (c.place == null) channels.value else elsewhere.value[c.place].orEmpty()

    /** At most every ten minutes, unless the person asks for it [now]. */
    suspend fun refresh(now: Boolean = false) = lock.withLock {
        if (all.value.hindi.isEmpty()) load()
        var world = false
        if (now || !complete || status.value != Status.FRESH || System.currentTimeMillis() - lastCheck >= EVERY) {
            status.value = Status.CHECKING
            try {
                if (listOf(HINDI, GUJARATI_LIST, MAITHILI_LIST).map { fetch(it) }.any { it }) publish()
                world = now || !Store.option("dataSaver", false)
            } catch (e: Exception) {
                status.value = Status.OFFLINE
                return@withLock
            }
        }
        // Goes on where it was stopped when the app was left.
        checking?.cancel()
        if (open) checking = scope.launch { Health.check(channels.value + elsewhere.value.filterKeys { it != WORLD && it != OWN }.values.flatten()) }
        if (world) for (link in Mine.lists) try { if (fetch(own(link))) publish() } catch (e: Exception) { } // the one from last time stays
        // Last, because it is long. Without it the world channels from last time stay, and the next visit tries again.
        complete = !world || try { if (fetch(WORLD_LIST)) publish(); true } catch (e: Exception) { false }
        if (status.value == Status.CHECKING) { lastCheck = System.currentTimeMillis(); status.value = Status.FRESH }
    }

    private fun read(file: String) = File(app.filesDir, file).let { if (it.exists()) it.inputStream() else app.assets.open(file) }

    /** The short lists are on the screen before the long one is read. */
    private fun load() {
        for (source in listOf(HINDI, GUJARATI_LIST, MAITHILI_LIST)) lists[source] = parse(source)
        for (source in Mine.lists.map(::own)) runCatching { lists[source] = parse(source) }
        publish()
        lists[WORLD_LIST] = parse(WORLD_LIST)
        publish()
    }

    private fun parse(source: Source) = read(source.file).bufferedReader().useLines { M3u.parse(it) }

    private fun publish() {
        fun list(source: Source) = lists[source].orEmpty()
        val own = Mine.lists.flatMap { list(own(it)) }.filter { it.url.startsWith("http") }.distinctBy { it.url }.map { it.copy(place = OWN) }
        all.value = Lists(Catalog.order(list(HINDI)), mapOf(OWN to own) + Catalog.elsewhere(list(HINDI), list(GUJARATI_LIST), list(MAITHILI_LIST), list(WORLD_LIST)))
        show()
        elsewhere.value.values.forEach { all -> all.forEach { it.plain; it.sound } } // so the first search is quick
    }

    /** Takes out what the person has hidden; after every change of that. */
    @Synchronized fun show() {
        val own = Mine.channels.toSet() - Mine.hidden.toSet()
        // All of their own channels can be gone from the lists one day. An empty app would help nobody, so then everything is shown.
        val only = Options.onlyMine && (sequenceOf(all.value.hindi) + all.value.elsewhere.values).any { list -> list.any { it.key in own } }
        fun shown(channels: List<Channel>) = Arrange.shown(channels, Mine.channels, Mine.hidden, only)
        channels.value = shown(all.value.hindi)
        elsewhere.value = all.value.elsewhere.mapValues { shown(it.value) }
    }

    /** Adds the list at [link] and tells how many channels it has; 0 when it is no list of channels. Throws when the link does not answer. */
    suspend fun add(link: String): Int = lock.withLock {
        val source = own(link)
        try { fetch(source) } catch (e: NotAList) { return 0 }
        if (link !in Mine.lists) Mine.lists += link
        publish()
        lists[source].orEmpty().count { it.url.startsWith("http") }
    }

    suspend fun remove(link: String) {
        Mine.lists -= link
        lock.withLock { own(link).let { lists -= it; File(app.filesDir, it.file).delete(); Store.setEtag(it.file, null) }; publish() }
    }

    fun size(link: String) = lists[own(link)]?.size ?: 0

    private class NotAList : Exception()

    /** Java follows a link that leads on to another one, but not from http to https, as most short links do. Only web links get through the cast. None leads on to a device at home, unless [link] is there itself. */
    fun connect(link: String, prepare: HttpURLConnection.() -> Unit): HttpURLConnection {
        var url = URL(link)
        val home = runCatching { AtHome.refuse(link) }.isFailure
        repeat(10) {
            val http = (url.openConnection() as HttpURLConnection).apply { connectTimeout = 15000; readTimeout = 30000; instanceFollowRedirects = false; prepare() }
            val next = if (http.responseCode in listOf(301, 302, 303, 307, 308)) http.getHeaderField("Location") else null
            if (next == null) return http
            http.disconnect()
            url = URL(url, next)
            if (!home) AtHome.refuse(url.toString())
        }
        error("led on too often")
    }

    /** Downloads the list only when it changed. A broken or cut-off reply never replaces a good list. */
    private suspend fun fetch(source: Source): Boolean = withContext(Dispatchers.IO) {
        val http = connect(source.link) { Store.etag(source.file)?.let { setRequestProperty("If-None-Match", it) } }
        try {
            if (http.responseCode == 304) return@withContext false
            check(http.responseCode == 200) { "HTTP ${http.responseCode}" }
            val text = StringBuilder()
            http.inputStream.bufferedReader().use { reader ->
                val part = CharArray(1 shl 15)
                while (true) {
                    val n = reader.read(part)
                    if (n < 0) break
                    check(open) { "the app was left" } // nothing is downloaded in the background
                    check(text.length < LONGEST) { "too long" } // it would not fit in a television's memory
                    text.append(part, 0, n)
                }
            }
            val channels = M3u.parse(text.lineSequence())
            if (source.link.startsWith(BASE)) check(text.startsWith("#EXTM3U") && channels.size >= source.atLeast) { "incomplete list" }
            else if ("#EXT-X-" in text || channels.none { it.url.startsWith("http") }) throw NotAList() // the first is a single channel
            val temp = File(app.filesDir, "${source.file}.new")
            temp.writeText(text.toString())
            check(temp.renameTo(File(app.filesDir, source.file)))
            Store.setEtag(source.file, http.getHeaderField("ETag"))
            lists[source] = channels
            true
        } finally { http.disconnect() }
    }
}
