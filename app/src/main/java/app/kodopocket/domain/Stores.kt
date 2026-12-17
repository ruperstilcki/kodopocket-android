package app.kodopocket.domain

/** A store offered while typing a card's name; picking it also sets the color (SPEC §8). */
data class Store(val name: String, val color: Int)

/**
 * Stores and chains in Serbia that have loyalty cards. Colors are close to each brand's main color,
 * as a starting point; logos are not used (trademarks). The first ones are shown before typing.
 */
object Stores {
    val all: List<Store> = listOf(
        "Maxi" to 0xFFC62828,
        "Lidl" to 0xFF0B4EA2,
        "dm" to 0xFF6A2C8C,
        "Idea" to 0xFFF2B705,
        "Roda" to 0xFFD32F2F,
        "Univerexport" to 0xFFB71C1C,
        "Lilly" to 0xFFC2185B,
        "BENU" to 0xFF2E7D32,
        "NIS Petrol" to 0xFF0B4EA2,
        "OMV" to 0xFF1A2A4F,
        "IKEA" to 0xFF0058A3,
        "Tempo" to 0xFFE64A19,
        "Shop&Go" to 0xFF2E7D32,
        "Aroma" to 0xFF1B5E20,
        "Gomex" to 0xFFD50000,
        "DIS" to 0xFF0D47A1,
        "Dr.Max" to 0xFF00838F,
        "Janković" to 0xFF00695C,
        "MOL" to 0xFFC62828,
        "Lukoil" to 0xFFD50000,
        "Knez Petrol" to 0xFFF57C00,
        "Gigatron" to 0xFFC62828,
        "Tehnomanija" to 0xFFE64A19,
        "Sport Vision" to 0xFF111418,
        "Decathlon" to 0xFF0082C3,
        "Deichmann" to 0xFF2E7D32,
    ).map { (name, color) -> Store(name, color.toInt()) }

    /**
     * Stores for what was typed: names that start with it first, then names that contain it, case
     * and accents ignored. An empty query gives the first [limit] stores.
     */
    fun suggest(query: String, limit: Int = 8): List<Store> {
        val q = CardLook.fold(query.trim())
        if (q.isEmpty()) return all.take(limit)
        val starts = all.filter { CardLook.fold(it.name).startsWith(q) }
        val contains = all.filter { it !in starts && CardLook.fold(it.name).contains(q) }
        return (starts + contains).take(limit)
    }

    /** The store with exactly this name, case and accents ignored. */
    fun find(name: String): Store? = CardLook.fold(name.trim()).let { n -> all.firstOrNull { CardLook.fold(it.name) == n } }
}
