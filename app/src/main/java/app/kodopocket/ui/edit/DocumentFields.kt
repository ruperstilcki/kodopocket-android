package app.kodopocket.ui.edit

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import app.kodopocket.R
import app.kodopocket.domain.BankCards
import app.kodopocket.ui.common.ExpiringSoon
import app.kodopocket.ui.common.formatDate
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** How reading text from a picture went (SPEC §7.5), shown above the fields. */
internal enum class ReadState { READING, DOWNLOADING, READ, MRZ_FAILED, NOTHING_FOUND, UNAVAILABLE }

/** Fields the picture filled in; they keep a "check it" mark until they are changed. */
internal object ReadField {
    const val HOLDER = "holder"
    const val NUMBER = "number"
    const val EXPIRY = "expiry"
}

/** The line under a field filled from the picture. */
@Composable
internal fun ReadMark() {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = ExpiringSoon, modifier = Modifier.size(14.dp))
        Text(stringResource(R.string.read_check), color = ExpiringSoon, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
internal fun ReadBanner(state: ReadState, modifier: Modifier = Modifier) {
    val (text, tone) = when (state) {
        ReadState.READING -> stringResource(R.string.read_reading) to null
        ReadState.DOWNLOADING -> stringResource(R.string.read_downloading) to null
        ReadState.READ -> stringResource(R.string.read_done) to true
        ReadState.MRZ_FAILED -> stringResource(R.string.read_mrz_failed) to false
        ReadState.NOTHING_FOUND -> stringResource(R.string.read_nothing) to false
        ReadState.UNAVAILABLE -> stringResource(R.string.read_unavailable) to false
    }
    val color = when (tone) {
        true -> MaterialTheme.colorScheme.primary
        false -> ExpiringSoon
        null -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when (tone) {
                null -> CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                true -> Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
                false -> Icon(Icons.Rounded.Info, contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
            }
            Text(text, style = MaterialTheme.typography.bodyMedium, color = if (tone == null) Color.Unspecified else color)
        }
    }
}

/**
 * A date picked from a calendar (the field itself does not type), for a document's "valid
 * until". It can be cleared.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DateField(
    label: String,
    date: LocalDate?,
    onDate: (LocalDate?) -> Unit,
    read: Boolean,
    modifier: Modifier = Modifier,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    val presses = remember { MutableInteractionSource() }
    LaunchedEffect(presses) {
        presses.interactions.collect { if (it is PressInteraction.Release) open = true }
    }
    OutlinedTextField(
        value = date?.let { formatDate(it) }.orEmpty(),
        onValueChange = {},
        readOnly = true,
        singleLine = true,
        label = { Text(label) },
        interactionSource = presses,
        supportingText = if (read) ({ ReadMark() }) else null,
        trailingIcon = {
            if (date != null) {
                IconButton(onClick = { onDate(null) }) {
                    Icon(Icons.Rounded.Clear, contentDescription = stringResource(R.string.date_clear))
                }
            } else {
                IconButton(onClick = { open = true }) {
                    Icon(Icons.Rounded.CalendarMonth, contentDescription = stringResource(R.string.date_pick))
                }
            }
        },
        modifier = modifier.fillMaxWidth(),
    )
    if (open) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = date?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli(),
            yearRange = 1990..2100,
        )
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        state.selectedDateMillis?.let { onDate(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
                        open = false
                    },
                ) { Text(stringResource(R.string.ok)) }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text(stringResource(R.string.cancel)) } },
        ) {
            DatePicker(state)
        }
    }
}

/** The card number in its printed groups while typing (the field keeps only the digits). */
internal object CardNumberGroups : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val digits = text.text
        val grouped = BankCards.grouped(digits)
        // Where each digit lands once spaces are put in, and back.
        val toGrouped = IntArray(digits.length + 1)
        var at = 0
        for (i in digits.indices) {
            while (at < grouped.length && grouped[at] == ' ') at++
            toGrouped[i] = at
            at++
        }
        toGrouped[digits.length] = grouped.length
        return TransformedText(
            AnnotatedString(grouped),
            object : OffsetMapping {
                override fun originalToTransformed(offset: Int): Int = toGrouped[offset.coerceIn(0, digits.length)]

                override fun transformedToOriginal(offset: Int): Int =
                    grouped.take(offset.coerceIn(0, grouped.length)).count { it != ' ' }
            },
        )
    }
}

/** Bank card number: digits only, grouped, with the network and the Luhn check under it (SPEC §5.1). */
@Composable
internal fun CardNumberField(digits: String, onDigits: (String) -> Unit, showErrors: Boolean, read: Boolean, modifier: Modifier = Modifier) {
    val complete = digits.length >= BankCards.MIN_LENGTH
    val valid = BankCards.isValid(digits)
    val wrong = (showErrors || complete) && !valid
    val network = BankCards.network(digits)
    OutlinedTextField(
        value = digits,
        onValueChange = { typed -> onDigits(BankCards.digits(typed).take(BankCards.MAX_LENGTH)) },
        label = { Text(stringResource(R.string.bank_number)) },
        singleLine = true,
        isError = wrong,
        visualTransformation = CardNumberGroups,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, autoCorrectEnabled = false, imeAction = ImeAction.Next),
        supportingText = when {
            read && !wrong -> ({ ReadMark() })
            digits.isEmpty() && !showErrors -> null
            wrong && digits.isEmpty() -> ({ CheckText(stringResource(R.string.bank_number_missing), ok = false) })
            wrong && complete -> ({ CheckText(stringResource(R.string.bank_number_wrong), ok = false) })
            wrong -> ({ CheckText(stringResource(R.string.bank_number_short), ok = false) })
            valid -> ({ CheckText(stringResource(R.string.bank_number_ok, network?.label ?: stringResource(R.string.kind_bank_card)), ok = true) })
            else -> network?.let { ({ Text(it.label) }) }
        },
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
private fun CheckText(text: String, ok: Boolean) {
    val tint = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline, contentDescription = null, tint = tint, modifier = Modifier.size(14.dp))
        Text(text, color = tint, fontWeight = FontWeight.SemiBold)
    }
}

/**
 * The expiry date's slash after the month, while typing. The field itself keeps only the digits:
 * a slash put into the text would leave the cursor before the last digit, and "1230" would become
 * "12/03" (seen on a Xiaomi keyboard).
 */
internal object ExpirySlash : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val digits = text.text
        val shown = BankCards.typedExpiry(digits)
        val slash = shown.length > digits.length
        return TransformedText(
            AnnotatedString(shown),
            object : OffsetMapping {
                override fun originalToTransformed(offset: Int): Int {
                    val at = offset.coerceIn(0, digits.length)
                    return if (slash && at > 2) at + 1 else at
                }

                override fun transformedToOriginal(offset: Int): Int {
                    val at = offset.coerceIn(0, shown.length)
                    return (if (slash && at > 2) at - 1 else at).coerceAtMost(digits.length)
                }
            },
        )
    }
}

/** "MM/GG", the slash put in on its own; valid until the last day of that month. */
@Composable
internal fun CardExpiryField(text: String, onText: (String) -> Unit, showErrors: Boolean, read: Boolean, modifier: Modifier = Modifier) {
    val parsed = BankCards.parseExpiry(text)
    val wrong = text.isNotEmpty() && (text.length == 5 || showErrors) && parsed == null
    OutlinedTextField(
        value = BankCards.digits(text),
        onValueChange = { onText(BankCards.typedExpiry(it)) },
        label = { Text(stringResource(R.string.bank_expiry)) },
        placeholder = { Text(stringResource(R.string.bank_expiry_placeholder)) },
        singleLine = true,
        isError = wrong,
        visualTransformation = ExpirySlash,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
        supportingText = when {
            wrong -> ({ CheckText(stringResource(R.string.bank_expiry_wrong), ok = false) })
            read -> ({ ReadMark() })
            parsed != null -> ({ Text(stringResource(R.string.bank_expiry_until, formatDate(BankCards.lastDay(parsed)))) })
            else -> null
        },
        modifier = modifier,
    )
}

/** CVV / CVC: 3 or 4 digits, hidden until shown. Never read from a picture. */
@Composable
internal fun CvvField(text: String, onText: (String) -> Unit, showErrors: Boolean, modifier: Modifier = Modifier) {
    var shown by remember { mutableStateOf(false) }
    val wrong = text.isNotEmpty() && text.length < 3 && showErrors
    OutlinedTextField(
        value = text,
        onValueChange = { onText(BankCards.digits(it).take(4)) },
        label = { Text(stringResource(R.string.bank_cvv)) },
        singleLine = true,
        isError = wrong,
        visualTransformation = if (shown) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Next),
        trailingIcon = {
            IconButton(onClick = { shown = !shown }) {
                Icon(
                    if (shown) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                    contentDescription = stringResource(if (shown) R.string.hide else R.string.show),
                )
            }
        },
        supportingText = if (wrong) ({ CheckText(stringResource(R.string.bank_cvv_wrong), ok = false) }) else null,
        modifier = modifier,
    )
}

/** Name on a bank card: capitals, as printed. */
internal val NameOnCard = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false, imeAction = ImeAction.Next)
