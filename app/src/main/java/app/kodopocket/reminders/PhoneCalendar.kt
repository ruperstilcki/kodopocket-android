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
 */
class PhoneCalendar(private val context: Context) {

    /** A calendar the app may write to, e.g. "Lični" on a Google account. */
    data class Choice(val id: Long, val name: String, val account: String, val color: Int)

    /** An event to write: title, start, length and its reminders in minutes before the start. */
    data class NewEvent(val title: String, val start: Instant, val end: Instant, val zone: ZoneId, val reminderMinutes: List<Int>)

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

    /** Writes the events; returns their ids, null for one that could not be written. */
    fun insert(calendarId: Long, events: List<NewEvent>): List<Long?> {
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

    /** Deletes the events; ones already gone (deleted in the calendar) are fine. */
    fun delete(eventIds: List<Long>) {
        if (!allowed) return
        eventIds.forEach { id ->
            runCatching { context.contentResolver.delete(ContentUris.withAppendedId(Events.CONTENT_URI, id), null, null) }
        }
    }

    companion object {
        val PERMISSIONS = arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)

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
