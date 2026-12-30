package app.livetv.home

import android.app.Activity
import android.app.Application
import android.app.UiModeManager
import android.media.AudioManager
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * adb shell am start -n app.livetv.home.test/app.livetv.home.SayActivity --es say "'आज तक चलाओ'"
 * With --ez dark true or false it switches only this test app to dark or light; the phone's own setting stays as it is.
 * With --es pinch out (or in) two fingers spread (or close) on the screen behind it, 8 seconds later.
 * --ei hour 5 makes an hour 5 seconds long, to try the setting that stops the television.
 * --es url http://... opens that address in the player.
 * --ei sound 8 takes the sound away 8 seconds later, as another app's music would.
 * --ez tv true shows on a phone what a television shows, until the app is stopped.
 * --ez traffic true logs how much this app has downloaded.
 */
class SayActivity : ComponentActivity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        if (intent.hasExtra("dark") && android.os.Build.VERSION.SDK_INT >= 31) {
            getSystemService(UiModeManager::class.java).setApplicationNightMode(if (intent.getBooleanExtra("dark", false)) UiModeManager.MODE_NIGHT_YES else UiModeManager.MODE_NIGHT_NO)
            finish(); return
        }
        if (intent.hasExtra("traffic")) { Log.i("Say", "received ${android.net.TrafficStats.getUidRxBytes(android.os.Process.myUid()) / 1024} KB"); finish(); return }
        intent.getStringExtra("pinch")?.let { pinchNext(it == "out"); finish(); return }
        intent.getStringExtra("url")?.let { PlayerActivity.open(this, listOf(Channel("test", "Test channel", it, null, emptyList(), listOf("News"), null, null)), 0); finish(); return }
        if (intent.hasExtra("tv")) { TV = true; startActivity(android.content.Intent(this, TvActivity::class.java)); finish(); return }
        if (intent.hasExtra("sound")) {
            val wait = intent.getIntExtra("sound", 0) * 1000L
            @Suppress("DEPRECATION")
            MainScope().launch { delay(wait); Log.i("Say", "sound taken=${getSystemService(AudioManager::class.java).requestAudioFocus({ }, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)}") }
            finish(); return
        }
        if (intent.hasExtra("hour")) { PlayerActivity.hour = intent.getIntExtra("hour", 0) * 1000L; finish(); return }
        val said = intent.getStringExtra("say").orEmpty()
        lifecycleScope.launch { delay(2500); Log.i("Say", "$said -> played=${Speak.play(this@SayActivity, listOf(said))}"); finish() }
    }

    private fun pinchNext(out: Boolean) = application.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
        override fun onActivityResumed(a: Activity) {
            if (a is SayActivity) return
            a.application.unregisterActivityLifecycleCallbacks(this)
            MainScope().launch { delay(8000); pinch(a, out); Log.i("Say", "pinched ${a.localClassName} out=$out") }
        }
        override fun onActivityCreated(a: Activity, state: Bundle?) = Unit
        override fun onActivityStarted(a: Activity) = Unit
        override fun onActivityPaused(a: Activity) = Unit
        override fun onActivityStopped(a: Activity) = Unit
        override fun onActivitySaveInstanceState(a: Activity, out: Bundle) = Unit
        override fun onActivityDestroyed(a: Activity) = Unit
    })

    /** In the middle of a landscape player, or on the picture at the top of the home screen. */
    private suspend fun pinch(a: Activity, out: Boolean) {
        val x = a.window.decorView.width / 2f
        val y = if (a is PlayerActivity) a.window.decorView.height / 2f else 330f
        val start = SystemClock.uptimeMillis()
        fun send(action: Int, fingers: Int, gap: Float) {
            val properties = Array(fingers) { MotionEvent.PointerProperties().apply { id = it; toolType = MotionEvent.TOOL_TYPE_FINGER } }
            val places = Array(fingers) { MotionEvent.PointerCoords().apply { this.x = if (it == 0) x - gap else x + gap; this.y = y; pressure = 1f; size = 1f } }
            val event = MotionEvent.obtain(start, SystemClock.uptimeMillis(), action, fingers, properties, places, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
            a.dispatchTouchEvent(event); event.recycle()
        }
        val second = MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
        val lift = MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
        val gaps = (0..10).map { 60f + 14f * it }.let { if (out) it else it.reversed() }
        send(MotionEvent.ACTION_DOWN, 1, gaps.first()); send(second, 2, gaps.first())
        for (gap in gaps) { delay(16); send(MotionEvent.ACTION_MOVE, 2, gap) }
        send(lift, 2, gaps.last()); send(MotionEvent.ACTION_UP, 1, gaps.last())
    }
}
