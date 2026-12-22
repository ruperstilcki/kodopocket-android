package app.kodopocket

import app.kodopocket.domain.WidgetGrid
import app.kodopocket.domain.WidgetGrid.Slot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tiles of the favorites widget (SPEC §10). */
class WidgetGridTest {

    private fun items(vararg indexes: Int) = indexes.map { Slot.Item(it) }

    @Test
    fun noFavoritesNoTiles() {
        assertTrue(WidgetGrid.rows(0, 300f, 60f).isEmpty())
    }

    @Test
    fun fewFavoritesGetWideTiles() {
        assertEquals(listOf(items(0)), WidgetGrid.rows(1, 300f, 60f))
        assertEquals(listOf(items(0, 1)), WidgetGrid.rows(2, 300f, 60f))
    }

    @Test
    fun aWideLowWidgetIsOneRow() {
        // 4 × 1 cells on a phone: about 300 × 50 dp inside the padding.
        assertEquals(listOf(items(0, 1, 2)), WidgetGrid.rows(3, 300f, 50f))
    }

    @Test
    fun tooManyFavoritesEndWithMore() {
        assertEquals(listOf(items(0, 1) + Slot.More(4)), WidgetGrid.rows(6, 300f, 50f))
    }

    @Test
    fun aTallWidgetFillsRowsAndKeepsColumns() {
        val rows = WidgetGrid.rows(5, 300f, 150f)
        assertEquals(listOf(items(0, 1, 2), items(3, 4) + Slot.Empty), rows)
    }

    @Test
    fun onePlaceShowsTheFirstFavorite() {
        assertEquals(listOf(items(0)), WidgetGrid.rows(4, 80f, 40f))
    }

    @Test
    fun rowsOnlyAsManyAsNeeded() {
        assertEquals(1, WidgetGrid.rows(2, 300f, 300f).size)
        assertEquals(2, WidgetGrid.rows(4, 200f, 300f).size)
    }
}
