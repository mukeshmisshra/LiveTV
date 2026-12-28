package app.livetv.home

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput

/** Two fingers spread apart: [zoomed] gets true; brought together: false. Once per gesture, also when the fingers are on a button. */
@Composable
fun Modifier.pinch(zoomed: (Boolean) -> Unit): Modifier {
    val tell by rememberUpdatedState(zoomed)
    return pointerInput(Unit) {
        awaitEachGesture {
            var zoom = 1f
            var told = false
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.changes.count { it.pressed } >= 2) {
                    zoom *= event.calculateZoom()
                    event.changes.forEach { it.consume() } // so it is not also taken as a tap or a swipe
                    if (!told && (zoom > 1.12f || zoom < 0.89f)) { told = true; tell(zoom > 1f) }
                }
            } while (event.changes.any { it.pressed })
        }
    }
}
