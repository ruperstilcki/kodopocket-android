package app.kodopocket.domain

import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID

/** What a card is (SPEC §5). The names are stored in the database and in backups. */
enum class CardKind {
    LOYALTY, ID_CARD, PASSPORT, DRIVING_LICENSE, BANK_CARD, HEALTH_CARD, OTHER;

    /** Shown under the "Documents" filter; loyalty and other cards are under "Cards". */
    val isDocument: Boolean get() = this != LOYALTY && this != OTHER

    /** Loyalty and other cards open at the till (code first); documents open as a document. */
    val opensAtTill: Boolean get() = !isDocument

    /** A passport has pages; every other kind a front and a back (SPEC §5). */
    val hasPages: Boolean get() = this == PASSPORT

    /** Where the machine-readable zone is (SPEC §7.5): the back of an ID card, a passport's data page. */
    val mrzSide: PictureSide? get() = when (this) {
        ID_CARD -> PictureSide.BACK
        PASSPORT -> PictureSide.PAGE
        else -> null
    }

    /** The color a new card of this kind starts with; the palette's teal for loyalty cards. */
    val defaultColor: Int get() = when (this) {
        LOYALTY -> CardLook.defaultColor
        ID_CARD -> CardLook.palette[7]
        PASSPORT -> CardLook.palette[0]
        DRIVING_LICENSE -> CardLook.palette[11]
        BANK_CARD -> CardLook.palette[9]
        HEALTH_CARD -> CardLook.palette[8]
        OTHER -> CardLook.palette[13]
    }

    companion object {
        fun fromName(name: String?): CardKind = entries.firstOrNull { it.name == name } ?: OTHER
    }
}

/** Which picture of a card: a side of a card, or a page of a passport (`card_images.side`). */
enum class PictureSide {
    FRONT, BACK, PAGE;

    companion object {
        fun fromName(name: String?): PictureSide = entries.firstOrNull { it.name == name } ?: FRONT

        /** A passport may have this many pages in the app. */
        const val MAX_PAGES = 4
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
    /** How many pictures the card has (`card_images`); a card kept as a picture shows its front at the till. */
    val pictures: Int = 0,
) {
    /** The code, or null when the card has none (or a broken one). */
    val code: Code? get() = if (codeFormat != null && !codeValue.isNullOrEmpty()) Code(codeFormat, codeValue) else null

    val hasPicture: Boolean get() = pictures > 0
}

data class Code(val format: CodeFormat, val value: String)
