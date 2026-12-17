package app.kodopocket.data

import android.content.Context
import androidx.core.content.edit
import app.kodopocket.domain.CardOrder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Theme (SPEC §16): the phone's setting by default; light and dark are options. */
enum class ThemeMode(val key: String) {
    SYSTEM("system"), LIGHT("light"), DARK("dark");

    companion object {
        fun fromKey(key: String?): ThemeMode = entries.firstOrNull { it.key == key } ?: SYSTEM
    }
}

/** Small settings in SharedPreferences. They go into Auto Backup with the rest (SPEC §14.1). */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** App language as a BCP 47 tag (`en`, `sr`, `sr-Latn`), or empty for the system language. */
    var language: String
        get() = prefs.getString(KEY_LANGUAGE, "").orEmpty()
        set(value) = prefs.edit(commit = true) { putString(KEY_LANGUAGE, value).putBoolean(KEY_LANGUAGE_CHOSEN, true) }

    /** False until the language was chosen once (by the user or the first-run default). */
    val languageChosen: Boolean get() = prefs.getBoolean(KEY_LANGUAGE_CHOSEN, false)

    private val _theme = MutableStateFlow(ThemeMode.fromKey(prefs.getString(KEY_THEME, null)))
    val theme: StateFlow<ThemeMode> = _theme.asStateFlow()

    fun setTheme(mode: ThemeMode) {
        prefs.edit { putString(KEY_THEME, mode.key) }
        _theme.value = mode
    }

    private val _cardOrder = MutableStateFlow(CardOrder.fromKey(prefs.getString(KEY_CARD_ORDER, null)))

    /** Order of the home list (SPEC §9); most used by default. */
    val cardOrder: StateFlow<CardOrder> = _cardOrder.asStateFlow()

    fun setCardOrder(order: CardOrder) {
        prefs.edit { putString(KEY_CARD_ORDER, order.key) }
        _cardOrder.value = order
    }

    private val _fullBrightness = MutableStateFlow(prefs.getBoolean(KEY_FULL_BRIGHTNESS, true))

    /** Full screen brightness while a code is shown (SPEC §6.3, §16); on by default. */
    val fullBrightness: StateFlow<Boolean> = _fullBrightness.asStateFlow()

    fun setFullBrightness(on: Boolean) {
        prefs.edit { putBoolean(KEY_FULL_BRIGHTNESS, on) }
        _fullBrightness.value = on
    }

    companion object {
        private const val FILE = "settings"
        private const val KEY_LANGUAGE = "language"
        private const val KEY_LANGUAGE_CHOSEN = "languageChosen"
        private const val KEY_THEME = "theme"
        private const val KEY_CARD_ORDER = "cardOrder"
        private const val KEY_FULL_BRIGHTNESS = "fullBrightness"

        /** Reads only the language, before the app is set up (from attachBaseContext). */
        fun language(context: Context): String =
            context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY_LANGUAGE, "").orEmpty()
    }
}
