package app.livetv.home

import android.app.UiModeManager
import android.content.Context
import android.net.Uri
import android.os.Build
import android.view.KeyEvent
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The same app on a television: lying down, and used with the remote from the sofa. Measures are Google's for a screen of 960 x 540 dp,
 * of which some televisions cut off the edges: https://developer.android.com/design/ui/tv/guides/styles/layouts
 */
var TV = false // set once, when the app starts

/** What a television opens; phones open MainActivity, which stands upright. */
class TvActivity : MainActivity()

/**
 * On a television the theme people choose can be the launcher's (Liquid TV), while the Android below it stays dark for ever.
 * Asked each time the app comes up; Android remembers the answer for this app only. Other launchers do not answer: then Android's own setting counts.
 */
fun followLauncher(context: Context) {
    if (!TV || Build.VERSION.SDK_INT < 31) return
    Repo.scope.launch(Dispatchers.IO) {
        val dark = runCatching { context.contentResolver.call(Uri.parse("content://com.liquidtv.launcher.theme"), "dark", null, null)?.getBoolean("dark") }.getOrNull()
        context.getSystemService(UiModeManager::class.java).setApplicationNightMode(when (dark) { true -> UiModeManager.MODE_NIGHT_YES; false -> UiModeManager.MODE_NIGHT_NO; null -> UiModeManager.MODE_NIGHT_AUTO })
    }
}

/** The space beside what is on the screen. */
val LEFT get() = if (TV) 48.dp else 12.dp
val RIGHT get() = if (TV) 48.dp else 12.dp
val TOP get() = if (TV) 27.dp else 12.dp

/** A row that runs on to the edge of the television, inside something that keeps away from the edges. */
fun Modifier.toTheEdge() = if (!TV) this else layout { row, c ->
    val width = c.maxWidth + (LEFT + RIGHT).roundToPx()
    val placed = row.measure(c.copy(minWidth = width, maxWidth = width))
    layout(c.maxWidth, placed.height) { placed.place(-LEFT.roundToPx(), 0) }
}
val ROW_ENDS get() = if (TV) PaddingValues(start = LEFT, end = RIGHT) else PaddingValues(0.dp)

/** Shows where the remote is: a thick line around it, and a little larger. */
@Composable
fun Modifier.ring(corner: Dp, color: Color = Ink.text): Modifier {
    if (!TV) return this
    var here by remember { mutableStateOf(false) }
    return zIndex(if (here) 1f else 0f).onFocusChanged { here = it.hasFocus }
        .graphicsLayer { scaleX = if (here) 1.03f else 1f; scaleY = scaleX }
        .drawWithContent {
            drawContent()
            if (here) {
                val out = 6.dp.toPx()
                drawRoundRect(color, Offset(-out, -out), Size(size.width + 2 * out, size.height + 2 * out), CornerRadius(corner.toPx() + out), Stroke(4.dp.toPx()))
            }
        }
}

/** For a box to type in: there the remote would only move the cursor, and never get to what is above, below or, while it is [empty], to the menu. */
@Composable
fun Modifier.remoteLeaves(empty: Boolean): Modifier {
    if (!TV) return this
    val focus = LocalFocusManager.current
    val menu = if (LocalLayoutDirection.current == LayoutDirection.Ltr) Key.DirectionLeft else Key.DirectionRight
    return onPreviewKeyEvent {
        val to = when (it.key) { Key.DirectionUp -> FocusDirection.Up; Key.DirectionDown -> FocusDirection.Down; menu -> (if (menu == Key.DirectionLeft) FocusDirection.Left else FocusDirection.Right).takeIf { empty }; else -> null }
        to != null && it.type == KeyEventType.KeyDown && focus.moveFocus(to)
    }
}

/** Puts the remote on one thing when a screen opens; only once, so that it is not pulled back there later. Not while a pointer is used: then nothing can be stood on. */
class Start { var done = false }

@Composable
fun Modifier.startHere(start: Start?): Modifier {
    if (!TV || start == null) return this
    val focus = remember { FocusRequester() }
    val keys = LocalInputModeManager.current.inputMode == InputMode.Keyboard
    LaunchedEffect(keys) { if (keys && !start.done) { start.done = true; focus.requestFocus() } }
    return focusRequester(focus)
}

/** For a whole screen: a pointer (an air mouse, or a phone used as the remote) takes the remote off everything, and then its arrows would do nothing. They go on at [place]. */
@Composable
fun Modifier.neverLost(place: FocusRequester): Modifier {
    if (!TV) return this
    var here by remember { mutableStateOf(false) }
    val lost = !here && !opening && LocalInputModeManager.current.inputMode == InputMode.Keyboard
    LaunchedEffect(lost) { if (lost) { delay(500); place.requestFocus() } } // a new screen needs a moment for its own first place
    return onFocusChanged { here = it.hasFocus }
}

/** For a group of which one is [chosen]: coming from outside, the remote goes to that one, which is at [place]. */
fun Modifier.enterAt(place: FocusRequester, chosen: Boolean) = if (!TV || !chosen) this else focusProperties { onEnter = { place.requestFocus() } }.focusGroup()

/** What the buttons of the remote do while a channel is on. */
enum class Press { NEXT, PREVIOUS, PAUSE, SHOW }

fun pressOf(code: Int) = when (code) {
    KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_MEDIA_NEXT -> Press.NEXT
    KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_MEDIA_PREVIOUS -> Press.PREVIOUS
    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER,
    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE -> Press.PAUSE
    KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_INFO -> Press.SHOW
    else -> null
}
