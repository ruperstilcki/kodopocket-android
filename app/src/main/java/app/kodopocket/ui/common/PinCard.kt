package app.kodopocket.ui.common

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import app.kodopocket.R
import app.kodopocket.domain.Card
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Puts a card on the home screen (SPEC §10), or null when the launcher cannot take one. Xiaomi's
 * launchers drop the request without a word while the app lacks their own "Home screen shortcuts"
 * permission, which is off for a new app; there the card is looked for a moment later, and a hint
 * with a way to the app's settings appears when it did not arrive.
 */
@Composable
fun rememberPinCard(snackbar: SnackbarHostState): ((Card) -> Unit)? {
    val shortcuts = appContainer().shortcuts
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val failed = stringResource(R.string.pin_failed)
    val blocked = stringResource(R.string.pin_blocked)
    val settings = stringResource(R.string.settings)
    if (!shortcuts.canPin) return null
    return remember(shortcuts, context, scope, failed, blocked, settings) {
        { card ->
            if (!shortcuts.pin(card)) {
                scope.launch { snackbar.showSnackbar(failed) }
            } else if (shortcuts.launcherMayIgnore) {
                scope.launch {
                    delay(2_000)
                    if (!shortcuts.isPinned(card.id)) {
                        val result = snackbar.showSnackbar(blocked, actionLabel = settings, duration = SnackbarDuration.Long)
                        if (result == SnackbarResult.ActionPerformed) openAppSettings(context)
                    }
                }
            }
        }
    }
}

/** The phone's settings page for this app, where its permissions are; nothing on a phone without one. */
fun openAppSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri())
    runCatching { context.startActivity(intent) }
}
