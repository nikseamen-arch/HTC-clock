package app.flipclock.weather

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToInt

data class Place(
    val name: String,
    val country: String,
    val latitude: Double,
    val longitude: Double,
)

data class DayPoint(
    val date: String,
    val code: Int,
    val maxC: Double,
    val minC: Double,
    val precipMm: Double = Double.NaN,
    val uvMax: Double = -1.0,
)

data class HourPoint(
    val time: String,
    val tempC: Double,
    val code: Int,
    val isDay: Boolean,
    val precipProbability: Int,
)

data class WeatherSnapshot(
    val city: String,
    val latitude: Double,
    val longitude: Double,
    val tempC: Double,
    val code: Int,
    val isDay: Boolean,
    val updatedAtEpochMs: Long,
    val days: List<DayPoint>,
    val cloudCover: Int = -1,
    val windMs: Double = 0.0,
    val precipMm: Double = 0.0,
    val apparentC: Double = Double.NaN,
    val humidity: Int = -1,
    val windDeg: Int = -1,
    val pressureHpa: Double = 0.0,
    val precipProbability: Int = -1,
    val hours: List<HourPoint> = emptyList(),
    val windGustMs: Double = 0.0,
    val dewPointC: Double = Double.NaN,
    val visibilityM: Double = -1.0,
    val uvIndex: Double = -1.0,
    val sunrise: String = "",
    val sunset: String = "",
    val pressureTrend: Int = 0,
    val sunriseNext: String = "",
    val sunsetNext: String = "",
    val zoneId: String = "",
) {
    fun toJson(): String {
        val daysJson = JSONArray()
        days.forEach { day ->
            daysJson.put(
                JSONObject()
                    .put("d", day.date)
                    .put("c", day.code)
                    .put("x", day.maxC.orNull())
                    .put("n", day.minC.orNull())
                    .put("p", day.precipMm.orNull())
                    .put("u", day.uvMax.orNull()),
            )
        }
        val hoursJson = JSONArray()
        hours.forEach { hour ->
            hoursJson.put(
                JSONObject()
                    .put("t", hour.time)
                    .put("p", hour.tempC.orNull())
                    .put("c", hour.code)
                    .put("d", if (hour.isDay) 1 else 0)
                    .put("r", hour.precipProbability),
            )
        }
        return JSONObject()
            .put("city", city)
            .put("lat", latitude)
            .put("lon", longitude)
            .put("temp", tempC)
            .put("code", code)
            .put("day", isDay)
            .put("at", updatedAtEpochMs)
            .put("cloud", cloudCover)
            .put("wind_ms", windMs)
            .put("rain", precipMm)
            .put("feel", if (apparentC.isNaN()) tempC else apparentC)
            .put("hum", humidity)
            .put("wdeg", windDeg)
            .put("hpa", pressureHpa)
            .put("pop", precipProbability)
            .put("gust", windGustMs)
            .put("dew", dewPointC.orNull())
            .put("vis", visibilityM)
            .put("uv", uvIndex)
            .put("rise", sunrise)
            .put("set", sunset)
            .put("ptrend", pressureTrend)
            .put("rise2", sunriseNext)
            .put("set2", sunsetNext)
            .put("zone", zoneId)
            .put("days", daysJson)
            .put("hours", hoursJson)
            .toString()
    }

    companion object {
        fun fromJson(raw: String): WeatherSnapshot {
            val obj = JSONObject(raw)
            val daysJson = obj.getJSONArray("days")
            val days = buildList {
                for (index in 0 until daysJson.length()) {
                    val day = daysJson.getJSONObject(index)
                    add(
                        DayPoint(
                            date = day.getString("d"),
                            code = day.getInt("c"),
                            maxC = day.optDouble("x", Double.NaN),
                            minC = day.optDouble("n", Double.NaN),
                            precipMm = day.optDouble("p", Double.NaN),
                            uvMax = day.optDouble("u", -1.0),
                        ),
                    )
                }
            }
            val hours = if (obj.has("hours")) {
                val hoursJson = obj.getJSONArray("hours")
                buildList {
                    for (index in 0 until hoursJson.length()) {
                        val hour = hoursJson.getJSONObject(index)
                        add(
                            HourPoint(
                                time = hour.getString("t"),
                                tempC = hour.optDouble("p", Double.NaN),
                                code = hour.getInt("c"),
                                isDay = hour.optInt("d", 1) == 1,
                                precipProbability = hour.optInt("r", -1),
                            ),
                        )
                    }
                }
            } else {
                emptyList()
            }
            val windMs = when {
                obj.has("wind_ms") -> obj.optDouble("wind_ms", 0.0)
                obj.has("wind") -> obj.optDouble("wind", 0.0) / 3.6
                else -> 0.0
            }
            return WeatherSnapshot(
                city = obj.getString("city"),
                latitude = obj.getDouble("lat"),
                longitude = obj.getDouble("lon"),
                tempC = obj.getDouble("temp"),
                code = obj.getInt("code"),
                isDay = obj.getBoolean("day"),
                updatedAtEpochMs = obj.getLong("at"),
                days = days,
                cloudCover = obj.optInt("cloud", -1),
                windMs = windMs,
                precipMm = obj.optDouble("rain", 0.0),
                apparentC = obj.optDouble("feel", Double.NaN),
                humidity = obj.optInt("hum", -1),
                windDeg = obj.optInt("wdeg", -1),
                pressureHpa = obj.optDouble("hpa", 0.0),
                precipProbability = obj.optInt("pop", -1),
                hours = hours,
                windGustMs = obj.optDouble("gust", 0.0),
                dewPointC = if (obj.has("dew") && !obj.isNull("dew")) obj.optDouble("dew") else Double.NaN,
                visibilityM = obj.optDouble("vis", -1.0),
                uvIndex = obj.optDouble("uv", -1.0),
                sunrise = obj.optString("rise"),
                sunset = obj.optString("set"),
                pressureTrend = obj.optInt("ptrend", 0),
                sunriseNext = obj.optString("rise2"),
                sunsetNext = obj.optString("set2"),
                zoneId = obj.optString("zone"),
            )
        }
    }
}

/** Сохранённый прогноз без прошедших часов и дней: «Сейчас» и «Сегодня» считаются по времени города. */
fun WeatherSnapshot.upToDate(nowMs: Long = System.currentTimeMillis()): WeatherSnapshot {
    val zone = runCatching { ZoneId.of(zoneId) }.getOrDefault(ZoneId.systemDefault())
    val now = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDateTime()
    val today = now.toLocalDate().toString()
    val hour = now.toString().take(13)
    val restDays = days.filter { it.date >= today }
    val restHours = hours.filter { it.time.take(13) >= hour }
    if (restDays.size == days.size && restHours.size == hours.size) return this
    val nextDay = days.size - restDays.size == 1 && sunriseNext.isNotBlank() && sunsetNext.isNotBlank()
    return copy(
        days = restDays,
        hours = restHours,
        precipProbability = restHours.firstOrNull()?.precipProbability ?: -1,
        sunrise = if (nextDay) sunriseNext else sunrise,
        sunset = if (nextDay) sunsetNext else sunset,
        sunriseNext = if (nextDay) "" else sunriseNext,
        sunsetNext = if (nextDay) "" else sunsetNext,
    )
}

/** JSONObject.put бросает исключение на NaN, поэтому пропуски пишем как null. */
private fun Double.orNull(): Any = if (isFinite()) this else JSONObject.NULL

data class CityNow(
    val tempC: Double,
    val code: Int,
    val isDay: Boolean,
    val maxC: Double,
    val minC: Double,
    val zoneId: String,
    val atMs: Long,
    val latitude: Double,
    val longitude: Double,
) {
    companion object {
        fun from(snapshot: WeatherSnapshot): CityNow {
            val today = snapshot.upToDate().days.firstOrNull()
            return CityNow(
                snapshot.tempC, snapshot.code, snapshot.isDay,
                today?.maxC ?: Double.NaN, today?.minC ?: Double.NaN,
                snapshot.zoneId, snapshot.updatedAtEpochMs, snapshot.latitude, snapshot.longitude,
            )
        }
    }
}

/** Погода старше трёх часов показывается серым. При редком расписании порог на час больше интервала. */
fun isOutdated(atMs: Long, intervalMinutes: Int, nowMs: Long = System.currentTimeMillis()): Boolean =
    nowMs - atMs > maxOf(180, intervalMinutes + 60) * 60_000L

fun formatTemp(celsius: Double, useCelsius: Boolean): String {
    if (!celsius.isFinite()) return "—°"
    val value = if (useCelsius) celsius else celsius * 9.0 / 5.0 + 32.0
    return "${value.roundToInt()}°"
}
