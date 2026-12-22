package app.kodopocket.ui.edit

import android.Manifest
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kodopocket.R
import app.kodopocket.data.PictureSlot
import app.kodopocket.domain.BankCardRead
import app.kodopocket.domain.BankCards
import app.kodopocket.domain.Card
import app.kodopocket.domain.CardKind
import app.kodopocket.domain.Code
import app.kodopocket.domain.CodeCheck
import app.kodopocket.domain.CodeFormat
import app.kodopocket.domain.CodeRules
import app.kodopocket.domain.PictureSide
import app.kodopocket.domain.RemindersMode
import app.kodopocket.domain.SharedCard
import app.kodopocket.domain.Stores
import app.kodopocket.scan.CropBox
import app.kodopocket.scan.DocumentRead
import app.kodopocket.scan.DocumentText
import app.kodopocket.scan.PictureReader
import app.kodopocket.security.AppLock
import app.kodopocket.ui.common.BankCardFace
import app.kodopocket.ui.common.DeleteCardDialog
import app.kodopocket.ui.common.LockGate
import app.kodopocket.ui.common.SecureWindow
import app.kodopocket.ui.common.appContainer
import app.kodopocket.ui.common.formatDate
import app.kodopocket.ui.common.kindLabel
import app.kodopocket.ui.common.readingWidth
import app.kodopocket.ui.common.rememberBarcode
import app.kodopocket.ui.common.rememberPicture
import app.kodopocket.ui.common.rememberPicturePicker
import app.kodopocket.ui.scan.writeCropped
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class EditDialog { DISCARD, DELETE, COLOR }

/** Pictures in saved state, as "FRONT|w|name" (w: waiting, s: stored). */
private val SlotsSaver = listSaver<List<PictureSlot>, String>(
    save = { slots -> slots.map { "${it.side.name}|${if (it.waiting) "w" else "s"}|${it.name}" } },
    restore = { saved ->
        saved.map { entry ->
            val (side, waiting, name) = entry.split('|')
            PictureSlot(PictureSide.fromName(side), name, waiting == "w")
        }
    },
)

/**
 * The card form (SPEC §8), for a new card ([cardId] null) and for changes; its fields follow the
 * card's kind (SPEC §5). The format follows the typed number until one is picked; the color
 * follows a known store name until one is picked. A [scanned] code comes in as it was read, its
 * format fixed, and the name field waits for typing. A [picture] waiting in the ImageStore is a
 * card kept as a picture (SPEC §7.2): its code is then optional. A new document ([newKind]) opens
 * the document scanner first when [scanFirst], and what the pictures say fills its fields (§7.5).
 * A card [shared] from another phone (§7.6) fills name, kind, color, code and number; the user
 * checks them and saves.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditCardScreen(
    cardId: String?,
    onDone: () -> Unit,
    onDeleted: () -> Unit,
    scanned: Code? = null,
    picture: String? = null,
    newKind: CardKind? = null,
    scanFirst: Boolean = false,
    shared: SharedCard? = null,
) {
    val container = appContainer()
    val repository = container.cards
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    // Asked once, after the first card with an expiry date (SPEC §11.2); the form closes after the answer.
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { onDone() }

    var original by remember { mutableStateOf<Card?>(null) }
    var originalSlots by remember { mutableStateOf<List<PictureSlot>?>(null) }
    var loaded by rememberSaveable { mutableStateOf(cardId == null) }
    var kind by rememberSaveable { mutableStateOf(newKind ?: shared?.kind ?: CardKind.LOYALTY) }
    // Null until typed: a new document is named after its kind (a bank card after its network).
    var typedTitle by rememberSaveable { mutableStateOf(shared?.title) }
    var pickedColor by rememberSaveable { mutableStateOf(shared?.color) }
    var pickedFormat by rememberSaveable { mutableStateOf(shared?.code?.format ?: scanned?.format) }
    var value by rememberSaveable { mutableStateOf(shared?.code?.value ?: scanned?.value.orEmpty()) }
    var displayNumber by rememberSaveable { mutableStateOf(shared?.displayNumber.orEmpty()) }
    var holder by rememberSaveable { mutableStateOf("") }
    // A document's number; a bank card's digits.
    var number by rememberSaveable { mutableStateOf("") }
    // A document's last day (ISO), or a bank card's "MM/GG".
    var expiry by rememberSaveable { mutableStateOf("") }
    var cardExpiry by rememberSaveable { mutableStateOf("") }
    var cvv by rememberSaveable { mutableStateOf("") }
    var issuer by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    var favorite by rememberSaveable { mutableStateOf(false) }
    var locked by rememberSaveable { mutableStateOf(newKind == CardKind.BANK_CARD) }
    var slots by rememberSaveable(stateSaver = SlotsSaver) {
        mutableStateOf(picture?.let { listOf(PictureSlot(PictureSide.FRONT, it, waiting = true)) } ?: emptyList())
    }
    var codeOpen by rememberSaveable { mutableStateOf(false) }
    var read by rememberSaveable { mutableStateOf(listOf<String>()) }
    var readState by rememberSaveable { mutableStateOf<ReadState?>(null) }
    // Birth date (ISO) and sex from the MRZ, offered for the note: "ISO|M".
    var birth by rememberSaveable { mutableStateOf<String?>(null) }
    var scanTarget by rememberSaveable { mutableStateOf(ScanTarget.ALL.key) }
    var scanAsked by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var cropSource by remember { mutableStateOf<Bitmap?>(null) }
    var cropBox by remember { mutableStateOf<CropBox?>(null) }
    var showErrors by rememberSaveable { mutableStateOf(false) }
    var dialog by rememberSaveable { mutableStateOf<EditDialog?>(null) }
    var saving by remember { mutableStateOf(false) }
    val nameFocus = remember { FocusRequester() }
    var nameAsked by rememberSaveable { mutableStateOf(false) }
    val phoneSecure = remember { AppLock.phoneIsSecure(context) }

    LaunchedEffect(scanned, picture) {
        if ((scanned != null || picture != null) && !nameAsked) {
            nameAsked = true
            nameFocus.requestFocus()
        }
    }

    LaunchedEffect(cardId) {
        if (cardId == null) {
            originalSlots = emptyList()
            return@LaunchedEffect
        }
        val card = repository.get(cardId)
        if (card == null) {
            // Deleted in the meantime.
            onDone()
            return@LaunchedEffect
        }
        val pictures = repository.pictures(cardId).map { PictureSlot(it.side, it.fileName, waiting = false) }
        original = card
        originalSlots = pictures
        if (!loaded) {
            kind = card.kind
            typedTitle = card.title
            pickedColor = card.color
            pickedFormat = card.codeFormat
            value = card.codeValue.orEmpty()
            displayNumber = card.displayNumber.orEmpty()
            holder = card.holderName.orEmpty()
            number = card.documentNumber.orEmpty()
            if (card.kind == CardKind.BANK_CARD) {
                cardExpiry = card.expiryDate?.let(BankCards::formatExpiry).orEmpty()
            } else {
                expiry = card.expiryDate?.toString().orEmpty()
            }
            cvv = card.securityCode.orEmpty()
            issuer = card.issuer.orEmpty()
            note = card.note.orEmpty()
            favorite = card.favorite
            locked = card.locked
            slots = pictures
            codeOpen = card.code != null
            loaded = true
        }
    }

    val isBank = kind == CardKind.BANK_CARD
    val codeMain = kind == CardKind.LOYALTY
    val kindName = kindLabel(kind)
    val network = if (isBank) BankCards.network(number) else null
    val autoTitle = when {
        cardId != null || !kind.isDocument -> ""
        isBank -> network?.label ?: kindName
        else -> kindName
    }
    val title = typedTitle ?: autoTitle
    val format = pickedFormat ?: CodeRules.suggest(value) ?: CodeFormat.EAN_13
    val color = pickedColor ?: Stores.find(title)?.color?.takeIf { !kind.isDocument } ?: kind.defaultColor
    val check = remember(format, value) { CodeRules.check(format, value) }
    val code = (check as? CodeCheck.Valid)?.let { Code(format, it.value) }
    val matrix = rememberBarcode(code)
    val drawable = code == null || matrix != null
    // Only a loyalty card needs a code, and not when it is kept as a picture; one typed in must be right.
    val codeOptional = value.isBlank() && (!codeMain || slots.isNotEmpty())
    val showCode = codeMain || codeOpen || value.isNotBlank()
    val expiryDate = if (isBank) {
        BankCards.parseExpiry(cardExpiry)?.let(BankCards::lastDay)
    } else {
        expiry.takeIf { it.isNotEmpty() }?.let(LocalDate::parse)
    }
    val frontSlot = slots.firstOrNull { it.side == PictureSide.FRONT } ?: slots.firstOrNull()
    val frontPicture by rememberPicture(frontSlot?.let { slotFile(it) }, PREVIEW_SIDE)

    val dirty = loaded && when (val o = original) {
        null -> cardId == null && (
            typedTitle?.isNotBlank() == true || value.isNotBlank() || displayNumber.isNotBlank() ||
                holder.isNotBlank() || number.isNotBlank() || expiry.isNotEmpty() || cardExpiry.isNotEmpty() ||
                cvv.isNotEmpty() || issuer.isNotBlank() || note.isNotBlank() || favorite || pickedColor != null ||
                pickedFormat != null || slots.isNotEmpty() || locked != isBank
            )
        else -> title != o.title || color != o.color || value != o.codeValue.orEmpty() ||
            (value.isNotBlank() && format != o.codeFormat) || displayNumber != o.displayNumber.orEmpty() ||
            holder != o.holderName.orEmpty() || number != o.documentNumber.orEmpty() || expiryDate != o.expiryDate ||
            cvv != o.securityCode.orEmpty() || issuer != o.issuer.orEmpty() || note != o.note.orEmpty() ||
            favorite != o.favorite || locked != o.locked || slots != originalSlots
    }
    val leave = { if (dirty) dialog = EditDialog.DISCARD else onDone() }
    BackHandler(enabled = dirty && cropSource == null) { dialog = EditDialog.DISCARD }

    /** A waiting picture that nothing will save any more. */
    fun drop(slot: PictureSlot?) {
        if (slot?.waiting != true) return
        container.applicationScope.launch(Dispatchers.IO) { container.images.dropWaiting(slot.name) }
    }

    fun applyMrz(result: DocumentRead.Text, side: PictureSide, before: ReadState?) {
        val mrz = result.mrz
        if (mrz == null) {
            // A side without the zone (an ID card's front, a passport's visa page) is no failure.
            readState = when {
                before == ReadState.READ -> before
                result.looksLikeMrz || side == kind.mrzSide -> ReadState.MRZ_FAILED
                else -> before
            }
            return
        }
        val marks = read.toMutableSet()
        if (holder.isBlank() || ReadField.HOLDER in marks) {
            holder = mrz.holderName
            marks += ReadField.HOLDER
        }
        if (number.isBlank() || ReadField.NUMBER in marks) {
            number = mrz.number
            marks += ReadField.NUMBER
        }
        if (expiry.isEmpty() || ReadField.EXPIRY in marks) {
            expiry = mrz.expiryDate.toString()
            marks += ReadField.EXPIRY
        }
        read = marks.toList()
        birth = mrz.birthDate?.let { "$it|${mrz.sex ?: ""}" }
        readState = ReadState.READ
    }

    fun applyBank(card: BankCardRead, before: ReadState?) {
        val marks = read.toMutableSet()
        card.number?.takeIf { number.isBlank() || ReadField.NUMBER in marks }?.let {
            number = it
            marks += ReadField.NUMBER
        }
        card.expiry?.takeIf { cardExpiry.isEmpty() || ReadField.EXPIRY in marks }?.let {
            cardExpiry = BankCards.formatExpiry(BankCards.lastDay(it))
            marks += ReadField.EXPIRY
        }
        card.name?.takeIf { holder.isBlank() || ReadField.HOLDER in marks }?.let {
            holder = it
            marks += ReadField.HOLDER
        }
        read = marks.toList()
        readState = when {
            !card.isEmpty -> ReadState.READ
            before == ReadState.READ -> before
            else -> ReadState.NOTHING_FOUND
        }
    }

    /** Reads the picture's text (the MRZ, a bank card's number) into the fields. */
    suspend fun readText(bitmap: Bitmap, side: PictureSide) {
        if (kind.mrzSide == null && !isBank) return
        val before = readState
        readState = ReadState.READING
        when (val result = DocumentText.read(context, bitmap, onDownload = { readState = ReadState.DOWNLOADING })) {
            DocumentRead.Unavailable -> readState = ReadState.UNAVAILABLE
            is DocumentRead.Text -> if (isBank) applyBank(result.bankCard, before) else applyMrz(result, side, before)
        }
    }

    /** A new picture goes where the scan was asked for, then its text is read. */
    suspend fun place(bitmap: Bitmap, name: String, nth: Int) {
        val (placed, replaced) = placePicture(slots, kind, ScanTarget.fromKey(scanTarget), nth, name)
        val slot = placed.firstOrNull { it.name == name && it.waiting }
        if (slot == null) {
            drop(PictureSlot(PictureSide.PAGE, name, waiting = true))
            return
        }
        slots = placed
        drop(replaced)
        readText(bitmap, slot.side)
    }

    fun addPages(uris: List<Uri>) {
        scope.launch {
            busy = true
            try {
                uris.forEachIndexed { nth, uri ->
                    val bitmap = PictureReader.loadScan(context, uri) ?: return@forEachIndexed
                    val name = withContext(Dispatchers.IO) { runCatching { container.images.writeWaiting(bitmap) }.getOrNull() }
                    if (name != null) place(bitmap, name, nth)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                Toast.makeText(context, R.string.picture_keep_failed, Toast.LENGTH_LONG).show()
            } finally {
                busy = false
            }
        }
    }

    // Phones without Google Play services: a picture from the gallery, cropped by hand.
    val pickInstead = rememberPicturePicker { uri ->
        scope.launch {
            val bitmap = PictureReader.load(context, uri)
            if (bitmap == null) {
                Toast.makeText(context, R.string.picture_error_title, Toast.LENGTH_LONG).show()
            } else {
                cropBox = CropBox.whole(bitmap.width, bitmap.height)
                cropSource = bitmap
            }
        }
    }
    val scanner = rememberDocumentScanner(onPages = ::addPages, onUnavailable = pickInstead)
    val startScan = { target: ScanTarget ->
        scanTarget = target.key
        scanner(target.pageLimit(kind, slots.size))
    }

    fun keepCropped() {
        val bitmap = cropSource ?: return
        val box = cropBox ?: CropBox.whole(bitmap.width, bitmap.height)
        cropSource = null
        scope.launch {
            busy = true
            try {
                val name = withContext(Dispatchers.IO) { runCatching { writeCropped(container.images, bitmap, box) }.getOrNull() }
                if (name == null) {
                    Toast.makeText(context, R.string.picture_keep_failed, Toast.LENGTH_LONG).show()
                } else {
                    place(bitmap, name, 0)
                }
            } finally {
                busy = false
            }
        }
    }

    LaunchedEffect(scanFirst) {
        if (scanFirst && cardId == null && !scanAsked) {
            scanAsked = true
            startScan(ScanTarget.ALL)
        }
    }

    fun save() {
        showErrors = true
        val codeReady = code != null && matrix != null
        val bankReady = !isBank || (
            BankCards.isValid(number) &&
                (cardExpiry.isEmpty() || BankCards.parseExpiry(cardExpiry) != null) &&
                (cvv.isEmpty() || cvv.length >= 3)
            )
        if (saving || busy || title.isBlank() || !(codeReady || codeOptional) || !bankReady) return
        if (cardId != null && original == null) return
        saving = true
        val card = (original ?: Card(title = "", color = 0)).copy(
            kind = kind,
            title = title.trim(),
            color = color,
            codeFormat = if (codeReady) format else null,
            codeValue = if (codeReady) code.value else null,
            displayNumber = displayNumber.trim().ifEmpty { null },
            holderName = holder.trim().ifEmpty { null },
            documentNumber = number.trim().ifEmpty { null },
            securityCode = cvv.ifEmpty { null },
            issuer = issuer.trim().ifEmpty { null },
            expiryDate = expiryDate,
            note = note.trim().ifEmpty { null },
            favorite = favorite,
            locked = locked || isBank,
        )
        scope.launch {
            repository.save(card, slots)
            val settings = container.settings
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && card.expiryDate != null &&
                card.remindersMode != RemindersMode.OFF && !settings.notificationsAsked && !container.reminders.notifications.allowed
            ) {
                settings.notificationsAsked = true
                askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                onDone()
            }
        }
    }

    // Not a frame of a locked card before its lock is known.
    if (cardId != null && original == null) {
        Box(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        )
        return
    }

    SecureWindow(enabled = isBank || locked)
    LockGate(locked = original?.locked == true, title = original?.title.orEmpty(), onBack = onDone, once = true) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            when {
                                cardId != null -> stringResource(R.string.card_edit)
                                kind.isDocument -> kindName
                                else -> stringResource(R.string.card_new)
                            },
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = leave) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back))
                        }
                    },
                    actions = {
                        TextButton(onClick = ::save, enabled = loaded && !saving && !busy) {
                            Text(stringResource(R.string.save), fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                )
            },
        ) { padding ->
            val side = Modifier.padding(horizontal = 20.dp)
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .consumeWindowInsets(padding)
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .readingWidth()
                    .padding(top = 8.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (isBank) {
                    BankCardFace(
                        color = color,
                        title = title.ifBlank { kindName },
                        network = network,
                        number = BankCards.grouped(number),
                        name = holder.uppercase(),
                        expiry = cardExpiry,
                        modifier = side,
                    )
                } else if (!kind.isDocument) {
                    CardPreview(title, color, code, matrix, displayNumber, frontPicture, side)
                }

                if (kind.isDocument) {
                    PictureSlots(
                        kind = kind,
                        slots = slots,
                        title = stringResource(if (isBank) R.string.pictures_optional else R.string.pictures_document),
                        busy = busy,
                        onScan = startScan,
                        onRemove = { slot ->
                            slots = slots - slot
                            drop(slot)
                        },
                        modifier = side,
                    )
                }
                readState?.let { ReadBanner(it, side) }
                birth?.let { offered ->
                    val (date, sex) = offered.split('|')
                    val dateText = formatDate(LocalDate.parse(date))
                    val line = when (sex) {
                        "M" -> stringResource(R.string.note_birth_sex, dateText, stringResource(R.string.sex_male))
                        "F" -> stringResource(R.string.note_birth_sex, dateText, stringResource(R.string.sex_female))
                        else -> stringResource(R.string.note_birth, dateText)
                    }
                    OutlinedButton(
                        onClick = {
                            note = listOf(note.trim(), line).filter { it.isNotEmpty() }.joinToString("\n")
                            birth = null
                        },
                        modifier = side.fillMaxWidth(),
                    ) {
                        Icon(Icons.Rounded.NoteAdd, contentDescription = null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.note_birth_add), textAlign = TextAlign.Center)
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val nameError = showErrors && title.isBlank()
                    OutlinedTextField(
                        value = title,
                        onValueChange = { typedTitle = it },
                        label = { Text(stringResource(R.string.field_name)) },
                        singleLine = true,
                        isError = nameError,
                        supportingText = if (nameError) ({ Text(stringResource(R.string.error_name)) }) else null,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
                        modifier = side
                            .fillMaxWidth()
                            .focusRequester(nameFocus),
                    )
                    if (!kind.isDocument) {
                        StoreChips(
                            title = title,
                            onPick = { store ->
                                typedTitle = store.name
                                // The store's color, until a color is picked by hand again.
                                pickedColor = null
                            },
                        )
                    }
                }

                if (isBank) {
                    CardNumberField(
                        digits = number,
                        onDigits = {
                            number = it
                            read = read - ReadField.NUMBER
                        },
                        showErrors = showErrors,
                        read = ReadField.NUMBER in read,
                        modifier = side,
                    )
                    OutlinedTextField(
                        value = holder,
                        onValueChange = {
                            holder = it.uppercase()
                            read = read - ReadField.HOLDER
                        },
                        label = { Text(stringResource(R.string.bank_name)) },
                        singleLine = true,
                        supportingText = if (ReadField.HOLDER in read) ({ ReadMark() }) else null,
                        keyboardOptions = NameOnCard,
                        modifier = side.fillMaxWidth(),
                    )
                    Row(side, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CardExpiryField(
                            text = cardExpiry,
                            onText = {
                                cardExpiry = it
                                read = read - ReadField.EXPIRY
                            },
                            showErrors = showErrors,
                            read = ReadField.EXPIRY in read,
                            modifier = Modifier.weight(1f),
                        )
                        CvvField(cvv, onText = { cvv = it }, showErrors = showErrors, modifier = Modifier.weight(1f))
                    }
                    OutlinedTextField(
                        value = issuer,
                        onValueChange = { issuer = it },
                        label = { Text(stringResource(R.string.bank_issuer)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
                        modifier = side.fillMaxWidth(),
                    )
                } else if (kind != CardKind.LOYALTY) {
                    if (kind.isDocument) {
                        OutlinedTextField(
                            value = holder,
                            onValueChange = {
                                holder = it
                                read = read - ReadField.HOLDER
                            },
                            label = { Text(stringResource(R.string.field_holder)) },
                            singleLine = true,
                            supportingText = if (ReadField.HOLDER in read) ({ ReadMark() }) else null,
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
                            modifier = side.fillMaxWidth(),
                        )
                    }
                    OutlinedTextField(
                        value = number,
                        onValueChange = {
                            number = it
                            read = read - ReadField.NUMBER
                        },
                        label = { Text(stringResource(numberLabel(kind))) },
                        singleLine = true,
                        supportingText = if (ReadField.NUMBER in read) ({ ReadMark() }) else null,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Characters,
                            autoCorrectEnabled = false,
                            imeAction = ImeAction.Next,
                        ),
                        modifier = side.fillMaxWidth(),
                    )
                    DateField(
                        label = stringResource(R.string.field_valid_until),
                        date = expiryDate,
                        onDate = {
                            expiry = it?.toString().orEmpty()
                            read = read - ReadField.EXPIRY
                        },
                        read = ReadField.EXPIRY in read,
                        modifier = side,
                    )
                }

                ColorChoice(color = color, onPick = { pickedColor = it }, onOther = { dialog = EditDialog.COLOR }, modifier = side)

                if (showCode) {
                    CodeFields(
                        format = format,
                        automatic = pickedFormat == null,
                        allowAutomatic = cardId == null || original?.codeFormat == null,
                        value = value,
                        onValue = { value = it },
                        onFormat = { pickedFormat = it },
                        check = check,
                        drawable = drawable,
                        showErrors = showErrors && !codeOptional,
                        modifier = side,
                    )
                    OutlinedTextField(
                        value = displayNumber,
                        onValueChange = { displayNumber = it },
                        label = { Text(stringResource(R.string.field_display_number)) },
                        supportingText = { Text(stringResource(R.string.field_display_number_hint)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        modifier = side.fillMaxWidth(),
                    )
                } else {
                    TextButton(onClick = { codeOpen = true }, modifier = Modifier.padding(horizontal = 8.dp)) {
                        Icon(Icons.Outlined.QrCode2, contentDescription = null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.code_add))
                    }
                }

                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text(stringResource(R.string.field_note)) },
                    minLines = 2,
                    maxLines = 5,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = side.fillMaxWidth(),
                )

                FavoriteSwitch(favorite, onChange = { favorite = it }, modifier = side)
                SwitchCard(
                    icon = Icons.Rounded.Lock,
                    iconTint = MaterialTheme.colorScheme.primary,
                    title = stringResource(R.string.lock_title),
                    hint = stringResource(
                        when {
                            isBank -> R.string.lock_bank_hint
                            !phoneSecure -> R.string.lock_no_screen_lock
                            else -> R.string.lock_hint
                        },
                    ),
                    checked = locked || isBank,
                    enabled = !isBank && (phoneSecure || locked),
                    onChange = { locked = it },
                    modifier = side,
                )

                if (!kind.isDocument) {
                    PictureSlots(
                        kind = kind,
                        slots = slots,
                        title = stringResource(R.string.pictures_optional),
                        busy = busy,
                        onScan = startScan,
                        onRemove = { slot ->
                            slots = slots - slot
                            drop(slot)
                        },
                        modifier = side,
                    )
                }

                if (cardId != null) {
                    OutlinedButton(
                        onClick = { dialog = EditDialog.DELETE },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                        modifier = side.fillMaxWidth(),
                    ) {
                        Icon(Icons.Rounded.Delete, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.delete_card))
                    }
                }
            }
        }

        cropSource?.let { bitmap ->
            CropOverlay(
                bitmap = bitmap,
                box = cropBox ?: CropBox.whole(bitmap.width, bitmap.height),
                onBox = { cropBox = it },
                onCancel = { cropSource = null },
                onDone = ::keepCropped,
            )
        }
    }

    when (dialog) {
        EditDialog.DISCARD -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text(stringResource(R.string.discard_title)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        dialog = null
                        // New pictures are not kept anywhere once their form is gone.
                        slots.forEach(::drop)
                        onDone()
                    },
                ) { Text(stringResource(R.string.discard)) }
            },
            dismissButton = {
                TextButton(onClick = { dialog = null }) { Text(stringResource(R.string.keep_editing)) }
            },
        )
        EditDialog.DELETE -> if (cardId != null) {
            DeleteCardDialog(
                cardId = cardId,
                title = original?.title ?: title,
                onConfirm = { removeEvents ->
                    dialog = null
                    scope.launch {
                        // The home screen offers "Undo".
                        repository.delete(cardId, removeEvents)
                        onDeleted()
                    }
                },
                onDismiss = { dialog = null },
            )
        }
        EditDialog.COLOR -> ColorPickerDialog(
            initial = color,
            onPick = {
                pickedColor = it
                dialog = null
            },
            onDismiss = { dialog = null },
        )
        null -> Unit
    }
}

/** The label of a document's number field. */
private fun numberLabel(kind: CardKind): Int = when (kind) {
    CardKind.PASSPORT -> R.string.field_passport_number
    CardKind.DRIVING_LICENSE -> R.string.field_license_number
    CardKind.HEALTH_CARD -> R.string.field_health_number
    CardKind.ID_CARD -> R.string.field_document_number
    else -> R.string.field_other_number
}

/** The picture of a card kept as one is read this big for the preview. */
private const val PREVIEW_SIDE = 1200
