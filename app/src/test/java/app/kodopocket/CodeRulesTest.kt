package app.kodopocket

import app.kodopocket.domain.CheckDigit
import app.kodopocket.domain.CodeCheck
import app.kodopocket.domain.CodeError
import app.kodopocket.domain.CodeFormat
import app.kodopocket.domain.CodeRules
import com.google.zxing.oned.UPCEReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Rules for typed values (SPEC §6.2). Numbers are public examples or made up, never real cards. */
class CodeRulesTest {

    private fun valid(format: CodeFormat, input: String) = CodeRules.check(format, input) as CodeCheck.Valid
    private fun error(format: CodeFormat, input: String) = (CodeRules.check(format, input) as CodeCheck.Invalid).error

    @Test
    fun ean13ChecksOrAddsTheCheckDigit() {
        assertEquals(CodeCheck.Valid("4006381333931", CheckDigit.VERIFIED), CodeRules.check(CodeFormat.EAN_13, "4006381333931"))
        assertEquals(CodeCheck.Valid("4006381333931", CheckDigit.ADDED), CodeRules.check(CodeFormat.EAN_13, "400638133393"))
        assertEquals(CodeError.CheckDigit('1'), error(CodeFormat.EAN_13, "4006381333932"))
        // Spaces as printed on cards are fine.
        assertEquals("5901234123457", valid(CodeFormat.EAN_13, " 5901 2341 2345 7 ").value)
    }

    @Test
    fun ean13RejectsLettersAndWrongLengths() {
        assertEquals(CodeError.DigitsOnly, error(CodeFormat.EAN_13, "59012341234A7"))
        assertEquals(CodeError.Length(12, 13), error(CodeFormat.EAN_13, "59012341"))
        assertEquals(CodeError.Empty, error(CodeFormat.EAN_13, "   "))
    }

    @Test
    fun ean8AndUpcA() {
        assertEquals(CheckDigit.VERIFIED, valid(CodeFormat.EAN_8, "96385074").checkDigit)
        assertEquals("96385074", valid(CodeFormat.EAN_8, "9638507").value)
        assertEquals(CodeError.Length(7, 8), error(CodeFormat.EAN_8, "963850744"))
        assertEquals(CheckDigit.VERIFIED, valid(CodeFormat.UPC_A, "036000291452").checkDigit)
        assertEquals(CodeError.CheckDigit('2'), error(CodeFormat.UPC_A, "036000291453"))
    }

    @Test
    fun upcEExpandsLikeZxing() {
        for (body in listOf("0123450", "0123451", "0123452", "0123453", "0123454", "0123455", "1987659")) {
            assertEquals(body, UPCEReader.convertUPCEtoUPCA(body + "0").dropLast(1), CodeRules.upcEToUpcA(body))
        }
        val full = valid(CodeFormat.UPC_E, "0123456").value
        assertEquals(8, full.length)
        assertEquals(CheckDigit.VERIFIED, valid(CodeFormat.UPC_E, full).checkDigit)
        assertEquals(CodeError.UpcENumberSystem, error(CodeFormat.UPC_E, "2123456"))
    }

    @Test
    fun code39And93TakeTheirOwnCharacters() {
        assertEquals("ABC-123 $", valid(CodeFormat.CODE_39, "abc-123 $").value)
        assertEquals(CodeError.BadCharacter("Č"), error(CodeFormat.CODE_39, "ABČ"))
        assertEquals(CodeError.BadCharacter("#"), error(CodeFormat.CODE_93, "A#B"))
    }

    @Test
    fun code128IsAscii() {
        assertEquals("Ab-12/x", valid(CodeFormat.CODE_128, "Ab-12/x").value)
        assertEquals(CodeError.BadCharacter("ć"), error(CodeFormat.CODE_128, "kuća"))
        assertEquals(CodeError.TooLong(CodeRules.MAX_LINEAR), error(CodeFormat.CODE_128, "1".repeat(81)))
    }

    @Test
    fun itfNeedsPairsOfDigits() {
        assertEquals("12345678901231", valid(CodeFormat.ITF, "12345678901231").value)
        assertEquals(CodeError.OddLength, error(CodeFormat.ITF, "123"))
        assertEquals(CodeError.DigitsOnly, error(CodeFormat.ITF, "12A4"))
    }

    @Test
    fun codabarGetsStartAndStop() {
        assertEquals("A40156B", valid(CodeFormat.CODABAR, "a40156b").value)
        assertEquals("A40156A", valid(CodeFormat.CODABAR, "40156").value)
        assertEquals(CodeError.CodabarEnds, error(CodeFormat.CODABAR, "A40156"))
        assertEquals(CodeError.BadCharacter("X"), error(CodeFormat.CODABAR, "40X56"))
        assertEquals(CodeError.Empty, error(CodeFormat.CODABAR, "AB"))
    }

    @Test
    fun twoDimensionalFormatsTakeAnyTextUpToTheLimit() {
        assertEquals("Ćao, svete! Здраво", valid(CodeFormat.QR_CODE, "Ćao, svete! Здраво").value)
        assertEquals(CodeError.TooLong(CodeRules.MAX_2D_BYTES), error(CodeFormat.AZTEC, "x".repeat(CodeRules.MAX_2D_BYTES + 1)))
        // Cyrillic letters take two bytes each.
        assertEquals(CodeError.TooLong(CodeRules.MAX_2D_BYTES), error(CodeFormat.DATA_MATRIX, "ж".repeat(501)))
    }

    @Test
    fun suggestionFollowsSpec() {
        assertEquals(CodeFormat.EAN_13, CodeRules.suggest("4006381333931"))
        assertEquals(CodeFormat.EAN_13, CodeRules.suggest("4006 3813 3393 1"))
        assertEquals(CodeFormat.EAN_8, CodeRules.suggest("96385074"))
        // A wrong check digit is not EAN, so it stays a plain number in Code 128.
        assertEquals(CodeFormat.CODE_128, CodeRules.suggest("4006381333932"))
        assertEquals(CodeFormat.CODE_128, CodeRules.suggest("123456"))
        assertEquals(CodeFormat.CODE_128, CodeRules.suggest("MX-2900"))
        assertEquals(CodeFormat.QR_CODE, CodeRules.suggest("Članska 42"))
        assertNull(CodeRules.suggest("  "))
    }
}
