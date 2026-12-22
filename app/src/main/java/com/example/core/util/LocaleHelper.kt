package com.example.core.util

import android.content.Context
import android.content.res.Configuration
import com.example.domain.model.AppLanguage
import java.util.Locale

object LocaleHelper {
    fun createLocalizedContext(base: Context, language: AppLanguage): Context {
        val locale = Locale.forLanguageTag(language.code)
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        config.setLayoutDirection(locale)
        return base.createConfigurationContext(config)
    }
}
