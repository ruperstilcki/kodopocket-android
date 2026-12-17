package app.kodopocket.domain

import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID

/** What a card is (SPEC §5). The names are stored in the database and in backups. */
enum class CardKind {
    LOYALTY, ID_CARD, PASSPORT, DRIVING_LICENSE, BANK_CARD, HEALTH_CARD, OTHER;

    /** Shown under the "Documents" filter; loyalty and other cards are under "Cards". */
    val isDocument: Boolean get() = this != LOYALTY && this != OTHER

    companion object {
        fun fromName(name: String?): CardKind = entries.firstOrNull { it.name == name } ?: OTHER
    }
}

/** Which expiry reminders a card has (SPEC §11.1). */
enum class RemindersMode {
    /** The list from settings. */
    DEFAULT,

    /** The card's own list. */
    CUSTOM,
    OFF;

    companion object {
        fun fromName(name: String?): RemindersMode = entries.firstOrNull { it.name == name } ?: DEFAULT
    }
}

/**
 * One card or document (SPEC §5, §15). [id] is a UUID that stays the same in backups, so an import
 * can tell the same card from a new one. Times are epoch milliseconds.
 */
data class Card(
    val id: String = UUID.randomUUID().toString(),
    val kind: CardKind = CardKind.LOYALTY,
    val title: String,
    /** ARGB. */
    val color: Int,
    val codeFormat: CodeFormat? = null,
    val codeValue: String? = null,
    /** Shown under the code when it differs from [codeValue]. */
    val displayNumber: String? = null,
    val holderName: String? = null,
    /** For a bank card, the whole card number. */
    val documentNumber: String? = null,
    /** CVV, bank cards only. */
    val securityCode: String? = null,
    val issuer: String? = null,
    /** The last day the card is valid. */
    val expiryDate: LocalDate? = null,
    /** Time of day for reminders; null means the time from settings. */
    val expiryTime: LocalTime? = null,
    val remindersMode: RemindersMode = RemindersMode.DEFAULT,
    val note: String? = null,
    val favorite: Boolean = false,
    val locked: Boolean = false,
    /** Position in the manual order (SPEC §9). */
    val sortIndex: Int = 0,
    /** How often the code was opened, for "most used" (SPEC §6.3). */
    val useCount: Int = 0,
    val lastUsedAt: Long? = null,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    /** Whether the card has a picture (`card_images`); a card kept as a picture shows it at the till. */
    val hasPicture: Boolean = false,
) {
    /** The code, or null when the card has none (or a broken one). */
    val code: Code? get() = if (codeFormat != null && !codeValue.isNullOrEmpty()) Code(codeFormat, codeValue) else null
}

data class Code(val format: CodeFormat, val value: String)
