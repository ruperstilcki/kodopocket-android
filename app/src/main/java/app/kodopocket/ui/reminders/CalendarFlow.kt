package app.kodopocket.ui.reminders

import android.content.ActivityNotFoundException
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kodopocket.AppContainer
import app.kodopocket.R
import app.kodopocket.domain.Card
import app.kodopocket.reminders.PhoneCalendar
import app.kodopocket.ui.common.appContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** "„Lični“ · name@example.com", or the name alone when it is the account (a Google account's main calendar). */
@Composable
fun calendarLabel(choice: PhoneCalendar.Choice): String {
    val name = stringResource(R.string.quoted, choice.name.ifBlank { choice.account })
    return if (choice.account.isBlank() || choice.account.equals(choice.name, ignoreCase = true)) name else "$name · ${choice.account}"
}

/**
 * Asks for the calendar permission and which calendar to use (SPEC §11.4). The returned function
 * starts it: with [pick] the user chooses even when a calendar was chosen before. [onChosen] gets
 * the calendar, already kept in settings. [onRefused] runs when the permission is refused or the
 * phone has no calendar to write to; null shows only a message then.
 */
@Composable
fun rememberCalendarChooser(
    onChosen: (PhoneCalendar.Choice) -> Unit,
    onRefused: (() -> Unit)? = null,
): (pick: Boolean) -> Unit {
    val container = appContainer()
    val reminders = container.reminders
    val scope = rememberCoroutineScope()
    val chosen by rememberUpdatedState(onChosen)
    val refused by rememberUpdatedState(onRefused)
    val selected by container.settings.calendarId.collectAsStateWithLifecycle()
    var choices by remember { mutableStateOf<List<PhoneCalendar.Choice>?>(null) }
    var none by remember { mutableStateOf(false) }

    fun proceed(pick: Boolean) {
        scope.launch {
            val current = if (pick) null else withContext(Dispatchers.IO) { reminders.chosenCalendar() }
            if (current != null) {
                chosen(current)
                return@launch
            }
            val list = withContext(Dispatchers.IO) { reminders.calendar.calendars() }
            if (list.isEmpty()) none = true else choices = list
        }
    }

    var pickNext by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result.values.isNotEmpty() && result.values.all { it }) {
            // Cards from a backup waited for this to find their events (SPEC §14.4).
            container.applicationScope.launch { runCatching { reminders.checkCalendarLinks() } }
            proceed(pickNext)
        } else {
            refused?.invoke()
        }
    }

    choices?.let { list ->
        CalendarPicker(
            choices = list,
            selected = selected,
            onPick = { choice ->
                choices = null
                container.settings.setCalendar(choice.id, choice.account, choice.name)
                chosen(choice)
            },
            onDismiss = { choices = null },
        )
    }
    if (none) {
        AlertDialog(
            onDismissRequest = { none = false },
            title = { Text(stringResource(R.string.calendar_none_title)) },
            text = { Text(stringResource(R.string.calendar_none)) },
            confirmButton = {
                val fallback = refused
                if (fallback != null) {
                    TextButton(onClick = {
                        none = false
                        fallback()
                    }) { Text(stringResource(R.string.calendar_open_app)) }
                } else {
                    TextButton(onClick = { none = false }) { Text(stringResource(R.string.ok)) }
                }
            },
            dismissButton = if (refused != null) ({ TextButton(onClick = { none = false }) { Text(stringResource(R.string.cancel)) } }) else null,
        )
    }

    return { pick ->
        if (reminders.calendar.allowed) {
            proceed(pick)
        } else {
            pickNext = pick
            permission.launch(PhoneCalendar.PERMISSIONS)
        }
    }
}

/**
 * "Add to calendar" for [card] (SPEC §11.4): with the permission, its events go into the chosen
 * calendar; without it, the calendar app opens with the expiry event filled in.
 */
@Composable
fun rememberAddToCalendar(card: Card, snackbar: SnackbarHostState): () -> Unit {
    val container = appContainer()
    val reminders = container.reminders
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val current by rememberUpdatedState(card)
    val failed = stringResource(R.string.calendar_failed)
    val noApp = stringResource(R.string.calendar_no_app)

    val choose = rememberCalendarChooser(
        onChosen = { choice ->
            scope.launch {
                val added = reminders.addToCalendar(current.id, choice.id)
                val label = resources.getString(R.string.quoted, choice.name.ifBlank { choice.account })
                snackbar.showSnackbar(if (added) resources.getString(R.string.calendar_added, label) else failed)
            }
        },
        onRefused = {
            scope.launch {
                if (!openInCalendarApp(context, container, current)) snackbar.showSnackbar(noApp)
            }
        },
    )
    return { choose(false) }
}

/** The calendar app with the expiry event filled in; false when there is none. */
private suspend fun openInCalendarApp(context: Context, container: AppContainer, card: Card): Boolean {
    val own = container.cards.reminders(card.id)
    val event = container.reminders.plannedEvents(card, own).firstOrNull() ?: return true
    return try {
        context.startActivity(PhoneCalendar.insertIntent(event.title, event.start, event.end))
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
}

@Composable
private fun CalendarPicker(
    choices: List<PhoneCalendar.Choice>,
    selected: Long?,
    onPick: (PhoneCalendar.Choice) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.calendar_pick_title)) },
        text = {
            Column(Modifier.selectableGroup()) {
                Text(
                    stringResource(R.string.calendar_pick_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                choices.forEach { choice ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .selectable(selected = choice.id == selected, role = Role.RadioButton, onClick = { onPick(choice) })
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        RadioButton(selected = choice.id == selected, onClick = null)
                        Box(
                            Modifier
                                .size(12.dp)
                                .background(Color(choice.color or OPAQUE), CircleShape),
                        )
                        Column(Modifier.weight(1f)) {
                            Text(choice.name.ifBlank { choice.account }, style = MaterialTheme.typography.bodyLarge)
                            if (choice.account.isNotBlank() && !choice.account.equals(choice.name, ignoreCase = true)) {
                                Text(choice.account, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

private const val OPAQUE = 0xFF000000.toInt()
