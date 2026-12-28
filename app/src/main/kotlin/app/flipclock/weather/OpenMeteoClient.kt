package app.flipclock.weather

import okhttp3.Cache
import okhttp3.CacheControl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

class OpenMeteoClient(context: android.content.Context) {
    private val http = shared(context)

    fun search(query: String): List<Place> {
        val trimmed = query.trim()
        if (trimmed.length < 2) return emptyList()
        val key = trimmed.lowercase()
        cachedSearch(key)?.let { return it }
        val url = "https://geocoding-api.open-meteo.com/v1/search".toHttpUrl().newBuilder()
            .addQueryParameter("name", trimmed)
            .addQueryParameter("count", "6")
            .addQueryParameter("language", "ru")
            .addQueryParameter("format", "json")
            .build()
        val json = JSONObject(get(url.toString(), force = false))
        val results = json.optJSONArray("results")
        val found = if (results == null) {
            emptyList()
        } else {
            buildList {
                for (index in 0 until results.length()) {
                    val item = results.getJSONObject(index)
                    add(
                        Place(
                            name = item.getString("name"),
                            country = item.optString("country"),
                            latitude = item.getDouble("latitude"),
                            longitude = item.getDouble("longitude"),
                        ),
                    )
                }
            }
        }
        rememberSearch(key, found)
        return found
    }

    fun reverse(latitude: Double, longitude: Double): Place {
        val key = "${(latitude * 100).toInt()}:${(longitude * 100).toInt()}"
        cachedReverse(key)?.let { return it }
        val url = "https://nominatim.openstreetmap.org/reverse".toHttpUrl().newBuilder()
            .addQueryParameter("format", "jsonv2")
            .addQueryParameter("lat", latitude.toString())
            .addQueryParameter("lon", longitude.toString())
            .addQueryParameter("accept-language", "ru")
            .build()
        val json = JSONObject(get(url.toString(), force = false))
        val address = json.optJSONObject("address")
        val name = firstNonBlank(
            address?.optString("city"),
            address?.optString("town"),
            address?.optString("village"),
            address?.optString("municipality"),
            address?.optString("state"),
            json.optString("name"),
        ) ?: "Моё место"
        val found = Place(
            name = name,
            country = address?.optString("country").orEmpty(),
            latitude = latitude,
            longitude = longitude,
        )
        rememberReverse(key, found)
        return found
    }

    fun forecast(place: Place, force: Boolean): WeatherSnapshot {
        val url = "https://api.open-meteo.com/v1/forecast".toHttpUrl().newBuilder()
            .addQueryParameter("latitude", place.latitude.toString())
            .addQueryParameter("longitude", place.longitude.toString())
            .addQueryParameter(
                "current",
                "temperature_2m,apparent_temperature,relative_humidity_2m,dew_point_2m,visibility,wind_speed_10m,wind_gusts_10m,wind_direction_10m,surface_pressure,weather_code,is_day,cloud_cover,precipitation",
            )
            .addQueryParameter(
                "hourly",
                "temperature_2m,weather_code,is_day,precipitation_probability,uv_index,visibility,surface_pressure",
            )
            .addQueryParameter(
                "daily",
                "weather_code,temperature_2m_max,temperature_2m_min,precipitation_sum,uv_index_max,sunrise,sunset",
            )
            .addQueryParameter("timezone", "auto")
            .addQueryParameter("wind_speed_unit", "ms")
            .addQueryParameter("forecast_days", "10")
            .build()
        val json = JSONObject(get(url.toString(), force))
        val current = json.getJSONObject("current")
        val daily = json.getJSONObject("daily")
        val dates = daily.getJSONArray("time")
        val codes = daily.getJSONArray("weather_code")
        val highs = daily.getJSONArray("temperature_2m_max")
        val lows = daily.getJSONArray("temperature_2m_min")
        val rains = daily.optJSONArray("precipitation_sum")
        val uvs = daily.optJSONArray("uv_index_max")
        val days = buildList {
            for (index in 0 until dates.length()) {
                if (highs.isNull(index) || lows.isNull(index)) continue
                add(
                    DayPoint(
                        date = dates.getString(index),
                        code = codes.optInt(index),
                        maxC = highs.optDouble(index),
                        minC = lows.optDouble(index),
                        precipMm = rains?.optDouble(index, Double.NaN) ?: Double.NaN,
                        uvMax = uvs?.optDouble(index, -1.0) ?: -1.0,
                    ),
                )
            }
        }
        val hourly = json.optJSONObject("hourly")
        val hours = parseHours(hourly, current.optString("time"))
        val nowHour = hours.firstOrNull()
        val rises = daily.optJSONArray("sunrise")
        val sets = daily.optJSONArray("sunset")
        return WeatherSnapshot(
            city = place.name,
            latitude = place.latitude,
            longitude = place.longitude,
            tempC = current.getDouble("temperature_2m"),
            code = current.getInt("weather_code"),
            isDay = current.optInt("is_day", 1) == 1,
            updatedAtEpochMs = System.currentTimeMillis(),
            days = days,
            cloudCover = current.optInt("cloud_cover", -1),
            windMs = current.optDouble("wind_speed_10m", 0.0),
            precipMm = current.optDouble("precipitation", 0.0),
            apparentC = current.optDouble("apparent_temperature", current.getDouble("temperature_2m")),
            humidity = current.optInt("relative_humidity_2m", -1),
            windDeg = current.optInt("wind_direction_10m", -1),
            pressureHpa = current.optDouble("surface_pressure", 0.0),
            precipProbability = nowHour?.precipProbability ?: -1,
            hours = hours,
            windGustMs = current.optDouble("wind_gusts_10m", 0.0),
            dewPointC = current.optDouble("dew_point_2m", Double.NaN),
            visibilityM = current.optDouble("visibility", hourlyNumber(hourly, "visibility", current.optString("time"))),
            uvIndex = hourlyNumber(hourly, "uv_index", current.optString("time")),
            sunrise = rises?.optString(0).orEmpty(),
            sunset = sets?.optString(0).orEmpty(),
            pressureTrend = pressureTrend(hourly, current.optString("time")),
            sunriseNext = rises?.optString(1).orEmpty(),
            sunsetNext = sets?.optString(1).orEmpty(),
            zoneId = json.optString("timezone"),
        )
    }

    /** Только текущая погода и максимум с минимумом: одним запросом на все города, ради экономии трафика. */
    fun current(places: List<Place>): List<CityNow> {
        if (places.isEmpty()) return emptyList()
        val url = "https://api.open-meteo.com/v1/forecast".toHttpUrl().newBuilder()
            .addQueryParameter("latitude", places.joinToString(",") { it.latitude.toString() })
            .addQueryParameter("longitude", places.joinToString(",") { it.longitude.toString() })
            .addQueryParameter("current", "temperature_2m,weather_code,is_day")
            .addQueryParameter("daily", "temperature_2m_max,temperature_2m_min")
            .addQueryParameter("timezone", "auto")
            .addQueryParameter("forecast_days", "1")
            .build()
        val body = get(url.toString(), force = true).trim()
        // Для одного города приходит объект, для нескольких — массив в том же порядке.
        val array = if (body.startsWith("[")) JSONArray(body) else JSONArray().put(JSONObject(body))
        if (array.length() != places.size) throw IOException("Неполный ответ")
        val at = System.currentTimeMillis()
        return places.mapIndexed { index, place ->
            val json = array.getJSONObject(index)
            val current = json.getJSONObject("current")
            val daily = json.optJSONObject("daily")
            CityNow(
                tempC = current.getDouble("temperature_2m"),
                code = current.getInt("weather_code"),
                isDay = current.optInt("is_day", 1) == 1,
                maxC = daily?.optJSONArray("temperature_2m_max")?.optDouble(0, Double.NaN) ?: Double.NaN,
                minC = daily?.optJSONArray("temperature_2m_min")?.optDouble(0, Double.NaN) ?: Double.NaN,
                zoneId = json.optString("timezone"),
                atMs = at,
                latitude = place.latitude,
                longitude = place.longitude,
            )
        }
    }

    private fun hourlyIndex(hourly: JSONObject?, time: String): Int {
        val times = hourly?.optJSONArray("time") ?: return -1
        val hourKey = time.take(13)
        for (index in 0 until times.length()) {
            if (times.optString(index).startsWith(hourKey)) return index
        }
        return -1
    }

    private fun hourlyNumber(hourly: JSONObject?, key: String, time: String): Double {
        val index = hourlyIndex(hourly, time)
        val values = hourly?.optJSONArray(key) ?: return -1.0
        if (index < 0 || values.isNull(index)) return -1.0
        return values.optDouble(index, -1.0)
    }

    private fun pressureTrend(hourly: JSONObject?, time: String): Int {
        val index = hourlyIndex(hourly, time)
        val values = hourly?.optJSONArray("surface_pressure") ?: return 0
        if (index < 3 || values.isNull(index) || values.isNull(index - 3)) return 0
        val delta = values.optDouble(index) - values.optDouble(index - 3)
        return when {
            delta > 0.8 -> 1
            delta < -0.8 -> -1
            else -> 0
        }
    }

    private fun parseHours(hourly: JSONObject?, currentTime: String): List<HourPoint> {
        if (hourly == null) return emptyList()
        val times = hourly.optJSONArray("time") ?: return emptyList()
        val temps = hourly.optJSONArray("temperature_2m") ?: return emptyList()
        val codes = hourly.optJSONArray("weather_code") ?: return emptyList()
        val days = hourly.optJSONArray("is_day")
        val pops = hourly.optJSONArray("precipitation_probability")
        val hourKey = currentTime.take(13)
        var start = 0
        for (index in 0 until times.length()) {
            if (times.optString(index).startsWith(hourKey)) {
                start = index
                break
            }
        }
        val last = minOf(times.length(), temps.length(), codes.length(), start + 24)
        return buildList {
            for (index in start until last) {
                if (temps.isNull(index)) continue
                add(
                    HourPoint(
                        time = times.optString(index),
                        tempC = temps.optDouble(index),
                        code = codes.optInt(index),
                        isDay = days?.optInt(index, 1) == 1,
                        precipProbability = pops?.optInt(index, -1) ?: -1,
                    ),
                )
            }
        }
    }

    private fun get(url: String, force: Boolean): String {
        val cache = if (force) {
            CacheControl.FORCE_NETWORK
        } else {
            CacheControl.Builder().maxAge(10, TimeUnit.MINUTES).build()
        }
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .cacheControl(cache)
            .build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            return response.body?.string() ?: throw IOException("Пустой ответ")
        }
    }

    private fun cachedSearch(key: String): List<Place>? = cached(searches, key)

    private fun rememberSearch(key: String, places: List<Place>) = remember(searches, key, places)

    private fun cachedReverse(key: String): Place? = cached(reverses, key)

    private fun rememberReverse(key: String, place: Place) = remember(reverses, key, place)

    private fun <T> cached(store: MutableMap<String, Pair<Long, T>>, key: String): T? {
        val hit = synchronized(store) { store[key] } ?: return null
        if (System.currentTimeMillis() - hit.first > LOOKUP_MS) {
            synchronized(store) { store.remove(key) }
            return null
        }
        return hit.second
    }

    private fun <T> remember(store: MutableMap<String, Pair<Long, T>>, key: String, value: T) {
        synchronized(store) {
            store[key] = System.currentTimeMillis() to value
            while (store.size > 24) {
                val eldest = store.keys.firstOrNull() ?: break
                store.remove(eldest)
            }
        }
    }

    private fun firstNonBlank(vararg values: String?): String? {
        return values.firstOrNull { !it.isNullOrBlank() }
    }

    companion object {
        private const val USER_AGENT = "FlipClock/1.0 (Android weather widget)"
        private const val LOOKUP_MS = 10 * 60 * 1000L
        private val searches = LinkedHashMap<String, Pair<Long, List<Place>>>()
        private val reverses = LinkedHashMap<String, Pair<Long, Place>>()
        @Volatile private var http: OkHttpClient? = null

        private fun shared(context: android.content.Context): OkHttpClient {
            http?.let { return it }
            synchronized(this) {
                http?.let { return it }
                val application = context.applicationContext
                val dir = File(application.cacheDir, "meteo")
                val client = OkHttpClient.Builder()
                    .addNetworkInterceptor { chain ->
                        if (app.flipclock.data.WidgetPrefs(application).wifiOnly && !onWifi(application))
                            throw java.io.IOException("Ожидание Wi-Fi")
                        chain.proceed(chain.request())
                    }
                    .cache(Cache(dir, 2L * 1024 * 1024))
                    .callTimeout(20, TimeUnit.SECONDS)
                    .addNetworkInterceptor { chain ->
                        val response = chain.proceed(chain.request())
                        if (!response.header("Cache-Control").isNullOrBlank()) return@addNetworkInterceptor response
                        response.newBuilder()
                            .header("Cache-Control", "public, max-age=600")
                            .build()
                    }
                    .build()
                http = client
                return client
            }
        }
    }
}
