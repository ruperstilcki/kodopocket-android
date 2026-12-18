package app.kodopocket.ui.common

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import app.kodopocket.R
import app.kodopocket.domain.Expiry
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** "3. 10. 2029." in Serbian, the way it is written by hand; the language's own way otherwise. */
fun formatDate(date: LocalDate, locale: Locale): String =
    if (locale.language == "sr") {
        DateTimeFormatter.ofPattern("d. M. yyyy.", locale).format(date)
    } else {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).format(date)
    }

@Composable
fun formatDate(date: LocalDate): String = formatDate(date, LocalConfiguration.current.locales[0])

/** "9:00" in Serbian; the language's own short time otherwise ("9:00 AM"). */
fun formatTime(time: LocalTime, locale: Locale): String =
    if (locale.language == "sr") {
        DateTimeFormatter.ofPattern("H:mm", locale).format(time)
    } else {
        DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale).format(time)
    }

@Composable
fun formatTime(time: LocalTime): String = formatTime(time, LocalConfiguration.current.locales[0])

/** "3. 8. 2029. u 9:00". */
@Composable
fun formatMoment(moment: ZonedDateTime): String =
    stringResource(R.string.date_at_time, formatDate(moment.toLocalDate()), formatTime(moment.toLocalTime()))

/** "još 2 god. i 9 mes.", "još 12 dana", "Isteklo", with the color it is shown in. */
@Composable
fun expiryText(lastDay: LocalDate, today: LocalDate = LocalDate.now()): Pair<String, Color> =
    when (val expiry = Expiry.of(lastDay, today)) {
        Expiry.Expired -> stringResource(R.string.expiry_expired) to MaterialTheme.colorScheme.error
        is Expiry.Soon -> (
            if (expiry.days == 0) stringResource(R.string.expiry_today)
            else pluralStringResource(R.plurals.expiry_days_left, expiry.days, expiry.days)
            ) to ExpiringSoon
        is Expiry.Valid -> {
            val years = pluralStringResource(R.plurals.years_short, expiry.years, expiry.years)
            val months = pluralStringResource(R.plurals.months_short, expiry.months, expiry.months)
            when {
                expiry.years > 0 && expiry.months > 0 -> stringResource(R.string.expiry_left_two, years, months)
                expiry.years > 0 -> stringResource(R.string.expiry_left, years)
                else -> stringResource(R.string.expiry_left, months)
            } to MaterialTheme.colorScheme.onSurfaceVariant
        }
    }

/** Orange for "expires soon", readable in both themes. */
val ExpiringSoon = Color(0xFFC45F00)

/** 6,3 MB, 25 MB, 20 KB: a size as people read it (1 MB = 1024 KB, as Android counts the backup limit). */
fun formatSize(bytes: Long, locale: Locale): String {
    val kb = bytes / 1024.0
    if (kb < 1000) return String.format(locale, "%d KB", kotlin.math.ceil(kb).toLong().coerceAtLeast(1))
    val mb = kotlin.math.round(kb / 1024 * 10) / 10
    return if (mb >= 100 || mb % 1.0 == 0.0) String.format(locale, "%.0f MB", mb) else String.format(locale, "%.1f MB", mb)
}

@Composable
fun formatSize(bytes: Long): String = formatSize(bytes, LocalConfiguration.current.locales[0])
