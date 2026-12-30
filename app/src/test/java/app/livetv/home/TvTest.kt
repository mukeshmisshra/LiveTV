package app.livetv.home

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TvTest {
    @Test fun `the remote changes and stops the channel`() {
        assertEquals(Press.NEXT, pressOf(KeyEvent.KEYCODE_DPAD_UP))
        assertEquals(Press.NEXT, pressOf(KeyEvent.KEYCODE_CHANNEL_UP))
        assertEquals(Press.PREVIOUS, pressOf(KeyEvent.KEYCODE_DPAD_DOWN))
        assertEquals(Press.PREVIOUS, pressOf(KeyEvent.KEYCODE_CHANNEL_DOWN))
        assertEquals(Press.PAUSE, pressOf(KeyEvent.KEYCODE_DPAD_CENTER))
        assertEquals(Press.SHOW, pressOf(KeyEvent.KEYCODE_DPAD_LEFT))
    }

    /** Taken by the app, these would leave someone without a way out or without sound. */
    @Test fun `back, home and volume stay with the television`() {
        for (code in listOf(KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_HOME, KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE, KeyEvent.KEYCODE_POWER)) assertNull(pressOf(code))
    }
}
