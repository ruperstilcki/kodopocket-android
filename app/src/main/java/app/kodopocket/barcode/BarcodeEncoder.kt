package app.kodopocket.barcode

import app.kodopocket.domain.Code
import app.kodopocket.domain.CodeFormat
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter
import com.google.zxing.datamatrix.encoder.SymbolShapeHint
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/**
 * A code as modules: [width] × [height] cells, true = dark, row by row. Linear codes have one row
 * that is stretched to any height; PDF417 rows are already several cells high. [quietZone] is the
 * white margin in modules that readers need on every side (SPEC §6.3), not included in the cells.
 */
class BarcodeMatrix(
    val width: Int,
    val height: Int,
    private val cells: BooleanArray,
    val quietZone: Int,
) {
    operator fun get(x: Int, y: Int): Boolean = cells[y * width + x]

    /** Dark runs of row [y] as column ranges, so neighbouring modules draw as one rectangle. */
    fun runs(y: Int): List<IntRange> {
        val out = mutableListOf<IntRange>()
        var x = 0
        while (x < width) {
            if (get(x, y)) {
                val start = x
                while (x < width && get(x, y)) x++
                out += start until x
            } else {
                x++
            }
        }
        return out
    }
}

/** Draws every format with ZXing (SPEC §4.1, §6). Pure Java underneath, so it runs in JVM tests. */
object BarcodeEncoder {

    /** The modules of [code], or null when ZXing cannot draw the value in that format. */
    fun encode(code: Code): BarcodeMatrix? = try {
        val hints = mutableMapOf<EncodeHintType, Any>(EncodeHintType.MARGIN to 0)
        when (code.format) {
            CodeFormat.QR_CODE -> hints[EncodeHintType.ERROR_CORRECTION] = ErrorCorrectionLevel.M
            CodeFormat.DATA_MATRIX -> {
                hints[EncodeHintType.DATA_MATRIX_SHAPE] = SymbolShapeHint.FORCE_SQUARE
                // The minimal encoder is the one that takes a character set (text beyond Latin-1).
                hints[EncodeHintType.DATA_MATRIX_COMPACT] = true
            }
            else -> Unit
        }
        // Only text outside ASCII needs a character set; an ECI marker could confuse old readers.
        if (!code.format.numeric && code.value.any { it.code > 127 }) hints[EncodeHintType.CHARACTER_SET] = "UTF-8"
        val bits = MultiFormatWriter().encode(code.value, zxingFormat(code.format), 0, 0, hints)
        val linear = code.format.linear
        val height = if (linear) 1 else bits.height
        val cells = BooleanArray(bits.width * height) { i -> bits.get(i % bits.width, i / bits.width) }
        BarcodeMatrix(bits.width, height, cells, quietZone(code.format))
    } catch (_: Exception) {
        // WriterException and IllegalArgumentException: the value does not fit the format.
        null
    }

    /** Modules of white around the code: 10 for linear codes (more than the minimum), 4 for QR. */
    fun quietZone(format: CodeFormat): Int = when (format) {
        CodeFormat.QR_CODE -> 4
        CodeFormat.AZTEC, CodeFormat.DATA_MATRIX, CodeFormat.PDF417 -> 2
        else -> 10
    }

    fun zxingFormat(format: CodeFormat): BarcodeFormat = when (format) {
        CodeFormat.EAN_13 -> BarcodeFormat.EAN_13
        CodeFormat.EAN_8 -> BarcodeFormat.EAN_8
        CodeFormat.UPC_A -> BarcodeFormat.UPC_A
        CodeFormat.UPC_E -> BarcodeFormat.UPC_E
        CodeFormat.CODE_128 -> BarcodeFormat.CODE_128
        CodeFormat.CODE_39 -> BarcodeFormat.CODE_39
        CodeFormat.CODE_93 -> BarcodeFormat.CODE_93
        CodeFormat.ITF -> BarcodeFormat.ITF
        CodeFormat.CODABAR -> BarcodeFormat.CODABAR
        CodeFormat.QR_CODE -> BarcodeFormat.QR_CODE
        CodeFormat.PDF417 -> BarcodeFormat.PDF_417
        CodeFormat.AZTEC -> BarcodeFormat.AZTEC
        CodeFormat.DATA_MATRIX -> BarcodeFormat.DATA_MATRIX
    }

    /**
     * The number as people read it: digits of numeric codes in groups of four
     * ("2900 0001 2345 8"), anything else unchanged.
     */
    fun humanText(code: Code): String =
        if (code.format.numeric) code.value.chunked(4).joinToString(" ") else code.value
}
