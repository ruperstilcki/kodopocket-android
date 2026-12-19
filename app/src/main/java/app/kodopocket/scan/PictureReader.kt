package app.kodopocket.scan

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import androidx.compose.ui.geometry.Offset
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import androidx.exifinterface.media.ExifInterface
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/** ML Kit's scanner for our 13 formats, with the model built into the app (no Play services). */
fun newBarcodeScanner(): BarcodeScanner = BarcodeScanning.getClient(
    BarcodeScannerOptions.Builder()
        .setBarcodeFormats(ScanFormats.mlKit.first(), *ScanFormats.mlKit.drop(1).toIntArray())
        .build(),
)

/** Codes in a picture from the gallery or shared from another app (SPEC §7.2). */
object PictureReader {

    /**
     * The picture upright, on white where it was transparent, and within [PictureSize]'s limits;
     * null when it cannot be read as a picture. Only `content:` addresses are opened: a shared
     * `file:` address could point into the app's own files.
     */
    suspend fun load(context: Context, uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
        if (uri.scheme != ContentResolver.SCHEME_CONTENT) return@withContext null
        // Huge or broken files end here too, out of memory included.
        runCatching { decode(context.contentResolver, uri)?.let(::onWhite) }.getOrNull()
    }

    /**
     * A page from the document scanner (SPEC §7.4), upright and within [PictureSize]'s limits; the
     * scanner's own copy is deleted once read. Its pages are files in the app's cache, and only
     * those are opened.
     */
    suspend fun loadScan(context: Context, uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
        if (uri.scheme == ContentResolver.SCHEME_CONTENT) return@withContext load(context, uri)
        val file = uri.path?.let(::File)?.takeIf { uri.scheme == "file" } ?: return@withContext null
        val cache = context.cacheDir.canonicalFile
        if (!file.canonicalFile.startsWith(cache)) return@withContext null
        try {
            runCatching { decode(context.contentResolver, Uri.fromFile(file.canonicalFile))?.let(::onWhite) }.getOrNull()
        } finally {
            file.delete()
        }
    }

    /**
     * The codes in [picture], top to bottom, with their corners in its pixels. Tried again when
     * nothing was found: a big camera photo smaller ([PictureSize.READ_AGAIN_SIDE]), a code cut
     * tight at the edge of a screenshot with a quiet zone around it, and a light code on a dark
     * screen the right way round for ML Kit.
     */
    suspend fun codes(picture: Bitmap): List<FoundCode> = withContext(Dispatchers.Default) {
        val scanner = newBarcodeScanner()
        try {
            val tries: List<() -> Attempt?> = listOf(
                { Attempt(picture) },
                { smaller(picture) },
                { padded(picture) },
                {
                    val inverted = inverted(picture)
                    padded(inverted).also { inverted.recycle() }
                },
            )
            for (next in tries) {
                val attempt = next() ?: continue
                val found = try {
                    read(scanner, attempt)
                } finally {
                    if (attempt.image !== picture) attempt.image.recycle()
                }
                if (found.isNotEmpty()) return@withContext found
            }
            emptyList()
        } finally {
            scanner.close()
        }
    }

    /** A picture for ML Kit: [picture]'s pixels are at ([image]'s pixels − [margin]) / [scale]. */
    private class Attempt(val image: Bitmap, val margin: Float = 0f, val scale: Float = 1f)

    private suspend fun read(scanner: BarcodeScanner, attempt: Attempt): List<FoundCode> =
        scanner.process(InputImage.fromBitmap(attempt.image, 0)).await()
            .mapNotNull { barcode ->
                val code = ScanFormats.code(barcode.format, barcode.rawValue) ?: return@mapNotNull null
                val corners = barcode.cornerPoints?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                FoundCode(
                    code,
                    corners.map { Offset((it.x - attempt.margin) / attempt.scale, (it.y - attempt.margin) / attempt.scale) },
                )
            }
            .distinctBy { it.code }
            .sortedWith(compareBy({ it.bounds.top }, { it.bounds.left }))

    /**
     * [picture] within [PictureSize.READ_AGAIN_SIDE], or null when it already is. It shrinks by
     * halves first: one big bilinear step skips pixels, and thin bars would break up.
     */
    private fun smaller(picture: Bitmap): Attempt? {
        val (width, height) = PictureSize.fit(picture.width, picture.height, PictureSize.READ_AGAIN_SIDE)
        if (width == picture.width && height == picture.height) return null
        var image = picture
        while (image.width / 2 >= width && image.height / 2 >= height) {
            val half = image.scale(image.width / 2, image.height / 2)
            if (image !== picture) image.recycle()
            image = half
        }
        if (image.width != width || image.height != height) {
            val exact = image.scale(width, height)
            if (image !== picture && exact !== image) image.recycle()
            image = exact
        }
        return Attempt(image, scale = width / picture.width.toFloat())
    }

    private fun decode(resolver: ContentResolver, uri: Uri): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            // Turns the picture upright by its EXIF data on its own.
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
                // ML Kit and cropping read the pixels, which a hardware bitmap does not allow.
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val (width, height) = PictureSize.fit(
                    info.size.width,
                    info.size.height,
                    PictureSize.READ_MAX_SIDE,
                    PictureSize.READ_MAX_PIXELS,
                )
                if (width != info.size.width || height != info.size.height) decoder.setTargetSize(width, height)
            }
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) } ?: return null
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val options = BitmapFactory.Options().apply {
            inSampleSize = PictureSize.sampleSize(
                bounds.outWidth,
                bounds.outHeight,
                PictureSize.READ_MAX_SIDE,
                PictureSize.READ_MAX_PIXELS,
            )
        }
        val bitmap = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) } ?: return null
        val orientation = runCatching {
            resolver.openInputStream(uri)?.use {
                ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            }
        }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL
        return upright(bitmap, orientation)
    }

    private fun upright(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> matrix.apply { setRotate(90f); postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> matrix.apply { setRotate(-90f); postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(-90f)
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true).also {
            if (it !== bitmap) bitmap.recycle()
        }
    }

    /**
     * A code saved as a PNG often has a transparent background, which ML Kit reads as black and a
     * JPEG keeps as black: the code would disappear. It goes on white.
     */
    private fun onWhite(bitmap: Bitmap): Bitmap {
        if (!bitmap.hasAlpha()) return bitmap
        val flat = createBitmap(bitmap.width, bitmap.height)
        Canvas(flat).apply {
            drawColor(Color.WHITE)
            drawBitmap(bitmap, 0f, 0f, null)
        }
        flat.setHasAlpha(false)
        bitmap.recycle()
        return flat
    }

    /** A white margin around the picture, an eighth of its shorter side. */
    private fun padded(picture: Bitmap): Attempt {
        val margin = max(24, minOf(picture.width, picture.height) / 8)
        val padded = createBitmap(picture.width + 2 * margin, picture.height + 2 * margin)
        Canvas(padded).apply {
            drawColor(Color.WHITE)
            drawBitmap(picture, margin.toFloat(), margin.toFloat(), null)
        }
        return Attempt(padded, margin = margin.toFloat())
    }

    private fun inverted(picture: Bitmap): Bitmap {
        val inverted = createBitmap(picture.width, picture.height)
        val negative = ColorMatrix(
            floatArrayOf(
                -1f, 0f, 0f, 0f, 255f,
                0f, -1f, 0f, 0f, 255f,
                0f, 0f, -1f, 0f, 255f,
                0f, 0f, 0f, 1f, 0f,
            ),
        )
        Canvas(inverted).drawBitmap(picture, 0f, 0f, Paint().apply { colorFilter = ColorMatrixColorFilter(negative) })
        return inverted
    }
}

/** A Play services task as a suspending call. */
internal suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { continuation ->
    addOnSuccessListener { continuation.resume(it) }
    addOnFailureListener { continuation.resumeWithException(it) }
    addOnCanceledListener { continuation.cancel() }
}
