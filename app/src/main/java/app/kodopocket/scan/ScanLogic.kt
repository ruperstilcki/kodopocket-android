package app.kodopocket.scan

import app.kodopocket.domain.Code
import app.kodopocket.domain.CodeCheck
import app.kodopocket.domain.CodeFormat
import app.kodopocket.domain.CodeRules
import com.google.mlkit.vision.barcode.common.Barcode

/** ML Kit's formats and ours: the same 13 (SPEC §6.1). */
object ScanFormats {

    /** The ML Kit formats to look for: all 13, nothing else. */
    val mlKit: IntArray = intArrayOf(
        Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8, Barcode.FORMAT_UPC_A, Barcode.FORMAT_UPC_E,
        Barcode.FORMAT_CODE_128, Barcode.FORMAT_CODE_39, Barcode.FORMAT_CODE_93, Barcode.FORMAT_ITF,
        Barcode.FORMAT_CODABAR, Barcode.FORMAT_QR_CODE, Barcode.FORMAT_PDF417, Barcode.FORMAT_AZTEC,
        Barcode.FORMAT_DATA_MATRIX,
    )

    /** Our format for an ML Kit format, or null for one the app does not keep. */
    fun fromMlKit(format: Int): CodeFormat? = when (format) {
        Barcode.FORMAT_EAN_13 -> CodeFormat.EAN_13
        Barcode.FORMAT_EAN_8 -> CodeFormat.EAN_8
        Barcode.FORMAT_UPC_A -> CodeFormat.UPC_A
        Barcode.FORMAT_UPC_E -> CodeFormat.UPC_E
        Barcode.FORMAT_CODE_128 -> CodeFormat.CODE_128
        Barcode.FORMAT_CODE_39 -> CodeFormat.CODE_39
        Barcode.FORMAT_CODE_93 -> CodeFormat.CODE_93
        Barcode.FORMAT_ITF -> CodeFormat.ITF
        Barcode.FORMAT_CODABAR -> CodeFormat.CODABAR
        Barcode.FORMAT_QR_CODE -> CodeFormat.QR_CODE
        Barcode.FORMAT_PDF417 -> CodeFormat.PDF417
        Barcode.FORMAT_AZTEC -> CodeFormat.AZTEC
        Barcode.FORMAT_DATA_MATRIX -> CodeFormat.DATA_MATRIX
        else -> null
    }

    /**
     * The code ML Kit read, in our terms; null for a format the app does not keep and for content
     * that is not text. A value our rules take is written the way they write it (Codabar ends); one
     * they do not take is kept as read, so the form shows what is wrong with it.
     */
    fun code(format: Int, rawValue: String?): Code? {
        val ours = fromMlKit(format) ?: return null
        if (rawValue.isNullOrEmpty()) return null
        val value = (CodeRules.check(ours, rawValue) as? CodeCheck.Valid)?.value ?: rawValue
        return Code(ours, value)
    }
}

/**
 * Decides when a code is read for sure (SPEC §7.1), from what the camera sees frame by frame.
 *
 * - One frame can misread a worn code, so the same code has to come back: in 2 frames for formats
 *   with a check (EAN, UPC, Code 128, Code 93 and the 2D ones), in 3 for those without one.
 *   A blurred frame with no code in it does not break the run; a different code does.
 * - The code also has to be the only one for [settleMillis], counted again once other codes left
 *   the view. A card with a QR and a barcode often gives the QR first; meanwhile the barcode shows
 *   up, and the user picks.
 * - With more than one code in view nothing is taken on its own: [choices] lists them and the user
 *   taps one. A code stays a choice for [holdMillis] after it was last seen, so a code missed in a
 *   frame or two neither drops out of the list nor lets the other one through.
 */
class ScanTracker(private val holdMillis: Long = 1_000, private val settleMillis: Long = 300) {
    private val lastSeen = LinkedHashMap<Code, Long>()
    private var run: Code? = null
    private var runLength = 0
    private var runStart = 0L
    private var choicesGone = 0L

    /** The codes in view lately, in the order they appeared, when there is more than one. */
    var choices: List<Code> = emptyList()
        private set

    /** The codes in one frame, seen at [now] (milliseconds); returns a code once it is sure. */
    fun offer(frame: List<Code>, now: Long): Code? {
        val distinct = frame.distinct()
        distinct.forEach { lastSeen[it] = now }
        lastSeen.entries.removeAll { now - it.value > holdMillis }
        val hadChoices = choices.isNotEmpty()
        choices = if (lastSeen.size > 1) lastSeen.keys.toList() else emptyList()
        if (hadChoices && choices.isEmpty()) choicesGone = now

        val only = distinct.singleOrNull()
        when {
            distinct.isEmpty() -> Unit
            only == null -> {
                run = null
                runLength = 0
            }
            only == run -> runLength++
            else -> {
                run = only
                runLength = 1
                runStart = now
            }
        }
        if (run != null && run !in lastSeen) {
            run = null
            runLength = 0
        }
        val sure = run ?: return null
        val settled = now - maxOf(runStart, choicesGone) >= settleMillis
        return if (lastSeen.size == 1 && runLength >= framesNeeded(sure.format) && settled) sure else null
    }

    private fun framesNeeded(format: CodeFormat): Int = if (format in Unchecked) 3 else 2

    private companion object {
        /** Formats without a check character, where a partial read still looks like a code. */
        val Unchecked = setOf(CodeFormat.CODE_39, CodeFormat.ITF, CodeFormat.CODABAR)
    }
}
