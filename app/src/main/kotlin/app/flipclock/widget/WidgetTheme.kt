package app.flipclock.widget

import android.content.Context
import android.content.res.Configuration
import app.flipclock.R
import app.flipclock.data.WidgetPrefs

object WidgetTheme {
    const val SYSTEM = "system"
    const val DAY = "day"
    const val NIGHT = "night"

    fun visual(sizeLayout: Int, theme: String): Int {
        val small = sizeLayout == R.layout.widget_4x1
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
