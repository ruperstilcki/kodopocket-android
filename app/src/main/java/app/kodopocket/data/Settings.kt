package app.kodopocket.data

import android.content.Context
import androidx.core.content.edit
import app.kodopocket.backup.BackupSettings
import app.kodopocket.domain.CardOrder
import app.kodopocket.domain.Reminder
import app.kodopocket.domain.Reminders
import java.time.LocalTime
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

    private val _defaultReminders = MutableStateFlow(
        Reminders.decode(prefs.getString(KEY_DEFAULT_REMINDERS, null)) ?: Reminders.DEFAULT_LIST,
    )

    /** The reminders of every card that has no list of its own (SPEC §11.1). */
    val defaultReminders: StateFlow<List<Reminder>> = _defaultReminders.asStateFlow()

    fun setDefaultReminders(list: List<Reminder>) {
        val sorted = Reminders.sorted(list)
        prefs.edit { putString(KEY_DEFAULT_REMINDERS, Reminders.encode(sorted)) }
        _defaultReminders.value = sorted
    }

    private val _reminderTime = MutableStateFlow(
        prefs.getString(KEY_REMINDER_TIME, null)?.let { runCatching { LocalTime.parse(it) }.getOrNull() } ?: Reminders.DEFAULT_TIME,
    )

    /** The time of day of the expiry moment, unless a card has its own (SPEC §11.1). */
    val reminderTime: StateFlow<LocalTime> = _reminderTime.asStateFlow()

    fun setReminderTime(time: LocalTime) {
        prefs.edit { putString(KEY_REMINDER_TIME, time.toString()) }
        _reminderTime.value = time
    }

    private val _calendarId = MutableStateFlow(prefs.getLong(KEY_CALENDAR, NO_CALENDAR).takeIf { it != NO_CALENDAR })

    /**
     * The phone calendar the events go to (SPEC §11.4), or null before one is chosen. Its id belongs
     * to this phone: after a restore it may point to nothing, which counts as none.
     */
    val calendarId: StateFlow<Long?> = _calendarId.asStateFlow()

    /** The chosen calendar's account and name: they find it again on another phone (SPEC §14.1). */
    val calendarAccount: String? get() = prefs.getString(KEY_CALENDAR_ACCOUNT, null)
    val calendarName: String? get() = prefs.getString(KEY_CALENDAR_NAME, null)

    fun setCalendar(id: Long?, account: String?, name: String?) {
        prefs.edit {
            if (id == null) remove(KEY_CALENDAR) else putLong(KEY_CALENDAR, id)
            if (id == null || account == null) remove(KEY_CALENDAR_ACCOUNT) else putString(KEY_CALENDAR_ACCOUNT, account)
            if (id == null || name == null) remove(KEY_CALENDAR_NAME) else putString(KEY_CALENDAR_NAME, name)
        }
        _calendarId.value = id
    }

    private val _autoCalendar = MutableStateFlow(prefs.getBoolean(KEY_AUTO_CALENDAR, false))

    /** New cards with an expiry date go into the calendar on their own. */
    val autoCalendar: StateFlow<Boolean> = _autoCalendar.asStateFlow()

    fun setAutoCalendar(on: Boolean) {
        prefs.edit { putBoolean(KEY_AUTO_CALENDAR, on) }
        _autoCalendar.value = on
    }

    /** The settings that go into an export (SPEC §14.2); the language and calendar belong to the phone. */
    fun forBackup() = BackupSettings(
        reminderTime = reminderTime.value,
        defaultReminders = defaultReminders.value,
        theme = theme.value.key,
        cardOrder = cardOrder.value.key,
        fullBrightness = fullBrightness.value,
    )

    /** Takes the settings of an imported file; ones it does not have stay as they are. */
    fun restore(from: BackupSettings) {
        from.reminderTime?.let(::setReminderTime)
        from.defaultReminders?.let(::setDefaultReminders)
        from.theme?.let { key -> ThemeMode.entries.firstOrNull { it.key == key } }?.let(::setTheme)
        from.cardOrder?.let { key -> CardOrder.entries.firstOrNull { it.key == key } }?.let(::setCardOrder)
        from.fullBrightness?.let(::setFullBrightness)
    }

    /** The app asked once for notifications (Android 13+), when the first card with an expiry was saved. */
    var notificationsAsked: Boolean
        get() = prefs.getBoolean(KEY_NOTIFICATIONS_ASKED, false)
        set(value) = prefs.edit { putBoolean(KEY_NOTIFICATIONS_ASKED, value) }

    companion object {
        private const val FILE = "settings"
        private const val KEY_DEFAULT_REMINDERS = "defaultReminders"
        private const val KEY_REMINDER_TIME = "reminderTime"
        private const val KEY_CALENDAR = "calendarId"
        private const val KEY_CALENDAR_ACCOUNT = "calendarAccount"
        private const val KEY_CALENDAR_NAME = "calendarName"
        private const val KEY_AUTO_CALENDAR = "autoCalendar"
        private const val KEY_NOTIFICATIONS_ASKED = "notificationsAsked"
        private const val NO_CALENDAR = -1L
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
