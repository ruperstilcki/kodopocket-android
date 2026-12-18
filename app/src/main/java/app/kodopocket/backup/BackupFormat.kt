package app.kodopocket.backup

import app.kodopocket.domain.Card
import app.kodopocket.domain.CardKind
import app.kodopocket.domain.CodeCheck
import app.kodopocket.domain.CodeError
import app.kodopocket.domain.CodeFormat
import app.kodopocket.domain.CodeRules
import app.kodopocket.domain.PictureSide
import app.kodopocket.domain.Reminder
import app.kodopocket.domain.Reminders
import app.kodopocket.domain.RemindersMode
import java.io.BufferedWriter
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.util.Base64

/** A picture of a card in a backup; [name] is its file in the app (stored, or waiting to be). */
data class BackupPicture(val side: PictureSide, val name: String, val width: Int, val height: Int)

/** A card as it goes into a backup and comes out of one (SPEC §14.2). */
data class BackupCard(
    val card: Card,
    /** Its own reminder list, kept also when its mode is not CUSTOM (SPEC §11.1). */
    val ownReminders: List<Reminder> = emptyList(),
    /** It had events in the phone's calendar; after an import they are looked up again (SPEC §14.3). */
    val inCalendar: Boolean = false,
    val pictures: List<BackupPicture> = emptyList(),
)

/** Settings that travel with a backup; null for one the file does not have (or has wrong). */
data class BackupSettings(
    val reminderTime: LocalTime? = null,
    val defaultReminders: List<Reminder>? = null,
    val theme: String? = null,
    val cardOrder: String? = null,
    val fullBrightness: Boolean? = null,
)

/** What the start of a file says. */
data class BackupHeader(val version: Int, val encrypted: Boolean, val exportedAt: Instant?, val appVersion: String?)

/** Why a card of a file is left out of the import (SPEC §14.3). */
enum class SkipReason { MISSING_FIELD, UNKNOWN_KIND, BAD_CODE, BAD_PICTURE, DUPLICATE_ID, BAD_VALUE }

data class SkippedCard(
    val title: String?,
    val reason: SkipReason,
    val codeFormat: CodeFormat? = null,
    val codeError: CodeError? = null,
)

/** A whole file: the cards that can be imported and the ones that cannot. */
data class BackupContent(
    val header: BackupHeader,
    val settings: BackupSettings,
    val cards: List<BackupCard>,
    val skipped: List<SkippedCard>,
)

/** Why a file cannot be imported at all. */
sealed class BackupProblem(message: String) : IOException(message) {
    /** Not JSON, or JSON that is not a KodoPocket backup. */
    class NotBackup : BackupProblem("Not a KodoPocket backup")

    /** Written by a newer KodoPocket, with a format this one does not know. */
    class Newer(val version: Int) : BackupProblem("Backup version $version")

    /** A backup, but broken: cut short, changed, or not as the format says. */
    class Damaged(detail: String) : BackupProblem(detail)

    class PasswordNeeded : BackupProblem("Password needed")

    class WrongPassword : BackupProblem("Wrong password")
}

/**
 * Where the pictures of a file go while it is read: [store] keeps one and says its size, or gives
 * null when the bytes are not a picture; [discard] removes ones that turned out not to be needed.
 * A failure to write (no space) must throw [PictureStorageException], which stops the import.
 */
interface PictureSink {
    data class Stored(val name: String, val width: Int, val height: Int)

    fun store(data: InputStream): Stored?

    fun discard(names: List<String>)
}

class PictureStorageException(cause: Throwable) : IOException(cause)

/** The backup file format, version 1 (SPEC §14.2). */
object BackupFormat {
    const val FORMAT = "kodopocket-backup"
    const val VERSION = 1
    const val MAX_CARDS = 5000

    /** "#RRGGBB", or "#AARRGGBB" when the color is not opaque. */
    fun colorText(argb: Int): String =
        if (argb ushr 24 == 0xFF) "#%06X".format(argb and 0xFFFFFF) else "#%08X".format(argb)

    fun parseColor(text: String): Int? {
        if (!COLOR.matches(text)) return null
        val value = text.substring(1).toLong(16)
        return if (text.length == 7) (0xFF000000L or value).toInt() else value.toInt()
    }

    private val COLOR = Regex("#([0-9A-Fa-f]{6}|[0-9A-Fa-f]{8})")
}

/**
 * Writes a backup file. Pictures are read with [openPicture] one at a time and go in as Base64, so
 * the file is written as a stream and never held whole (SPEC §14.2).
 */
class BackupWriter(
    private val appVersion: String,
    private val openPicture: (String) -> InputStream,
    private val clock: () -> Instant = Instant::now,
) {
    /**
     * Writes [cards] and [settings] to [out] (left open), encrypted when there is a [password].
     * [iterations] and [segmentSize] are smaller only in tests.
     */
    fun write(
        out: OutputStream,
        settings: BackupSettings,
        cards: List<BackupCard>,
        password: CharArray?,
        iterations: Int = BackupCrypto.ITERATIONS,
        segmentSize: Int = BackupCrypto.SEGMENT_SIZE,
    ) {
        val writer = BufferedWriter(OutputStreamWriter(out, Charsets.UTF_8))
        val json = JsonOut(writer)
        json.beginObject()
            .name("format").value(BackupFormat.FORMAT)
            .name("version").value(BackupFormat.VERSION.toLong())
            .name("exportedAt").value(clock().toString())
            .name("appVersion").value(appVersion)
            .name("encrypted").value(password != null)
        if (password == null) {
            body(json, settings, cards)
        } else {
            val salt = BackupCrypto.randomBytes(BackupCrypto.SALT_BYTES)
            val prefix = BackupCrypto.randomBytes(BackupCrypto.PREFIX_BYTES)
            val keys = BackupCrypto.keys(password, salt, iterations)
            val base64 = Base64.getEncoder()
            json.name("kdf").beginObject()
                .name("name").value(BackupCrypto.KDF_NAME)
                .name("iterations").value(iterations.toLong())
                .name("salt").value(base64.encodeToString(salt))
                .endObject()
            json.name("cipher").beginObject()
                .name("name").value(BackupCrypto.CIPHER_NAME)
                .name("segmentSize").value(segmentSize.toLong())
                .name("nonce").value(base64.encodeToString(prefix))
                .name("check").value(base64.encodeToString(keys.check))
                .endObject()
            json.name("payload").stringStart()
            val sealed = SegmentEncryptStream(base64.wrap(json.rawChars()), keys.cipher, prefix, segmentSize)
            val innerWriter = BufferedWriter(OutputStreamWriter(sealed, Charsets.UTF_8))
            val inner = JsonOut(innerWriter)
            inner.beginObject()
            body(inner, settings, cards)
            inner.endObject()
            // Seals the last segment and ends the Base64; the file itself stays open.
            innerWriter.close()
            json.stringEnd()
        }
        json.endObject()
        writer.flush()
    }

    private fun body(json: JsonOut, settings: BackupSettings, cards: List<BackupCard>) {
        json.name("settings").beginObject()
        settings.reminderTime?.let { json.name("reminderTime").value(it.toString()) }
        settings.defaultReminders?.let { list ->
            json.name("defaultReminders").beginArray()
            list.forEach { json.value(Reminders.encode(listOf(it))) }
            json.endArray()
        }
        settings.theme?.let { json.name("theme").value(it) }
        settings.cardOrder?.let { json.name("cardOrder").value(it) }
        settings.fullBrightness?.let { json.name("fullBrightness").value(it) }
        json.endObject()

        json.name("cards").beginArray()
        cards.forEach { card(json, it) }
        json.endArray()
    }

    private fun card(json: JsonOut, item: BackupCard) {
        val card = item.card
        json.beginObject()
            .name("id").value(card.id)
            .name("kind").value(card.kind.name)
            .name("title").value(card.title)
            .name("color").value(BackupFormat.colorText(card.color))
        json.name("code")
        val code = card.code
        if (code == null) {
            json.nullValue()
        } else {
            json.beginObject().name("format").value(code.format.name).name("value").value(code.value).endObject()
        }
        json.name("displayNumber").value(card.displayNumber)
            .name("holderName").value(card.holderName)
            .name("documentNumber").value(card.documentNumber)
            .name("securityCode").value(card.securityCode)
            .name("issuer").value(card.issuer)
            .name("note").value(card.note)
            .name("favorite").value(card.favorite)
            .name("locked").value(card.locked)
        json.name("expiry")
        val expiry = card.expiryDate
        if (expiry == null) {
            json.nullValue()
        } else {
            json.beginObject().name("date").value(expiry.toString()).name("time").value(card.expiryTime?.toString()).endObject()
        }
        json.name("reminders").beginObject().name("mode").value(card.remindersMode.name).name("own").beginArray()
        item.ownReminders.forEach { json.value(Reminders.encode(listOf(it))) }
        json.endArray().endObject()
        json.name("calendar").value(item.inCalendar)
            .name("sortIndex").value(card.sortIndex.toLong())
            .name("useCount").value(card.useCount.toLong())
            .name("lastUsedAt").value(card.lastUsedAt?.let { Instant.ofEpochMilli(it).toString() })
            .name("createdAt").value(Instant.ofEpochMilli(card.createdAt).toString())
            .name("updatedAt").value(Instant.ofEpochMilli(card.updatedAt).toString())
        json.name("images").beginArray()
        item.pictures.forEach { picture ->
            json.beginObject()
                .name("side").value(picture.side.name)
                .name("width").value(picture.width.toLong())
                .name("height").value(picture.height.toLong())
                .name("data").stringStart()
            Base64.getEncoder().wrap(json.rawChars()).use { encoded ->
                openPicture(picture.name).use { it.copyTo(encoded) }
            }
            json.stringEnd().endObject()
        }
        json.endArray()
        json.endObject()
    }
}

/**
 * Reads a backup file (SPEC §14.3). [open] gives the file from its start; [header] reads only
 * the start (to know whether a password is needed), [read] all of it, putting the pictures into a
 * [PictureSink] as it goes. Cards that are not right are left out and listed, the rest come back.
 * When [read] throws, the pictures already stored are the caller's to discard.
 */
class BackupReader(
    private val open: () -> InputStream,
    private val clock: () -> Instant = Instant::now,
) {
    fun header(): BackupHeader = open().use { parse(it, null, null).header }

    fun read(password: CharArray?, sink: PictureSink): BackupContent = open().use { parse(it, password, sink) }

    private class Body {
        var settings = BackupSettings()
        val cards = mutableListOf<BackupCard>()
        val skipped = mutableListOf<SkippedCard>()
        val ids = HashSet<String>()
    }

    private fun parse(input: InputStream, password: CharArray?, sink: PictureSink?): BackupContent {
        val json = JsonPull(InputStreamReader(input, Charsets.UTF_8))
        var format: String? = null
        var version: Int? = null
        var encrypted = false
        var exportedAt: Instant? = null
        var appVersion: String? = null
        var kdf: Map<*, *>? = null
        var cipher: Map<*, *>? = null
        val body = Body()
        var header: BackupHeader? = null
        var payloadRead = false

        fun header(): BackupHeader {
            header?.let { return it }
            if (format != BackupFormat.FORMAT) throw BackupProblem.NotBackup()
            val known = version ?: throw BackupProblem.Damaged("No version")
            if (known > BackupFormat.VERSION) throw BackupProblem.Newer(known)
            if (known < 1) throw BackupProblem.Damaged("Version $known")
            return BackupHeader(known, encrypted, exportedAt, appVersion).also { header = it }
        }

        try {
            try {
                json.beginObject()
            } catch (e: IOException) {
                if (e is JsonSyntaxException) throw BackupProblem.NotBackup()
                throw e
            }
            while (json.hasNext()) {
                when (val name = json.nextName()) {
                    "format" -> format = tree(json) as? String
                    "version" -> version = (tree(json) as? JsonNumber)?.int()
                    "encrypted" -> encrypted = tree(json) == true
                    "exportedAt" -> exportedAt = (tree(json) as? String)?.let { runCatching { Instant.parse(it) }.getOrNull() }
                    "appVersion" -> appVersion = tree(json) as? String
                    "kdf" -> kdf = tree(json) as? Map<*, *>
                    "cipher" -> cipher = tree(json) as? Map<*, *>
                    "settings", "cards", "payload" -> {
                        header()
                        if (sink == null) return BackupContent(header(), BackupSettings(), emptyList(), emptyList())
                        when (name) {
                            "settings" -> if (encrypted) json.skipValue() else body.settings = settings(tree(json))
                            "cards" -> if (encrypted) json.skipValue() else cards(json, sink, body)
                            else -> if (encrypted) {
                                payload(json, kdf, cipher, password, sink, body)
                                payloadRead = true
                            } else {
                                json.skipValue()
                            }
                        }
                    }
                    else -> json.skipValue()
                }
            }
            json.endObject()
            json.endDocument()
            if (sink != null && encrypted && !payloadRead) throw BackupProblem.Damaged("No content")
            return BackupContent(header(), body.settings, body.cards, body.skipped)
        } catch (e: JsonSyntaxException) {
            if (format != BackupFormat.FORMAT) throw BackupProblem.NotBackup()
            throw BackupProblem.Damaged(e.message.orEmpty())
        } catch (e: DamagedContentException) {
            throw BackupProblem.Damaged(e.message.orEmpty())
        }
    }

    private fun payload(
        json: JsonPull,
        kdf: Map<*, *>?,
        cipher: Map<*, *>?,
        password: CharArray?,
        sink: PictureSink,
        body: Body,
    ) {
        if (kdf == null || cipher == null) throw BackupProblem.Damaged("No encryption details")
        if (kdf["name"] != BackupCrypto.KDF_NAME || cipher["name"] != BackupCrypto.CIPHER_NAME) {
            throw BackupProblem.Damaged("Unknown encryption")
        }
        val iterations = (kdf["iterations"] as? JsonNumber)?.int()?.takeIf { it in BackupCrypto.ITERATION_RANGE }
        val segmentSize = (cipher["segmentSize"] as? JsonNumber)?.int()?.takeIf { it in BackupCrypto.SEGMENT_RANGE }
        val salt = bytes(kdf["salt"])
        val prefix = bytes(cipher["nonce"])?.takeIf { it.size == BackupCrypto.PREFIX_BYTES }
        val check = bytes(cipher["check"])?.takeIf { it.size == BackupCrypto.CHECK_BYTES }
        if (iterations == null || segmentSize == null || salt == null || salt.isEmpty() || prefix == null || check == null) {
            throw BackupProblem.Damaged("Bad encryption details")
        }
        if (password == null || password.isEmpty()) throw BackupProblem.PasswordNeeded()
        val keys = BackupCrypto.keys(password, salt, iterations)
        if (!BackupCrypto.matches(keys, check)) throw BackupProblem.WrongPassword()

        val decrypted = SegmentDecryptStream(
            Base64.getDecoder().wrap(AsciiFromReader(json.openString())),
            keys.cipher,
            prefix,
            segmentSize,
        )
        val inner = JsonPull(InputStreamReader(decrypted, Charsets.UTF_8))
        try {
            inner.beginObject()
            while (inner.hasNext()) {
                when (inner.nextName()) {
                    "settings" -> body.settings = settings(tree(inner))
                    "cards" -> cards(inner, sink, body)
                    else -> inner.skipValue()
                }
            }
            inner.endObject()
            inner.endDocument()
            decrypted.finish()
        } catch (e: JsonSyntaxException) {
            throw BackupProblem.Damaged(e.message.orEmpty())
        } catch (e: IOException) {
            // Base64 that does not decode: the encrypted part was changed.
            if (e is BackupProblem || e is DamagedContentException || e is PictureStorageException) throw e
            throw BackupProblem.Damaged(e.message.orEmpty())
        }
    }

    private fun bytes(value: Any?): ByteArray? =
        (value as? String)?.let { runCatching { Base64.getDecoder().decode(it) }.getOrNull() }

    // Settings

    private fun settings(value: Any?): BackupSettings {
        val map = value as? Map<*, *> ?: return BackupSettings()
        return BackupSettings(
            reminderTime = (map["reminderTime"] as? String)?.let { runCatching { LocalTime.parse(it) }.getOrNull() },
            defaultReminders = (map["defaultReminders"] as? List<*>)?.let { reminders(it) },
            theme = map["theme"] as? String,
            cardOrder = map["cardOrder"] as? String,
            fullBrightness = map["fullBrightness"] as? Boolean,
        )
    }

    /** "2M", "1W", "3D", "1H"; null when one is not right or there are too many. */
    private fun reminders(list: List<*>): List<Reminder>? {
        if (list.size > MAX_REMINDERS) return null
        if (list.isEmpty()) return emptyList()
        val texts = list.map { it as? String ?: return null }
        if (texts.any { it.contains(',') }) return null
        return Reminders.decode(texts.joinToString(","))?.let(Reminders::sorted)
    }

    // Cards

    private fun cards(json: JsonPull, sink: PictureSink, body: Body) {
        json.beginArray()
        while (json.hasNext()) {
            if (body.cards.size + body.skipped.size >= BackupFormat.MAX_CARDS) throw BackupProblem.Damaged("Too many cards")
            if (json.peek() != JsonPull.Token.BEGIN_OBJECT) throw BackupProblem.Damaged("A card is not an object")
            card(json, sink, body)
        }
        json.endArray()
    }

    private class Skip(val reason: SkipReason, val format: CodeFormat? = null, val error: CodeError? = null) : Exception()

    private class RawPicture(val side: Any?, val stored: PictureSink.Stored?)

    private fun card(json: JsonPull, sink: PictureSink, body: Body) {
        val fields = HashMap<String, Any?>()
        val pictures = mutableListOf<RawPicture>()
        var badPictures = false
        val budget = intArrayOf(CARD_BUDGET)
        json.beginObject()
        while (json.hasNext()) {
            val name = json.nextName()
            if (name == "images") {
                badPictures = !pictures(json, sink, pictures) || badPictures
            } else {
                fields[name] = tree(json, budget)
            }
        }
        json.endObject()
        val staged = pictures.mapNotNull { it.stored?.name }
        try {
            if (badPictures) throw Skip(SkipReason.BAD_PICTURE)
            val card = build(fields, pictures)
            if (!body.ids.add(card.card.id)) throw Skip(SkipReason.DUPLICATE_ID)
            body.cards += card
        } catch (skip: Skip) {
            sink.discard(staged)
            body.skipped += SkippedCard((fields["title"] as? String)?.trim()?.takeIf { it.isNotEmpty() }, skip.reason, skip.format, skip.error)
        }
    }

    /** Reads the "images" array; false when something in it is not a picture. */
    private fun pictures(json: JsonPull, sink: PictureSink, into: MutableList<RawPicture>): Boolean {
        if (json.peek() != JsonPull.Token.BEGIN_ARRAY) {
            json.skipValue()
            return false
        }
        var ok = true
        json.beginArray()
        while (json.hasNext()) {
            if (json.peek() != JsonPull.Token.BEGIN_OBJECT || into.size >= MAX_PICTURES) {
                json.skipValue()
                ok = false
                continue
            }
            json.beginObject()
            var side: Any? = null
            var stored: PictureSink.Stored? = null
            var hasData = false
            while (json.hasNext()) {
                when (json.nextName()) {
                    "side" -> side = tree(json)
                    "data" -> if (json.peek() == JsonPull.Token.STRING && !hasData) {
                        hasData = true
                        stored = storePicture(json, sink)
                    } else {
                        json.skipValue()
                        ok = false
                    }
                    // The size is taken from the picture itself.
                    else -> json.skipValue()
                }
            }
            json.endObject()
            if (stored == null) ok = false
            into += RawPicture(side, stored)
        }
        json.endArray()
        return ok
    }

    private fun storePicture(json: JsonPull, sink: PictureSink): PictureSink.Stored? = try {
        sink.store(Base64.getDecoder().wrap(AsciiFromReader(json.openString())))
    } catch (e: IOException) {
        // The file's own structure, the encryption and the disk stop the import; bad Base64 only this card.
        if (e is JsonSyntaxException || e is DamagedContentException || e is PictureStorageException) throw e
        null
    } catch (e: IllegalArgumentException) {
        null
    }

    private fun build(fields: Map<String, Any?>, raw: List<RawPicture>): BackupCard {
        fun text(name: String): String? = when (val v = fields[name]) {
            null -> null
            is String -> v
            else -> throw Skip(SkipReason.BAD_VALUE)
        }
        fun flag(name: String): Boolean = when (val v = fields[name]) {
            null -> false
            is Boolean -> v
            else -> throw Skip(SkipReason.BAD_VALUE)
        }
        fun count(name: String): Int = when (val v = fields[name]) {
            null -> 0
            is JsonNumber -> v.int()?.takeIf { it >= 0 } ?: throw Skip(SkipReason.BAD_VALUE)
            else -> throw Skip(SkipReason.BAD_VALUE)
        }
        fun instant(name: String): Long? = text(name)?.let {
            runCatching { Instant.parse(it).toEpochMilli() }.getOrElse { throw Skip(SkipReason.BAD_VALUE) }
        }
        fun optional(name: String): String? = text(name)?.trim()?.takeIf { it.isNotEmpty() }

        if (fields.values.any { it === TooLong }) throw Skip(SkipReason.BAD_VALUE)
        val id = text("id")?.trim() ?: throw Skip(SkipReason.MISSING_FIELD)
        if (!ID.matches(id)) throw Skip(SkipReason.BAD_VALUE)
        val kindName = text("kind") ?: throw Skip(SkipReason.MISSING_FIELD)
        val kind = CardKind.entries.firstOrNull { it.name == kindName } ?: throw Skip(SkipReason.UNKNOWN_KIND)
        val title = optional("title") ?: throw Skip(SkipReason.MISSING_FIELD)
        val color = text("color")?.let { BackupFormat.parseColor(it) ?: throw Skip(SkipReason.BAD_VALUE) } ?: kind.defaultColor

        var codeFormat: CodeFormat? = null
        var codeValue: String? = null
        when (val code = fields["code"]) {
            null -> Unit
            is Map<*, *> -> {
                val formatName = code["format"] as? String ?: throw Skip(SkipReason.BAD_CODE)
                val format = CodeFormat.fromName(formatName) ?: throw Skip(SkipReason.BAD_CODE)
                val value = code["value"] as? String ?: throw Skip(SkipReason.BAD_CODE, format)
                when (val check = CodeRules.check(format, value)) {
                    is CodeCheck.Valid -> {
                        codeFormat = format
                        codeValue = check.value
                    }
                    is CodeCheck.Invalid -> throw Skip(SkipReason.BAD_CODE, format, check.error)
                }
            }
            else -> throw Skip(SkipReason.BAD_CODE)
        }

        var expiryDate: LocalDate? = null
        var expiryTime: LocalTime? = null
        when (val expiry = fields["expiry"]) {
            null -> Unit
            is Map<*, *> -> {
                expiryDate = (expiry["date"] as? String)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                    ?: throw Skip(SkipReason.BAD_VALUE)
                expiryTime = when (val time = expiry["time"]) {
                    null -> null
                    is String -> runCatching { LocalTime.parse(time) }.getOrElse { throw Skip(SkipReason.BAD_VALUE) }
                    else -> throw Skip(SkipReason.BAD_VALUE)
                }
            }
            else -> throw Skip(SkipReason.BAD_VALUE)
        }

        var mode = RemindersMode.DEFAULT
        var own = emptyList<Reminder>()
        when (val reminders = fields["reminders"]) {
            null -> Unit
            is Map<*, *> -> {
                mode = when (val m = reminders["mode"]) {
                    null -> RemindersMode.DEFAULT
                    is String -> RemindersMode.entries.firstOrNull { it.name == m } ?: throw Skip(SkipReason.BAD_VALUE)
                    else -> throw Skip(SkipReason.BAD_VALUE)
                }
                own = when (val list = reminders["own"]) {
                    null -> emptyList()
                    is List<*> -> reminders(list) ?: throw Skip(SkipReason.BAD_VALUE)
                    else -> throw Skip(SkipReason.BAD_VALUE)
                }
            }
            else -> throw Skip(SkipReason.BAD_VALUE)
        }

        val pictures = pictures(kind, raw)
        val updatedAt = instant("updatedAt")
        val card = Card(
            id = id,
            kind = kind,
            title = title,
            color = color,
            codeFormat = codeFormat,
            codeValue = codeValue,
            displayNumber = optional("displayNumber"),
            holderName = optional("holderName"),
            documentNumber = optional("documentNumber"),
            securityCode = optional("securityCode"),
            issuer = optional("issuer"),
            expiryDate = expiryDate,
            expiryTime = expiryTime,
            remindersMode = mode,
            note = text("note")?.takeIf { it.isNotBlank() },
            favorite = flag("favorite"),
            // A bank card is always locked (SPEC §5).
            locked = flag("locked") || kind == CardKind.BANK_CARD,
            sortIndex = count("sortIndex"),
            useCount = count("useCount"),
            lastUsedAt = instant("lastUsedAt"),
            createdAt = instant("createdAt") ?: updatedAt ?: clock().toEpochMilli(),
            updatedAt = updatedAt ?: 0L,
            pictures = pictures.size,
        )
        return BackupCard(card, own, flag("calendar"), pictures)
    }

    /** A passport has up to 4 pages; every other kind a front and a back (SPEC §5). */
    private fun pictures(kind: CardKind, raw: List<RawPicture>): List<BackupPicture> {
        val pictures = raw.map { picture ->
            val side = (picture.side as? String)?.let { name -> PictureSide.entries.firstOrNull { it.name == name } }
                ?: throw Skip(SkipReason.BAD_PICTURE)
            val stored = picture.stored ?: throw Skip(SkipReason.BAD_PICTURE)
            BackupPicture(side, stored.name, stored.width, stored.height)
        }
        val fits = if (kind.hasPages) {
            pictures.all { it.side == PictureSide.PAGE } && pictures.size <= PictureSide.MAX_PAGES
        } else {
            pictures.none { it.side == PictureSide.PAGE } && pictures.groupBy { it.side }.values.all { it.size == 1 }
        }
        if (!fits) throw Skip(SkipReason.BAD_PICTURE)
        return if (kind.hasPages) pictures else pictures.sortedBy { it.side.ordinal }
    }

    // Small values, read whole

    /** A number as written in the file. */
    private class JsonNumber(val text: String) {
        fun int(): Int? = text.toIntOrNull()
    }

    /** A string longer than a card field may be. */
    private object TooLong

    /**
     * The next value as plain Kotlin: maps, lists, strings, [JsonNumber], booleans and null. Strings
     * over [MAX_TEXT] become [TooLong]; a value over [budget] characters in all breaks the file.
     */
    private fun tree(json: JsonPull, budget: IntArray = intArrayOf(CARD_BUDGET), depth: Int = 0): Any? {
        if (depth > MAX_TREE_DEPTH) throw BackupProblem.Damaged("Nested too deep")
        return when (json.peek()) {
            JsonPull.Token.BEGIN_OBJECT -> {
                json.beginObject()
                val map = LinkedHashMap<String, Any?>()
                while (json.hasNext()) {
                    val key = json.nextName()
                    spend(budget, key.length)
                    map[key] = tree(json, budget, depth + 1)
                }
                json.endObject()
                map
            }
            JsonPull.Token.BEGIN_ARRAY -> {
                json.beginArray()
                val list = mutableListOf<Any?>()
                while (json.hasNext()) {
                    spend(budget, 1)
                    list += tree(json, budget, depth + 1)
                }
                json.endArray()
                list
            }
            JsonPull.Token.STRING -> try {
                json.nextString(MAX_TEXT).also { spend(budget, it.length) }
            } catch (e: JsonTooLongException) {
                TooLong
            }
            JsonPull.Token.NUMBER -> JsonNumber(json.nextNumber())
            JsonPull.Token.BOOLEAN -> json.nextBoolean()
            JsonPull.Token.NULL -> json.nextNull().let { null }
            else -> throw JsonSyntaxException("Expected a value")
        }
    }

    private fun spend(budget: IntArray, amount: Int) {
        budget[0] -= amount
        if (budget[0] < 0) throw BackupProblem.Damaged("A card is too large")
    }

    private companion object {
        val ID = Regex("[0-9A-Za-z-]{1,64}")
        const val MAX_TEXT = 16 * 1024
        const val CARD_BUDGET = 256 * 1024
        const val MAX_TREE_DEPTH = 8
        const val MAX_REMINDERS = 20
        const val MAX_PICTURES = 8
    }
}
