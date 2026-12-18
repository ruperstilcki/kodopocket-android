package app.kodopocket.reminders

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.CalendarContract
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import androidx.core.content.ContextCompat
import java.time.Instant
import java.time.ZoneId

/**
 * The phone's calendar (SPEC §11.4), through its content provider: the user's calendars, and
 * events the app writes and deletes. Each call is blocking; with no permission it does nothing.
 *
 * The app's events carry its package and the card (`customAppPackage`, `customAppUri`), and the
 * app deletes only events that do. An event id belongs to one phone: after a backup comes back on
 * another one (SPEC §14.1), a stored id may be someone else's event there, which must stay.
 */
class PhoneCalendar(private val context: Context) {

    /** A calendar the app may write to, e.g. "Lični" on a Google account. */
    data class Choice(val id: Long, val name: String, val account: String, val color: Int)

    /** An event to write: title, start, length and its reminders in minutes before the start. */
    data class NewEvent(val title: String, val start: Instant, val end: Instant, val zone: ZoneId, val reminderMinutes: List<Int>)

    /** An event found by its title, and the card it is marked for, if any. */
    data class Found(val id: Long, val calendarId: Long, val title: String, val start: Instant, val cardUri: String?)

    val allowed: Boolean
        get() = PERMISSIONS.all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }

    /** Visible calendars that take new events, the primary ones first. */
    fun calendars(): List<Choice> {
        if (!allowed) return emptyList()
        val projection = arrayOf(Calendars._ID, Calendars.CALENDAR_DISPLAY_NAME, Calendars.ACCOUNT_NAME, Calendars.CALENDAR_COLOR, Calendars.IS_PRIMARY)
        val where = "${Calendars.VISIBLE} = 1 AND ${Calendars.CALENDAR_ACCESS_LEVEL} >= ${Calendars.CAL_ACCESS_CONTRIBUTOR}"
        return runCatching {
            context.contentResolver.query(Calendars.CONTENT_URI, projection, where, null, null)?.use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        val choice = Choice(
                            id = cursor.getLong(0),
                            name = cursor.getString(1).orEmpty(),
                            account = cursor.getString(2).orEmpty(),
                            color = cursor.getInt(3),
                        )
                        add(choice to (cursor.getInt(4) == 1))
                    }
                }.sortedWith(compareByDescending<Pair<Choice, Boolean>> { it.second }.thenBy { it.first.account }.thenBy { it.first.name })
                    .map { it.first }
            }.orEmpty()
        }.getOrDefault(emptyList())
    }

    fun calendar(id: Long): Choice? = calendars().firstOrNull { it.id == id }

    /** Writes the events of [cardId]; returns their ids, null for one that could not be written. */
    fun insert(calendarId: Long, cardId: String, events: List<NewEvent>): List<Long?> {
        if (!allowed) return events.map { null }
        val resolver = context.contentResolver
        return events.map { event ->
            runCatching {
                val values = ContentValues().apply {
                    put(Events.CALENDAR_ID, calendarId)
                    put(Events.TITLE, event.title)
                    put(Events.DTSTART, event.start.toEpochMilli())
                    put(Events.DTEND, event.end.toEpochMilli())
                    put(Events.EVENT_TIMEZONE, event.zone.id)
                    put(Events.HAS_ALARM, if (event.reminderMinutes.isEmpty()) 0 else 1)
                    put(Events.AVAILABILITY, Events.AVAILABILITY_FREE)
                    put(Events.CUSTOM_APP_PACKAGE, context.packageName)
                    put(Events.CUSTOM_APP_URI, cardUri(cardId))
                }
                val uri = resolver.insert(Events.CONTENT_URI, values) ?: return@runCatching null
                val id = ContentUris.parseId(uri)
                event.reminderMinutes.forEach { minutes ->
                    resolver.insert(
                        CalendarContract.Reminders.CONTENT_URI,
                        ContentValues().apply {
                            put(CalendarContract.Reminders.EVENT_ID, id)
                            put(CalendarContract.Reminders.MINUTES, minutes)
                            put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT)
                        },
                    )
                }
                id
            }.getOrNull()
        }
    }

    /** Deletes those of the events that are the app's; ones already gone (deleted in the calendar) are fine. */
    fun delete(eventIds: List<Long>) {
        if (!allowed) return
        ours(eventIds).forEach { id ->
            runCatching { context.contentResolver.delete(ContentUris.withAppendedId(Events.CONTENT_URI, id), null, null) }
        }
    }

    /** Which of the events are still in the calendar and marked as the app's. */
    fun ours(eventIds: List<Long>): Set<Long> {
        if (!allowed || eventIds.isEmpty()) return emptySet()
        return eventIds.distinct().chunked(MAX_ARGS).flatMap { chunk ->
            val where = "${Events._ID} IN (${chunk.joinToString(",") { "?" }}) AND ${Events.CUSTOM_APP_PACKAGE} = ? AND ${Events.DELETED} = 0"
            val args = chunk.map { it.toString() } + context.packageName
            runCatching {
                context.contentResolver.query(Events.CONTENT_URI, arrayOf(Events._ID), where, args.toTypedArray(), null)?.use { cursor ->
                    buildList { while (cursor.moveToNext()) add(cursor.getLong(0)) }
                }.orEmpty()
            }.getOrDefault(emptyList())
        }.toSet()
    }

    /** Events with one of [titles] that start between [from] and [to], in any calendar. */
    fun find(titles: Collection<String>, from: Instant, to: Instant): List<Found> {
        if (!allowed || titles.isEmpty()) return emptyList()
        val list = titles.distinct().take(MAX_ARGS)
        val where = "${Events.TITLE} IN (${list.joinToString(",") { "?" }}) AND ${Events.DTSTART} >= ? AND ${Events.DTSTART} <= ? AND ${Events.DELETED} = 0"
        val args = list + from.toEpochMilli().toString() + to.toEpochMilli().toString()
        val projection = arrayOf(Events._ID, Events.CALENDAR_ID, Events.TITLE, Events.DTSTART, Events.CUSTOM_APP_URI)
        return runCatching {
            context.contentResolver.query(Events.CONTENT_URI, projection, where, args.toTypedArray(), null)?.use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        add(Found(cursor.getLong(0), cursor.getLong(1), cursor.getString(2).orEmpty(), Instant.ofEpochMilli(cursor.getLong(3)), cursor.getString(4)))
                    }
                }
            }.orEmpty()
        }.getOrDefault(emptyList())
    }

    /** Marks an event found by [find] as the app's, for [cardId]; false when the calendar refused. */
    fun claim(eventId: Long, cardId: String): Boolean {
        if (!allowed) return false
        val values = ContentValues().apply {
            put(Events.CUSTOM_APP_PACKAGE, context.packageName)
            put(Events.CUSTOM_APP_URI, cardUri(cardId))
        }
        return runCatching {
            context.contentResolver.update(ContentUris.withAppendedId(Events.CONTENT_URI, eventId), values, null, null) == 1
        }.getOrDefault(false)
    }

    companion object {
        val PERMISSIONS = arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)

        /** SQLite takes this many `?` in one statement on every Android version. */
        private const val MAX_ARGS = 900

        /** Which card an event belongs to; also what the calendar app may show as the event's source. */
        fun cardUri(cardId: String): String = "kodopocket://card/$cardId"

        /**
         * Without the permission: the calendar app opens with the event filled in and the user saves it
         * (SPEC §11.4); no reminders of ours and no later changes.
         */
        fun insertIntent(title: String, start: Instant, end: Instant): Intent =
            Intent(Intent.ACTION_INSERT, Events.CONTENT_URI)
                .putExtra(Events.TITLE, title)
                .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start.toEpochMilli())
                .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, end.toEpochMilli())
                .putExtra(Events.AVAILABILITY, Events.AVAILABILITY_FREE)
    }
}
