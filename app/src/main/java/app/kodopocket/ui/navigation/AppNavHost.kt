package app.kodopocket.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import app.kodopocket.ui.card.CardScreen
import app.kodopocket.ui.edit.EditCardScreen
import app.kodopocket.ui.home.HomeScreen
import app.kodopocket.ui.reorder.ReorderScreen
import app.kodopocket.ui.settings.SettingsScreen
import kotlinx.coroutines.flow.Flow

/** The screens. [cardRequests] are cards to open from shortcuts, with the list under them. */
@Composable
fun AppNavHost(cardRequests: Flow<String>) {
    val nav = rememberNavController()

    LaunchedEffect(nav) {
        cardRequests.collect { id ->
            nav.navigate(CardRoute(id)) {
                popUpTo<HomeRoute>()
                launchSingleTop = true
            }
        }
    }

    NavHost(navController = nav, startDestination = HomeRoute) {
        composable<HomeRoute> {
            HomeScreen(
                onOpenSettings = { nav.navigate(SettingsRoute) { launchSingleTop = true } },
                onAddManual = { nav.navigate(EditCardRoute()) { launchSingleTop = true } },
                onOpenCard = { nav.navigate(CardRoute(it)) { launchSingleTop = true } },
                onEditCard = { nav.navigate(EditCardRoute(it)) { launchSingleTop = true } },
                onReorder = { nav.navigate(ReorderRoute) { launchSingleTop = true } },
            )
        }
        composable<CardRoute> { entry ->
            CardScreen(
                cardId = entry.toRoute<CardRoute>().id,
                onBack = { nav.popBackStack() },
                onEdit = { nav.navigate(EditCardRoute(it)) { launchSingleTop = true } },
            )
        }
        composable<EditCardRoute> { entry ->
            EditCardScreen(
                cardId = entry.toRoute<EditCardRoute>().id,
                onDone = { nav.popBackStack() },
                // Its code screen is gone too; the list shows "Undo".
                onDeleted = { nav.popBackStack<HomeRoute>(inclusive = false) },
            )
        }
        composable<ReorderRoute> {
            ReorderScreen(onBack = { nav.popBackStack() })
        }
        composable<SettingsRoute> {
            SettingsScreen(onBack = { nav.popBackStack() })
        }
    }
}
