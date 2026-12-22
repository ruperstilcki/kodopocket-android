package app.kodopocket.ui.settings

import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.kodopocket.R
import app.kodopocket.quick.QuickAccess
import app.kodopocket.quick.QuickAccess.TileResult
import app.kodopocket.ui.common.appContainer
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What the manual steps are about, when the phone cannot add it by itself. */
private enum class Manual { WIDGET, TILE }

/**
 * "Quick access" in settings (SPEC §10, §16): asks the phone to add the widget or the tile, and
 * says how to do it by hand when it cannot or will not.
 */
@Composable
internal fun QuickAccessSettings(snackbar: SnackbarHostState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val shortcuts = appContainer().shortcuts
    var manual by rememberSaveable { mutableStateOf<Manual?>(null) }
    val tileAdded = stringResource(R.string.quick_tile_added)
    val tileThere = stringResource(R.string.quick_tile_there)

    Group {
        ListItem(
            headlineContent = { Text(stringResource(R.string.quick_widget)) },
            supportingContent = { Text(stringResource(R.string.quick_widget_sub)) },
            trailingContent = { Icon(Icons.Rounded.Add, contentDescription = null) },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            modifier = Modifier.clickable {
                val before = QuickAccess.widgetCount(context)
                if (!QuickAccess.requestWidget(context)) {
                    manual = Manual.WIDGET
                } else if (shortcuts.launcherMayIgnore) {
                    // Xiaomi drops the request without a word, as with shortcuts (SPEC §10).
                    scope.launch {
                        delay(WIDGET_WAIT_MILLIS)
                        if (QuickAccess.widgetCount(context) == before) manual = Manual.WIDGET
                    }
                }
            },
        )
        ListItem(
            headlineContent = { Text(stringResource(R.string.quick_tile)) },
            supportingContent = { Text(stringResource(R.string.quick_tile_sub)) },
            trailingContent = { Icon(Icons.Rounded.Add, contentDescription = null) },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            modifier = Modifier.clickable {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    QuickAccess.requestTile(context) { result ->
                        when (result) {
                            TileResult.ADDED -> scope.launch { snackbar.showSnackbar(tileAdded) }
                            TileResult.ALREADY_THERE -> scope.launch { snackbar.showSnackbar(tileThere) }
                            TileResult.DECLINED -> Unit
                            TileResult.FAILED -> manual = Manual.TILE
                        }
                    }
                } else {
                    manual = Manual.TILE
                }
            },
        )
    }

    manual?.let { which ->
        AlertDialog(
            onDismissRequest = { manual = null },
            title = { Text(stringResource(if (which == Manual.WIDGET) R.string.quick_widget else R.string.quick_tile)) },
            text = { Text(stringResource(if (which == Manual.WIDGET) R.string.quick_widget_manual else R.string.quick_tile_manual)) },
            confirmButton = { TextButton(onClick = { manual = null }) { Text(stringResource(R.string.ok)) } },
        )
    }
}

/** Long enough for the launcher's own "Add?" to show; Xiaomi's shows nothing when it is blocked. */
private const val WIDGET_WAIT_MILLIS = 4_000L
