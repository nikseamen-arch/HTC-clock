package app.flipclock.data

import android.content.Context
import app.flipclock.weather.CityNow
import org.json.JSONObject
import kotlin.math.abs

/** Краткая погода сохранённых городов для списка во вкладке «Город». */
class CityNowStore(context: Context) {
    private val store = context.applicationContext.getSharedPreferences("flipclock_citynow", Context.MODE_PRIVATE)
    private val full = WidgetPrefs(context.applicationContext)

    /** Самое свежее из краткой погоды и полного прогноза города, если виджет его уже загружал. */
    fun read(id: String, latitude: Double, longitude: Double): CityNow? {
        val brief = store.getString(id, null)?.let { raw ->
            runCatching {
                val json = JSONObject(raw)
                CityNow(
                    tempC = json.getDouble("t"),
                    code = json.getInt("c"),
                    isDay = json.getBoolean("d"),
                    maxC = json.optDouble("x", Double.NaN),
                    minC = json.optDouble("n", Double.NaN),
                    zoneId = json.optString("z"),
                    atMs = json.getLong("at"),
                    latitude = json.getDouble("a"),
                    longitude = json.getDouble("o"),
                )
            }.getOrNull()
        }
        val whole = full.citySnapshot(id)?.let { CityNow.from(it) }
        return listOfNotNull(brief, whole)
            .filter { abs(it.latitude - latitude) < 0.05 && abs(it.longitude - longitude) < 0.05 }
            .maxByOrNull { it.atMs }
    }

    fun write(id: String, now: CityNow) {
        val json = JSONObject()
            .put("t", now.tempC)
            .put("c", now.code)
            .put("d", now.isDay)
            .put("z", now.zoneId)
            .put("at", now.atMs)
            .put("a", now.latitude)
            .put("o", now.longitude)
        if (now.maxC.isFinite()) json.put("x", now.maxC)
        if (now.minC.isFinite()) json.put("n", now.minC)
        store.edit().putString(id, json.toString()).apply()
    }

    fun remove(id: String) {
        store.edit().remove(id).apply()
    }
}
