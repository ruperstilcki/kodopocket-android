package app.kodopocket.ui.scan

import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.outlined.BrokenImage
import androidx.compose.material.icons.outlined.Crop
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import app.kodopocket.R
import app.kodopocket.data.ImageStore
import app.kodopocket.domain.Code
import app.kodopocket.scan.Crop
import app.kodopocket.scan.CropBox
import app.kodopocket.scan.CropHandle
import app.kodopocket.scan.FoundCode
import app.kodopocket.scan.PictureReader
import app.kodopocket.ui.common.SystemBarIcons
import app.kodopocket.ui.common.appContainer
import app.kodopocket.ui.common.rememberPicturePicker
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Room above the picture for "EAN-13 · opening the form…". */
private val PILL = 56.dp

/** Room around the picture while cropping, so its corners can be taken at the edge. */
private val CROP_MARGIN = 24.dp

/**
 * A code from a picture (SPEC §7.2): from the gallery, the scanner or "Share → KodoPocket". One
 * code opens the form ([onCode]); with several the user taps one. With none the picture can be
 * kept as the card itself: cropped to the part to show at the till, then [onKeep] gets the name it
 * waits under for the form.
 */
@Composable
fun PictureScreen(
    uri: String,
    onClose: () -> Unit,
    onCode: (Code) -> Unit,
    onManual: () -> Unit,
    onKeep: (String) -> Unit,
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val images = appContainer().images
    val scope = rememberCoroutineScope()
    var source by rememberSaveable { mutableStateOf(uri) }
    var picture by remember(source) { mutableStateOf<Bitmap?>(null) }
    var failed by remember(source) { mutableStateOf(false) }
    // Null while ML Kit is still looking.
    var codes by remember(source) { mutableStateOf<List<FoundCode>?>(null) }
    var taken by remember(source) { mutableStateOf<Code?>(null) }
    var cropping by rememberSaveable(source) { mutableStateOf(false) }
    var crop by remember(source) { mutableStateOf<CropBox?>(null) }
    var keeping by remember { mutableStateOf(false) }
    val opened by rememberUpdatedState(onCode)
    val other = rememberPicturePicker { source = it.toString() }

    val accept: (Code) -> Unit = { code ->
        if (taken == null) {
            taken = code
            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        }
    }

    LaunchedEffect(source) {
        val bitmap = PictureReader.load(context, source.toUri())
        if (bitmap == null) {
            failed = true
            return@LaunchedEffect
        }
        picture = bitmap
        val found = try {
            PictureReader.codes(bitmap)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // ML Kit could not run; the picture can still be kept or the code typed.
            emptyList()
        }
        codes = found
        found.singleOrNull()?.let { accept(it.code) }
    }

    LaunchedEffect(taken) {
        val code = taken ?: return@LaunchedEffect
        delay(FOUND_PAUSE_MILLIS)
        opened(code)
    }

    BackHandler(enabled = cropping) { cropping = false }

    fun keep() {
        val bitmap = picture ?: return
        if (keeping) return
        keeping = true
        val box = crop ?: CropBox.whole(bitmap.width, bitmap.height)
        scope.launch {
            val name = withContext(Dispatchers.IO) {
                runCatching { writeCropped(images, bitmap, box) }.getOrNull()
            }
            keeping = false
            if (name != null) {
                onKeep(name)
            } else {
                Toast.makeText(context, R.string.picture_keep_failed, Toast.LENGTH_LONG).show()
            }
        }
    }

    val found = codes
    val buttons: @Composable FlowRowScope.() -> Unit = if (cropping) {
        {
            BarButton(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back), onClick = { cropping = false })
            BarButton(Icons.AutoMirrored.Rounded.ArrowForward, stringResource(R.string.crop_next), onClick = ::keep, primary = true)
        }
    } else {
        {
            BarButton(Icons.Outlined.Image, stringResource(R.string.picture_other), onClick = other)
            BarButton(Icons.Outlined.Edit, stringResource(R.string.add_manual), onClick = onManual)
        }
    }

    SystemBarIcons(dark = false)
    CompositionLocalProvider(LocalContentColor provides Color.White) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Night),
        ) {
            ScanLayout(
                title = stringResource(if (cropping) R.string.crop_title else R.string.picture_title),
                onClose = if (cropping) ({ cropping = false }) else onClose,
                buttons = buttons,
                middle = {
                    val bitmap = picture
                    when {
                        failed -> Message(
                            icon = { Icon(Icons.Outlined.BrokenImage, contentDescription = null, Modifier.size(44.dp)) },
                            title = stringResource(R.string.picture_error_title),
                            text = stringResource(R.string.picture_error),
                            modifier = Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                        )
                        bitmap == null -> CircularProgressIndicator(color = Color.White)
                        cropping -> CropView(bitmap, crop ?: CropBox.whole(bitmap.width, bitmap.height), onBox = { crop = it })
                        else -> CodesView(bitmap, found.orEmpty(), taken, onPick = accept)
                    }
                },
                below = {
                    when {
                        failed || picture == null -> Unit
                        cropping -> Hint(
                            title = stringResource(R.string.crop_hint_title),
                            text = stringResource(R.string.crop_hint),
                            pick = "",
                        )
                        found == null -> Hint(title = stringResource(R.string.picture_looking), text = null, pick = "")
                        found.isEmpty() -> NoCode(onKeep = { cropping = true })
                        else -> Hint(
                            title = stringResource(R.string.picture_found),
                            text = null,
                            pick = stringResource(R.string.picture_pick),
                            choices = if (taken == null) found.map { it.code } else emptyList(),
                            onPick = accept,
                        )
                    }
                },
            )
        }
    }
}

/** "No code found", and keeping the picture as the card. */
@Composable
private fun NoCode(onKeep: () -> Unit) {
    Column(
        Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Hint(title = stringResource(R.string.picture_none_title), text = stringResource(R.string.picture_none), pick = "")
    }
    Button(
        onClick = onKeep,
        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Ink),
        modifier = Modifier.padding(top = 14.dp),
    ) {
        Icon(Icons.Outlined.Crop, contentDescription = null, Modifier.size(18.dp))
        Text(stringResource(R.string.picture_keep), fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 8.dp))
    }
}

/**
 * [bitmap] as large as fits in the space, with [margin] around it and [top] above. [content] is
 * drawn over it and the margin; it gets how many of its pixels make one of the picture's.
 */
@Composable
private fun FittedPicture(
    bitmap: Bitmap,
    margin: Dp,
    top: Dp = 0.dp,
    above: @Composable BoxScope.() -> Unit = {},
    content: @Composable BoxScope.(scale: Float) -> Unit,
) {
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val roomWidth = (maxWidth - margin * 2).coerceAtLeast(1.dp)
        val roomHeight = (maxHeight - margin * 2 - top).coerceAtLeast(1.dp)
        val scale = with(density) {
            minOf(roomWidth.toPx() / bitmap.width, roomHeight.toPx() / bitmap.height)
        }
        val width = with(density) { (bitmap.width * scale).toDp() }
        val height = with(density) { (bitmap.height * scale).toDp() }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.height(top), contentAlignment = Alignment.Center, content = above)
            Box(Modifier.size(width + margin * 2, height + margin * 2)) {
                Image(
                    image,
                    contentDescription = stringResource(R.string.picture_description),
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier
                        .offset(margin, margin)
                        .size(width, height),
                )
                content(scale)
            }
        }
    }
}

/** The picture with its codes outlined; tapping one takes it. */
@Composable
private fun CodesView(bitmap: Bitmap, codes: List<FoundCode>, taken: Code?, onPick: (Code) -> Unit) {
    val margin = 16.dp
    FittedPicture(bitmap, margin = margin, top = PILL, above = { taken?.let { FoundPill(it) } }) { scale ->
        val current by rememberUpdatedState(codes)
        val pick by rememberUpdatedState(onPick)
        Canvas(
            Modifier
                .fillMaxSize()
                .pointerInput(scale) {
                    val edge = margin.toPx()
                    detectTapGestures { tap ->
                        val reach = 24.dp.toPx()
                        val at = Offset((tap.x - edge) / scale, (tap.y - edge) / scale)
                        current.lastOrNull { at in it.bounds.inflate(reach / scale) }?.let { pick(it.code) }
                    }
                },
        ) {
            val edge = margin.toPx()
            drawCodes(codes, taken) { Offset(edge + it.x * scale, edge + it.y * scale) }
        }
    }
}

/**
 * The picture with the part to keep: dark outside it, corners to drag, and the whole box moves
 * when dragged from inside.
 */
@Composable
internal fun CropView(bitmap: Bitmap, box: CropBox, onBox: (CropBox) -> Unit) {
    FittedPicture(bitmap, margin = CROP_MARGIN) { scale ->
        val current by rememberUpdatedState(box)
        val change by rememberUpdatedState(onBox)
        val density = LocalDensity.current
        // A corner near the side of the screen would start the system's "back" swipe instead.
        val corners = with(density) {
            val edge = CROP_MARGIN.toPx()
            val reach = 36.dp.toPx()
            listOf(box.left to box.top, box.right to box.top, box.left to box.bottom, box.right to box.bottom).map { (x, y) ->
                Rect(Offset(edge + x * scale, edge + y * scale), reach)
            }
        }
        Canvas(
            Modifier
                .fillMaxSize()
                .systemGestureExclusion { corners[0] }
                .systemGestureExclusion { corners[1] }
                .systemGestureExclusion { corners[2] }
                .systemGestureExclusion { corners[3] }
                .pointerInput(bitmap, scale) {
                    val edge = CROP_MARGIN.toPx()
                    var handle: CropHandle? = null
                    var start = current
                    var moved = Offset.Zero
                    detectDragGestures(
                        onDragStart = { at ->
                            start = current
                            moved = Offset.Zero
                            handle = Crop.handleAt(start, (at.x - edge) / scale, (at.y - edge) / scale, 36.dp.toPx() / scale)
                        },
                        onDrag = { pointer, amount ->
                            val held = handle ?: return@detectDragGestures
                            pointer.consume()
                            moved += amount
                            change(
                                Crop.drag(
                                    start,
                                    held,
                                    moved.x / scale,
                                    moved.y / scale,
                                    bitmap.width,
                                    bitmap.height,
                                    minSize = 48.dp.toPx() / scale,
                                ),
                            )
                        },
                    )
                },
        ) {
            val edge = CROP_MARGIN.toPx()
            val picture = Rect(edge, edge, edge + bitmap.width * scale, edge + bitmap.height * scale)
            val part = Rect(edge + box.left * scale, edge + box.top * scale, edge + box.right * scale, edge + box.bottom * scale)
            val shade = Color.Black.copy(alpha = 0.6f)
            drawRect(shade, Offset(picture.left, picture.top), Size(picture.width, part.top - picture.top))
            drawRect(shade, Offset(picture.left, part.bottom), Size(picture.width, picture.bottom - part.bottom))
            drawRect(shade, Offset(picture.left, part.top), Size(part.left - picture.left, part.height))
            drawRect(shade, Offset(part.right, part.top), Size(picture.right - part.right, part.height))
            drawRect(Color.White, part.topLeft, part.size, style = Stroke(1.5.dp.toPx()))

            val arm = minOf(28.dp.toPx(), part.width / 2, part.height / 2)
            val corners = Path().apply {
                moveTo(part.left, part.top + arm); lineTo(part.left, part.top); lineTo(part.left + arm, part.top)
                moveTo(part.right - arm, part.top); lineTo(part.right, part.top); lineTo(part.right, part.top + arm)
                moveTo(part.right, part.bottom - arm); lineTo(part.right, part.bottom); lineTo(part.right - arm, part.bottom)
                moveTo(part.left + arm, part.bottom); lineTo(part.left, part.bottom); lineTo(part.left, part.bottom - arm)
            }
            drawPath(corners, Color.Black.copy(alpha = 0.35f), style = Stroke(7.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawPath(corners, Color.White, style = Stroke(4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/** The part of [bitmap] in [box], written as a picture waiting for its card; returns its name. Blocking. */
internal fun writeCropped(images: ImageStore, bitmap: Bitmap, box: CropBox): String {
    val part = if (Crop.isWhole(box, bitmap.width, bitmap.height)) {
        bitmap
    } else {
        val (left, top, width, height) = box.pixels(bitmap.width, bitmap.height)
        Bitmap.createBitmap(bitmap, left, top, width, height)
    }
    return images.writeWaiting(part).also { if (part !== bitmap) part.recycle() }
}
