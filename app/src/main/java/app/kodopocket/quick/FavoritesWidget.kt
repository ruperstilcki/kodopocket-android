package app.kodopocket.quick

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.res.Resources
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import androidx.core.os.BundleCompat
import app.kodopocket.AppLocale
import app.kodopocket.KodoPocketApp
import app.kodopocket.R
import app.kodopocket.domain.CardLook
import app.kodopocket.domain.WidgetGrid
import app.kodopocket.domain.WidgetGrid.Slot
import app.kodopocket.util.Shortcuts
import kotlinx.coroutines.launch

/**
 * The home screen widget with the favorite cards (SPEC §10). Plain RemoteViews, no library: rows
 * of tiles in the cards' colors, each opening its card like a shortcut. Only names, never numbers.
 * The launcher asks for it when it is placed, resized or restored; the app draws it again when the
 * favorites change ([QuickAccess.changed]).
 */
class FavoritesWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = refresh(context)

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) =
        refresh(context)

    /** Reads the favorites from the database off the main thread, while the broadcast waits. */
    private fun refresh(context: Context) {
        val pending = goAsync()
        val app = context.applicationContext as KodoPocketApp
        app.container.applicationScope.launch {
            try {
                render(app, QuickAccess.favorites(app))
            } finally {
                pending.finish()
            }
        }
    }

    companion object {

        /** Draws every widget of the app with [favorites], each at its own size. */
        fun render(context: Context, favorites: List<Shortcuts.Entry>) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(QuickAccess.widgetComponent(context))
            if (ids.isEmpty()) return
            // The launcher shows our texts in the phone's language; the app may have its own.
            val texts = AppLocale.localized(context).resources
            for (id in ids) {
                val options = manager.getAppWidgetOptions(id)
                val sizes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    BundleCompat.getParcelableArrayList(options, AppWidgetManager.OPTION_APPWIDGET_SIZES, SizeF::class.java)
                } else {
                    null
                }
                val views = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !sizes.isNullOrEmpty()) {
                    // Android 12+: one layout for each size the launcher may show it at.
                    RemoteViews(sizes.take(MAX_SIZES).associateWith { layout(context, texts, favorites, it.width, it.height) })
                } else {
                    // Older launchers: the width when the phone is upright, and the height.
                    val width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH).takeIf { it > 0 } ?: DEFAULT_WIDTH
                    val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT).takeIf { it > 0 } ?: DEFAULT_HEIGHT
                    layout(context, texts, favorites, width.toFloat(), height.toFloat())
                }
                manager.updateAppWidget(id, views)
            }
        }

        private fun layout(
            context: Context,
            texts: Resources,
            favorites: List<Shortcuts.Entry>,
            width: Float,
            height: Float,
        ): RemoteViews {
            val root = RemoteViews(context.packageName, R.layout.widget_favorites)
            root.removeAllViews(R.id.widget_rows)
            if (favorites.isEmpty()) {
                root.setViewVisibility(R.id.widget_empty, View.VISIBLE)
                root.setTextViewText(R.id.widget_empty, texts.getString(R.string.widget_empty))
                root.setOnClickPendingIntent(R.id.widget_empty, openList(context))
                return root
            }
            root.setViewVisibility(R.id.widget_empty, View.GONE)
            // Tiles with their margins share what is inside the widget's padding.
            val rows = WidgetGrid.rows(favorites.size, width - 2 * PADDING, height - 2 * PADDING)
            val tileWidth = (width - 2 * PADDING) / rows.first().size - 2 * TILE_MARGIN
            val badge = tileWidth >= WidgetGrid.BADGE_MIN_WIDTH
            for (slots in rows) {
                val row = RemoteViews(context.packageName, R.layout.widget_row)
                for (slot in slots) {
                    row.addView(
                        R.id.widget_row,
                        when (slot) {
                            is Slot.Item -> cardTile(context, favorites[slot.index], badge)
                            is Slot.More -> moreTile(context, texts, slot.count)
                            Slot.Empty -> RemoteViews(context.packageName, R.layout.widget_empty_slot)
                        },
                    )
                }
                root.addView(R.id.widget_rows, row)
            }
            return root
        }

        private fun cardTile(context: Context, card: Shortcuts.Entry, badge: Boolean): RemoteViews {
            val dark = CardLook.usesDarkText(card.color)
            val text = if (dark) DARK_TEXT else LIGHT_TEXT
            return RemoteViews(context.packageName, R.layout.widget_tile).apply {
                setInt(R.id.tile_color, "setColorFilter", card.color)
                setTextViewText(R.id.tile_name, card.title)
                setTextColor(R.id.tile_name, text)
                if (badge) {
                    setTextViewText(R.id.tile_badge, CardLook.initials(card.title))
                    setTextColor(R.id.tile_badge, text)
                    setInt(R.id.tile_badge, "setBackgroundResource", if (dark) R.drawable.widget_badge_on_light else R.drawable.widget_badge_on_dark)
                } else {
                    setViewVisibility(R.id.tile_badge, View.GONE)
                }
                setContentDescription(R.id.tile, card.title)
                val open = PendingIntent.getActivity(
                    context,
                    0,
                    QuickAccess.openCard(context, card.id),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
                setOnClickPendingIntent(R.id.tile, open)
            }
        }

        /** "+3": the favorites that did not fit; opens the list, where they are at the top. */
        private fun moreTile(context: Context, texts: Resources, count: Int): RemoteViews =
            RemoteViews(context.packageName, R.layout.widget_tile).apply {
                setInt(R.id.tile_color, "setColorFilter", MORE_COLOR)
                setViewVisibility(R.id.tile_badge, View.GONE)
                setTextViewText(R.id.tile_name, "+$count")
                setTextColor(R.id.tile_name, LIGHT_TEXT)
                setContentDescription(R.id.tile, texts.getQuantityString(R.plurals.widget_more, count, count))
                setOnClickPendingIntent(R.id.tile, openList(context))
            }

        private fun openList(context: Context): PendingIntent = PendingIntent.getActivity(
            context,
            0,
            QuickAccess.openList(context),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        /** In dp, as in the layouts. */
        private const val PADDING = 5f
        private const val TILE_MARGIN = 3f

        /** A launcher that does not say how big the widget is: about 4 × 1 cells on a phone. */
        private const val DEFAULT_WIDTH = 300
        private const val DEFAULT_HEIGHT = 60

        /** Android takes at most 16 sizes; launchers give two (upright and on its side). */
        private const val MAX_SIZES = 16

        private const val DARK_TEXT = 0xFF111418.toInt()
        private const val LIGHT_TEXT = 0xFFFFFFFF.toInt()

        /** The app's own green, for the "+3" tile. */
        private const val MORE_COLOR = 0xFF0A6B5C.toInt()
    }
}
