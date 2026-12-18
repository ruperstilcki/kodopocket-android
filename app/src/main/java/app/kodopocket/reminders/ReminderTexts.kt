package app.kodopocket.reminders

import android.content.res.Resources
import app.kodopocket.R
import app.kodopocket.domain.Reminder
import app.kodopocket.domain.ReminderUnit

/** How reminders are written (SPEC §11): "2 meseca pre", "ističe za 1 nedelju". */
object ReminderTexts {

    /** "1 nedelja", as in a list; [after] "za" it is "1 nedelju". */
    fun count(resources: Resources, reminder: Reminder, after: Boolean = false): String {
        val plural = when (reminder.unit) {
            ReminderUnit.HOURS -> if (after) R.plurals.reminder_hours_in else R.plurals.reminder_hours
            ReminderUnit.DAYS -> if (after) R.plurals.reminder_days_in else R.plurals.reminder_days
            ReminderUnit.WEEKS -> if (after) R.plurals.reminder_weeks_in else R.plurals.reminder_weeks
            ReminderUnit.MONTHS -> if (after) R.plurals.reminder_months_in else R.plurals.reminder_months
        }
        return resources.getQuantityString(plural, reminder.amount, reminder.amount)
    }

    /** "2 meseca pre". */
    fun before(resources: Resources, reminder: Reminder): String =
        resources.getString(R.string.reminder_before, count(resources, reminder))

    /** "2 meseca, 1 nedelja i 1 dan pre", or "Bez podsetnika" for an empty list. */
    fun summary(resources: Resources, list: List<Reminder>): String {
        if (list.isEmpty()) return resources.getString(R.string.reminders_none)
        val parts = list.map { count(resources, it) }
        val joined = if (parts.size == 1) {
            parts.single()
        } else {
            resources.getString(R.string.list_last, parts.dropLast(1).joinToString(", "), parts.last())
        }
        return resources.getString(R.string.reminder_before, joined)
    }
}
