package app.kodopocket

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import app.kodopocket.data.Settings
import java.util.Locale

/**
 * App language: English, Serbian Cyrillic (`sr`) or Serbian Latin (`sr-Latn`), or the system's
 * (SPEC §3). Android 13+ keeps it as the per-app language; older versions get it by wrapping the
 * activity's context. Same as in RCH.
 */
object AppLocale {
    const val SYSTEM = ""
    const val ENGLISH = "en"
    const val SERBIAN_CYRILLIC = "sr"
    const val SERBIAN_LATIN = "sr-Latn"
    val choices = listOf(SYSTEM, ENGLISH, SERBIAN_CYRILLIC, SERBIAN_LATIN)

    fun wrap(base: Context): Context {
        if (Build.VERSION.SDK_INT >= 33) return base
        val tag = Settings.language(base).ifEmpty { return base }
        val config = Configuration(base.resources.configuration)
        config.setLocales(LocaleList(Locale.forLanguageTag(tag)))
        return base.createConfigurationContext(config)
    }

    /**
     * A context in the app's language, for texts made outside a screen: notifications and calendar
     * events. The application's own context may still be in the phone's language.
     */
    fun localized(context: Context): Context {
        val tag = current(context).ifEmpty { return context }
        val config = Configuration(context.resources.configuration)
        config.setLocales(LocaleList(Locale.forLanguageTag(tag)))
        return context.createConfigurationContext(config)
    }

    /** [context] in one of the app's languages, e.g. to know an event's title in each of them. */
    fun inLanguage(context: Context, tag: String): Context {
        val config = Configuration(context.resources.configuration)
        config.setLocales(LocaleList(Locale.forLanguageTag(tag)))
        return context.createConfigurationContext(config)
    }

    fun current(context: Context): String =
        if (Build.VERSION.SDK_INT >= 33) {
            context.getSystemService(LocaleManager::class.java).applicationLocales.toLanguageTags()
                .let { tags -> choices.firstOrNull { it.isNotEmpty() && tags.equals(it, ignoreCase = true) } ?: SYSTEM }
        } else {
            Settings.language(context)
        }

    fun set(activity: Activity, settings: Settings, tag: String) {
        settings.language = tag
        if (Build.VERSION.SDK_INT >= 33) {
            activity.getSystemService(LocaleManager::class.java).applicationLocales =
                if (tag.isEmpty()) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(tag)
        } else {
            activity.recreate()
        }
    }

    /**
     * After Auto Backup brought the settings back (SPEC §14.1): Android 13+ keeps the language
     * outside the app's files, and does not always bring it back itself.
     */
    fun restored(context: Context) {
        if (Build.VERSION.SDK_INT < 33) return
        val tag = Settings.language(context).takeIf { it in choices && it.isNotEmpty() } ?: return
        val manager = context.getSystemService(LocaleManager::class.java)
        if (manager.applicationLocales.isEmpty) manager.applicationLocales = LocaleList.forLanguageTags(tag)
    }

    /** The language picked on first run, from the phone's language. */
    fun firstRunChoice(system: Locale): String = when {
        system.language == "sr" && system.script.equals("Latn", ignoreCase = true) -> SERBIAN_LATIN
        system.language == "sr" -> SERBIAN_CYRILLIC
        system.language in setOf("hr", "bs", "sh", "cnr") -> SERBIAN_LATIN
        else -> SYSTEM
    }

    /** Runs once: a phone in Serbian, Croatian or Bosnian gets Serbian; anything else follows the system. */
    fun applyFirstRunDefault(context: Context, settings: Settings) {
        if (settings.languageChosen) return
        val tag = firstRunChoice(Locale.getDefault())
        settings.language = tag
        if (tag.isNotEmpty() && Build.VERSION.SDK_INT >= 33) {
            context.getSystemService(LocaleManager::class.java).applicationLocales = LocaleList.forLanguageTags(tag)
        }
    }
}
