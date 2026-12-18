package app.kodopocket.reminders

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.content.edit
import app.kodopocket.AppLocale
import app.kodopocket.R
import app.kodopocket.data.CardWatcher
import app.kodopocket.data.Settings
import app.kodopocket.data.db.CalendarEventEntity
import app.kodopocket.data.db.DeletedCard
import app.kodopocket.data.db.KodoDatabase
import app.kodopocket.data.toCard
import app.kodopocket.data.toReminders
import app.kodopocket.domain.Alert
import app.kodopocket.domain.Card
import app.kodopocket.domain.Reminder
import app.kodopocket.domain.Reminders
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Expiry reminders and calendar events (SPEC §11). One alarm for the whole app, at the next moment
 * any card is due; when it goes off, everything due since the last check is given and the next one
 * is set. The same happens when the app starts, after a restart of the phone, a clock or time zone
 * change and an update, and before and after a card changes.
 */
class ExpiryReminders(
    private val context: Context,
    database: KodoDatabase,
    private val settings: Settings,
    private val scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
) : CardWatcher {
    private val dao = database.cards()
    val notifications = ReminderNotifications(context)
    val calendar = PhoneCalendar(context)

    // When the last check was: this phone's own, not in backups (see backup rules).
    private val prefs = context.getSharedPreferences(ALARMS_FILE, Context.MODE_PRIVATE)
    private val alarmLock = Mutex()
    private val calendarLock = Mutex()

    init {
        // A new default list or time moves every card that uses them.
        scope.launch {
            combine(settings.defaultReminders, settings.reminderTime) { list, time -> list to time }
                .drop(1)
                .collect {
                    refresh()
                    resyncCalendar()
                }
        }
    }

    /** Gives what is due and sets the alarm for the next one. */
    suspend fun refresh() = withContext(Dispatchers.IO) {
        alarmLock.withLock {
            notifications.createChannel()
            val plan = plan()
            deliver(plan)
            schedule(plan)
        }
    }

    override suspend fun beforeChange() = withContext(Dispatchers.IO) {
        alarmLock.withLock { deliver(plan()) }
    }

    override fun saved(cardId: String, new: Boolean, eventsChanged: Boolean) {
        scope.launch {
            refresh()
            if (eventsChanged) syncCalendar(cardId, new)
        }
    }

    override fun listChanged(cardId: String) {
        scope.launch {
            refresh()
            if (dao.get(cardId) == null) notifications.cancel(cardId)
        }
    }

    override fun deleteFinished(deleted: DeletedCard) {
        if (!deleted.removeEvents || deleted.calendarEvents.isEmpty()) return
        scope.launch(Dispatchers.IO) {
            calendarLock.withLock { calendar.delete(deleted.calendarEvents.map { it.eventId }) }
        }
    }

    /** Every card with an expiry date and all its notifications, where the phone is now. */
    private class Plan(val cards: Map<String, Card>, val alerts: List<Alert>)

    private suspend fun plan(): Plan {
        val cards = dao.expiring().map { it.toCard() }
        val own = dao.allReminders().groupBy { it.cardId }
        val defaults = settings.defaultReminders.value
        val time = settings.reminderTime.value
        val zone = ZoneId.systemDefault()
        val alerts = cards.flatMap { Reminders.alerts(it, own[it.id].orEmpty().toReminders(), defaults, time, zone) }
        return Plan(cards.associateBy { it.id }, alerts)
    }

    private fun deliver(plan: Plan) {
        val now = Instant.ofEpochMilli(clock())
        val last = prefs.getLong(KEY_LAST_CHECK, NEVER).takeIf { it != NEVER }?.let(Instant::ofEpochMilli)
        Reminders.due(plan.alerts, Reminders.checkFrom(last, now), now).forEach { alert ->
            plan.cards[alert.cardId]?.let { notifications.show(alert, it) }
        }
        prefs.edit(commit = true) { putLong(KEY_LAST_CHECK, now.toEpochMilli()) }
    }

    /** No permission for exact alarms (SPEC §11.3): the phone may give it up to 10 minutes late. */
    private fun schedule(plan: Plan) {
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        val intent = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, ReminderReceiver::class.java).setAction(ReminderReceiver.ACTION_ALARM),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val next = Reminders.next(plan.alerts, Instant.ofEpochMilli(clock()))
        if (next == null) {
            alarms.cancel(intent)
        } else {
            alarms.setWindow(AlarmManager.RTC_WAKEUP, next.toEpochMilli(), WINDOW_MILLIS, intent)
        }
    }

    // Calendar (SPEC §11.4)

    /** The chosen calendar, if it is still on this phone and the app may write to it. */
    fun chosenCalendar(): PhoneCalendar.Choice? = settings.calendarId.value?.let(calendar::calendar)

    /**
     * Puts the card's events in [calendarId], in place of any it had. False when nothing could be
     * written (no permission, no expiry date, or the calendar refused).
     */
    suspend fun addToCalendar(cardId: String, calendarId: Long): Boolean = withContext(Dispatchers.IO) {
        calendarLock.withLock {
            val card = dao.get(cardId)?.toCard() ?: return@withLock false
            calendar.delete(dao.calendarEvents(cardId).map { it.eventId })
            write(card, calendarId)
        }
    }

    /** Takes the card's events out of the calendar. */
    suspend fun removeFromCalendar(cardId: String) = withContext(Dispatchers.IO) {
        calendarLock.withLock {
            calendar.delete(dao.calendarEvents(cardId).map { it.eventId })
            dao.deleteCalendarEvents(cardId)
        }
    }

    /** The events of the expiry and of reminders earlier than the calendar allows, as for [card]. */
    fun plannedEvents(card: Card, own: List<Reminder>): List<PhoneCalendar.NewEvent> {
        val lastDay = card.expiryDate ?: return emptyList()
        val list = Reminders.listFor(card.remindersMode, own, settings.defaultReminders.value)
        val time = card.expiryTime ?: settings.reminderTime.value
        val zone = ZoneId.systemDefault()
        val resources = AppLocale.localized(context).resources
        val now = Instant.ofEpochMilli(clock())
        return Reminders.calendarEvents(lastDay, time, list, zone)
            // An early event already in the past is of no use.
            .filter { it.early == null || it.start.toInstant() > now }
            .map { event ->
                val title = event.early?.let {
                    resources.getString(R.string.event_early, ReminderTexts.count(resources, it, after = true), card.title)
                } ?: resources.getString(R.string.event_expiry, card.title)
                PhoneCalendar.NewEvent(title, event.start.toInstant(), event.start.plus(Reminders.EVENT_LENGTH).toInstant(), zone, event.reminderMinutes)
            }
    }

    private suspend fun write(card: Card, calendarId: Long): Boolean {
        val events = plannedEvents(card, dao.reminders(card.id).toReminders())
        val ids = calendar.insert(calendarId, events)
        val rows = events.indices.mapNotNull { i ->
            val role = if (i == 0) ROLE_EXPIRY else ROLE_EARLY
            ids[i]?.let { CalendarEventEntity(card.id, calendarId, it, role) }
        }
        dao.replaceCalendarEvents(card.id, rows)
        return rows.isNotEmpty()
    }

    /** After a change: the card's events follow it, and a new card goes in if settings say so. */
    private suspend fun syncCalendar(cardId: String, new: Boolean) = withContext(Dispatchers.IO) {
        calendarLock.withLock {
            val card = dao.get(cardId)?.toCard() ?: return@withLock
            val rows = dao.calendarEvents(cardId)
            if (rows.isEmpty()) {
                if (new && card.expiryDate != null && settings.autoCalendar.value) chosenCalendar()?.let { write(card, it.id) }
                return@withLock
            }
            if (!calendar.allowed) return@withLock
            calendar.delete(rows.map { it.eventId })
            if (card.expiryDate == null) {
                dao.deleteCalendarEvents(cardId)
            } else {
                write(card, chosenCalendar()?.id ?: rows.first().calendarId)
            }
        }
    }

    private suspend fun resyncCalendar() {
        dao.cardsInCalendar().forEach { syncCalendar(it, new = false) }
    }

    companion object {
        private const val ALARMS_FILE = "alarms"
        private const val KEY_LAST_CHECK = "lastCheck"
        private const val NEVER = -1L
        private const val WINDOW_MILLIS = 10 * 60 * 1000L
        const val ROLE_EXPIRY = "EXPIRY"
        const val ROLE_EARLY = "EARLY_REMINDER"
    }
}
