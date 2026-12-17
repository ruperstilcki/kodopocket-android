package app.kodopocket

import android.app.Application
import androidx.room.Room
import app.kodopocket.data.CardRepository
import app.kodopocket.data.Settings
import app.kodopocket.data.db.KodoDatabase
import app.kodopocket.util.Shortcuts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Manual dependency container; one instance per process, owned by [KodoPocketApp] (SPEC §4.1).
 * The image store, reminders and backup join it in their phases.
 */
class AppContainer(val application: Application) {

    /** For work that must outlive a screen (saving images, import, rescheduling reminders). */
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val settings = Settings(application)

    val database: KodoDatabase by lazy {
        Room.databaseBuilder(application, KodoDatabase::class.java, KodoDatabase.FILE).build()
    }

    val cards by lazy { CardRepository(database) }

    val shortcuts by lazy { Shortcuts(application) }
}
