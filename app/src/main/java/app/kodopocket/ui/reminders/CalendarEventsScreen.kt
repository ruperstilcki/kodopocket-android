package app.kodopocket.ui.reminders

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kodopocket.R
import app.kodopocket.domain.Card
import app.kodopocket.reminders.PhoneCalendar
import app.kodopocket.ui.common.CardBadge
import app.kodopocket.ui.common.appContainer
import app.kodopocket.ui.common.cardSubtitle
import app.kodopocket.ui.common.formatDate
import app.kodopocket.ui.common.readingSidePadding
import app.kodopocket.ui.common.rememberUnlock
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What waits for the calendar permission. */
private enum class AfterPermission { ADD_ALL, REMOVE_ALL }

/**
 * Every item with an expiry date and whether its events are in the phone's calendar (SPEC §11.4),
 * one by one or all at once. Items without an expiry date, such as a health card, are not listed:
 * they have nothing to put in a calendar. Putting a locked card in asks for the lock first, since
 * its expiry date then shows in the calendar.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalendarEventsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val container = appContainer()
    val reminders = container.reminders
    val all by container.cards.cards.collectAsStateWithLifecycle(initialValue = null)
    val inCalendar by remember { container.cards.observeCardsInCalendar() }.collectAsStateWithLifecycle(initialValue = emptySet())
    val calendarId by container.settings.calendarId.collectAsStateWithLifecycle()
    val calendar by produceState<PhoneCalendar.Choice?>(null, calendarId, inCalendar) {
        value = withContext(Dispatchers.IO) { reminders.chosenCalendar() }
    }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val unlock = rememberUnlock()
    var busy by remember { mutableStateOf(false) }
    var removeAllOpen by rememberSaveable { mutableStateOf(false) }
    var afterPermission by rememberSaveable { mutableStateOf<AfterPermission?>(null) }

    // Events deleted in the calendar app are seen as gone here.
    LaunchedEffect(Unit) { container.applicationScope.launch { runCatching { reminders.checkCalendarLinks() } } }

    val items = all.orEmpty()
        .filter { it.expiryDate != null }
        .sortedWith(compareBy<Card>({ it.expiryDate }, { it.title.lowercase() }))
    val missing by rememberUpdatedState(items.filter { it.id !in inCalendar })
    val present by rememberUpdatedState(items.filter { it.id in inCalendar })

    val title = stringResource(R.string.calendar_events_title)
    val failed = stringResource(R.string.calendar_failed)

    val chooseForAll = rememberCalendarChooser(
        onChosen = { choice ->
            val ids = missing.map { it.id }
            scope.launch {
                busy = true
                // In the app's scope: leaving the screen does not stop it halfway.
                val added = container.applicationScope.async { ids.count { reminders.addToCalendar(it, choice.id) } }.await()
                busy = false
                val label = resources.getString(R.string.quoted, choice.name.ifBlank { choice.account })
                snackbar.showSnackbar(if (added > 0) resources.getQuantityString(R.plurals.calendar_added_count, added, added, label) else failed)
            }
        },
    )

    fun addAll() {
        if (missing.any { it.locked }) unlock(title) { chooseForAll(false) } else chooseForAll(false)
    }

    fun removeAll() {
        val ids = present.map { it.id }
        scope.launch {
            busy = true
            container.applicationScope.async { ids.forEach { reminders.removeFromCalendar(it) } }.await()
            busy = false
            snackbar.showSnackbar(resources.getString(R.string.calendar_removed_all))
        }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        val next = afterPermission
        afterPermission = null
        if (result.values.isNotEmpty() && result.values.all { it }) {
            when (next) {
                AfterPermission.ADD_ALL -> addAll()
                AfterPermission.REMOVE_ALL -> removeAll()
                null -> Unit
            }
        } else {
            scope.launch {
                val answer = snackbar.showSnackbar(
                    resources.getString(R.string.calendar_permission_denied),
                    actionLabel = resources.getString(R.string.settings),
                    duration = SnackbarDuration.Long,
                )
                if (answer == SnackbarResult.ActionPerformed) openAppSettings(context)
            }
        }
    }

    fun withPermission(next: AfterPermission) {
        if (reminders.calendar.allowed) {
            when (next) {
                AfterPermission.ADD_ALL -> addAll()
                AfterPermission.REMOVE_ALL -> removeAll()
            }
        } else {
            afterPermission = next
            permission.launch(PhoneCalendar.PERMISSIONS)
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        if (all == null) return@Scaffold
        LazyColumn(
            contentPadding = PaddingValues(
                start = readingSidePadding(),
                end = readingSidePadding(),
                top = padding.calculateTopPadding() + 4.dp,
                bottom = padding.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "hint") {
                Column(Modifier.padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        stringResource(R.string.calendar_events_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        stringResource(R.string.calendar_events_target, calendar?.let { calendarLabel(it) } ?: stringResource(R.string.settings_calendar_none)),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            if (items.isEmpty()) {
                item(key = "empty") {
                    Text(
                        stringResource(R.string.calendar_events_empty),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(top = 24.dp),
                    )
                }
                return@LazyColumn
            }
            item(key = "actions") {
                Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(
                        onClick = { withPermission(AfterPermission.ADD_ALL) },
                        enabled = !busy && missing.isNotEmpty(),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f),
                    ) { Text(stringResource(R.string.calendar_events_add_all), fontWeight = FontWeight.Bold) }
                    OutlinedButton(
                        onClick = { removeAllOpen = true },
                        enabled = !busy && present.isNotEmpty(),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f),
                    ) { Text(stringResource(R.string.calendar_events_remove_all), fontWeight = FontWeight.Bold) }
                }
            }
            items(items, key = { it.id }) { card ->
                EventsRow(card, on = card.id in inCalendar, enabled = !busy, snackbar = snackbar, unlock = unlock)
            }
        }
    }

    if (removeAllOpen) {
        val count = present.size
        AlertDialog(
            onDismissRequest = { removeAllOpen = false },
            title = { Text(stringResource(R.string.calendar_remove_all_title)) },
            text = { Text(pluralStringResource(R.plurals.calendar_remove_all_text, count, count)) },
            confirmButton = {
                TextButton(onClick = {
                    removeAllOpen = false
                    withPermission(AfterPermission.REMOVE_ALL)
                }) { Text(stringResource(R.string.calendar_remove), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { removeAllOpen = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** One item: its name, kind and expiry date (not of a locked one) and its switch. */
@Composable
private fun EventsRow(
    card: Card,
    on: Boolean,
    enabled: Boolean,
    snackbar: SnackbarHostState,
    unlock: (String, () -> Unit) -> Unit,
) {
    val toggle = rememberCalendarToggle(card, snackbar)
    val lastDay = card.expiryDate ?: return
    val expired = lastDay < LocalDate.now()
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest)) {
        ListItem(
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            leadingContent = { CardBadge(card) },
            headlineContent = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(card.title, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (card.locked) {
                        Icon(Icons.Rounded.Lock, contentDescription = stringResource(R.string.locked), modifier = Modifier.size(16.dp))
                    }
                }
            },
            supportingContent = {
                if (card.locked) {
                    Text(cardSubtitle(card))
                } else {
                    Text(
                        stringResource(R.string.calendar_events_until, cardSubtitle(card), formatDate(lastDay)),
                        color = if (expired) MaterialTheme.colorScheme.error else Color.Unspecified,
                    )
                }
            },
            trailingContent = { Switch(checked = on, onCheckedChange = null, enabled = enabled) },
            modifier = Modifier.toggleable(
                value = on,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = { add ->
                    if (add && card.locked) unlock(card.title) { toggle(true) } else toggle(add)
                },
            ),
        )
    }
}

private fun openAppSettings(context: Context) {
    try {
        context.startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri()))
    } catch (_: ActivityNotFoundException) {
        // A phone without that settings page: nothing to open.
    }
}
