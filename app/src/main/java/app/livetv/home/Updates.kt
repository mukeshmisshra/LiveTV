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
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * New versions of the app itself, from its page on GitHub. Looked for when the app is opened, never in the background,
 * and installed only when the person taps Update. A release has to be tagged v3.6 and carry the file LiveTV-3.6.apk.
 */
object Updates {
    enum class Step { IDLE, CHECKING, LATEST, OFFLINE, READY, LOADING, FAILED }

    private const val RELEASES = "https://github.com/mukeshmisshra/LiveTV/releases"
    private const val EVERY = 60 * 60_000L

    var step by mutableStateOf(Step.IDLE)
        private set
    /** The newer version that was found. */
    var version by mutableStateOf("")
        private set
    var percent by mutableIntStateOf(0)
        private set
    /** Whether to say it on the screen: for a moment each time the app is opened. After that only the dot at Settings stays. */
    var news by mutableStateOf(false)
    val waiting get() = step == Step.READY || step == Step.LOADING || step == Step.FAILED
    private var lastCheck = 0L

    fun mine(context: Context): String = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()

    /** At most once an hour, unless the person asks for it [now]. */
    fun check(context: Context, now: Boolean = false) {
        if (waiting || step == Step.CHECKING || !now && System.currentTimeMillis() - lastCheck < EVERY) return
        step = Step.CHECKING
        Repo.scope.launch(Dispatchers.IO) {
            step = try {
                val found = latest()
                lastCheck = System.currentTimeMillis()
                if (found != null && newer(found, mine(context))) { version = found; news = true; Step.READY }
                else { folder(context).deleteRecursively(); Step.LATEST } // the file of an update that is already installed
            } catch (e: Exception) { if (now) Step.OFFLINE else Step.IDLE }
        }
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

    /** Downloads the new version and hands it to Android, which asks the person and refuses a file that is not signed like this app. */
    fun install(context: Context) {
        if (step != Step.READY && step != Step.FAILED) return
        percent = 0; step = Step.LOADING
        val app = context.applicationContext
        Repo.scope.launch(Dispatchers.IO) {
            step = try {
                val file = File(folder(app).apply { mkdirs() }, "LiveTV-$version.apk")
                if (!good(app, file)) { download(file); check(good(app, file)) { "not a newer Live TV" } }
                app.startActivity(Intent(Intent.ACTION_VIEW)
                    .setDataAndType(FileProvider.getUriForFile(app, "${app.packageName}.update", file), "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
                Step.READY // still offered if the person says no
            } catch (e: Exception) { Step.FAILED }
        }
    }

    private fun download(file: File) {
        val http = URL("$RELEASES/download/v$version/${file.name}").openConnection() as HttpURLConnection
        try {
            http.connectTimeout = 15000; http.readTimeout = 30000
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

    /** Whether [file] is complete, this same app, signed with the same key and newer than what is installed. If not, it is downloaded again. */
    @Suppress("DEPRECATION") // the newer way to read the key needs Android 9
    private fun good(context: Context, file: File): Boolean {
        val packages = context.packageManager
        val new = (if (file.exists()) packages.getPackageArchiveInfo(file.path, PackageManager.GET_SIGNATURES) else null) ?: return false
        val old = packages.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
        return new.packageName == context.packageName && new.signatures.contentEquals(old.signatures) &&
            PackageInfoCompat.getLongVersionCode(new) > PackageInfoCompat.getLongVersionCode(old)
    }
}

/** What the Update button does. The first time, Android wants the person to allow this app to install its updates. */
@Composable
private fun updateButton(): () -> Unit {
    val context = LocalContext.current
    fun allowed() = Build.VERSION.SDK_INT < 26 || context.packageManager.canRequestPackageInstalls()
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { if (allowed()) Updates.install(context) }
    return {
        if (allowed()) Updates.install(context) else {
            Toast.makeText(context, say("Turn on Live TV here, then go back", "यहाँ Live TV को चालू करें, फिर वापस जाएँ", "एतय Live TV केँ चालू करू, फेर वापस जाउ"), Toast.LENGTH_LONG).show()
            runCatching { permission.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))) }
        }
    }
}

/** A small strip over the top of the screen; nothing moves aside for it. On a television it is only read: the remote stays where it is. */
@Composable
fun UpdateNotice(modifier: Modifier, open: () -> Unit) {
    val now = Updates.news && !opening
    if (now) LaunchedEffect(Unit) { delay(3_000); Updates.news = false }
    AnimatedVisibility(now, modifier, fadeIn() + slideInVertically(), fadeOut() + slideOutVertically()) {
        Row(Modifier.clip(CircleShape).background(Ink.button).then(if (TV) Modifier else Modifier.clickable(onClick = open)).heightIn(min = 48.dp).padding(horizontal = 20.dp, vertical = 6.dp).semantics { liveRegion = LiveRegionMode.Polite },
            Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Box(Modifier.size(14.dp).background(Ink.accent, CircleShape).border(2.dp, Color.White, CircleShape))
            Words(say("New version ${Updates.version} is in Settings", "नया वर्ज़न ${Updates.version} सेटिंग में है", "नव वर्ज़न ${Updates.version} सेटिंग मे अछि"), 18.sp, Color.White, modifier = Modifier.weight(1f, fill = false))
        }
    }
}

/** A red dot at the top right corner: something new is waiting here. */
@Composable
fun Modifier.dot(on: Boolean): Modifier {
    if (!on) return this
    val red = Ink.accent
    return drawWithContent {
        drawContent()
        val at = Offset(size.width, 4.dp.toPx())
        drawCircle(Color.White, 9.dp.toPx(), at); drawCircle(red, 7.dp.toPx(), at)
    }
}

@Composable
fun UpdateNow(modifier: Modifier = Modifier) {
    val loading = Updates.step == Updates.Step.LOADING
    if (Updates.step == Updates.Step.FAILED) Words(say("It did not work. Please try again.", "अपडेट नहीं हो पाया। फिर से कोशिश करें।", "अपडेट नहि भऽ सकल। फेर सँ कोशिश करू।"), 18.sp, Ink.red, bold = false)
    BigButton(if (loading) say("Downloading… ${Updates.percent}%", "डाउनलोड हो रहा है… ${Updates.percent}%", "डाउनलोड भऽ रहल अछि… ${Updates.percent}%") else say("Update", "अपडेट करें", "अपडेट करू"), Ink.accent, enabled = !loading, modifier = modifier, tap = updateButton())
}
