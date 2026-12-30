package app.livetv.home

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.*

@OptIn(UnstableApi::class)
class PlayerActivity : ComponentActivity(), Player.Listener {
    // What the screen shows.
    private var name by mutableStateOf("")
    private var controls by mutableStateOf(true)
    private var loading by mutableStateOf(false)
    private var problem by mutableStateOf<String?>(null)
    private var seconds by mutableIntStateOf(0) // until the next channel starts by itself; 0 = it does not
    private var paused by mutableStateOf(false) // only with the remote
    private var asleep by mutableStateOf(false) // stopped because nobody touched the screen for hours
    private var note by mutableStateOf<String?>(null)
    private var video: PlayerView? = null

    private var player: ExoPlayer? = null
    private val scope = MainScope()
    private var hideControls: Job? = null
    private var waiting: Job? = null
    private var hideNote: Job? = null
    private var falling: Job? = null
    private var index = 0
    private var tries = 0
    private var forceHls = false
    private var skipped = 0
    private var failedOffline = false
    private var watching: Pair<String, Long>? = null // the channel on screen and since when
    private var version: Channel? = null // set when the listed link failed and another one of the same channel is used
    private val tried = HashSet<String>()
    private val channel get() = version ?: queue[index]

    private val network = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(n: Network, now: NetworkCapabilities) { if (now.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) runOnUiThread { if (failedOffline) play() } }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        if (queue.isEmpty()) { finish(); return } // Android restarted the app in the background
        index = (state?.getInt("index") ?: intent.getIntExtra("index", 0)).coerceIn(queue.indices)
        setContent { LiveTvTheme { Screen() } }
    }

    override fun onStart() {
        super.onStart()
        if (queue.isEmpty()) return
        getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(network)
        play(); stayAwake()
    }

    // The home screen comes up before onStop, and it should already know what was watched.
    override fun onPause() {
        val still = watching?.first
        countWatched()
        if (still != null) watching = still to SystemClock.elapsedRealtime()
        super.onPause()
    }

    override fun onStop() {
        if (queue.isNotEmpty()) getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(network)
        waiting?.cancel(); falling?.cancel(); release(); Health.save()
        super.onStop()
    }

    override fun onDestroy() { scope.cancel(); super.onDestroy() }
    override fun onSaveInstanceState(out: Bundle) { super.onSaveInstanceState(out); out.putInt("index", index) }

    override fun onWindowFocusChanged(focus: Boolean) {
        super.onWindowFocusChanged(focus)
        @Suppress("DEPRECATION")
        if (focus) window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
    }

    /** On a television: the remote changes and stops the channel, as on any television. Buttons on the screen appear only when there is a problem. */
    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        val press = if (TV) pressOf(e.keyCode) else null
        if (press == null || problem != null && (press == Press.PAUSE || press == Press.SHOW)) return super.dispatchKeyEvent(e)
        if (e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0) {
            onUserInteraction()
            when (press) {
                Press.NEXT -> { skipped = 0; go(1) }
                Press.PREVIOUS -> { skipped = 0; go(-1) }
                Press.PAUSE -> pause()
                Press.SHOW -> showControls(true)
            }
        }
        return true
    }

    /** Goes on with what is on now, not with what was on when it was stopped. */
    private fun pause() {
        player?.run { if (playWhenReady) pause() else { seekToDefaultPosition(); play() }; paused = !playWhenReady }
        showControls(true)
    }

    override fun onUserInteraction() { super.onUserInteraction(); stayAwake() }

    /** Every touch starts the hours again. */
    private fun stayAwake() {
        falling?.cancel()
        if (Options.sleepAfter > 0) falling = scope.launch {
            delay(Options.sleepAfter * hour)
            report(if (TV) say("Stopped because nobody used the remote", "काफ़ी देर से किसी ने रिमोट नहीं दबाया, इसलिए चैनल बंद हुआ", "बहुत देर सँ केओ रिमोट नहि दबौलक, तेँ चैनल बंद भेल")
                else say("The TV stopped because nobody touched the screen", "काफ़ी देर से किसी ने स्क्रीन नहीं छुई, इसलिए टीवी बंद हुआ", "बहुत देर सँ केओ स्क्रीन नहि छूलक, तेँ टीवी बंद भेल"), autoNext = false)
            asleep = true
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) // so the phone's screen goes off too
        }
    }

    private fun go(step: Int) { index = Math.floorMod(index + step, queue.size); play() }

    private fun play() { asleep = false; window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); version = null; tried.clear(); playVersion() }

    private fun playVersion() {
        tried += channel.url
        tries = 0; forceHls = false; failedOffline = false
        name = channel.name
        problem = null; seconds = 0
        showControls(true)
        if (channel.url.startsWith("http")) start()
        else { release(); report(if (vlc) say("This channel plays in the VLC app", "यह चैनल VLC ऐप में चलता है", "ई चैनल VLC ऐप मे चलैत अछि") else say("This channel cannot play here", "यह चैनल यहाँ नहीं चल सकता", "ई चैनल एतय नहि चलि सकैत अछि"), autoNext = !vlc && queue.size > 1 && skipped < 4) }
    }

    private fun start() {
        release()
        loading = true; paused = false
        // As sharp as the screen: a television shows 1080p, the phone 720p; anything more only burns mobile data.
        player = Streams.player(this, channel, if (TV) 1920 else 1280, if (TV) 1080 else 720, forceHls).also { p ->
            p.setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
            p.setHandleAudioBecomingNoisy(true)
            p.addListener(this)
            video?.player = p
            p.prepare()
        }
        waiting?.cancel()
        waiting = scope.launch { delay(20_000); failed(say("This channel is not playing right now", "यह चैनल अभी नहीं चल रहा", "ई चैनल एखन नहि चलि रहल अछि")) }
    }

    /** Counts the time a channel really played, for the slides on the home screen. */
    override fun onIsPlayingChanged(playing: Boolean) {
        if (playing) watching = channel.key to SystemClock.elapsedRealtime() else countWatched()
    }
    private fun countWatched() {
        watching?.let { (key, since) -> Store.addMinutes(key, (SystemClock.elapsedRealtime() - since) / 60_000.0) }
        watching = null
    }

    private fun release() { countWatched(); video?.player = null; player?.release(); player = null }

    override fun onPlaybackStateChanged(state: Int) {
        when (state) {
            Player.STATE_READY -> {
                waiting?.cancel(); skipped = 0; tries = 0
                loading = false
                Health.mark(channel, true); Store.watched(channel)
                showControls(true)
            }
            Player.STATE_BUFFERING -> if (problem == null) {
                loading = true
                if (waiting?.isActive != true) waiting = scope.launch { delay(20_000); failed(say("This channel has stopped", "यह चैनल रुक गया है", "ई चैनल रुकि गेल अछि")) }
            }
            Player.STATE_ENDED -> failed(say("This channel has gone off air", "यह चैनल बंद हो गया है", "ई चैनल बंद भऽ गेल अछि"))
            else -> Unit
        }
    }

    override fun onPlayerError(error: PlaybackException) {
        when {
            error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW -> player?.run { seekToDefaultPosition(); prepare() }
            !Repo.online() -> { failedOffline = true; report(say("No internet connection.\nThe channel will start by itself when it is back.", "इंटरनेट नहीं है।\nआते ही चैनल अपने आप चल जाएगा।", "इंटरनेट नहि अछि।\nअबिते चैनल अपने चलि जायत।"), autoNext = false) }
            // Links without a clear file type are usually HLS too.
            error.errorCode in 3000..3999 && !forceHls && !channel.url.contains(".m3u8") -> { forceHls = true; start() }
            error.errorCode in 2000..2002 && tries < 2 -> { tries++; waiting?.cancel(); waiting = scope.launch { delay(1500); start() } }
            else -> {
                val code = (error.cause as? HttpDataSource.InvalidResponseCodeException)?.responseCode
                failed(if (code == 403 || code == 451) say("This channel cannot play here", "यह चैनल यहाँ नहीं चल सकता", "ई चैनल एतय नहि चलि सकैत अछि") else say("This channel is off air right now", "यह चैनल अभी बंद है", "ई चैनल एखन बंद अछि"))
            }
        }
    }

    private fun failed(text: String) {
        Health.mark(channel, false)
        val other = Catalog.otherVersion(Repo.alongside(channel), channel, tried, Health::rank)
        if (other != null) { version = other; playVersion() }
        else report(text, autoNext = queue.size > 1 && skipped < 4)
    }

    /** Says plainly what happened, then moves on by itself so nobody is stuck on a dead channel. */
    private fun report(text: String, autoNext: Boolean) {
        waiting?.cancel(); release()
        loading = false; problem = text; seconds = 0
        showControls(true)
        if (autoNext) waiting = scope.launch {
            for (s in 6 downTo 1) { seconds = s; delay(1000) }
            skipped++; go(1)
        }
    }

    /** VLC is a spare player for those who have it; the app does not need it. */
    private val vlc by lazy { packageManager.getLaunchIntentForPackage("org.videolan.vlc") != null }

    private fun openInVlc() {
        waiting?.cancel(); seconds = 0
        val view = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(channel.url), "video/*").putExtra("title", channel.name)
        runCatching { startActivity(view.setPackage("org.videolan.vlc")) }
    }

    private fun showControls(show: Boolean) {
        hideControls?.cancel()
        controls = show
        if (show) hideControls = scope.launch { delay(7000); if (player?.isPlaying == true) controls = false }
    }

    /** Remembered for every channel until the picture is pinched back. */
    private fun fillScreen(on: Boolean) {
        Options.fill = on
        note = if (on) say("Full screen", "पूरी स्क्रीन", "पूरा स्क्रीन") else say("Normal size", "सामान्य आकार", "सामान्य आकार")
        hideNote?.cancel(); hideNote = scope.launch { delay(1500); note = null }
    }

    @Composable
    private fun Screen() = Box(Modifier.fillMaxSize().background(Color.Black).pinch(::fillScreen)) {
        AndroidView({ context -> PlayerView(context).apply { useController = false; setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER); player = this@PlayerActivity.player; video = this } }, Modifier.fillMaxSize()) {
            it.resizeMode = if (Options.fill) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT
        }
        if (!TV) Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null, onClickLabel = say("Show or hide the buttons", "बटन दिखाएँ या छिपाएँ", "बटन देखाउ वा नुकाउ")) { showControls(!(controls && player?.isPlaying == true)) })
        if (loading) Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(Modifier.size(64.dp), color = Color.White, strokeWidth = 6.dp)
            Label("$name\n${say("Starting…", "शुरू हो रहा है…", "शुरू भऽ रहल अछि…")}", 23, Modifier.padding(top = 12.dp))
        }
        note?.let { Label(it, 26, Modifier.align(Alignment.Center).background(Color(0xCC000000), RoundedCornerShape(18.dp)).padding(horizontal = 24.dp, vertical = 14.dp)) }
        problem?.let { text ->
            Column(Modifier.fillMaxSize().background(Color(0xE60F1B2D)).padding(top = if (TV) 27.dp else 84.dp, bottom = if (TV) 140.dp else 92.dp), Arrangement.Center, Alignment.CenterHorizontally) {
                Label(text, 26)
                if (seconds > 0) Label(say("Next channel starts in $seconds seconds", "अगला चैनल $seconds सेकंड में", "अगिला चैनल $seconds सेकंड मे"), 20)
                Row(Modifier.padding(top = 14.dp), Arrangement.spacedBy(14.dp)) {
                    Big(if (asleep) say("Keep watching", "देखते रहें", "देखैत रहू") else say("Try again", "फिर कोशिश करें", "फेर कोशिश करू"), Color(0xFF1B6E2D), Modifier.startHere(remember { Start() })) { skipped = 0; play() }
                    if (vlc && !asleep) Big(say("Play in VLC", "VLC में चलाएँ", "VLC मे चलाउ"), Color(0xFF8A4B00)) { openInVlc() }
                }
            }
        }
        if (controls && TV) Panel(Modifier.align(Alignment.BottomCenter))
        else if (controls) {
            Row(Modifier.fillMaxWidth().background(Color(0xB3000000)).padding(horizontal = 24.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Big("←  ${say("Back", "पीछे", "पाछाँ")}") { finish() }
                Label(name, 26, Modifier.weight(1f).padding(horizontal = 12.dp), lines = 1)
                Big(say("Home", "होम", "होम"), icon = R.drawable.ic_home) { MainActivity.home(this@PlayerActivity) }
            }
            Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color(0xB3000000)).padding(horizontal = 24.dp, vertical = 10.dp), Arrangement.spacedBy(16.dp)) {
                Big("◀  ${say("Previous", "पिछला", "पछिला")}", modifier = Modifier.weight(1f)) { skipped = 0; go(-1) }
                Big("${say("Next", "अगला", "अगिला")}  ▶", modifier = Modifier.weight(1f)) { skipped = 0; go(1) }
            }
        }
    }

    /** On a television: what is on, and which button of the remote does what. */
    @Composable
    private fun Panel(modifier: Modifier) = Row(modifier.fillMaxWidth().background(Color(0xF70B0E17)).padding(start = 48.dp, end = 48.dp, top = 22.dp, bottom = 27.dp), Arrangement.spacedBy(28.dp), Alignment.CenterVertically) {
        Logo(queue[index], Modifier.size(116.dp, 80.dp))
        Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
            if (paused) Words(say("Paused", "रुका हुआ", "रुकल अछि"), 20.sp, Color.White) else if (problem == null) LiveBadge()
            Words(name, 30.sp, Color.White, lines = 2)
        }
        Hint({ Sign("▲\n▼") }, say("Change\nchannel", "चैनल\nबदलें", "चैनल\nबदलू"))
        if (problem == null) Hint({ Sign("OK") }, if (paused) say("Play", "चलाएँ", "चलाउ") else say("Pause", "रोकें", "रोकू"))
        Hint({ Icon(painterResource(R.drawable.ic_back), null, Modifier.size(34.dp), tint = Color.White) }, say("Go\nback", "वापस\nजाएँ", "वापस\nजाउ"))
    }

    @Composable
    private fun Hint(button: @Composable () -> Unit, does: String) = Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(56.dp).border(3.dp, Color.White, CircleShape), Alignment.Center) { button() }
        Words(does, 20.sp, Color.White)
    }

    @Composable
    private fun Sign(text: String) = Text(text, color = Color.White, fontSize = 19.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)

    @Composable
    private fun Label(text: String, size: Int, modifier: Modifier = Modifier, lines: Int = 3) =
        Text(text, modifier, Color.White, fontSize = size.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = lines, overflow = TextOverflow.Ellipsis, lineHeight = (size * 1.3f).sp)

    @Composable
    private fun Big(text: String, color: Color = Ink.button, modifier: Modifier = Modifier, icon: Int? = null, tap: () -> Unit) =
        Surface(onClick = tap, modifier.ring(18.dp, Color.White), shape = RoundedCornerShape(18.dp), color = color) {
            Row(Modifier.heightIn(min = 64.dp).padding(horizontal = 22.dp), Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
                if (icon != null) Icon(painterResource(icon), null, Modifier.size(30.dp), tint = Color.White)
                Label(text, 21, lines = 1)
            }
        }

    companion object {
        var hour = 3_600_000L // the test app makes it short
        private var queue: List<Channel> = emptyList()
        fun open(context: Context, channels: List<Channel>, index: Int) {
            if (index !in channels.indices) return
            queue = channels
            context.startActivity(Intent(context, PlayerActivity::class.java).putExtra("index", index))
        }
    }
}
