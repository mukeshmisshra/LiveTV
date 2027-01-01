package app.livetv.home

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory

object Streams {
    const val USER_AGENT = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Mobile Safari/537.36"

    private const val SMALL = 360

    /** For everything that is heard: other apps stop their music, and a call is not disturbed. */
    val SOUND: AudioAttributes = AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build()

    /** A player with [c] loaded, but not started. Nothing sharper than [width] x [height], or 640 x 360 to save data, is downloaded; [brief] fetches only a second or two. */
    @OptIn(UnstableApi::class)
    fun player(context: Context, c: Channel, width: Int, height: Int, forceHls: Boolean = false, brief: Boolean = false): ExoPlayer {
        val http = DefaultHttpDataSource.Factory().setAllowCrossProtocolRedirects(true)
            .setUserAgent(c.userAgent ?: USER_AGENT).setConnectTimeoutMs(12000).setReadTimeoutMs(12000)
        c.referrer?.let { http.setDefaultRequestProperties(mapOf("Referer" to it)) }
        // Every piece of a channel is asked for by a link of its own.
        val safe = ResolvingDataSource.Factory(http) { piece -> piece.also { AtHome.refuse(it.uri.toString()) } }
        // The home screen of a television can have two videos at once: when its chip has no decoder left, Android's own one is used.
        return ExoPlayer.Builder(context, DefaultRenderersFactory(context).setEnableDecoderFallback(true)).setMediaSourceFactory(DefaultMediaSourceFactory(DefaultDataSource.Factory(context, safe)))
            .apply { if (brief) setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(1500, 1500, 500, 500).build()) }.build().apply {
            val save = Options.dataSaver
            trackSelectionParameters = trackSelectionParameters.buildUpon().setMaxVideoSize(if (save) minOf(width, SMALL * 16 / 9) else width, if (save) minOf(height, SMALL) else height).build()
            if (save) addListener(object : Player.Listener {
                override fun onTracksChanged(tracks: Tracks) {
                    // Some channels have nothing that small: then the smallest they do have.
                    val heights = tracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }.flatMap { g -> List(g.length) { g.getTrackFormat(it).height } }
                    if (heights.isNotEmpty() && heights.none { it in 1..SMALL }) trackSelectionParameters = trackSelectionParameters.buildUpon().setForceLowestBitrate(true).build()
                }
            })
            setMediaItem(MediaItem.Builder().setUri(c.url).apply { if (forceHls) setMimeType(MimeTypes.APPLICATION_M3U8) }.build())
            playWhenReady = true
        }
    }
}
