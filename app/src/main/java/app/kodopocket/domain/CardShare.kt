package app.kodopocket.domain

import java.nio.charset.StandardCharsets

/** A card read from another phone's share QR (SPEC §7.6): what the form gets filled with. */
data class SharedCard(
    val kind: CardKind,
    val title: String,
    val code: Code,
    /** The number under the code, when it differs from the code itself. */
    val displayNumber: String?,
    /** ARGB, or null for the form's own choice. */
    val color: Int?,
)

/**
 * The text of a share QR (SPEC §7.6): `https://ruperstilcki.github.io/kodopocket-android/k/#v=1&k=…&t=…&f=…&c=…&n=…&col=…`.
 * A web address, because phone cameras offer to open only those; Android hands it straight to the
 * app (App Links), and without the app the page explains it. The card is after `#`, which a browser
 * never sends to the server. Values are UTF-8 and percent-encoded, so the QR holds only ASCII and
 * any reader takes it. Version 0.2.0 wrote `kodopocket://card?…`, still read. Pure, so it is tested
 * on the JVM.
 */
object CardShare {
    const val HOST = "ruperstilcki.github.io"
    const val PAGE = "/kodopocket-android/k/"
    const val LINK = "https://$HOST$PAGE#"

    /** What 0.2.0 wrote. */
    const val OLD_PREFIX = "kodopocket://card?"

    /** Where the fields start: the link, the link without the last slash, and the old address. */
    private val PREFIXES = listOf(LINK, "https://$HOST${PAGE.dropLast(1)}#", OLD_PREFIX)
    private const val VERSION = "1"

    /** Longest name, code and number taken from a QR; anything longer is not a card. */
    const val MAX_TITLE = 80
    const val MAX_CODE = 1000
    const val MAX_NUMBER = 80

    /** Only cards without anything private: loyalty and other cards with a code (no picture-only cards). */
    fun canShare(card: Card): Boolean = !card.kind.isDocument && card.code != null

    /** The QR text for [card]; null when it is not one to share. */
    fun encode(card: Card): String? {
        val code = card.code ?: return null
        if (card.kind.isDocument) return null
        val fields = buildList {
            add("v" to VERSION)
            add("k" to card.kind.name)
            add("t" to card.title)
            add("f" to code.format.name)
            add("c" to code.value)
            card.displayNumber?.takeIf { it.isNotEmpty() && it != code.value }?.let { add("n" to it) }
            add("col" to "%08X".format(card.color))
        }
        return LINK + fields.joinToString("&") { (key, value) -> "$key=${percentEncode(value)}" }
    }

    /** True for text that starts like a share QR, whether or not the rest is right. */
    fun looksShared(text: String): Boolean = fieldsOf(text) != null

    /** The `k=v&…` part of a share QR; null for any other text. */
    private fun fieldsOf(text: String): String? =
        PREFIXES.firstOrNull { text.startsWith(it, ignoreCase = true) }?.let { text.substring(it.length) }

    /**
     * The card in a share QR, or null when [text] is not one: another QR, or one without a name, a
     * known format or a code. Keys a newer version adds are skipped. A document kind becomes a
     * loyalty card: nothing private is ever taken from a QR.
     */
    fun decode(text: String): SharedCard? {
        val query = fieldsOf(text) ?: return null
        val fields = HashMap<String, String>()
        for (pair in query.split('&')) {
            if (pair.isEmpty()) continue
            val at = pair.indexOf('=')
            if (at <= 0) continue
            val key = pair.substring(0, at)
            val value = percentDecode(pair.substring(at + 1)) ?: return null
            // The first one counts, so a second "t=" added at the end cannot change the name.
            fields.putIfAbsent(key, value)
        }
        val title = fields["t"]?.trim()?.takeIf { it.isNotEmpty() && it.length <= MAX_TITLE } ?: return null
        val format = CodeFormat.fromName(fields["f"]) ?: return null
        val value = fields["c"]?.takeIf { it.isNotEmpty() && it.length <= MAX_CODE } ?: return null
        val number = fields["n"]?.trim()?.takeIf { it.isNotEmpty() && it.length <= MAX_NUMBER && it != value }
        val kind = if (fields["k"] == CardKind.OTHER.name) CardKind.OTHER else CardKind.LOYALTY
        return SharedCard(kind, title, Code(format, value), number, fields["col"]?.let(::parseColor))
    }

    /** "FF00695C" or "00695C" as an opaque ARGB color; null for anything else. */
    private fun parseColor(text: String): Int? {
        if (text.length != 6 && text.length != 8) return null
        if (!text.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
        return (text.toLong(16).toInt()) or OPAQUE
    }

    private const val OPAQUE = 0xFF000000.toInt()

    /** Letters, digits and `-._~` stay; every other UTF-8 byte becomes `%XX`. */
    internal fun percentEncode(text: String): String = buildString {
        for (byte in text.toByteArray(StandardCharsets.UTF_8)) {
            val c = byte.toInt() and 0xFF
            val ch = c.toChar()
            if (ch in 'A'..'Z' || ch in 'a'..'z' || ch in '0'..'9' || ch in "-._~") {
                append(ch)
            } else {
                append('%').append(HEX[c shr 4]).append(HEX[c and 0xF])
            }
        }
    }

    /** The text of a percent-encoded value; null for a broken `%` or bytes that are not UTF-8. */
    internal fun percentDecode(text: String): String? {
        val bytes = java.io.ByteArrayOutputStream(text.length)
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            when {
                ch == '%' -> {
                    if (i + 2 >= text.length) return null
                    val high = Character.digit(text[i + 1], 16)
                    val low = Character.digit(text[i + 2], 16)
                    if (high < 0 || low < 0) return null
                    bytes.write(high * 16 + low)
                    i += 3
                }
                ch == '+' -> {
                    // Some writers encode a space as "+"; ours never does, so it can only be a space.
                    bytes.write(' '.code)
                    i++
                }
                ch.code < 128 -> {
                    bytes.write(ch.code)
                    i++
                }
                else -> {
                    // A reader that gave the text back decoded: keep it as it is.
                    bytes.write(ch.toString().toByteArray(StandardCharsets.UTF_8))
                    i++
                }
            }
        }
        val decoder = StandardCharsets.UTF_8.newDecoder()
        return runCatching { decoder.decode(java.nio.ByteBuffer.wrap(bytes.toByteArray())).toString() }.getOrNull()
    }

    private const val HEX = "0123456789ABCDEF"
}
