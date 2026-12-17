package app.kodopocket.ui.common

import android.graphics.BitmapFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import app.kodopocket.scan.PictureSize
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A card picture from disk, read at most [maxSide] pixels on its longer side; null while loading or missing. */
@Composable
fun rememberPicture(file: File?, maxSide: Int): State<ImageBitmap?> = produceState<ImageBitmap?>(null, file, maxSide) {
    value = file?.let { loadPicture(it, maxSide) }
}

suspend fun loadPicture(file: File, maxSide: Int): ImageBitmap? = withContext(Dispatchers.IO) {
    runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0) return@runCatching null
        val options = BitmapFactory.Options().apply {
            inSampleSize = PictureSize.sampleSize(bounds.outWidth, bounds.outHeight, maxSide, Long.MAX_VALUE)
        }
        BitmapFactory.decodeFile(file.path, options)?.asImageBitmap()
    }.getOrNull()
}
