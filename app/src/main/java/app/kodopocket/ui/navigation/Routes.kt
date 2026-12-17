package app.kodopocket.ui.navigation

import kotlinx.serialization.Serializable

@Serializable data object HomeRoute
@Serializable data object SettingsRoute

/** The card form (SPEC §8): a new card when [id] is null. */
@Serializable data class EditCardRoute(val id: String? = null)

/** Manual order of the list (SPEC §9). */
@Serializable data object ReorderRoute
