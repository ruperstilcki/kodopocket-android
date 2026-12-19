package app.kodopocket.ui.edit

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kodopocket.R
import app.kodopocket.barcode.BarcodeEncoder
import app.kodopocket.barcode.BarcodeMatrix
import app.kodopocket.domain.CardLook
import app.kodopocket.domain.CheckDigit
import app.kodopocket.domain.Code
import app.kodopocket.domain.CodeCheck
import app.kodopocket.domain.CodeError
import app.kodopocket.domain.CodeFormat
import app.kodopocket.domain.CodeRules
import app.kodopocket.domain.ColorName
import app.kodopocket.domain.Store
import app.kodopocket.domain.Stores
import app.kodopocket.ui.common.BarcodeImage
import app.kodopocket.ui.common.barcodeSize
import app.kodopocket.ui.common.cardColors
import java.util.Locale
import kotlinx.coroutines.delay

/** Ink of the code and its number: always dark on the white panel, in both themes (SPEC §6.3). */
private val Ink = Color(0xFF111418)

/** Formats whose letters are upper case only, so the keyboard starts in capitals. */
private val UpperCaseFormats = setOf(CodeFormat.CODE_39, CodeFormat.CODE_93, CodeFormat.CODABAR)

/** The card as it will look, with its code drawn live on a white panel (SPEC §6.2). */
@Composable
internal fun CardPreview(
    title: String,
    color: Int,
    code: Code?,
    matrix: BarcodeMatrix?,
    displayNumber: String,
    picture: ImageBitmap?,
    modifier: Modifier,
) {
    val colors = cardColors(color)
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.background)
            .then(if (colors.outline != null) Modifier.border(1.dp, colors.outline, shape) else Modifier)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                title.ifBlank { "…" },
                color = colors.content,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(stringResource(R.string.preview), color = colors.content, style = MaterialTheme.typography.labelMedium)
        }
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(Color.White)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (code != null && matrix != null) {
                BarcodeImage(
                    matrix,
                    color = Ink,
                    modifier = Modifier
                        .then(if (code.format.square) Modifier.width(150.dp) else Modifier)
                        .barcodeSize(matrix, linearHeight = 64.dp),
                )
                Text(
                    displayNumber.trim().ifEmpty { BarcodeEncoder.humanText(code) },
                    color = Ink,
                    style = MaterialTheme.typography.bodySmall,
                    letterSpacing = 2.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            } else if (picture != null) {
                Image(
                    picture,
                    contentDescription = stringResource(R.string.card_picture_description),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 160.dp),
                )
            } else {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(64.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(stringResource(R.string.code_placeholder), color = Color(0xFF5B6270), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

/** Store names for what was typed; picking one also sets its color (SPEC §8). */
@Composable
internal fun StoreChips(title: String, onPick: (Store) -> Unit) {
    val stores = remember(title) { Stores.suggest(title) }
    if (stores.isEmpty()) return
    val exact = remember(title) { Stores.find(title) }
    Row(
        Modifier
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        stores.forEach { store ->
            FilterChip(
                selected = store == exact,
                onClick = { onPick(store) },
                label = { Text(store.name) },
                leadingIcon = {
                    Box(
                        Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(Color(store.color)),
                    )
                },
            )
        }
    }
}

/** 16 colors in two rows and "Other color…" for any color (SPEC §8). */
@Composable
internal fun ColorChoice(color: Int, onPick: (Int) -> Unit, onOther: () -> Unit, modifier: Modifier) {
    val names = ColorName.entries.map { colorName(it) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(R.string.field_color),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        CardLook.palette.withIndex().chunked(8).forEach { row ->
            // As wide as the screen on a phone; on a wider one the circles stop growing at 52 dp.
            Row(Modifier.widthIn(max = 458.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { (index, swatch) ->
                    Swatch(
                        color = swatch,
                        selected = swatch == color,
                        label = names[index],
                        onClick = { onPick(swatch) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (color !in CardLook.palette) {
                Swatch(color, selected = true, label = hexOf(color), onClick = onOther, modifier = Modifier.size(40.dp))
                Spacer(Modifier.width(4.dp))
            }
            TextButton(onClick = onOther) {
                Icon(Icons.Rounded.Palette, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.color_other))
            }
        }
    }
}

@Composable
internal fun colorName(name: ColorName): String = stringResource(
    when (name) {
        ColorName.RED -> R.string.color_red
        ColorName.BRICK -> R.string.color_brick
        ColorName.ORANGE -> R.string.color_orange
        ColorName.YELLOW -> R.string.color_yellow
        ColorName.LIME -> R.string.color_lime
        ColorName.GREEN -> R.string.color_green
        ColorName.TEAL -> R.string.color_teal
        ColorName.CYAN -> R.string.color_cyan
        ColorName.BLUE -> R.string.color_blue
        ColorName.NAVY -> R.string.color_navy
        ColorName.PURPLE -> R.string.color_purple
        ColorName.MAGENTA -> R.string.color_magenta
        ColorName.BROWN -> R.string.color_brown
        ColorName.GRAY -> R.string.color_gray
        ColorName.BLACK -> R.string.color_black
        ColorName.WHITE -> R.string.color_white
    },
)

/** A round color button; the chosen one has a ring around it. */
@Composable
internal fun Swatch(color: Int, selected: Boolean, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val ring = MaterialTheme.colorScheme.onSurface
    val edge = MaterialTheme.colorScheme.outline
    val screen = MaterialTheme.colorScheme.background.toArgb()
    Box(
        modifier
            .aspectRatio(1f)
            .clip(CircleShape)
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
            .semantics { contentDescription = label }
            .then(if (selected) Modifier.border(2.dp, ring, CircleShape).padding(4.dp) else Modifier)
            .clip(CircleShape)
            .background(Color(color))
            .then(if (CardLook.needsOutline(color, screen)) Modifier.border(1.dp, edge, CircleShape) else Modifier),
    )
}

/** Format menu, the number or content, and what the check says about it (SPEC §6.2). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CodeFields(
    format: CodeFormat,
    automatic: Boolean,
    allowAutomatic: Boolean,
    value: String,
    onValue: (String) -> Unit,
    onFormat: (CodeFormat?) -> Unit,
    check: CodeCheck,
    drawable: Boolean,
    showErrors: Boolean,
    modifier: Modifier,
) {
    var open by remember { mutableStateOf(false) }
    val shown = when {
        !automatic -> format.label
        value.isNotBlank() -> stringResource(R.string.format_auto_value, format.label)
        else -> stringResource(R.string.format_auto)
    }
    val multiLine = !format.linear
    val showCheck = showErrors || value.isNotBlank()

    // The keyboard slides in while the form shrinks, and the field stopped right at its edge with
    // the check line hidden under it. Once the keyboard settles, and whenever the line changes,
    // the field and its line are scrolled fully into view.
    val numberArea = remember { BringIntoViewRequester() }
    var numberFocused by remember { mutableStateOf(false) }
    var areaSize by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current
    val keyboard = WindowInsets.ime.getBottom(density)
    LaunchedEffect(numberFocused, keyboard, showCheck, check) {
        if (numberFocused && keyboard > 0) {
            delay(KEYBOARD_SETTLE_MILLIS)
            // A little room under the line, so it does not sit on the keyboard's edge.
            val room = with(density) { 24.dp.toPx() }
            numberArea.bringIntoView(Rect(0f, 0f, areaSize.width.toFloat(), areaSize.height + room))
        }
    }

    Column(
        modifier
            .bringIntoViewRequester(numberArea)
            .onSizeChanged { areaSize = it },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ExposedDropdownMenuBox(expanded = open, onExpandedChange = { open = it }) {
            OutlinedTextField(
                value = shown,
                onValueChange = {},
                readOnly = true,
                singleLine = true,
                label = { Text(stringResource(R.string.field_format)) },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = open) },
                modifier = Modifier
                    .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                    .fillMaxWidth(),
            )
            ExposedDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                if (allowAutomatic) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.format_auto)) },
                        onClick = {
                            onFormat(null)
                            open = false
                        },
                    )
                }
                CodeFormat.entries.forEach { item ->
                    DropdownMenuItem(
                        text = { Text(item.label) },
                        onClick = {
                            onFormat(item)
                            open = false
                        },
                    )
                }
            }
        }
        OutlinedTextField(
            value = value,
            onValueChange = onValue,
            label = { Text(stringResource(if (format.square) R.string.field_content else R.string.field_number)) },
            singleLine = !multiLine,
            minLines = if (multiLine) 2 else 1,
            maxLines = if (multiLine) 6 else 1,
            isError = showCheck && (check is CodeCheck.Invalid || !drawable),
            keyboardOptions = KeyboardOptions(
                keyboardType = when {
                    !automatic && format.numeric -> KeyboardType.Number
                    // 2D codes may hold any text, also Cyrillic.
                    !automatic && !format.linear -> KeyboardType.Text
                    else -> KeyboardType.Ascii
                },
                capitalization = if (!automatic && format in UpperCaseFormats) KeyboardCapitalization.Characters
                else KeyboardCapitalization.None,
                autoCorrectEnabled = false,
                imeAction = if (multiLine) ImeAction.Default else ImeAction.Next,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { numberFocused = it.isFocused },
        )
        if (showCheck) CheckLine(check, format, drawable)
    }
}

/** How long the keyboard must stay still before the number field is scrolled into view. */
private const val KEYBOARD_SETTLE_MILLIS = 80L

/** One line under the number: an error, or what happened to the check digit. */
@Composable
internal fun CheckLine(check: CodeCheck, format: CodeFormat, drawable: Boolean) {
    val (text, ok) = when {
        check is CodeCheck.Invalid -> codeErrorText(check.error, format) to false
        !drawable -> stringResource(R.string.code_cannot_draw, format.label) to false
        check is CodeCheck.Valid && check.checkDigit == CheckDigit.VERIFIED -> stringResource(R.string.code_check_ok) to true
        check is CodeCheck.Valid && check.checkDigit == CheckDigit.ADDED ->
            stringResource(R.string.code_check_added, check.value.last().toString()) to true
        else -> return
    }
    val tint = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(
            if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(16.dp),
        )
        Text(text, color = tint, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
internal fun codeErrorText(error: CodeError, format: CodeFormat): String = when (error) {
    CodeError.Empty -> stringResource(R.string.code_empty)
    CodeError.DigitsOnly -> stringResource(R.string.code_digits_only)
    is CodeError.Length -> stringResource(R.string.code_length, format.label, error.short, error.full)
    is CodeError.CheckDigit -> stringResource(R.string.code_check_digit, error.expected.toString())
    CodeError.UpcENumberSystem -> stringResource(R.string.code_number_system, format.label)
    CodeError.OddLength -> stringResource(R.string.code_odd, format.label)
    is CodeError.BadCharacter -> stringResource(R.string.code_bad_char, format.label, error.char)
    CodeError.CodabarEnds -> {
        val ends = CodeRules.codabarEnds.map { it.toString() }
        stringResource(R.string.code_codabar_ends, format.label, ends[0], ends[1], ends[2], ends[3])
    }
    is CodeError.TooLong -> stringResource(R.string.code_too_long, error.max)
}

@Composable
internal fun FavoriteSwitch(favorite: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier) {
    SwitchCard(
        icon = Icons.Rounded.StarBorder,
        iconTint = Color(0xFFB87A00),
        title = stringResource(R.string.favorite),
        hint = stringResource(R.string.favorite_hint),
        checked = favorite,
        onChange = onChange,
        modifier = modifier,
    )
}

/** A switch with an icon, a title and a line under it, on its own surface. */
@Composable
internal fun SwitchCard(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    hint: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier,
    enabled: Boolean = true,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier
                .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(icon, contentDescription = null, tint = iconTint)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = checked, onCheckedChange = null, enabled = enabled)
        }
    }
}

/** Any color: hue, saturation and brightness sliders, or a typed code such as #0A6B5C. */
@Composable
internal fun ColorPickerDialog(initial: Int, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    val start = remember { FloatArray(3).also { AndroidColor.colorToHSV(initial, it) } }
    var hue by remember { mutableFloatStateOf(start[0]) }
    var saturation by remember { mutableFloatStateOf(start[1]) }
    var brightness by remember { mutableFloatStateOf(start[2]) }
    var hex by remember { mutableStateOf(hexOf(initial)) }
    val color = AndroidColor.HSVToColor(floatArrayOf(hue, saturation, brightness))

    fun fromHsv(h: Float = hue, s: Float = saturation, v: Float = brightness) {
        hue = h
        saturation = s
        brightness = v
        hex = hexOf(AndroidColor.HSVToColor(floatArrayOf(h, s, v)))
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.color_pick_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(color)),
                )
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.color_hue), style = MaterialTheme.typography.labelLarge)
                Slider(value = hue, onValueChange = { fromHsv(h = it) }, valueRange = 0f..360f)
                Text(stringResource(R.string.color_saturation), style = MaterialTheme.typography.labelLarge)
                Slider(value = saturation, onValueChange = { fromHsv(s = it) })
                Text(stringResource(R.string.color_brightness), style = MaterialTheme.typography.labelLarge)
                Slider(value = brightness, onValueChange = { fromHsv(v = it) })
                OutlinedTextField(
                    value = hex,
                    onValueChange = { typed ->
                        hex = typed
                        parseHex(typed)?.let { parsed ->
                            val hsv = FloatArray(3).also { AndroidColor.colorToHSV(parsed, it) }
                            hue = hsv[0]
                            saturation = hsv[1]
                            brightness = hsv[2]
                        }
                    },
                    label = { Text(stringResource(R.string.color_code)) },
                    singleLine = true,
                    isError = parseHex(hex) == null,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Ascii,
                        capitalization = KeyboardCapitalization.Characters,
                        autoCorrectEnabled = false,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = { TextButton(onClick = { onPick(color) }) { Text(stringResource(R.string.ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

internal fun hexOf(color: Int): String = String.format(Locale.ROOT, "#%06X", color and 0xFFFFFF)

internal fun parseHex(text: String): Int? =
    Regex("""#?([0-9a-fA-F]{6})""").matchEntire(text.trim())?.let { (0xFF000000 or it.groupValues[1].toLong(16)).toInt() }
