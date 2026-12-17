package app.kodopocket.security

import android.app.KeyguardManager
import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Whether locked cards are open (SPEC §13). One unlock opens them all while the app is in use and
 * for [GRACE_MILLIS] after it leaves the screen; then they lock again. Kept in memory only, so a
 * restarted app starts locked.
 */
class AppLock(private val clock: () -> Long = System::currentTimeMillis) {

    private val state = MutableStateFlow(false)
    val unlocked: StateFlow<Boolean> = state.asStateFlow()

    private var leftAt: Long? = null

    fun unlock() {
        state.value = true
    }

    fun lock() {
        state.value = false
    }

    /** The app left the screen (another app, the home screen, the screen off). */
    fun left() {
        leftAt = clock()
    }

    /** The app is back: locked cards close again if it was away for longer than the grace time. */
    fun returned() {
        val since = leftAt ?: return
        leftAt = null
        if (clock() - since > GRACE_MILLIS) lock()
    }

    companion object {
        const val GRACE_MILLIS = 60_000L

        /**
         * Whether the phone has a screen lock (PIN, pattern, password; a fingerprint needs one too).
         * Without it a lock in the app protects nothing, so bank cards cannot be added (SPEC §5.1).
         */
        fun phoneIsSecure(context: Context): Boolean =
            context.getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true
    }
}
