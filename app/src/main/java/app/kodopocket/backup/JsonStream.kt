package app.kodopocket.backup

import java.io.IOException
import java.io.OutputStream
import java.io.Reader
import java.io.Writer

/** The file is not valid JSON, or not the JSON that was expected. */
class JsonSyntaxException(message: String) : IOException(message)

/** A string value is longer than the reader was told to accept. */
class JsonTooLongException(val limit: Int) : IOException("String longer than $limit")

/**
 * A pull reader for JSON (RFC 8259) that reads from a stream, value by value. A backup with
 * pictures can be tens of megabytes (SPEC §14.2), so long strings (a picture, the encrypted
 * content) can be read in pieces with [openString] instead of whole. Strict: no comments, no
 * trailing commas, no unquoted names. Pure Kotlin, so it is tested on the JVM.
 */
class JsonPull(private val reader: Reader) {

    enum class Token { BEGIN_OBJECT, END_OBJECT, BEGIN_ARRAY, END_ARRAY, NAME, STRING, NUMBER, BOOLEAN, NULL, END_DOCUMENT }

    private val buffer = CharArray(8192)
    private var pos = 0
    private var limit = 0

    private val stack = IntArray(MAX_DEPTH + 1).also { it[0] = EMPTY_DOCUMENT }
    private var depth = 1

    private var peeked: Token? = null
    private var peekedNumber: String = ""
    private var peekedBoolean = false

    /** True between a string's opening quote and its closing one. */
    private var inString = false

    /** A string handed out by [openString]; what it did not read is skipped on the next call. */
    private var open: Reader? = null

    fun peek(): Token {
        finishOpenString()
        peeked?.let { return it }
        return doPeek().also { peeked = it }
    }

    fun hasNext(): Boolean = peek().let { it != Token.END_OBJECT && it != Token.END_ARRAY && it != Token.END_DOCUMENT }

    fun beginObject() {
        expect(Token.BEGIN_OBJECT)
        push(EMPTY_OBJECT)
    }

    fun endObject() {
        expect(Token.END_OBJECT)
        depth--
    }

    fun beginArray() {
        expect(Token.BEGIN_ARRAY)
        push(EMPTY_ARRAY)
    }

    fun endArray() {
        expect(Token.END_ARRAY)
        depth--
    }

    fun nextName(): String {
        expect(Token.NAME)
        return readWhole(MAX_NAME)
    }

    /** The next string value; longer than [maxLength] throws [JsonTooLongException] (the rest is skipped). */
    fun nextString(maxLength: Int = DEFAULT_MAX_STRING): String {
        expect(Token.STRING)
        return readWhole(maxLength)
    }

    /** The next value as a string, or null when it is JSON null. */
    fun nextStringOrNull(maxLength: Int = DEFAULT_MAX_STRING): String? =
        if (peek() == Token.NULL) {
            nextNull()
            null
        } else {
            nextString(maxLength)
        }

    /**
     * The next string value as a reader, for one too long to hold (a picture). It ends at the
     * closing quote; whatever it did not read is skipped by the next call to this reader.
     */
    fun openString(): Reader {
        expect(Token.STRING)
        val piece = object : Reader() {
            override fun read(cbuf: CharArray, off: Int, len: Int): Int = if (open !== this) -1 else readStringChars(cbuf, off, len)
            override fun close() {}
        }
        open = piece
        return piece
    }

    /** The next number as written, e.g. `12` or `-1.5e3`. */
    fun nextNumber(): String {
        expect(Token.NUMBER)
        return peekedNumber
    }

    fun nextLong(): Long {
        expect(Token.NUMBER)
        return peekedNumber.toLongOrNull() ?: throw JsonSyntaxException("Not a whole number: $peekedNumber")
    }

    fun nextInt(): Int {
        val value = nextLong()
        if (value !in Int.MIN_VALUE..Int.MAX_VALUE) throw JsonSyntaxException("Number too large: $value")
        return value.toInt()
    }

    fun nextBoolean(): Boolean {
        expect(Token.BOOLEAN)
        return peekedBoolean
    }

    fun nextNull() {
        expect(Token.NULL)
    }

    /** Skips the next value, objects and arrays with all they hold. */
    fun skipValue() {
        var count = 0
        do {
            when (peek()) {
                Token.BEGIN_OBJECT -> beginObject().also { count++ }
                Token.BEGIN_ARRAY -> beginArray().also { count++ }
                Token.END_OBJECT -> endObject().also { count-- }
                Token.END_ARRAY -> endArray().also { count-- }
                Token.NAME, Token.STRING -> {
                    peeked = null
                    skipStringRest()
                }
                Token.NUMBER, Token.BOOLEAN, Token.NULL -> peeked = null
                Token.END_DOCUMENT -> throw JsonSyntaxException("Unexpected end")
            }
        } while (count > 0)
    }

    /** Throws unless nothing but white space is left. */
    fun endDocument() {
        expect(Token.END_DOCUMENT)
    }

    // Reading tokens

    private fun expect(token: Token) {
        val next = peek()
        if (next != token) throw JsonSyntaxException("Expected $token, found $next")
        peeked = null
    }

    private fun push(scope: Int) {
        if (depth >= MAX_DEPTH) throw JsonSyntaxException("Nested too deep")
        stack[depth++] = scope
    }

    private fun doPeek(): Token {
        val scope = stack[depth - 1]
        when (scope) {
            EMPTY_ARRAY -> stack[depth - 1] = NONEMPTY_ARRAY
            NONEMPTY_ARRAY -> when (nextNonWhitespace()) {
                ']' -> return Token.END_ARRAY
                ',' -> Unit
                else -> throw JsonSyntaxException("Expected , or ] in an array")
            }
            EMPTY_OBJECT, NONEMPTY_OBJECT -> {
                stack[depth - 1] = DANGLING_NAME
                if (scope == NONEMPTY_OBJECT) {
                    when (nextNonWhitespace()) {
                        '}' -> return Token.END_OBJECT
                        ',' -> Unit
                        else -> throw JsonSyntaxException("Expected , or } in an object")
                    }
                }
                return when (nextNonWhitespace()) {
                    '"' -> Token.NAME.also { inString = true }
                    '}' -> if (scope == EMPTY_OBJECT) Token.END_OBJECT else throw JsonSyntaxException("Comma before }")
                    else -> throw JsonSyntaxException("Expected a name")
                }
            }
            DANGLING_NAME -> {
                stack[depth - 1] = NONEMPTY_OBJECT
                if (nextNonWhitespace() != ':') throw JsonSyntaxException("Expected :")
            }
            EMPTY_DOCUMENT -> stack[depth - 1] = NONEMPTY_DOCUMENT
            NONEMPTY_DOCUMENT -> {
                if (!skipWhitespace()) return Token.END_DOCUMENT
                throw JsonSyntaxException("More after the end")
            }
        }
        return when (val c = nextNonWhitespace()) {
            '{' -> Token.BEGIN_OBJECT
            '[' -> Token.BEGIN_ARRAY
            ']' -> if (scope == EMPTY_ARRAY) Token.END_ARRAY else throw JsonSyntaxException("Comma before ]")
            '"' -> Token.STRING.also { inString = true }
            't' -> literal("rue").let { peekedBoolean = true; Token.BOOLEAN }
            'f' -> literal("alse").let { peekedBoolean = false; Token.BOOLEAN }
            'n' -> literal("ull").let { Token.NULL }
            '-', in '0'..'9' -> number(c)
            else -> throw JsonSyntaxException("Unexpected '$c'")
        }
    }

    private fun literal(rest: String) {
        for (expected in rest) {
            if (!fill()) throw JsonSyntaxException("Unexpected end")
            if (buffer[pos++] != expected) throw JsonSyntaxException("Bad literal")
        }
        checkValueEnd()
    }

    private fun number(first: Char): Token {
        val text = StringBuilder().append(first)
        while (fill()) {
            val c = buffer[pos]
            if (c in '0'..'9' || c == '.' || c == 'e' || c == 'E' || c == '+' || c == '-') {
                if (text.length >= MAX_NUMBER) throw JsonSyntaxException("Number too long")
                text.append(c)
                pos++
            } else {
                break
            }
        }
        if (!NUMBER.matches(text)) throw JsonSyntaxException("Bad number: $text")
        checkValueEnd()
        peekedNumber = text.toString()
        return Token.NUMBER
    }

    /** A literal or a number must be followed by white space or punctuation. */
    private fun checkValueEnd() {
        if (fill() && buffer[pos] !in " \t\r\n,]}") throw JsonSyntaxException("Bad value")
    }

    /** False at the end of the input. */
    private fun fill(): Boolean {
        if (pos < limit) return true
        limit = reader.read(buffer, 0, buffer.size).coerceAtLeast(0)
        pos = 0
        return limit > 0
    }

    private fun skipWhitespace(): Boolean {
        while (fill()) {
            if (buffer[pos] in " \t\r\n") pos++ else return true
        }
        return false
    }

    private fun nextNonWhitespace(): Char {
        if (!skipWhitespace()) throw JsonSyntaxException("Unexpected end")
        return buffer[pos++]
    }

    // Strings

    private fun readWhole(maxLength: Int): String {
        val text = StringBuilder()
        val chunk = CharArray(1024)
        while (true) {
            val n = readStringChars(chunk, 0, chunk.size)
            if (n < 0) return text.toString()
            if (text.length + n > maxLength) {
                skipStringRest()
                throw JsonTooLongException(maxLength)
            }
            text.appendRange(chunk, 0, n)
        }
    }

    private fun skipStringRest() {
        val chunk = CharArray(1024)
        while (readStringChars(chunk, 0, chunk.size) >= 0) Unit
    }

    private fun finishOpenString() {
        if (open != null) {
            open = null
            if (inString) skipStringRest()
        }
    }

    /** Up to [len] characters of the current string, escapes decoded; -1 after its closing quote. */
    private fun readStringChars(dest: CharArray, off: Int, len: Int): Int {
        if (!inString) return -1
        var n = 0
        while (n < len) {
            if (!fill()) throw JsonSyntaxException("Unterminated string")
            val c = buffer[pos++]
            when {
                c == '"' -> {
                    inString = false
                    return if (n == 0) -1 else n
                }
                c == '\\' -> dest[off + n++] = escape()
                c < ' ' -> throw JsonSyntaxException("Control character in a string")
                else -> dest[off + n++] = c
            }
        }
        return n
    }

    private fun escape(): Char {
        if (!fill()) throw JsonSyntaxException("Unterminated escape")
        return when (val c = buffer[pos++]) {
            '"', '\\', '/' -> c
            'b' -> '\b'
            'f' -> '\u000C'
            'n' -> '\n'
            'r' -> '\r'
            't' -> '\t'
            'u' -> {
                var value = 0
                repeat(4) {
                    if (!fill()) throw JsonSyntaxException("Unterminated escape")
                    val digit = Character.digit(buffer[pos++], 16)
                    if (digit < 0) throw JsonSyntaxException("Bad \\u escape")
                    value = value * 16 + digit
                }
                value.toChar()
            }
            else -> throw JsonSyntaxException("Bad escape \\$c")
        }
    }

    private companion object {
        const val EMPTY_DOCUMENT = 0
        const val NONEMPTY_DOCUMENT = 1
        const val EMPTY_OBJECT = 2
        const val DANGLING_NAME = 3
        const val NONEMPTY_OBJECT = 4
        const val EMPTY_ARRAY = 5
        const val NONEMPTY_ARRAY = 6

        const val MAX_DEPTH = 32
        const val MAX_NAME = 256
        const val MAX_NUMBER = 40
        const val DEFAULT_MAX_STRING = 16 * 1024
        val NUMBER = Regex("""-?(0|[1-9]\d*)(\.\d+)?([eE][+-]?\d+)?""")
    }
}

/**
 * Writes JSON to a stream as it goes. [stringStart], [rawChars] and [stringEnd] write one long
 * string in pieces (a picture in Base64, which needs no escapes).
 */
class JsonOut(private val out: Writer) {
    private val hasItems = BooleanArray(32)
    private var depth = 0
    private var afterName = false

    fun beginObject() = apply { beforeValue(); out.write('{'.code); hasItems[++depth] = false }

    fun endObject() = apply { depth--; out.write('}'.code) }

    fun beginArray() = apply { beforeValue(); out.write('['.code); hasItems[++depth] = false }

    fun endArray() = apply { depth--; out.write(']'.code) }

    fun name(name: String) = apply {
        separate()
        quoted(name)
        out.write(':'.code)
        afterName = true
    }

    fun value(text: String?) = apply {
        if (text == null) nullValue() else {
            beforeValue()
            quoted(text)
        }
    }

    fun value(flag: Boolean) = apply { beforeValue(); out.write(if (flag) "true" else "false") }

    fun value(number: Long) = apply { beforeValue(); out.write(number.toString()) }

    fun nullValue() = apply { beforeValue(); out.write("null") }

    fun stringStart() = apply { beforeValue(); out.write('"'.code) }

    /** Characters that need no escaping, written as they are; only between [stringStart] and [stringEnd]. */
    fun rawChars(): OutputStream = AsciiToWriter(out)

    fun stringEnd() = apply { out.write('"'.code) }

    fun flush() = out.flush()

    private fun beforeValue() {
        if (afterName) afterName = false else separate()
    }

    private fun separate() {
        if (depth == 0) return
        if (hasItems[depth]) out.write(','.code)
        hasItems[depth] = true
    }

    private fun quoted(text: String) {
        out.write('"'.code)
        var start = 0
        text.forEachIndexed { i, c ->
            val escape = when {
                c == '"' -> "\\\""
                c == '\\' -> "\\\\"
                c == '\n' -> "\\n"
                c == '\r' -> "\\r"
                c == '\t' -> "\\t"
                c < ' ' || c == ' ' || c == ' ' -> "\\u%04x".format(c.code)
                else -> null
            }
            if (escape != null) {
                out.write(text, start, i - start)
                out.write(escape)
                start = i + 1
            }
        }
        out.write(text, start, text.length - start)
        out.write('"'.code)
    }
}

/** Bytes that are ASCII characters (Base64), passed on to a [Writer]. Closing it leaves the writer open. */
private class AsciiToWriter(private val out: Writer) : OutputStream() {
    private val chars = CharArray(4096)

    override fun write(b: Int) = out.write(b and 0xFF)

    override fun write(b: ByteArray, off: Int, len: Int) {
        var done = 0
        while (done < len) {
            val n = minOf(chars.size, len - done)
            for (i in 0 until n) chars[i] = (b[off + done + i].toInt() and 0xFF).toChar()
            out.write(chars, 0, n)
            done += n
        }
    }

    override fun close() = Unit
}

/** The characters of a [Reader] as bytes, for one that holds only ASCII (Base64). */
internal class AsciiFromReader(private val reader: Reader) : java.io.InputStream() {
    private val chars = CharArray(4096)

    override fun read(): Int {
        val c = reader.read()
        return if (c < 0) -1 else ascii(c.toChar())
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        val n = reader.read(chars, 0, minOf(len, chars.size))
        if (n < 0) return -1
        for (i in 0 until n) b[off + i] = ascii(chars[i]).toByte()
        return n
    }

    private fun ascii(c: Char): Int {
        if (c.code > 0x7F) throw IOException("Not Base64")
        return c.code
    }
}
