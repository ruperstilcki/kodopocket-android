package app.kodopocket

import android.app.Application
import app.kodopocket.data.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Manual dependency container; one instance per process, owned by [KodoPocketApp] (SPEC §4.1).
 * The database, image store, reminders and backup join it in their phases.
 */
class AppContainer(val application: Application) {

    /** For work that must outlive a screen (saving images, import, rescheduling reminders). */
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val settings = Settings(application)
}
