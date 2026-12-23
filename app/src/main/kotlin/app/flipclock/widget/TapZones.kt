package app.flipclock.widget

object TapZones {
    const val HOUR = "hour"
    const val MINUTE = "minute"
    const val WEATHER = "weather"
    const val NONE = "none"
    const val FORECAST = "forecast"
    const val EXTRA_ZONE = "zone"
    const val EXTRA_WIDGET = "widget"
    const val EXTRA_MISSING = "missing_app"

    fun title(zone: String): String = when (zone) {
        HOUR -> "часы"
        MINUTE -> "минуты"
        else -> "погоду"
    }

    fun defaultLabel(zone: String): String = when (zone) {
        WEATHER -> "Прогноз погоды"
        else -> "Ничего не открывать"
    }
}
