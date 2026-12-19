package app.kodopocket.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight

/** Colors from the approved design (SPEC §12, canvas „KodoPocket: predlog izgleda“). */
private val LightColors = lightColorScheme(
    primary = Color(0xFF0A6B5C),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE2F0EC),
    onPrimaryContainer = Color(0xFF0A4F44),
    secondary = Color(0xFF0A6B5C),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE2F0EC),
    onSecondaryContainer = Color(0xFF0A4F44),
    tertiary = Color(0xFF0A6B5C),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFE2F0EC),
    onTertiaryContainer = Color(0xFF0A4F44),
    inverseSurface = Color(0xFF22262C),
    inverseOnSurface = Color(0xFFEEF0F3),
    inversePrimary = Color(0xFF6FD8BE),
    surfaceTint = Color(0xFF0A6B5C),
    background = Color(0xFFF4F5F7),
    onBackground = Color(0xFF111418),
    surface = Color(0xFFF4F5F7),
    onSurface = Color(0xFF111418),
    surfaceVariant = Color(0xFFE4E7EC),
    onSurfaceVariant = Color(0xFF5B6270),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFFFFFFF),
    surfaceContainerHighest = Color(0xFFE4E7EC),
    // Field edges and the off switch: at least 3:1 against the background and the cards (WCAG 1.4.11).
    outline = Color(0xFF858B95),
    outlineVariant = Color(0xFFE2E5EA),
    error = Color(0xFFB42318),
    onError = Color(0xFFFFFFFF),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF3FB59A),
    onPrimary = Color(0xFF0F1114),
    primaryContainer = Color(0xFF173A33),
    onPrimaryContainer = Color(0xFF6FD8BE),
    secondary = Color(0xFF3FB59A),
    onSecondary = Color(0xFF0F1114),
    secondaryContainer = Color(0xFF173A33),
    onSecondaryContainer = Color(0xFF6FD8BE),
    tertiary = Color(0xFF3FB59A),
    onTertiary = Color(0xFF0F1114),
    tertiaryContainer = Color(0xFF173A33),
    onTertiaryContainer = Color(0xFF6FD8BE),
    inverseSurface = Color(0xFFEEF0F3),
    inverseOnSurface = Color(0xFF111418),
    inversePrimary = Color(0xFF0A6B5C),
    surfaceTint = Color(0xFF3FB59A),
    background = Color(0xFF0F1114),
    onBackground = Color(0xFFEEF0F3),
    surface = Color(0xFF0F1114),
    onSurface = Color(0xFFEEF0F3),
    surfaceVariant = Color(0xFF2A2F36),
    onSurfaceVariant = Color(0xFFA3A9B3),
    surfaceContainerLowest = Color(0xFF1A1D22),
    surfaceContainerLow = Color(0xFF1A1D22),
    surfaceContainer = Color(0xFF1A1D22),
    surfaceContainerHigh = Color(0xFF22262C),
    surfaceContainerHighest = Color(0xFF2A2F36),
    outline = Color(0xFF646B75),
    outlineVariant = Color(0xFF2A2F36),
    error = Color(0xFFFF8A80),
    onError = Color(0xFF0F1114),
)

private val Base = Typography()

private val AppTypography = Base.copy(
    headlineMedium = Base.headlineMedium.copy(fontWeight = FontWeight.Bold),
    headlineSmall = Base.headlineSmall.copy(fontWeight = FontWeight.Bold),
    titleLarge = Base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
    titleMedium = Base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
)

@Composable
fun KodoPocketTheme(dark: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (dark) DarkColors else LightColors,
        typography = AppTypography,
        content = content,
    )
}
