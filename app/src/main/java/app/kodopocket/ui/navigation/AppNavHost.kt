package app.kodopocket.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.navigation.NavOptionsBuilder
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import app.kodopocket.ui.backup.BackupScreen
import app.kodopocket.ui.backup.ImportScreen
import app.kodopocket.ui.card.CardScreen
import app.kodopocket.ui.edit.EditCardScreen
import app.kodopocket.ui.home.HomeScreen
import app.kodopocket.ui.reminders.CalendarEventsScreen
import app.kodopocket.ui.reminders.RemindersScreen
import app.kodopocket.ui.reorder.ReorderScreen
import app.kodopocket.ui.scan.PictureScreen
import app.kodopocket.ui.scan.ScanScreen
import app.kodopocket.ui.settings.HelpScreen
import app.kodopocket.ui.settings.LicensesScreen
import app.kodopocket.ui.settings.SettingsScreen
import kotlinx.coroutines.flow.Flow

/**
 * The screens. [cardRequests] are cards to open from shortcuts, with the list under them,
 * [pictureRequests] pictures shared with the app ("Share → KodoPocket"), and [importRequests]
 * exported files opened with the app ("Open with → KodoPocket"), and [shareRequests] share QR
 * texts that the phone's own camera opened as `kodopocket://` addresses (SPEC §7.6).
 */
@Composable
fun AppNavHost(
    cardRequests: Flow<String>,
    pictureRequests: Flow<String>,
    importRequests: Flow<String>,
    shareRequests: Flow<String>,
) {
    val nav = rememberNavController()

    LaunchedEffect(nav) {
        cardRequests.collect { id ->
            nav.navigate(CardRoute(id)) {
                popUpTo<HomeRoute>()
                launchSingleTop = true
            }
        }
    }
    // On top of whatever is open: a form left half done is still there after the shared card.
    LaunchedEffect(nav) {
        pictureRequests.collect { uri -> nav.navigate(PictureRoute(uri)) }
    }
    LaunchedEffect(nav) {
        importRequests.collect { uri -> nav.navigate(ImportRoute(uri)) }
    }
    LaunchedEffect(nav) {
        shareRequests.collect { text -> nav.navigate(EditCardRoute(shared = text)) }
    }

    NavHost(navController = nav, startDestination = HomeRoute) {
        composable<HomeRoute> {
            HomeScreen(
                onOpenSettings = { nav.navigate(SettingsRoute) { launchSingleTop = true } },
                onAddManual = { nav.navigate(EditCardRoute()) { launchSingleTop = true } },
                onAddDocument = { kind -> nav.navigate(EditCardRoute(kind = kind.name, scan = true)) { launchSingleTop = true } },
                onScan = { nav.navigate(ScanRoute) { launchSingleTop = true } },
                onPicture = { nav.navigate(PictureRoute(it.toString())) { launchSingleTop = true } },
                onOpenCard = { nav.navigate(CardRoute(it)) { launchSingleTop = true } },
                onEditCard = { nav.navigate(EditCardRoute(it)) { launchSingleTop = true } },
                onReorder = { nav.navigate(ReorderRoute) { launchSingleTop = true } },
                onImport = { nav.navigate(ImportRoute(it.toString())) },
            )
        }
        composable<CardRoute> { entry ->
            CardScreen(
                cardId = entry.toRoute<CardRoute>().id,
                onBack = { nav.popBackStack() },
                onEdit = { nav.navigate(EditCardRoute(it)) { launchSingleTop = true } },
                onReminders = { nav.navigate(RemindersRoute(it)) { launchSingleTop = true } },
            )
        }
        composable<RemindersRoute> { entry ->
            RemindersScreen(cardId = entry.toRoute<RemindersRoute>().id, onBack = { nav.popBackStack() })
        }
        composable<ScanRoute> {
            // The form takes the scanner's place: back from it goes to the list.
            ScanScreen(
                onClose = { nav.popBackStack() },
                onScanned = { code ->
                    nav.navigate(EditCardRoute(code)) { popUpTo<ScanRoute> { inclusive = true } }
                },
                onManual = {
                    nav.navigate(EditCardRoute()) { popUpTo<ScanRoute> { inclusive = true } }
                },
                // The camera is not needed any more.
                onPicture = { uri ->
                    nav.navigate(PictureRoute(uri.toString())) { popUpTo<ScanRoute> { inclusive = true } }
                },
            )
        }
        composable<PictureRoute> { entry ->
            // Like the scanner, the form takes the picture's place.
            val replace: NavOptionsBuilder.() -> Unit = { popUpTo<PictureRoute> { inclusive = true } }
            PictureScreen(
                uri = entry.toRoute<PictureRoute>().uri,
                onClose = { nav.popBackStack() },
                onCode = { code -> nav.navigate(EditCardRoute(code), replace) },
                onManual = { nav.navigate(EditCardRoute(), replace) },
                onKeep = { picture -> nav.navigate(EditCardRoute(picture = picture), replace) },
            )
        }
        composable<EditCardRoute> { entry ->
            val route = entry.toRoute<EditCardRoute>()
            EditCardScreen(
                cardId = route.id,
                scanned = route.scanned,
                picture = route.picture,
                newKind = route.newKind,
                scanFirst = route.scan,
                shared = route.sharedCard,
                onDone = { nav.popBackStack() },
                // Its code screen is gone too; the list shows "Undo".
                onDeleted = { nav.popBackStack<HomeRoute>(inclusive = false) },
            )
        }
        composable<ReorderRoute> {
            ReorderScreen(onBack = { nav.popBackStack() })
        }
        composable<SettingsRoute> {
            SettingsScreen(
                onBack = { nav.popBackStack() },
                onDefaultReminders = { nav.navigate(RemindersRoute()) { launchSingleTop = true } },
                onCalendarEvents = { nav.navigate(CalendarEventsRoute) { launchSingleTop = true } },
                onBackup = { nav.navigate(BackupRoute) { launchSingleTop = true } },
                onHelp = { nav.navigate(HelpRoute) { launchSingleTop = true } },
                onLicenses = { nav.navigate(LicensesRoute) { launchSingleTop = true } },
            )
        }
        composable<HelpRoute> {
            HelpScreen(onBack = { nav.popBackStack() })
        }
        composable<LicensesRoute> {
            LicensesScreen(onBack = { nav.popBackStack() })
        }
        composable<CalendarEventsRoute> {
            CalendarEventsScreen(onBack = { nav.popBackStack() })
        }
        composable<BackupRoute> {
            BackupScreen(
                onBack = { nav.popBackStack() },
                onImport = { uri -> nav.navigate(ImportRoute(uri.toString())) },
            )
        }
        composable<ImportRoute> { entry ->
            ImportScreen(
                uri = entry.toRoute<ImportRoute>().uri,
                onBack = { nav.popBackStack() },
                // The list, with what came in.
                onDone = { nav.popBackStack<HomeRoute>(inclusive = false) },
            )
        }
    }
}
