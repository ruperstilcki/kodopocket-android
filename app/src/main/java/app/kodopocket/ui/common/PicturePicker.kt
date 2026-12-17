package app.kodopocket.ui.common

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState

/**
 * Opens the system Photo Picker for one picture (SPEC §7.2): no gallery permission, and the app sees
 * only the picture chosen. Where the phone has no picker, Android shows its file chooser instead.
 */
@Composable
fun rememberPicturePicker(onPicture: (Uri) -> Unit): () -> Unit {
    val current by rememberUpdatedState(onPicture)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { current(it) }
    }
    return remember(launcher) {
        {
            runCatching {
                launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
        }
    }
}
