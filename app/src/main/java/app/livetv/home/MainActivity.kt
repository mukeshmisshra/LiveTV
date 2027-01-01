package app.livetv.home

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.SpeechRecognizer
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

open class MainActivity : ComponentActivity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        if (TV && this !is TvActivity) { startActivity(Intent(this, TvActivity::class.java)); finish(); return }
        show(opened = state == null) { LiveTvTheme { if (Updates.waiting) UpdateScreen() else LiveTv(homeTaps) } }
    }

    private var homeTaps by mutableIntStateOf(0)
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(HOME, false)) homeTaps++
    }

    companion object {
        private const val HOME = "home"

        /** Closes the player and shows the home screen, whichever list or search it was opened from. */
        fun home(context: Context) = context.startActivity(
            Intent(context, if (TV) TvActivity::class.java else MainActivity::class.java).putExtra(HOME, true).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
    }

    override fun onStart() { super.onStart(); followLauncher(applicationContext); Repo.scope.launch { Repo.refresh() }; Updates.check(applicationContext) }
}

/** What a channel list shows. Saved as text so Android can restore the screen. */
const val ALL = "*all"
const val TYPING = "*typing"
const val SETTINGS = "*settings"
const val WHO = "*who"
private const val VOICE = "*voice"
private const val HOME_SCREEN = "*home"

/** Asks the window itself: Android makes the app smaller for the keyboard and does not tell Compose about it. */
@Composable
private fun keyboardOpen(): Boolean {
    val view = LocalView.current
    var open by remember { mutableStateOf(false) }
    DisposableEffect(view) {
        val look = ViewTreeObserver.OnGlobalLayoutListener { open = ViewCompat.getRootWindowInsets(view)?.isVisible(WindowInsetsCompat.Type.ime()) == true }
        view.viewTreeObserver.addOnGlobalLayoutListener(look)
        onDispose { view.viewTreeObserver.removeOnGlobalLayoutListener(look) }
    }
    return open
}

@Composable
fun LiveTv(homeTaps: Int) {
    val context = LocalContext.current
    var voice by rememberSaveable(homeTaps) { mutableStateOf(false) }
    var list by rememberSaveable(homeTaps) { mutableStateOf<String?>(null) }
    var missed by rememberSaveable { mutableStateOf<String?>(null) }


    fun play(heard: List<String>) {
        if (heard.isEmpty()) return
        missed = if (Speak.play(context, heard)) null else heard.first()
        if (missed != null) { voice = true; list = null } // the microphone in the search bar was used: say what was not found
    }
    val answer by rememberUpdatedState<(List<String>) -> Unit> { play(it) }
    val fallBack = remember { mutableStateOf({}) }
    val ear = remember { Ear(context, done = { answer(it) }, cannot = { fallBack.value() }) }
    // Google's own listening box: for phones where the app cannot listen, and for people who do not allow it.
    val googleBox = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { ear.box = false; play(Speak.heard(it.data)) }
    fallBack.value = { try { googleBox.launch(Speak.listen()); ear.box = true } catch (e: ActivityNotFoundException) { list = TYPING } }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed -> if (allowed) ear.start() else fallBack.value() }
    fun listen() = when {
        ear.busy -> ear.stop() // tapped again
        // A television has its microphone in the remote, if at all; Google's box knows how to use it and needs no permission.
        TV || !SpeechRecognizer.isRecognitionAvailable(context) -> fallBack.value()
        context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED -> ear.start()
        else -> permission.launch(Manifest.permission.RECORD_AUDIO)
    }
    // The microphone is never on while the app is not in front.
    LifecycleResumeEffect(ear) { onPauseOrDispose { ear.stop() } }
    if (ear.says != null && !ear.live && !ear.busy) LaunchedEffect(ear.says) { delay(6_000); ear.forget() }
    fun go(to: String?) { ear.stop(); ear.forget(); list = to }

    BackHandler(enabled = list != null || voice || ear.busy) { if (ear.busy) ear.stop() else if (list != null) go(null) else voice = false }

    // The home screen stays where it was while another one is open. Its own button starts it at the top again.
    val kept = rememberSaveableStateHolder()
    val rows = remember { Rows() }
    fun top() { kept.removeState(HOME_SCREEN); voice = false; go(null) }

    val screen: @Composable (aside: () -> Dp) -> Unit = { aside ->
        val open = list
        when {
            open == SETTINGS -> SettingsScreen(back = { go(null) })
            open == WHO -> WhoScreen(back = { go(null) })
            open != null -> ListScreen(open, choose = { go(it) }, back = { go(null) }, ear, listen = ::listen)
            voice -> VoiceScreen(missed, ear, listen = ::listen, choose = { ear.stop(); play(listOf(it)) }, type = { go(TYPING) })
            else -> kept.SaveableStateProvider(HOME_SCREEN) { HomeScreen(open = { go(it) }, ear, listen = ::listen, aside, rows) }
        }
    }
    val home = say("Home", "होम", "होम"); val speak = say("Voice Search", "बोलकर खोजें", "बाजि कऽ खोजू")
    Box {
        val place = remember { FocusRequester() } // the button of the menu for what is open
        if (TV) Box(Modifier.fillMaxSize().neverLost(place).background(Ink.page)) {
            // In sight when the app opens. It makes room as soon as someone goes on in the screen, and comes back when the remote goes to the left.
            var menu by remember { mutableStateOf(true) }
            var inMenu by remember { mutableStateOf(false) }
            val out by animateFloatAsState(if (menu) 1f else 0f)
            Box(Modifier.fillMaxSize().offset { IntOffset((ASIDE.toPx() * out).roundToInt(), 0) }.onPreviewKeyEvent { if (it.type == KeyEventType.KeyDown) menu = false; false }) { screen { ASIDE * out } }
            Column(
                Modifier.fillMaxHeight().offset { IntOffset((MENU.toPx() * (out - 1)).roundToInt(), 0) }.width(MENU).background(Ink.bar)
                    .onFocusChanged { if (it.hasFocus) menu = true else if (inMenu) menu = false; inMenu = it.hasFocus }
                    // Only from the right of it: up and down stay in the screen.
                    .focusProperties { onEnter = { if (requestedFocusDirection == FocusDirection.Up || requestedFocusDirection == FocusDirection.Down) cancelFocusChange() else place.requestFocus() } }.focusGroup()
                    .padding(start = 36.dp, end = 12.dp).selectableGroup(),
                Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            ) {
                val open = list ?: if (voice) VOICE else null
                fun size(name: String) = Modifier.fillMaxWidth().then(if (name == open) Modifier.focusRequester(place) else Modifier)
                Profiles.now?.takeIf { Profiles.all.size > 1 }?.let { BottomButton(it.name, null, chosen = open == WHO, size(WHO), it) { go(WHO) } }
                BottomButton(home, painterResource(R.drawable.ic_home), chosen = open == null, if (open !in listOf(WHO, TYPING, VOICE, SETTINGS)) Modifier.fillMaxWidth().focusRequester(place) else Modifier.fillMaxWidth()) { top() }
                BottomButton(say("Search", "खोजें", "खोजू"), rememberVectorPainter(Icons.Filled.Search), chosen = open == TYPING, size(TYPING)) { go(TYPING) }
                BottomButton(speak, painterResource(R.drawable.ic_mic), chosen = open == VOICE, size(VOICE)) { voice = true; list = null; listen() }
                BottomButton(say("Settings", "सेटिंग", "सेटिंग"), rememberVectorPainter(Icons.Filled.Settings), chosen = open == SETTINGS, size(SETTINGS)) { go(SETTINGS) }
            }
        } else Column(Modifier.fillMaxSize().background(Ink.page)) {
            Box(Modifier.weight(1f).fillMaxWidth()) { screen { 0.dp } }
            // The only two places in the app. The microphone starts listening straight away. Away while someone types: the room is for what is found.
            if (list != TYPING || !keyboardOpen()) Row(Modifier.fillMaxWidth().background(Ink.bar).padding(horizontal = 8.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BottomButton(home, painterResource(R.drawable.ic_home), chosen = !voice, Modifier.weight(1f)) { top() }
                BottomButton(speak, painterResource(R.drawable.ic_mic), chosen = voice, Modifier.weight(1f)) { voice = true; list = null; listen() }
            }
        }
    }
}

/** The menu on a television, and how far the screen moves aside for it. */
private val MENU = 180.dp
private val ASIDE = 156.dp

@Composable
private fun BottomButton(label: String, icon: Painter?, chosen: Boolean, modifier: Modifier, person: Profile? = null, tap: () -> Unit) {
    val ink = if (chosen) Ink.chosen else Ink.soft
    Column(
        modifier.ring(18.dp).clip(RoundedCornerShape(18.dp))
            .selectable(chosen, role = Role.Tab, onClick = tap).heightIn(min = 80.dp).padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(40.dp), tint = ink)
        if (person != null) Face(person.face, person.color, 40.dp)
        Text(label, color = ink, fontSize = 19.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
