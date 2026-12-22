package app.kodopocket

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.content.IntentCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kodopocket.data.ThemeMode
import app.kodopocket.domain.CardShare
import app.kodopocket.ui.navigation.AppNavHost
import app.kodopocket.ui.theme.KodoPocketTheme
import app.kodopocket.util.Shortcuts
import app.kodopocket.util.SyncShortcuts
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow

/** The only activity. A FragmentActivity, which the fingerprint prompt needs (SPEC §13). */
class MainActivity : FragmentActivity() {

    /** Cards to open, from a shortcut (SPEC §10); kept until the navigation takes them. */
    private val cardRequests = Channel<String>(Channel.CONFLATED)

    /** Pictures shared with the app ("Share → KodoPocket", SPEC §7.2), as `content:` addresses. */
    private val pictureRequests = Channel<String>(Channel.CONFLATED)

    /** Exported files opened with the app ("Open with → KodoPocket", SPEC §14.3). */
    private val importRequests = Channel<String>(Channel.CONFLATED)

    /** Share QR texts the phone's camera opened as `kodopocket://card?…` (SPEC §7.6). */
    private val shareRequests = Channel<String>(Channel.CONFLATED)

    // Android 12 and older get the in-app language here; 13+ uses the per-app locale (AppLocale).
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val settings = (application as KodoPocketApp).container.settings
        // Only a fresh start: after rotation or a language change the card is already open.
        if (savedInstanceState == null) openFrom(intent)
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
                AppNavHost(
                    cardRequests = cardRequests.receiveAsFlow(),
                    pictureRequests = pictureRequests.receiveAsFlow(),
                    importRequests = importRequests.receiveAsFlow(),
                    shareRequests = shareRequests.receiveAsFlow(),
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        (application as KodoPocketApp).container.lock.returned()
    }

    override fun onStop() {
        super.onStop()
        (application as KodoPocketApp).container.lock.left()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openFrom(intent)
    }

    private fun openFrom(intent: Intent) {
        intent.getStringExtra(Shortcuts.EXTRA_CARD)?.let { cardRequests.trySend(it) }
        sharedPicture(intent)?.let { pictureRequests.trySend(it.toString()) }
        openedFile(intent)?.let { importRequests.trySend(it.toString()) }
        sharedCard(intent)?.let { shareRequests.trySend(it) }
    }

    /**
     * A share QR opened by another app (the camera, a QR reader, a link): only the text, and only
     * when it is a card. Nothing is saved before the user taps Save in the form.
     */
    private fun sharedCard(intent: Intent): String? {
        if (intent.action != Intent.ACTION_VIEW) return null
        val text = intent.dataString?.takeIf { intent.data?.scheme == CardShare.SCHEME } ?: return null
        return text.takeIf { CardShare.decode(it) != null }
    }

    /** A file opened with the app; only `content:`, for the same reason as [sharedPicture]. */
    private fun openedFile(intent: Intent): Uri? {
        if (intent.action != Intent.ACTION_VIEW) return null
        return intent.data?.takeIf { it.scheme == ContentResolver.SCHEME_CONTENT }
    }

    /**
     * The picture another app shares. Only a `content:` address, which comes with permission to
     * read that one picture; a `file:` address could point into this app's own files.
     */
    private fun sharedPicture(intent: Intent): Uri? {
        if (intent.action != Intent.ACTION_SEND || intent.type?.startsWith("image/") != true) return null
        val uri = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
            ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
        return uri?.takeIf { it.scheme == ContentResolver.SCHEME_CONTENT }
    }
}
