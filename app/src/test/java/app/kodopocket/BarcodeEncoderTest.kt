package app.kodopocket

import app.kodopocket.barcode.BarcodeEncoder
import app.kodopocket.barcode.BarcodeMatrix
import app.kodopocket.domain.Code
import app.kodopocket.domain.CodeCheck
import app.kodopocket.domain.CodeFormat
import app.kodopocket.domain.CodeRules
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Every format drawn by [BarcodeEncoder] is read back by ZXing's reader (SPEC §6), with the quiet
 * zone the app leaves around it. Values are made up.
 */
class BarcodeEncoderTest {

    private val samples = mapOf(
        CodeFormat.EAN_13 to "590123412345",
        CodeFormat.EAN_8 to "9638507",
        CodeFormat.UPC_A to "03600029145",
        CodeFormat.UPC_E to "0123456",
        CodeFormat.CODE_128 to "KP-2026/demo 42",
        CodeFormat.CODE_39 to "kodo-39",
        CodeFormat.CODE_93 to "KODO 93",
        CodeFormat.ITF to "12345678901231",
        CodeFormat.CODABAR to "A40156B",
        CodeFormat.QR_CODE to "https://example.com/kartica?id=42",
        CodeFormat.PDF417 to "M1DEMO/PUTNIK EABC123 BEGFRAJU 0123 350Y012A0001 100",
        CodeFormat.AZTEC to "Ulaznica 0042",
        CodeFormat.DATA_MATRIX to "KP-DM-0001",
    )

    @Test
    fun everyFormatReadsBack() {
        assertEquals(CodeFormat.entries.toSet(), samples.keys)
        for ((format, input) in samples) {
            val value = (CodeRules.check(format, input) as CodeCheck.Valid).value
            val matrix = BarcodeEncoder.encode(Code(format, value)) ?: error("$format was not drawn")
            assertEquals(format.name, value, read(matrix, format))
        }
    }

    @Test
    fun twoDimensionalCodesKeepUnicode() {
        val text = "Kartica: Ćirić Đorđe · Здраво"
        for (format in listOf(CodeFormat.QR_CODE, CodeFormat.AZTEC, CodeFormat.PDF417, CodeFormat.DATA_MATRIX)) {
            val matrix = BarcodeEncoder.encode(Code(format, text)) ?: error("$format was not drawn")
            assertEquals(format.name, text, read(matrix, format))
        }
    }

    @Test
    fun linearCodesAreOneRowAndSquareCodesAreSquare() {
        val ean = BarcodeEncoder.encode(Code(CodeFormat.EAN_13, "5901234123457"))!!
        assertEquals(1, ean.height)
        // 95 modules: start, 12 digits of 7, middle and end guards.
        assertEquals(95, ean.width)
        val qr = BarcodeEncoder.encode(Code(CodeFormat.QR_CODE, "42"))!!
        assertEquals(qr.width, qr.height)
        val dm = BarcodeEncoder.encode(Code(CodeFormat.DATA_MATRIX, "42"))!!
        assertEquals(dm.width, dm.height)
    }

    @Test
    fun runsJoinNeighbouringModules() {
        val ean = BarcodeEncoder.encode(Code(CodeFormat.EAN_13, "5901234123457"))!!
        val runs = ean.runs(0)
        // The start guard 101: two one-module bars with a gap.
        assertEquals(0..0, runs[0])
        assertEquals(2..2, runs[1])
        assertTrue(runs.zipWithNext().all { (a, b) -> b.first > a.last + 1 })
    }

    @Test
    fun valuesTheFormatCannotHoldGiveNull() {
        assertNull(BarcodeEncoder.encode(Code(CodeFormat.EAN_13, "12")))
        assertNull(BarcodeEncoder.encode(Code(CodeFormat.ITF, "123")))
    }

    @Test
    fun humanTextGroupsDigits() {
        assertEquals("5901 2341 2345 7", BarcodeEncoder.humanText(Code(CodeFormat.EAN_13, "5901234123457")))
        assertEquals("KP-2026", BarcodeEncoder.humanText(Code(CodeFormat.CODE_128, "KP-2026")))
    }

    /** Renders [matrix] like the screen (4 px per module, white quiet zone) and reads it with ZXing. */
    private fun read(matrix: BarcodeMatrix, format: CodeFormat): String {
        val scale = 4
        val q = matrix.quietZone
        val rows = if (matrix.height == 1) 40 else matrix.height
        val width = (matrix.width + 2 * q) * scale
        val height = (rows + 2 * q) * scale
        val pixels = IntArray(width * height) { WHITE }
        for (y in 0 until rows) for (x in 0 until matrix.width) {
            if (!matrix[x, if (matrix.height == 1) 0 else y]) continue
            for (dy in 0 until scale) for (dx in 0 until scale) {
                pixels[((y + q) * scale + dy) * width + (x + q) * scale + dx] = BLACK
            }
        }
        val bitmap = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(width, height, pixels)))
        val hints = mapOf(
            DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeEncoder.zxingFormat(format)),
            DecodeHintType.TRY_HARDER to true,
            DecodeHintType.RETURN_CODABAR_START_END to true,
        )
        return MultiFormatReader().decode(bitmap, hints).text
    }

    private companion object {
        const val WHITE = 0xFFFFFFFF.toInt()
        const val BLACK = 0xFF000000.toInt()
    }
}
