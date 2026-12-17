package app.kodopocket.domain

import java.time.DateTimeException
import java.time.LocalDate
import kotlin.math.abs

/** The two layouts the app reads (ICAO 9303): ID cards and passports. */
enum class MrzFormat(val lines: Int, val length: Int) {
    /** ID card: three lines of 30. */
    TD1(3, 30),

    /** Passport data page: two lines of 44. */
    TD3(2, 44),
}

/** What the machine-readable zone says, once every check digit passed. */
data class MrzData(
    val format: MrzFormat,
    /** "P", "ID", "I"… */
    val documentCode: String,
    val issuer: String,
    val number: String,
    val surname: String,
    val givenNames: String,
    val birthDate: LocalDate?,
    /** 'M', 'F', or null when the zone leaves it open. */
    val sex: Char?,
    val expiryDate: LocalDate,
    val nationality: String,
) {
    /** "Petar Petrovic": given names first, as people write them. The zone has no diacritics. */
    val holderName: String
        get() = listOf(givenNames, surname).filter { it.isNotBlank() }.joinToString(" ") { Mrz.properCase(it) }
}

/**
 * Finds and checks the machine-readable zone in text read from a picture (SPEC §7.5). Reading
 * mistakes are fixed by what each field may hold (a date has only digits, a country only letters),
 * and the result counts only when all check digits pass: the document number, the dates and the
 * overall one. Pure, so it is tested on the JVM.
 */
object Mrz {

    /** The zone in [lines] (top to bottom, as read), or null when none passes the checks. */
    fun read(lines: List<String>, today: LocalDate): MrzData? {
        val clean = lines.map(::normalize).filter { it.length >= MIN_LINE }
        for (start in clean.indices) {
            for (format in MrzFormat.entries) {
                if (start + format.lines > clean.size) continue
                val block = clean.subList(start, start + format.lines).map { fit(it, format.length) ?: "" }
                if (block.any { it.isEmpty() }) continue
                val data = when (format) {
                    MrzFormat.TD1 -> td1(block, today)
                    MrzFormat.TD3 -> td3(block, today)
                }
                if (data != null) return data
            }
        }
        return null
    }

    /** Whether [lines] hold something that looks like a zone (for "not read, try a sharper picture"). */
    fun looksLikeZone(lines: List<String>): Boolean =
        lines.map(::normalize).count { it.length >= MIN_LINE && it.count { c -> c == '<' } >= MIN_FILLERS } >= 2

    /** The ICAO check digit: weights 7, 3, 1; letters count from 10, fillers as 0. */
    fun checkDigit(text: String): Int = text.foldIndexed(0) { index, sum, char ->
        val value = when (char) {
            in '0'..'9' -> char - '0'
            in 'A'..'Z' -> char - 'A' + 10
            else -> 0
        }
        sum + value * WEIGHTS[index % 3]
    } % 10

    /** "PETROVIC" → "Petrovic", "ANNA MARIA" → "Anna Maria". */
    fun properCase(text: String): String = text.lowercase().split(' ', '-').filter { it.isNotEmpty() }
        .joinToString(" ") { word -> word.replaceFirstChar { it.uppercaseChar() } }

    private fun td1(block: List<String>, today: LocalDate): MrzData? {
        val (l1, l2, l3) = block
        val code = letters(l1.substring(0, 2))
        if (code[0] !in "IAC") return null
        // A number longer than 9 goes on in the optional field, its check digit last (ICAO 9303-5).
        val long = l1[14] == '<'
        val rest = if (long) l1.substring(15).substringBefore('<') else ""
        if (long && rest.length < 2) return null
        val number = l1.substring(5, 14) + rest.dropLast(1)
        val numberCheck = if (long) rest.last() else l1[14]
        val fixedNumber = documentNumber(number, numberCheck) ?: return null
        val birth = digits(l2.substring(0, 6))
        val expiry = digits(l2.substring(8, 14))
        if (!passes(birth, l2[6]) || !passes(expiry, l2[14])) return null
        // The overall check covers the number as fixed, with its check digit read as a digit.
        val fixedL1 = if (long) {
            fixedNumber.take(9) + "<" + fixedNumber.drop(9) + digit(numberCheck) + l1.substring(15 + rest.length)
        } else {
            fixedNumber + digit(numberCheck) + l1.substring(15)
        }
        val upper = fixedL1 + birth + digit(l2[6]) + expiry + digit(l2[14]) + l2.substring(18, 29)
        if (!passes(upper, l2[29])) return null
        val (surname, given) = names(l3)
        return MrzData(
            format = MrzFormat.TD1,
            documentCode = code.trimEnd('<'),
            issuer = letters(l1.substring(2, 5)).trimEnd('<'),
            number = fixedNumber.trimEnd('<'),
            surname = surname,
            givenNames = given,
            birthDate = date(birth, birth = true, today),
            sex = sex(l2[7]),
            expiryDate = date(expiry, birth = false, today) ?: return null,
            nationality = letters(l2.substring(15, 18)).trimEnd('<'),
        )
    }

    private fun td3(block: List<String>, today: LocalDate): MrzData? {
        val (l1, l2) = block
        val code = letters(l1.substring(0, 2))
        if (code[0] != 'P') return null
        val number = l2.substring(0, 9)
        val fixedNumber = documentNumber(number, l2[9]) ?: return null
        val birth = digits(l2.substring(13, 19))
        val expiry = digits(l2.substring(21, 27))
        if (!passes(birth, l2[19]) || !passes(expiry, l2[27])) return null
        val personal = l2.substring(28, 42)
        // An empty personal number may have a filler instead of its check digit.
        val personalCheck = if (personal.all { it == '<' } && l2[42] == '<') '0' else l2[42]
        if (!passes(personal, personalCheck)) return null
        val overall = fixedNumber + digit(l2[9]) + birth + digit(l2[19]) + expiry + digit(l2[27]) + personal + digit(personalCheck)
        if (!passes(overall, l2[43])) return null
        val (surname, given) = names(l1.substring(5))
        return MrzData(
            format = MrzFormat.TD3,
            documentCode = code.trimEnd('<'),
            issuer = letters(l1.substring(2, 5)).trimEnd('<'),
            number = fixedNumber.trimEnd('<'),
            surname = surname,
            givenNames = given,
            birthDate = date(birth, birth = true, today),
            sex = sex(l2[20]),
            expiryDate = date(expiry, birth = false, today) ?: return null,
            nationality = letters(l2.substring(10, 13)).trimEnd('<'),
        )
    }

    /**
     * The document number that passes its check digit. Numbers may mix letters and digits, so
     * look-alikes (0/O, 1/I, 5/S, 8/B…) are tried: first the number as read, then with digits for
     * every look-alike letter, then each mix.
     */
    private fun documentNumber(number: String, check: Char): String? {
        val expected = digit(check).digitToIntOrNull() ?: return null
        if (checkDigit(number) == expected) return number
        val digitsOnly = digits(number)
        if (checkDigit(digitsOnly) == expected) return digitsOnly
        val places = number.indices.filter { number[it] in DIGIT_FOR || number[it] in LETTER_FOR }
        if (places.size > MAX_GUESSES) return null
        val options = places.map { at ->
            val read = number[at]
            listOfNotNull(read, DIGIT_FOR[read], LETTER_FOR[read]).distinct()
        }
        var guesses = listOf("")
        for (at in number.indices) {
            val choices = places.indexOf(at).takeIf { it >= 0 }?.let { options[it] } ?: listOf(number[at])
            guesses = guesses.flatMap { start -> choices.map { start + it } }
        }
        return guesses.firstOrNull { checkDigit(it) == expected }
    }

    private fun passes(field: String, check: Char): Boolean = digit(check).digitToIntOrNull() == checkDigit(field)

    /** "SURNAME<<GIVEN<NAMES<<<" → ("SURNAME", "GIVEN NAMES"). */
    private fun names(field: String): Pair<String, String> {
        val text = letters(field)
        val surname = text.substringBefore("<<").replace('<', ' ').trim()
        val given = text.substringAfter("<<", "").split('<')
            // A run of fillers is often read with a K in it ("<K<<").
            .filter { token -> token.isNotEmpty() && !token.all { it == 'K' } }
            .joinToString(" ")
        return surname to given
    }

    private fun date(text: String, birth: Boolean, today: LocalDate): LocalDate? {
        if (text.any { it !in '0'..'9' }) return null
        val yy = text.substring(0, 2).toInt()
        val century = when {
            !birth -> 2000
            yy > today.year % 100 -> 1900
            else -> 2000
        }
        return try {
            LocalDate.of(century + yy, text.substring(2, 4).toInt(), text.substring(4, 6).toInt())
        } catch (_: DateTimeException) {
            null
        }
    }

    private fun sex(char: Char): Char? = when (char) {
        'M', 'F' -> char
        else -> null
    }

    /**
     * One line as a zone line: capitals, digits and fillers, the way OCR tends to misread them
     * fixed. A filler often comes back as "«" (two of them between two names) or as "K" among
     * other fillers; a K between letters stays a K.
     */
    internal fun normalize(line: String): String {
        val text = line.uppercase()
            .replace(Regex("""(?<=[A-Z])[«»](?=[A-Z])"""), "<<")
            .replace(Regex("""[«»‹›(){}\[\]]"""), "<")
            .filter { it in 'A'..'Z' || it in '0'..'9' || it == '<' }
        // Ks after a filler, up to another filler, the line's end or the check digit after them.
        return FILLER_KS.replace(text) { match -> "<".repeat(match.value.length) }
    }

    /**
     * The line at the exact [length]. Fillers read twice or lost are put right in the longest run
     * of them, where they cannot shift a field that is checked; a line without fillers to fix
     * that way is padded or trimmed at the end.
     */
    private fun fit(line: String, length: Int): String? {
        val extra = line.length - length
        if (extra == 0) return line
        val run = FILLER_RUN.findAll(line).maxByOrNull { it.value.length }
        return when {
            // A long run of fillers is where OCR loses most of them, or reads some twice.
            run != null && abs(extra) <= MAX_FILLERS_FIXED && run.value.length - extra >= 1 ->
                line.replaceRange(run.range, "<".repeat(run.value.length - extra))
            abs(extra) > SLACK -> null
            extra < 0 -> line.padEnd(length, '<')
            line.substring(length).all { it == '<' } -> line.take(length)
            else -> null
        }
    }

    private fun digits(field: String): String = field.map(::digit).joinToString("")

    private fun digit(char: Char): Char = DIGIT_FOR[char] ?: char

    private fun letters(field: String): String = field.map { LETTER_FOR[it] ?: it }.joinToString("")

    private val WEIGHTS = intArrayOf(7, 3, 1)
    private const val MIN_LINE = 26
    private const val MIN_FILLERS = 2
    private const val SLACK = 4
    private const val MAX_FILLERS_FIXED = 16
    private const val MAX_GUESSES = 6
    private val FILLER_KS = Regex("""(?<=<)K+(?=<|\d|$)""")
    private val FILLER_RUN = Regex("<+")

    private val DIGIT_FOR = mapOf(
        'O' to '0', 'Q' to '0', 'D' to '0', 'U' to '0', 'I' to '1', 'L' to '1', 'Z' to '2',
        'S' to '5', 'G' to '6', 'B' to '8', 'T' to '7',
    )
    private val LETTER_FOR = mapOf('0' to 'O', '1' to 'I', '2' to 'Z', '5' to 'S', '6' to 'G', '8' to 'B')
}
