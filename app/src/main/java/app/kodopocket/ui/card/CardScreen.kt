package app.kodopocket.ui.card

import android.content.ClipData
import android.graphics.BitmapFactory
import android.os.Build
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.AddToHomeScreen
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kodopocket.R
import app.kodopocket.barcode.BarcodeEncoder
import app.kodopocket.barcode.BarcodeMatrix
import app.kodopocket.data.CardPicture
import app.kodopocket.domain.Card
import app.kodopocket.domain.CardList
import app.kodopocket.domain.CardLook
import app.kodopocket.domain.CardShare
import app.kodopocket.ui.common.BarcodeImage
import app.kodopocket.ui.common.KeepScreenOn
import app.kodopocket.ui.common.LockGate
import app.kodopocket.ui.common.SystemBarIcons
import app.kodopocket.ui.common.appContainer
import app.kodopocket.ui.common.barcodeSize
import app.kodopocket.ui.common.cardColors
import app.kodopocket.ui.common.expiryText
import app.kodopocket.ui.common.formatDate
import app.kodopocket.ui.common.rememberBarcode
import app.kodopocket.ui.common.rememberPinCard
import app.kodopocket.ui.document.DocumentScreen
import app.kodopocket.ui.document.PictureViewer
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Ink of the code and the number: almost black, as on the tiles' dark text. */
private val Ink = Color(0xFF111418)

/** The format's name above the code. */
private val InkSoft = Color(0xFF5B6270)

/** Numbers longer than this get a smaller font, so a long one fits in three lines. */
private const val LONG_NUMBER = 24

/** A picture kept as the card is at most this high on a phone held upright, so it needs no scrolling. */
private val PICTURE_MAX_HEIGHT = 480.dp

/** A window wider than tall and lower than this is a phone held sideways, not a tablet. */
private val WIDE_MAX_HEIGHT = 480.dp

/** The card as loaded; [card] is null once it is deleted. Null state means still loading. */
private class Loaded(val card: Card?)

/**
 * A card at the till (SPEC §6.3): the code on a white panel over the card's color, at full
 * brightness, with the screen kept on. Linear codes and PDF417 can be turned sideways for a longer
 * code. Every visit counts once for the "most used" order (SPEC §9).
 */
@Composable
fun CardScreen(cardId: String, onBack: () -> Unit, onEdit: (String) -> Unit, onReminders: (String) -> Unit) {
    val container = appContainer()
    val repository = container.cards
    val state by remember(cardId) { repository.observe(cardId).map(::Loaded) }
        .collectAsStateWithLifecycle(initialValue = null)
    // Counted once per visit: coming back from the form or turning the phone is the same visit.
    var counted by rememberSaveable(cardId) { mutableStateOf(false) }
    var usedBefore by rememberSaveable(cardId) { mutableStateOf<Long?>(null) }
    LaunchedEffect(cardId) {
        if (counted) return@LaunchedEffect
        usedBefore = repository.get(cardId)?.lastUsedAt
        repository.markUsed(cardId)
        container.shortcuts.reportUsed(cardId)
        counted = true
    }

    val loaded = state ?: return
    val card = loaded.card
    if (card == null) {
        // Deleted while open (another screen, or an import later on).
        LaunchedEffect(Unit) { onBack() }
        return
    }

    val scope = rememberCoroutineScope()
    LockGate(locked = card.locked, title = card.title, onBack = onBack) {
        if (card.kind.opensAtTill) {
            TillScreen(
                card,
                usage = if (counted) usageText(card.useCount, usedBefore) else null,
                onBack = onBack,
                onEdit = onEdit,
                onReminders = { onReminders(card.id) },
            )
        } else {
            DocumentScreen(
                card = card,
                onBack = onBack,
                onEdit = { onEdit(card.id) },
                onFavorite = { scope.launch { repository.setFavorite(card.id, !card.favorite) } },
                onReminders = { onReminders(card.id) },
            )
        }
    }
}

/**
 * The code at the till: the white panel over the card's color, full brightness, the screen kept
 * on, and turning it sideways for long codes.
 */
@Composable
private fun TillScreen(card: Card, usage: String?, onBack: () -> Unit, onEdit: (String) -> Unit, onReminders: () -> Unit) {
    val container = appContainer()
    val repository = container.cards
    val fullBrightness by container.settings.fullBrightness.collectAsStateWithLifecycle()
    // A phone held sideways shows the code alone, as wide and tall as the screen allows; turning
    // it in the app is only for phones held upright.
    val window = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.toSize().toDpSize() }
    val wide = window.width > window.height && window.height < WIDE_MAX_HEIGHT
    var sideways by rememberSaveable { mutableStateOf(false) }
    val turned = sideways && !wide
    BackHandler(enabled = turned) { sideways = false }

    val code = card.code
    val matrix = rememberBarcode(code)
    // A card kept as a picture (SPEC §7.2) shows it where the code would be.
    val picture by produceState<ImageBitmap?>(null, card.id, card.updatedAt, card.pictures, code) {
        val file = if (card.hasPicture && code == null) repository.frontPicture(card.id) else null
        value = file?.let { withContext(Dispatchers.IO) { BitmapFactory.decodeFile(it.path)?.asImageBitmap() } }
    }
    val number = card.displayNumber ?: code?.let(BarcodeEncoder::humanText)
    // What the cashier types: the number as written on the card, without the spaces added for reading.
    val copyText = card.displayNumber ?: code?.value
    val colors = cardColors(card.color)
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboard.current
    val copied = stringResource(R.string.copied)
    val pinCard = rememberPinCard(snackbar)

    TillWindow(fullBrightness = fullBrightness, darkIcons = CardLook.usesDarkText(card.color))
    // The card's own pictures (front and back), when it has a code to show first.
    val pictures by produceState(emptyList<CardPicture>(), card.id, card.updatedAt, card.pictures) {
        value = if (card.pictures > 0 && code != null) repository.pictures(card.id) else emptyList()
    }
    var zoomed by rememberSaveable { mutableStateOf(false) }
    // The share QR (SPEC §7.6): only loyalty and other cards with a code.
    val shareText = remember(card) { CardShare.encode(card) }
    var sharing by rememberSaveable { mutableStateOf(false) }

    Box(
        Modifier
            .fillMaxSize()
            .background(colors.background),
    ) {
        CompositionLocalProvider(LocalContentColor provides colors.content) {
            if (turned && matrix != null && number != null) {
                Sideways(matrix = matrix, number = number, tile = tileColor(card.color), onUpright = { sideways = false })
            } else {
                Upright(
                    card = card,
                    matrix = matrix,
                    picture = picture,
                    number = number,
                    fullBrightness = fullBrightness,
                    wide = wide,
                    usage = usage,
                    onBack = onBack,
                    onFavorite = { scope.launch { repository.setFavorite(card.id, !card.favorite) } },
                    onEdit = { onEdit(card.id) },
                    onTurn = if (matrix != null && code?.format?.square == false) ({ sideways = true }) else null,
                    onCopy = if (copyText != null) ({
                        scope.launch {
                            clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(card.title, copyText)))
                            // Android 13 and newer confirm a copy on their own.
                            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) snackbar.showSnackbar(copied)
                        }
                    }) else null,
                    onPin = pinCard?.let { pin -> { pin(card) } },
                    onPictures = if (pictures.isNotEmpty()) ({ zoomed = true }) else null,
                    onShare = if (shareText != null) ({ sharing = true }) else null,
                    onReminders = if (card.expiryDate != null) onReminders else null,
                )
            }
        }
        SnackbarHost(
            snackbar,
            Modifier
                .align(Alignment.BottomCenter)
                .systemBarsPadding(),
        )
        if (zoomed && pictures.isNotEmpty()) PictureViewer(pictures, 0, onClose = { zoomed = false })
        if (sharing && shareText != null) ShareCode(card.title, shareText, onClose = { sharing = false })
    }
}

/**
 * Full brightness (if on in settings) and the screen kept on while the code is shown, back to
 * normal when it goes. No permission is needed: only this window's brightness changes. The status
 * bar icons follow the card's color.
 */
@Composable
private fun TillWindow(fullBrightness: Boolean, darkIcons: Boolean) {
    val activity = LocalActivity.current ?: return
    KeepScreenOn()
    SystemBarIcons(dark = darkIcons)
    DisposableEffect(fullBrightness) {
        val window = activity.window
        if (fullBrightness) {
            window.attributes = window.attributes.apply {
                screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_FULL
            }
        }
        onDispose {
            window.attributes = window.attributes.apply {
                screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            }
        }
    }
}

@Composable
private fun Upright(
    card: Card,
    matrix: BarcodeMatrix?,
    picture: ImageBitmap?,
    number: String?,
    fullBrightness: Boolean,
    wide: Boolean,
    usage: String?,
    onBack: () -> Unit,
    onFavorite: () -> Unit,
    onEdit: () -> Unit,
    onTurn: (() -> Unit)?,
    onCopy: (() -> Unit)?,
    onPin: (() -> Unit)?,
    onPictures: (() -> Unit)?,
    onShare: (() -> Unit)?,
    onReminders: (() -> Unit)?,
) {
    val tile = tileColor(card.color)
    Column(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding(),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back))
            }
            Text(
                card.title,
                fontSize = 22.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 4.dp)
                    .semantics { heading() },
            )
            IconButton(onClick = onFavorite) {
                Icon(
                    if (card.favorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                    contentDescription = stringResource(if (card.favorite) R.string.favorite_remove else R.string.favorite_add),
                )
            }
            IconButton(onClick = onEdit) {
                Icon(Icons.Rounded.Edit, contentDescription = stringResource(R.string.edit))
            }
        }

        if (wide) {
            WidePanel(
                matrix,
                number,
                picture,
                Modifier
                    .weight(1f)
                    .padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
            )
            return@Column
        }

        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Row(
                Modifier
                    .background(tile, RoundedCornerShape(18.dp))
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Rounded.LightMode, contentDescription = null, modifier = Modifier.size(16.dp))
                Text(
                    stringResource(if (fullBrightness) R.string.code_brightness else R.string.code_awake),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            CodePanel(card, matrix, number, picture)

            val actions = listOfNotNull(
                onTurn?.let { Triple(Icons.Rounded.ScreenRotation, R.string.rotate, it) },
                onCopy?.let { Triple(Icons.Rounded.ContentCopy, R.string.copy_number, it) },
                onPictures?.let { Triple(Icons.Outlined.Image, R.string.card_pictures, it) },
                onPin?.let { Triple(Icons.AutoMirrored.Rounded.AddToHomeScreen, R.string.pin_short, it) },
                onShare?.let { Triple(Icons.Rounded.QrCode2, R.string.share_card, it) },
            )
            // Large text in the phone's settings: two in a row, so the words are not cut.
            val perRow = if (LocalDensity.current.fontScale >= LARGE_TEXT) 2 else 4
            val rows = actions.chunked(perRow)
            rows.forEach { row ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    row.forEach { (icon, label, onClick) -> Tile(icon, label, tile, onClick) }
                    // A short last row keeps the columns of the rows above; a single row fills the width.
                    if (rows.size > 1) repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }

            if (onReminders != null) card.expiryDate?.let { lastDay -> ExpiryRow(lastDay, tile, onReminders) }

            card.note?.let { note ->
                Text(
                    note,
                    fontSize = 15.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(tile, RoundedCornerShape(16.dp))
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
        }

        usage?.let {
            Text(
                it,
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp),
            )
        }
    }
}

/** The white panel: format, code with its quiet zone, and the number for the cashier to type. */
@Composable
private fun CodePanel(card: Card, matrix: BarcodeMatrix?, number: String?, picture: ImageBitmap?) {
    val code = card.code
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = Color.White,
        contentColor = Ink,
        shadowElevation = 12.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        // The code takes the panel's whole width: its quiet zone is drawn inside it, so a margin
        // on top would only make it smaller. A QR comes out about 65 % of the screen wide.
        Column(
            Modifier.padding(vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            val text = Modifier.padding(horizontal = 16.dp)
            if (code == null || matrix == null) {
                if (picture != null) {
                    Image(
                        picture,
                        contentDescription = stringResource(R.string.card_picture_description),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .padding(horizontal = 12.dp)
                            .fillMaxWidth()
                            .heightIn(max = PICTURE_MAX_HEIGHT),
                    )
                } else if (!card.hasPicture) {
                    Text(
                        stringResource(R.string.code_none),
                        fontSize = 16.sp,
                        textAlign = TextAlign.Center,
                        modifier = text.padding(vertical = 24.dp),
                    )
                }
                number?.let { CodeNumber(it, big = 28.sp, modifier = text) }
                return@Column
            }
            Text(code.format.label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = InkSoft)
            BarcodeImage(matrix, Modifier.barcodeSize(matrix, linearHeight = 150.dp), color = Ink)
            number?.let { CodeNumber(it, big = 28.sp, modifier = text) }
        }
    }
}

/** The panel on a phone held sideways: the code fills the height that is left, the number under it. */
@Composable
private fun WidePanel(matrix: BarcodeMatrix?, number: String?, picture: ImageBitmap?, modifier: Modifier) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = Color.White,
        contentColor = Ink,
        modifier = modifier.fillMaxSize(),
    ) {
        Column(
            Modifier.padding(vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        ) {
            if (matrix == null && picture != null) {
                Image(
                    picture,
                    contentDescription = stringResource(R.string.card_picture_description),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                )
            } else if (matrix == null) {
                Text(stringResource(R.string.code_none), fontSize = 16.sp, textAlign = TextAlign.Center)
            } else {
                BarcodeImage(
                    matrix,
                    Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    color = Ink,
                )
            }
            number?.let { CodeNumber(it, big = 24.sp, modifier = Modifier.padding(horizontal = 16.dp)) }
        }
    }
}

/** The number under the code, big enough to read out and type at the till. */
@Composable
private fun CodeNumber(number: String, big: TextUnit, modifier: Modifier = Modifier) {
    val long = number.length > LONG_NUMBER
    Text(
        number,
        modifier = modifier,
        fontSize = if (long) 18.sp else big,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = if (long) 0.5.sp else 2.sp,
        textAlign = TextAlign.Center,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun RowScope.Tile(icon: ImageVector, label: Int, color: Color, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = color,
        contentColor = LocalContentColor.current,
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .heightIn(min = 76.dp),
    ) {
        Column(
            Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp))
            Text(
                stringResource(label),
                fontSize = 13.sp,
                lineHeight = 15.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** From this text size in the phone's settings (150 %) the card's buttons go two in a row. */
private const val LARGE_TEXT = 1.5f

/** "Valid until 3. 10. 2029. · 2 years left", opening the card's reminders (SPEC §11). */
@Composable
private fun ExpiryRow(lastDay: LocalDate, color: Color, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = color,
        contentColor = LocalContentColor.current,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(Icons.Outlined.Notifications, contentDescription = null, modifier = Modifier.size(22.dp))
            Column(Modifier.weight(1f)) {
                Text("${stringResource(R.string.field_valid_until)} ${formatDate(lastDay)}", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text(expiryText(lastDay).first, fontSize = 13.sp)
            }
            Text(stringResource(R.string.reminders_title), fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, modifier = Modifier.size(20.dp))
        }
    }
}

/**
 * The code turned sideways: the white panel fills the screen's long side, for long codes and
 * phones locked upright. Turned in layout, not by rotating the phone's screen, so nothing reloads.
 */
@Composable
private fun Sideways(matrix: BarcodeMatrix, number: String, tile: Color, onUpright: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding(),
    ) {
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 16.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = Color.White,
                contentColor = Ink,
                modifier = Modifier
                    .fillMaxSize()
                    .quarterTurn(),
            ) {
                Column(
                    Modifier.padding(horizontal = 24.dp, vertical = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    BarcodeImage(
                        matrix,
                        Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        color = Ink,
                    )
                    CodeNumber(number, big = 34.sp)
                }
            }
        }
        Row(Modifier.padding(16.dp)) {
            Surface(
                onClick = onUpright,
                shape = RoundedCornerShape(24.dp),
                color = tile,
                contentColor = LocalContentColor.current,
            ) {
                Row(
                    Modifier
                        .height(48.dp)
                        .padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Rounded.ScreenRotation, contentDescription = null, modifier = Modifier.size(20.dp))
                    Text(stringResource(R.string.rotate_back), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

/**
 * Lays the content out with width and height swapped and draws it turned a quarter clockwise, so
 * it fills this box sideways. Even sizes keep the turn on whole pixels: the bars stay sharp.
 */
private fun Modifier.quarterTurn(): Modifier = layout { measurable, constraints ->
    val width = constraints.maxWidth
    val height = constraints.maxHeight
    val turnedWidth = height and 1.inv()
    val turnedHeight = width and 1.inv()
    val placeable = measurable.measure(Constraints.fixed(turnedWidth, turnedHeight))
    layout(width, height) {
        placeable.placeWithLayer((width - turnedWidth) / 2, (height - turnedHeight) / 2) { rotationZ = 90f }
    }
}

/**
 * Buttons on the card's color: a darker shade of it, or a lighter one on cards so dark (black,
 * navy) that a darker shade would not show.
 */
private fun tileColor(cardColor: Int): Color = when {
    CardLook.luminance(cardColor) < VERY_DARK -> Color.White.copy(alpha = 0.14f)
    CardLook.usesDarkText(cardColor) -> Color.Black.copy(alpha = 0.1f)
    else -> Color.Black.copy(alpha = 0.22f)
}

/** Below this luminance a card counts as very dark: black and navy, not blue or brown. */
private const val VERY_DARK = 0.04

/** "Used 23 times · last time yesterday", or only the count on the first use. */
@Composable
private fun usageText(useCount: Int, usedBefore: Long?): String {
    val times = pluralStringResource(R.plurals.used_times, useCount, useCount)
    if (usedBefore == null) return times
    val zone = ZoneId.systemDefault()
    val days = CardList.daysSince(usedBefore, System.currentTimeMillis(), zone)
    val locale = LocalConfiguration.current.locales[0]
    val last = when {
        days <= 0 -> stringResource(R.string.today)
        days == 1L -> stringResource(R.string.yesterday)
        days < 7 -> pluralStringResource(R.plurals.days_ago, days.toInt(), days.toInt())
        else -> DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
            .withLocale(locale)
            .format(Instant.ofEpochMilli(usedBefore).atZone(zone))
    }
    return stringResource(R.string.used_last, times, last)
}
