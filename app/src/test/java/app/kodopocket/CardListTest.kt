package app.kodopocket

import app.kodopocket.domain.Card
import app.kodopocket.domain.CardFilter
import app.kodopocket.domain.CardKind
import app.kodopocket.domain.CardList
import app.kodopocket.domain.CardLook
import app.kodopocket.domain.CardOrder
import app.kodopocket.domain.Stores
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.Collator
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale

/** Home list (SPEC §9), card looks and store suggestions (SPEC §8). */
class CardListTest {

    private fun card(
        title: String,
        kind: CardKind = CardKind.LOYALTY,
        favorite: Boolean = false,
        note: String? = null,
        locked: Boolean = false,
        useCount: Int = 0,
        sortIndex: Int = 0,
        createdAt: Long = 0,
    ) = Card(
        id = title, kind = kind, title = title, color = 0, favorite = favorite, note = note, locked = locked,
        useCount = useCount, sortIndex = sortIndex, createdAt = createdAt,
    )

    private val serbian: Comparator<in String> = Collator.getInstance(Locale.forLanguageTag("sr-Latn"))

    @Test
    fun filtersSplitCardsAndDocuments() {
        val cards = listOf(
            card("Maxi", favorite = true),
            card("Lična karta", CardKind.ID_CARD),
            card("Teretana", CardKind.OTHER),
            card("Visa", CardKind.BANK_CARD, locked = true),
        )
        fun titles(filter: CardFilter) = CardList.filter(cards, filter, "").map { it.title }
        assertEquals(listOf("Maxi", "Lična karta", "Teretana", "Visa"), titles(CardFilter.ALL))
        assertEquals(listOf("Maxi", "Teretana"), titles(CardFilter.CARDS))
        assertEquals(listOf("Lična karta", "Visa"), titles(CardFilter.DOCUMENTS))
        assertEquals(listOf("Maxi"), titles(CardFilter.FAVORITES))
    }

    @Test
    fun searchIgnoresCaseAndAccentsButNotLockedNotes() {
        val cards = listOf(
            card("Lična karta"),
            card("dm", note = "Kartica za ćerku"),
            card("Visa", locked = true, note = "ćerka"),
        )
        assertEquals(listOf("Lična karta"), CardList.filter(cards, CardFilter.ALL, "licna").map { it.title })
        assertEquals(listOf("dm"), CardList.filter(cards, CardFilter.ALL, " CERK ").map { it.title })
    }

    @Test
    fun nameOrderFollowsTheAlphabet() {
        val cards = listOf(card("Čarapa"), card("Cvet"), card("Ćevap"), card("dm"), card("Đak"), card("Apoteka"))
        assertEquals(
            listOf("Apoteka", "Cvet", "Čarapa", "Ćevap", "dm", "Đak"),
            CardList.sort(cards, CardOrder.NAME, serbian).map { it.title },
        )
    }

    @Test
    fun mostUsedComesFirstThenName() {
        val cards = listOf(card("Lidl", useCount = 2), card("Idea"), card("Maxi", useCount = 9), card("BENU"))
        assertEquals(listOf("Maxi", "Lidl", "BENU", "Idea"), CardList.sort(cards, CardOrder.MOST_USED, serbian).map { it.title })
    }

    @Test
    fun manualOrderUsesTheIndex() {
        val cards = listOf(card("A", sortIndex = 2), card("B", sortIndex = 0), card("C", sortIndex = 1))
        assertEquals(listOf("B", "C", "A"), CardList.sort(cards, CardOrder.MANUAL, serbian).map { it.title })
    }

    @Test
    fun shortcutsAreTheFirstFourFavoritesInListOrder() {
        val cards = listOf(
            card("Maxi", favorite = true, useCount = 3),
            card("Lidl", favorite = true, useCount = 9),
            card("dm", useCount = 20),
            card("Idea", favorite = true, useCount = 1),
            card("Roda", favorite = true, useCount = 5),
            card("BENU", favorite = true, useCount = 0),
        )
        val names = Collator.getInstance(Locale.forLanguageTag("sr-Latn"))
        assertEquals(
            listOf("Lidl", "Roda", "Maxi", "Idea"),
            CardList.shortcuts(cards, CardOrder.MOST_USED, names).map { it.title },
        )
        assertEquals(listOf("BENU", "Idea"), CardList.shortcuts(cards, CardOrder.NAME, names, max = 2).map { it.title })
        assertTrue(CardList.shortcuts(cards.map { it.copy(favorite = false) }, CardOrder.NAME, names).isEmpty())
    }

    @Test
    fun daysSinceCountsCalendarDays() {
        val zone = ZoneId.of("Europe/Belgrade")
        fun at(text: String) = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()
        val now = at("2026-12-17T08:00")
        assertEquals(0, CardList.daysSince(at("2026-12-17T00:05"), now, zone))
        // Late last night is yesterday, though only hours ago.
        assertEquals(1, CardList.daysSince(at("2026-12-16T23:50"), now, zone))
        assertEquals(6, CardList.daysSince(at("2026-12-11T12:00"), now, zone))
        // Across the switch to winter time (25 October) days are still whole days.
        assertEquals(30, CardList.daysSince(at("2026-10-15T09:00"), at("2026-11-14T09:00"), zone))
    }

    @Test
    fun initials() {
        assertEquals("MA", CardLook.initials("Maxi"))
        assertEquals("LK", CardLook.initials("Lična karta"))
        assertEquals("VT", CardLook.initials("Visa · tekući"))
        assertEquals("DM", CardLook.initials("dm"))
        assertEquals("ŠP", CardLook.initials("šoping plus"))
        assertEquals("", CardLook.initials(" · "))
    }

    @Test
    fun textColorReadsOnTheCard() {
        // Yellow and white cards get dark text; red, blue and black get white.
        assertTrue(CardLook.usesDarkText(0xFFF2B705.toInt()))
        assertTrue(CardLook.usesDarkText(0xFFF5F5F5.toInt()))
        assertFalse(CardLook.usesDarkText(0xFFC62828.toInt()))
        assertFalse(CardLook.usesDarkText(0xFF0B4EA2.toInt()))
        assertFalse(CardLook.usesDarkText(0xFF111418.toInt()))
        // White melts into the light background, black into the dark one; yellow stands out on both.
        val light = 0xFFF4F5F7.toInt()
        val dark = 0xFF0F1114.toInt()
        assertTrue(CardLook.needsOutline(0xFFF5F5F5.toInt(), light))
        assertTrue(CardLook.needsOutline(0xFF111418.toInt(), dark))
        assertFalse(CardLook.needsOutline(0xFF111418.toInt(), light))
        assertFalse(CardLook.needsOutline(0xFFF2B705.toInt(), light))
        assertFalse(CardLook.needsOutline(0xFFF2B705.toInt(), dark))
        assertEquals(16, CardLook.palette.toSet().size)
    }

    @Test
    fun storeSuggestions() {
        assertEquals("Maxi", Stores.suggest("ma").first().name)
        assertEquals("Janković", Stores.suggest("jankov").single().name)
        // Names that contain the text come after names that start with it.
        assertEquals(listOf("NIS Petrol", "Knez Petrol"), Stores.suggest("petrol").map { it.name })
        assertEquals("Lidl", Stores.find(" LIDL ")?.name)
        assertNull(Stores.find("Lid"))
        assertEquals(8, Stores.suggest("").size)
        assertEquals(Stores.all.size, Stores.all.map { CardLook.fold(it.name) }.toSet().size)
    }
}
