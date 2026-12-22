package app.kodopocket.quick

import android.app.StatusBarManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.service.quicksettings.TileService
import androidx.annotation.RequiresApi
import app.kodopocket.AppLocale
import app.kodopocket.KodoPocketApp
import app.kodopocket.MainActivity
import app.kodopocket.R
import app.kodopocket.domain.CardList
import app.kodopocket.util.Shortcuts
import kotlinx.coroutines.flow.first
import java.text.Collator

/**
 * The favorites outside the app (SPEC §10): the home screen widget and the quick settings tile.
 * Both show every favorite in the list's order; they are told when cards change, which happens
 * only while the app is open.
 */
object QuickAccess {

    /** Every favorite, in the list's order, as the shortcuts have them: id, name and color. */
    suspend fun favorites(context: Context): List<Shortcuts.Entry> {
        val container = (context.applicationContext as KodoPocketApp).container
        val cards = container.cards.cards.first()
        val locale = AppLocale.localized(context).resources.configuration.locales[0]
        val names = Collator.getInstance(locale)
        return CardList.shortcuts(cards, container.settings.cardOrder.value, names, Int.MAX_VALUE).map(Shortcuts::entry)
    }

    /** Draws the widgets again and asks the tile to look again, after a change in [favorites]. */
    fun changed(context: Context, favorites: List<Shortcuts.Entry>) {
        FavoritesWidget.render(context, favorites)
        // Throws on some phones when the tile was never added; then there is nothing to update.
        runCatching { TileService.requestListeningState(context, tileComponent(context)) }
    }

    /**
     * A card to open from outside the app, with the list under it. Each card gets its own address,
     * so the widget's tiles keep apart and do not take over a notification's.
     */
    fun openCard(context: Context, cardId: String): Intent =
        Shortcuts.intent(context, cardId).setData(Uri.fromParts(SCHEME, "card/$cardId", null))

    /** The list, freshly opened: favorites at the top. */
    fun openList(context: Context): Intent =
        Intent(Intent.ACTION_VIEW, Uri.fromParts(SCHEME, "list", null), context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)

    fun widgetComponent(context: Context) = ComponentName(context, FavoritesWidget::class.java)

    fun tileComponent(context: Context) = ComponentName(context, FavoritesTile::class.java)

    /** How many favorites widgets are on the home screen. */
    fun widgetCount(context: Context): Int =
        AppWidgetManager.getInstance(context).getAppWidgetIds(widgetComponent(context)).size

    /** Asks the launcher to put the widget on the home screen; false when it cannot. */
    fun requestWidget(context: Context): Boolean {
        val manager = AppWidgetManager.getInstance(context)
        if (!manager.isRequestPinAppWidgetSupported) return false
        return runCatching { manager.requestPinAppWidget(widgetComponent(context), null, null) }.getOrDefault(false)
    }

    /** What came of asking for the tile. */
    enum class TileResult { ADDED, ALREADY_THERE, DECLINED, FAILED }

    /** Asks the phone to add the tile to quick settings (Android 13+); [onResult] runs on the main thread. */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun requestTile(context: Context, onResult: (TileResult) -> Unit) {
        val bar = context.getSystemService(StatusBarManager::class.java)
        val label = AppLocale.localized(context).getString(R.string.app_name)
        val icon = Icon.createWithResource(context, R.drawable.ic_notification)
        runCatching {
            bar.requestAddTileService(tileComponent(context), label, icon, context.mainExecutor) { result ->
                onResult(
                    when (result) {
                        StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED -> TileResult.ADDED
                        StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> TileResult.ALREADY_THERE
                        StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED -> TileResult.DECLINED
                        else -> TileResult.FAILED
                    },
                )
            }
        }.onFailure { onResult(TileResult.FAILED) }
    }

    /** Not `kodopocket`: these addresses are only for the app's own intents, never a share QR. */
    private const val SCHEME = "kodopocket-open"
}
