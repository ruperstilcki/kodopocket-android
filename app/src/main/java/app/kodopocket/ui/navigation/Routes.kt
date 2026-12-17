package app.kodopocket.ui.navigation

import kotlinx.serialization.Serializable

@Serializable data object HomeRoute
@Serializable data object SettingsRoute

/** A card's code, for the till (SPEC §6.3). */
@Serializable data class CardRoute(val id: String)

/** The card form (SPEC §8): a new card when [id] is null. */
@Serializable data class EditCardRoute(val id: String? = null)

/** Manual order of the list (SPEC §9). */
@Serializable data object ReorderRoute
