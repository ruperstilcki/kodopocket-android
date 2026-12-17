package app.kodopocket.domain

import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale

/** Card networks the app tells apart by the first digits (SPEC §5.1). */
enum class CardNetwork(val label: String) {
    VISA("Visa"),
    MASTERCARD("Mastercard"),
    MAESTRO("Maestro"),
    DINACARD("DinaCard"),
    AMEX("American Express"),
}

/** Bank card numbers and dates (SPEC §5.1). Pure, so it is tested on the JVM. */
object BankCards {

    const val MIN_LENGTH = 13
    const val MAX_LENGTH = 19

    /** The digits of a typed or read number, without spaces and dashes. */
    fun digits(text: String): String = text.filter { it in '0'..'9' }

    /** The Luhn check digit test that every payment card number passes. */
    fun luhn(digits: String): Boolean {
        if (digits.isEmpty() || digits.any { it !in '0'..'9' }) return false
        var sum = 0
        digits.reversed().forEachIndexed { index, char ->
            var digit = char - '0'
            if (index % 2 == 1) {
                digit *= 2
                if (digit > 9) digit -= 9
            }
            sum += digit
        }
        return sum % 10 == 0
    }

    /** A whole card number: the right length and the Luhn check passes. */
    fun isValid(digits: String): Boolean = digits.length in MIN_LENGTH..MAX_LENGTH && luhn(digits)

    /** The network, from the first digits (enough of them typed); null when unknown. */
    fun network(digits: String): CardNetwork? {
        fun starts(from: Int, to: Int, length: Int): Boolean =
            digits.length >= length && digits.substring(0, length).toInt() in from..to
        return when {
            digits.startsWith("9891") -> CardNetwork.DINACARD
            digits.startsWith("34") || digits.startsWith("37") -> CardNetwork.AMEX
            digits.startsWith("4") -> CardNetwork.VISA
            starts(51, 55, 2) || starts(2221, 2720, 4) -> CardNetwork.MASTERCARD
            digits.startsWith("50") || starts(56, 69, 2) -> CardNetwork.MAESTRO
            else -> null
        }
    }

    /** The number in groups as printed: 4-6-5 for American Express, groups of four for the rest. */
    fun grouped(digits: String): String = group(digits, digits)

    /** "•••• •••• •••• 4821": only the last four digits show, in the same groups. */
    fun masked(digits: String): String {
        if (digits.length <= LAST) return digits
        return group(DOT.toString().repeat(digits.length - LAST) + digits.takeLast(LAST), digits)
    }

    /** [text] cut into the groups that the card number [digits] is printed in. */
    private fun group(text: String, digits: String): String {
        val sizes = if (network(digits) == CardNetwork.AMEX) listOf(4, 6, 5) else List(4) { 4 }
        val groups = mutableListOf<String>()
        var start = 0
        for (size in sizes) {
            if (start >= text.length) break
            groups += text.substring(start, minOf(start + size, text.length))
            start += size
        }
        if (start < text.length) groups += text.substring(start)
        return groups.joinToString(" ")
    }

    /** The last four digits, for the title and the list. */
    fun last(digits: String): String = digits.takeLast(LAST)

    /** "MM/GG" or "MM/GGGG" as typed or read; null when it is not a real month. */
    fun parseExpiry(text: String): YearMonth? {
        val match = EXPIRY.matchEntire(text.trim()) ?: return null
        val month = match.groupValues[1].toInt()
        val yearText = match.groupValues[2]
        if (month !in 1..12) return null
        val year = if (yearText.length == 2) 2000 + yearText.toInt() else yearText.toInt()
        return YearMonth.of(year, month)
    }

    /** A card is valid until the last day of its month. */
    fun lastDay(expiry: YearMonth): LocalDate = expiry.atEndOfMonth()

    /** "12/29" for a card valid through December 2029. */
    fun formatExpiry(date: LocalDate): String = String.format(Locale.ROOT, "%02d/%02d", date.monthValue, date.year % 100)

    /** What the expiry field keeps while typing: digits, with the slash put in after the month. */
    fun typedExpiry(text: String): String {
        val digits = digits(text).take(4)
        return if (digits.length > 2) digits.substring(0, 2) + "/" + digits.substring(2) else digits
    }

    private const val LAST = 4
    private const val DOT = '•'
    private val EXPIRY = Regex("""(\d{1,2})\s*[/.\-]\s*(\d{2}|\d{4})""")
}
