package app.kodopocket.util

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.IconCompat
import app.kodopocket.MainActivity
import app.kodopocket.R
import app.kodopocket.domain.Card
import app.kodopocket.domain.CardList
import app.kodopocket.domain.CardLook
import app.kodopocket.quick.QuickAccess
import app.kodopocket.ui.common.appContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import java.text.Collator
import kotlin.math.roundToInt

/**
 * Shortcuts to cards (SPEC §10): the favorites on the app icon (hold the icon) and single cards
 * pinned to the home screen. Each shortcut's id is the card's id, so a pinned one follows its card
 * when it is renamed or recolored, and is turned off when the card is deleted.
 */
class Shortcuts(private val context: Context) {

    /** What a shortcut shows. Equal entries need no update, so the launcher is not asked twice. */
    data class Entry(val id: String, val title: String, val color: Int)

    /** True when the launcher can take a single card on the home screen. */
    val canPin: Boolean get() = ShortcutManagerCompat.isRequestPinShortcutSupported(context)

    /** How many favorites go on the app icon: four (SPEC §10), fewer if the launcher allows less. */
    val maxFavorites: Int get() = minOf(4, ShortcutManagerCompat.getMaxShortcutCountPerActivity(context))

    /** The card was opened: launchers use this to suggest it at the right time and place. */
    fun reportUsed(cardId: String) = ShortcutManagerCompat.reportShortcutUsed(context, cardId)

    /** Asks the launcher to put [card] on the home screen; it shows its own confirmation. */
    fun pin(card: Card): Boolean =
        canPin && ShortcutManagerCompat.requestPinShortcut(context, info(entry(card), rank = 0), null)

    /**
     * True on Xiaomi, Redmi and POCO phones: their launcher accepts the request and then drops it
     * without a word while the app lacks its "Home screen shortcuts" permission (Android 16).
     */
    val launcherMayIgnore: Boolean get() = Build.MANUFACTURER.equals("Xiaomi", ignoreCase = true)

    /** True when the card is on the home screen. */
    fun isPinned(cardId: String): Boolean =
        ShortcutManagerCompat.getShortcuts(context, ShortcutManagerCompat.FLAG_MATCH_PINNED).any { it.id == cardId }

    /**
     * Puts [favorites] on the app icon and brings every pinned shortcut up to date: renamed and
     * recolored cards change, deleted ones are turned off with [deletedMessage], and ones whose card
     * came back with "Undo" work again.
     */
    fun sync(all: List<Entry>, favorites: List<Entry>, deletedMessage: String) {
        ShortcutManagerCompat.setDynamicShortcuts(context, favorites.mapIndexed { rank, it -> info(it, rank) })

        val pinned = ShortcutManagerCompat.getShortcuts(context, ShortcutManagerCompat.FLAG_MATCH_PINNED)
        if (pinned.isEmpty()) return
        val cards = all.associateBy { it.id }
        val alive = pinned.mapNotNull { cards[it.id] }.map { info(it, rank = 0) }
        val gone = pinned.map { it.id }.filterNot { it in cards }
        if (alive.isNotEmpty()) {
            ShortcutManagerCompat.enableShortcuts(context, alive)
            ShortcutManagerCompat.updateShortcuts(context, alive)
        }
        if (gone.isNotEmpty()) ShortcutManagerCompat.disableShortcuts(context, gone, deletedMessage)
    }

    private fun info(entry: Entry, rank: Int): ShortcutInfoCompat =
        ShortcutInfoCompat.Builder(context, entry.id)
            .setShortLabel(entry.title)
            .setLongLabel(entry.title)
            .setIcon(icon(entry))
            .setIntent(intent(context, entry.id))
            .setRank(rank)
            .build()

    /** The card's color with its initials, as on its tile. Adaptive, so the launcher picks the shape. */
    private fun icon(entry: Entry): IconCompat {
        val size = (ADAPTIVE_DP * context.resources.displayMetrics.density).roundToInt().coerceAtMost(MAX_ICON_PX)
        val bitmap = createBitmap(size, size)
        val canvas = Canvas(bitmap)
        canvas.drawColor(entry.color or OPAQUE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (CardLook.usesDarkText(entry.color)) DARK_TEXT else LIGHT_TEXT
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            // Two letters stay inside the 66 dp circle every launcher shape keeps.
            textSize = size * 0.3f
        }
        val baseline = size / 2f - (paint.descent() + paint.ascent()) / 2f
        canvas.drawText(CardLook.initials(entry.title), size / 2f, baseline, paint)
        return IconCompat.createWithAdaptiveBitmap(bitmap)
    }

    companion object {
        /** The card to open, in the intent a shortcut starts the app with. */
        const val EXTRA_CARD = "app.kodopocket.extra.CARD"

        private const val ADAPTIVE_DP = 108
        private const val MAX_ICON_PX = 432
        private const val OPAQUE = 0xFF000000.toInt()
        private const val DARK_TEXT = 0xFF111418.toInt()
        private const val LIGHT_TEXT = 0xFFFFFFFF.toInt()

        fun entry(card: Card) = Entry(card.id, card.title, card.color)

        /**
         * Opens the card on a fresh start of the app, with the list under it for "Back". A shortcut
         * is for the till: whatever was open before gives way, as with any launcher shortcut.
         */
        fun intent(context: Context, cardId: String): Intent =
            Intent(Intent.ACTION_VIEW, null, context, MainActivity::class.java)
                .putExtra(EXTRA_CARD, cardId)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
    }
}

/**
 * Keeps the shortcuts, the widget and the quick settings tile in step with the cards while the app
 * is open, which is the only time cards change. Favorites are ordered as the list is, with the app language's alphabet.
 */
@Composable
fun SyncShortcuts() {
    val container = appContainer()
    val context = LocalContext.current.applicationContext
    val locale = LocalConfiguration.current.locales[0]
    val deletedMessage = stringResource(R.string.shortcut_deleted)
    LaunchedEffect(locale, deletedMessage) {
        val shortcuts = container.shortcuts
        val names = Collator.getInstance(locale)
        val max = shortcuts.maxFavorites
        combine(container.cards.cards, container.settings.cardOrder) { cards, order ->
            cards.map(Shortcuts::entry) to CardList.shortcuts(cards, order, names, Int.MAX_VALUE).map(Shortcuts::entry)
        }
            .distinctUntilChanged()
            .collect { (all, favorites) ->
                withContext(Dispatchers.Default) {
                    shortcuts.sync(all, favorites.take(max), deletedMessage)
                    // The widget and the tile show every favorite (SPEC §10).
                    QuickAccess.changed(context, favorites)
                }
            }
    }
}
