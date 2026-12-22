package app.kodopocket.quick

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import app.kodopocket.AppLocale
import app.kodopocket.R
import app.kodopocket.util.Shortcuts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * "KodoPocket" in quick settings (SPEC §10): with one favorite it opens that card, with more the
 * list (favorites are at the top), with none the app. Under the name: the one favorite, or how many.
 * Quick settings also open on a locked phone, so there it never names a card, only counts them.
 */
class FavoritesTile : TileService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onStartListening() {
        super.onStartListening()
        scope.launch { show(QuickAccess.favorites(this@FavoritesTile)) }
    }

    override fun onClick() {
        super.onClick()
        scope.launch {
            val favorites = QuickAccess.favorites(this@FavoritesTile)
            val intent = when (favorites.size) {
                1 -> QuickAccess.openCard(this@FavoritesTile, favorites[0].id)
                else -> QuickAccess.openList(this@FavoritesTile)
            }
            // A locked phone asks for its PIN first; locked cards then ask for a fingerprint as usual.
            if (isLocked) unlockAndRun { open(intent) } else open(intent)
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun show(favorites: List<Shortcuts.Entry>) {
        val tile = qsTile ?: return
        val texts = AppLocale.localized(this).resources
        val named = favorites.size == 1 && !isLocked
        val about = when {
            favorites.isEmpty() -> texts.getString(R.string.tile_none)
            named -> favorites[0].title
            else -> texts.getQuantityString(R.plurals.tile_favorites, favorites.size, favorites.size)
        }
        tile.state = if (favorites.isEmpty()) Tile.STATE_INACTIVE else Tile.STATE_ACTIVE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.label = texts.getString(R.string.app_name)
            tile.subtitle = about
        } else {
            // No second line before Android 10: the one favorite takes the name's place.
            tile.label = if (named) about else texts.getString(R.string.app_name)
        }
        tile.contentDescription = "${texts.getString(R.string.app_name)}, $about"
        tile.updateTile()
    }

    private fun open(intent: Intent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        } else {
            @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated")
            startActivityAndCollapse(intent)
        }
    }
}
