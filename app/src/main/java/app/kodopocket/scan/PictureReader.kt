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
     * The codes in [picture], top to bottom, with their corners in its pixels. A code cut tight
     * at the edge of a screenshot has no quiet zone around it, and a light code on a dark screen is
     * the wrong way round for ML Kit; both are tried again when nothing else was found.
     */
    suspend fun codes(picture: Bitmap): List<FoundCode> = withContext(Dispatchers.Default) {
        val scanner = newBarcodeScanner()
        try {
            val tries: List<() -> Pair<Bitmap, Float>> = listOf(
                { picture to 0f },
                { padded(picture) },
                {
                    val inverted = inverted(picture)
                    padded(inverted).also { inverted.recycle() }
                },
            )
            for (attempt in tries) {
                val (image, margin) = attempt()
                val found = try {
                    read(scanner, image, margin)
                } finally {
                    if (image !== picture) image.recycle()
                }
                if (found.isNotEmpty()) return@withContext found
            }
            emptyList()
        } finally {
            scanner.close()
        }
    }

    private suspend fun read(scanner: BarcodeScanner, image: Bitmap, margin: Float): List<FoundCode> =
        scanner.process(InputImage.fromBitmap(image, 0)).await()
            .mapNotNull { barcode ->
                val code = ScanFormats.code(barcode.format, barcode.rawValue) ?: return@mapNotNull null
                val corners = barcode.cornerPoints?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                FoundCode(code, corners.map { Offset(it.x - margin, it.y - margin) })
            }
            .distinctBy { it.code }
            .sortedWith(compareBy({ it.bounds.top }, { it.bounds.left }))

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

    /** A white margin around the picture, an eighth of its shorter side; returns it and the margin. */
    private fun padded(picture: Bitmap): Pair<Bitmap, Float> {
        val margin = max(24, minOf(picture.width, picture.height) / 8)
        val padded = createBitmap(picture.width + 2 * margin, picture.height + 2 * margin)
        Canvas(padded).apply {
            drawColor(Color.WHITE)
            drawBitmap(picture, margin.toFloat(), margin.toFloat(), null)
        }
        return padded to margin.toFloat()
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
