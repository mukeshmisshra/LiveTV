package app.livetv.home

import android.content.Context
import android.view.Gravity
import android.view.TextureView
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
import kotlinx.coroutines.delay

@Composable
fun HomeScreen(open: (String) -> Unit, ear: Ear, listen: () -> Unit) {
    val context = LocalContext.current
    val best = bestChannels()
    val status by Repo.status.collectAsState()
    var failed by remember { mutableStateOf(emptySet<String>()) }
    val minutes = eachVisit { Store.minutes }
    val slides = remember(best, failed, minutes) { Showcase.slides(best, failed, minutes, Health::rank) }
    val popular = remember(best) { Showcase.popular(best, Health::rank) }
    val categories = remember(best) { Categories.of(best) + Categories.ELSEWHERE }

    val start = remember { Start() }
    LazyVerticalGrid(
        GridCells.Fixed(if (TV) 6 else if (bigLetters()) 3 else 4), contentPadding = if (TV) PaddingValues(LEFT, TOP, RIGHT, TOP) else PaddingValues(vertical = 12.dp, horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val full: LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }
        if (!TV) item(span = full) { SearchBar(search = { open(TYPING) }, ear, listen, settings = { open(SETTINGS) }) }
        val offline = status == Repo.Status.OFFLINE && !Repo.online() // the list's own page can be down while the channels play
        if (best.isEmpty() || offline) item(span = full) {
            Words(if (offline) say("No internet connection", "इंटरनेट नहीं है", "इंटरनेट नहि अछि") else say("Loading channels…", "चैनल आ रहे हैं…", "चैनल आबि रहल अछि…"), 20.sp, if (offline) Ink.red else Ink.soft)
        }
        if (slides.isNotEmpty()) item(span = full) {
            val broken = { c: Channel -> failed = failed + c.url }
            val play = { slide: Slide ->
                val queue = best.filter { slide.kind in it.categories }.let { if (slide.channel in it) it else listOf(slide.channel) + it }
                PlayerActivity.open(context, queue, queue.indexOf(slide.channel))
            }
            if (TV) SlideRow(slides, start, broken, play) else Slides(slides, broken, play)
        }
        if (popular.isNotEmpty()) {
            item(span = full) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Words(say("Popular Channels", "लोकप्रिय चैनल", "लोकप्रिय चैनल"), 23.sp, modifier = Modifier.weight(1f))
                    if (!TV) Box(Modifier.clip(RoundedCornerShape(12.dp)).clickable { open(ALL) }.heightIn(min = 52.dp).padding(horizontal = 8.dp), Alignment.Center) { Words(say("See All ›", "सभी देखें ›", "सभ देखू ›"), 19.sp, Ink.soft) }
                }
            }
            item(span = full) {
                LazyRow(Modifier.toTheEdge(), contentPadding = ROW_ENDS, horizontalArrangement = Arrangement.spacedBy(if (TV) 16.dp else 12.dp)) {
                    itemsIndexed(popular, key = { _, c -> c.key }) { i, c -> PopularTile(c) { PlayerActivity.open(context, popular, i) } }
                    // With the remote it is found at the end of the row, not above it.
                    if (TV) item { BigButton(say("See All ›", "सभी देखें ›", "सभ देखू ›"), Ink.card, Ink.text, modifier = Modifier.width(150.dp)) { open(ALL) } }
                }
            }
        }
        item(span = full) { Words(say("Categories", "कैटेगरी", "कैटेगरी"), 23.sp, modifier = Modifier.padding(top = 4.dp)) }
        items(categories, key = { it }) { CategoryTile(lookOf(it)) { open(it) } }
    }
}

/** Looks like a box to type in; tapping it opens the search with the keyboard, its microphone starts listening at once. */
@Composable
private fun SearchBar(search: () -> Unit, ear: Ear, listen: () -> Unit, settings: () -> Unit) = Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), Arrangement.spacedBy(12.dp)) {
    Surface(onClick = search, shape = RoundedCornerShape(18.dp), color = Ink.card, modifier = Modifier.weight(1f)) {
        Row(Modifier.heightIn(min = 60.dp).padding(start = 16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Icon(Icons.Filled.Search, null, Modifier.size(32.dp), tint = Ink.soft)
            Words(ear.says ?: say("Search", "खोजें", "खोजू"), 21.sp, if (ear.live) Ink.red else Ink.soft, bold = false, lines = 1, modifier = Modifier.weight(1f))
            Microphone(ear, listen)
        }
    }
    Surface(onClick = settings, shape = RoundedCornerShape(18.dp), color = Ink.card, modifier = Modifier.width(60.dp).fillMaxHeight()) {
        Box(contentAlignment = Alignment.Center) { Icon(Icons.Filled.Settings, if (Updates.waiting) say("Settings, new version", "सेटिंग, नया वर्ज़न", "सेटिंग, नव वर्ज़न") else say("Settings", "सेटिंग", "सेटिंग"), Modifier.size(34.dp).dot(Updates.waiting), tint = Ink.text) }
    }
}

@Composable
private fun PopularTile(c: Channel, play: () -> Unit) = Surface(onClick = play, Modifier.ring(18.dp), shape = RoundedCornerShape(18.dp), color = Ink.card) {
    Column(Modifier.width(if (TV) 129.dp else 112.dp).height(88.dp + with(LocalDensity.current) { (17.sp * 2.6f).toDp() }).padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Logo(c, Modifier.fillMaxWidth().height(68.dp))
        Box(Modifier.fillMaxSize(), Alignment.Center) { 
            // A long word shrinks a little instead of being cut.
            Text(c.name.removeSuffix(" HD"), color = Ink.text, autoSize = TextAutoSize.StepBased(11.sp, 17.sp, 0.5.sp), fontWeight = FontWeight.Bold, maxLines = 2, textAlign = TextAlign.Center, lineHeight = 1.25.em)
        }
    }
}

@Composable
private fun CategoryTile(look: Look, open: () -> Unit) = Column(
    Modifier.ring(20.dp).clip(RoundedCornerShape(20.dp)).clickable(onClick = open).padding(bottom = 6.dp), horizontalAlignment = Alignment.CenterHorizontally,
) {
    // Lit from the upper left, like a real button.
    val paint = Brush.linearGradient(listOf(lerp(look.color, Color.White, 0.42f), look.color, lerp(look.color, Color.Black, 0.28f)))
    val size = with(LocalDensity.current) { (if (!TV && bigLetters()) 62.dp else 46.dp).toSp() } // a picture, so it only grows with its tile
    val shape = Modifier.fillMaxWidth().aspectRatio(1.05f).clip(RoundedCornerShape(20.dp))
    if (look.picture != null) Image(painterResource(look.picture), null, shape, contentScale = ContentScale.Crop)
    else Box(shape.background(paint).drawBehind {
        drawCircle(Color.White.copy(alpha = 0.16f), radius = this.size.width * 0.62f, center = Offset(this.size.width * 0.12f, 0f))
    }, Alignment.Center) {
        Text(look.icon, Modifier.clearAndSetSemantics { }, style = TextStyle(fontSize = size, shadow = Shadow(Color(0x73000000), Offset(0f, 5f), 12f)))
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
    var awake by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) { awake = true; onPauseOrDispose { awake = false } }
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
        HorizontalPager(pager, beyondViewportPageCount = 2, pageSpacing = 12.dp, key = { slides[it].channel.url }) { i ->
            SlideCard(slides[i], Modifier.fillMaxWidth().aspectRatio(1.75f), inView = awake && turn == i, broken) { play(slides[i]) }
        }
        Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(9.dp)) {
            val ink = Ink.text
            for (i in slides.indices) {
                val here = i == pager.currentPage
                Box(Modifier.size(if (here) 48.dp else 11.dp, 11.dp).clip(CircleShape).background(Ink.soft.copy(alpha = 0.7f)).drawBehind {
                    if (here) drawRoundRect(ink, size = size.copy(width = size.width * gone), cornerRadius = CornerRadius(size.height / 2))
                })
            }
        }
    }
}

/** On a television: large pictures side by side. They never move by themselves, so OK always opens the one that was meant. */
@Composable
private fun SlideRow(slides: List<Slide>, start: Start, broken: (Channel) -> Unit, play: (Slide) -> Unit) {
    var on by remember { mutableIntStateOf(0) }
    var awake by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) { awake = true; onPauseOrDispose { awake = false } }
    val turn = toTake(slides, on)
    LazyRow(Modifier.toTheEdge(), contentPadding = ROW_ENDS, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        // Without keys: when a channel turns out to be dead, the next one takes its place under the remote.
        itemsIndexed(slides) { i, slide ->
            SlideCard(slide, Modifier.startHere(start.takeIf { i == 0 }).onFocusChanged { if (it.hasFocus) on = i }.ring(22.dp).size(344.dp, 194.dp), inView = awake && turn == i, broken) { play(slide) }
        }
    }
}

@Composable
private fun SlideCard(slide: Slide, modifier: Modifier, inView: Boolean, broken: (Channel) -> Unit, play: () -> Unit) {
    var running by remember(slide.channel.url) { mutableStateOf(false) }
    Box(modifier.clip(RoundedCornerShape(22.dp)).background(Ink.card).pinch { if (it) play() }.clickable { play() }) {
        Still(slide.channel, inView, broken) { running = it }
        // Darker on a television, where the text stands on the news ticker of the picture.
        val shade = if (TV) Brush.verticalGradient(0f to Color.Transparent, 0.38f to Color(0xD9000000), 0.62f to Color.Black) else Brush.verticalGradient(listOf(Color.Transparent, Color(0xF2000000)))
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().background(shade).padding(start = 16.dp, end = 16.dp, top = 44.dp, bottom = 14.dp)) {
            LiveBadge()
            Words(slide.channel.name, 27.sp, Color.White, lines = 1, modifier = Modifier.padding(top = 4.dp))
            val how = if (TV) say("Press OK to watch", "देखने के लिए OK दबाएँ", "देखबाक लेल OK दबाउ") else say("Tap to watch", "देखने के लिए दबाएँ", "देखबाक लेल दबाउ")
            Words("${lookOf(slide.kind).label} • $how", 18.sp, Color.White, bold = false, lines = if (TV) 1 else Int.MAX_VALUE)
        }
        if (!running && !TV) Icon(Icons.Filled.PlayArrow, null, Modifier.align(Alignment.Center).padding(bottom = 44.dp).size(84.dp).background(Color(0xB3000000), CircleShape).border(3.dp, Color.White, CircleShape).padding(12.dp), tint = Color.White)
    }
}

/** A still picture of the channel, or its logo until there is one. With auto play it turns into the running channel, without sound. */
@Composable
private fun Still(c: Channel, inView: Boolean, broken: (Channel) -> Unit, running: (Boolean) -> Unit) {
    val context = LocalContext.current
    val picture = Stills.pictures[c.url]
    val old by produceState(false, c.url, inView, picture) { value = Stills.load(context, c) }
    Box(Modifier.fillMaxSize()) {
        val live = inView && Options.autoPlay && !Options.dataSaver
        var ready by remember(c.url, live) { mutableStateOf(false) }
        LaunchedEffect(live && ready) { running(live && ready) }
        if (live || inView && old && !Options.dataSaver) key(c.url, live) { Camera(c, live, broken) { ready = true } }
        // Covers the camera, so without auto play the video it looks at for a moment is never seen.
        if (!live || !ready) Box(Modifier.fillMaxSize().background(Ink.card), if (TV) Alignment.TopCenter else Alignment.TopStart) { // on a phone the play button is in the middle
            if (picture != null) Image(picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Logo(c, Modifier.padding(start = if (TV) 0.dp else 16.dp, top = 14.dp).size(if (TV) 118.dp else 112.dp, 60.dp))
        }
    }
}

/** Opens the channel without sound and keeps one picture of it; [live] goes on playing after that. */
@OptIn(UnstableApi::class)
@Composable
private fun Camera(c: Channel, live: Boolean, broken: (Channel) -> Unit, started: () -> Unit) {
    val context = LocalContext.current
    var ready by remember { mutableStateOf(false) }
    val picture = remember { Picture(context) }
    DisposableEffect(Unit) {
        val player = Streams.player(context, c, 640, 360, brief = !live)
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true).build()
        player.addListener(object : Player.Listener {
            override fun onVideoSizeChanged(size: VideoSize) { if (size.height > 0) picture.frame.setAspectRatio(size.width * size.pixelWidthHeightRatio / size.height) }
            override fun onRenderedFirstFrame() { ready = true; started() }
            override fun onPlayerError(error: PlaybackException) { if (Repo.online()) broken(c) }
        })
        player.setVideoTextureView(picture.texture)
        player.prepare()
        onDispose { player.release() }
    }
    LaunchedEffect(ready) { if (ready) { delay(700); picture.texture.bitmap?.let { Stills.keep(context.applicationContext, c, it) } } }
    AndroidView({ picture }, Modifier.fillMaxSize())
}

/** Fills the whole slide; what does not fit is cut off at the edges. */
@OptIn(UnstableApi::class)
private class Picture(context: Context) : FrameLayout(context) {
    val texture = TextureView(context)
    val frame = AspectRatioFrameLayout(context).apply { resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM; addView(texture) }
    init { addView(frame, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT, Gravity.CENTER)) }
}
