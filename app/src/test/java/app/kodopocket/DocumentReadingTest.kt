package app.kodopocket

import app.kodopocket.domain.BankCardText
import app.kodopocket.domain.BankCards
import app.kodopocket.domain.CardNetwork
import app.kodopocket.domain.Mrz
import app.kodopocket.domain.MrzFormat
import app.kodopocket.scan.DocumentText
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Reading documents (SPEC §5.1, §7.5). Every example is made up: ICAO's own specimen ("Utopia")
 * and invented people with correct check digits, never a real document.
 */
class DocumentReadingTest {

    private val today = LocalDate.of(2026, 12, 17)

    // ID card, three lines of 30, as on the back of a (made-up) Serbian ID card.
    private val idCard = listOf(
        "IDSRB0123456784<<<<<<<<<<<<<<<",
        "9001011M2910035SRB<<<<<<<<<<<4",
        "PETROVIC<<PETAR<<<<<<<<<<<<<<<",
    )

    // ICAO 9303 specimen passport.
    private val passport = listOf(
        "P<UTOERIKSSON<<ANNA<MARIA<<<<<<<<<<<<<<<<<<<",
        "L898902C36UTO7408122F1204159ZE184226B<<<<<10",
    )

    @Test
    fun checkDigits() {
        assertEquals(6, Mrz.checkDigit("L898902C3"))
        assertEquals(2, Mrz.checkDigit("740812"))
        assertEquals(9, Mrz.checkDigit("120415"))
        assertEquals(1, Mrz.checkDigit("ZE184226B<<<<<"))
    }

    @Test
    fun idCardIsRead() {
        val mrz = Mrz.read(listOf("REPUBLIKA SRBIJA", "LIČNA KARTA") + idCard, today)!!
        assertEquals(MrzFormat.TD1, mrz.format)
        assertEquals("ID", mrz.documentCode)
        assertEquals("SRB", mrz.issuer)
        assertEquals("012345678", mrz.number)
        assertEquals("Petar Petrovic", mrz.holderName)
        assertEquals(LocalDate.of(1990, 1, 1), mrz.birthDate)
        assertEquals(LocalDate.of(2029, 10, 3), mrz.expiryDate)
        assertEquals('M', mrz.sex)
    }

    @Test
    fun passportIsRead() {
        val mrz = Mrz.read(passport, today)!!
        assertEquals(MrzFormat.TD3, mrz.format)
        assertEquals("L898902C3", mrz.number)
        assertEquals("ERIKSSON", mrz.surname)
        assertEquals("ANNA MARIA", mrz.givenNames)
        assertEquals("Anna Maria Eriksson", mrz.holderName)
        assertEquals(LocalDate.of(1974, 8, 12), mrz.birthDate)
        assertEquals(LocalDate.of(2012, 4, 15), mrz.expiryDate)
        assertEquals('F', mrz.sex)
        assertEquals("UTO", mrz.nationality)
    }

    @Test
    fun readingMistakesAreFixed() {
        // Spaces, « for <<, O for 0 in a date and a check digit, 0 for O in the country, K in the fillers.
        val misread = listOf(
            "IDSRB O123456784 «<<<<<<<<<<<<",
            "9OO1011M29100 35SRB<<<<<<<<<<<4",
            "PETROVIC<<PETAR<K<<<<<<<<<<<<",
        )
        val mrz = Mrz.read(misread, today)!!
        assertEquals("012345678", mrz.number)
        assertEquals("Petar Petrovic", mrz.holderName)
        assertEquals(LocalDate.of(2029, 10, 3), mrz.expiryDate)

        val specimen = listOf(passport[0].replace("UTO", "UT0"), passport[1].dropLast(1) + "O")
        assertEquals("L898902C3", Mrz.read(specimen, today)!!.number)
    }

    /** What ML Kit read off a picture of the made-up ID card, turned each way. */
    @Test
    fun fillersReadAsKOrGuillemetsAreFixed() {
        val turns = listOf(
            listOf("IDSRBO123456784<<<<<KKKK<<<<<<", "9001011M2910035SRB<<<<<<<<<«K4", "PETROVIC<<PETAR<<<<<«««<<<<<<<"),
            listOf("IDSRB0123456784<<<<«<<K<«««<<<", "9001011M2910035SRB<<<<<K<<<KK4", "PETROVIC<<PETAR<<<<<«<<<<<<<<K"),
            listOf("IDSRB0123456784<<<<<<<<<<K<<K<", "9001011M2910035SRB<<<<<<<KK«<4", "PETROVIC<<PETAR<<<<<<<<<<««<<<"),
            listOf("IDSRB0123456784<<<<<«<<«K<K<K<", "9001011M2910035SRB<<««««<<<<K4", "PETROVIC<<PETAR<<<<««««<<K<«<K"),
        )
        for (lines in turns) {
            val mrz = Mrz.read(lines, today)
            assertEquals(lines.toString(), "012345678", mrz?.number)
            assertEquals("Petar Petrovic", mrz?.holderName)
        }
        // « between two names stands for both fillers; a K in a name stays.
        val names = Mrz.read(listOf(idCard[0], idCard[1], "KOVAC«KATARINA<<<<<<<<<<<<<<<<"), today)!!
        assertEquals("Katarina Kovac", names.holderName)
    }

    /** ML Kit gave the made-up passport's zone back in pieces; the rows put it together. */
    @Test
    fun zoneInPiecesIsJoinedByRows() {
        val line = DocumentText::TextLine
        val pieces = listOf(
            line("PASOŠ · PRIMER", 60, 50, 110),
            line("P<SRBJOVANOVIC<<MARIJA<<<<", 70, 1080, 1140),
            line("<<<<«<<<<<<<<<<<<<", 1100, 1084, 1138),
            line("0123456784SRB8503150F3106202<<<<<", 70, 1212, 1268),
            line("<<<<<<<<<08", 1350, 1208, 1266),
        )
        val rows = DocumentText.rows(pieces)
        assertEquals(3, rows.size)
        val mrz = Mrz.read(rows, today)!!
        assertEquals(MrzFormat.TD3, mrz.format)
        // The same, with most fillers lost between the pieces.
        val lost = Mrz.read(listOf("P<SRBJOVANOVIC<<MARIJA<<<< <<<<<", "0123456784SRB8503150F3106202<< <<<<08"), today)
        assertEquals("012345678", lost?.number)
        assertEquals("012345678", mrz.number)
        assertEquals("Marija Jovanovic", mrz.holderName)
        assertEquals(LocalDate.of(2031, 6, 20), mrz.expiryDate)
    }

    @Test
    fun aWrongCheckDigitIsNotRead() {
        val wrong = listOf(idCard[0], idCard[1].replace("2910035", "2910036"), idCard[2])
        assertNull(Mrz.read(wrong, today))
        assertTrue(Mrz.looksLikeZone(wrong))
        // The design's mock-up has wrong check digits too.
        assertNull(Mrz.read(listOf("IDSRB0123456785<<<<<<<<<<<<<<<", idCard[1], idCard[2]), today))
        assertFalse(Mrz.looksLikeZone(listOf("REPUBLIKA SRBIJA", "LIČNA KARTA")))
    }

    @Test
    fun longDocumentNumberGoesOnInTheOptionalField() {
        val mrz = Mrz.read(
            listOf("I<UTOAB1234567<8904<<<<<<<<<<<", "8001014F3012316UTO<<<<<<<<<<<0", "NOVAK<<ANA<MARIJA<<<<<<<<<<<<<"),
            today,
        )!!
        assertEquals("AB1234567890", mrz.number)
        assertEquals("Ana Marija Novak", mrz.holderName)
        assertEquals(LocalDate.of(2030, 12, 31), mrz.expiryDate)
    }

    @Test
    fun luhnAndNetworks() {
        assertTrue(BankCards.isValid("4111111111111111"))
        assertFalse(BankCards.isValid("4111111111111112"))
        assertFalse(BankCards.isValid("411111111111"))
        assertEquals(CardNetwork.VISA, BankCards.network("4111111111111111"))
        assertEquals(CardNetwork.MASTERCARD, BankCards.network("5555555555554444"))
        assertEquals(CardNetwork.MASTERCARD, BankCards.network("2221000000000009"))
        assertEquals(CardNetwork.MAESTRO, BankCards.network("6767700000000013"))
        assertEquals(CardNetwork.DINACARD, BankCards.network("9891000000001233"))
        assertEquals(CardNetwork.AMEX, BankCards.network("378282246310005"))
        assertNull(BankCards.network("1234"))
    }

    @Test
    fun numbersAreGroupedAndMasked() {
        assertEquals("4111 1111 1111 1111", BankCards.grouped("4111111111111111"))
        assertEquals("3782 822463 10005", BankCards.grouped("378282246310005"))
        assertEquals("•••• •••• •••• 1111", BankCards.masked("4111111111111111"))
        assertEquals("•••• •••••• •0005", BankCards.masked("378282246310005"))
        assertEquals("4111 1111 1111 1111 123", BankCards.grouped("4111111111111111123"))
    }

    @Test
    fun expiryDates() {
        assertEquals(YearMonth.of(2029, 12), BankCards.parseExpiry("12/29"))
        assertEquals(YearMonth.of(2029, 2), BankCards.parseExpiry("2/2029"))
        assertNull(BankCards.parseExpiry("13/29"))
        assertEquals(LocalDate.of(2028, 2, 29), BankCards.lastDay(YearMonth.of(2028, 2)))
        assertEquals("12/29", BankCards.formatExpiry(LocalDate.of(2029, 12, 31)))
        assertEquals("12/2", BankCards.typedExpiry("122"))
        assertEquals("12/29", BankCards.typedExpiry("12/295"))
    }

    @Test
    fun bankCardFront() {
        val read = BankCardText.read(
            listOf("BANKA TEST", "DEBIT", "4111 1111 1111 1111", "VALID FROM 01/24", "VALID THRU 01/28", "PETAR PETROVIC", "VISA"),
        )
        assertEquals("4111111111111111", read.number)
        assertEquals(YearMonth.of(2028, 1), read.expiry)
        assertEquals("PETAR PETROVIC", read.name)
    }

    @Test
    fun bankCardMisreadAndSplit() {
        // O for 0, a number over two lines, no name.
        val read = BankCardText.read(listOf("5555 5555", "5555 4444", "12/3O", "MASTERCARD"))
        assertEquals("5555555555554444", read.number)
        assertEquals(YearMonth.of(2030, 12), read.expiry)
        assertNull(read.name)
        // A wrong digit fails Luhn: no number at all, rather than a wrong one.
        assertNull(BankCardText.read(listOf("4111 1111 1111 1112")).number)
    }
}
