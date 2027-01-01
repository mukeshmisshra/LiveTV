package app.livetv.home

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import androidx.annotation.RequiresApi

/** Whether channels can go on in a small window here. Televisions and some simple phones cannot do it. */
fun canShrink(context: Context) = !TV && Build.VERSION.SDK_INT >= 26 && context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

/** Whether the sound can go on with the screen off: on phones, from Android 8. */
val canListen get() = !TV && Build.VERSION.SDK_INT >= 26

/**
 * Keeps the app alive while only the sound of a channel goes on, and shows Pause and Stop on the locked phone. The player itself stays in [PlayerActivity].
 * It starts with the player, while that is in sight, because Android does not let an app start it later: https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start
 * The notification needs no permission, as it belongs to something that plays: https://developer.android.com/develop/ui/views/notifications/notification-permission#exemptions
 */
@RequiresApi(26)
class SoundService : Service() {
    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        running = this
        startForeground(ID, notification(this)) // always first: Android closes the app if it is missing
        val control = session?.controller?.transportControls
        when (intent?.action) { PAUSE -> control?.pause(); PLAY -> control?.play(); STOP -> control?.stop() }
        if (session == null) end()
        return START_NOT_STICKY
    }

    /** The app was wiped away from the list of open apps. */
    override fun onTaskRemoved(intent: Intent?) { session?.controller?.transportControls?.stop(); end() }
    override fun onDestroy() { if (running === this) { running = null; asked = false } }

    private fun end() { running = null; asked = false; stopForeground(STOP_FOREGROUND_REMOVE); stopSelf() }

    companion object {
        private const val ID = 1
        private const val CHANNEL = "sound"
        private const val PAUSE = "pause"
        private const val PLAY = "play"
        private const val STOP = "stop"
        private var session: MediaSession? = null
        private var running: SoundService? = null
        private var asked = false

        fun start(context: Context, of: MediaSession) {
            session = of
            if (!asked) { asked = true; context.startForegroundService(Intent(context, SoundService::class.java)) }
        }

        /** If it is only just starting, it ends by itself: stopping it before it is in front would close the app. */
        fun stop(of: MediaSession) { if (session === of) { session = null; running?.end() } }

        /** Another channel, or paused. */
        fun update() { running?.run { getSystemService(NotificationManager::class.java).notify(ID, notification(this)) } }

        private fun notification(context: Context): Notification {
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL, say("Only sound", "सिर्फ़ आवाज़", "खाली आवाज"), NotificationManager.IMPORTANCE_LOW))
            val plays = session?.controller?.playbackState?.state.let { it == PlaybackState.STATE_PLAYING || it == PlaybackState.STATE_BUFFERING }
            // From Android 13 on the buttons come from the session instead.
            fun button(does: String, icon: Int, label: String) = Notification.Action.Builder(Icon.createWithResource(context, icon), label,
                PendingIntent.getService(context, 0, Intent(context, SoundService::class.java).setAction(does), PendingIntent.FLAG_IMMUTABLE)).build()
            return Notification.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_play)
                .setContentTitle(session?.controller?.metadata?.description?.title ?: "Live TV")
                .setContentIntent(PendingIntent.getActivity(context, 0, Intent(context, PlayerActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
                .setVisibility(Notification.VISIBILITY_PUBLIC).setShowWhen(false)
                .addAction(if (plays) button(PAUSE, R.drawable.ic_pause, say("Pause", "रोकें", "रोकू")) else button(PLAY, R.drawable.ic_play, say("Play", "चलाएँ", "चलाउ")))
                .addAction(button(STOP, R.drawable.ic_stop, say("Stop", "बंद करें", "बंद करू")))
                .setStyle(Notification.MediaStyle().setMediaSession(session?.sessionToken).setShowActionsInCompactView(0, 1)).build()
        }
    }
}
