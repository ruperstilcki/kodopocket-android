package app.kodopocket.backup

import java.io.FilterOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.Normalizer
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** The encrypted content was changed or cut short. */
class DamagedContentException(message: String) : IOException(message)

/**
 * Encryption of an exported file with a password (SPEC §14.2). The password gives a key through
 * PBKDF2-HMAC-SHA256 with a random salt; the content is encrypted with AES-256-GCM in segments, so a
 * file of any size is written and read as a stream and every segment is checked before it is used.
 * Each segment's nonce is a random prefix, the segment's number and whether it is the last one, so
 * segments cannot be reordered, dropped or cut off unnoticed (the STREAM construction).
 */
object BackupCrypto {
    const val KDF_NAME = "PBKDF2-HMAC-SHA256"
    const val CIPHER_NAME = "AES-256-GCM-STREAM"
    const val ITERATIONS = 600_000
    val ITERATION_RANGE = 1_000..5_000_000
    const val SEGMENT_SIZE = 64 * 1024
    val SEGMENT_RANGE = 16..1024 * 1024
    const val SALT_BYTES = 16
    const val PREFIX_BYTES = 7
    const val CHECK_BYTES = 8
    private const val TAG_BYTES = 16
    private const val KEY_BYTES = 32

    /** Bound to every segment: a segment of another format or version does not open. */
    internal val AAD = "kodopocket-backup:1".encodeToByteArray()

    private val random = SecureRandom()

    fun randomBytes(count: Int): ByteArray = ByteArray(count).also(random::nextBytes)

    /** The keys for one file: one encrypts, the other gives a short value that tells a wrong password. */
    class Keys(val cipher: SecretKey, val check: ByteArray)

    /**
     * The keys for [password] and [salt]. The password is taken in Unicode NFC, so "š" typed as one
     * letter or as s with a háček gives the same key. Slow on purpose (about a second on a phone).
     */
    fun keys(password: CharArray, salt: ByteArray, iterations: Int): Keys {
        val master = pbkdf2(passwordBytes(password), salt, iterations)
        try {
            val cipher = SecretKeySpec(hmac(master, "kodopocket encryption"), "AES")
            val check = hmac(master, "kodopocket check").copyOf(CHECK_BYTES)
            return Keys(cipher, check)
        } finally {
            master.fill(0)
        }
    }

    /** True when [keys] came from the password the file was written with. */
    fun matches(keys: Keys, check: ByteArray): Boolean = MessageDigest.isEqual(keys.check, check)

    internal fun passwordBytes(password: CharArray): ByteArray =
        Normalizer.normalize(String(password), Normalizer.Form.NFC).encodeToByteArray()

    /** PBKDF2 with HMAC-SHA256 (RFC 8018), one block: a 32-byte key. */
    internal fun pbkdf2(password: ByteArray, salt: ByteArray, iterations: Int): ByteArray {
        require(password.isNotEmpty()) { "Empty password" }
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(password, "HmacSHA256"))
        mac.update(salt)
        mac.update(byteArrayOf(0, 0, 0, 1))
        val u = mac.doFinal()
        val result = u.copyOf()
        repeat(iterations - 1) {
            mac.update(u)
            mac.doFinal(u, 0)
            for (i in result.indices) result[i] = (result[i].toInt() xor u[i].toInt()).toByte()
        }
        password.fill(0)
        return result.copyOf(KEY_BYTES)
    }

    private fun hmac(key: ByteArray, label: String): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(label.encodeToByteArray())
    }

    internal fun nonce(prefix: ByteArray, index: Long, last: Boolean): ByteArray {
        if (index > 0xFFFF_FFFFL) throw IOException("Too many segments")
        return ByteBuffer.allocate(PREFIX_BYTES + 5)
            .put(prefix)
            .putInt(index.toInt())
            .put(if (last) 1 else 0)
            .array()
    }

    internal fun cipher(mode: Int, key: SecretKey, nonce: ByteArray): Cipher =
        Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, key, GCMParameterSpec(TAG_BYTES * 8, nonce))
            updateAAD(AAD)
        }

    internal const val TAG = TAG_BYTES
}

/**
 * Encrypts what is written into segments of [segmentSize] bytes. [close] writes the last segment
 * (possibly empty) and closes [out].
 */
class SegmentEncryptStream(
    out: OutputStream,
    private val key: SecretKey,
    private val prefix: ByteArray,
    private val segmentSize: Int = BackupCrypto.SEGMENT_SIZE,
) : FilterOutputStream(out) {
    private val segment = ByteArray(segmentSize)
    private var filled = 0
    private var index = 0L
    private var closed = false

    override fun write(b: Int) {
        if (filled == segmentSize) seal(last = false)
        segment[filled++] = b.toByte()
    }

    override fun write(b: ByteArray, off: Int, len: Int) {
        var done = 0
        while (done < len) {
            if (filled == segmentSize) seal(last = false)
            val n = minOf(segmentSize - filled, len - done)
            System.arraycopy(b, off + done, segment, filled, n)
            filled += n
            done += n
        }
    }

    override fun flush() = Unit

    override fun close() {
        if (closed) return
        closed = true
        try {
            seal(last = true)
        } finally {
            segment.fill(0)
            out.close()
        }
    }

    private fun seal(last: Boolean) {
        val cipher = BackupCrypto.cipher(Cipher.ENCRYPT_MODE, key, BackupCrypto.nonce(prefix, index++, last))
        out.write(cipher.doFinal(segment, 0, filled))
        filled = 0
    }
}

/**
 * Decrypts what [SegmentEncryptStream] wrote. A segment is given out only after its tag checked;
 * a changed, missing or extra segment, or a file cut short, throws [DamagedContentException]. [finish] checks that the last
 * segment was read.
 */
class SegmentDecryptStream(
    private val input: InputStream,
    private val key: SecretKey,
    private val prefix: ByteArray,
    segmentSize: Int = BackupCrypto.SEGMENT_SIZE,
) : InputStream() {
    private val sealed = ByteArray(segmentSize + BackupCrypto.TAG)
    private var plain = ByteArray(0)
    private var plainPos = 0
    private var index = 0L
    private var ended = false

    /** The first byte of the next segment, read to tell whether the current one is the last. */
    private var ahead = -1

    override fun read(): Int {
        if (!ensure()) return -1
        return plain[plainPos++].toInt() and 0xFF
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        if (!ensure()) return -1
        val n = minOf(len, plain.size - plainPos)
        System.arraycopy(plain, plainPos, b, off, n)
        plainPos += n
        return n
    }

    /** Reads to the end, so that a missing last segment or extra bytes are found. */
    fun finish() {
        while (ensure()) plainPos = plain.size
    }

    override fun close() = input.close()

    private fun ensure(): Boolean {
        while (plainPos >= plain.size) {
            if (ended) return false
            nextSegment()
        }
        return true
    }

    private fun nextSegment() {
        var filled = 0
        if (ahead >= 0) {
            sealed[0] = ahead.toByte()
            filled = 1
        }
        while (filled < sealed.size) {
            val n = input.read(sealed, filled, sealed.size - filled)
            if (n < 0) break
            filled += n
        }
        ahead = if (filled == sealed.size) input.read() else -1
        val last = ahead < 0
        if (filled < BackupCrypto.TAG) throw DamagedContentException(if (index == 0L) "No content" else "Cut short")
        val cipher = BackupCrypto.cipher(Cipher.DECRYPT_MODE, key, BackupCrypto.nonce(prefix, index, last))
        plain = try {
            cipher.doFinal(sealed, 0, filled)
        } catch (e: AEADBadTagException) {
            // The password was checked before (BackupCrypto.matches): the file was changed.
            throw DamagedContentException("Segment $index does not check")
        } catch (e: GeneralSecurityException) {
            throw DamagedContentException("Segment $index: ${e.message}")
        }
        plainPos = 0
        index++
        if (last) ended = true
    }
}
