package app.kodopocket.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kodopocket.R

/**
 * "Delete …?" for a card, from the list or its form. A card in the phone's calendar also asks
 * whether its events go too (SPEC §11.4); they go once "Undo" is over.
 */
@Composable
fun DeleteCardDialog(cardId: String, title: String, onConfirm: (removeEvents: Boolean) -> Unit, onDismiss: () -> Unit) {
    val repository = appContainer().cards
    val inCalendar by remember(cardId) { repository.observeInCalendar(cardId) }.collectAsStateWithLifecycle(initialValue = false)
    var removeEvents by rememberSaveable { mutableStateOf(true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.delete_title, title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.delete_text))
                if (inCalendar) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .toggleable(value = removeEvents, role = Role.Checkbox, onValueChange = { removeEvents = it })
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Checkbox(checked = removeEvents, onCheckedChange = null)
                        Text(stringResource(R.string.delete_events), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(inCalendar && removeEvents) }) {
                Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
