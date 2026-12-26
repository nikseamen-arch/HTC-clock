package app.flipclock.data

import app.flipclock.widget.PanelSize
import android.content.Context
import app.flipclock.weather.Place
import app.flipclock.weather.WeatherSnapshot
import app.flipclock.widget.TapZones
import app.flipclock.widget.WidgetTheme
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

class WidgetPrefs(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    var use24: Boolean
        get() = prefs.getBoolean(KEY_USE24, true)
        set(value) {
            prefs.edit().putBoolean(KEY_USE24, value).commit()
        }

    var celsius: Boolean
        get() = prefs.getBoolean(KEY_CELSIUS, true)
        set(value) {
            prefs.edit().putBoolean(KEY_CELSIUS, value).commit()
        }

    var bgAlpha: Int
        get() {
            useGlassierPanel()
            return prefs.getInt(KEY_ALPHA, DEFAULT_ALPHA)
        }
        set(value) {
            prefs.edit().putInt(KEY_ALPHA, value.coerceIn(0, 255)).putBoolean(KEY_ALPHA_V2, true).commit()
        }

    fun place(): Place? {
        if (!prefs.contains(KEY_LAT)) return null
        val name = prefs.getString(KEY_CITY, null) ?: return null
        return Place(
            name = name,
            country = prefs.getString(KEY_COUNTRY, "").orEmpty(),
            latitude = Double.fromBits(prefs.getLong(KEY_LAT, 0L)),
            longitude = Double.fromBits(prefs.getLong(KEY_LON, 0L)),
        )
    }

    fun savePlace(place: Place) {
        prefs.edit()
            .putString(KEY_CITY, place.name)
            .putString(KEY_COUNTRY, place.country)
            .putLong(KEY_LAT, place.latitude.toRawBits())
            .putLong(KEY_LON, place.longitude.toRawBits())
            .commit()
    }

    fun herePlace(): Place? {
        if (!prefs.contains(KEY_HERE_LAT)) return null
        val name = prefs.getString(KEY_HERE_CITY, null) ?: return null
        return Place(
            name = name,
            country = prefs.getString(KEY_HERE_COUNTRY, "").orEmpty(),
            latitude = Double.fromBits(prefs.getLong(KEY_HERE_LAT, 0L)),
            longitude = Double.fromBits(prefs.getLong(KEY_HERE_LON, 0L)),
        )
    }

    fun saveHere(place: Place) {
        prefs.edit()
            .putString(KEY_HERE_CITY, place.name)
            .putString(KEY_HERE_COUNTRY, place.country)
            .putLong(KEY_HERE_LAT, place.latitude.toRawBits())
            .putLong(KEY_HERE_LON, place.longitude.toRawBits())
            .commit()
    }

    var widgetCityId: String
        get() = prefs.getString(KEY_WIDGET_CITY, CityStore.HERE) ?: CityStore.HERE
        set(value) {
            prefs.edit().putString(KEY_WIDGET_CITY, value).commit()
        }

    fun snapshot(): WeatherSnapshot? {
        val raw = prefs.getString(KEY_SNAP, null) ?: return null
        val hit = memorySnap
        if (hit != null && memoryRaw == raw) return hit
        synchronized(memoryLock) {
            if (memoryRaw == raw) return memorySnap
            val parsed = runCatching { WeatherSnapshot.fromJson(raw) }.getOrNull()
            memoryRaw = raw
            memorySnap = parsed
            return parsed
        }
    }

    fun useGlassierPanel() {
        if (prefs.getBoolean(KEY_ALPHA_V2, false)) return
        val current = prefs.getInt(KEY_ALPHA, LEGACY_ALPHA)
        val next = if (!prefs.contains(KEY_ALPHA) || current == LEGACY_ALPHA) DEFAULT_ALPHA else current
        prefs.edit().putInt(KEY_ALPHA, next).putBoolean(KEY_ALPHA_V2, true).commit()
    }
    var intervalMinutes: Int
        get() {
            val value = prefs.getInt(KEY_INTERVAL, 45)
            return if (value == 30 || value == 60) value else 45
        }
        set(value) {
            val next = if (value == 30 || value == 60) value else 45
            prefs.edit().putInt(KEY_INTERVAL, next).commit()
        }

    var scheduledMinutes: Int
        get() = prefs.getInt(KEY_SCHEDULED, 0)
        set(value) {
            prefs.edit().putInt(KEY_SCHEDULED, value).commit()
        }

    var theme: String
        get() {
            val value = prefs.getString(KEY_THEME, WidgetTheme.SYSTEM)
            return if (value == WidgetTheme.DAY || value == WidgetTheme.NIGHT) value else WidgetTheme.SYSTEM
        }
        set(value) {
            val next = if (value == WidgetTheme.DAY || value == WidgetTheme.NIGHT) value else WidgetTheme.SYSTEM
            prefs.edit().putString(KEY_THEME, next).commit()
        }

    /** Стиль перекидных часов: classic, frost, smoked, graphite. */
    var skin: String
        get() = WidgetTheme.skin(prefs.getString(KEY_SKIN, null))
        set(value) {
            prefs.edit().putString(KEY_SKIN, WidgetTheme.skin(value)).commit()
        }

    var iconScale: Int
        get() = prefs.getInt(KEY_SCALE, 100).coerceIn(100, 200)
        set(value) {
            prefs.edit().putInt(KEY_SCALE, value.coerceIn(100, 200)).commit()
        }

    /** Высота нижней панели, % от обычной. */
    var panelHeight: Int
        get() = prefs.getInt("panel_height", 100).coerceIn(PanelSize.HEIGHT_MIN, PanelSize.HEIGHT_MAX)
        set(value) {
            prefs.edit().putInt("panel_height", value).commit()
        }

    /** Размер текста на нижней панели, % от обычного. */
    var panelText: Int
        get() = prefs.getInt("panel_text", 100).coerceIn(PanelSize.TEXT_MIN, PanelSize.TEXT_MAX)
        set(value) {
            prefs.edit().putInt("panel_text", value).commit()
        }

    var wifiOnly: Boolean
        get() = prefs.getBoolean(KEY_WIFI, false)
        set(value) {
            prefs.edit().putBoolean(KEY_WIFI, value).commit()
        }

    fun spanFor(template: String): Int = prefs.getInt(spanKey(template), 0)

    fun rowsFor(template: String): Int = prefs.getInt(rowsKey(template), 2)

    fun saveSize(template: String, span: Int, rows: Int) {
        prefs.edit()
            .putInt(spanKey(template), span.coerceIn(4, 6))
            .putInt(rowsKey(template), if (rows == 1 && template != "minimal") 1 else 2)
            .commit()
    }

    private fun spanKey(template: String) = "span2_$template"

    private fun rowsKey(template: String) = "rows2_$template"

    var iconShift: Int
        get() = prefs.getInt(KEY_SHIFT, SHIFT_DEFAULT).coerceIn(0, SHIFT_MAX)
        set(value) {
            prefs.edit().putInt(KEY_SHIFT, value.coerceIn(0, SHIFT_MAX)).commit()
        }

    var followLocation: Boolean
        get() = prefs.getBoolean(KEY_FOLLOW, false)
        set(value) {
            prefs.edit().putBoolean(KEY_FOLLOW, value).commit()
        }

    fun recentPlaces(): List<Place> {
        val raw = prefs.getString(KEY_RECENT, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (index in 0 until array.length()) {
                    add(array.getJSONObject(index).toPlace())
                }
            }
        }.getOrDefault(emptyList())
    }

    fun remember(place: Place) {
        val next = (listOf(place) + recentPlaces())
            .distinctBy { it.name.lowercase() + (it.latitude * 50).roundToInt() }
            .take(6)
        val array = JSONArray()
        next.forEach { array.put(it.toJson()) }
        prefs.edit().putString(KEY_RECENT, array.toString()).commit()
    }

    fun tapAction(zone: String): String? = prefs.getString(tapKey(zone), null)?.ifBlank { null }

    fun setTapAction(zone: String, value: String?) {
        val editor = prefs.edit()
        if (value.isNullOrBlank()) editor.remove(tapKey(zone)) else editor.putString(tapKey(zone), value)
        editor.apply()
    }

    fun clearTapActions() {
        prefs.edit()
            .remove(tapKey(TapZones.HOUR))
            .remove(tapKey(TapZones.MINUTE))
            .remove(tapKey(TapZones.WEATHER))
            .apply()
    }

    private fun tapKey(zone: String) = "tap_$zone"

    fun saveSnapshot(snapshot: WeatherSnapshot) {
        val raw = snapshot.toJson()
        synchronized(memoryLock) {
            memoryRaw = raw
            memorySnap = snapshot
        }
        prefs.edit().putString(KEY_SNAP, raw).apply()
        saveCitySnapshot(widgetCityId, snapshot)
    }

    fun citySnapshot(id: String): WeatherSnapshot? {
        val raw = prefs.getString(citySnapKey(id), null) ?: return null
        return runCatching { WeatherSnapshot.fromJson(raw) }.getOrNull()
    }

    fun saveCitySnapshot(id: String, snapshot: WeatherSnapshot) {
        prefs.edit().putString(citySnapKey(id), snapshot.toJson()).apply()
    }

    fun clearCitySnapshot(id: String) {
        prefs.edit().remove(citySnapKey(id)).apply()
        if (id == widgetCityId) {
            synchronized(memoryLock) {
                memoryRaw = null
                memorySnap = null
            }
            prefs.edit().remove(KEY_SNAP).apply()
        }
    }

    var weatherAbove: Boolean
        get() = prefs.getBoolean(KEY_WEATHER_ABOVE, true)
        set(value) {
            prefs.edit().putBoolean(KEY_WEATHER_ABOVE, value).commit()
        }

    var panelBelow: Boolean
        get() = prefs.getBoolean(KEY_PANEL_BELOW, true)
        set(value) {
            prefs.edit().putBoolean(KEY_PANEL_BELOW, value).commit()
        }

    fun hasLook(id: Int): Boolean = id > 0 && prefs.contains(lookKey(id))

    fun look(id: Int): WidgetLook = if (hasLook(id)) readLook(prefs.getString(lookKey(id), null)) ?: globalLook() else globalLook()

    fun globalLook(): WidgetLook {
        val place = place()
        return WidgetLook(
            theme = theme,
            iconScale = iconScale,
            iconShift = iconShift,
            bgAlpha = bgAlpha,
            use24 = use24,
            celsius = celsius,
            cityId = widgetCityId,
            cityName = place?.name.orEmpty(),
            latitude = place?.latitude ?: 0.0,
            longitude = place?.longitude ?: 0.0,
            hourTap = tapAction(TapZones.HOUR),
            minuteTap = tapAction(TapZones.MINUTE),
            weatherTap = tapAction(TapZones.WEATHER),
            weatherAbove = weatherAbove,
            panelBelow = panelBelow,
            skin = skin,
            panelHeight = panelHeight,
            panelText = panelText,
        )
    }

    fun saveLook(id: Int, look: WidgetLook) {
        if (id <= 0) return
        prefs.edit().putString(lookKey(id), look.toJson()).commit()
    }

    fun ensureStyles() {
        listOf("flip", "minimal").forEach { name ->
            if (!prefs.contains(styleKey(name))) saveTemplateLook(name, globalLook())
        }
    }

    fun templateLook(template: String): WidgetLook {
        val stored = readLook(prefs.getString(styleKey(template), null)) ?: globalLook()
        val place = place()
        return stored.copy(
            cityId = widgetCityId,
            cityName = place?.name.orEmpty(),
            latitude = place?.latitude ?: 0.0,
            longitude = place?.longitude ?: 0.0,
        )
    }

    fun saveTemplateLook(template: String, look: WidgetLook) {
        prefs.edit().putString(styleKey(template), look.toJson()).commit()
    }

    fun clearLook(id: Int) {
        prefs.edit().remove(lookKey(id)).apply()
    }

    fun lookIds(): List<Int> = prefs.all.keys.mapNotNull { key ->
        if (!key.startsWith(LOOK_PREFIX)) null else key.removePrefix(LOOK_PREFIX).toIntOrNull()
    }

    fun retouchLooks(transform: (WidgetLook) -> WidgetLook) {
        lookIds().forEach { id -> saveLook(id, transform(look(id))) }
    }

    fun savedLooks(): List<WidgetLook> {
        return prefs.all.keys.mapNotNull { key ->
            if (!key.startsWith(LOOK_PREFIX)) return@mapNotNull null
            readLook(prefs.getString(key, null))
        }
    }

    fun writeAppearance(look: WidgetLook) {
        theme = look.theme
        iconScale = look.iconScale
        iconShift = look.iconShift
        bgAlpha = look.bgAlpha
        use24 = look.use24
        celsius = look.celsius
        weatherAbove = look.weatherAbove
        panelBelow = look.panelBelow
        skin = look.skin
        panelHeight = look.panelHeight
        panelText = look.panelText
        setTapAction(TapZones.HOUR, look.hourTap)
        setTapAction(TapZones.MINUTE, look.minuteTap)
        setTapAction(TapZones.WEATHER, look.weatherTap)
    }

    private fun lookKey(id: Int) = "$LOOK_PREFIX$id"

    private fun styleKey(template: String) = "$STYLE_PREFIX${if (template == "minimal") "minimal" else "flip"}"

    private fun readLook(raw: String?): WidgetLook? {
        if (raw.isNullOrBlank()) return null
        return runCatching {
            val obj = JSONObject(raw)
            WidgetLook(
                theme = obj.optString("theme", WidgetTheme.SYSTEM),
                iconScale = obj.optInt("scale", 100),
                iconShift = obj.optInt("shift", SHIFT_DEFAULT),
                bgAlpha = obj.optInt("alpha", DEFAULT_ALPHA),
                use24 = obj.optBoolean("h24", true),
                celsius = obj.optBoolean("c", true),
                cityId = obj.optString("city", CityStore.HERE),
                cityName = obj.optString("name"),
                latitude = obj.optDouble("lat", 0.0),
                longitude = obj.optDouble("lon", 0.0),
                hourTap = obj.optText("hour"),
                minuteTap = obj.optText("minute"),
                weatherTap = obj.optText("weather"),
                weatherAbove = obj.optBoolean("wxUp", true),
                panelBelow = obj.optBoolean("panelDown", true),
                skin = WidgetTheme.skin(obj.optString("skin")),
                panelHeight = obj.optInt("ph", 100),
                panelText = obj.optInt("pt", 100),
            )
        }.getOrNull()
    }

    private fun JSONObject.optText(key: String): String? {
        if (!has(key) || isNull(key)) return null
        return optString(key).ifBlank { null }
    }

    private fun citySnapKey(id: String) = "city_snap_$id"

    private fun Place.toJson(): JSONObject = JSONObject()
        .put("n", name)
        .put("c", country)
        .put("a", latitude)
        .put("o", longitude)

    private fun JSONObject.toPlace(): Place = Place(
        name = getString("n"),
        country = optString("c"),
        latitude = getDouble("a"),
        longitude = getDouble("o"),
    )

    companion object {
        const val NAME = "flipclock"
        private const val KEY_USE24 = "use24"
        private const val KEY_CELSIUS = "celsius"
        private const val KEY_ALPHA = "alpha"
        private const val KEY_CITY = "city"
        private const val KEY_COUNTRY = "country"
        private const val KEY_LAT = "lat"
        private const val KEY_LON = "lon"
        private const val KEY_SNAP = "snap"
        private const val KEY_FOLLOW = "follow_location"
        private const val KEY_THEME = "widget_theme"
        private const val KEY_SKIN = "widget_skin"
        private const val KEY_SCALE = "icon_scale"
        private const val KEY_WIFI = "wifi_only"
        private const val KEY_SHIFT = "icon_shift"
        const val SHIFT_MAX = 16
        const val SHIFT_DEFAULT = 9
        private const val KEY_RECENT = "recent"
        private const val KEY_INTERVAL = "interval_min"
        private const val KEY_SCHEDULED = "scheduled_min"
        private const val KEY_WIDGET_CITY = "widget_city"
        private const val KEY_HERE_CITY = "here_city"
        private const val KEY_HERE_COUNTRY = "here_country"
        private const val KEY_HERE_LAT = "here_lat"
        private const val KEY_HERE_LON = "here_lon"
        const val DEFAULT_ALPHA = 110
        private const val LEGACY_ALPHA = 168
        private const val KEY_ALPHA_V2 = "alpha_v2"
        private const val KEY_WEATHER_ABOVE = "weather_above"
        private const val KEY_PANEL_BELOW = "panel_below"
        private const val LOOK_PREFIX = "look_"
        private const val STYLE_PREFIX = "style_"
        private val memoryLock = Any()
        @Volatile private var memoryRaw: String? = null
        @Volatile private var memorySnap: WeatherSnapshot? = null
    }
}

data class WidgetLook(
    val theme: String,
    val iconScale: Int,
    val iconShift: Int,
    val bgAlpha: Int,
    val use24: Boolean,
    val celsius: Boolean,
    val cityId: String,
    val cityName: String,
    val latitude: Double,
    val longitude: Double,
    val hourTap: String?,
    val minuteTap: String?,
    val weatherTap: String?,
    val weatherAbove: Boolean,
    val panelBelow: Boolean,
    val skin: String = WidgetTheme.CLASSIC,
    val panelHeight: Int = 100,
    val panelText: Int = 100,
) {
    fun tap(zone: String): String? = when (zone) {
        TapZones.HOUR -> hourTap
        TapZones.MINUTE -> minuteTap
        else -> weatherTap
    }

    fun toJson(): String = JSONObject()
        .put("theme", theme)
        .put("scale", iconScale)
        .put("shift", iconShift)
        .put("alpha", bgAlpha)
        .put("h24", use24)
        .put("c", celsius)
        .put("city", cityId)
        .put("name", cityName)
        .put("lat", latitude)
        .put("lon", longitude)
        .put("hour", hourTap ?: JSONObject.NULL)
        .put("minute", minuteTap ?: JSONObject.NULL)
        .put("weather", weatherTap ?: JSONObject.NULL)
        .put("wxUp", weatherAbove)
        .put("panelDown", panelBelow)
        .put("skin", skin)
        .put("ph", panelHeight)
        .put("pt", panelText)
        .toString()
}
