package app.kodopocket.domain

import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** The chips above the list (SPEC §9). */
enum class CardFilter { ALL, CARDS, DOCUMENTS, FAVORITES }

/** Order of the list (SPEC §9); [key] is what settings store. */
enum class CardOrder(val key: String) {
    MOST_USED("mostUsed"), NAME("name"), MANUAL("manual");

    companion object {
        fun fromKey(key: String?): CardOrder = entries.firstOrNull { it.key == key } ?: MOST_USED
    }
}

/** Filtering, search and order of the home list. Pure, so it is tested on the JVM. */
object CardList {

    /**
     * The cards that pass [filter] and match [query]. The query is searched in the name, and in
     * the note and issuer of cards that are not locked (SPEC §13: the list shows nothing locked).
     */
    fun filter(cards: List<Card>, filter: CardFilter, query: String): List<Card> {
        val q = CardLook.fold(query.trim())
        return cards.filter { card ->
            val passes = when (filter) {
                CardFilter.ALL -> true
                CardFilter.CARDS -> !card.kind.isDocument
                CardFilter.DOCUMENTS -> card.kind.isDocument
                CardFilter.FAVORITES -> card.favorite
            }
            passes && (q.isEmpty() || searchable(card).any { CardLook.fold(it).contains(q) })
        }
    }

    /**
     * [cards] in [order]. Names compare with [names] (a collator for the app language, so č comes
     * after c); ties fall back to the name, then to the time the card was added.
     */
    fun sort(cards: List<Card>, order: CardOrder, names: Comparator<in String>): List<Card> {
        val byName = compareBy(names) { card: Card -> card.title }.thenBy { it.createdAt }
        val comparator = when (order) {
            CardOrder.MOST_USED -> compareByDescending<Card> { it.useCount }
                .thenByDescending { it.lastUsedAt ?: 0L }
                .then(byName)
            CardOrder.NAME -> byName
            CardOrder.MANUAL -> compareBy<Card> { it.sortIndex }.thenBy { it.createdAt }
        }
        return cards.sortedWith(comparator)
    }

    /**
     * Favorites for the shortcuts on the app icon (SPEC §10): the first [max] in the list's own
     * order, so the icon shows what the strip shows.
     */
    fun shortcuts(cards: List<Card>, order: CardOrder, names: Comparator<in String>, max: Int = 4): List<Card> =
        sort(cards, order, names).filter { it.favorite }.take(max)

    /**
     * Whole calendar days from [then] to [now] in [zone]: 0 today, 1 yesterday, even when only
     * minutes have passed since late last night. For "last used" on the code screen.
     */
    fun daysSince(then: Long, now: Long, zone: ZoneId): Long =
        ChronoUnit.DAYS.between(
            Instant.ofEpochMilli(then).atZone(zone).toLocalDate(),
            Instant.ofEpochMilli(now).atZone(zone).toLocalDate(),
        )

    private fun searchable(card: Card): List<String> =
        if (card.locked) listOf(card.title) else listOfNotNull(card.title, card.note, card.issuer)
}
