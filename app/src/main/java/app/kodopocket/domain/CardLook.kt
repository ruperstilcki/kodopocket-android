package app.kodopocket.domain

import java.text.Normalizer
import kotlin.math.pow

/** Colors, initials and text color of a card (SPEC §8). No store logos: they are trademarks. */
object CardLook {

    /** The 16 colors of the form, in two rows of eight. Names are in [ColorName]. */
    val palette: List<Int> = listOf(
        0xFFC62828, 0xFFE64A19, 0xFFF57C00, 0xFFF2B705, 0xFF7CB342, 0xFF2E7D32, 0xFF00695C, 0xFF00838F,
        0xFF0B4EA2, 0xFF1A2A4F, 0xFF6A2C8C, 0xFFAD1457, 0xFF5D4037, 0xFF37474F, 0xFF111418, 0xFFF5F5F5,
    ).map { it.toInt() }

    /** The color of a new card until one is chosen. */
    val defaultColor: Int = palette[6]

    /**
     * True when black text reads better than white on [color] (higher WCAG contrast), as on yellow
     * or white cards.
     */
    fun usesDarkText(color: Int): Boolean {
        val l = luminance(color)
        val withWhite = 1.05 / (l + 0.05)
        val withBlack = (l + 0.05) / 0.05
        return withBlack > withWhite
    }

    /**
     * A card (or color dot) gets an outline when it is too close to the [background] behind it:
     * white on the light theme, black on the dark one.
     */
    fun needsOutline(color: Int, background: Int): Boolean = contrast(color, background) < 1.5

    /** WCAG contrast ratio of two colors, 1 (same) to 21 (black on white). */
    fun contrast(a: Int, b: Int): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }

    /** WCAG relative luminance of an ARGB color, 0 (black) to 1 (white). */
    fun luminance(color: Int): Double {
        fun channel(shift: Int): Double {
            val c = ((color shr shift) and 0xFF) / 255.0
            return if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
    }

    /**
     * Two letters for the round badge: the first letters of the first two words ("Lična karta" → LK),
     * or the first two letters of a single word ("Maxi" → MA). Digits count as letters; other signs
     * separate words.
     */
    fun initials(title: String): String {
        val words = title.split(Regex("""[^\p{L}\p{N}]+""")).filter { it.isNotEmpty() }
        val text = when {
            words.isEmpty() -> ""
            words.size == 1 -> words[0].take(2)
            else -> "${words[0].first()}${words[1].first()}"
        }
        return text.uppercase()
    }

    /** For search and store matching: lower case, without accents (č → c, đ → d). */
    fun fold(text: String): String =
        Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("""\p{Mn}+"""), "")
            .replace('đ', 'd')
}

/** The [CardLook.palette] colors in order, for screen readers. */
enum class ColorName { RED, BRICK, ORANGE, YELLOW, LIME, GREEN, TEAL, CYAN, BLUE, NAVY, PURPLE, MAGENTA, BROWN, GRAY, BLACK, WHITE }
