package app.kodopocket

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kodopocket.data.ThemeMode
import app.kodopocket.ui.navigation.AppNavHost
import app.kodopocket.ui.theme.KodoPocketTheme
import app.kodopocket.util.Shortcuts
import app.kodopocket.util.SyncShortcuts
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow

class MainActivity : ComponentActivity() {

    /** Cards to open, from a shortcut (SPEC §10); kept until the navigation takes them. */
    private val cardRequests = Channel<String>(Channel.CONFLATED)

    // Android 12 and older get the in-app language here; 13+ uses the per-app locale (AppLocale).
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val settings = (application as KodoPocketApp).container.settings
        // Only a fresh start: after rotation or a language change the card is already open.
        if (savedInstanceState == null) openCardFrom(intent)
        setContent {
            val mode by settings.theme.collectAsStateWithLifecycle()
            val dark = when (mode) {
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
            }
            // Status and navigation bar icons follow the app's theme, not only the phone's.
            LaunchedEffect(dark) {
                val style = if (dark) {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                }
                enableEdgeToEdge(style, style)
            }
            KodoPocketTheme(dark) {
                SyncShortcuts()
                AppNavHost(cardRequests = cardRequests.receiveAsFlow())
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openCardFrom(intent)
    }

    private fun openCardFrom(intent: Intent) {
        intent.getStringExtra(Shortcuts.EXTRA_CARD)?.let { cardRequests.trySend(it) }
    }
}
