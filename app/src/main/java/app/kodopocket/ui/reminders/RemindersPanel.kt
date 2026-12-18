package app.kodopocket.ui.reminders

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kodopocket.R
import app.kodopocket.domain.Card
import app.kodopocket.domain.Reminders
import app.kodopocket.ui.common.appContainer
import app.kodopocket.ui.common.formatMoment
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * A card's reminders on its screen (SPEC §11, §12): the ones still ahead with their moments,
 * "Edit" for the reminders screen, and "Add to calendar". Nothing without an expiry date.
 */
@Composable
fun RemindersPanel(card: Card, snackbar: SnackbarHostState, onEdit: () -> Unit) {
    val lastDay = card.expiryDate ?: return
    val container = appContainer()
    val own by remember(card.id) { container.cards.observeReminders(card.id) }.collectAsStateWithLifecycle(initialValue = emptyList())
    val inCalendar by remember(card.id) { container.cards.observeInCalendar(card.id) }.collectAsStateWithLifecycle(initialValue = false)
    val defaults by container.settings.defaultReminders.collectAsStateWithLifecycle()
    val defaultTime by container.settings.reminderTime.collectAsStateWithLifecycle()
    val addToCalendar = rememberAddToCalendar(card, snackbar)

    val zone = ZoneId.systemDefault()
    val expiry = Reminders.expiryMoment(lastDay, card.expiryTime ?: defaultTime, zone)
    val list = Reminders.listFor(card.remindersMode, own, defaults)
    val now = ZonedDateTime.now(zone)
    val ahead = list.orEmpty().map { it to it.before(expiry) }.filter { it.second > now }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLowest, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(start = 16.dp, end = 6.dp, top = 4.dp, bottom = 12.dp)) {
                Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Notifications, contentDescription = null, modifier = Modifier.size(20.dp))
                    Text(
                        stringResource(R.string.reminders_title),
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 8.dp),
                    )
                    TextButton(onClick = onEdit) { Text(stringResource(R.string.edit), fontWeight = FontWeight.Bold) }
                }
                Column(Modifier.padding(end = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    when {
                        list == null -> Muted(stringResource(R.string.reminders_mode_off))
                        ahead.isEmpty() -> Muted(stringResource(R.string.upcoming_none))
                        else -> ahead.forEach { (reminder, at) ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text(
                                    reminderLabel(reminder),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(formatMoment(at), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
            }
        }
        OutlinedButton(
            onClick = if (inCalendar) onEdit else addToCalendar,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
        ) {
            Icon(
                if (inCalendar) Icons.Rounded.EventAvailable else Icons.Outlined.CalendarMonth,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
            Text(
                stringResource(if (inCalendar) R.string.calendar_in else R.string.calendar_add),
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    }
}

@Composable
private fun Muted(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
