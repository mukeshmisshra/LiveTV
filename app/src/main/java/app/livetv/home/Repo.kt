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
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

class App : Application(), ImageLoaderFactory {
    override fun onCreate() {
        super.onCreate()
        TV = packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
        Store.init(this); Health.init(this); Repo.start(this)
    }
    override fun newImageLoader() = ImageLoader.Builder(this).respectCacheHeaders(false).build()
}

/** The channel lists: shown from the phone at once, then brought in step with iptv-org each time the app is opened. Nothing runs while it is closed. */
object Repo {
    enum class Status { CHECKING, FRESH, OFFLINE }

    private const val BASE = "https://iptv-org.github.io/iptv/"
    private class Source(val path: String, val file: String, val atLeast: Int)
    private val HINDI = Source("languages/hin.m3u", "hindi.m3u", 50)
    private val GUJARATI_LIST = Source("languages/guj.m3u", "gujarati.m3u", 1)
    private val MAITHILI_LIST = Source("languages/mai.m3u", "maithili.m3u", 1)
    private val WORLD_LIST = Source("index.m3u", "world.m3u", 3000) // about 2.5 MB, the others are tiny
    private const val EVERY = 10 * 60_000L

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    /** Hindi only. The slides, the popular channels and all ordinary categories come from here. */
    val channels = MutableStateFlow<List<Channel>>(emptyList())
    /** The other channels, by the one category each of them is shown in. */
    val elsewhere = MutableStateFlow<Map<String, List<Channel>>>(emptyMap())
    private val lists = HashMap<Source, List<Channel>>()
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
            override fun onStart(owner: LifecycleOwner) { open = true; Updates.news = Updates.waiting; network.registerDefaultNetworkCallback(online) }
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
    fun byKey(keys: List<String>): List<Channel> {
        val map = HashMap<String, Channel>()
        for (list in listOf(channels.value) + elsewhere.value.values) Catalog.best(list, Health::rank).forEach { map.getOrPut(it.key) { it } }
        return keys.mapNotNull { map[it] }
    }

    /** The list that [c] is in. */
    fun alongside(c: Channel): List<Channel> = if (c.place == null) channels.value else elsewhere.value[c.place].orEmpty()

    /** At most every ten minutes, unless the person asks for it [now]. */
    suspend fun refresh(now: Boolean = false) = lock.withLock {
        if (channels.value.isEmpty()) load()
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
        if (open) checking = scope.launch { Health.check(channels.value + elsewhere.value.filterKeys { it != WORLD }.values.flatten()) }
        // Last, because it is long. Without it the world channels from last time stay, and the next visit tries again.
        complete = !world || try { if (fetch(WORLD_LIST)) publish(); true } catch (e: Exception) { false }
        if (status.value == Status.CHECKING) { lastCheck = System.currentTimeMillis(); status.value = Status.FRESH }
    }

    private fun read(file: String) = File(app.filesDir, file).let { if (it.exists()) it.inputStream() else app.assets.open(file) }

    /** The short lists are on the screen before the long one is read. */
    private fun load() {
        for (source in listOf(HINDI, GUJARATI_LIST, MAITHILI_LIST)) lists[source] = parse(source)
        publish()
        lists[WORLD_LIST] = parse(WORLD_LIST)
        publish()
    }

    private fun parse(source: Source) = read(source.file).bufferedReader().useLines { M3u.parse(it) }

    private fun publish() {
        fun list(source: Source) = lists[source].orEmpty()
        channels.value = Catalog.order(list(HINDI))
        elsewhere.value = Catalog.elsewhere(list(HINDI), list(GUJARATI_LIST), list(MAITHILI_LIST), list(WORLD_LIST))
        elsewhere.value.values.forEach { all -> all.forEach { it.plain; it.sound } } // so the first search is quick
    }

    /** Downloads the list only when it changed. A broken or cut-off reply never replaces a good list. */
    private suspend fun fetch(source: Source): Boolean = withContext(Dispatchers.IO) {
        val http = URL(BASE + source.path).openConnection() as HttpURLConnection
        try {
            http.connectTimeout = 15000; http.readTimeout = 30000
            Store.etag(source.file)?.let { http.setRequestProperty("If-None-Match", it) }
            if (http.responseCode == 304) return@withContext false
            check(http.responseCode == 200) { "HTTP ${http.responseCode}" }
            val text = StringBuilder()
            http.inputStream.bufferedReader().use { reader ->
                val part = CharArray(1 shl 15)
                while (true) {
                    val n = reader.read(part)
                    if (n < 0) break
                    check(open) { "the app was left" } // nothing is downloaded in the background
                    text.append(part, 0, n)
                }
            }
            val channels = M3u.parse(text.lineSequence())
            check(text.startsWith("#EXTM3U") && channels.size >= source.atLeast) { "incomplete list" }
            val temp = File(app.filesDir, "${source.file}.new")
            temp.writeText(text.toString())
            check(temp.renameTo(File(app.filesDir, source.file)))
            Store.setEtag(source.file, http.getHeaderField("ETag"))
            lists[source] = channels
            true
        } finally { http.disconnect() }
    }
}
