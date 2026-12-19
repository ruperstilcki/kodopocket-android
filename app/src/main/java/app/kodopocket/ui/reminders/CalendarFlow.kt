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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kodopocket.AppContainer
import app.kodopocket.R
import app.kodopocket.domain.Card
import app.kodopocket.reminders.PhoneCalendar
import app.kodopocket.ui.common.appContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** "„Lični“ · name@example.com", or the name alone when it is the account (a Google account's main calendar). */
@Composable
fun calendarLabel(choice: PhoneCalendar.Choice): String {
    val name = stringResource(R.string.quoted, calendarName(choice, stringResource(R.string.calendar_this_phone)))
    return calendarAccount(choice)?.let { "$name · $it" } ?: name
}

/**
 * Xiaomi's own calendar on the phone gives the names of its text resources
 * ("calendar_displayname_local", "account_name_local") instead of the texts.
 */
private val RESOURCE_NAME = Regex("[a-z]+(_[a-z]+)+")

private fun readable(text: String): String = if (RESOURCE_NAME.matches(text)) "" else text

/** The calendar's name, its account's when it has none, or [onPhone] for one with neither. */
fun calendarName(choice: PhoneCalendar.Choice, onPhone: String): String =
    readable(choice.name).ifBlank { readable(choice.account) }.ifBlank { onPhone }

/** The account under the name, unless it is the name itself. */
fun calendarAccount(choice: PhoneCalendar.Choice): String? =
    readable(choice.account).takeIf { it.isNotBlank() && !it.equals(readable(choice.name), ignoreCase = true) }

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
                val label = resources.getString(R.string.quoted, calendarName(choice, resources.getString(R.string.calendar_this_phone)))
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

/**
 * Puts [card]'s events in the calendar or takes them out (SPEC §11.4). Taking them out needs the
 * permission as well, or they would stay with nothing to find them by; "Undo" puts them back.
 */
@Composable
fun rememberCalendarToggle(card: Card, snackbar: SnackbarHostState): (on: Boolean) -> Unit {
    val container = appContainer()
    val reminders = container.reminders
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val current by rememberUpdatedState(card)
    val add = rememberAddToCalendar(card, snackbar)
    val needed = stringResource(R.string.calendar_remove_permission)

    fun remove() {
        scope.launch {
            // In the app's scope: leaving the screen does not stop it halfway.
            val id = current.id
            val removed = container.applicationScope.async { reminders.removeFromCalendar(id) }.await()
            if (!removed) {
                snackbar.showSnackbar(needed)
                return@launch
            }
            val result = snackbar.showSnackbar(
                resources.getString(R.string.calendar_removed),
                actionLabel = resources.getString(R.string.undo),
                duration = SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) add()
        }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result.values.isNotEmpty() && result.values.all { it }) remove() else scope.launch { snackbar.showSnackbar(needed) }
    }
    return { on ->
        when {
            on -> add()
            reminders.calendar.allowed -> remove()
            else -> permission.launch(PhoneCalendar.PERMISSIONS)
        }
    }
}

/**
 * "Add to the phone's calendar" with the calendar the events go to, on and off (SPEC §11.4): on a
 * document's screen and on its reminders.
 */
@Composable
fun CalendarSwitch(card: Card, snackbar: SnackbarHostState, modifier: Modifier = Modifier) {
    val container = appContainer()
    val inCalendar by remember(card.id) { container.cards.observeInCalendar(card.id) }.collectAsStateWithLifecycle(initialValue = false)
    val calendarId by container.settings.calendarId.collectAsStateWithLifecycle()
    val calendar by produceState<PhoneCalendar.Choice?>(null, card.id, calendarId, inCalendar) {
        value = container.reminders.calendarOf(card.id)
    }
    val toggle = rememberCalendarToggle(card, snackbar)
    Row(
        modifier
            .fillMaxWidth()
            .toggleable(value = inCalendar, role = Role.Switch, onValueChange = toggle)
            .heightIn(min = 62.dp)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(if (inCalendar) Icons.Rounded.EventAvailable else Icons.Outlined.CalendarMonth, contentDescription = null)
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.calendar_switch), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            Text(
                calendar?.let { calendarLabel(it) } ?: stringResource(R.string.calendar_choose),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = inCalendar, onCheckedChange = null)
    }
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
                            Text(calendarName(choice, stringResource(R.string.calendar_this_phone)), style = MaterialTheme.typography.bodyLarge)
                            calendarAccount(choice)?.let { account ->
                                Text(account, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
