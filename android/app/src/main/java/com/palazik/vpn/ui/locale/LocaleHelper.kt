package com.palazik.vpn.ui.locale

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/** App UI language. The app always forces one of these (no system auto-detect). */
enum class AppLanguage(val tag: String, val displayName: String) {
    ENGLISH("en", "English"),
    PERSIAN("fa", "فارسی");

    /** True when this language is written right-to-left (Persian/Farsi is RTL). */
    val isRtl: Boolean get() = isRtlTag(tag)

    companion object {
        /** Language subtags written right-to-left; used to force an RTL layout direction. */
        private val RTL_TAGS = setOf("fa", "ar", "he", "iw", "ur", "yi", "ps", "sd", "ug")

        /**
         * The languages the user can pick from, in display order. Explicitly typed so
         * callers (e.g. the settings language picker) never hit inference errors, and
         * so a removed language can never linger in the picker.
         */
        val supported: List<AppLanguage> = listOf<AppLanguage>(ENGLISH, PERSIAN)

        fun isRtlTag(tag: String): Boolean =
            tag.lowercase(Locale.ROOT).substringBefore('-') in RTL_TAGS

        /** English is the default language. */
        fun fromName(name: String?): AppLanguage =
            entries.firstOrNull { it.name == name } ?: ENGLISH
    }
}

/**
 * Applies the user-chosen UI language by wrapping a base [Context] with the matching
 * locale. Persistence lives in the same "palazik_theme" prefs the theme uses, so it can
 * be read from `attachBaseContext` before Hilt/the ViewModel are available.
 */
object LocaleHelper {

    private const val THEME_PREFS = "palazik_theme"
    private const val KEY_LANGUAGE = "app_language"

    fun savedLanguage(context: Context): AppLanguage {
        val raw = context.getSharedPreferences(THEME_PREFS, Context.MODE_PRIVATE)
            .getString(KEY_LANGUAGE, AppLanguage.ENGLISH.name)
        return AppLanguage.fromName(raw)
    }

    fun persistLanguage(context: Context, language: AppLanguage) {
        context.getSharedPreferences(THEME_PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_LANGUAGE, language.name).apply()
    }

    /**
     * Persist [language] and recreate [activity] so [wrap] re-applies the locale from
     * `attachBaseContext`. This is what the language picker calls on selection: it saves
     * the choice and makes the running UI pick it up (including the layout direction for
     * RTL languages such as Persian).
     */
    fun apply(activity: Activity, language: AppLanguage) {
        persistLanguage(activity, language)
        activity.recreate()
    }

    /** Wrap [base] so resources resolve in the saved language (defaults to English). */
    fun wrap(base: Context): Context {
        val language = savedLanguage(base)
        val locale = Locale.forLanguageTag(language.tag)
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration).apply {
            setLocale(locale)
            // Persian is RTL: make the configuration itself RTL so views/Compose follow it.
            setLayoutDirection(locale)
        }
        return base.createConfigurationContext(config)
    }
}
