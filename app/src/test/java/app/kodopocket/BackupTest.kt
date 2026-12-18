package app.kodopocket

import app.kodopocket.backup.BackupCard
import app.kodopocket.backup.BackupContent
import app.kodopocket.backup.BackupCrypto
import app.kodopocket.backup.BackupFormat
import app.kodopocket.backup.BackupPicture
import app.kodopocket.backup.BackupProblem
import app.kodopocket.backup.BackupReader
import app.kodopocket.backup.BackupSettings
import app.kodopocket.backup.BackupWriter
import app.kodopocket.backup.ImportMode
import app.kodopocket.backup.ImportPlanner
import app.kodopocket.backup.JsonPull
import app.kodopocket.backup.JsonSyntaxException
import app.kodopocket.backup.JsonTooLongException
import app.kodopocket.backup.PhoneCard
import app.kodopocket.backup.PictureSink
import app.kodopocket.backup.SkipReason
import app.kodopocket.domain.Card
import app.kodopocket.domain.CardKind
import app.kodopocket.domain.Code
import app.kodopocket.domain.CodeError
import app.kodopocket.domain.CodeFormat
import app.kodopocket.domain.PictureSide
import app.kodopocket.domain.Reminder
import app.kodopocket.domain.ReminderUnit
import app.kodopocket.domain.RemindersMode
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.StringReader
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Export and import files (SPEC §14), with made-up cards and pictures. */
class BackupTest {

    // JSON reader

    @Test
    fun readsNestedValuesAndEscapes() {
        val json = JsonPull(StringReader("""{"a":[1,-2.5e3,true,null,{}],"b":"x\"y\\š\n","c":[]}"""))
        json.beginObject()
        assertEquals("a", json.nextName())
        json.beginArray()
        assertEquals(1L, json.nextLong())
        assertEquals("-2.5e3", json.nextNumber())
        assertTrue(json.nextBoolean())
        json.nextNull()
        json.beginObject()
        assertFalse(json.hasNext())
        json.endObject()
        json.endArray()
        assertEquals("b", json.nextName())
        assertEquals("x\"y\\š\n", json.nextString())
        assertEquals("c", json.nextName())
        json.skipValue()
        json.endObject()
        json.endDocument()
    }

    @Test
    fun longStringsAreReadInPiecesOrSkipped() {
        val long = "A".repeat(50_000)
        val json = JsonPull(StringReader("""{"data":"$long","after":"ok","skip":"$long","last":1}"""))
        json.beginObject()
        json.nextName()
        val piece = CharArray(10)
        assertEquals(10, json.openString().read(piece))
        // The rest of the string is skipped by the next call.
        assertEquals("after", json.nextName())
        assertEquals("ok", json.nextString())
        json.nextName()
        try {
            json.nextString(maxLength = 100)
            fail()
        } catch (e: JsonTooLongException) {
            assertEquals(100, e.limit)
        }
        assertEquals("last", json.nextName())
        assertEquals(1, json.nextInt())
        json.endObject()
    }

    @Test
    fun strictAboutBrokenJson() {
        listOf("""{"a":1,}""", """[1 2]""", """{"a" 1}""", """{"a":"unterminated""", """{a:1}""", """{"a":01}""", """{} {}""", """[tru]""")
            .forEach { text ->
                try {
                    val json = JsonPull(StringReader(text))
                    json.skipValue()
                    json.endDocument()
                    fail("Accepted $text")
                } catch (e: JsonSyntaxException) {
                    // expected
                }
            }
    }

    // Encryption

    @Test
    fun pbkdf2MatchesTheJavaOneAndNormalizesThePassword() {
        val salt = "made-up salt".encodeToByteArray()
        val ours = BackupCrypto.pbkdf2("lozinka-123".encodeToByteArray(), salt, 2000)
        val java = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec("lozinka-123".toCharArray(), salt, 2000, 256)).encoded
        assertArrayEquals(java, ours)
        // "š" as one letter and as s + combining háček.
        val composed = BackupCrypto.keys("šifra".toCharArray(), salt, 1000)
        val decomposed = BackupCrypto.keys("šifra".toCharArray(), salt, 1000)
        assertArrayEquals(composed.cipher.encoded, decomposed.cipher.encoded)
        assertArrayEquals(composed.check, decomposed.check)
    }

    // Whole files

    private val pictures = mapOf(
        "front.jpg" to bytes("IMG front of an ID card", 3000),
        "back.jpg" to bytes("IMG back of an ID card", 5000),
    )

    private fun bytes(text: String, size: Int) = ByteArray(size) { i -> text.encodeToByteArray().let { it[i % it.size] } }

    /** Keeps pictures in memory; bytes that do not start with "IMG" are not a picture. */
    private class MemorySink : PictureSink {
        val stored = linkedMapOf<String, ByteArray>()
        val discarded = mutableListOf<String>()

        override fun store(data: InputStream): PictureSink.Stored? {
            val bytes = data.readBytes()
            if (!bytes.decodeToString().startsWith("IMG")) return null
            val name = "staged-${stored.size}.jpg"
            stored[name] = bytes
            return PictureSink.Stored(name, 640, 400)
        }

        override fun discard(names: List<String>) {
            discarded += names
        }
    }

    private val loyalty = BackupCard(
        Card(
            id = "8f1c2a3b-0000-4000-8000-000000000001", kind = CardKind.LOYALTY, title = "Probna prodavnica",
            color = 0xFFD32F2F.toInt(), codeFormat = CodeFormat.EAN_13, codeValue = "2900000123458",
            favorite = true, sortIndex = 0, useCount = 7, lastUsedAt = 1_797_000_000_000,
            createdAt = 1_796_000_000_000, updatedAt = 1_796_500_000_000,
        ),
    )

    private val idCard = BackupCard(
        Card(
            id = "8f1c2a3b-0000-4000-8000-000000000002", kind = CardKind.ID_CARD, title = "Lična karta",
            color = 0x80123456.toInt(), holderName = "Petar Petrović", documentNumber = "000000001",
            expiryDate = LocalDate.of(2031, 5, 31), expiryTime = LocalTime.of(8, 30),
            remindersMode = RemindersMode.CUSTOM, note = "Izmišljena \"beleška\"\nu dva reda", locked = true,
            sortIndex = 1, createdAt = 1_796_000_000_000, updatedAt = 1_796_600_000_000, pictures = 2,
        ),
        ownReminders = listOf(Reminder(2, ReminderUnit.MONTHS), Reminder(1, ReminderUnit.HOURS)),
        inCalendar = true,
        pictures = listOf(
            BackupPicture(PictureSide.FRONT, "front.jpg", 640, 400),
            BackupPicture(PictureSide.BACK, "back.jpg", 640, 400),
        ),
    )

    private val settings = BackupSettings(
        reminderTime = LocalTime.of(9, 15),
        defaultReminders = listOf(Reminder(1, ReminderUnit.WEEKS), Reminder(3, ReminderUnit.DAYS)),
        theme = "dark",
        cardOrder = "name",
        fullBrightness = false,
    )

    private val exportedAt = Instant.parse("2026-12-18T10:15:00Z")

    private fun export(password: String?, segmentSize: Int = 1024): ByteArray {
        val out = ByteArrayOutputStream()
        BackupWriter("0.1.0", { ByteArrayInputStream(pictures.getValue(it)) }, { exportedAt })
            .write(out, settings, listOf(loyalty, idCard), password?.toCharArray(), iterations = 1000, segmentSize = segmentSize)
        return out.toByteArray()
    }

    private fun reader(file: ByteArray) = BackupReader({ ByteArrayInputStream(file) }, { exportedAt })

    private fun assertSameCards(content: BackupContent, sink: MemorySink) {
        assertEquals(settings, content.settings)
        assertEquals(emptyList<Any>(), content.skipped)
        assertEquals(listOf(loyalty), content.cards.take(1))
        val restored = content.cards[1]
        assertEquals(idCard.card, restored.card)
        assertEquals(idCard.ownReminders.toSet(), restored.ownReminders.toSet())
        assertTrue(restored.inCalendar)
        assertEquals(listOf(PictureSide.FRONT, PictureSide.BACK), restored.pictures.map { it.side })
        assertArrayEquals(pictures.getValue("front.jpg"), sink.stored.getValue(restored.pictures[0].name))
        assertArrayEquals(pictures.getValue("back.jpg"), sink.stored.getValue(restored.pictures[1].name))
    }

    @Test
    fun plainFileComesBackTheSame() {
        val file = export(password = null)
        val text = file.decodeToString()
        assertTrue(text.startsWith("""{"format":"kodopocket-backup","version":1,"exportedAt":"2026-12-18T10:15:00Z""""))
        assertTrue(text.contains(""""color":"#D32F2F""""))
        val header = reader(file).header()
        assertFalse(header.encrypted)
        assertEquals(exportedAt, header.exportedAt)
        val sink = MemorySink()
        assertSameCards(reader(file).read(null, sink), sink)
    }

    @Test
    fun encryptedFileNeedsThePassword() {
        // Small segments, so the content spans many of them.
        val file = export(password = "tajna lozinka", segmentSize = 256)
        val text = file.decodeToString()
        assertFalse(text.contains("Probna prodavnica"))
        assertFalse(text.contains("000000001"))
        assertTrue(reader(file).header().encrypted)
        assertProblem<BackupProblem.PasswordNeeded> { reader(file).read(null, MemorySink()) }
        assertProblem<BackupProblem.WrongPassword> { reader(file).read("pogrešna".toCharArray(), MemorySink()) }
        val sink = MemorySink()
        assertSameCards(reader(file).read("tajna lozinka".toCharArray(), sink), sink)
    }

    @Test
    fun changedOrShortenedEncryptedFileIsDamaged() {
        val file = export(password = "tajna", segmentSize = 256)
        val text = file.decodeToString()
        val payload = text.indexOf("\"payload\":\"") + 11
        // A letter changed in the middle of the encrypted part.
        val middle = payload + (text.length - payload) / 2
        val changed = text.substring(0, middle) + (if (text[middle] == 'A') 'B' else 'A') + text.substring(middle + 1)
        assertProblem<BackupProblem.Damaged> { reader(changed.encodeToByteArray()).read("tajna".toCharArray(), MemorySink()) }
        // The last segment cut off (whole Base64 groups, so it still decodes).
        val end = text.lastIndexOf('"')
        val cut = text.substring(0, end - 400 - (end - payload) % 4) + text.substring(end)
        assertProblem<BackupProblem.Damaged> { reader(cut.encodeToByteArray()).read("tajna".toCharArray(), MemorySink()) }
    }

    @Test
    fun otherFilesAreRecognized() {
        assertProblem<BackupProblem.NotBackup> { reader("PK\u0003\u0004 not json".encodeToByteArray()).header() }
        assertProblem<BackupProblem.NotBackup> { reader("""{"name":"something else"}""".encodeToByteArray()).read(null, MemorySink()) }
        assertProblem<BackupProblem.NotBackup> { reader(ByteArray(0)).header() }
        val newer = """{"format":"kodopocket-backup","version":2,"encrypted":false,"cards":[]}"""
        val problem = assertProblem<BackupProblem.Newer> { reader(newer.encodeToByteArray()).header() }
        assertEquals(2, problem.version)
        val broken = """{"format":"kodopocket-backup","version":1,"encrypted":false,"cards":[{"id":"""
        assertProblem<BackupProblem.Damaged> { reader(broken.encodeToByteArray()).read(null, MemorySink()) }
    }

    @Test
    fun wrongCardsAreSkippedAndListed() {
        val goodPicture = java.util.Base64.getEncoder().encodeToString("IMG good".encodeToByteArray())
        val notPicture = java.util.Base64.getEncoder().encodeToString("not a picture".encodeToByteArray())
        val file = """
            {"format":"kodopocket-backup","version":1,"encrypted":false,"settings":{"reminderTime":"nope"},"cards":[
              {"id":"a1","kind":"LOYALTY","title":"Dobra","code":{"format":"EAN_8","value":"9638 507"},"unknownField":[1,2]},
              {"id":"a2","kind":"LOYALTY","title":"Pogrešna cifra","code":{"format":"EAN_13","value":"2900000123457"}},
              {"id":"a3","kind":"SPACESHIP","title":"Nepoznata vrsta"},
              {"id":"a1","kind":"OTHER","title":"Isti id"},
              {"id":"a4","kind":"ID_CARD","title":"Loša slika","images":[{"side":"FRONT","data":"$goodPicture"},{"side":"BACK","data":"$notPicture"}]},
              {"id":"a5","kind":"PASSPORT","title":"Pasoš","images":[{"side":"PAGE","data":"$goodPicture"}],"expiry":{"date":"2030-01-31","time":null}},
              {"kind":"LOYALTY","title":"Bez id-a"},
              {"id":"a6","kind":"LOYALTY","title":"Loš datum","expiry":{"date":"31. 1. 2030."}},
              {"id":"a7","kind":"BANK_CARD","title":"Kartica","locked":false}
            ]}
        """.trimIndent()
        val sink = MemorySink()
        val content = reader(file.encodeToByteArray()).read(null, sink)
        assertEquals(listOf("a1", "a5", "a7"), content.cards.map { it.card.id })
        // EAN-8 typed with a space and without its check digit is completed, as in the form.
        assertEquals(Code(CodeFormat.EAN_8, "96385074"), content.cards[0].card.code)
        assertEquals(CardKind.LOYALTY.defaultColor, content.cards[0].card.color)
        assertTrue("A bank card is always locked", content.cards[2].card.locked)
        assertEquals(listOf(PictureSide.PAGE), content.cards[1].pictures.map { it.side })
        assertNull(content.settings.reminderTime)

        val skipped = content.skipped.associateBy { it.title }
        assertEquals(SkipReason.BAD_CODE, skipped.getValue("Pogrešna cifra").reason)
        assertEquals(CodeFormat.EAN_13, skipped.getValue("Pogrešna cifra").codeFormat)
        assertEquals(CodeError.CheckDigit('8'), skipped.getValue("Pogrešna cifra").codeError)
        assertEquals(SkipReason.UNKNOWN_KIND, skipped.getValue("Nepoznata vrsta").reason)
        assertEquals(SkipReason.DUPLICATE_ID, skipped.getValue("Isti id").reason)
        assertEquals(SkipReason.BAD_PICTURE, skipped.getValue("Loša slika").reason)
        assertEquals(SkipReason.MISSING_FIELD, skipped.getValue("Bez id-a").reason)
        assertEquals(SkipReason.BAD_VALUE, skipped.getValue("Loš datum").reason)
        // The good picture of the skipped card is not kept.
        assertEquals(listOf("staged-0.jpg"), sink.discarded)
    }

    @Test
    fun colorsAsText() {
        assertEquals("#0A6B5C", BackupFormat.colorText(0xFF0A6B5C.toInt()))
        assertEquals("#800A6B5C", BackupFormat.colorText(0x800A6B5C.toInt()))
        assertEquals(0xFF0A6B5C.toInt(), BackupFormat.parseColor("#0a6b5c"))
        assertNull(BackupFormat.parseColor("red"))
    }

    // Merging

    private fun fileCard(id: String, updatedAt: Long, code: String? = null, kind: CardKind = CardKind.LOYALTY) = BackupCard(
        Card(id = id, kind = kind, title = id, color = 0, codeFormat = code?.let { CodeFormat.CODE_128 }, codeValue = code, updatedAt = updatedAt),
    )

    @Test
    fun mergeKeepsTheNewerVersionAndDeletesNothing() {
        val phone = listOf(
            PhoneCard("same", CardKind.LOYALTY, null, updatedAt = 100),
            PhoneCard("older-on-phone", CardKind.LOYALTY, null, updatedAt = 100),
            PhoneCard("phone-only", CardKind.LOYALTY, null, updatedAt = 100),
            PhoneCard("added-by-hand", CardKind.LOYALTY, Code(CodeFormat.CODE_128, "ABC-1"), updatedAt = 500),
        )
        val file = listOf(
            fileCard("same", 100),
            fileCard("older-on-phone", 200),
            fileCard("new", 50),
            fileCard("other-id", 100, code = "ABC-1"),
            fileCard("other-kind", 100, code = "ABC-1", kind = CardKind.OTHER),
        )
        val plan = ImportPlanner.plan(phone, file, ImportMode.MERGE)
        assertEquals(listOf("new", "other-kind"), plan.added.map { it.card.id })
        assertEquals(listOf("older-on-phone"), plan.updated.map { it.phoneId })
        assertEquals(listOf("same" to "same", "added-by-hand" to "other-id"), plan.kept.map { it.phoneId to it.card.card.id })
        assertEquals(3, plan.existing)
        assertEquals(emptyList<String>(), plan.removed)
    }

    @Test
    fun replaceTakesTheFileAndRemovesTheRest() {
        val phone = listOf(
            PhoneCard("same", CardKind.LOYALTY, null, updatedAt = 900),
            PhoneCard("phone-only", CardKind.LOYALTY, null, updatedAt = 100),
        )
        val plan = ImportPlanner.plan(phone, listOf(fileCard("same", 100), fileCard("new", 100)), ImportMode.REPLACE)
        assertEquals(listOf("new"), plan.added.map { it.card.id })
        assertEquals(listOf("same"), plan.updated.map { it.phoneId })
        assertEquals(listOf("phone-only"), plan.removed)
    }

    private inline fun <reified T : BackupProblem> assertProblem(block: () -> Unit): T {
        try {
            block()
        } catch (e: BackupProblem) {
            if (e is T) return e
            throw AssertionError("Expected ${T::class.simpleName}, got $e", e)
        }
        throw AssertionError("Expected ${T::class.simpleName}")
    }
}
