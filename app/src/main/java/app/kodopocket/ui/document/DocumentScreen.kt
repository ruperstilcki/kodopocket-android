package app.kodopocket.ui.document

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.NoPhotography
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kodopocket.R
import app.kodopocket.barcode.BarcodeEncoder
import app.kodopocket.data.CardPicture
import app.kodopocket.domain.BankCards
import app.kodopocket.domain.Card
import app.kodopocket.domain.CardKind
import app.kodopocket.security.AppLock
import app.kodopocket.ui.common.BankCardFace
import app.kodopocket.ui.common.BarcodeImage
import app.kodopocket.ui.common.CARD_RATIO
import app.kodopocket.ui.common.appContainer
import app.kodopocket.ui.common.barcodeSize
import app.kodopocket.ui.common.cardColors
import app.kodopocket.ui.common.expiryText
import app.kodopocket.ui.common.readingWidth
import app.kodopocket.ui.reminders.RemindersPanel
import app.kodopocket.ui.common.formatDate
import app.kodopocket.ui.common.kindLabel
import app.kodopocket.ui.common.rememberBarcode
import kotlinx.coroutines.launch

/** Ink of a code on its white panel, in both themes. */
private val Ink = Color(0xFF111418)

/**
 * A document (SPEC §12) or a bank card (SPEC §5.1): its pictures to turn over and zoom, the fields
 * with "Copy", the expiry date in orange when close and in red when past, its reminders and
 * "Add to calendar" (SPEC §11), and its code if it has one. A bank card shows its number and CVV masked until "Show"; copies are cleared after a minute.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentScreen(card: Card, onBack: () -> Unit, onEdit: () -> Unit, onFavorite: () -> Unit, onReminders: () -> Unit) {
    val container = appContainer()
    val context = LocalContext.current
    val pictures by produceState(emptyList<CardPicture>(), card.id, card.updatedAt) {
        value = container.cards.pictures(card.id)
    }
    var zoomed by rememberSaveable { mutableStateOf<Int?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val phoneSecure = remember { AppLock.phoneIsSecure(context) }
    val isBank = card.kind == CardKind.BANK_CARD
    val copiedText = stringResource(R.string.copied_sensitive)
    val copy = { label: String, text: String ->
        container.clipboard.copy(label, text)
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(copiedText)
        }
        Unit
    }

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = {
                TopAppBar(
                    title = { Text(card.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back))
                        }
                    },
                    actions = {
                        IconButton(onClick = onFavorite) {
                            Icon(
                                if (card.favorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                contentDescription = stringResource(if (card.favorite) R.string.favorite_remove else R.string.favorite_add),
                            )
                        }
                        IconButton(onClick = onEdit) {
                            Icon(Icons.Rounded.Edit, contentDescription = stringResource(R.string.edit))
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                )
            },
        ) { padding ->
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .readingWidth()
                    .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (card.locked) LockChips(phoneSecure)
                if (isBank) {
                    BankPanel(card, pictures, onZoom = { zoomed = it }, onCopy = copy)
                } else {
                    if (pictures.isEmpty()) {
                        DrawnDocument(card)
                    } else {
                        DocumentPictures(pictures, onZoom = { picture -> zoomed = pictures.indexOf(picture) })
                    }
                    DocumentFields(card, onCopy = copy)
                }
                RemindersPanel(card, snackbar, onEdit = onReminders)
                card.code?.let { code ->
                    val matrix = rememberBarcode(code)
                    if (matrix != null) {
                        Surface(shape = RoundedCornerShape(16.dp), color = Color.White, contentColor = Ink, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                BarcodeImage(matrix, Modifier.barcodeSize(matrix, linearHeight = 110.dp), color = Ink)
                                Text(
                                    card.displayNumber ?: BarcodeEncoder.humanText(code),
                                    color = Ink,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = 1.5.sp,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                )
                            }
                        }
                    }
                }
                card.note?.let { note ->
                    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLowest) {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                            Text(stringResource(R.string.field_note_short), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(note, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
                if (isBank) {
                    Text(
                        stringResource(R.string.bank_footer),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }
        }
        zoomed?.let { index ->
            if (index in pictures.indices) PictureViewer(pictures, index, onClose = { zoomed = null })
        }
    }
}

/** "Unlocked" and "No screenshots" under the title of a locked card (SPEC §13). */
@Composable
private fun LockChips(phoneSecure: Boolean) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (phoneSecure) {
            Chip(Icons.Rounded.LockOpen, stringResource(R.string.unlocked_chip), MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
        } else {
            Chip(Icons.Rounded.Warning, stringResource(R.string.no_screen_lock_chip), MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer)
        }
        Chip(Icons.Rounded.NoPhotography, stringResource(R.string.no_screenshots_chip), MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Chip(icon: ImageVector, text: String, background: Color, content: Color) {
    Row(
        Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(background)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(16.dp))
        Text(text, color = content, style = MaterialTheme.typography.labelLarge)
    }
}

/** A document without pictures: its color, kind and holder, like a card. */
@Composable
private fun DrawnDocument(card: Card) {
    val colors = cardColors(card.color)
    val shape = RoundedCornerShape(14.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .aspectRatio(CARD_RATIO)
            .clip(shape)
            .background(colors.background)
            .then(if (colors.outline != null) Modifier.border(1.dp, colors.outline, shape) else Modifier)
            .padding(18.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(kindLabel(card.kind).uppercase(), color = colors.content, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
        Column {
            card.holderName?.let { Text(it, color = colors.content, fontSize = 20.sp, fontWeight = FontWeight.SemiBold) }
            card.documentNumber?.let { Text(it, color = colors.content, fontSize = 15.sp, letterSpacing = 1.sp) }
        }
    }
}

@Composable
private fun DocumentFields(card: Card, onCopy: (String, String) -> Unit) {
    val rows = buildList<@Composable () -> Unit> {
        card.holderName?.let { name -> add { FieldRow(stringResource(R.string.field_holder), name) } }
        card.documentNumber?.let { number ->
            add {
                val label = stringResource(R.string.field_document_number_short)
                FieldRow(label, number) { CopyButton(label) { onCopy(label, number) } }
            }
        }
        card.expiryDate?.let { date ->
            add {
                val (status, color) = expiryText(date)
                FieldRow(stringResource(R.string.field_valid_until), formatDate(date), extra = status, extraColor = color)
            }
        }
    }
    FieldList(rows)
}

/** A bank card: drawn, fields masked until shown, each one to copy (SPEC §5.1). */
@Composable
private fun BankPanel(card: Card, pictures: List<CardPicture>, onZoom: (Int) -> Unit, onCopy: (String, String) -> Unit) {
    var numberShown by rememberSaveable { mutableStateOf(false) }
    var cvvShown by rememberSaveable { mutableStateOf(false) }
    val digits = card.documentNumber.orEmpty()
    val expiry = card.expiryDate?.let(BankCards::formatExpiry).orEmpty()
    BankCardFace(
        color = card.color,
        title = card.issuer ?: kindLabel(card.kind),
        network = BankCards.network(digits),
        number = if (numberShown) BankCards.grouped(digits) else BankCards.masked(digits),
        name = card.holderName.orEmpty().uppercase(),
        expiry = expiry,
    )
    if (pictures.isNotEmpty()) {
        DocumentPictures(pictures, onZoom = { picture -> onZoom(pictures.indexOf(picture)) })
    }
    val rows = buildList<@Composable () -> Unit> {
        if (digits.isNotEmpty()) {
            add {
                val label = stringResource(R.string.bank_number)
                FieldRow(label, if (numberShown) BankCards.grouped(digits) else BankCards.masked(digits)) {
                    ShowButton(numberShown) { numberShown = !numberShown }
                    CopyButton(label) { onCopy(label, digits) }
                }
            }
        }
        card.holderName?.let { name ->
            add {
                val label = stringResource(R.string.bank_name)
                FieldRow(label, name) { CopyButton(label) { onCopy(label, name) } }
            }
        }
        card.expiryDate?.let { date ->
            add {
                val label = stringResource(R.string.bank_expiry)
                val (status, color) = expiryText(date)
                FieldRow(label, "$expiry · ${stringResource(R.string.bank_expiry_until, formatDate(date))}", extra = status, extraColor = color) {
                    CopyButton(label) { onCopy(label, expiry) }
                }
            }
        }
        card.securityCode?.let { cvv ->
            add {
                val label = stringResource(R.string.bank_cvv_short)
                FieldRow(label, if (cvvShown) cvv else "•".repeat(cvv.length)) {
                    ShowButton(cvvShown) { cvvShown = !cvvShown }
                    CopyButton(label) { onCopy(label, cvv) }
                }
            }
        }
        card.issuer?.let { bank -> add { FieldRow(stringResource(R.string.bank_issuer_short), bank) } }
    }
    FieldList(rows)
}

@Composable
private fun FieldList(rows: List<@Composable () -> Unit>) {
    if (rows.isEmpty()) return
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLowest, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 16.dp, end = 4.dp)) {
            rows.forEachIndexed { index, row ->
                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                row()
            }
        }
    }
}

@Composable
private fun FieldRow(
    label: String,
    value: String,
    extra: String? = null,
    extraColor: Color = Color.Unspecified,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(Modifier.heightIn(min = 58.dp).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, letterSpacing = 0.5.sp)
            extra?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = extraColor, fontWeight = FontWeight.SemiBold) }
        }
        actions()
    }
}

@Composable
private fun CopyButton(label: String, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(Icons.Rounded.ContentCopy, contentDescription = stringResource(R.string.copy_field, label), tint = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun ShowButton(shown: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(
            if (shown) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
            contentDescription = stringResource(if (shown) R.string.hide else R.string.show),
        )
    }
}
