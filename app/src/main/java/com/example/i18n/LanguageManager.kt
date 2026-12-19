package com.example.i18n

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.content.res.Resources
import androidx.core.os.ConfigurationCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

enum class AppLanguage(val code: String) {
    SYSTEM("system"),
    ARABIC("ar"),
    ENGLISH("en");

    companion object {
        fun fromCode(raw: String?): AppLanguage =
            entries.firstOrNull { it.code == raw } ?: SYSTEM
    }
}

tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext?.findActivity()
    else -> null
}

object LanguageManager {
    private const val PREFS_NAME = "repeateck_locale_prefs"
    private const val KEY_LANGUAGE = "app_language"

    private val _selectedLanguage = MutableStateFlow(AppLanguage.SYSTEM)
    val selectedLanguage: StateFlow<AppLanguage> = _selectedLanguage.asStateFlow()

    private val _systemLocaleVersion = MutableStateFlow(0)
    val systemLocaleVersion: StateFlow<Int> = _systemLocaleVersion.asStateFlow()

    fun init(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        _selectedLanguage.value = AppLanguage.fromCode(prefs.getString(KEY_LANGUAGE, AppLanguage.SYSTEM.code))
    }

    fun setLanguage(context: Context, language: AppLanguage) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_LANGUAGE, language.code).apply()
        _selectedLanguage.value = language
    }

    fun notifySystemConfigurationChanged() {
        _systemLocaleVersion.value += 1
    }

    fun resolveEffectiveLocale(
        language: AppLanguage = _selectedLanguage.value,
        systemConfig: Configuration = Resources.getSystem().configuration,
    ): Locale {
        return when (language) {
            AppLanguage.ARABIC -> Locale("ar")
            AppLanguage.ENGLISH -> Locale("en")
            AppLanguage.SYSTEM -> {
                val sysLocale = ConfigurationCompat.getLocales(systemConfig)[0] ?: Locale.getDefault()
                when (sysLocale.language.lowercase(Locale.ROOT)) {
                    "en" -> Locale("en")
                    else -> Locale("ar")
                }
            }
        }
    }

    fun localizedContext(
        base: Context,
        language: AppLanguage = _selectedLanguage.value,
        systemConfig: Configuration = Resources.getSystem().configuration,
    ): Context {
        val targetLocale = resolveEffectiveLocale(language, systemConfig)
        Locale.setDefault(targetLocale)
        val config = Configuration(base.resources.configuration)
        config.setLocale(targetLocale)
        config.setLayoutDirection(targetLocale)
        val configContext = base.createConfigurationContext(config)
        return object : ContextWrapper(base) {
            override fun getResources(): Resources = configContext.resources
        }
    }
}
