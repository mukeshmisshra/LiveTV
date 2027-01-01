package app.livetv.home

import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import android.util.Rational
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.annotation.OptIn
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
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
    private var paused by mutableStateOf(false)
    private var index by mutableIntStateOf(0)
    private var asleep by mutableStateOf(false) // stopped because nobody touched the screen for hours
    private var note by mutableStateOf<String?>(null)
    private var video: PlayerView? = null

    private var player: ExoPlayer? = null
    private val scope = MainScope()
    private var hideControls: Job? = null
    private var waiting: Job? = null
    private var hideNote: Job? = null
    private var falling: Job? = null
    private var tries = 0
    private var forceHls = false
    private var skipped = 0
    private var failedOffline = false
    private var watching: Pair<String, Long>? = null // the channel on screen and since when
    private var version: Channel? = null // set when the listed link failed and another one of the same channel is used
    private val tried = HashSet<String>()
    private var queue = asked
    private val channel get() = version ?: queue[index]
    private var leaving = false // for the home screen of the app: no small window then
    private var listening = false // the phone's screen is off and the sound goes on
    private var session: MediaSession? = null // the buttons on the locked phone, in the small window and on headphones

    private val network = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(n: Network, now: NetworkCapabilities) { if (now.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) runOnUiThread { if (failedOffline) play() } }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        if (queue.isEmpty()) { finish(); return } // Android restarted the app in the background
        index = (state?.getInt("index") ?: intent.getIntExtra("index", 0)).coerceIn(queue.indices)
        open = this
        if (!TV) session = MediaSession(this, "Live TV").apply { setCallback(buttons) }
        setContent { LiveTvTheme { Screen() } }
    }

    /** Another channel was chosen while this one was in the small window, or someone tapped the notification. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (!intent.hasExtra("index") || asked.isEmpty()) return
        queue = asked
        index = intent.getIntExtra("index", 0).coerceIn(queue.indices)
        skipped = 0; play()
    }

    private val buttons = object : MediaSession.Callback() {
        /** Nothing starts again after the channel was left. */
        private fun press(does: () -> Unit) { if (listening || lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) { skipped = 0; does() } }
        override fun onPlay() = press { if (player == null) play() else if (player?.playWhenReady == false) pause() }
        override fun onPause() = press { if (player?.playWhenReady == true) pause() }
        override fun onSkipToNext() = press { go(1) }
        override fun onSkipToPrevious() = press { go(-1) }
        override fun onStop() = finish()
        override fun onCustomAction(action: String, extras: Bundle?) = finish()
    }

    /** What the buttons outside the app show. Without a player there is a message on the screen, and Play tries again. */
    private fun tell() {
        session?.run {
            val p = player
            val state = if (p == null) PlaybackState.STATE_STOPPED else if (!p.playWhenReady) PlaybackState.STATE_PAUSED else if (loading) PlaybackState.STATE_BUFFERING else PlaybackState.STATE_PLAYING
            setPlaybackState(PlaybackState.Builder().setState(state, PlaybackState.PLAYBACK_POSITION_UNKNOWN, 1f)
                .setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_STOP or if (queue.size > 1) PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS else 0)
                .addCustomAction("stop", say("Stop", "बंद करें", "बंद करू"), R.drawable.ic_stop).build())
            setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, name).putString(MediaMetadata.METADATA_KEY_ARTIST, "Live TV").build())
            isActive = true
            if (canListen) SoundService.update()
        }
        // From Android 12 on the system itself makes the window when someone leaves the app.
        if (shrinks && Build.VERSION.SDK_INT >= 31) setPictureInPictureParams(shape().setAutoEnterEnabled(plays).build())
    }

    // https://developer.android.com/develop/ui/views/picture-in-picture
    private val shrinks by lazy { Options.window && canShrink(this) }
    private val plays get() = player?.playWhenReady == true && !leaving
    @RequiresApi(26) private fun shape() = PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9))

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (shrinks && plays && !isFinishing && Build.VERSION.SDK_INT in 26..30) enterPictureInPictureMode(shape().build())
    }

    override fun onPictureInPictureModeChanged(now: Boolean, screen: Configuration) {
        super.onPictureInPictureModeChanged(now, screen)
        small = now
        if (!now && lifecycle.currentState == Lifecycle.State.CREATED) finish() // closed with its cross, not made large again
        else if (!now) showControls(true)
    }

    override fun onStart() {
        super.onStart()
        if (queue.isEmpty()) return
        session?.let { if (canListen && Options.sound) SoundService.start(this, it) }
        if (listening) { listening = false; picture(true); return }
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
        if (queue.isNotEmpty()) {
            listening = canListen && Options.sound && plays && !isFinishing && !getSystemService(PowerManager::class.java).isInteractive
            if (listening) picture(false) else stop()
        }
        super.onStop()
    }

    private fun stop() {
        getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(network)
        waiting?.cancel(); falling?.cancel(); release(); Health.save()
        session?.isActive = false
        if (canListen) session?.let(SoundService::stop)
    }

    /** Without the picture the phone has nothing to decode or to draw. */
    private fun picture(on: Boolean) { player?.run { trackSelectionParameters = trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, !on).build() } }

    override fun onDestroy() {
        if (listening) { listening = false; stop() }
        session?.release(); small = false
        if (open === this) open = null
        scope.cancel(); super.onDestroy()
    }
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
        player?.run { if (playWhenReady) pause() else { seekToDefaultPosition(); play() } }
        showControls(true, 10_000)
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
            if (canListen && listening) session?.let(SoundService::stop)
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) // so the phone's screen goes off too
        }
    }

    private fun near(step: Int) = Math.floorMod(index + step, queue.size)
    private fun go(step: Int) { index = near(step); play() }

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
        // As sharp as the screen, unless something else was chosen: a television shows 1080p, the phone 720p; anything more only burns mobile data.
        // A fifth more than was chosen still counts: many channels have 504, 540 or 576 lines instead of 480, and next to nothing below.
        val lines = if (Options.quality > 0) Options.quality * 6 / 5 else if (TV) 1080 else 720
        player = Streams.player(this, channel, lines * 2, lines, forceHls).also { p ->
            // Chosen means chosen: the best there is up to that size, also when the internet is slow.
            if (Options.quality > 0 && !Options.dataSaver) p.trackSelectionParameters = p.trackSelectionParameters.buildUpon().setForceHighestSupportedBitrate(true).build()
            if (canListen && Options.sound) p.setWakeMode(C.WAKE_MODE_NETWORK) // or the phone would fall asleep in the middle of it
            p.setAudioAttributes(Streams.SOUND, true)
            p.setHandleAudioBecomingNoisy(true)
            p.addListener(this)
            video?.player = p
            p.prepare()
        }
        if (listening) picture(false)
        tell()
        waiting?.cancel()
        waiting = scope.launch { delay(20_000); failed(say("This channel is not playing right now", "यह चैनल अभी नहीं चल रहा", "ई चैनल एखन नहि चलि रहल अछि")) }
    }

    /** Counts the time a channel really played, for the slides on the home screen. */
    override fun onIsPlayingChanged(playing: Boolean) {
        if (playing) watching = channel.key to SystemClock.elapsedRealtime() else countWatched()
    }
    /** Also when headphones are pulled out or another app takes the sound. */
    override fun onPlayWhenReadyChanged(play: Boolean, reason: Int) {
        paused = !play
        // Meanwhile a phone may turn its screen off.
        if (!TV) window.run { if (play) addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
        if (paused) showControls(true)
        tell()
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
        tell()
    }

    override fun onPlayerError(error: PlaybackException) {
        when {
            error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW -> player?.run { seekToDefaultPosition(); prepare() }
            !Repo.online() -> offline()
            // Links without a clear file type are usually HLS too.
            error.errorCode in 3000..3999 && !forceHls && !channel.url.contains(".m3u8") -> { forceHls = true; start() }
            error.errorCode in 2000..2002 && tries < 2 -> { tries++; waiting?.cancel(); waiting = scope.launch { delay(1500); start() } }
            else -> {
                val code = (error.cause as? HttpDataSource.InvalidResponseCodeException)?.responseCode
                failed(if (code == 403 || code == 451) say("This channel cannot play here", "यह चैनल यहाँ नहीं चल सकता", "ई चैनल एतय नहि चलि सकैत अछि") else say("This channel is off air right now", "यह चैनल अभी बंद है", "ई चैनल एखन बंद अछि"))
            }
        }
    }

    private fun offline() { failedOffline = true; report(say("No internet connection.\nThe channel will start by itself when it is back.", "इंटरनेट नहीं है।\nआते ही चैनल अपने आप चल जाएगा।", "इंटरनेट नहि अछि।\nअबिते चैनल अपने चलि जायत।"), autoNext = false) }

    private fun failed(text: String) {
        if (!Repo.online()) return offline() // not the channel's fault
        Health.mark(channel, false)
        val other = Catalog.otherVersion(Repo.alongside(channel), channel, tried, Health::rank)
        if (other != null) { version = other; playVersion() }
        else report(text, autoNext = queue.size > 1 && skipped < 4)
    }

    /** Says plainly what happened, then moves on by itself so nobody is stuck on a dead channel. */
    private fun report(text: String, autoNext: Boolean) {
        waiting?.cancel(); release()
        loading = false; problem = text; seconds = 0
        showControls(true); tell()
        if (autoNext) waiting = scope.launch {
            for (s in (if (listening) 0 else 10) downTo 1) { seconds = s; delay(1000) }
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

    private fun showControls(show: Boolean, millis: Long = 7000) {
        hideControls?.cancel()
        controls = show
        if (show) hideControls = scope.launch { delay(millis); if (player?.isPlaying == true) controls = false }
    }

    /** Remembered for every channel until the picture is pinched back. */
    private fun fillScreen(on: Boolean) {
        Options.fill = on
        note = if (on) say("Full screen", "पूरी स्क्रीन", "पूरा स्क्रीन") else say("Normal size", "सामान्य आकार", "सामान्य आकार")
        hideNote?.cancel(); hideNote = scope.launch { delay(1500); note = null }
    }

    @Composable
    private fun Screen() = Box(Modifier.fillMaxSize().background(Color.Black).pinch(::fillScreen)) {
        if (Updates.waiting) LaunchedEffect(Unit) { finish() } // found while this channel was already opened
        val layer = rememberGraphicsLayer()
        val picture = remember { if (TV || Build.VERSION.SDK_INT < 33) null else Behind(layer) }
        AndroidView({ context -> (if (picture == null) PlayerView(context) else LayoutInflater.from(context).inflate(R.layout.player, null) as PlayerView).apply { useController = false; setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER); player = this@PlayerActivity.player; video = this } }, if (picture == null) Modifier.fillMaxSize() else Modifier.fillMaxSize().seenThroughGlass(picture)) {
            it.resizeMode = if (Options.fill) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT
        }
        // Android puts its own buttons on the small window; there is only room for the picture, or for what is wrong.
        if (small) {
            if (loading) CircularProgressIndicator(Modifier.align(Alignment.Center).size(36.dp), color = Color.White)
            problem?.let { Words(it, 13.sp, Color.White, modifier = Modifier.align(Alignment.Center).padding(8.dp), align = TextAlign.Center) }
            return@Box
        }
        if (!TV) Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null, onClickLabel = say("Show or hide the buttons", "बटन दिखाएँ या छिपाएँ", "बटन देखाउ वा नुकाउ")) { showControls(!(controls && player?.isPlaying == true), 10_000) })
        val pane = if (TV) Modifier.background(Color(0xCC000000), RoundedCornerShape(18.dp)) else Modifier.glass(picture, 28.dp)
        if (loading) Column(Modifier.align(Alignment.Center).then(pane).padding(horizontal = 24.dp, vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(Modifier.size(64.dp), color = Color.White, strokeWidth = 6.dp)
            val starting = say("Starting…", "शुरू हो रहा है…", "शुरू भऽ रहल अछि…")
            Label(if (TV) "$name\n$starting" else starting, 23, Modifier.padding(top = 12.dp))
            if (!TV) Words(say("Tap the screen to see the buttons again", "बटन दोबारा देखने के लिए स्क्रीन छुएँ", "बटन फेर देखबाक लेल स्क्रीन छुबू"), 19.sp, SOFT, bold = false)
        }
        if (!controls) note?.let { Label(it, 27, Modifier.align(Alignment.Center).then(pane).padding(horizontal = 24.dp, vertical = 14.dp)) }
        val text = problem
        Announce(text)
        if (TV) {
            if (text != null) Problem(text, Modifier.padding(top = 27.dp, bottom = 140.dp))
            if (controls) Panel(Modifier.align(Alignment.BottomCenter))
        } else {
            if (text != null) Problem(text, Modifier.padding(vertical = 88.dp))
            val behind = if (text == null) picture else null // nothing is playing then
            if (controls) {
                Top(behind, Modifier.align(Alignment.TopCenter))
                if (text == null && !loading) Big(if (paused) say("Play", "चलाएँ", "चलाउ") else say("Pause", "रोकें", "रोकू"), if (paused) GREEN else null,
                    Modifier.align(Alignment.Center).heightIn(min = 88.dp), if (paused) R.drawable.ic_play else R.drawable.ic_pause, size = 30, behind = behind) { pause() }
                Bottom(behind, Modifier.align(Alignment.BottomCenter))
            }
        }
    }

    /** What happened, and the way on. */
    @Composable
    private fun Problem(text: String, room: Modifier) = Column(Modifier.fillMaxSize().background(Color(0xE60F1B2D)).then(room), Arrangement.Center, Alignment.CenterHorizontally) {
        Label(text, 27)
        val next = queue[near(1)].name
        if (seconds > 0) Label(say(if (seconds == 1) "{0} starts in {1} second" else "{0} starts in {1} seconds", "{1} सेकंड में {0} चलेगा", "{1} सेकंड मे {0} चलत", next, seconds), 21)
        Row(Modifier.padding(top = 14.dp), Arrangement.spacedBy(14.dp)) {
            Big(if (asleep) say("Keep watching", "देखते रहें", "देखैत रहू") else say("Try again", "फिर कोशिश करें", "फेर कोशिश करू"), GREEN, Modifier.startHere(remember { Start() })) { skipped = 0; play() }
            if (vlc && !asleep) Big(say("Play in VLC", "VLC में चलाएँ", "VLC मे चलाउ"), Color(0xFF8A4B00)) { openInVlc() }
        }
    }

    /** On a phone: what is on, between the two ways out. */
    @Composable
    private fun Top(behind: Behind?, modifier: Modifier) = Row(modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Big(say("Back", "पीछे", "पाछाँ"), icon = R.drawable.ic_back, behind = behind) { finish() }
        Box(Modifier.weight(1f), Alignment.Center) {
            Row(Modifier.glass(behind).heightIn(min = 64.dp).padding(horizontal = 18.dp, vertical = 4.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                Logo(queue[index], Modifier.size(70.dp, 48.dp))
                Label(name, 27, Modifier.weight(1f, fill = false), lines = 1)
                if (paused) Words(say("Paused", "रुका हुआ", "रुकल अछि"), 21.sp, SOFT) else if (!loading && problem == null) LiveBadge()
            }
        }
        Big(say("Home", "होम", "होम"), icon = R.drawable.ic_home, behind = behind) { leaving = true; tell(); MainActivity.home(this@PlayerActivity) }
    }

    /** On a phone: the channels beside this one by name, and the size of the picture, for those who do not know that two fingers do it too. */
    // Left to right in every language: the arrows on the buttons point to these sides.
    @Composable
    private fun Bottom(behind: Behind?, modifier: Modifier) = CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) { Row(modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp).height(IntrinsicSize.Min), Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally)) {
        val others = queue.size > 1
        if (others) Big(say("Previous", "पिछला", "पछिला"), modifier = Modifier.weight(1f), icon = R.drawable.ic_previous, below = queue[near(-1)].name, behind = behind) { skipped = 0; go(-1) }
        if (problem == null) Big(if (Options.fill) say("Normal size", "सामान्य आकार", "सामान्य आकार") else say("Full screen", "पूरी स्क्रीन", "पूरा स्क्रीन"),
            modifier = Modifier.fillMaxHeight(), icon = if (Options.fill) R.drawable.ic_normal else R.drawable.ic_full, behind = behind) { fillScreen(!Options.fill); showControls(true, 10_000) }
        if (others) Big(say("Next", "अगला", "अगिला"), modifier = Modifier.weight(1f), icon = R.drawable.ic_next, below = queue[near(1)].name, after = true, behind = behind) { skipped = 0; go(1) }
    } }

    /** On a television: what is on, and which button of the remote does what. */
    @Composable
    private fun Panel(modifier: Modifier) = Row(modifier.fillMaxWidth().background(BAR).padding(start = 48.dp, end = 48.dp, top = 22.dp, bottom = 27.dp), Arrangement.spacedBy(28.dp), Alignment.CenterVertically) {
        Logo(queue[index], Modifier.size(116.dp, 80.dp))
        Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
            if (paused) Words(say("Paused", "रुका हुआ", "रुकल अछि"), 21.sp, Color.White) else if (problem == null) LiveBadge()
            Words(name, 30.sp, Color.White, lines = 2)
        }
        Hint({ Sign("▲\n▼") }, say("Change\nchannel", "चैनल\nबदलें", "चैनल\nबदलू"))
        if (problem == null) Hint({ Sign("OK") }, if (paused) say("Play", "चलाएँ", "चलाउ") else say("Pause", "रोकें", "रोकू"))
        Hint({ Icon(painterResource(R.drawable.ic_back), null, Modifier.size(34.dp), tint = Color.White) }, say("Go\nback", "वापस\nजाएँ", "वापस\nजाउ"))
    }

    @Composable
    private fun Hint(button: @Composable () -> Unit, does: String) = Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(56.dp).border(3.dp, Color.White, CircleShape), Alignment.Center) { button() }
        Words(does, 21.sp, Color.White)
    }

    @Composable
    private fun Sign(text: String) = Text(text, color = Color.White, fontSize = 19.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)

    @Composable
    private fun Label(text: String, size: Int, modifier: Modifier = Modifier, lines: Int = 3) =
        Text(text, modifier, Color.White, fontSize = size.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = lines, overflow = TextOverflow.Ellipsis, lineHeight = (size * 1.3f).sp)

    /** [below]: a second line; [after]: the picture is on the right. */
    @Composable
    private fun Big(text: String, color: Color? = null, modifier: Modifier = Modifier, icon: Int? = null, below: String? = null, after: Boolean = false, size: Int = 21, behind: Behind? = null, tap: () -> Unit) {
        val glass = !TV && problem == null
        val shape = RoundedCornerShape(if (TV) 18.dp else 44.dp)
        Surface(onClick = tap, if (glass) modifier.glass(behind, color = color) else modifier.ring(18.dp, Color.White), shape = shape, color = if (glass) Color.Transparent else color ?: Ink.button) {
            Row(Modifier.heightIn(min = 64.dp).padding(horizontal = 20.dp, vertical = 6.dp), Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
                val picture = @Composable { if (icon != null) Icon(painterResource(icon), null, Modifier.size((size * 1.6f).dp), tint = Color.White) }
                if (!after) picture()
                Column(Modifier.weight(1f, fill = false), horizontalAlignment = Alignment.CenterHorizontally) {
                    // On a small phone a long word shrinks a little instead of being cut.
                    Text(text, color = Color.White, autoSize = TextAutoSize.StepBased((size * 0.65f).sp, size.sp, 0.5.sp), fontWeight = FontWeight.Bold, maxLines = 1)
                    if (below != null) Words(below, 17.sp, SOFT, bold = false, lines = 1)
                }
                if (after) picture()
            }
        }
    }

    companion object {
        /** A channel goes on in the small window on a phone. The home screen must not play another one over it. */
        var small by mutableStateOf(false); private set
        private var open: PlayerActivity? = null
        /** For another profile. What was watched until now is counted at once. */
        fun close() { open?.run { countWatched(); finish() } }
        private val BAR = Color(0xF70B0E17) // the channel's own words must not show through
        private val SOFT = Color(0xFFD5DBE6)
        private val GREEN = Color(0xFF1B6E2D)
        var hour = 3_600_000L // the test app makes it short
        private var asked: List<Channel> = emptyList()
        fun open(context: Context, channels: List<Channel>, index: Int) {
            if (index !in channels.indices) return
            asked = channels
            context.startActivity(Intent(context, PlayerActivity::class.java).putExtra("index", index))
        }
    }
}
