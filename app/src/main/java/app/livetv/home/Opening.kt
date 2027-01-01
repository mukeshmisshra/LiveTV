package app.livetv.home

import android.graphics.drawable.Animatable
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.ImageView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.*
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Whether the app's icon still covers the screen, while the channels are got ready behind it. */
var opening by mutableStateOf(false)
    private set

/** Shows [screen], and before it the icon when the app is [opened] (not when Android only builds the screen anew). */
fun ComponentActivity.show(opened: Boolean, screen: @Composable () -> Unit) {
    opening = opened
    if (!opened) return setContent(content = screen)
    val page = findViewById<ViewGroup>(android.R.id.content)
    var icon: View? = null
    if (Build.VERSION.SDK_INT >= 31 && !TV) {
        // Android itself shows the icon (see the theme) until the first picture is drawn, so that waits:
        // https://developer.android.com/develop/ui/views/launch/splash-screen#suspend-drawing
        setContent(content = screen)
        page.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                if (!opening) page.viewTreeObserver.removeOnPreDrawListener(this)
                return !opening
            }
        })
    } else {
        // Televisions and older phones do not. The icon goes first and alone, because the screens take a slow television a second.
        icon = ImageView(this).apply {
            setBackgroundColor(getColor(R.color.page)); scaleType = ImageView.ScaleType.CENTER
            setImageResource(R.drawable.opening); imageAlpha = 0
        }
        setContentView(icon)
        icon.postDelayed({ // the window has come up by now, or nobody would see the icon pop up
            icon.imageAlpha = 255; (icon.drawable as? Animatable)?.start()
            icon.postOnAnimation { icon.post { page.addView(ComposeView(this).apply { setContent(screen) }, 0) } }
        }, 150)
    }
    lifecycleScope.launch {
        withTimeoutOrNull(5_000) { Repo.all.first { it.hindi.isNotEmpty() }; delay(700) } // the channels, and a moment for their pictures
        opening = false
        reportFullyDrawn() // Android writes down how long it took
        icon?.animate()?.alpha(0f)?.scaleX(1.4f)?.scaleY(1.4f)?.setDuration(300)?.withEndAction { page.removeView(icon) }
    }
}
