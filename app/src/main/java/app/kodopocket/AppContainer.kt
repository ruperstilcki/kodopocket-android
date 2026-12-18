package app.kodopocket

import android.app.Application
import androidx.room.Room
import app.kodopocket.backup.Backups
import app.kodopocket.data.CardRepository
import app.kodopocket.data.ImageStore
import app.kodopocket.data.Settings
import app.kodopocket.data.db.KodoDatabase
import app.kodopocket.reminders.ExpiryReminders
import app.kodopocket.security.AppLock
import app.kodopocket.security.SensitiveClipboard
import app.kodopocket.util.Shortcuts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Manual dependency container; one instance per process, owned by [KodoPocketApp] (SPEC §4.1).
 */
class AppContainer(val application: Application) {

    /** For work that must outlive a screen (saving images, import, rescheduling reminders). */
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val settings = Settings(application)

    val database: KodoDatabase by lazy {
        Room.databaseBuilder(application, KodoDatabase::class.java, KodoDatabase.FILE).build()
    }

    val images by lazy { ImageStore(application.filesDir) }

    /** Expiry notifications and calendar events (SPEC §11); told of every card change. */
    val reminders by lazy { ExpiryReminders(application, database, settings, applicationScope) }

    val cards by lazy { CardRepository(database, images, applicationScope, watcher = reminders) }

    val shortcuts by lazy { Shortcuts(application) }

    /** Export and import (SPEC §14). */
    val backups by lazy { Backups(application, database, images, settings, reminders) }

    /** Locked cards (SPEC §13): open for the app's visit and a minute after. */
    val lock = AppLock()

    val clipboard by lazy { SensitiveClipboard(application, applicationScope) }
}
