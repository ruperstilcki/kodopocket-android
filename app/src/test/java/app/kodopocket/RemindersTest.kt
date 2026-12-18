package app.kodopocket

import app.kodopocket.domain.Alert
import app.kodopocket.domain.Card
import app.kodopocket.domain.CardKind
import app.kodopocket.domain.Reminder
import app.kodopocket.domain.ReminderUnit.DAYS
import app.kodopocket.domain.ReminderUnit.HOURS
import app.kodopocket.domain.ReminderUnit.MONTHS
import app.kodopocket.domain.ReminderUnit.WEEKS
import app.kodopocket.domain.Reminders
import app.kodopocket.domain.RemindersMode
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Expiry reminders (SPEC §11), with made-up documents. */
class RemindersTest {
    private val belgrade = ZoneId.of("Europe/Belgrade")
    private val nine = LocalTime.of(9, 0)

    private fun at(text: String) = LocalDateTime.parse(text).atZone(belgrade)

    @Test
    fun specExampleForAPassport() {
        // SPEC §11.1: valid until 12. 3. 2029., reminders 2 months, 1 week and 1 hour before.
        val expiry = Reminders.expiryMoment(LocalDate.of(2029, 3, 12), nine, belgrade)
        assertEquals(at("2029-01-12T09:00"), Reminder(2, MONTHS).before(expiry))
        assertEquals(at("2029-03-05T09:00"), Reminder(1, WEEKS).before(expiry))
        assertEquals(at("2029-03-12T08:00"), Reminder(1, HOURS).before(expiry))
    }

    @Test
    fun monthsBackFromTheEndOfAMonth() {
        // A bank card valid until 05/29 expires on 31. 5.: three months back there is no 31. 2.
        val may = Reminders.expiryMoment(LocalDate.of(2029, 5, 31), nine, belgrade)
        assertEquals(at("2029-02-28T09:00"), Reminder(3, MONTHS).before(may))
        assertEquals(at("2029-04-30T09:00"), Reminder(1, MONTHS).before(may))
        // A leap year has the 29th.
        val march = Reminders.expiryMoment(LocalDate.of(2028, 3, 31), nine, belgrade)
        assertEquals(at("2028-02-29T09:00"), Reminder(1, MONTHS).before(march))
    }

    @Test
    fun clockChangesKeepTheTimeOfDayButNotHours() {
        // Summer time starts on 25. 3. 2029. at 2:00 in Serbia.
        val expiry = Reminders.expiryMoment(LocalDate.of(2029, 3, 26), nine, belgrade)
        // Days keep 9:00 on both sides of the change...
        assertEquals(at("2029-03-24T09:00"), Reminder(2, DAYS).before(expiry))
        assertEquals(at("2029-03-19T09:00"), Reminder(1, WEEKS).before(expiry))
        // ...hours are real hours: 48 hours before is 8:00 on the old clock.
        assertEquals(at("2029-03-24T08:00"), Reminder(48, HOURS).before(expiry))
        // And back in autumn (28. 10. 2029. at 3:00): 48 hours before is 10:00.
        val autumn = Reminders.expiryMoment(LocalDate.of(2029, 10, 29), nine, belgrade)
        assertEquals(at("2029-10-27T10:00"), Reminder(48, HOURS).before(autumn))
    }

    @Test
    fun aTimeSkippedByTheClockMovesForward() {
        val skipped = Reminders.expiryMoment(LocalDate.of(2029, 3, 25), LocalTime.of(2, 30), belgrade)
        assertEquals(LocalTime.of(3, 30), skipped.toLocalTime())
    }

    @Test
    fun expiredIsTheNextDay() {
        val lastDay = LocalDate.of(2029, 12, 31)
        assertEquals(at("2030-01-01T09:00"), Reminders.expiredMoment(lastDay, nine, belgrade))
    }

    @Test
    fun listsAreStoredAndSorted() {
        val list = listOf(Reminder(1, DAYS), Reminder(2, MONTHS), Reminder(1, WEEKS), Reminder(1, DAYS), Reminder(36, HOURS))
        val sorted = Reminders.sorted(list)
        assertEquals(listOf(Reminder(2, MONTHS), Reminder(1, WEEKS), Reminder(36, HOURS), Reminder(1, DAYS)), sorted)
        assertEquals("2M,1W,36H,1D", Reminders.encode(sorted))
        assertEquals(sorted, Reminders.decode("1D,36H,2M,1W"))
        assertEquals(emptyList<Reminder>(), Reminders.decode(""))
        assertNull(Reminders.decode(null))
        assertNull(Reminders.decode("2X"))
        assertNull(Reminders.decode("0D"))
        assertNull(Reminders.decode("100D"))
    }

    private fun card(mode: RemindersMode = RemindersMode.DEFAULT, time: LocalTime? = null) = Card(
        id = "passport",
        kind = CardKind.PASSPORT,
        title = "Pasoš",
        color = 0,
        expiryDate = LocalDate.of(2029, 3, 12),
        expiryTime = time,
        remindersMode = mode,
    )

    @Test
    fun alertsFollowTheCardsMode() {
        val own = listOf(Reminder(3, DAYS))
        val defaults = Reminders.DEFAULT_LIST
        val byDefault = Reminders.alerts(card(), own, defaults, nine, belgrade)
        assertEquals(4, byDefault.size)
        assertEquals(at("2029-03-13T09:00").toInstant(), byDefault.last().at)
        assertNull(byDefault.last().reminder)

        val custom = Reminders.alerts(card(RemindersMode.CUSTOM, LocalTime.of(18, 30)), own, defaults, nine, belgrade)
        assertEquals(listOf(at("2029-03-09T18:30").toInstant(), at("2029-03-13T18:30").toInstant()), custom.map { it.at })

        assertTrue(Reminders.alerts(card(RemindersMode.OFF), own, defaults, nine, belgrade).isEmpty())
        assertTrue(Reminders.alerts(card().copy(expiryDate = null), own, defaults, nine, belgrade).isEmpty())
    }

    @Test
    fun checkingGivesEachCardItsLatestOnce() {
        val now = Instant.parse("2029-03-12T12:00:00Z")
        val alerts = listOf(
            Alert("a", now.minus(Duration.ofHours(30)), Reminder(1, WEEKS), LocalDate.of(2029, 3, 19)),
            Alert("a", now.minus(Duration.ofHours(3)), Reminder(1, DAYS), LocalDate.of(2029, 3, 13)),
            Alert("a", now.minus(Duration.ofHours(2)), Reminder(2, DAYS), LocalDate.of(2029, 3, 14)),
            Alert("b", now.minus(Duration.ofMinutes(5)), null, LocalDate.of(2029, 3, 11)),
            Alert("c", now.plus(Duration.ofHours(1)), Reminder(1, HOURS), LocalDate.of(2029, 3, 12)),
        )
        // The first check gives nothing; then from the last check.
        assertEquals(now, Reminders.checkFrom(null, now))
        val from = Reminders.checkFrom(now.minus(Duration.ofHours(48)), now)
        // At most a day late: the week's reminder of "a" is too old.
        assertEquals(now.minus(Duration.ofHours(24)), from)
        val due = Reminders.due(alerts, from, now)
        assertEquals(setOf("a", "b"), due.map { it.cardId }.toSet())
        assertEquals(Reminder(2, DAYS), due.first { it.cardId == "a" }.reminder)
        assertEquals(now.plus(Duration.ofHours(1)), Reminders.next(alerts, now))
        // A clock that went back gives nothing twice.
        assertEquals(now, Reminders.checkFrom(now.plus(Duration.ofHours(5)), now))
    }

    @Test
    fun calendarEventsSplitAtFourWeeks() {
        val list = listOf(Reminder(2, MONTHS), Reminder(5, WEEKS), Reminder(4, WEEKS), Reminder(1, DAYS), Reminder(1, HOURS))
        val events = Reminders.calendarEvents(LocalDate.of(2029, 3, 12), nine, list, belgrade)
        val expiry = events.first()
        assertNull(expiry.early)
        assertEquals(at("2029-03-12T09:00"), expiry.start)
        assertEquals(listOf(60, 1440, 40320), expiry.reminderMinutes)
        assertEquals(listOf(Reminder(2, MONTHS), Reminder(5, WEEKS)), events.drop(1).map { it.early })
        assertEquals(at("2029-01-12T09:00"), events[1].start)
        assertEquals(listOf(0), events[1].reminderMinutes)
        assertNull(Reminder(29, DAYS).calendarMinutes)
        assertEquals(28 * 24 * 60, Reminder(28, DAYS).calendarMinutes)

        val off = Reminders.calendarEvents(LocalDate.of(2029, 3, 12), nine, null, belgrade)
        assertEquals(1, off.size)
        assertTrue(off.single().reminderMinutes.isEmpty())
    }
}
