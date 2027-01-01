package app.livetv.home

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The screens behind Settings where people make the app their own. */

/** Which rows the home screen has, and in which order. */
@Composable
fun RowsScreen(back: () -> Unit) = Column(Modifier.fillMaxSize()) {
    TopBar(say("Home screen", "होम स्क्रीन", "होम स्क्रीन"), back)
    val start = remember { Start() }
    Lines {
        item { Words(say("The one at the top comes first", "जो सबसे ऊपर है, वही पहले दिखेगा", "जे सभसँ ऊपर अछि, सैह पहिने देखायत"), 19.sp, Ink.soft, bold = false) }
        itemsIndexed(Mine.rows, key = { _, row -> row }) { i, row ->
            val hidden = row in Mine.hiddenRows
            Line(when (row) {
                "slides" -> say("Pictures on top", "ऊपर वाली तस्वीरें", "ऊपर बला तस्वीर")
                "mine" -> say("My channels", "मेरे चैनल", "हमर चैनल")
                "again" -> say("Watch Again", "फिर देखें", "फेर देखू")
                "added" -> lookOf(OWN).label
                "popular" -> say("Popular Channels", "लोकप्रिय चैनल", "लोकप्रिय चैनल")
                else -> say("Categories", "कैटेगरी", "कैटेगरी")
            }, if (hidden) say("Hidden", "छिपा हुआ", "नुकाएल") else null) { size ->
                Small(say("Move up", "ऊपर करें", "ऊपर करू"), size.startHere(start.takeIf { i == 0 }), on = i > 0) { Mine.rowUp(row) }
                // One that is never empty has to stay.
                if (hidden) Small(say("Show", "दिखाएँ", "देखाउ"), size) { Mine.hiddenRows -= row }
                else Small(say("Hide", "छिपाएँ", "नुकाउ"), size, on = listOf("slides", "popular", "categories").any { it != row && it !in Mine.hiddenRows }) { Mine.hiddenRows += row }
            }
        }
    }
}

private const val MINE = "*mine"
private const val HIDDEN = "*hidden"

/** All channels, also the hidden ones, to take some as one's own and hide others. Rows stay where they are while someone is looking at them. */
@Composable
fun MineScreen(back: () -> Unit) = Column(Modifier.fillMaxSize()) {
    TopBar(say("My channels", "मेरे चैनल", "हमर चैनल"), back)
    val all by Repo.all.collectAsState()
    var what by rememberSaveable { mutableStateOf(if (Mine.channels.isEmpty()) ALL else MINE) }
    var part by rememberSaveable(what) { mutableStateOf<String?>(null) }
    val kinds = remember(all, what) { listOfNotNull(MINE, HIDDEN.takeIf { what == it || Mine.hidden.isNotEmpty() }, ALL) + Categories.of(all.hindi) + Categories.places(all.elsewhere, only = false) }
    Chips(kinds, what, { when (it) { MINE -> say("My channels", "मेरे चैनल", "हमर चैनल"); HIDDEN -> say("Hidden", "छिपा हुआ", "नुकाएल"); ALL -> say("All", "सभी", "सभ"); else -> lookOf(it).label } }) { what = it }
    Parts(what, all.elsewhere, part) { part = it }
    val start = remember { Start() }
    key(what, part) {
        val found by produceState<List<Channel>?>(null, all) { value = withContext(Dispatchers.Default) { when (what) {
            MINE -> Repo.byKey(Mine.channels, all.hindi, all.elsewhere)
            HIDDEN -> Repo.byKey(Mine.hidden, all.hindi, all.elsewhere)
            else -> pick(what, part, "", Catalog.best(all.hindi, Health::rank), all.elsewhere)
        } } }
        // Only what is moved here changes its place, and what is removed stays until the next visit, so that the remote does not lose it.
        var moved by remember { mutableStateOf<List<String>?>(null) }
        val channels = found?.let { list -> moved?.let { order -> Arrange.first(list, order) { it.key } } ?: list }.orEmpty()
        /** Keeps the channels of this page that are to stay, in the order they have here. */
        fun keep(order: List<String>, mine: (String) -> Boolean) { moved = order; Mine.channels = order.filter(mine) + (Mine.channels - order.toSet()) }
        Lines {
            if (what == MINE) item {
                if (Mine.channels.isEmpty()) Words(say("Choose a category above and press Add. Your channels then get their own row on the home screen.", "ऊपर से कोई कैटेगरी चुनें और जोड़ें दबाएँ। फिर आपके चैनल होम स्क्रीन पर अपनी अलग लाइन में दिखेंगे।", "ऊपर सँ कोनो कैटेगरी चुनू आ जोड़ू दबाउ। तखन अहाँक चैनल होम स्क्रीन पर अपन अलग लाइन मे देखायत।"), 19.sp, Ink.soft, bold = false)
                else Card(say("Show in the app", "ऐप में दिखाएँ", "ऐप मे देखाउ")) {
                    Choice(listOf(false to say("All channels", "सभी चैनल", "सभ चैनल"), true to say("Only mine", "सिर्फ़ मेरे", "खाली हमर")), Options.onlyMine) { Mine.onlyMine(it) }
                }
            }
            itemsIndexed(channels, key = { _, c -> c.url }) { i, c ->
                val added = c.key in Mine.channels
                val hidden = c.key in Mine.hidden
                val here = channels.map { it.key }
                Line(c.name, if (hidden) say("Hidden", "छिपा हुआ", "नुकाएल") else if (added && what != MINE) say("In my channels", "मेरे चैनलों में है", "हमर चैनल मे अछि") else null, c) { size ->
                    Small(if (!added) say("Add", "जोड़ें", "जोड़ू") else if (what == MINE) say("Move up", "ऊपर करें", "ऊपर करू") else say("Remove", "हटाएँ", "हटाउ"), size.startHere(start.takeIf { i == 0 }), on = !added || what != MINE || i > 0) {
                        if (what == MINE) { if (added) keep(Arrange.up(here, c.key)) { it in Mine.channels } else keep(here) { it in Mine.channels || it == c.key } }
                        else if (added) Mine.channels -= c.key else Mine.add(c)
                    }
                    if (what == MINE) Small(say("Remove", "हटाएँ", "हटाउ"), size, on = added) { Mine.channels -= c.key }
                    else Small(if (hidden) say("Show", "दिखाएँ", "देखाउ") else say("Hide", "छिपाएँ", "नुकाउ"), size) { if (hidden) Mine.hidden -= c.key else Mine.hide(c) }
                }
            }
        }
    }
}

/** Channels from elsewhere, by the link of a list. */
@Composable
fun ListsScreen(back: () -> Unit) = Column(Modifier.fillMaxSize()) {
    TopBar(say("My channel lists", "मेरी चैनल लिस्ट", "हमर चैनल लिस्ट"), back)
    Repo.all.collectAsState().value // the numbers of channels below follow it
    var typed by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var answer by remember { mutableStateOf<Pair<Boolean, String>?>(null) } // whether it worked, and what is said about it
    var sure by remember { mutableStateOf<String?>(null) }
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    fun add() {
        keyboard?.hide()
        val link = webLink(typed)
        if (link == null) { answer = false to say("This is not a link", "यह लिंक नहीं है", "ई लिंक नहि अछि"); return }
        busy = true; answer = null
        Repo.scope.launch {
            answer = try {
                val found = Repo.add(link)
                if (found > 0) { typed = ""; true to say("{0} channels are here. They are on the home screen under My list.", "{0} चैनल आ गए। ये होम स्क्रीन पर मेरी लिस्ट में दिखेंगे।", "{0} चैनल आबि गेल। ई होम स्क्रीन पर हमर लिस्ट मे देखायत।", found) }
                else false to say("There is no channel list at this link", "इस लिंक पर चैनल लिस्ट नहीं मिली", "एहि लिंक पर चैनल लिस्ट नहि भेटल")
            } catch (e: Exception) { false to if (Repo.online()) say("This link does not open", "यह लिंक नहीं खुल रहा", "ई लिंक नहि खुजि रहल अछि") else say("No internet connection", "इंटरनेट नहीं है", "इंटरनेट नहि अछि") }
            busy = false
        }
    }
    Lines {
        item { Words(say("Type or paste the link of an M3U list", "किसी M3U लिस्ट का लिंक लिखें या पेस्ट करें", "कोनो M3U लिस्टक लिंक लिखू वा पेस्ट करू"), 19.sp, Ink.soft, bold = false) }
        item {
            OutlinedTextField(typed, { typed = it; answer = null }, Modifier.fillMaxWidth().remoteLeaves(typed.isEmpty()), singleLine = true, textStyle = TextStyle(fontSize = 23.sp, fontWeight = FontWeight.Bold, color = Ink.text),
                placeholder = { Words("https://", 23.sp, Ink.soft, bold = false) }, shape = RoundedCornerShape(18.dp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done, autoCorrectEnabled = false), keyboardActions = KeyboardActions { if (!busy) add() },
                colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = Ink.card, unfocusedContainerColor = Ink.card, unfocusedBorderColor = Ink.soft, focusedBorderColor = Ink.chosen, cursorColor = Ink.text))
        }
        item { BigButton(say("Add", "जोड़ें", "जोड़ू"), Ink.button, modifier = Modifier.startHere(remember { Start() })) { if (!busy) add() } }
        item {
            val said = if (busy) say("Loading channels…", "चैनल आ रहे हैं…", "चैनल आबि रहल अछि…") else answer?.second
            Announce(said)
            if (said != null) Words(said, 21.sp, if (!busy && answer?.first == false) Ink.red else Ink.text)
        }
        items(Mine.lists, key = { it }) { link ->
            // Only where it comes from: links of paid lists often have the password in them.
            Line(Uri.parse(link).host ?: link, say("{0} channels", "{0} चैनल", "{0} चैनल", Repo.size(link))) { size ->
                Small(if (sure == link) say("Press again to remove", "हटाने के लिए फिर दबाएँ", "हटेबाक लेल फेर दबाउ") else say("Remove", "हटाएँ", "हटाउ"), size) {
                    if (sure != link) sure = link
                    else {
                        if (TV) focus.moveFocus(FocusDirection.Up) // the button it is on goes away
                        answer = null
                        Repo.scope.launch { Repo.remove(link) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Lines(content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) =
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(LEFT, if (TV) 20.dp else 12.dp, RIGHT, TOP), verticalArrangement = Arrangement.spacedBy(if (TV) 16.dp else 10.dp), content = content)

/** One thing and its buttons: beside it on a television, below it on a phone. */
@Composable
private fun Line(name: String, about: String?, logo: Channel? = null, buttons: @Composable RowScope.(Modifier) -> Unit) {
    val card = Modifier.fillMaxWidth().background(Ink.card, RoundedCornerShape(18.dp)).padding(12.dp)
    val words: @Composable (Modifier) -> Unit = { room ->
        Row(room, Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            if (logo != null) Logo(logo, Modifier.size(84.dp, 60.dp))
            Column { Words(name, 21.sp, lines = 2); if (about != null) Words(about, 17.sp, Ink.soft, bold = false) }
        }
    }
    if (TV) Row(card, Arrangement.spacedBy(20.dp), Alignment.CenterVertically) { words(Modifier.weight(1f).padding(start = 6.dp)); buttons(Modifier.width(176.dp)) }
    else Column(card, Arrangement.spacedBy(10.dp)) { words(Modifier); Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { buttons(Modifier.weight(1f)) } }
}

/** One that is not [on] does nothing, but the remote can still stand on it: it may have been the one just pressed. */
@Composable
fun Small(label: String, modifier: Modifier, on: Boolean = true, tap: () -> Unit) =
    Box(modifier.ring(16.dp).clip(RoundedCornerShape(16.dp)).background(Ink.page).edge(16.dp).semantics { if (!on) disabled() }.clickable(role = Role.Button) { if (on) tap() }.heightIn(min = 56.dp).padding(horizontal = 10.dp, vertical = 6.dp), Alignment.Center) {
        Text(label, color = if (on) Ink.text else Ink.soft.copy(alpha = 0.6f), autoSize = TextAutoSize.StepBased(12.sp, 19.sp, 0.5.sp), fontWeight = FontWeight.Bold, maxLines = 1, textAlign = TextAlign.Center)
    }
