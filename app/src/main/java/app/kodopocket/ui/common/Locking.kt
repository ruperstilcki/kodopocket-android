package app.kodopocket.ui.common

import android.os.Build
import android.view.Window
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.biometric.BiometricManager.Authenticators
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kodopocket.R
import app.kodopocket.security.AppLock
import java.util.WeakHashMap

/**
 * No screenshots, screen recording or picture in the recent apps while this is on the screen
 * (SPEC §13). Counted per window, so two screens passing each other keep it on.
 */
@Composable
fun SecureWindow(enabled: Boolean = true) {
    val activity = LocalActivity.current ?: return
    DisposableEffect(activity, enabled) {
        if (enabled) SecureFlag.add(activity.window)
        onDispose { if (enabled) SecureFlag.remove(activity.window) }
    }
}

private object SecureFlag {
    private val counts = WeakHashMap<Window, Int>()

    fun add(window: Window) {
        val count = counts[window] ?: 0
        if (count == 0) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        counts[window] = count + 1
    }

    fun remove(window: Window) {
        val count = (counts[window] ?: 1) - 1
        counts[window] = count
        if (count <= 0) {
            counts.remove(window)
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
}

/**
 * A locked card's screen (SPEC §13): asks for the fingerprint, face or the phone's PIN before
 * [content] shows, and covers it again when the app locks (it was away for over a minute). With
 * [once], [content] stays once opened (a form keeps what was typed). A phone without a screen
 * lock opens it at once: whoever holds the phone could remove the lock anyway. The window stays
 * secure throughout.
 */
@Composable
fun LockGate(
    locked: Boolean,
    title: String,
    onBack: () -> Unit,
    once: Boolean = false,
    content: @Composable () -> Unit,
) {
    if (!locked) {
        content()
        return
    }
    SecureWindow()
    val context = LocalContext.current
    val lock = appContainer().lock
    val unlocked by lock.unlocked.collectAsStateWithLifecycle()
    val secure = remember { AppLock.phoneIsSecure(context) }
    var opened by rememberSaveable { mutableStateOf(false) }
    if (unlocked || !secure) SideEffect { opened = true }
    if (unlocked || !secure || (once && opened)) {
        content()
        return
    }

    val activity = LocalActivity.current as? FragmentActivity
    var message by remember { mutableStateOf<String?>(null) }
    val promptTitle = stringResource(R.string.unlock_title)
    val ask = {
        message = null
        if (activity != null) {
            authenticate(activity, promptTitle, title, onSuccess = lock::unlock, onError = { message = it })
        }
    }
    // Asked once on arrival; after "Cancel" the button asks again.
    LaunchedEffect(Unit) { ask() }
    LockedScreen(title = title, message = message, onBack = onBack, onUnlock = ask)
}

/**
 * Something done to a locked card away from its screen (SPEC §13), such as putting it in the
 * calendar: runs at once when the app is unlocked or the phone has no screen lock, otherwise after
 * the system's prompt with the card's [title]. Nothing runs when the prompt is cancelled.
 */
@Composable
fun rememberUnlock(): (title: String, action: () -> Unit) -> Unit {
    val context = LocalContext.current
    val activity = LocalActivity.current as? FragmentActivity
    val lock = appContainer().lock
    val promptTitle = stringResource(R.string.unlock_title)
    return remember(activity, promptTitle) {
        { title, action ->
            when {
                lock.unlocked.value || !AppLock.phoneIsSecure(context) -> action()
                activity != null -> authenticate(
                    activity,
                    promptTitle,
                    title,
                    onSuccess = {
                        lock.unlock()
                        action()
                    },
                    onError = {},
                )
            }
        }
    }
}

@Composable
private fun LockedScreen(title: String, message: String?, onBack: () -> Unit, onUnlock: () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding(),
    ) {
        IconButton(onClick = onBack, modifier = Modifier.padding(4.dp)) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back))
        }
        Column(
            Modifier
                .align(Alignment.Center)
                .padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier
                    .size(72.dp)
                    .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            Text(
                message ?: stringResource(R.string.locked_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = if (message != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(4.dp))
            Button(onClick = onUnlock) {
                Icon(Icons.Rounded.Fingerprint, contentDescription = null)
                Spacer(Modifier.size(8.dp))
                Text(stringResource(R.string.unlock))
            }
        }
    }
}

/**
 * The system's prompt: a strong biometric (fingerprint, class 3 face) or the phone's PIN, pattern
 * or password. Android 9 and 10 cannot combine a strong biometric with the PIN, so they allow
 * any biometric the phone offers.
 */
fun authenticate(
    activity: FragmentActivity,
    title: String,
    subtitle: String,
    onSuccess: () -> Unit,
    onError: (String?) -> Unit,
) {
    val authenticators = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Authenticators.BIOMETRIC_STRONG or Authenticators.DEVICE_CREDENTIAL
    } else {
        Authenticators.BIOMETRIC_WEAK or Authenticators.DEVICE_CREDENTIAL
    }
    val info = BiometricPrompt.PromptInfo.Builder()
        .setTitle(title)
        .setSubtitle(subtitle)
        .setAllowedAuthenticators(authenticators)
        .build()
    val prompt = BiometricPrompt(
        activity,
        ContextCompat.getMainExecutor(activity),
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onSuccess()

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                // Cancelling is not an error to show; the screen says what to do.
                val cancelled = errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                    errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON ||
                    errorCode == BiometricPrompt.ERROR_CANCELED
                onError(if (cancelled) null else errString.toString())
            }
        },
    )
    prompt.authenticate(info)
}
