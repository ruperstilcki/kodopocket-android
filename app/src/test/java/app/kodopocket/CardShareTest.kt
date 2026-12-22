package app.kodopocket

import app.kodopocket.barcode.BarcodeEncoder
import app.kodopocket.domain.Card
import app.kodopocket.domain.CardKind
import app.kodopocket.domain.CardShare
import app.kodopocket.domain.Code
import app.kodopocket.domain.CodeFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Sharing a card through a QR code (SPEC §7.6). Made-up cards only. */
class CardShareTest {

    private fun card(
        title: String = "Prodavnica Šuma",
        kind: CardKind = CardKind.LOYALTY,
        format: CodeFormat? = CodeFormat.EAN_13,
        value: String? = "2900000123458",
        displayNumber: String? = null,
        color: Int = 0xFF00695C.toInt(),
    ) = Card(
        id = "x", kind = kind, title = title, color = color, codeFormat = format, codeValue = value,
        displayNumber = displayNumber, note = "beleška", favorite = true, locked = true, useCount = 7,
    )

    @Test
    fun roundTripKeepsNameCodeNumberAndColor() {
        val text = CardShare.encode(card(displayNumber = "12 345 678"))!!
        val shared = CardShare.decode(text)!!
        assertEquals("Prodavnica Šuma", shared.title)
        assertEquals(CardKind.LOYALTY, shared.kind)
        assertEquals(Code(CodeFormat.EAN_13, "2900000123458"), shared.code)
        assertEquals("12 345 678", shared.displayNumber)
        assertEquals(0xFF00695C.toInt(), shared.color)
    }

    @Test
    fun textIsAsciiOnlyAndTheCardIsAfterTheHash() {
        val text = CardShare.encode(card(title = "Ćevapi & „Ž“ 🍖", value = "AB-12/č?x=1&y", format = CodeFormat.CODE_128))!!
        assertTrue(text.startsWith("https://ruperstilcki.github.io/kodopocket-android/k/#v=1&"))
        // Everything of the card is in the fragment, which a browser never sends to the server.
        assertEquals(1, text.count { it == '#' })
        assertFalse(text.substringBefore('#').contains('?'))
        assertTrue(text.all { it.code in 33..126 })
        val shared = CardShare.decode(text)!!
        assertEquals("Ćevapi & „Ž“ 🍖", shared.title)
        assertEquals("AB-12/č?x=1&y", shared.code.value)
    }

    @Test
    fun privateFieldsAreNeverInTheText() {
        val text = CardShare.encode(card())!!
        assertFalse(text.contains("bele"))
        assertFalse(text.contains("fav"))
        assertFalse(text.contains("lock"))
    }

    @Test
    fun documentsAndPictureOnlyCardsAreNotShared() {
        for (kind in CardKind.entries.filter { it.isDocument }) {
            assertNull(kind.name, CardShare.encode(card(kind = kind)))
            assertFalse(kind.name, CardShare.canShare(card(kind = kind)))
        }
        assertNull(CardShare.encode(card(format = null, value = null)))
        assertTrue(CardShare.canShare(card(kind = CardKind.OTHER)))
        assertEquals(CardKind.OTHER, CardShare.decode(CardShare.encode(card(kind = CardKind.OTHER))!!)!!.kind)
    }

    @Test
    fun aDocumentKindInAHandMadeQrBecomesALoyaltyCard() {
        val shared = CardShare.decode("kodopocket://card?v=1&k=PASSPORT&t=Test&f=QR_CODE&c=abc")!!
        assertEquals(CardKind.LOYALTY, shared.kind)
        assertEquals(CardKind.LOYALTY, CardShare.decode("kodopocket://card?t=Test&f=QR_CODE&c=abc")!!.kind)
    }

    @Test
    fun numberSameAsCodeIsLeftOut() {
        val text = CardShare.encode(card(displayNumber = "2900000123458"))!!
        assertFalse(text.contains("&n="))
        assertNull(CardShare.decode(text)!!.displayNumber)
    }

    @Test
    fun otherQrCodesAreNotCards() {
        assertNull(CardShare.decode("https://example.com/card?t=x"))
        assertNull(CardShare.decode("2900000123458"))
        assertFalse(CardShare.looksShared("kodopocket:/card"))
        assertTrue(CardShare.looksShared("KODOPOCKET://card?x"))
        val fields = "t=A&f=QR_CODE&c=abc"
        assertNull("other site", CardShare.decode("https://example.com/kodopocket-android/k/#$fields"))
        assertNull("other page", CardShare.decode("https://ruperstilcki.github.io/kodopocket-android/play/#$fields"))
        assertNull("not https", CardShare.decode("http://ruperstilcki.github.io/kodopocket-android/k/#$fields"))
        assertNull("in the query", CardShare.decode("https://ruperstilcki.github.io/kodopocket-android/k/?$fields"))
    }

    @Test
    fun theOldAddressAndTheLinkWithoutTheSlashAreRead() {
        val fields = "v=1&t=A&f=QR_CODE&c=abc"
        for (text in listOf(
            "kodopocket://card?$fields",
            "https://ruperstilcki.github.io/kodopocket-android/k#$fields",
            "HTTPS://RUPERSTILCKI.GITHUB.IO/kodopocket-android/k/#$fields",
        )) {
            assertEquals(text, Code(CodeFormat.QR_CODE, "abc"), CardShare.decode(text)?.code)
        }
    }

    @Test
    fun brokenOrIncompleteTextIsRejected() {
        val base = "kodopocket://card?v=1"
        assertNull("no name", CardShare.decode("$base&f=QR_CODE&c=abc"))
        assertNull("blank name", CardShare.decode("$base&t=%20%20&f=QR_CODE&c=abc"))
        assertNull("no code", CardShare.decode("$base&t=A&f=QR_CODE"))
        assertNull("unknown format", CardShare.decode("$base&t=A&f=MAXICODE&c=abc"))
        assertNull("broken percent", CardShare.decode("$base&t=A%2&f=QR_CODE&c=abc"))
        assertNull("bad hex", CardShare.decode("$base&t=A%ZZ&f=QR_CODE&c=abc"))
        assertNull("not UTF-8", CardShare.decode("$base&t=%C3%28&f=QR_CODE&c=abc"))
        assertNull("name too long", CardShare.decode("$base&t=${"a".repeat(CardShare.MAX_TITLE + 1)}&f=QR_CODE&c=abc"))
        assertNull("code too long", CardShare.decode("$base&t=A&f=QR_CODE&c=${"1".repeat(CardShare.MAX_CODE + 1)}"))
    }

    @Test
    fun unknownKeysAreSkippedAndTheFirstValueCounts() {
        val shared = CardShare.decode("kodopocket://card?v=2&t=Prva&f=CODE_128&c=A1&new=yes&t=Druga&&x")!!
        assertEquals("Prva", shared.title)
        assertEquals(Code(CodeFormat.CODE_128, "A1"), shared.code)
    }

    @Test
    fun colorIsOpaqueOrLeftToTheForm() {
        val base = "kodopocket://card?t=A&f=QR_CODE&c=abc"
        assertEquals(0xFF123456.toInt(), CardShare.decode("$base&col=123456")!!.color)
        assertEquals(0xFF123456.toInt(), CardShare.decode("$base&col=00123456")!!.color)
        assertNull(CardShare.decode("$base&col=red")!!.color)
        assertNull(CardShare.decode("$base&col=12345")!!.color)
        assertNull(CardShare.decode(base)!!.color)
    }

    @Test
    fun plusIsASpaceAndRawUnicodeIsKept() {
        val shared = CardShare.decode("kodopocket://card?t=Moja+kartica&f=QR_CODE&c=Šifra")!!
        assertEquals("Moja kartica", shared.title)
        assertEquals("Šifra", shared.code.value)
    }

    @Test
    fun theShareQrOfALongCodeStillDraws() {
        val text = CardShare.encode(card(format = CodeFormat.PDF417, value = "X".repeat(CardShare.MAX_CODE), title = "Č".repeat(CardShare.MAX_TITLE)))!!
        assertNotNull(BarcodeEncoder.encode(Code(CodeFormat.QR_CODE, text)))
    }
}
