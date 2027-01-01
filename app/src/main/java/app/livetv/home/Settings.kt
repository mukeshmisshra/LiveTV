package app.livetv.home

import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Date
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(back: () -> Unit) {
    var inside by rememberSaveable { mutableStateOf<String?>(null) } // one of the screens behind a button here
    var from by remember { mutableStateOf<String?>(null) } // and the one someone just came back from
    var part by rememberSaveable { mutableIntStateOf(0) }
    val scroll = rememberScrollState()
    val out = { from = inside; inside = null }
    BackHandler(inside != null, out)
    when (inside) {
        null -> AllSettings(back, part, { part = it; from = null }, scroll, from) { inside = it }
        "rows" -> RowsScreen(out)
        "mine" -> MineScreen(out)
        "new" -> ProfileScreen(null, out)
        "profile" -> ProfileScreen(remember { Profiles.now }, out)
        else -> ListsScreen(out)
    }
}

@Composable
private fun AllSettings(back: () -> Unit, part: Int, turn: (Int) -> Unit, scroll: ScrollState, from: String?, go: (String) -> Unit) {
    val context = LocalContext.current
    val status by Repo.status.collectAsState()
    val offOn = listOf(false to say("Off", "बंद", "बंद"), true to say("On", "चालू", "चालू"))
    val start = remember { Start() }
    Column(Modifier.fillMaxSize()) {
        TopBar(say("Settings", "सेटिंग", "सेटिंग"), back)
        // Four short pages instead of a long one.
        val parts = listOf(say("General", "सामान्य", "सामान्य"), say("Home and channels", "होम और चैनल", "होम आ चैनल"), say("Picture and sound", "तस्वीर और आवाज़", "तस्वीर आ आवाज"), say("Updates", "अपडेट", "अपडेट"))
        val scope = rememberCoroutineScope()
        Chips(parts.indices.toList(), part, { parts[it] }) { turn(it); scope.launch { scroll.scrollTo(0) } }
        Column(Modifier.padding(top = 12.dp).fillMaxSize().verticalScroll(scroll).padding(start = LEFT, end = RIGHT, bottom = TOP), Arrangement.spacedBy(12.dp)) {
            when (part) {
                0 -> {
                    ProfilesCard(from, start, go)
                    // In both scripts, so it can be found by someone who cannot read the language that is on.
                    Card("Language • भाषा") { Choice(Languages.NAMES.mapIndexed { i, name -> i to name }, Options.language, inRow = if (TV) 5 else 2) { Options.language = it } }
                    Card(say("Letter size", "अक्षरों का आकार", "अक्षरक आकार")) {
                        Choice(listOf(0 to say("Normal", "सामान्य", "सामान्य"), 1 to say("Large", "बड़े", "पैघ"), 2 to say("Largest", "सबसे बड़े", "सभसँ पैघ")), Options.textSize) { Options.textSize = it }
                    }
                }
                1 -> {
                    Card(say("Home and channels", "होम और चैनल", "होम आ चैनल"), say("What is shown, what comes first, and channels of your own", "क्या दिखे, क्या पहले आए, और आपके अपने चैनल", "की देखाय, की पहिने आबय, आ अहाँक अपन चैनल")) {
                        val buttons: @Composable (Modifier) -> Unit = { size ->
                            for ((name, label) in listOf("rows" to say("Arrange home", "होम सजाएँ", "होम सजाउ"), "mine" to say("My channels", "मेरे चैनल", "हमर चैनल"), "lists" to say("Add channels", "चैनल जोड़ें", "चैनल जोड़ू")))
                                BigButton(label, Ink.button, modifier = size.startHere(start.takeIf { from == name })) { go(name) }
                        }
                        if (TV) Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) { buttons(Modifier.weight(1f)) } else buttons(Modifier)
                    }
                    Card(say("Auto play", "ऑटो प्ले", "ऑटो प्ले"), if (Options.dataSaver) say("Stays off while Data saver is on", "इंटरनेट की बचत चालू है, इसलिए नहीं चलेगी", "इंटरनेटक बचत चालू अछि, तेँ नहि चलत")
                        else say("The picture on top plays by itself, with sound", "ऊपर वाली तस्वीर अपने आप चलेगी, आवाज़ के साथ", "ऊपर बला तस्वीर अपने चलत, आवाजक संग")) { Choice(offOn, Options.autoPlay) { Options.autoPlay = it } }
                }
                2 -> {
                    Card(say("Video quality", "वीडियो क्वालिटी", "वीडियो क्वालिटी"), if (Options.dataSaver) say("Stays low while Data saver is on", "इंटरनेट की बचत चालू है, इसलिए कम रहेगी", "इंटरनेटक बचत चालू अछि, तेँ कम रहत")
                        else say("If a channel keeps stopping, choose a smaller one", "चैनल रुक-रुककर चले तो छोटी चुनें", "चैनल रुकि-रुकि कऽ चलय तँ छोट चुनू")) {
                        Choice(listOf(0 to say("Automatic", "अपने आप", "अपने"), 1080 to say("Sharpest", "सबसे साफ़", "सभसँ साफ") + "\n1080p", 720 to say("Sharp", "साफ़", "साफ") + "\n720p", 480 to say("Less internet", "कम इंटरनेट", "कम इंटरनेट") + "\n480p"), Options.quality, inRow = if (TV) 4 else 2) { Options.quality = it }
                    }
                    Card(say("Data saver", "इंटरनेट की बचत", "इंटरनेटक बचत"), say("Uses less internet; the picture is less sharp", "इंटरनेट कम लगेगा, तस्वीर थोड़ी कम साफ़ होगी", "इंटरनेट कम लागत, तस्वीर कनी कम साफ रहत")) { Choice(offOn, Options.dataSaver) { Options.dataSaver = it } }
                    Card(say("Picture size", "तस्वीर का आकार", "तस्वीरक आकार"), say("Full screen cuts off the edges a little", "पूरी स्क्रीन में किनारे थोड़े कटेंगे", "पूरा स्क्रीन मे किनार कनी कटत")) {
                        Choice(listOf(false to say("Normal", "सामान्य", "सामान्य"), true to say("Full screen", "पूरी स्क्रीन", "पूरा स्क्रीन")), Options.fill) { Options.fill = it }
                    }
                    if (canShrink(context)) Card(say("Small window", "छोटी खिड़की", "छोट खिड़की"), say("The channel goes on in a corner while you use another app", "दूसरा ऐप चलाते समय चैनल कोने में चलता रहेगा", "दोसर ऐप चलबैत काल चैनल कोन मे चलैत रहत")) { Choice(offOn, Options.window) { Options.window = it } }
                    if (canListen) Card(say("Only sound", "सिर्फ़ आवाज़", "खाली आवाज"), say("Turn the screen off with the power button and the sound goes on", "पावर बटन से स्क्रीन बंद करें, आवाज़ चलती रहेगी", "पावर बटन सँ स्क्रीन बंद करू, आवाज चलैत रहत")) { Choice(offOn, Options.sound) { Options.sound = it } }
                    Card(say("Stop by itself", "अपने आप बंद हो", "अपने बंद भऽ जाय"), if (TV) say("If you fall asleep and nobody uses the remote", "नींद आ जाए और कोई रिमोट न दबाए, तो चैनल बंद हो जाएगा", "नींद आबि जाय आ केओ रिमोट नहि दबाबय, तँ चैनल बंद भऽ जायत")
                        else say("If you fall asleep and nobody touches the screen", "नींद आ जाए और कोई स्क्रीन न छुए, तो टीवी बंद हो जाएगा", "नींद आबि जाय आ केओ स्क्रीन नहि छुअय, तँ टीवी बंद भऽ जायत")) {
                        Choice(listOf(0 to say("Never", "कभी नहीं", "कखनो नहि"), 1 to say("1 hour", "1 घंटे में", "1 घंटा मे"), 2 to say("2 hours", "2 घंटे में", "2 घंटा मे")), Options.sleepAfter) { Options.sleepAfter = it }
                    }
                }
                else -> {
                    AppUpdate()
                    Card(say("Channel list", "चैनल लिस्ट", "चैनल लिस्ट"), when (status) {
                        Repo.Status.CHECKING -> say("Updating…", "अपडेट हो रही है…", "अपडेट भऽ रहल अछि…")
                        Repo.Status.OFFLINE -> say("No internet connection", "इंटरनेट नहीं है", "इंटरनेट नहि अछि")
                        Repo.Status.FRESH -> DateFormat.getTimeFormat(context).format(Date(Repo.lastCheck)).let { say("Updated at {0}", "{0} पर अपडेट हुई", "{0} पर अपडेट भेल", it) }
                    }) {
                        BigButton(say("Update now", "अभी अपडेट करें", "एखन अपडेट करू"), Ink.button, enabled = status != Repo.Status.CHECKING) { Repo.scope.launch { Repo.refresh(now = true) } }
                    }
                    Card(say("About", "ऐप के बारे में", "ऐपक बारे मे")) {
                        val version = remember { Updates.mine(context) }
                        Words("Live TV • Version $version", 21.sp, Ink.soft, bold = false)
                        Words("App created by Mukesh Mishra", 21.sp)
                        // Opens in the Instagram app, or in the browser on a phone without it.
                        val links = LocalUriHandler.current
                        Surface(onClick = { runCatching { links.openUri("https://www.instagram.com/mukeshmishrah") } }, shape = RoundedCornerShape(16.dp), color = Ink.page, border = BorderStroke(1.5.dp, Ink.edge), modifier = Modifier.ring(16.dp).fillMaxWidth()) {
                            // Side by side; with very large letters the name goes to the next line.
                            FlowRow(Modifier.heightIn(min = 60.dp).padding(horizontal = 14.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp), Arrangement.Center) {
                                Words("Instagram", 21.sp)
                                Words("mukeshmishrah", 21.sp, Ink.chosen)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppUpdate() {
    val context = LocalContext.current
    Card(say("App update", "ऐप अपडेट", "ऐप अपडेट"), when (Updates.step) {
        Updates.Step.IDLE -> null
        Updates.Step.CHECKING -> say("Checking…", "देख रहे हैं…", "देखि रहल छी…")
        Updates.Step.LATEST -> say("You have the newest version", "आपके पास सबसे नया वर्ज़न है", "अहाँ लग सभसँ नव वर्ज़न अछि")
        Updates.Step.OFFLINE -> say("No internet connection", "इंटरनेट नहीं है", "इंटरनेट नहि अछि")
        else -> null // then there is only the screen for the update
    }) {
        BigButton(say("Check for update", "नया वर्ज़न देखें", "नव वर्ज़न देखू"), Ink.button, enabled = Updates.step != Updates.Step.CHECKING) { Updates.check(context.applicationContext, now = true) }
    }
}

@Composable
fun Card(title: String, about: String? = null, content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().background(Ink.card, RoundedCornerShape(18.dp)).padding(16.dp), Arrangement.spacedBy(10.dp)) {
        Column {
            Words(title, 23.sp, modifier = Modifier.title())
            if (about != null) Words(about, 17.sp, Ink.soft, bold = false, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
        content()
    }

/** Large buttons side by side, [inRow] of them in a row; the blue one is chosen, and the remote comes to it first. */
@Composable
fun <T> Choice(options: List<Pair<T, String>>, chosen: T, modifier: Modifier = Modifier, inRow: Int = options.size, choose: (T) -> Unit) {
    val gap = Arrangement.spacedBy(if (TV) 20.dp else 8.dp)
    val place = remember { FocusRequester() }
    Column(modifier.fillMaxWidth().enterAt(place, options.any { it.first == chosen }).selectableGroup(), gap) {
        for (row in options.chunked(inRow)) Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), gap) {
            for ((value, label) in row) {
                val on = value == chosen
                Box(Modifier.weight(1f).fillMaxHeight().then(if (on) Modifier.focusRequester(place) else Modifier.edge(16.dp)).ring(16.dp).clip(RoundedCornerShape(16.dp)).background(if (on) Ink.picked else Ink.page)
                    .selectable(on, role = Role.RadioButton) { choose(value) }.heightIn(min = 60.dp).padding(6.dp), Alignment.Center) {
                    // A long word shrinks a little instead of being broken.
                    Text(label, color = if (on) Color.White else Ink.text, autoSize = TextAutoSize.StepBased(13.sp, 21.sp, 0.5.sp), fontWeight = FontWeight.Bold, maxLines = if ('\n' in label) 2 else 1, textAlign = TextAlign.Center)
                }
            }
        }
    }
}
