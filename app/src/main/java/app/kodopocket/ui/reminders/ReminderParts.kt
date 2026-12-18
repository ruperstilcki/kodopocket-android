package app.kodopocket.ui.reminders

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.kodopocket.R
import app.kodopocket.domain.Reminder
import app.kodopocket.domain.ReminderUnit
import app.kodopocket.reminders.ReminderTexts
import java.time.LocalTime

/** "2 meseca pre", in the app's language. */
@Composable
fun reminderLabel(reminder: Reminder): String = ReminderTexts.before(LocalResources.current, reminder)

/** "2 meseca, 1 nedelja i 1 dan pre". */
@Composable
fun remindersSummary(list: List<Reminder>): String = ReminderTexts.summary(LocalResources.current, list)

/** One reminder in a list: what, when, and "Remove" for a list that can change. */
@Composable
internal fun ReminderRow(
    label: String,
    detail: String?,
    passed: Boolean = false,
    icon: ImageVector = Icons.Outlined.Notifications,
    onRemove: (() -> Unit)? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .padding(start = 16.dp, end = if (onRemove != null) 4.dp else 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.alpha(if (passed) 0.5f else 1f))
        Column(
            Modifier
                .weight(1f)
                .alpha(if (passed) 0.6f else 1f),
        ) {
            Text(label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            detail?.let {
                val text = if (passed) "$it · ${stringResource(R.string.reminder_passed)}" else it
                Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        onRemove?.let {
            IconButton(onClick = it) {
                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.reminder_remove), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** "[3] [dana pre ▾] [Dodaj]": a new reminder for a list. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AddReminderRow(onAdd: (Reminder) -> Unit, modifier: Modifier = Modifier) {
    var amount by rememberSaveable { mutableStateOf("3") }
    var unit by rememberSaveable { mutableStateOf(ReminderUnit.DAYS) }
    var open by rememberSaveable { mutableStateOf(false) }
    val value = amount.toIntOrNull()?.takeIf { it in 1..Reminder.MAX_AMOUNT }
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedTextField(
            value = amount,
            onValueChange = { text -> amount = text.filter(Char::isDigit).take(2) },
            label = { Text(stringResource(R.string.reminder_amount)) },
            singleLine = true,
            isError = amount.isNotEmpty() && value == null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
            modifier = Modifier.width(88.dp),
        )
        ExposedDropdownMenuBox(expanded = open, onExpandedChange = { open = it }, modifier = Modifier.weight(1f)) {
            OutlinedTextField(
                value = stringResource(unitLabel(unit)),
                onValueChange = {},
                readOnly = true,
                singleLine = true,
                label = { Text(stringResource(R.string.reminder_unit)) },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = open) },
                modifier = Modifier
                    .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                    .fillMaxWidth(),
            )
            ExposedDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                ReminderUnit.entries.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(stringResource(unitLabel(option))) },
                        onClick = {
                            unit = option
                            open = false
                        },
                    )
                }
            }
        }
        Button(onClick = { value?.let { onAdd(Reminder(it, unit)) } }, enabled = value != null) {
            Text(stringResource(R.string.reminder_add))
        }
    }
}

private fun unitLabel(unit: ReminderUnit): Int = when (unit) {
    ReminderUnit.HOURS -> R.string.unit_hours_before
    ReminderUnit.DAYS -> R.string.unit_days_before
    ReminderUnit.WEEKS -> R.string.unit_weeks_before
    ReminderUnit.MONTHS -> R.string.unit_months_before
}

/** The expiry time; [onReset] goes back to the time from settings. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimeDialog(initial: LocalTime, onPick: (LocalTime) -> Unit, onDismiss: () -> Unit, onReset: (() -> Unit)? = null) {
    val context = LocalContext.current
    val state = rememberTimePickerState(initial.hour, initial.minute, is24Hour = DateFormat.is24HourFormat(context))
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.expiry_time)) },
        text = { TimePicker(state) },
        confirmButton = {
            TextButton(onClick = { onPick(LocalTime.of(state.hour, state.minute)) }) { Text(stringResource(R.string.ok)) }
        },
        dismissButton = {
            Row {
                onReset?.let { TextButton(onClick = it) { Text(stringResource(R.string.expiry_time_default)) } }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        },
    )
}
