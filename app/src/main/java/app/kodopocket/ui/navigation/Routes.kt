package app.kodopocket.ui.navigation

import app.kodopocket.domain.Code
import app.kodopocket.domain.CodeFormat
import kotlinx.serialization.Serializable

@Serializable data object HomeRoute
@Serializable data object SettingsRoute

/** A card's code, for the till (SPEC §6.3). */
@Serializable data class CardRoute(val id: String)

/**
 * The card form (SPEC §8): a new card when [id] is null, with a scanned code in [format] (a
 * [CodeFormat] name) and [value] when it comes from the camera.
 */
@Serializable data class EditCardRoute(val id: String? = null, val format: String? = null, val value: String? = null) {
    constructor(scanned: Code) : this(format = scanned.format.name, value = scanned.value)

    val scanned: Code?
        get() {
            val codeFormat = CodeFormat.entries.firstOrNull { it.name == format } ?: return null
            return value?.let { Code(codeFormat, it) }
        }
}

/** Scanning with the camera (SPEC §7.1). */
@Serializable data object ScanRoute

/** Manual order of the list (SPEC §9). */
@Serializable data object ReorderRoute
