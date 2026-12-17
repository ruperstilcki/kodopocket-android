package app.kodopocket.domain

/** Why a typed value cannot be a code of the chosen format (SPEC §6.2). */
sealed interface CodeError {
    data object Empty : CodeError
    data object DigitsOnly : CodeError

    /** The format takes [short] digits (the check digit is then added) or [full] digits. */
    data class Length(val short: Int, val full: Int) : CodeError

    /** The last digit does not match the others; [expected] is what it would be. */
    data class CheckDigit(val expected: Char) : CodeError

    /** UPC-E starts with the number system 0 or 1. */
    data object UpcENumberSystem : CodeError

    /** ITF encodes digits in pairs. */
    data object OddLength : CodeError

    data class BadCharacter(val char: String) : CodeError

    /** Codabar needs a start and a stop letter (A–D), or neither (then A is added at both ends). */
    data object CodabarEnds : CodeError

    data class TooLong(val max: Int) : CodeError
}

/** The result of [CodeRules.check]. */
sealed interface CodeCheck {
    /** [value] is what goes into the code; it can differ from the input (spaces, case, check digit). */
    data class Valid(val value: String, val checkDigit: CheckDigit = CheckDigit.NONE) : CodeCheck

    data class Invalid(val error: CodeError) : CodeCheck
}

/** What happened to the check digit of an EAN or UPC value. */
enum class CheckDigit { NONE, VERIFIED, ADDED }

/** Rules for typed values (SPEC §6.2). Pure Kotlin, so the tests run on the JVM. */
object CodeRules {
    /** Longest value a linear format takes (ZXing's limit for Code 128, 39, 93 and ITF). */
    const val MAX_LINEAR = 80

    /** Longest value of a 2D format, in UTF-8 bytes; every 2D format still fits on a phone screen. */
    const val MAX_2D_BYTES = 1000

    private const val CODE_39_CHARS = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ -.$/+%"
    private const val CODABAR_CHARS = "0123456789-$:/.+"
    private const val CODABAR_ENDS = "ABCD"

    val codabarEnds: List<Char> = CODABAR_ENDS.toList()

    fun check(format: CodeFormat, input: String): CodeCheck {
        val text = input.trim()
        if (text.isEmpty()) return invalid(CodeError.Empty)
        return when (format) {
            CodeFormat.EAN_13 -> gs1(text, 13)
            CodeFormat.EAN_8 -> gs1(text, 8)
            CodeFormat.UPC_A -> gs1(text, 12)
            CodeFormat.UPC_E -> upcE(text)
            CodeFormat.ITF -> itf(text)
            CodeFormat.CODE_39, CodeFormat.CODE_93 -> code39(text.uppercase())
            CodeFormat.CODE_128 -> code128(text)
            CodeFormat.CODABAR -> codabar(text.uppercase())
            CodeFormat.QR_CODE, CodeFormat.PDF417, CodeFormat.AZTEC, CodeFormat.DATA_MATRIX ->
                if (text.encodeToByteArray().size > MAX_2D_BYTES) invalid(CodeError.TooLong(MAX_2D_BYTES))
                else CodeCheck.Valid(text)
        }
    }

    /**
     * The format a typed value most likely is (SPEC §6.2): 13 or 8 digits with a correct check digit
     * are EAN-13 or EAN-8, other ASCII text is Code 128, anything else (such as Cyrillic) is QR.
     * Null for an empty value.
     */
    fun suggest(input: String): CodeFormat? {
        val text = input.trim()
        if (text.isEmpty()) return null
        val digits = text.filterNot { it.isWhitespace() }
        if (digits.all { it in '0'..'9' }) {
            if (digits.length == 13 && check(CodeFormat.EAN_13, digits) is CodeCheck.Valid) return CodeFormat.EAN_13
            if (digits.length == 8 && check(CodeFormat.EAN_8, digits) is CodeCheck.Valid) return CodeFormat.EAN_8
        }
        if (text.length <= MAX_LINEAR && text.all { it.code in 32..126 }) return CodeFormat.CODE_128
        return CodeFormat.QR_CODE
    }

    /** The GS1 check digit (EAN, UPC) of [digits], which do not include it yet. */
    fun gs1CheckDigit(digits: String): Char {
        var sum = 0
        digits.reversed().forEachIndexed { i, c -> sum += (c - '0') * if (i % 2 == 0) 3 else 1 }
        return '0' + (10 - sum % 10) % 10
    }

    /**
     * UPC-E written out as the UPC-A number it stands for, without the check digit. [upce] is the
     * number system and the six digits (7 digits); the same as ZXing's `UPCEReader.convertUPCEtoUPCA`.
     */
    fun upcEToUpcA(upce: String): String {
        val d = upce.substring(1, 7)
        val body = when (val last = d[5]) {
            '0', '1', '2' -> d.substring(0, 2) + last + "0000" + d.substring(2, 5)
            '3' -> d.substring(0, 3) + "00000" + d.substring(3, 5)
            '4' -> d.substring(0, 4) + "00000" + d[4]
            else -> d.substring(0, 5) + "0000" + last
        }
        return upce[0] + body
    }

    private fun invalid(error: CodeError) = CodeCheck.Invalid(error)

    private fun digitsOf(text: String): String? = text.filterNot { it.isWhitespace() }.takeIf { d -> d.all { it in '0'..'9' } }

    /** EAN-13, EAN-8 and UPC-A: the full number, or the number without its check digit. */
    private fun gs1(text: String, full: Int): CodeCheck {
        val digits = digitsOf(text) ?: return invalid(CodeError.DigitsOnly)
        return when (digits.length) {
            full - 1 -> CodeCheck.Valid(digits + gs1CheckDigit(digits), CheckDigit.ADDED)
            full -> {
                val expected = gs1CheckDigit(digits.dropLast(1))
                if (digits.last() == expected) CodeCheck.Valid(digits, CheckDigit.VERIFIED)
                else invalid(CodeError.CheckDigit(expected))
            }
            else -> invalid(CodeError.Length(full - 1, full))
        }
    }

    private fun upcE(text: String): CodeCheck {
        val digits = digitsOf(text) ?: return invalid(CodeError.DigitsOnly)
        if (digits.length !in 7..8) return invalid(CodeError.Length(7, 8))
        if (digits[0] != '0' && digits[0] != '1') return invalid(CodeError.UpcENumberSystem)
        val expected = gs1CheckDigit(upcEToUpcA(digits.take(7)))
        return when {
            digits.length == 7 -> CodeCheck.Valid(digits + expected, CheckDigit.ADDED)
            digits.last() == expected -> CodeCheck.Valid(digits, CheckDigit.VERIFIED)
            else -> invalid(CodeError.CheckDigit(expected))
        }
    }

    private fun itf(text: String): CodeCheck {
        val digits = digitsOf(text) ?: return invalid(CodeError.DigitsOnly)
        return when {
            digits.length > MAX_LINEAR -> invalid(CodeError.TooLong(MAX_LINEAR))
            digits.length % 2 != 0 -> invalid(CodeError.OddLength)
            else -> CodeCheck.Valid(digits)
        }
    }

    private fun code39(text: String): CodeCheck {
        text.firstOrNull { it !in CODE_39_CHARS }?.let { return invalid(CodeError.BadCharacter(it.toString())) }
        if (text.length > MAX_LINEAR) return invalid(CodeError.TooLong(MAX_LINEAR))
        return CodeCheck.Valid(text)
    }

    private fun code128(text: String): CodeCheck {
        text.firstOrNull { it.code !in 32..126 }?.let { return invalid(CodeError.BadCharacter(it.toString())) }
        if (text.length > MAX_LINEAR) return invalid(CodeError.TooLong(MAX_LINEAR))
        return CodeCheck.Valid(text)
    }

    private fun codabar(text: String): CodeCheck {
        val starts = text.first() in CODABAR_ENDS
        val stops = text.length > 1 && text.last() in CODABAR_ENDS
        val body = when {
            starts && stops -> text.substring(1, text.length - 1)
            !starts && !stops -> text
            else -> return invalid(CodeError.CodabarEnds)
        }
        if (body.isEmpty()) return invalid(CodeError.Empty)
        body.firstOrNull { it !in CODABAR_CHARS }?.let { return invalid(CodeError.BadCharacter(it.toString())) }
        if (body.length + 2 > MAX_LINEAR) return invalid(CodeError.TooLong(MAX_LINEAR))
        return CodeCheck.Valid(if (starts) text else "A${body}A")
    }
}
