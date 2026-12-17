package app.kodopocket.ui.common

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import app.kodopocket.barcode.BarcodeEncoder
import app.kodopocket.barcode.BarcodeMatrix
import app.kodopocket.domain.Code
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt

/** [code] drawn with ZXing, or null when it cannot be drawn. Encoded once per value. */
@Composable
fun rememberBarcode(code: Code?): BarcodeMatrix? = remember(code) { code?.let(BarcodeEncoder::encode) }

/**
 * A size that fits [matrix]: full width, and [linearHeight] high for linear codes, square for QR,
 * Aztec and Data Matrix, the code's own proportions for PDF417.
 */
fun Modifier.barcodeSize(matrix: BarcodeMatrix, linearHeight: Dp): Modifier =
    if (matrix.height == 1) fillMaxWidth().height(linearHeight)
    else fillMaxWidth().aspectRatio((matrix.width + 2f * matrix.quietZone) / (matrix.height + 2f * matrix.quietZone))

/**
 * Draws [matrix] on whatever is behind it (a white panel). Modules are whole pixels when there is
 * room, so the edges stay sharp and no hairlines show between bars (SPEC §6.3); the quiet zone is
 * kept free on the sides (and above and below 2D codes).
 */
@Composable
fun BarcodeImage(matrix: BarcodeMatrix, modifier: Modifier = Modifier, color: Color = Color.Black) {
    Canvas(modifier) {
        val q = matrix.quietZone
        fun whole(px: Float) = if (px >= 1f) floor(px) else px
        if (matrix.height == 1) {
            val module = whole(size.width / (matrix.width + 2 * q))
            val left = ((size.width - matrix.width * module) / 2).roundToInt().toFloat()
            matrix.runs(0).forEach { run ->
                drawRect(color, Offset(left + run.first * module, 0f), Size(run.count() * module, size.height))
            }
        } else {
            val module = whole(min(size.width / (matrix.width + 2 * q), size.height / (matrix.height + 2 * q)))
            val left = ((size.width - matrix.width * module) / 2).roundToInt().toFloat()
            val top = ((size.height - matrix.height * module) / 2).roundToInt().toFloat()
            for (y in 0 until matrix.height) {
                matrix.runs(y).forEach { run ->
                    drawRect(color, Offset(left + run.first * module, top + y * module), Size(run.count() * module, module))
                }
            }
        }
    }
}
