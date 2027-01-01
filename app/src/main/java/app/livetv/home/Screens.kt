package app.livetv.home

import android.graphics.drawable.Drawable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.LifecycleResumeEffect
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Something the player may have changed: read again on every return to the screen, not while someone is looking at it. */
@Composable
fun <T> eachVisit(read: () -> T): T {
    var value by remember { mutableStateOf(read()) }
    LifecycleResumeEffect(Unit) { value = read(); onPauseOrDispose { } }
    return value
}

/** Channels with working ones first. */
@Composable
fun bestChannels(): List<Channel> {
    val all by Repo.channels.collectAsState()
    return key(all) { eachVisit { Catalog.best(all, Health::rank) } }
}

@Composable
fun Words(text: String, size: TextUnit, color: Color = Ink.text, bold: Boolean = true, modifier: Modifier = Modifier, lines: Int = Int.MAX_VALUE, align: TextAlign? = null) =
    Text(text, modifier, color, fontSize = size, fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium, maxLines = lines, overflow = TextOverflow.Ellipsis, textAlign = align, lineHeight = size * 1.3f)

/** Says [text] to those who use TalkBack, as soon as it is there. Everybody else reads it. */
@Composable
fun Announce(text: String?) { val view = LocalView.current; LaunchedEffect(text) { if (text != null) view.announceForAccessibility(text) } }

/** With TalkBack people go from one of these to the next. */
fun Modifier.title() = semantics { heading() }

private val EXAMPLES = listOf(Triple("Play Aaj Tak", "आज तक चलाओ", "आज तक चलाउ"), Triple("Play bhajan", "भजन चलाओ", "भजन चलाउ"), Triple("Show news", "न्यूज़ दिखाओ", "समाचार देखाउ"))

@Composable
fun VoiceScreen(missed: String?, ear: Ear, listen: () -> Unit, choose: (String) -> Unit, type: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(if (TV) PaddingValues(LEFT, TOP, RIGHT, TOP) else PaddingValues(18.dp)),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        val said = ear.says
        if (said == null && missed != null) Announce(say("\"{0}\" not found", "\"{0}\" नहीं मिला", "\"{0}\" नहि भेटल", missed))
        val size = if (TV) 130.dp else 190.dp // so that everything fits on a television
        Words(if (said != null) said else if (missed != null) say("\"{0}\" not found", "\"{0}\" नहीं मिला", "\"{0}\" नहि भेटल", missed) else say("Say a channel name", "चैनल का नाम बोलें", "चैनलक नाम बाजू"), 30.sp,
            if (ear.live) Ink.red else if (missed != null && said == null) Ink.red else Ink.text, align = TextAlign.Center, modifier = Modifier.padding(top = 10.dp))
        Surface(onClick = listen, shape = CircleShape, color = Ink.accent, modifier = Modifier.startHere(remember { Start() }).ring(size / 2).rings(ear, size / 2, 22.dp).size(size)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_mic), say("Tap to speak", "बोलने के लिए दबाएँ", "बजबाक लेल दबाउ"), Modifier.size(size * 0.57f), tint = Color.White)
            }
        }
        Words(if (ear.live) say("Speak in Hindi or English", "हिंदी या English में बोलें", "हिंदी वा English मे बाजू") else if (TV) say("Press OK and speak in Hindi or English", "OK दबाकर हिंदी या English में बोलें", "OK दबा कऽ हिंदी वा English मे बाजू") else if (missed != null) say("Tap the red button and try again", "लाल बटन दबाकर फिर बोलें", "लाल बटन दबा कऽ फेर बाजू") else say("Tap the red button and speak in Hindi or English", "लाल बटन दबाकर हिंदी या English में बोलें", "लाल बटन दबा कऽ हिंदी वा English मे बाजू"), 21.sp, Ink.soft, align = TextAlign.Center)
        Words(say("Or choose one of these", "या इनमें से कोई चुनें", "वा एहिमे सँ कोनो चुनू"), 19.sp, Ink.soft, bold = false, modifier = Modifier.padding(top = 6.dp))
        for ((english, hindi, maithili) in EXAMPLES) say(english, hindi, maithili).let { BigButton("“$it”", Ink.card, Ink.text) { choose(it) } }
        if (!TV) BigButton(say("Type to search", "लिखकर खोजें", "लिखि कऽ खोजू"), Ink.page, Ink.text, BorderStroke(2.dp, Ink.soft), tap = type)
    }
}

@Composable
fun BigButton(label: String, color: Color, ink: Color = Color.White, border: BorderStroke? = null, enabled: Boolean = true, modifier: Modifier = Modifier, tap: () -> Unit) =
    Surface(onClick = tap, enabled = enabled, shape = RoundedCornerShape(18.dp), color = color, border = border ?: if (color == Ink.card || color == Ink.page) BorderStroke(1.5.dp, Ink.edge) else null, modifier = modifier.ring(18.dp).fillMaxWidth()) {
        Box(Modifier.heightIn(min = 68.dp).padding(horizontal = 16.dp, vertical = 10.dp), contentAlignment = Alignment.Center) { Words(label, 23.sp, ink, align = TextAlign.Center) }
    }

/** Inside the search boxes: speak instead of typing. In the colour of the one at the bottom; red and beating only while it really listens. */
@Composable
fun Microphone(ear: Ear, listen: () -> Unit) = Box(Modifier.ring(18.dp).size(60.dp).clip(RoundedCornerShape(18.dp)).clickable(role = Role.Button, onClick = listen).rings(ear, 20.dp, 10.dp), Alignment.Center) {
    if (ear.live) Icon(painterResource(R.drawable.ic_mic), say("The microphone is on", "माइक चालू है", "माइक चालू अछि"), Modifier.size(27.dp), tint = Color.White)
    else Icon(painterResource(R.drawable.ic_mic), say("Tap to speak", "बोलने के लिए दबाएँ", "बजबाक लेल दबाउ"), Modifier.size(34.dp), tint = Ink.soft)
}

/** While the microphone is on: a red button that grows with the voice, and rings running outwards from it. */
@Composable
private fun Modifier.rings(ear: Ear, radius: Dp, room: Dp): Modifier {
    if (!ear.live) return this
    val beat by rememberInfiniteTransition(label = "listening").animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = LinearEasing)), label = "beat")
    val loud by animateFloatAsState(ear.loudness, label = "loudness")
    val red = Ink.accent
    return drawBehind {
        for (start in listOf(0f, 0.5f)) ((beat + start) % 1f).let { drawCircle(red.copy(alpha = 0.6f * (1 - it)), radius = radius.toPx() + room.toPx() * it) }
        drawCircle(red, radius = radius.toPx() + room.toPx() * (0.1f * sin(beat * 4 * PI.toFloat()) + 0.6f * loud))
    }
}

@Composable
fun TopBar(title: String, back: () -> Unit) = Row(Modifier.fillMaxWidth().padding(start = LEFT, top = TOP, end = RIGHT, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
    if (!TV) Surface(onClick = back, shape = RoundedCornerShape(18.dp), color = Ink.card) {
        Row(Modifier.heightIn(min = 60.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_back), null, Modifier.size(32.dp), tint = Ink.text)
            Words(say("Back", "पीछे", "पाछाँ"), 21.sp, modifier = Modifier.padding(start = 4.dp))
        }
    }
    Text(title, Modifier.padding(start = if (TV) 0.dp else 14.dp).title(), Ink.text, autoSize = TextAutoSize.StepBased(18.sp, 27.sp, 0.5.sp), fontWeight = FontWeight.Bold, maxLines = 1)
}

/** Buttons for the kinds of channel on top, the channels below. Also shows what was found by typing. */
@Composable
fun ListScreen(what: String, choose: (String) -> Unit, back: () -> Unit, ear: Ear, listen: () -> Unit) {
    val best = bestChannels()
    val elsewhere by Repo.elsewhere.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    var part by rememberSaveable(what) { mutableStateOf<String?>(null) }
    val typing = what == TYPING
    val last = eachVisit { Store.recents.firstOrNull() }
    Column(Modifier.fillMaxSize()) {
        if (typing || !TV) TopBar(if (typing) say("Search", "खोजें", "खोजू") else if (what == ALL) say("All channels", "सभी चैनल", "सभ चैनल") else lookOf(what).label, back) else Spacer(Modifier.height(TOP))
        val keyboard = LocalSoftwareKeyboardController.current
        if (typing) {
            val focus = remember { FocusRequester() }
            val remote = LocalFocusManager.current
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(start = LEFT, end = RIGHT).focusRequester(focus).remoteLeaves(query.isEmpty()), singleLine = true,
                textStyle = TextStyle(fontSize = 27.sp, fontWeight = FontWeight.Bold, color = Ink.text), placeholder = { Words(ear.says ?: say("Channel name", "चैनल का नाम", "चैनलक नाम"), 23.sp, Ink.soft, bold = false) },
                trailingIcon = { Microphone(ear, listen) }, shape = RoundedCornerShape(18.dp), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search, autoCorrectEnabled = false), keyboardActions = KeyboardActions { keyboard?.hide(); if (TV) remote.moveFocus(FocusDirection.Down) },
                colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = Ink.card, unfocusedContainerColor = Ink.card, unfocusedBorderColor = Ink.soft, focusedBorderColor = Ink.soft, cursorColor = Ink.text))
            LaunchedEffect(Unit) { if (query.isEmpty()) focus.requestFocus() }
        } else {
            val kinds = remember(best, elsewhere) { listOf(ALL) + Categories.of(best) + Categories.places(elsewhere, Mine.only) }
            Chips(kinds, what, { if (it == ALL) say("All", "सभी", "सभ") else lookOf(it).label }, choose)
            Parts(what, elsewhere, part) { part = it }
        }
        key(what, part) {
            val found by produceState<List<Channel>?>(null, best, elsewhere, query) { value = withContext(Dispatchers.Default) { pick(what, part, query, best, elsewhere) } }
            found?.let {
                if (typing && it.isEmpty() && query.isNotBlank()) NotFound(speak = { keyboard?.hide(); query = ""; listen() }, all = { keyboard?.hide(); choose(ALL) })
                else Channels(it, last, typing)
            }
        }
    }
}

/** Thousands of channels: one country at a time is easier to look through, or one group of a list the person added. */
@Composable
fun Parts(what: String, elsewhere: Map<String, List<Channel>>, part: String?, choose: (String?) -> Unit) {
    if (what != WORLD && what != OWN) return
    val parts = remember(what, elsewhere) { elsewhere[what].orEmpty().let { if (what == WORLD) Countries.all(it) else Categories.of(it) } }
    if (parts.size < 2) return
    Spacer(Modifier.height(10.dp))
    Chips(listOf(null) + parts, part, { if (it == null) { if (what == WORLD) say("All countries", "सभी देश", "सभ देश") else say("All", "सभी", "सभ") } else if (what == WORLD) countryName(it) else lookOf(it).label }, choose)
}

/** Nothing has the name that was typed: two ways to go on. */
@Composable
private fun NotFound(speak: () -> Unit, all: () -> Unit) = Column(Modifier.verticalScroll(rememberScrollState()).padding(start = LEFT, top = 16.dp, end = RIGHT, bottom = TOP), Arrangement.spacedBy(12.dp)) {
    Announce(say("No channel with this name", "इस नाम का चैनल नहीं मिला", "एहि नामक चैनल नहि भेटल"))
    Words(say("No channel with this name", "इस नाम का चैनल नहीं मिला", "एहि नामक चैनल नहि भेटल"), 23.sp, modifier = Modifier.padding(start = 6.dp))
    BigButton(say("Say the name", "बोलकर खोजें", "बाजि कऽ खोजू"), Ink.button, tap = speak)
    BigButton(say("See all channels", "सभी चैनल देखें", "सभ चैनल देखू"), Ink.card, Ink.text, tap = all)
}

@Composable
private fun Channels(found: List<Channel>, last: String?, typing: Boolean) {
    val context = LocalContext.current
    if (found.isEmpty()) Words(
        if (typing) say("Type in English or Hindi", "English या हिंदी में लिखें", "English वा हिंदी मे लिखू") else say("Loading channels…", "चैनल आ रहे हैं…", "चैनल आबि रहल अछि…"),
        19.sp, Ink.soft, bold = false, modifier = Modifier.padding(start = LEFT + 6.dp, top = 12.dp, end = 18.dp, bottom = 12.dp))
    val start = remember { Start() }
    LazyVerticalGrid(
        GridCells.Fixed(if (TV) 2 else 1), Modifier.fillMaxSize(), contentPadding = PaddingValues(LEFT, if (TV) 20.dp else 12.dp, RIGHT, TOP),
        verticalArrangement = Arrangement.spacedBy(if (TV) 16.dp else 10.dp), horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // While someone types, the remote stays in the box.
        itemsIndexed(found, key = { _, c -> c.url }) { i, c -> ChannelRow(c, lastWatched = c.key == last, searching = typing, Modifier.startHere(start.takeIf { i == 0 && !typing })) { PlayerActivity.open(context, found, i) } }
    }
}

private const val MOST_FOUND = 200

fun pick(what: String, part: String?, query: String, best: List<Channel>, elsewhere: Map<String, List<Channel>>): List<Channel> = when (what) {
    TYPING -> {
        fun search(text: String) = Search.everywhere(best, elsewhere, text, spoken = false) { Health.works(it) == false }.distinctBy { it.key }.distinctBy { it.url }.take(MOST_FOUND)
        search(query).ifEmpty { search(Voice.name(query)) }
    }
    ALL -> Showcase.knownFirst(best, Health::rank)
    in elsewhere -> Catalog.best(elsewhere.getValue(what), Health::rank).filter { part == null || if (what == WORLD) Countries.of(it) == part else part in it.categories }
    else -> Showcase.knownFirst(best.filter { what in it.categories }, Health::rank)
}

private fun countryName(code: String) = Countries.name(code, say("en", "hi", "hi"))

/** A row of buttons, of which one is chosen. */
@Composable
fun <T> Chips(options: List<T>, chosen: T, label: (T) -> String, choose: (T) -> Unit) {
    val place = remember { FocusRequester() }
    LazyRow(Modifier.enterAt(place, true).selectableGroup(), rememberLazyListState(options.indexOf(chosen).coerceAtLeast(0)), PaddingValues(start = LEFT, end = RIGHT), horizontalArrangement = Arrangement.spacedBy(if (TV) 14.dp else 10.dp)) {
        items(options, key = { it ?: "" }) { option ->
            val on = option == chosen
            Box((if (on) Modifier.focusRequester(place) else Modifier).ring(18.dp).clip(RoundedCornerShape(18.dp)).background(if (on) Ink.picked else Ink.card).then(if (on) Modifier else Modifier.edge(18.dp)).selectable(on, role = Role.Tab) { choose(option) }.heightIn(min = 54.dp).padding(horizontal = 20.dp), Alignment.Center) {
                Words(label(option), 19.sp, if (on) Color.White else Ink.text)
            }
        }
    }
}

/** What is on this channel; also its country, or among search results its language, unless it is a Hindi one. */
private fun about(c: Channel, searching: Boolean): String {
    val kinds = c.categories.joinToString { lookOf(it).label }
    val from = if (c.place == WORLD) Countries.of(c)?.let(::countryName) else c.place?.takeIf { searching }?.let { lookOf(it).label }
    return if (from == null) kinds else "$from • $kinds"
}

@Composable
private fun ChannelRow(c: Channel, lastWatched: Boolean, searching: Boolean, modifier: Modifier, play: () -> Unit) {
    val known = eachVisit { Health.works(c) }
    val works by produceState(known, known) { value = known; delay(500); value = Health.look(c) }
    Surface(onClick = play, modifier.ring(18.dp), shape = RoundedCornerShape(18.dp), color = Ink.card, border = if (lastWatched) BorderStroke(2.5.dp, Ink.chosen) else null) {
        Row(Modifier.fillMaxWidth().heightIn(min = if (TV) 108.dp else 100.dp).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Logo(c, Modifier.size(84.dp, 66.dp))
            Column(Modifier.weight(1f).padding(start = 14.dp), Arrangement.spacedBy(2.dp)) {
                Words(c.name, 23.sp, lines = 3)
                val about = when {
                    !c.url.startsWith("http") -> say("Needs the VLC app", "VLC ऐप चाहिए", "VLC ऐप चाही")
                    works == false -> say("May be off air now", "अभी बंद हो सकता है", "एखन बंद भऽ सकैत अछि")
                    lastWatched -> say("Last watched", "पिछली बार देखा", "पछिला बेर देखल")
                    "Geo-blocked" in c.notes -> say("May not play in India", "भारत में शायद न चले", "भारत मे साइत नहि चलत")
                    else -> about(c, searching)
                }
                Words(about, 19.sp, if (works == false) Ink.red else Ink.soft, bold = false, lines = 1)
            }
        }
    }
}

@Composable
fun LiveBadge() = Words(say("● LIVE", "● लाइव", "● लाइव"), 15.sp, Color.White, modifier = Modifier.background(Ink.accent, RoundedCornerShape(8.dp)).padding(horizontal = 9.dp, vertical = 2.dp))

/** Which logos have turned out to need a dark background; kept, so that a list does not flicker while it is scrolled. */
private val paleLogos = mutableStateMapOf<String, Boolean>()

private fun look(logo: String, picture: Drawable) {
    if (logo in paleLogos) return
    val small = picture.toBitmap(80, (80 * picture.intrinsicHeight / picture.intrinsicWidth.coerceAtLeast(1)).coerceIn(8, 160))
    val pixels = IntArray(small.width * small.height).also { small.getPixels(it, 0, small.width, 0, 0, small.width, small.height) }
    paleLogos[logo] = pale(pixels, small.width)
}

/** The channel's logo on white, since most logos are drawn for a light background, or on dark when it is white itself; its first letters until it arrives. */
@Composable
fun Logo(c: Channel, modifier: Modifier) = Box(modifier.clip(RoundedCornerShape(12.dp)).background(if (paleLogos[c.logo] == true) Ink.button else Color.White), contentAlignment = Alignment.Center) {
    val letters: @Composable () -> Unit = { Box(contentAlignment = Alignment.Center) { Words(c.name.filter { it.isLetterOrDigit() }.take(2).uppercase(), 27.sp, if (paleLogos[c.logo] == true) Color.White else Ink.button) } }
    if (c.logo == null) letters()
    else SubcomposeAsyncImage(
        ImageRequest.Builder(LocalContext.current).data(c.logo).allowHardware(false).build(), null, Modifier.fillMaxSize().padding(6.dp), // its pixels are looked at
        contentScale = ContentScale.Fit, loading = { letters() }, error = { letters() }, onSuccess = { look(c.logo, it.result.drawable) },
    )
}
