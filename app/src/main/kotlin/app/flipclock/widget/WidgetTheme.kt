package app.flipclock.widget

import android.content.Context
import android.content.res.Configuration
import app.flipclock.R
import app.flipclock.data.WidgetPrefs

object WidgetTheme {
    const val SYSTEM = "system"
    const val DAY = "day"
    const val NIGHT = "night"

    const val CLASSIC = "classic"
    const val FROST = "frost"
    const val SMOKED = "smoked"
    const val GRAPHITE = "graphite"

    fun skin(value: String?): String = if (value == FROST || value == SMOKED || value == GRAPHITE) value else CLASSIC

    /** Непрозрачность стекла: при ползунке по умолчанию (110) вид как задуман. */
    fun glassAlpha(skin: String, panel: Int): Int {
        val base = when (skin) {
            FROST -> 205
            SMOKED -> 130
            else -> 105
        }
        return (base + panel - 110).coerceIn(0, 255)
    }

    fun visual(sizeLayout: Int, theme: String, skin: String = CLASSIC): Int {
        val small = sizeLayout == R.layout.widget_4x1
        when (skin) {
            FROST -> return if (small) R.layout.widget_4x1_frost else R.layout.widget_frost
            SMOKED -> return if (small) R.layout.widget_4x1_smoked else R.layout.widget_smoked
            GRAPHITE -> return if (small) R.layout.widget_4x1_graphite else R.layout.widget_graphite
        }
        return when (theme) {
            DAY -> if (small) R.layout.widget_4x1_day else R.layout.widget_day
            NIGHT -> if (small) R.layout.widget_4x1_night else R.layout.widget_night
            else -> if (small) R.layout.widget_4x1_auto else R.layout.widget_auto
        }
    }

    fun isDay(context: Context, theme: String): Boolean {
        return when (theme) {
            DAY -> true
            NIGHT -> false
            else -> !systemNight(context)
        }
    }

    fun panelAlpha(prefs: WidgetPrefs): Int = prefs.bgAlpha.coerceIn(0, 255)

    private fun systemNight(context: Context): Boolean {
        val mode = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return mode == Configuration.UI_MODE_NIGHT_YES
    }
}
