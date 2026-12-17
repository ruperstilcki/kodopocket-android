package app.kodopocket

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/**
 * English and Serbian Latin must have the same strings with the same placeholders (SPEC §3).
 * Serbian Cyrillic is generated from the Latin file at build time, so it always matches too.
 */
class StringsTest {

    private val english = parse(File("src/main/res/values/strings.xml"))
    private val latin = parse(File("src/main/res/values-b+sr+Latn/strings.xml"))

    @Test
    fun sameKeys() {
        assertEquals("keys missing in Serbian Latin", emptySet<String>(), english.keys - latin.keys)
        assertEquals("keys missing in English", emptySet<String>(), latin.keys - english.keys)
    }

    @Test
    fun samePlaceholders() {
        english.forEach { (key, text) ->
            val other = latin[key] ?: return@forEach
            assertEquals("placeholders differ in '$key'", placeholders(text), placeholders(other))
        }
    }

    /**
     * Plurals: the same names in both, and every Serbian form (one, few, other) carries the
     * number like the English "other". English "one" may leave it out ("Used once"); Serbian "one"
     * may not, because it also covers 21, 31…
     */
    @Test
    fun plurals() {
        val en = plurals(File("src/main/res/values/strings.xml"))
        val sr = plurals(File("src/main/res/values-b+sr+Latn/strings.xml"))
        assertEquals("plurals differ", en.keys, sr.keys)
        en.forEach { (name, forms) ->
            val other = placeholders(forms.getValue("other"))
            assertEquals("Serbian forms of '$name'", setOf("one", "few", "other"), sr.getValue(name).keys)
            sr.getValue(name).forEach { (quantity, text) ->
                assertEquals("placeholders differ in '$name' ($quantity)", other, placeholders(text))
            }
        }
    }

    private fun plurals(file: File): Map<String, Map<String, String>> {
        val plural = Regex("""<plurals\s+name="([^"]+)"[^>]*>(.*?)</plurals>""", RegexOption.DOT_MATCHES_ALL)
        val item = Regex("""<item\s+quantity="([^"]+)"\s*>(.*?)</item>""", RegexOption.DOT_MATCHES_ALL)
        return plural.findAll(file.readText()).associate { p ->
            p.groupValues[1] to item.findAll(p.groupValues[2]).associate { it.groupValues[1] to it.groupValues[2] }
        }
    }

    private fun placeholders(text: String): List<String> =
        Regex("""%(\d+\$)?[-#+ 0,(]*\d*(\.\d+)?[a-zA-Z]""").findAll(text).map { it.value }.sorted().toList()

    private fun parse(file: File): Map<String, String> {
        val string = Regex("""<string\s+name="([^"]+)"([^>]*)>(.*?)</string>""", RegexOption.DOT_MATCHES_ALL)
        return string.findAll(file.readText())
            .filterNot { it.groupValues[2].contains("translatable=\"false\"") }
            .associate { it.groupValues[1] to it.groupValues[3] }
    }
}
