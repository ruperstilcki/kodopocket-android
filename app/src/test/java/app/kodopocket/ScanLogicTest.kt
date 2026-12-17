package app.kodopocket

import app.kodopocket.domain.Code
import app.kodopocket.domain.CodeFormat
import app.kodopocket.scan.ScanFormats
import app.kodopocket.scan.ScanTracker
import com.google.mlkit.vision.barcode.common.Barcode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ScanLogicTest {
    private val ean = Code(CodeFormat.EAN_13, "5901234123457")
    private val qr = Code(CodeFormat.QR_CODE, "KODO-TEST-0042")
    private val code39 = Code(CodeFormat.CODE_39, "TR-2042")

    @Test
    fun everyFormatComesFromExactlyOneMlKitFormat() {
        val ours = ScanFormats.mlKit.map { ScanFormats.fromMlKit(it) }
        assertEquals(CodeFormat.entries.toSet(), ours.toSet())
        assertEquals(CodeFormat.entries.size, ScanFormats.mlKit.size)
        assertNull(ScanFormats.fromMlKit(Barcode.FORMAT_UNKNOWN))
    }

    @Test
    fun scannedValuesAreWrittenAsOurRulesWriteThem() {
        assertEquals(ean, ScanFormats.code(Barcode.FORMAT_EAN_13, "5901234123457"))
        // Codabar without its start and stop letters gets A at both ends, as when typed.
        assertEquals(Code(CodeFormat.CODABAR, "A40156A"), ScanFormats.code(Barcode.FORMAT_CODABAR, "40156"))
        // A value the rules do not take is kept, so the form can say what is wrong.
        assertEquals(Code(CodeFormat.EAN_13, "5901234123450"), ScanFormats.code(Barcode.FORMAT_EAN_13, "5901234123450"))
        assertNull(ScanFormats.code(Barcode.FORMAT_QR_CODE, null))
        assertNull(ScanFormats.code(Barcode.FORMAT_QR_CODE, ""))
    }

    @Test
    fun aCheckedCodeIsSureInTwoFramesAnUncheckedOneInThree() {
        val tracker = ScanTracker()
        assertNull(tracker.offer(listOf(ean), now = 0))
        assertEquals(ean, tracker.offer(listOf(ean), now = 300))

        val other = ScanTracker()
        assertNull(other.offer(listOf(code39), now = 0))
        assertNull(other.offer(listOf(code39), now = 300))
        assertEquals(code39, other.offer(listOf(code39), now = 350))
    }

    @Test
    fun aLoneCodeWaitsSoASecondCodeOnTheCardCanShowUp() {
        val tracker = ScanTracker()
        assertNull(tracker.offer(listOf(qr), now = 0))
        assertNull(tracker.offer(listOf(qr), now = 50))
        assertNull(tracker.offer(listOf(qr), now = 100))
        // The barcode next to it is read too: now the user picks.
        assertNull(tracker.offer(listOf(qr, ean), now = 150))
        assertEquals(listOf(qr, ean), tracker.choices)
    }

    @Test
    fun aBlurredFrameKeepsTheRunADifferentCodeStartsAgain() {
        val tracker = ScanTracker()
        assertNull(tracker.offer(listOf(ean), now = 0))
        assertNull(tracker.offer(emptyList(), now = 150))
        assertEquals(ean, tracker.offer(listOf(ean), now = 300))

        val misread = Code(CodeFormat.EAN_13, "5901234123464")
        val again = ScanTracker(holdMillis = 0)
        assertNull(again.offer(listOf(ean), now = 0))
        assertNull(again.offer(listOf(misread), now = 300))
        // The run starts again with the other code, and so does the wait.
        assertNull(again.offer(listOf(misread), now = 400))
        assertEquals(misread, again.offer(listOf(misread), now = 600))
    }

    @Test
    fun withTwoCodesInViewTheUserPicks() {
        val tracker = ScanTracker(holdMillis = 1_000)
        assertNull(tracker.offer(listOf(ean, qr), now = 0))
        assertEquals(listOf(ean, qr), tracker.choices)
        // The QR missed in a few frames: still a choice, and the EAN is not taken on its own.
        assertNull(tracker.offer(listOf(ean), now = 100))
        assertNull(tracker.offer(listOf(ean), now = 500))
        assertNull(tracker.offer(listOf(ean), now = 900))
        assertEquals(listOf(ean, qr), tracker.choices)
        // The QR out of view for longer than the hold: only the EAN is left, then the wait again.
        assertNull(tracker.offer(listOf(ean), now = 1_100))
        assertEquals(emptyList<Code>(), tracker.choices)
        assertEquals(ean, tracker.offer(listOf(ean), now = 1_400))
    }

    @Test
    fun theSameCodeTwiceInOneFrameIsOneCode() {
        val tracker = ScanTracker()
        assertNull(tracker.offer(listOf(ean, ean), now = 0))
        assertEquals(emptyList<Code>(), tracker.choices)
        assertEquals(ean, tracker.offer(listOf(ean), now = 300))
    }
}
