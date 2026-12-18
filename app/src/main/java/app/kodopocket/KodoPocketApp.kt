package app.kodopocket

import android.app.Application
import kotlinx.coroutines.launch

class KodoPocketApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        AppLocale.applyFirstRunDefault(this, container.settings)
        container.applicationScope.launch {
            runCatching { container.backups.dropLeftovers() }
            runCatching { container.cards.sweepPictures() }
        }
        // What came due while the app was not running, and the next alarm (SPEC §11.3).
        container.applicationScope.launch {
            runCatching { container.reminders.refresh() }
            // Links to calendar events that are gone, or came from another phone in a backup (SPEC §14.1).
            runCatching { container.reminders.checkCalendarLinks() }
        }
    }
}
