package app.flipclock.weather

import app.flipclock.R

object WeatherCode {
    fun label(code: Int): String = when (code) {
        0 -> "Ясно"
        1 -> "Малооблачно"
        2 -> "Переменная облачность"
        3 -> "Пасмурно"
        45, 48 -> "Туман"
        51, 53, 55, 56, 57 -> "Морось"
        61, 63, 65, 66, 67 -> "Дождь"
        71, 73, 75, 77 -> "Снег"
        80, 81, 82 -> "Ливень"
        85, 86 -> "Снегопад"
        95 -> "Гроза"
        96, 99 -> "Гроза с градом"
        else -> "Облачно"
    }

    fun icon(
        code: Int,
        isDay: Boolean,
        cloudCover: Int = -1,
        windMs: Double = 0.0,
        precipMm: Double = 0.0,
    ): Int {
        val fair = code in 0..3
        if (fair && windMs >= 11.0) return R.drawable.weather_wind
        val mostly = cloudCover in 60..85
        return when (code) {
            0, 1 -> if (isDay) R.drawable.weather_clear_day else R.drawable.weather_clear_night
            2 -> when {
                mostly && isDay -> R.drawable.weather_mostly_cloudy_day
                mostly -> R.drawable.weather_mostly_cloudy_night
                isDay -> R.drawable.weather_partly_cloudy_day
                else -> R.drawable.weather_partly_cloudy_night
            }
            3 -> R.drawable.weather_overcast
            45, 48 -> R.drawable.weather_fog
            51, 53, 55 -> R.drawable.weather_drizzle
            56, 57, 66, 67 -> R.drawable.weather_freezing_rain
            61, 63 -> R.drawable.weather_rain
            65, 82 -> R.drawable.weather_heavy_rain
            80, 81 -> if (isDay) R.drawable.weather_showers_day else R.drawable.weather_showers_night
            71, 73, 77, 85 -> R.drawable.weather_snow
            75, 86 -> R.drawable.weather_heavy_snow
            95 -> if (precipMm > 0.0) R.drawable.weather_thunderstorm_rain else R.drawable.weather_thunderstorm
            96, 99 -> R.drawable.weather_thunderstorm_hail
            else -> R.drawable.weather_overcast
        }
    }

    /** Одноцветные значки для экрана блокировки. */
    fun lockIcon(code: Int, isDay: Boolean): Int = when (code) {
        0, 1 -> if (isDay) R.drawable.lock_sun else R.drawable.lock_moon
        2 -> if (isDay) R.drawable.lock_partly else R.drawable.lock_cloud
        45, 48 -> R.drawable.lock_fog
        71, 73, 75, 77, 85, 86 -> R.drawable.lock_snow
        95, 96, 99 -> R.drawable.lock_storm
        51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82 -> R.drawable.lock_rain
        else -> R.drawable.lock_cloud
    }

    fun widgetIcon(code: Int, isDay: Boolean): Int = when (code) {
        0, 1 -> if (isDay) R.drawable.oppo_sun else R.drawable.oppo_moon
        2 -> if (isDay) R.drawable.oppo_sun_cloud else R.drawable.oppo_cloud
        3 -> R.drawable.oppo_cloud
        45, 48 -> R.drawable.oppo_fog
        56, 57, 66, 67 -> R.drawable.oppo_rain_snow
        71, 73, 75, 77, 85, 86 -> R.drawable.oppo_snow
        95, 96, 99 -> R.drawable.oppo_storm
        51, 53, 55, 61, 63, 65, 80, 81, 82 -> R.drawable.oppo_rain
        else -> if (isDay) R.drawable.oppo_sun_cloud else R.drawable.oppo_cloud
    }
}
