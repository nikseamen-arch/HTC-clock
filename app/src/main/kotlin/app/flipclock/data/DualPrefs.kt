package app.flipclock.data

import android.content.Context
import app.flipclock.weather.Place
import app.flipclock.weather.WeatherSnapshot
import org.json.JSONObject

class DualPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("dual_widget", Context.MODE_PRIVATE)

    var style: String
        get() = prefs.getString(STYLE, "cards")?.takeIf { it == "rows" || it == "strip" } ?: "cards"
        set(value) = prefs.edit().putString(STYLE, value).apply()

    var showWeather: Boolean
        get() = prefs.getBoolean(WEATHER, true)
        set(value) = prefs.edit().putBoolean(WEATHER, value).apply()

    var showDate: Boolean
        get() = prefs.getBoolean(DATE, true)
        set(value) = prefs.edit().putBoolean(DATE, value).apply()

    var showOffset: Boolean
        get() = prefs.getBoolean(OFFSET, true)
        set(value) = prefs.edit().putBoolean(OFFSET, value).apply()

    var use24: Boolean
        get() = prefs.getBoolean(USE24, false)
        set(value) = prefs.edit().putBoolean(USE24, value).apply()

    var celsius: Boolean
        get() = prefs.getBoolean(CELSIUS, true)
        set(value) = prefs.edit().putBoolean(CELSIUS, value).apply()

    var leftColor: Int
        get() = prefs.getInt(LEFT_COLOR, 0)
        set(value) = prefs.edit().putInt(LEFT_COLOR, value).apply()

    var rightColor: Int
        get() = prefs.getInt(RIGHT_COLOR, 1)
        set(value) = prefs.edit().putInt(RIGHT_COLOR, value).apply()

    var transparency: Int
        get() = prefs.getInt(ALPHA, 0).coerceIn(0, 80)
        set(value) = prefs.edit().putInt(ALPHA, value.coerceIn(0, 80)).apply()

    fun place(side: String): Place? {
        val raw = prefs.getString(placeKey(side), null) ?: return null
        return runCatching {
            val obj = JSONObject(raw)
            Place(obj.getString("n"), obj.optString("c"), obj.getDouble("a"), obj.getDouble("o"))
        }.getOrNull()
    }

    fun savePlace(side: String, place: Place?) {
        val editor = prefs.edit()
        if (place != place(side)) editor.remove(faceKey(side))
        if (place == null) {
            editor.remove(placeKey(side))
        } else {
            editor.putString(
                placeKey(side),
                JSONObject()
                    .put("n", place.name)
                    .put("c", place.country)
                    .put("a", place.latitude)
                    .put("o", place.longitude)
                    .toString(),
            )
        }
        editor.apply()
    }

    fun face(side: String): WeatherSnapshot? {
        val raw = prefs.getString(faceKey(side), null) ?: return null
        return runCatching { WeatherSnapshot.fromJson(raw) }.getOrNull()
    }

    fun saveFace(side: String, snapshot: WeatherSnapshot) {
        prefs.edit().putString(faceKey(side), snapshot.toJson()).apply()
    }

    private fun placeKey(side: String) = "place_$side"
    private fun faceKey(side: String) = "face_$side"

    companion object {
        private const val STYLE = "style"
        private const val WEATHER = "weather"
        private const val DATE = "date"
        private const val OFFSET = "offset"
        private const val USE24 = "use24"
        private const val CELSIUS = "celsius"
        private const val LEFT_COLOR = "left_color"
        private const val RIGHT_COLOR = "right_color"
        private const val ALPHA = "transparency"
    }
}
