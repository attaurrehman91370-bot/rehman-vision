package com.personal.aivideostudio

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

internal object AppLocale {
    fun wrap(base: Context): Context {
        val language = base.getSharedPreferences("vcs_settings", Context.MODE_PRIVATE).getString("language", "English")
        val locale = if (language == "اردو" || language == "Urdu") Locale.forLanguageTag(if (language == "اردو" || language == "Urdu") "ur-PK" else "en-US")
        Locale.setDefault(locale)
        val configuration = Configuration(base.resources.configuration)
        configuration.setLocale(locale)
        return base.createConfigurationContext(configuration)
    }
}
