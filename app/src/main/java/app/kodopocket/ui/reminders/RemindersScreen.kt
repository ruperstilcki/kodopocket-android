package app.kodopocket.ui.reminders

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.EventBusy
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kodopocket.R
import app.kodopocket.domain.Card
import app.kodopocket.domain.Reminder
import app.kodopocket.domain.Reminders
import app.kodopocket.domain.RemindersMode
import app.kodopocket.reminders.PhoneCalendar
import app.kodopocket.ui.common.LockGate
import app.kodopocket.ui.common.appContainer
import app.kodopocket.ui.common.formatDate
import app.kodopocket.ui.common.formatMoment
import app.kodopocket.ui.common.formatTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The card as loaded; [card] is null once it is deleted. */
private class Loaded(val card: Card?)

/**
 * Expiry reminders (SPEC §11.1): of one card when [cardId] is given, otherwise the default list
 * from settings. Every change is saved at once.
 */
@Composable
fun RemindersScreen(cardId: String?, onBack: () -> Unit) {
    if (cardId == null) DefaultRemindersScreen(onBack) else CardRemindersScreen(cardId, onBack)
}

@Composable
private fun CardRemindersScreen(cardId: String, onBack: () -> Unit) {
    val container = appContainer()
    val repository = container.cards
    val state by remember(cardId) { repository.observe(cardId).map(::Loaded) }.collectAsStateWithLifecycle(initialValue = null)
    val loaded = state ?: return
    val card = loaded.card
    if (card?.expiryDate == null) {
        // Deleted, or the expiry date was taken away.
        LaunchedEffect(Unit) { onBack() }
        return
    }
    LockGate(locked = card.locked, title = card.title, onBack = onBack) {
        CardReminders(card, onBack)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CardReminders(card: Card, onBack: () -> Unit) {
    val container = appContainer()
    val repository = container.cards
    val settings = container.settings
    val own by remember(card.id) { repository.observeReminders(card.id) }.collectAsStateWithLifecycle(initialValue = emptyList())
    val inCalendar by remember(card.id) { repository.observeInCalendar(card.id) }.collectAsStateWithLifecycle(initialValue = false)
    val defaults by settings.defaultReminders.collectAsStateWithLifecycle()
    val defaultTime by settings.reminderTime.collectAsStateWithLifecycle()
    val calendarId by settings.calendarId.collectAsStateWithLifecycle()
    val calendar by produceState<PhoneCalendar.Choice?>(null, calendarId, inCalendar) {
        value = withContext(Dispatchers.IO) { container.reminders.chosenCalendar() }
    }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var timeOpen by rememberSaveable { mutableStateOf(false) }

    val lastDay = card.expiryDate ?: return
    val mode = card.remindersMode
    val time = card.expiryTime ?: defaultTime
    val zone = ZoneId.systemDefault()
    val expiry = Reminders.expiryMoment(lastDay, time, zone)
    val list = Reminders.listFor(mode, own, defaults)

    fun update(newMode: RemindersMode = mode, newOwn: List<Reminder> = own, newTime: LocalTime? = card.expiryTime) {
        scope.launch { repository.setReminders(card.id, newMode, newOwn, newTime) }
    }
    val addToCalendar = rememberAddToCalendar(card, snackbar)

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(R.string.reminders_title))
                        Text(
                            stringResource(R.string.reminders_subtitle, card.title, formatDate(lastDay)),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Panel {
                Column(Modifier.selectableGroup().padding(vertical = 4.dp)) {
                    ModeRow(
                        title = stringResource(R.string.reminders_mode_default),
                        hint = stringResource(R.string.reminders_mode_default_hint, remindersSummary(Reminders.sorted(defaults))),
                        selected = mode == RemindersMode.DEFAULT,
                        onClick = { update(newMode = RemindersMode.DEFAULT) },
                    )
                    ModeRow(
                        title = stringResource(if (card.kind.isDocument) R.string.reminders_mode_custom_document else R.string.reminders_mode_custom_card),
                        hint = stringResource(R.string.reminders_mode_custom_hint),
                        selected = mode == RemindersMode.CUSTOM,
                        // The card's own list starts as a copy of the default one.
                        onClick = { update(newMode = RemindersMode.CUSTOM, newOwn = own.ifEmpty { defaults }) },
                    )
                    ModeRow(
                        title = stringResource(R.string.reminders_mode_off),
                        hint = stringResource(R.string.reminders_mode_off_hint),
                        selected = mode == RemindersMode.OFF,
                        onClick = { update(newMode = RemindersMode.OFF) },
                    )
                }
            }

            if (list == null) {
                Panel {
                    Text(
                        stringResource(R.string.reminders_off_text),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            } else {
                Panel {
                    Column {
                        val now = ZonedDateTime.now(zone)
                        if (list.isEmpty()) {
                            Text(
                                stringResource(R.string.reminders_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                        list.forEach { reminder ->
                            val at = reminder.before(expiry)
                            ReminderRow(
                                label = reminderLabel(reminder),
                                detail = formatMoment(at),
                                passed = at <= now,
                                onRemove = if (mode == RemindersMode.CUSTOM) ({ update(newOwn = own - reminder) }) else null,
                            )
                            HorizontalDivider(Modifier.padding(start = 16.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh)
                        }
                        val expired = Reminders.expiredMoment(lastDay, time, zone)
                        ReminderRow(
                            label = stringResource(R.string.reminder_expired_row),
                            detail = formatMoment(expired),
                            passed = expired <= now,
                            icon = Icons.Outlined.EventBusy,
                        )
                        if (mode == RemindersMode.CUSTOM) {
                            HorizontalDivider(Modifier.padding(start = 16.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh)
                            AddReminderRow(onAdd = { reminder -> if (reminder !in own) update(newOwn = own + reminder) })
                        }
                    }
                }
            }

            Panel {
                Column {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 58.dp)
                            .padding(start = 16.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.expiry_time), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                            Text(stringResource(R.string.expiry_time_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        TextButton(onClick = { timeOpen = true }) {
                            Text(formatTime(time), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }
                    }
                    HorizontalDivider(Modifier.padding(start = 16.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .toggleable(
                                value = inCalendar,
                                role = Role.Switch,
                                onValueChange = { on ->
                                    if (on) addToCalendar() else scope.launch { container.reminders.removeFromCalendar(card.id) }
                                },
                            )
                            .heightIn(min = 62.dp)
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(Icons.Outlined.CalendarMonth, contentDescription = null)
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
            }

            val long = list.orEmpty().filter { it.calendarMinutes == null }
            if (inCalendar && long.isNotEmpty()) {
                val labels = long.map { stringResource(R.string.quoted, reminderLabel(it)) }
                val joined = if (labels.size == 1) labels.single() else stringResource(R.string.list_last, labels.dropLast(1).joinToString(", "), labels.last())
                Text(
                    stringResource(if (labels.size == 1) R.string.calendar_long_one else R.string.calendar_long_many, joined),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
    }

    if (timeOpen) {
        TimeDialog(
            initial = time,
            onPick = {
                timeOpen = false
                update(newTime = it)
            },
            onDismiss = { timeOpen = false },
            onReset = if (card.expiryTime != null) ({
                timeOpen = false
                update(newTime = null)
            }) else null,
        )
    }
}

/** The default list (SPEC §16): for every card that has none of its own. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DefaultRemindersScreen(onBack: () -> Unit) {
    val settings = appContainer().settings
    val list by settings.defaultReminders.collectAsStateWithLifecycle()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.default_reminders_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                stringResource(R.string.default_reminders_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            Panel {
                Column {
                    list.forEach { reminder ->
                        ReminderRow(label = reminderLabel(reminder), detail = null, onRemove = { settings.setDefaultReminders(list - reminder) })
                        HorizontalDivider(Modifier.padding(start = 16.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh)
                    }
                    ReminderRow(label = stringResource(R.string.reminder_expired_row), detail = null, icon = Icons.Outlined.EventBusy)
                    HorizontalDivider(Modifier.padding(start = 16.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh)
                    AddReminderRow(onAdd = { reminder -> if (reminder !in list) settings.setDefaultReminders(list + reminder) })
                }
            }
        }
    }
}

@Composable
private fun ModeRow(title: String, hint: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RadioButton(selected = selected, onClick = null)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            Text(hint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Panel(content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = Modifier.fillMaxWidth(),
        content = content,
    )
}
