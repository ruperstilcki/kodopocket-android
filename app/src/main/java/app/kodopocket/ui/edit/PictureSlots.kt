package app.kodopocket.ui.edit

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.kodopocket.R
import app.kodopocket.data.PictureSlot
import app.kodopocket.domain.CardKind
import app.kodopocket.domain.PictureSide
import app.kodopocket.scan.CropBox
import app.kodopocket.ui.common.CARD_RATIO
import app.kodopocket.ui.common.SystemBarIcons
import app.kodopocket.ui.common.appContainer
import app.kodopocket.ui.common.loadPicture
import app.kodopocket.ui.scan.BarButton
import app.kodopocket.ui.scan.CropView
import app.kodopocket.ui.scan.Hint
import app.kodopocket.ui.scan.Night
import app.kodopocket.ui.scan.ScanLayout
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Where the next scanned pages go: [ALL] fills the front and then the back (or adds passport
 * pages), the others one side, or the page at [index]. Kept as text in saved state, as the scanner
 * answers after the form may have been recreated.
 */
internal data class ScanTarget(val side: PictureSide?, val index: Int? = null) {
    val key: String get() = "${side?.name ?: "ALL"}:${index ?: ""}"

    /** How many pages the scanner may take for this target. */
    fun pageLimit(kind: CardKind, pages: Int): Int = when {
        side == null && kind.hasPages -> PictureSide.MAX_PAGES - pages
        side == null -> 2
        else -> 1
    }

    companion object {
        val ALL = ScanTarget(null)

        fun fromKey(key: String): ScanTarget {
            val (side, index) = key.split(':')
            return ScanTarget(if (side == "ALL") null else PictureSide.fromName(side), index.toIntOrNull())
        }
    }
}

/**
 * [slots] with the [name]d picture put where [target] says; [nth] is its place among the pages
 * scanned at once. Returns the new list and the picture it replaced, if any.
 */
internal fun placePicture(
    slots: List<PictureSlot>,
    kind: CardKind,
    target: ScanTarget,
    nth: Int,
    name: String,
): Pair<List<PictureSlot>, PictureSlot?> {
    val new = { side: PictureSide -> PictureSlot(side, name, waiting = true) }
    if (kind.hasPages) {
        val index = target.index
        if (index != null && nth == 0 && index < slots.size) {
            return slots.toMutableList().also { it[index] = new(PictureSide.PAGE) } to slots[index]
        }
        if (slots.size >= PictureSide.MAX_PAGES) return slots to null
        return slots + new(PictureSide.PAGE) to null
    }
    val side = target.side ?: if (nth == 0) PictureSide.FRONT else PictureSide.BACK
    val old = slots.firstOrNull { it.side == side }
    val others = slots.filter { it.side != side }
    // The front stays first.
    val placed = if (side == PictureSide.FRONT) listOf(new(side)) + others else others + new(side)
    return placed to old
}

/** The file behind a slot: a waiting picture or one of the card's own. Blocking. */
@Composable
internal fun slotFile(slot: PictureSlot): File? {
    val container = appContainer()
    return produceState<File?>(null, slot) {
        value = withContext(Dispatchers.IO) {
            if (slot.waiting) container.images.waiting(slot.name) else container.cards.pictureFile(slot.name)
        }
    }.value
}

/**
 * The card's pictures in the form: front and back side by side, or a passport's pages. An empty
 * side scans that side; a full one has "Scan again" and "Remove".
 */
@Composable
internal fun PictureSlots(
    kind: CardKind,
    slots: List<PictureSlot>,
    title: String,
    busy: Boolean,
    onScan: (ScanTarget) -> Unit,
    onRemove: (PictureSlot) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (kind.hasPages) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                slots.forEachIndexed { index, slot ->
                    SlotTile(
                        label = stringResource(R.string.passport_page, index + 1),
                        slot = slot,
                        onScan = { onScan(ScanTarget(PictureSide.PAGE, index)) },
                        onRemove = { onRemove(slot) },
                        modifier = Modifier.width(150.dp),
                    )
                }
                if (slots.size < PictureSide.MAX_PAGES) {
                    SlotTile(
                        label = stringResource(if (slots.isEmpty()) R.string.passport_data_page else R.string.passport_add_page),
                        slot = null,
                        busy = busy,
                        adding = slots.isNotEmpty(),
                        onScan = { onScan(ScanTarget.ALL) },
                        onRemove = {},
                        modifier = Modifier.width(150.dp),
                    )
                }
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(PictureSide.FRONT to R.string.side_front, PictureSide.BACK to R.string.side_back).forEach { (side, label) ->
                    val slot = slots.firstOrNull { it.side == side }
                    SlotTile(
                        label = stringResource(label),
                        slot = slot,
                        busy = busy && slot == null,
                        // An empty front with an empty back scans both at once.
                        onScan = {
                            val both = slots.isEmpty() && side == PictureSide.FRONT
                            onScan(if (both) ScanTarget.ALL else ScanTarget(side))
                        },
                        onRemove = { slot?.let(onRemove) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun SlotTile(
    label: String,
    slot: PictureSlot?,
    onScan: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
    busy: Boolean = false,
    adding: Boolean = false,
) {
    val shape = RoundedCornerShape(12.dp)
    val file = slot?.let { slotFile(it) }
    val picture by produceState<ImageBitmap?>(null, file) { value = file?.let { loadPicture(it, THUMBNAIL) } }
    val scanLabel = stringResource(R.string.scan_side, label)
    Box(
        modifier
            .aspectRatio(CARD_RATIO)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .then(
                if (slot == null) {
                    Modifier
                        .border(1.dp, MaterialTheme.colorScheme.outline, shape)
                        .clickable(enabled = !busy, role = Role.Button, onClick = onScan)
                        .semantics { contentDescription = scanLabel }
                } else {
                    Modifier
                },
            ),
    ) {
        val image = picture
        if (slot != null && image != null) {
            Image(image, contentDescription = label, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Text(
                label,
                color = Color.White,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(6.dp)
                    .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            )
            SlotMenu(onScan = onScan, onRemove = onRemove, modifier = Modifier.align(Alignment.TopEnd))
        } else if (slot != null) {
            CircularProgressIndicator(Modifier.align(Alignment.Center).size(24.dp), strokeWidth = 2.dp)
        } else {
            Column(
                Modifier
                    .align(Alignment.Center)
                    .padding(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (busy) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                } else {
                    Icon(
                        if (adding) Icons.Rounded.Add else Icons.Outlined.DocumentScanner,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                Text(label, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
                Text(
                    stringResource(R.string.scan),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
private fun SlotMenu(onScan: () -> Unit, onRemove: () -> Unit, modifier: Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        IconButton(
            onClick = { open = true },
            colors = IconButtonDefaults.iconButtonColors(containerColor = Color.Black.copy(alpha = 0.45f), contentColor = Color.White),
            modifier = Modifier
                .padding(4.dp)
                .size(36.dp),
        ) {
            Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.more_options))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.scan_again)) },
                onClick = {
                    open = false
                    onScan()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.picture_remove)) },
                onClick = {
                    open = false
                    onRemove()
                },
            )
        }
    }
}

/**
 * Cropping a picture from the gallery, for phones without the document scanner (no Google Play
 * services): drag the corners around the card, then "Next".
 */
@Composable
internal fun CropOverlay(bitmap: Bitmap, box: CropBox, onBox: (CropBox) -> Unit, onCancel: () -> Unit, onDone: () -> Unit) {
    BackHandler(onBack = onCancel)
    SystemBarIcons(dark = false)
    val buttons: @Composable FlowRowScope.() -> Unit = {
        BarButton(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back), onClick = onCancel)
        BarButton(Icons.AutoMirrored.Rounded.ArrowForward, stringResource(R.string.crop_next), onClick = onDone, primary = true)
    }
    CompositionLocalProvider(LocalContentColor provides Color.White) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Night),
        ) {
            ScanLayout(
                title = stringResource(R.string.crop_title),
                onClose = onCancel,
                buttons = buttons,
                middle = { CropView(bitmap, box, onBox) },
                below = { Hint(title = stringResource(R.string.crop_document_hint), text = null, pick = "") },
            )
        }
    }
}

/** Thumbnails are read this big, enough for a sharp tile on a large phone. */
private const val THUMBNAIL = 720
