package app.kodopocket.domain

import java.time.YearMonth

/** What the front (or back) of a bank card says; any part may be missing. The CVV is never read. */
data class BankCardRead(val number: String?, val expiry: YearMonth?, val name: String?) {
    val isEmpty: Boolean get() = number == null && expiry == null && name == null
}

/**
 * Finds a bank card's number, expiry and name in text read from a picture (SPEC §7.5): a number of
 * 13 to 19 digits that passes the Luhn check, the latest MM/YY date, and a line of capitals that
 * reads like a name. Pure, so it is tested on the JVM.
 */
object BankCardText {

    fun read(lines: List<String>): BankCardRead = BankCardRead(number(lines), expiry(lines), name(lines))

    private fun number(lines: List<String>): String? {
        // A number may be read on one line or split over two.
        val candidates = lines.map(::numberPart) + lines.zipWithNext { a, b -> numberPart(a) + numberPart(b) }
        return candidates.firstOrNull { BankCards.isValid(it) }
            ?: candidates.firstNotNullOfOrNull { digits -> longestValid(digits) }
    }

    /** The digits of a line made of digit groups, with look-alike letters read as digits. */
    private fun numberPart(line: String): String {
        val groups = line.trim().split(Regex("""\s+""")).filter { it.isNotEmpty() }
        val digitGroups = groups.map { group -> group.map { DIGIT_FOR[it] ?: it }.joinToString("") }
            .filter { group -> group.all { it in '0'..'9' } }
        // Only lines that are mostly a number: not a phone number inside a sentence.
        return if (digitGroups.isNotEmpty() && digitGroups.size * 2 >= groups.size) digitGroups.joinToString("") else ""
    }

    /** A valid number inside a longer run of digits (a group of something else read next to it). */
    private fun longestValid(digits: String): String? {
        if (digits.length <= BankCards.MAX_LENGTH) return null
        for (length in BankCards.MAX_LENGTH downTo BankCards.MIN_LENGTH) {
            for (start in 0..digits.length - length) {
                val part = digits.substring(start, start + length)
                if (BankCards.isValid(part) && BankCards.network(part) != null) return part
            }
        }
        return null
    }

    /** The latest month on the card: "VALID FROM 01/22 THRU 01/27" gives January 2027. */
    private fun expiry(lines: List<String>): YearMonth? = lines.flatMap { line ->
        DATE.findAll(line.replace('O', '0')).mapNotNull { BankCards.parseExpiry(it.value) }.toList()
    }.maxOrNull()

    private fun name(lines: List<String>): String? = lines.map { it.trim().replace(Regex("""\s+"""), " ") }
        .filter { line ->
            val words = line.split(' ')
            line.length in NAME_LENGTH &&
                words.size in 2..4 &&
                line.all { it in 'A'..'Z' || it in "ČĆŠŽĐ .-'" } &&
                words.all { word -> word.any { it.isLetter() } } &&
                words.none { it.trimEnd('.') in NOT_NAMES }
        }
        .lastOrNull()

    private val DATE = Regex("""(?<!\d)(0[1-9]|1[0-2])\s?[/\-]\s?(\d{2}|20\d{2})(?!\d)""")
    private val NAME_LENGTH = 5..26
    private val DIGIT_FOR = mapOf('O' to '0', 'o' to '0', 'D' to '0', 'I' to '1', 'l' to '1', 'S' to '5', 'B' to '8', 'Z' to '2')

    /** Words printed on cards that are not names. */
    private val NOT_NAMES = setOf(
        "VALID", "THRU", "FROM", "UNTIL", "GOOD", "MONTH", "YEAR", "EXPIRES", "END", "MEMBER", "SINCE",
        "DEBIT", "CREDIT", "PREPAID", "BUSINESS", "CORPORATE", "CLASSIC", "GOLD", "PLATINUM", "WORLD",
        "ELITE", "STANDARD", "INFINITE", "SIGNATURE", "ELECTRON", "VISA", "MASTERCARD", "MAESTRO",
        "DINACARD", "AMERICAN", "EXPRESS", "CARD", "KARTICA", "BANK", "BANKA", "INTERNATIONAL",
        "CONTACTLESS", "ONLINE", "PAY", "AUTHORIZED", "NOT", "TRANSFERABLE", "CUSTOMER",
        "SERVICE", "PLUS", "CIRRUS", "DINA", "PREMIUM", "PRIVATE", "YOUNG", "STUDENT",
    )
}
