package app.kodopocket.ui.document

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ZoomOutMap
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.kodopocket.R
import app.kodopocket.data.CardPicture
import app.kodopocket.domain.PictureSide
import app.kodopocket.ui.common.CARD_RATIO
import app.kodopocket.ui.common.SystemBarIcons
import app.kodopocket.ui.common.appContainer
import app.kodopocket.ui.common.rememberPicture
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Pictures on the document screen are read this big; the zoomed view reads the whole picture. */
private const val SHOWN_SIDE = 1400

/**
 * A card's two sides (SPEC §12): the front, turned over to the back by a tap or the tabs under it,
 * or a passport's pages side by side to swipe. [onZoom] opens a picture full screen.
 */
@Composable
fun DocumentPictures(pictures: List<CardPicture>, onZoom: (CardPicture) -> Unit, modifier: Modifier = Modifier) {
    if (pictures.any { it.side == PictureSide.PAGE }) {
        Pages(pictures, onZoom, modifier)
        return
    }
    val front = pictures.firstOrNull { it.side == PictureSide.FRONT }
    val back = pictures.firstOrNull { it.side == PictureSide.BACK }
    var showBack by rememberSaveable { mutableStateOf(front == null) }
    val turn by animateFloatAsState(if (showBack) 180f else 0f, tween(FLIP_MILLIS), label = "flip")
    val both = front != null && back != null
    val shown = if (turn > 90f) back else front
    val flipLabel = stringResource(R.string.flip_card)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(CARD_RATIO)
                .graphicsLayer {
                    rotationY = turn
                    cameraDistance = 12f * density
                }
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .then(if (both) Modifier.clickable(role = Role.Button, onClickLabel = flipLabel) { showBack = !showBack } else Modifier),
        ) {
            // The back is drawn mirrored back again, so it reads the right way round.
            Box(Modifier.fillMaxSize().graphicsLayer { rotationY = if (turn > 90f) 180f else 0f }) {
                shown?.let { PictureImage(it, Modifier.fillMaxSize()) }
                shown?.let { ZoomButton(onClick = { onZoom(it) }, modifier = Modifier.align(Alignment.TopEnd)) }
            }
        }
        if (both) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = !showBack,
                    onClick = { showBack = false },
                    shape = SegmentedButtonDefaults.itemShape(0, 2),
                ) { Text(stringResource(R.string.side_front)) }
                SegmentedButton(
                    selected = showBack,
                    onClick = { showBack = true },
                    shape = SegmentedButtonDefaults.itemShape(1, 2),
                ) { Text(stringResource(R.string.side_back)) }
            }
        }
    }
}

@Composable
private fun Pages(pictures: List<CardPicture>, onZoom: (CardPicture) -> Unit, modifier: Modifier) {
    val pager = rememberPagerState { pictures.size }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        HorizontalPager(pager, pageSpacing = 12.dp, modifier = Modifier.fillMaxWidth()) { index ->
            val picture = pictures[index]
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(PAGE_RATIO)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .clickable(role = Role.Button) { onZoom(picture) },
            ) {
                PictureImage(picture, Modifier.fillMaxSize())
                ZoomButton(onClick = { onZoom(picture) }, modifier = Modifier.align(Alignment.TopEnd))
            }
        }
        if (pictures.size > 1) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(pictures.size) { index ->
                    Box(
                        Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(
                                if (index == pager.currentPage) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outlineVariant,
                            ),
                    )
                }
            }
        }
    }
}

@Composable
private fun PictureImage(picture: CardPicture, modifier: Modifier) {
    val repository = appContainer().cards
    val file by produceState<File?>(null, picture.fileName) {
        value = withContext(Dispatchers.IO) { repository.pictureFile(picture.fileName) }
    }
    val image by rememberPicture(file, SHOWN_SIDE)
    Box(modifier, contentAlignment = Alignment.Center) {
        val bitmap = image
        if (bitmap == null) {
            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
        } else {
            Image(bitmap, contentDescription = sideLabel(picture), contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun sideLabel(picture: CardPicture): String = stringResource(
    when (picture.side) {
        PictureSide.FRONT -> R.string.side_front
        PictureSide.BACK -> R.string.side_back
        PictureSide.PAGE -> R.string.card_picture_description
    },
)

@Composable
private fun ZoomButton(onClick: () -> Unit, modifier: Modifier) {
    IconButton(
        onClick = onClick,
        colors = IconButtonDefaults.iconButtonColors(containerColor = Color.Black.copy(alpha = 0.45f), contentColor = Color.White),
        modifier = modifier
            .padding(6.dp)
            .size(40.dp),
    ) {
        Icon(Icons.Rounded.ZoomOutMap, contentDescription = stringResource(R.string.zoom_picture))
    }
}

/**
 * A picture over the whole screen, zoomed with two fingers and moved with one; a double tap
 * zooms in or back out. Drawn in the screen's own window, so a locked card stays secure.
 */
@Composable
fun PictureViewer(pictures: List<CardPicture>, start: Int, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    SystemBarIcons(dark = false)
    val repository = appContainer().cards
    var index by rememberSaveable { mutableIntStateOf(start.coerceIn(pictures.indices)) }
    val picture = pictures[index.coerceIn(pictures.indices)]
    val file by produceState<File?>(null, picture.fileName) {
        value = withContext(Dispatchers.IO) { repository.pictureFile(picture.fileName) }
    }
    val image by rememberPicture(file, VIEWER_SIDE)
    var scale by remember(index) { mutableFloatStateOf(1f) }
    var offset by remember(index) { mutableStateOf(Offset.Zero) }
    var size by remember { mutableStateOf(IntSize.Zero) }

    fun clamp(value: Offset, zoom: Float): Offset {
        val maxX = size.width * (zoom - 1f) / 2f
        val maxY = size.height * (zoom - 1f) / 2f
        return Offset(value.x.coerceIn(-maxX, maxX), value.y.coerceIn(-maxY, maxY))
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onSizeChanged { size = it }
            .pointerInput(index) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val next = (scale * zoom).coerceIn(1f, MAX_ZOOM)
                    scale = next
                    offset = clamp(offset + pan, next)
                }
            }
            .pointerInput(index) {
                detectTapGestures(
                    onDoubleTap = { at ->
                        if (scale > 1f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = DOUBLE_TAP_ZOOM
                            val center = Offset(size.width / 2f, size.height / 2f)
                            offset = clamp((center - at) * (DOUBLE_TAP_ZOOM - 1f), DOUBLE_TAP_ZOOM)
                        }
                    },
                )
            },
    ) {
        image?.let { bitmap: ImageBitmap ->
            Image(
                bitmap,
                contentDescription = sideLabel(picture),
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    },
            )
        } ?: CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color.White)
        IconButton(
            onClick = onClose,
            colors = IconButtonDefaults.iconButtonColors(containerColor = Color.Black.copy(alpha = 0.5f), contentColor = Color.White),
            modifier = Modifier
                .safeDrawingPadding()
                .padding(8.dp)
                .align(Alignment.TopStart),
        ) {
            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.close))
        }
        if (pictures.size > 1) {
            SingleChoiceSegmentedButtonRow(
                Modifier
                    .align(Alignment.BottomCenter)
                    .safeDrawingPadding()
                    .padding(16.dp)
                    .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(20.dp)),
            ) {
                pictures.forEachIndexed { at, item ->
                    SegmentedButton(
                        selected = at == index,
                        onClick = { index = at },
                        shape = SegmentedButtonDefaults.itemShape(at, pictures.size),
                        colors = SegmentedButtonDefaults.colors(
                            inactiveContainerColor = Color.Transparent,
                            inactiveContentColor = Color.White,
                        ),
                    ) {
                        Text(if (item.side == PictureSide.PAGE) (at + 1).toString() else sideLabel(item))
                    }
                }
            }
        }
    }
}

private const val FLIP_MILLIS = 400
private const val MAX_ZOOM = 5f
private const val DOUBLE_TAP_ZOOM = 2.5f
private const val VIEWER_SIDE = 4096

/** A passport's data page: 125 × 88 mm. */
private const val PAGE_RATIO = 125f / 88f
