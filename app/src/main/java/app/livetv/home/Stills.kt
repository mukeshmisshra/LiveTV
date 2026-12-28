package app.livetv.home

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** One still picture per channel on the home screen, so that no video runs there. Taken again after half an hour. */
object Stills {
    private const val KEEP = 30 * 60_000L
    val pictures = mutableStateMapOf<String, ImageBitmap>() // by channel address
    private val taken = HashMap<String, Long>()

    private fun file(context: Context, c: Channel) = File(context.cacheDir, "still-${Integer.toHexString(c.url.hashCode())}.jpg")

    /** Reads what was saved earlier; true when a new picture is needed. */
    suspend fun load(context: Context, c: Channel): Boolean {
        if (c.url !in pictures) {
            val f = file(context, c)
            withContext(Dispatchers.IO) { if (f.exists()) BitmapFactory.decodeFile(f.path) else null }?.let { pictures[c.url] = it.asImageBitmap(); taken[c.url] = f.lastModified() }
        }
        return System.currentTimeMillis() - (taken[c.url] ?: 0) > KEEP
    }

    fun keep(context: Context, c: Channel, picture: Bitmap) {
        pictures[c.url] = picture.asImageBitmap(); taken[c.url] = System.currentTimeMillis()
        Repo.scope.launch(Dispatchers.IO) { runCatching { file(context, c).outputStream().use { picture.compress(Bitmap.CompressFormat.JPEG, 85, it) } } }
    }
}
