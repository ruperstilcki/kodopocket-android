package app.kodopocket.scan

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.Rect
import app.kodopocket.domain.BankCardRead
import app.kodopocket.domain.BankCardText
import app.kodopocket.domain.Mrz
import app.kodopocket.domain.MrzData
import com.google.android.gms.common.moduleinstall.InstallStatusListener
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate.InstallState
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.time.LocalDate
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** What a document's picture said (SPEC §7.5). */
sealed interface DocumentRead {
    /** The text model is not on the phone and could not be had (no Google Play services). */
    data object Unavailable : DocumentRead

    /** Text was read; [mrz] is set only when every check digit passed. */
    data class Text(val mrz: MrzData?, val looksLikeMrz: Boolean, val bankCard: BankCardRead) : DocumentRead
}

/**
 * Reads the text on a document's picture with ML Kit, on the phone. The model is not in the app:
 * Google Play services installs it once, the first time it is needed (the app itself stays
 * offline). A picture turned sideways or upside down is read again turned, until the text makes
 * sense.
 */
object DocumentText {

    /** [onDownload] is called when the model has to be installed first. */
    suspend fun read(context: Context, picture: Bitmap, onDownload: () -> Unit = {}): DocumentRead =
        withContext(Dispatchers.Default) {
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            try {
                if (!ensureModel(context, recognizer, onDownload)) return@withContext DocumentRead.Unavailable
                val today = LocalDate.now()
                var first: DocumentRead.Text? = null
                for (degrees in TURNS) {
                    val turned = turn(picture, degrees)
                    val lines = try {
                        lines(recognizer, turned)
                    } finally {
                        if (turned !== picture) turned.recycle()
                    }
                    // A long zone line often comes back in pieces: the zone is read from whole rows.
                    val rows = rows(lines)
                    val read = DocumentRead.Text(
                        Mrz.read(rows, today),
                        Mrz.looksLikeZone(rows),
                        BankCardText.read(lines.map { it.text }),
                    )
                    if (read.mrz != null || read.bankCard.number != null) return@withContext read
                    if (first == null) first = read
                }
                first ?: DocumentRead.Text(null, false, BankCardRead(null, null, null))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                DocumentRead.Unavailable
            } finally {
                recognizer.close()
            }
        }

    /** The lines of text, top to bottom and left to right. */
    private suspend fun lines(recognizer: TextRecognizer, picture: Bitmap): List<TextLine> =
        recognizer.process(InputImage.fromBitmap(picture, 0)).await()
            .textBlocks.flatMap { it.lines }
            .map { line ->
                val box = line.boundingBox ?: Rect()
                TextLine(line.text, box.left, box.top, box.bottom)
            }
            .sortedWith(compareBy({ it.top }, { it.left }))

    /** Lines side by side joined into one, left to right: pieces of one row are those whose middles are close. */
    internal fun rows(lines: List<TextLine>): List<String> {
        val rows = mutableListOf<MutableList<TextLine>>()
        for (line in lines.sortedBy { it.middle }) {
            val row = rows.lastOrNull()
            val near = row != null && abs(line.middle - row.last().middle) * 2 < minOf(line.height, row.last().height)
            if (near) row.add(line) else rows.add(mutableListOf(line))
        }
        return rows.map { row -> row.sortedBy { it.left }.joinToString(" ") { it.text } }
    }

    private fun turn(picture: Bitmap, degrees: Int): Bitmap {
        if (degrees == 0) return picture
        val matrix = Matrix().apply { postRotate(degrees.toFloat()) }
        return Bitmap.createBitmap(picture, 0, 0, picture.width, picture.height, matrix, true)
    }

    /** Whether the model is there, asking Play services to install it if not. */
    private suspend fun ensureModel(context: Context, recognizer: TextRecognizer, onDownload: () -> Unit): Boolean {
        val client = ModuleInstall.getClient(context)
        val available = runCatching { client.areModulesAvailable(recognizer).await().areModulesAvailable() }
            .getOrElse { if (it is CancellationException) throw it else return false }
        if (available) return true
        onDownload()
        return withTimeoutOrNull(INSTALL_TIMEOUT_MILLIS) {
            suspendCancellableCoroutine { continuation ->
                val listener = object : InstallStatusListener {
                    override fun onInstallStatusUpdated(update: ModuleInstallStatusUpdate) {
                        when (update.installState) {
                            InstallState.STATE_COMPLETED -> finish(true)
                            InstallState.STATE_FAILED, InstallState.STATE_CANCELED -> finish(false)
                            else -> Unit
                        }
                    }

                    fun finish(installed: Boolean) {
                        client.unregisterListener(this)
                        if (continuation.isActive) continuation.resume(installed)
                    }
                }
                val request = ModuleInstallRequest.newBuilder().addApi(recognizer).setListener(listener).build()
                client.installModules(request)
                    .addOnSuccessListener { if (it.areModulesAlreadyInstalled()) listener.finish(true) }
                    .addOnFailureListener { listener.finish(false) }
                continuation.invokeOnCancellation { client.unregisterListener(listener) }
            }
        } ?: false
    }

    /** A line of read text and where it is on the picture. */
    internal data class TextLine(val text: String, val left: Int, val top: Int, val bottom: Int) {
        val middle: Int get() = (top + bottom) / 2
        val height: Int get() = bottom - top
    }

    private val TURNS = listOf(0, 180, 90, 270)
    private const val INSTALL_TIMEOUT_MILLIS = 120_000L
}
