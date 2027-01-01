package app.livetv.home

import android.content.Context
import android.view.Gravity
import android.view.TextureView
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** What was last in the rows that take a moment to load, so that the home screen has the same height as before when someone comes back to it. */
class Rows { var mine = emptyList<Channel>(); var added = emptyList<Channel>(); var again = emptyList<Channel>() }

@kotlin.OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(open: (String) -> Unit, ear: Ear, listen: () -> Unit, aside: () -> Dp, last: Rows) {
    val context = LocalContext.current
    val best = bestChannels()
    val loading = Repo.all.collectAsState().value.hindi.isEmpty()
    val status by Repo.status.collectAsState()
    var failed by remember { mutableStateOf(emptySet<String>()) }
    // On a television the row stays as it is while someone is in it, also after a channel was watched: the remote stands on one of them.
    val minutes = if (TV) remember { Store.minutes } else eachVisit { Store.minutes }
    val slides = remember(best, failed, minutes) { Showcase.slides(best, failed, minutes, Health::rank) }
    val popular = remember(best) { Showcase.popular(best, Health::rank) }
    val recents = eachVisit { Store.recents }
    val elsewhere by Repo.elsewhere.collectAsState() // the world list comes a moment after the others
    val categories = remember(best, elsewhere) { newOnesLast(Categories.of(best) + Categories.places(elsewhere, Mine.only)) - OWN } // that one has a row
    val mine by produceState(last.mine, best, elsewhere) { value = withContext(Dispatchers.Default) { Repo.byKey(Mine.channels) }; last.mine = value }
    val added by produceState(last.added, elsewhere) { value = withContext(Dispatchers.Default) { Catalog.best(elsewhere[OWN].orEmpty(), Health::rank) }; last.added = value }
    val again by produceState(last.again, best, elsewhere, recents) { if (!TV) { value = withContext(Dispatchers.Default) { Repo.byKey(recents).take(10) }; last.again = value } }
    val rows = Mine.rows - Mine.hiddenRows.toSet()
    val broken = { c: Channel -> failed = failed + c.url }
    val play = { slide: Slide ->
        val queue = best.filter { slide.kind in it.categories }.let { if (slide.channel in it) it else listOf(slide.channel) + it }
        PlayerActivity.open(context, queue, queue.indexOf(slide.channel))
    }
    val start = remember { Start() }

    // On a television: the row and the place in it where the remote was last. That channel is the large one on top.
    var inRow by rememberSaveable { mutableStateOf("slides") }
    var at by rememberSaveable { mutableIntStateOf(0) }
    // Where the remote itself was, also among the categories; null is the button to watch. It goes back there from another screen.
    var spot by rememberSaveable { mutableStateOf<String?>(null) }
    val back = remember { spot?.takeIf { it.substringBefore(' ') in rows } }
    val deep = remember { booleanArrayOf(false) } // below the first line of the categories
    fun Modifier.reached(name: String, i: Int) = onFocusChanged { if (TV && it.hasFocus) { spot = "$name $i"; deep[0] = name == "categories" && i >= ACROSS; if (name != "categories") { inRow = name; at = i } } }
    @Composable fun Modifier.returnHere(name: String, i: Int) = reached(name, i).startHere(start.takeIf { back == "$name $i" })
    fun logosOf(name: String) = when (name) { "mine" -> mine; "added" -> added; "popular" -> popular; else -> emptyList() }
    fun slide(name: String, i: Int) = if (name == "slides") slides.getOrNull(i) else logosOf(name).getOrNull(i)?.let { Slide(it.categories.first(), it) }
    val onTop = if (!TV) null else (if (inRow in rows) slide(inRow, at) else null) ?: rows.firstNotNullOfOrNull { slide(it, 0) }

    CompositionLocalProvider(LocalQuiet provides (ear.busy || ear.box)) { Box {
        if (onTop != null) OnTop(onTop, Modifier.onFocusChanged { if (it.hasFocus) spot = null }.startHere(start.takeIf { back == null }), broken, aside) {
            val side = logosOf(inRow)
            if (side.getOrNull(at) == onTop.channel) PlayerActivity.open(context, side, at) else play(onTop)
        }
        val sideways = LocalBringIntoViewSpec.current
        // On a television the row the remote reaches comes to the top with its heading, so that no cut-off names of the row before are left there.
        val heading = with(LocalDensity.current) { 24.dp + (23.sp * 1.3f).toDp() }
        // The lower lines of the categories have no heading: there the line before goes out of sight as a whole.
        val upwards = with(LocalDensity.current) { heading.toPx() to 12.dp.toPx() }.let { (room, gap) -> remember(room, gap) {
            object : BringIntoViewSpec { override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) = offset - if (deep[0]) gap else room }
        } }
        CompositionLocalProvider(LocalBringIntoViewSpec provides if (TV) upwards else sideways) { LazyVerticalGrid(
            GridCells.Fixed(if (TV) ACROSS else if (bigLetters()) 3 else 4), Modifier.padding(top = if (onTop != null) ON_TOP else 0.dp),
            // So much room below that the last line can come to the top as well.
            contentPadding = if (onTop != null) PaddingValues(LEFT, 14.dp, RIGHT, 140.dp) else if (TV) PaddingValues(LEFT, TOP, RIGHT, TOP) else PaddingValues(vertical = 12.dp, horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val full: LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }
            /** Logos side by side; the remote on one of them makes it the large one on top. */
            fun logos(name: String) = item(span = full) { CompositionLocalProvider(LocalBringIntoViewSpec provides sideways) {
                val channels = logosOf(name)
                LazyRow(Modifier.toTheEdge(), contentPadding = ROW_ENDS, horizontalArrangement = Arrangement.spacedBy(if (TV) 16.dp else 12.dp)) {
                    itemsIndexed(channels, key = { _, c -> c.key }) { i, c -> PopularTile(c, Modifier.returnHere(name, i)) { PlayerActivity.open(context, channels, i) } }
                }
            } }
            /** The name of a row, and on a phone the way to the page with all of its channels. */
            fun heading(name: String, all: String) = item(span = full) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Words(name, 23.sp, modifier = Modifier.weight(1f).title())
                    if (!TV) Box(Modifier.clip(RoundedCornerShape(12.dp)).clickable { open(all) }.heightIn(min = 52.dp).padding(horizontal = 8.dp), Alignment.Center) { Words(say("See All ›", "सभी देखें ›", "सभ देखू ›"), 19.sp, Ink.soft) }
                }
            }
            if (!TV) item(span = full) { SearchBar(search = { open(TYPING) }, ear, listen, who = { open(WHO) }, settings = { open(SETTINGS) }) }
            val offline = status == Repo.Status.OFFLINE && !Repo.online() // the list's own page can be down while the channels play
            if (loading || offline) item(span = full) {
                val text = if (offline) say("No internet connection", "इंटरनेट नहीं है", "इंटरनेट नहि अछि") else say("Loading channels…", "चैनल आ रहे हैं…", "चैनल आबि रहल अछि…")
                Announce(text)
                Words(text, 21.sp, if (offline) Ink.red else Ink.soft)
            }
            for (name in rows) when (name) {
                "slides" -> if (slides.isNotEmpty()) item(span = full) {
                    // Below another row it gets the room a heading would have: it has none, and the names of the row before must not show there.
                    if (TV) CompositionLocalProvider(LocalBringIntoViewSpec provides sideways) { Box(Modifier.padding(top = if (name == rows.first()) 0.dp else heading - 12.dp)) { SlideRow(slides, onTop?.channel.takeIf { inRow == name }, broken, { Modifier.returnHere(name, it) }, play) } }
                    else Slides(slides, broken, play)
                }
                "mine" -> if (mine.isNotEmpty()) {
                    item(span = full) { Words(say("My channels", "मेरे चैनल", "हमर चैनल"), 23.sp, modifier = Modifier.title()) }
                    logos(name)
                }
                "added" -> if (added.isNotEmpty()) { heading(lookOf(OWN).label, OWN); logos(name) }
                "again" -> if (again.isNotEmpty()) {
                    item(span = full) { Words(say("Watch Again", "फिर देखें", "फेर देखू"), 23.sp, modifier = Modifier.title()) }
                    item(span = full) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            // Without keys: they would keep the old first channel in place, and the one just watched would be hidden before it.
                            itemsIndexed(again) { i, c -> PictureTile(c, 156.dp, broken = { }) { PlayerActivity.open(context, again, i) } }
                        }
                    }
                }
                "popular" -> if (popular.isNotEmpty()) { heading(say("Popular Channels", "लोकप्रिय चैनल", "लोकप्रिय चैनल"), ALL); logos(name) }
                "categories" -> {
                    item(span = full) { Words(say("Categories", "कैटेगरी", "कैटेगरी"), 23.sp, modifier = Modifier.padding(top = 4.dp).title()) }
                    itemsIndexed(categories, key = { _, it -> it }) { i, it -> CategoryTile(lookOf(it), Modifier.returnHere(name, i).startHere(start.takeIf { i == 0 && back == null && rows == listOf(name) })) { open(it) } }
                }
            }
        } }
    } }
}

/** While the app listens, the channel on the home screen must not talk into it. */
private val LocalQuiet = compositionLocalOf { false }

/** Looks like a box to type in; tapping it opens the search with the keyboard, its microphone starts listening at once. */
@Composable
private fun SearchBar(search: () -> Unit, ear: Ear, listen: () -> Unit, who: () -> Unit, settings: () -> Unit) = Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), Arrangement.spacedBy(12.dp)) {
    val person = Profiles.now.takeIf { Profiles.all.size > 1 }
    Surface(onClick = search, shape = RoundedCornerShape(18.dp), color = Ink.card, modifier = Modifier.weight(1f)) {
        Row(Modifier.heightIn(min = 60.dp).padding(start = 16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            if (person == null) Icon(Icons.Filled.Search, null, Modifier.size(32.dp), tint = Ink.soft) // else the word needs the room
            Words(ear.says ?: say("Search", "खोजें", "खोजू"), 21.sp, if (ear.live) Ink.red else Ink.soft, bold = false, lines = 1, modifier = Modifier.weight(1f))
            Microphone(ear, listen)
        }
    }
    if (person != null) Surface(onClick = who, shape = RoundedCornerShape(18.dp), color = Ink.card, modifier = Modifier.width(60.dp).fillMaxHeight().semantics { contentDescription = person.name }) {
        Box(contentAlignment = Alignment.Center) { Face(person.face, person.color, 46.dp) }
    }
    Surface(onClick = settings, shape = RoundedCornerShape(18.dp), color = Ink.card, modifier = Modifier.width(60.dp).fillMaxHeight()) {
        Box(contentAlignment = Alignment.Center) { Icon(Icons.Filled.Settings, say("Settings", "सेटिंग", "सेटिंग"), Modifier.size(34.dp), tint = Ink.text) }
    }
}

@Composable
private fun PopularTile(c: Channel, modifier: Modifier, play: () -> Unit) = Surface(onClick = play, modifier.ring(18.dp), shape = RoundedCornerShape(18.dp), color = Ink.card) {
    Column(Modifier.width(if (TV) 129.dp else 112.dp).height(88.dp + with(LocalDensity.current) { (17.sp * 2.6f).toDp() }).padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Logo(c, Modifier.fillMaxWidth().height(68.dp))
        Box(Modifier.fillMaxSize(), Alignment.Center) { 
            // A long word shrinks a little instead of being cut.
            Text(c.name.removeSuffix(" HD"), color = Ink.text, autoSize = TextAutoSize.StepBased(11.sp, 17.sp, 0.5.sp), fontWeight = FontWeight.Bold, maxLines = 2, textAlign = TextAlign.Center, lineHeight = 1.25.em)
        }
    }
}

@Composable
private fun CategoryTile(look: Look, modifier: Modifier, open: () -> Unit) = Column(
    modifier.ring(20.dp).clip(RoundedCornerShape(20.dp)).clickable(onClick = open).padding(bottom = 6.dp), horizontalAlignment = Alignment.CenterHorizontally,
) {
    val size = with(LocalDensity.current) { (if (!TV && bigLetters()) 62.dp else 46.dp).toSp() } // a picture, so it only grows with its tile
    val shape = Modifier.fillMaxWidth().aspectRatio(1.05f).clip(RoundedCornerShape(20.dp))
    if (look.picture != null) Image(painterResource(look.picture), null, shape.glassTile(null, 20.dp), contentScale = ContentScale.Crop)
    else Box(shape.glassTile(look.color, 20.dp), Alignment.Center) {
        Text(look.icon, Modifier.clearAndSetSemantics { }, style = TextStyle(fontSize = size, shadow = Shadow(Color(0x59000000), Offset(0f, 6f), 16f)))
    }
    // Long names such as "Parliament" shrink a little instead of breaking. Only the width may shrink them: Hindi letters are taller than any fixed height.
    Text(look.label, Modifier.padding(top = 6.dp).heightIn(min = with(LocalDensity.current) { (17.sp * 1.65f).toDp() }).wrapContentHeight(), Ink.text, autoSize = TextAutoSize.StepBased(11.sp, 17.sp, 0.5.sp), fontWeight = FontWeight.Bold, maxLines = 1, textAlign = TextAlign.Center)
}

/** Whether four names no longer fit side by side on a phone, by its own text size and the one chosen in the app. */
@Composable
private fun bigLetters() = LocalDensity.current.fontScale > 1.2f

/** Tenths of a second until the next slide; a channel that plays needs a moment before it is seen at all. */
private val TURN get() = if (Options.autoPlay && !Options.dataSaver) 150 else 40

/** One picture is taken at a time: first of the slide that is looked at, then of the next two, which would not have the time once it is their turn. */
private fun toTake(slides: List<Slide>, on: Int) = if (Options.autoPlay) on else (on..on + 2).firstOrNull { it < slides.size && slides[it].channel.url !in Stills.pictures } ?: on

/** The big pictures on top. Nothing plays until one is tapped. A bar among the dots fills up, so nobody is surprised when the next one comes. */
@Composable
private fun Slides(slides: List<Slide>, broken: (Channel) -> Unit, play: (Slide) -> Unit) {
    val pager = rememberPagerState { slides.size }
    LaunchedEffect(slides.first().channel.key) { pager.scrollToPage(0) } // a different first channel: show it
    val awake = awake()
    val held by pager.interactionSource.collectIsDraggedAsState()
    var gone by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(awake, held, pager.settledPage, slides.size) {
        gone = 0f
        if (!awake || held || slides.size < 2) return@LaunchedEffect
        // Not an animation: that would redraw at every frame, and on phones with animations turned off it would be over at once.
        val turn = TURN
        for (step in 1..turn) { delay(100); gone = step / turn.toFloat() }
        gone = 0f
        pager.animateScrollToPage((pager.settledPage + 1) % slides.size)
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        val turn = toTake(slides, pager.settledPage)
        val letters = LocalDensity.current.fontScale
        val shape = if (letters > 1.6f) 1.25f else if (bigLetters()) 1.5f else 1.7f // room for the words and the button
        HorizontalPager(pager, beyondViewportPageCount = 2, pageSpacing = 12.dp, key = { slides[it].channel.url }) { i ->
            SlideCard(slides[i], Modifier.fillMaxWidth().aspectRatio(shape), inView = awake && turn == i, broken) { play(slides[i]) }
        }
        Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(9.dp)) {
            val ink = Ink.text
            for (i in slides.indices) {
                val here = i == pager.currentPage
                Box(Modifier.size(if (here) 48.dp else 11.dp, 11.dp).clip(CircleShape).background(Ink.soft.copy(alpha = 0.7f)).drawBehind {
                    if (here) drawRoundRect(ink, Offset(if (layoutDirection == LayoutDirection.Ltr) 0f else size.width * (1 - gone), 0f), size.copy(width = size.width * gone), cornerRadius = CornerRadius(size.height / 2))
                })
            }
        }
    }
}

/** On a television: the same channels side by side. They never move by themselves; the one the remote is on, [onTop], is the large one above them. */
@Composable
private fun SlideRow(slides: List<Slide>, onTop: Channel?, broken: (Channel) -> Unit, place: @Composable (Int) -> Modifier, play: (Slide) -> Unit) {
    val on = slides.indexOfFirst { it.channel == onTop }
    LazyRow(Modifier.toTheEdge(), contentPadding = ROW_ENDS, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        // Without keys: when a channel turns out to be dead, the next one takes its place under the remote.
        itemsIndexed(slides) { i, slide ->
            val c = slide.channel
            // A dead one leaves the row only if it comes after the one the remote is on, which would move otherwise.
            PictureTile(c, 166.dp, place(i), chosen = i == on, { if (i > on) broken(it) }) { play(slide) }
        }
    }
}

/** What is on, and the name below it. The [chosen] one is also the large one, which takes the picture itself. */
@Composable
private fun PictureTile(c: Channel, width: Dp, modifier: Modifier = Modifier, chosen: Boolean = false, broken: (Channel) -> Unit, play: () -> Unit) =
    Column(modifier.ring(18.dp).width(width).clip(RoundedCornerShape(18.dp)).clickable(onClick = play), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().aspectRatio(16 / 9f).clip(RoundedCornerShape(18.dp)).then(if (chosen) Modifier.border(4.dp, Ink.chosen, RoundedCornerShape(18.dp)) else Modifier)) {
            Still(c, take = myTurn(c) && !chosen, live = false, broken, Modifier.padding(if (chosen) 4.dp else 0.dp))
        }
        // A long name shrinks a little before it is cut.
        Text(c.name.removeSuffix(" HD"), Modifier.padding(4.dp), Ink.text, autoSize = TextAutoSize.StepBased(15.sp, 17.sp, 0.5.sp), letterSpacing = 0.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }

/** Held by the tile that takes its picture: one after the other, so that little runs at once. */
private val camera = Mutex()

/** Whether it is the turn of this tile to take its picture, when that is missing or old. Only tiles on the screen wait for one. */
@Composable
private fun myTurn(c: Channel): Boolean {
    val context = LocalContext.current
    val awake = awake()
    var mine by remember(c.url) { mutableStateOf(false) }
    LaunchedEffect(c.url, awake, Options.dataSaver) {
        if (!awake || Options.dataSaver) return@LaunchedEffect
        camera.withLock {
            if (!Stills.load(context, c)) return@LaunchedEffect
            try {
                mine = true
                withTimeoutOrNull(12_000) { snapshotFlow { Stills.pictures[c.url] }.drop(1).first() } // one that does not answer must not hold up the others
            } finally { mine = false }
        }
    }
    return mine
}

/** Whether the app is in front. Otherwise no video runs. */
@Composable
private fun awake(): Boolean {
    var awake by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) { awake = true; onPauseOrDispose { awake = false } }
    return awake
}

/** How much of the television the large channel takes; the rows move below it. */
private val ON_TOP = 244.dp

/** So many categories side by side on a television. */
private const val ACROSS = 7

/**
 * On a television: the channel the remote is on, over the whole screen, and a button to watch it. Only the picture stays when the screen moves [aside] for the menu. After a moment it plays, with its sound.
 * It stops again after two minutes, so that a television left on here does not use the internet all day.
 */
@Composable
private fun OnTop(slide: Slide, button: Modifier, broken: (Channel) -> Unit, aside: () -> Dp, play: () -> Unit) {
    val c = slide.channel
    val awake = awake()
    var rested by remember(c.url, awake) { mutableStateOf(false) }
    LaunchedEffect(c.url, awake) { if (awake) { delay(600); rested = true; delay(120_000); rested = false } }
    val page = Ink.page
    val (from, to) = ends()
    Box(Modifier.fillMaxWidth().aspectRatio(16 / 9f).clearAndSetSemantics { }) {
        Still(c, rested, live = rested && Options.autoPlay && !Options.dataSaver, broken, Modifier.offset { IntOffset(-aside().roundToPx(), 0) })
        // Into the colour of the page, where the words and the rows stand.
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to page, 0.22f to page.copy(alpha = 0.94f), 0.38f to page.copy(alpha = 0.72f), 0.56f to page.copy(alpha = 0f), startX = from, endX = to))
            .background(Brush.verticalGradient(0.28f to page.copy(alpha = 0f), 0.47f to page.copy(alpha = 0.78f), 0.85f to page)))
    }
    Column(Modifier.padding(start = LEFT, top = TOP).width(330.dp), Arrangement.spacedBy(2.dp)) {
        LiveBadge()
        Text(c.name.removeSuffix(" HD"), color = Ink.text, autoSize = TextAutoSize.StepBased(24.sp, 46.sp, 1.sp), fontWeight = FontWeight.Bold, maxLines = 1)
        Words(lookOf(slide.kind).label, 21.sp, bold = false, lines = 1)
        WatchButton(Modifier.padding(top = 12.dp).then(button).ring(18.dp).clip(RoundedCornerShape(18.dp)).clickable(role = Role.Button, onClick = play))
    }
}

/** From the side where the words are to the other one: in Urdu they are on the right. */
@Composable
private fun ends() = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 0f to Float.POSITIVE_INFINITY else Float.POSITIVE_INFINITY to 0f

@Composable
private fun WatchButton(modifier: Modifier = Modifier) = Row(modifier.background(Ink.accent, RoundedCornerShape(18.dp)).heightIn(min = 56.dp).padding(start = 14.dp, end = 24.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
    Icon(Icons.Filled.PlayArrow, null, Modifier.size(36.dp), tint = Color.White)
    Words(say("Watch", "देखें", "देखू"), 23.sp, Color.White)
}

/** On a phone. All of it can be tapped, not only what looks like a button. */
@Composable
private fun SlideCard(slide: Slide, modifier: Modifier, inView: Boolean, broken: (Channel) -> Unit, play: () -> Unit) =
    Box(modifier.clip(RoundedCornerShape(22.dp)).background(Ink.card).pinch { if (it) play() }.clickable { play() }) {
        Still(slide.channel, inView, live = inView && Options.autoPlay && !Options.dataSaver && !PlayerActivity.small, broken)
        val (from, to) = ends()
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to Color(0xED000000), 0.55f to Color(0xCC000000), 0.92f to Color.Transparent, startX = from, endX = to)))
        Column(Modifier.fillMaxHeight().fillMaxWidth(0.66f).padding(16.dp), Arrangement.spacedBy(3.dp, Alignment.Bottom)) {
            LiveBadge()
            Text(slide.channel.name, color = Color.White, autoSize = TextAutoSize.StepBased(16.sp, 30.sp, 0.5.sp), fontWeight = FontWeight.Bold, maxLines = 1)
            Words(lookOf(slide.kind).label, 19.sp, Color.White, bold = false, lines = 1)
            WatchButton(Modifier.padding(top = 5.dp))
        }
    }

/** A still picture of the channel, or its logo until there is one. With auto play it turns into the running channel, with its sound. */
@Composable
private fun Still(c: Channel, take: Boolean, live: Boolean, broken: (Channel) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val picture = Stills.pictures[c.url]
    val old by produceState(false, c.url, take, picture) { value = Stills.load(context, c) }
    Box(modifier.fillMaxSize()) {
        var ready by remember(c.url, live) { mutableStateOf(false) }
        if (live || take && old && !Options.dataSaver) key(c.url, live) { Camera(c, live, broken) { ready = true } }
        // Covers the camera, so without auto play the video it looks at for a moment is never seen.
        if (!live || !ready) Box(Modifier.fillMaxSize().background(Ink.card), BiasAlignment(0.5f, -0.3f)) { // to the right of the words on the large ones
            if (picture != null) Image(picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Logo(c, Modifier.size(112.dp, 60.dp))
        }
    }
}

/** Opens the channel and keeps one picture of it; [live] goes on playing after that and is heard. */
@OptIn(UnstableApi::class)
@Composable
private fun Camera(c: Channel, live: Boolean, broken: (Channel) -> Unit, started: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var ready by remember { mutableStateOf(false) }
    val picture = remember { Picture(context) }
    val quiet by rememberUpdatedState(LocalQuiet.current)
    DisposableEffect(Unit) {
        val player = if (TV && live) Streams.player(context, c, 1280, 720) else Streams.player(context, c, 640, 360, brief = !live)
        if (live) { player.setAudioAttributes(Streams.SOUND, true); player.setHandleAudioBecomingNoisy(true) }
        else player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true).build()
        val volume = scope.launch { snapshotFlow { quiet }.collect { player.volume = if (it) 0f else 1f } }
        player.addListener(object : Player.Listener {
            override fun onVideoSizeChanged(size: VideoSize) { if (size.height > 0) picture.frame.setAspectRatio(size.width * size.pixelWidthHeightRatio / size.height) }
            override fun onRenderedFirstFrame() { ready = true; started() }
            override fun onPlayerError(error: PlaybackException) {
                val busy = error.errorCode == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED || error.errorCode == PlaybackException.ERROR_CODE_DECODING_RESOURCES_RECLAIMED
                if (!ready && !busy && Repo.online()) broken(c) // not the channel's fault if the device has no decoder left
            }
        })
        player.setVideoTextureView(picture.texture)
        player.prepare()
        onDispose { volume.cancel(); player.release() }
    }
    LaunchedEffect(ready) { if (ready) { delay(700); picture.texture.run { if (width > 0) getBitmap(640, 640 * height / width) else null }?.let { Stills.keep(context.applicationContext, c, it) } } }
    AndroidView({ picture }, Modifier.fillMaxSize())
}

/** Fills the whole slide; what does not fit is cut off at the edges. */
@OptIn(UnstableApi::class)
private class Picture(context: Context) : FrameLayout(context) {
    val texture = TextureView(context)
    val frame = AspectRatioFrameLayout(context).apply { resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM; addView(texture) }
    init { addView(frame, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT, Gravity.CENTER)) }
}
