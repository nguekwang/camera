package dev.nguekwang.media.core

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/**
 * The app has one language (English) and one look (dark). Neither follows the
 * phone's settings, and neither can be changed.
 */
object Fixed {
    val LOCALE: Locale = Locale.US

    /** The base context with English and night mode, whatever the phone is set to. */
    fun wrap(base: Context): Context {
        Locale.setDefault(LOCALE)
        val config = Configuration(base.resources.configuration)
        config.setLocale(LOCALE)
        config.setLayoutDirection(LOCALE)
        config.uiMode = (config.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
            Configuration.UI_MODE_NIGHT_YES
        return base.createConfigurationContext(config)
    }
}
