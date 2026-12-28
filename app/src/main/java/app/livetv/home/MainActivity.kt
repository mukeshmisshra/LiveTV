package app.livetv.home

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.SpeechRecognizer
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        setContent { LiveTvTheme { LiveTv(homeTaps) } }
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
            Intent(context, MainActivity::class.java).putExtra(HOME, true).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
    }

    override fun onStart() { super.onStart(); Repo.scope.launch { Repo.refresh() } }
}

/** What a channel list shows. Saved as text so Android can restore the screen. */
const val ALL = "*all"
const val TYPING = "*typing"
const val SETTINGS = "*settings"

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
        !SpeechRecognizer.isRecognitionAvailable(context) -> fallBack.value()
        context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED -> ear.start()
        else -> permission.launch(Manifest.permission.RECORD_AUDIO)
    }
    // The microphone is never on while the app is not in front.
    LifecycleResumeEffect(ear) { onPauseOrDispose { ear.stop() } }
    if (ear.says != null && !ear.live && !ear.busy) LaunchedEffect(ear.says) { delay(6_000); ear.forget() }
    fun go(to: String?) { ear.stop(); ear.forget(); list = to }

    BackHandler(enabled = list != null || voice || ear.busy) { if (ear.busy) ear.stop() else if (list != null) go(null) else voice = false }

    Column(Modifier.fillMaxSize().background(Ink.page)) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            val open = list
            when {
                open == SETTINGS -> SettingsScreen(back = { go(null) })
                open != null -> ListScreen(open, choose = { go(it) }, back = { go(null) }, ear, listen = ::listen)
                voice -> VoiceScreen(missed, ear, listen = ::listen, choose = { ear.stop(); play(listOf(it)) }, type = { go(TYPING) })
                else -> HomeScreen(open = { go(it) }, ear, listen = ::listen)
            }
        }
        // The only two places in the app. The microphone starts listening straight away.
        Row(Modifier.fillMaxWidth().background(Ink.bar).padding(horizontal = 8.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BottomButton(say("Home", "होम", "होम"), R.drawable.ic_home, chosen = !voice, Modifier.weight(1f)) { voice = false; go(null) }
            BottomButton(say("Voice Search", "बोलकर खोजें", "बाजि कऽ खोजू"), R.drawable.ic_mic, chosen = voice, Modifier.weight(1f)) { voice = true; list = null; listen() }
        }
    }
}

@Composable
private fun BottomButton(label: String, icon: Int, chosen: Boolean, modifier: Modifier, tap: () -> Unit) {
    val ink = if (chosen) Ink.chosen else Ink.soft
    Column(
        modifier.clip(RoundedCornerShape(18.dp))
            .selectable(chosen, role = Role.Tab, onClick = tap).heightIn(min = 80.dp).padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Icon(painterResource(icon), null, Modifier.size(40.dp), tint = ink)
        Text(label, color = ink, fontSize = 19.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
    }
}
