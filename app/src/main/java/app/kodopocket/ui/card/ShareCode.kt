package app.kodopocket.ui.card

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import app.kodopocket.R
import app.kodopocket.domain.Code
import app.kodopocket.domain.CodeFormat
import app.kodopocket.ui.common.BarcodeImage
import app.kodopocket.ui.common.SystemBarIcons
import app.kodopocket.ui.common.rememberBarcode

private val Ink = Color(0xFF111418)
private val InkSoft = Color(0xFF5B6270)

/**
 * The share QR of a card (SPEC §7.6), black on white over the whole till screen, which already
 * keeps full brightness. The other phone scans it in KodoPocket and gets the form filled in.
 */
@Composable
internal fun ShareCode(title: String, text: String, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    SystemBarIcons(dark = true)
    val matrix = rememberBarcode(Code(CodeFormat.QR_CODE, text))
    // Surface also keeps taps from reaching the till screen under it.
    Surface(Modifier.fillMaxSize(), color = Color.White, contentColor = Ink) {
        BoxWithConstraints(Modifier.safeDrawingPadding()) {
            // As big as the screen allows, also on its side, where the texts scroll below.
            val side = min(min(maxWidth - 48.dp, maxHeight - 120.dp), 380.dp).coerceAtLeast(180.dp)
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onClose) {
                        Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.close))
                    }
                    Text(
                        stringResource(R.string.share_title),
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 4.dp)
                            .semantics { heading() },
                    )
                }
                Column(
                    Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Text(
                        title,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                    if (matrix != null) {
                        BarcodeImage(matrix, Modifier.size(side), color = Ink)
                    }
                    Text(
                        stringResource(R.string.share_hint),
                        fontSize = 16.sp,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        stringResource(R.string.share_private),
                        fontSize = 14.sp,
                        color = InkSoft,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}
