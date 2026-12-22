package app.kodopocket.domain

/**
 * How the favorites fill the home screen widget (SPEC §10): as many columns and rows of tiles as
 * its size takes, never more than there are cards, so one or two favorites get wide tiles. When
 * not all fit, the last tile says how many more there are and opens the app. Pure, so it is tested
 * on the JVM.
 */
object WidgetGrid {
    /** The smallest tile that still shows a few letters of a name, in dp. */
    const val TILE_MIN_WIDTH = 92f
    const val TILE_MIN_HEIGHT = 44f

    /** Wide enough for the initials next to the name. */
    const val BADGE_MIN_WIDTH = 132f

    sealed interface Slot {
        /** The favorite at [index]. */
        data class Item(val index: Int) : Slot

        /** [count] favorites that did not fit. */
        data class More(val count: Int) : Slot

        /** A blank place in the last row, so its tiles keep the width of those above. */
        data object Empty : Slot
    }

    /** Rows of tiles for [count] favorites on a widget of [width] × [height] dp (inside its padding). */
    fun rows(count: Int, width: Float, height: Float): List<List<Slot>> {
        if (count <= 0) return emptyList()
        val fitColumns = (width / TILE_MIN_WIDTH).toInt().coerceAtLeast(1)
        val fitRows = (height / TILE_MIN_HEIGHT).toInt().coerceAtLeast(1)
        val columns = minOf(fitColumns, count)
        val rows = minOf(fitRows, (count + columns - 1) / columns)
        val capacity = columns * rows
        val slots: List<Slot> = when {
            count <= capacity -> List(count) { Slot.Item(it) }
            // One place only: the first favorite is worth more than "+3".
            capacity == 1 -> listOf(Slot.Item(0))
            else -> List(capacity - 1) { Slot.Item(it) } + Slot.More(count - (capacity - 1))
        }
        return slots.chunked(columns).map { row -> row + List(columns - row.size) { Slot.Empty } }
    }
}
