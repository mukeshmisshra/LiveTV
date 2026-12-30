package app.livetv.home

import android.text.format.DateFormat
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.util.Date

@Composable
fun SettingsScreen(back: () -> Unit) {
    val context = LocalContext.current
    val status by Repo.status.collectAsState()
    val offOn = listOf(false to say("Off", "बंद", "बंद"), true to say("On", "चालू", "चालू"))
    // Someone who followed the dot finds the update at once. Decided on opening, so that nothing moves under the finger.
    val first = remember { Updates.waiting }
    val start = remember { Start() }
    Column(Modifier.fillMaxSize()) {
        TopBar(say("Settings", "सेटिंग", "सेटिंग"), back)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = LEFT, end = RIGHT, bottom = TOP), Arrangement.spacedBy(12.dp)) {
            if (first) AppUpdate(Modifier.startHere(start))
            // In both scripts, so it can be found by someone who cannot read the language that is on.
            Card("Language • भाषा") { Choice(listOf(0 to "English", 1 to "हिंदी", 2 to "मैथिली"), Options.language, Modifier.startHere(start.takeIf { !first })) { Options.language = it } }
            Card(say("Letter size", "अक्षरों का आकार", "अक्षरक आकार")) {
                Choice(listOf(0 to say("Normal", "सामान्य", "सामान्य"), 1 to say("Large", "बड़े", "पैघ"), 2 to say("Largest", "सबसे बड़े", "सभसँ पैघ")), Options.textSize) { Options.textSize = it }
            }
            Card(say("Auto play", "ऑटो प्ले", "ऑटो प्ले"), if (Options.dataSaver) say("Stays off while Data saver is on", "इंटरनेट की बचत चालू है, इसलिए नहीं चलेगी", "इंटरनेटक बचत चालू अछि, तेँ नहि चलत")
                else say("The picture on top plays by itself, without sound", "ऊपर वाली तस्वीर अपने आप चलेगी, बिना आवाज़ के", "ऊपर बला तस्वीर अपने चलत, बिना आवाजक")) { Choice(offOn, Options.autoPlay) { Options.autoPlay = it } }
            Card(say("Data saver", "इंटरनेट की बचत", "इंटरनेटक बचत"), say("Uses less internet; the picture is less sharp", "इंटरनेट कम लगेगा, तस्वीर थोड़ी कम साफ़ होगी", "इंटरनेट कम लागत, तस्वीर कनी कम साफ रहत")) { Choice(offOn, Options.dataSaver) { Options.dataSaver = it } }
            Card(say("Picture size", "तस्वीर का आकार", "तस्वीरक आकार"), say("Full screen cuts off the edges a little", "पूरी स्क्रीन में किनारे थोड़े कटेंगे", "पूरा स्क्रीन मे किनार कनी कटत")) {
                Choice(listOf(false to say("Normal", "सामान्य", "सामान्य"), true to say("Full screen", "पूरी स्क्रीन", "पूरा स्क्रीन")), Options.fill) { Options.fill = it }
            }
            Card(say("Stop by itself", "अपने आप बंद हो", "अपने बंद भऽ जाय"), if (TV) say("If you fall asleep and nobody uses the remote", "नींद आ जाए और कोई रिमोट न दबाए, तो चैनल बंद हो जाएगा", "नींद आबि जाय आ केओ रिमोट नहि दबाबय, तँ चैनल बंद भऽ जायत")
                else say("If you fall asleep and nobody touches the screen", "नींद आ जाए और कोई स्क्रीन न छुए, तो टीवी बंद हो जाएगा", "नींद आबि जाय आ केओ स्क्रीन नहि छुअय, तँ टीवी बंद भऽ जायत")) {
                Choice(listOf(0 to say("Never", "कभी नहीं", "कखनो नहि"), 1 to say("1 hour", "1 घंटे में", "1 घंटा मे"), 2 to say("2 hours", "2 घंटे में", "2 घंटा मे")), Options.sleepAfter) { Options.sleepAfter = it }
            }
            Card(say("Channel list", "चैनल लिस्ट", "चैनल लिस्ट"), when (status) {
                Repo.Status.CHECKING -> say("Updating…", "अपडेट हो रही है…", "अपडेट भऽ रहल अछि…")
                Repo.Status.OFFLINE -> say("No internet connection", "इंटरनेट नहीं है", "इंटरनेट नहि अछि")
                Repo.Status.FRESH -> DateFormat.getTimeFormat(context).format(Date(Repo.lastCheck)).let { say("Updated at $it", "$it पर अपडेट हुई", "$it पर अपडेट भेल") }
            }) {
                BigButton(say("Update now", "अभी अपडेट करें", "एखन अपडेट करू"), Ink.button, enabled = status != Repo.Status.CHECKING) { Repo.scope.launch { Repo.refresh(now = true) } }
            }
            if (!first) AppUpdate()
            Card(say("About", "ऐप के बारे में", "ऐपक बारे मे")) {
                val version = remember { Updates.mine(context) }
                Words("Live TV • Version $version", 20.sp, Ink.soft, bold = false)
                Words("App created by Mukesh Mishra", 20.sp)
                // Opens in the Instagram app, or in the browser on a phone without it.
                val links = LocalUriHandler.current
                Surface(onClick = { runCatching { links.openUri("https://www.instagram.com/mukeshmishrah") } }, shape = RoundedCornerShape(16.dp), color = Ink.page, modifier = Modifier.ring(16.dp).fillMaxWidth()) {
                    // Side by side; with very large letters the name goes to the next line.
                    FlowRow(Modifier.heightIn(min = 60.dp).padding(horizontal = 14.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp), Arrangement.Center) {
                        Words("Instagram", 20.sp)
                        Words("mukeshmishrah", 20.sp, Ink.chosen)
                    }
                }
            }
        }
    }
}

@Composable
private fun AppUpdate(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Card(say("App update", "ऐप अपडेट", "ऐप अपडेट"), when (Updates.step) {
        Updates.Step.IDLE -> null
        Updates.Step.CHECKING -> say("Checking…", "देख रहे हैं…", "देखि रहल छी…")
        Updates.Step.LATEST -> say("You have the newest version", "आपके पास सबसे नया वर्ज़न है", "अहाँ लग सभसँ नव वर्ज़न अछि")
        Updates.Step.OFFLINE -> say("No internet connection", "इंटरनेट नहीं है", "इंटरनेट नहि अछि")
        else -> say("Version ${Updates.version} is here", "वर्ज़न ${Updates.version} आ गया है", "वर्ज़न ${Updates.version} आबि गेल अछि")
    }, dot = Updates.waiting) {
        if (Updates.waiting) UpdateNow(modifier)
        else BigButton(say("Check for update", "नया वर्ज़न देखें", "नव वर्ज़न देखू"), Ink.button, enabled = Updates.step != Updates.Step.CHECKING) { Updates.check(context.applicationContext, now = true) }
    }
}

@Composable
fun Card(title: String, about: String? = null, dot: Boolean = false, content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().background(Ink.card, RoundedCornerShape(18.dp)).padding(16.dp), Arrangement.spacedBy(10.dp)) {
        Column {
            Words(title, 22.sp, modifier = Modifier.dot(dot).padding(end = if (dot) 14.dp else 0.dp))
            if (about != null) Words(about, 17.sp, Ink.soft, bold = false)
        }
        content()
    }

/** Large buttons side by side; the blue one is chosen. */
@Composable
private fun <T> Choice(options: List<Pair<T, String>>, chosen: T, modifier: Modifier = Modifier, choose: (T) -> Unit) =
    Row(modifier.fillMaxWidth().height(IntrinsicSize.Min).selectableGroup(), Arrangement.spacedBy(if (TV) 20.dp else 8.dp)) {
        for ((value, label) in options) {
            val on = value == chosen
            Box(Modifier.weight(1f).fillMaxHeight().ring(16.dp).clip(RoundedCornerShape(16.dp)).background(if (on) Ink.picked else Ink.page)
                .selectable(on, role = Role.RadioButton) { choose(value) }.heightIn(min = 60.dp).padding(6.dp), Alignment.Center) {
                // A long word shrinks a little instead of being broken.
                Text(label, color = if (on) Color.White else Ink.text, autoSize = TextAutoSize.StepBased(13.sp, 20.sp, 0.5.sp), fontWeight = FontWeight.Bold, maxLines = 1, textAlign = TextAlign.Center)
            }
        }
    }
