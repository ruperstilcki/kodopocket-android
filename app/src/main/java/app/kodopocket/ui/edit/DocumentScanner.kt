package app.kodopocket.ui.edit

import android.app.Activity
import android.net.Uri
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult

/**
 * Google's document scanner (SPEC §7.4): finds the card's edges, crops it and straightens it, and
 * can take a picture from the gallery too. It runs in Google Play services, so the app needs no
 * camera permission for it. The returned function takes the most pages to scan; [onPages] gets
 * them in order (files in the app's cache), and [onUnavailable] is called on phones without it.
 */
@Composable
fun rememberDocumentScanner(onPages: (List<Uri>) -> Unit, onUnavailable: () -> Unit): (Int) -> Unit {
    val activity = LocalActivity.current
    val pages by rememberUpdatedState(onPages)
    val unavailable by rememberUpdatedState(onUnavailable)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        val scanned = GmsDocumentScanningResult.fromActivityResultIntent(result.data)?.pages.orEmpty()
        if (scanned.isNotEmpty()) pages(scanned.map { it.imageUri })
    }
    return remember(activity, launcher) {
        { limit ->
            if (activity == null) {
                unavailable()
            } else {
                val options = GmsDocumentScannerOptions.Builder()
                    .setGalleryImportAllowed(true)
                    .setPageLimit(limit.coerceAtLeast(1))
                    .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
                    .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
                    .build()
                runCatching {
                    GmsDocumentScanning.getClient(options).getStartScanIntent(activity)
                        .addOnSuccessListener { sender -> launcher.launch(IntentSenderRequest.Builder(sender).build()) }
                        .addOnFailureListener { unavailable() }
                }.onFailure { unavailable() }
            }
        }
    }
}
