package app.kodopocket.domain

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/** The unit of a reminder; the names are stored in `card_reminders.unit` and in backups. */
enum class ReminderUnit(internal val code: Char, internal val minutes: Long) {
    HOURS('H', 60),
    DAYS('D', 24 * 60),
    WEEKS('W', 7 * 24 * 60),

    /** Only for ordering and the calendar's limit: a month has no fixed length. */
    MONTHS('M', 30 * 24 * 60);

    companion object {
        fun fromName(name: String?): ReminderUnit? = entries.firstOrNull { it.name == name }
    }
}

/** "2 months before" the expiry moment (SPEC §11.1). */
data class Reminder(val amount: Int, val unit: ReminderUnit) {
    init {
        require(amount in 1..MAX_AMOUNT) { "amount $amount" }
    }

    /**
     * The moment of the reminder. Hours are real hours, also across a clock change; days, weeks and
     * months keep the time of day, and a month back from the 31st lands on the month's last day.
     */
    fun before(expiry: ZonedDateTime): ZonedDateTime = when (unit) {
        ReminderUnit.HOURS -> expiry.minusHours(amount.toLong())
        ReminderUnit.DAYS -> expiry.minusDays(amount.toLong())
        ReminderUnit.WEEKS -> expiry.minusWeeks(amount.toLong())
        ReminderUnit.MONTHS -> expiry.minusMonths(amount.toLong())
    }

    /** About how long before; months count as 30 days. Only for ordering. */
    internal val roughMinutes: Long get() = amount * unit.minutes

    /**
     * The minutes of a calendar event's own reminder, or null when it is earlier than the calendar
     * allows (4 weeks) and needs an event of its own (SPEC §11.4). Months always do.
     */
    val calendarMinutes: Int?
        get() = if (unit == ReminderUnit.MONTHS || roughMinutes > Reminders.CALENDAR_MAX_MINUTES) null else roughMinutes.toInt()

    companion object {
        const val MAX_AMOUNT = 99
    }
}

/**
 * A notification due for a card at [at]: a reminder, or "no longer valid" when [reminder] is null.
 * [expiry] is the last valid day, for the notification's text.
 */
data class Alert(val cardId: String, val at: Instant, val reminder: Reminder?, val expiry: LocalDate)

/** An event for the phone's calendar (SPEC §11.4); its title is made where the language is known. */
data class CalendarEvent(
    /** Null for the expiry event itself; the reminder for an event of its own. */
    val early: Reminder?,
    val start: ZonedDateTime,
    /** The event's own reminders, in minutes before its start. */
    val reminderMinutes: List<Int>,
)

/** Expiry reminders (SPEC §11): when they are due and what goes in the calendar. */
object Reminders {
    /** The suggested list in settings: 2 months, 1 week and 1 day before. */
    val DEFAULT_LIST = listOf(Reminder(2, ReminderUnit.MONTHS), Reminder(1, ReminderUnit.WEEKS), Reminder(1, ReminderUnit.DAYS))

    /** The expiry moment is the last valid day at this time, unless settings or the card say otherwise. */
    val DEFAULT_TIME: LocalTime = LocalTime.of(9, 0)

    /** The earliest reminder a calendar event can have: 4 weeks (Google Calendar's limit). */
    const val CALENDAR_MAX_MINUTES = 4 * 7 * 24 * 60

    /** A missed reminder is given at most this late, e.g. after the phone was off (or its clock jumped). */
    val CATCH_UP: Duration = Duration.ofHours(24)

    /** How long a calendar event lasts. */
    val EVENT_LENGTH: Duration = Duration.ofMinutes(30)

    /** Each reminder once, the earliest first. */
    fun sorted(list: List<Reminder>): List<Reminder> = list.distinct().sortedByDescending { it.roughMinutes }

    /** "2M,1W,1D" for settings. */
    fun encode(list: List<Reminder>): String = list.joinToString(",") { "${it.amount}${it.unit.code}" }

    /** The list [encode] made; null when there is none or it is broken. An empty text is an empty list. */
    fun decode(text: String?): List<Reminder>? {
        if (text == null) return null
        if (text.isEmpty()) return emptyList()
        return text.split(',').map { part ->
            val unit = ReminderUnit.entries.firstOrNull { it.code == part.lastOrNull() } ?: return null
            val amount = part.dropLast(1).toIntOrNull()?.takeIf { it in 1..Reminder.MAX_AMOUNT } ?: return null
            Reminder(amount, unit)
        }.let(::sorted)
    }

    /** The last valid day at [time], where the phone is. A time skipped by a clock change moves forward. */
    fun expiryMoment(lastDay: LocalDate, time: LocalTime, zone: ZoneId): ZonedDateTime = lastDay.atTime(time).atZone(zone)

    /** "No longer valid": the day after the last valid day, at the same time. */
    fun expiredMoment(lastDay: LocalDate, time: LocalTime, zone: ZoneId): ZonedDateTime =
        expiryMoment(lastDay.plusDays(1), time, zone)

    /**
     * Every notification of a card, past ones too: one per reminder and "no longer valid". None
     * without an expiry date or with reminders off. [own] is the card's list, [defaults] the list from
     * settings, and [defaultTime] the time from settings.
     */
    fun alerts(card: Card, own: List<Reminder>, defaults: List<Reminder>, defaultTime: LocalTime, zone: ZoneId): List<Alert> {
        val lastDay = card.expiryDate ?: return emptyList()
        val list = listFor(card.remindersMode, own, defaults) ?: return emptyList()
        val time = card.expiryTime ?: defaultTime
        val expiry = expiryMoment(lastDay, time, zone)
        return list.map { Alert(card.id, it.before(expiry).toInstant(), it, lastDay) } +
            Alert(card.id, expiredMoment(lastDay, time, zone).toInstant(), null, lastDay)
    }

    /** The reminders a card has, or null when they are off. */
    fun listFor(mode: RemindersMode, own: List<Reminder>, defaults: List<Reminder>): List<Reminder>? = when (mode) {
        RemindersMode.DEFAULT -> sorted(defaults)
        RemindersMode.CUSTOM -> sorted(own)
        RemindersMode.OFF -> null
    }

    /**
     * Where checking starts: the last check, but no earlier than [CATCH_UP] before now, and never
     * after now (the clock may have gone back). The first check gives nothing.
     */
    fun checkFrom(lastCheck: Instant?, now: Instant): Instant {
        if (lastCheck == null) return now
        return maxOf(minOf(lastCheck, now), now.minus(CATCH_UP))
    }

    /** What is due in (from, to]: for each card only the latest, the others are old news by then. */
    fun due(alerts: List<Alert>, from: Instant, to: Instant): List<Alert> =
        alerts.filter { it.at > from && it.at <= to }
            .groupBy { it.cardId }
            .map { (_, list) -> list.maxBy { it.at } }

    /** When the next one is due, after [now]; null when nothing is left. */
    fun next(alerts: List<Alert>, now: Instant): Instant? = alerts.filter { it.at > now }.minOfOrNull { it.at }

    /**
     * The calendar events of a card (SPEC §11.4): one at the expiry moment with every reminder the
     * calendar allows, and one of its own for each earlier reminder, with a reminder at its start.
     * [list] is null when reminders are off: the expiry event then has none.
     */
    fun calendarEvents(lastDay: LocalDate, time: LocalTime, list: List<Reminder>?, zone: ZoneId): List<CalendarEvent> {
        val expiry = expiryMoment(lastDay, time, zone)
        val reminders = list?.let(::sorted).orEmpty()
        val inline = reminders.mapNotNull { it.calendarMinutes }.distinct().sorted()
        val early = reminders.filter { it.calendarMinutes == null }.map { CalendarEvent(it, it.before(expiry), listOf(0)) }
        return listOf(CalendarEvent(null, expiry, inline)) + early
    }
}
