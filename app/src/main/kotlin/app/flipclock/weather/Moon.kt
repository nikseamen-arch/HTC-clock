package app.flipclock.weather

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

data class MoonInfo(
    val title: String,
    val illumination: Int,
    val moonset: String,
    val daysToFull: Int,
)

object Moon {
    fun now(latitude: Double, longitude: Double, zone: ZoneId = ZoneId.systemDefault()): MoonInfo {
        val moment = ZonedDateTime.now(zone)
        val light = illumination(moment.toInstant().toEpochMilli())
        val set = moonset(latitude, longitude, moment.toLocalDate(), zone)
        return MoonInfo(
            title = light.title,
            illumination = light.percent,
            moonset = set?.let { "%02d:%02d".format(it.hour, it.minute) } ?: "—",
            daysToFull = light.daysToFull,
        )
    }

    private data class Light(val percent: Int, val title: String, val daysToFull: Int)

    private fun illumination(epochMs: Long): Light {
        val d = toDays(epochMs)
        val sun = sunCoords(d)
        val moon = moonCoords(d)
        val phi = acos(
            (sin(sun.dec) * sin(moon.dec) + cos(sun.dec) * cos(moon.dec) * cos(sun.ra - moon.ra))
                .coerceIn(-1.0, 1.0),
        )
        val inc = atan2(149598000.0 * sin(phi), moon.dist - 149598000.0 * cos(phi))
        val angle = atan2(
            cos(sun.dec) * sin(sun.ra - moon.ra),
            sin(sun.dec) * cos(moon.dec) - cos(sun.dec) * sin(moon.dec) * cos(sun.ra - moon.ra),
        )
        val phase = 0.5 + 0.5 * inc * (if (angle < 0) -1 else 1) / PI
        val wrapped = ((phase % 1.0) + 1.0) % 1.0
        val percent = ((1 + cos(inc)) / 2.0 * 100).roundToInt().coerceIn(0, 100)
        val days = (((0.5 - wrapped + 1.0) % 1.0) * 29.530588).roundToInt().coerceAtLeast(0)
        return Light(percent, title(wrapped), days)
    }

    private fun title(phase: Double): String = when {
        phase < 0.03 || phase > 0.97 -> "Новолуние"
        phase < 0.22 -> "Молодая луна"
        phase < 0.28 -> "Первая четверть"
        phase < 0.47 -> "Прибывающая луна"
        phase < 0.53 -> "Полнолуние"
        phase < 0.72 -> "Убывающая луна"
        phase < 0.78 -> "Последняя четверть"
        else -> "Старая луна"
    }

    private fun moonset(latitude: Double, longitude: Double, date: LocalDate, zone: ZoneId): LocalTime? {
        val start = date.atStartOfDay(zone)
        val hc = 0.133 * RAD
        var h0 = altitude(start.toInstant().toEpochMilli(), latitude, longitude) - hc
        var setHour: Double? = null
        var hour = 1
        while (hour <= 24 && setHour == null) {
            val h1 = altitude(start.plusHours(hour.toLong()).toInstant().toEpochMilli(), latitude, longitude) - hc
            val h2 = altitude(start.plusHours((hour + 1).toLong()).toInstant().toEpochMilli(), latitude, longitude) - hc
            val a = (h0 + h2) / 2 - h1
            val b = (h2 - h0) / 2
            val xe = if (abs(a) < 1e-6) 0.0 else -b / (2 * a)
            val ye = (a * xe + b) * xe + h1
            val disc = b * b - 4 * a * h1
            if (disc >= 0 && abs(a) > 1e-6) {
                val dx = sqrt(disc) / (abs(a) * 2)
                var x1 = xe - dx
                val x2 = xe + dx
                var roots = 0
                if (abs(x1) <= 1) roots++
                if (abs(x2) <= 1) roots++
                if (x1 < -1) x1 = x2
                val hit = when (roots) {
                    1 -> if (h0 >= 0) hour + x1 else null
                    2 -> hour + if (ye < 0) x1 else x2
                    else -> null
                }
                if (hit != null) setHour = hit
            }
            h0 = h2
            hour += 2
        }
        val found = setHour ?: return null
        val minutes = (found * 60).roundToInt().coerceIn(0, 24 * 60 - 1)
        return LocalTime.of(minutes / 60, minutes % 60)
    }

    private fun altitude(epochMs: Long, latitude: Double, longitude: Double): Double {
        val d = toDays(epochMs)
        val coords = moonCoords(d)
        val lw = RAD * -longitude
        val hourAngle = sidereal(d, lw) - coords.ra
        val phi = RAD * latitude
        return asin(sin(phi) * sin(coords.dec) + cos(phi) * cos(coords.dec) * cos(hourAngle))
    }

    private data class Coords(val ra: Double, val dec: Double, val dist: Double)

    private fun moonCoords(d: Double): Coords {
        val l = RAD * (218.316 + 13.176396 * d) + RAD * 6.289 * sin(RAD * (134.963 + 13.064993 * d))
        val b = RAD * 5.128 * sin(RAD * (93.272 + 13.229350 * d))
        val dist = 385001 - 20905 * cos(RAD * (134.963 + 13.064993 * d))
        return Coords(rightAscension(l, b), declination(l, b), dist)
    }

    private fun sunCoords(d: Double): Coords {
        val mean = RAD * (357.5291 + 0.98560028 * d)
        val center = RAD * (1.9148 * sin(mean) + 0.02 * sin(2 * mean) + 0.0003 * sin(3 * mean))
        val longitude = mean + center + RAD * 102.9372 + PI
        return Coords(rightAscension(longitude, 0.0), declination(longitude, 0.0), 0.0)
    }

    private fun rightAscension(l: Double, b: Double): Double {
        return atan2(sin(l) * cos(OBLIQUITY) - tan(b) * sin(OBLIQUITY), cos(l))
    }

    private fun declination(l: Double, b: Double): Double {
        return asin(sin(b) * cos(OBLIQUITY) + cos(b) * sin(OBLIQUITY) * sin(l))
    }

    private fun sidereal(d: Double, lw: Double): Double = RAD * (280.16 + 360.9856235 * d) - lw

    private fun toDays(epochMs: Long): Double = epochMs / 86_400_000.0 - 10_957.5

    private const val RAD = PI / 180.0
    private val OBLIQUITY = RAD * 23.4397
}
