package app.kodopocket.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.kodopocket.KodoPocketApp
import kotlinx.coroutines.launch

/**
 * The reminder alarm, and the moments it must be set again (SPEC §11.3): the phone started, its
 * clock or time zone changed, or the app was updated. Any of them gives what is due and sets the
 * next alarm.
 */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in ACTIONS) return
        val container = (context.applicationContext as KodoPocketApp).container
        val pending = goAsync()
        container.applicationScope.launch {
            try {
                container.reminders.refresh()
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_ALARM = "app.kodopocket.action.REMINDER_ALARM"

        private val ACTIONS = setOf(
            ACTION_ALARM,
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
        )
    }
}
