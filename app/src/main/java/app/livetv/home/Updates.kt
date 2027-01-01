package app.livetv.home

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * New versions of the app itself, from its page on GitHub. Looked for when the app is opened, never in the background.
 * Once there is one, the app does nothing else until it is installed: it is downloaded at once, and Android asks the person before it installs it.
 * A release has to be tagged v3.6 and carry the file LiveTV-3.6.apk. What is new in it is in its own assets/news.txt.
 */
object Updates {
    enum class Step { IDLE, CHECKING, LATEST, OFFLINE, READY, LOADING, FAILED }

    private const val RELEASES = "https://github.com/mukeshmisshra/LiveTV/releases"
    private const val EVERY = 5 * 60_000L

    var step by mutableStateOf(Step.IDLE)
        private set
    /** The newer version that was found. */
    var version by mutableStateOf("")
        private set
    var percent by mutableIntStateOf(0)
        private set
    /** What is new in it, in the chosen language. */
    var news by mutableStateOf(emptyList<String>())
        private set
    /** Until it is installed, [UpdateScreen] is all there is to see. */
    val waiting get() = version.isNotEmpty()
    private var lastCheck = 0L

    fun mine(context: Context): String = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()

    /** At most every five minutes, unless the person asks for it [now] or is waiting for it. */
    fun check(context: Context, now: Boolean = false) {
        if (step == Step.CHECKING || step == Step.LOADING || step == Step.READY || !waiting && !now && System.currentTimeMillis() - lastCheck < EVERY) return
        step = Step.CHECKING
        val app = context.applicationContext
        Repo.scope.launch(Dispatchers.IO) {
            step = try {
                val found = latest()
                lastCheck = System.currentTimeMillis()
                if (found != null && newer(found, mine(app)) && load(app, found)) Step.READY
                else { version = ""; folder(app).deleteRecursively(); Step.LATEST } // the file of an update that is already installed
            } catch (e: Exception) { if (waiting) Step.FAILED else if (now) Step.OFFLINE else Step.IDLE }
        }
    }

    /** False if the release cannot be used here, because its file is missing or not signed like this app. Then nobody is made to wait for it. */
    private fun load(app: Context, found: String): Boolean {
        percent = 0; version = found; step = Step.LOADING
        val file = file(app)
        if (!good(app, file)) download(file)
        if (!good(app, file)) return false
        news = ZipFile(file).use { zip -> zip.getEntry("assets/news.txt")?.let { newsIn(zip.getInputStream(it).reader().readText(), Languages.CODES[Options.language]) } }.orEmpty()
        return true
    }

    /** The lines under the [language], or the English ones. The languages are apart by an empty line. */
    fun newsIn(text: String, language: String): List<String> {
        val all = text.trim().split("\n\n").map { it.lines() }.associate { it[0] to it.drop(1) }
        return all[language] ?: all["en"].orEmpty()
    }

    /** GitHub answers with the address of the newest release. Unlike its API, this has no limit per hour. */
    private fun latest(): String? {
        val http = URL("$RELEASES/latest").openConnection() as HttpURLConnection
        try {
            http.instanceFollowRedirects = false
            http.connectTimeout = 15000; http.readTimeout = 15000
            check(http.responseCode in 300..399) { "HTTP ${http.responseCode}" }
            return versionIn(http.getHeaderField("Location"))
        } finally { http.disconnect() }
    }

    fun versionIn(address: String?): String? = address?.let { Regex("""/releases/tag/v?(\d+(?:\.\d+)*)$""").find(it)?.groupValues?.get(1) }

    fun newer(found: String, mine: String): Boolean {
        fun parts(v: String) = v.split('.').map { it.toIntOrNull() ?: 0 }
        val a = parts(found); val b = parts(mine)
        for (i in 0 until maxOf(a.size, b.size)) { val d = a.getOrElse(i) { 0 } - b.getOrElse(i) { 0 }; if (d != 0) return d > 0 }
        return false
    }

    private fun folder(context: Context) = File(context.cacheDir, "update")
    private fun file(context: Context) = File(folder(context).apply { mkdirs() }, "LiveTV-$version.apk")

    /** Hands the new version to Android, which asks the person and refuses a file that is not signed like this app. */
    fun install(context: Context) {
        runCatching {
            check(file(context).exists()) { "Android emptied the cache" }
            context.startActivity(Intent(Intent.ACTION_VIEW)
                .setDataAndType(FileProvider.getUriForFile(context, "${context.packageName}.update", file(context)), "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure { step = Step.FAILED }
    }

    private fun download(file: File) {
        val http = URL("$RELEASES/download/v$version/${file.name}").openConnection() as HttpURLConnection
        try {
            http.connectTimeout = 15000; http.readTimeout = 30000
            if (http.responseCode == 404) return // the release carries no such file
            check(http.responseCode == 200) { "HTTP ${http.responseCode}" }
            val size = http.contentLength
            var done = 0L
            http.inputStream.use { from ->
                file.outputStream().use { to ->
                    val part = ByteArray(1 shl 16)
                    while (true) {
                        val n = from.read(part)
                        if (n < 0) break
                        check(Repo.open) { "the app was left" } // nothing is downloaded in the background
                        to.write(part, 0, n)
                        done += n
                        if (size > 0) percent = (done * 100 / size).toInt()
                    }
                }
            }
            check(size <= 0 || done == size.toLong()) { "cut off" }
        } finally { http.disconnect() }
    }

    /** Whether [file] is complete, this same app, signed with the same key and newer than what is installed. */
    @Suppress("DEPRECATION") // the newer way to read the key needs Android 9
    private fun good(context: Context, file: File): Boolean {
        val packages = context.packageManager
        val new = (if (file.exists()) packages.getPackageArchiveInfo(file.path, PackageManager.GET_SIGNATURES) else null) ?: return false
        val old = packages.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
        return new.packageName == context.packageName && new.signatures.contentEquals(old.signatures) &&
            PackageInfoCompat.getLongVersionCode(new) > PackageInfoCompat.getLongVersionCode(old)
    }
}

private fun allowed(context: Context) = Build.VERSION.SDK_INT < 26 || context.packageManager.canRequestPackageInstalls()

/** All there is to see when a newer version was found. Going back leaves the app. */
@Composable
fun UpdateScreen() {
    val context = LocalContext.current
    val step = Updates.step
    val start = remember { Start() }
    // The first time, Android wants the person to allow this app to install its updates.
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { if (allowed(context)) Updates.install(context) }
    // Once by itself. Someone who said no there finds the button here.
    if (step == Updates.Step.READY) LaunchedEffect(Unit) { if (allowed(context)) Updates.install(context) }
    // A dark screen would stop the download.
    val awake = if (step == Updates.Step.LOADING) Modifier.keepScreenOn() else Modifier
    val place = remember { FocusRequester() }
    Box(awake.fillMaxSize().neverLost(place).background(Ink.page), Alignment.Center) {
        Column(Modifier.widthIn(max = 720.dp).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = TOP), Arrangement.spacedBy(14.dp)) {
            Words(say("Version {0} is here", "वर्ज़न {0} आ गया है", "वर्ज़न {0} आबि गेल अछि", Updates.version), 30.sp)
            Words(say("Update the app to go on watching.", "आगे देखने के लिए ऐप को अपडेट करें।", "आगाँ देखबाक लेल ऐप केँ अपडेट करू।"), 21.sp, Ink.soft, bold = false)
            if (step == Updates.Step.FAILED) Announce(say("It did not work. Please try again.", "अपडेट नहीं हो पाया। फिर से कोशिश करें।", "अपडेट नहि भऽ सकल। फेर सँ कोशिश करू।"))
            if (step == Updates.Step.FAILED) Words(say("It did not work. Please try again.", "अपडेट नहीं हो पाया। फिर से कोशिश करें।", "अपडेट नहि भऽ सकल। फेर सँ कोशिश करू।"), 19.sp, Ink.red, bold = false)
            val busy = step == Updates.Step.LOADING || step == Updates.Step.CHECKING
            // Never switched off: a remote would lose its place.
            BigButton(if (busy) say("Downloading… {0}%", "डाउनलोड हो रहा है… {0}%", "डाउनलोड भऽ रहल अछि… {0}%", Updates.percent) else say("Update", "अपडेट करें", "अपडेट करू"), if (busy) Ink.button else Ink.accent, modifier = Modifier.focusRequester(place).startHere(start)) {
                if (step == Updates.Step.FAILED) Updates.check(context, now = true)
                else if (step == Updates.Step.READY && allowed(context)) Updates.install(context)
                else if (step == Updates.Step.READY) {
                    Toast.makeText(context, say("Turn on Live TV here, then go back", "यहाँ Live TV को चालू करें, फिर वापस जाएँ", "एतय Live TV केँ चालू करू, फेर वापस जाउ"), Toast.LENGTH_LONG).show()
                    // Without that page Android's installer says itself what to allow.
                    runCatching { permission.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))) }.onFailure { Updates.install(context) }
                }
            }
            if (Updates.news.isNotEmpty()) Card(say("What is new", "नया क्या है", "नव की अछि")) { for (line in Updates.news) Words("•  $line", 19.sp, bold = false) }
        }
    }
}
