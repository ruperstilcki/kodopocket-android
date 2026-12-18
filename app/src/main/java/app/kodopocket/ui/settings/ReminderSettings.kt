package app.kodopocket.ui.settings

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kodopocket.R
import app.kodopocket.reminders.PhoneCalendar
import app.kodopocket.ui.common.appContainer
import app.kodopocket.ui.common.formatTime
import app.kodopocket.ui.reminders.TimeDialog
import app.kodopocket.ui.reminders.calendarLabel
import app.kodopocket.ui.reminders.rememberCalendarChooser
import app.kodopocket.ui.reminders.remindersSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Reminders in settings (SPEC §16): the default list, the expiry time, the calendar, adding to it
 * on its own and what is in it, whether notifications can come, and how to keep battery saving
 * from holding them.
 */
@Composable
internal fun ReminderSettings(onDefaultReminders: () -> Unit, onCalendarEvents: () -> Unit) {
    val context = LocalContext.current
    val container = appContainer()
    val settings = container.settings
    val reminders = container.reminders
    val defaults by settings.defaultReminders.collectAsStateWithLifecycle()
    val time by settings.reminderTime.collectAsStateWithLifecycle()
    val calendarId by settings.calendarId.collectAsStateWithLifecycle()
    val auto by settings.autoCalendar.collectAsStateWithLifecycle()
    val cards by container.cards.cards.collectAsStateWithLifecycle(initialValue = emptyList())
    val inCalendar by remember { container.cards.observeCardsInCalendar() }.collectAsStateWithLifecycle(initialValue = emptySet())
    val expiring = cards.filter { it.expiryDate != null }
    // Again on return: the permission may have been given in the phone's settings.
    var checked by remember { mutableIntStateOf(0) }
    val calendar by produceState<PhoneCalendar.Choice?>(null, calendarId, checked) {
        value = withContext(Dispatchers.IO) { reminders.chosenCalendar() }
    }
    var notificationsOn by remember { mutableStateOf(reminders.notifications.allowed) }
    LifecycleResumeEffect(Unit) {
        notificationsOn = reminders.notifications.allowed
        checked++
        onPauseOrDispose {}
    }
    var timeOpen by rememberSaveable { mutableStateOf(false) }
    var batteryOpen by rememberSaveable { mutableStateOf(false) }
    var autoAfterChoice by rememberSaveable { mutableStateOf(false) }

    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        notificationsOn = reminders.notifications.allowed
    }
    val chooseCalendar = rememberCalendarChooser(
        onChosen = {
            checked++
            if (autoAfterChoice) settings.setAutoCalendar(true)
            autoAfterChoice = false
        },
    )

    Group {
        Row(
            title = stringResource(R.string.default_reminders_title),
            hint = remindersSummary(defaults),
            onClick = onDefaultReminders,
        )
        ListItem(
            headlineContent = { Text(stringResource(R.string.expiry_time)) },
            supportingContent = { Text(stringResource(R.string.expiry_time_hint)) },
            trailingContent = { Text(formatTime(time), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary) },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            modifier = Modifier.clickable { timeOpen = true },
        )
        Row(
            title = stringResource(R.string.settings_calendar),
            hint = calendar?.let { calendarLabel(it) } ?: stringResource(R.string.settings_calendar_none),
            onClick = { chooseCalendar(true) },
        )
        ListItem(
            headlineContent = { Text(stringResource(R.string.settings_auto_calendar)) },
            supportingContent = { Text(stringResource(R.string.settings_auto_calendar_hint)) },
            trailingContent = { Switch(checked = auto, onCheckedChange = null) },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            modifier = Modifier.toggleable(
                value = auto,
                role = Role.Switch,
                onValueChange = { on ->
                    when {
                        !on -> settings.setAutoCalendar(false)
                        calendar != null -> settings.setAutoCalendar(true)
                        // A calendar first; the switch turns on once one is chosen.
                        else -> {
                            autoAfterChoice = true
                            chooseCalendar(false)
                        }
                    }
                },
            ),
        )
        Row(
            title = stringResource(R.string.calendar_events_title),
            hint = if (expiring.isEmpty()) {
                stringResource(R.string.calendar_events_empty)
            } else {
                pluralStringResource(R.plurals.calendar_events_count, expiring.size, expiring.count { it.id in inCalendar }, expiring.size)
            },
            onClick = onCalendarEvents,
        )
        Row(
            title = stringResource(R.string.settings_notifications),
            hint = stringResource(if (notificationsOn) R.string.settings_notifications_on else R.string.settings_notifications_off),
            onClick = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notificationsOn && !settings.notificationsAsked) {
                    settings.notificationsAsked = true
                    askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    openNotificationSettings(context)
                }
            },
        )
        Row(
            title = stringResource(R.string.settings_battery),
            hint = stringResource(R.string.settings_battery_hint),
            onClick = { batteryOpen = true },
        )
    }

    if (timeOpen) {
        TimeDialog(
            initial = time,
            onPick = {
                timeOpen = false
                settings.setReminderTime(it)
            },
            onDismiss = { timeOpen = false },
        )
    }
    if (batteryOpen) BatteryDialog(onDismiss = { batteryOpen = false })
}

@Composable
private fun Row(title: String, hint: String, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(hint) },
        trailingContent = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(onClick = onClick),
    )
}

/** Battery saving that holds alarms back (SPEC §11.3), for the makers that do it most. */
@Composable
private fun BatteryDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.battery_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.battery_text))
                listOf(R.string.battery_general, R.string.battery_xiaomi, R.string.battery_samsung, R.string.battery_huawei).forEach {
                    Text(stringResource(it), style = MaterialTheme.typography.bodyMedium)
                }
                Text(stringResource(R.string.battery_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                open(context, Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri()))
            }) { Text(stringResource(R.string.battery_open)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
    )
}

private fun openNotificationSettings(context: Context) = open(
    context,
    Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName),
)

private fun open(context: Context, intent: Intent) {
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        // A phone without that settings page: nothing to open.
    }
}
