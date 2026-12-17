package app.kodopocket.security

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Copying a card number or CVV (SPEC §5.1): marked as sensitive, so Android 13 and newer do not
 * show it in the clipboard preview and keyboards do not suggest it, and cleared after
 * [CLEAR_AFTER_MILLIS]. Something copied later in another app stays: only our own copy is cleared,
 * or the clipboard when the app cannot see what is in it (it is not on the screen).
 */
class SensitiveClipboard(private val context: Context, private val scope: CoroutineScope) {

    private var clearing: Job? = null

    fun copy(label: String, text: String) {
        val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
        val clip = ClipData.newPlainText(label, text)
        clip.description.extras = PersistableBundle().apply {
            putBoolean(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) ClipDescription.EXTRA_IS_SENSITIVE else SENSITIVE_KEY, true)
        }
        clipboard.setPrimaryClip(clip)
        val copiedAt = runCatching { clipboard.primaryClipDescription?.timestamp }.getOrNull()
        clearing?.cancel()
        clearing = scope.launch(Dispatchers.Main) {
            delay(CLEAR_AFTER_MILLIS)
            val now = runCatching { clipboard.primaryClipDescription }.getOrNull()
            val ours = now == null || (now.label == label && (copiedAt == null || now.timestamp == copiedAt))
            if (!ours) return@launch
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                clipboard.clearPrimaryClip()
            } else {
                clipboard.setPrimaryClip(ClipData.newPlainText("", ""))
            }
        }
    }

    companion object {
        const val CLEAR_AFTER_MILLIS = 60_000L

        /** The same flag before Android 13, which some keyboards and clipboard apps already honor. */
        private const val SENSITIVE_KEY = "android.content.extra.IS_SENSITIVE"
    }
}
