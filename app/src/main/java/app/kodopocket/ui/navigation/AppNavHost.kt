package app.kodopocket.ui.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import app.kodopocket.ui.edit.EditCardScreen
import app.kodopocket.ui.home.HomeScreen
import app.kodopocket.ui.reorder.ReorderScreen
import app.kodopocket.ui.settings.SettingsScreen

@Composable
fun AppNavHost() {
    val nav = rememberNavController()
    NavHost(navController = nav, startDestination = HomeRoute) {
        composable<HomeRoute> {
            HomeScreen(
                onOpenSettings = { nav.navigate(SettingsRoute) { launchSingleTop = true } },
                onAddManual = { nav.navigate(EditCardRoute()) { launchSingleTop = true } },
                // Until the code screen (Phase 2), a tap opens the form.
                onOpenCard = { nav.navigate(EditCardRoute(it)) { launchSingleTop = true } },
                onEditCard = { nav.navigate(EditCardRoute(it)) { launchSingleTop = true } },
                onReorder = { nav.navigate(ReorderRoute) { launchSingleTop = true } },
            )
        }
        composable<EditCardRoute> { entry ->
            EditCardScreen(cardId = entry.toRoute<EditCardRoute>().id, onDone = { nav.popBackStack() })
        }
        composable<ReorderRoute> {
            ReorderScreen(onBack = { nav.popBackStack() })
        }
        composable<SettingsRoute> {
            SettingsScreen(onBack = { nav.popBackStack() })
        }
    }
}
