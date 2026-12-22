package app.kodopocket.ui.navigation

import app.kodopocket.domain.CardKind
import app.kodopocket.domain.CardShare
import app.kodopocket.domain.Code
import app.kodopocket.domain.CodeFormat
import app.kodopocket.domain.SharedCard
import kotlinx.serialization.Serializable

@Serializable data object HomeRoute
@Serializable data object SettingsRoute

/** A card's code, for the till (SPEC §6.3). */
@Serializable data class CardRoute(val id: String)

/**
 * The card form (SPEC §8): a new card when [id] is null, with a scanned code in [format] (a
 * [CodeFormat] name) and [value] when it comes from the camera or a picture, or with a [picture]
 * waiting in the ImageStore when the picture itself is kept as the card. A new document has its
 * [kind] (a [CardKind] name) and, with [scan], opens the document scanner first. A card from
 * another phone comes as the text of its share QR in [shared] (SPEC §7.6).
 */
@Serializable data class EditCardRoute(
    val id: String? = null,
    val format: String? = null,
    val value: String? = null,
    val picture: String? = null,
    val kind: String? = null,
    val scan: Boolean = false,
    val shared: String? = null,
) {
    /** A code from the camera or a picture; a share QR fills the whole form instead. */
    constructor(scanned: Code) : this(
        format = scanned.format.name.takeUnless { CardShare.decode(scanned.value) != null },
        value = scanned.value.takeUnless { CardShare.decode(it) != null },
        shared = scanned.value.takeIf { CardShare.decode(it) != null },
    )

    val sharedCard: SharedCard? get() = shared?.let(CardShare::decode)

    val scanned: Code?
        get() {
            val codeFormat = CodeFormat.entries.firstOrNull { it.name == format } ?: return null
            return value?.let { Code(codeFormat, it) }
        }

    val newKind: CardKind? get() = kind?.let(CardKind::fromName)
}

/** Scanning with the camera (SPEC §7.1). */
@Serializable data object ScanRoute

/** A code from a picture (SPEC §7.2); [uri] is the picture's `content:` address. */
@Serializable data class PictureRoute(val uri: String)

/** Expiry reminders (SPEC §11.1): of a card, or the default list from settings when [id] is null. */
@Serializable data class RemindersRoute(val id: String? = null)

/** Every item with an expiry date and its events in the phone's calendar (SPEC §11.4). */
@Serializable data object CalendarEventsRoute

/** Manual order of the list (SPEC §9). */
@Serializable data object ReorderRoute

/** Export, Auto Backup and import (SPEC §14). */
@Serializable data object BackupRoute

/** Short tips (SPEC §16). */
@Serializable data object HelpRoute

/** Libraries and their licenses (SPEC §16). */
@Serializable data object LicensesRoute

/** Import of a file (SPEC §14.3); [uri] is its `content:` address. */
@Serializable data class ImportRoute(val uri: String)
