package app.flipclock.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.location.LocationManager
import android.net.Uri
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import android.content.pm.PackageManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import app.flipclock.weather.Moon
import app.flipclock.weather.WeatherSnapshot
import app.flipclock.weather.formatTemp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private val SmallCardHeight = 196.dp
private val Night = Color(0xFF1A2236)
private val Soft = Color(0xFFC5CAD6)

@Composable
fun WeatherDetails(snapshot: WeatherSnapshot, celsius: Boolean, mapEpoch: Int = 0) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {

        WindCard(snapshot)
        MoonCard(snapshot)
        EqualRow {
            SunCard(snapshot, it)
            UvCard(snapshot, it)
        }
        EqualRow {
            FeelCard(snapshot, celsius, it)
            AverageCard(snapshot, celsius, it)
        }
        EqualRow {
            RainCard(snapshot, it)
            VisibilityCard(snapshot, it)
        }
        EqualRow {
            HumidityCard(snapshot, celsius, it)
            PressureCard(snapshot, it)
        }
        MapsRow(snapshot)
    }
}

@Composable
private fun EqualRow(content: @Composable RowScope.(Modifier) -> Unit) {
    Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        content(Modifier.weight(1f).fillMaxHeight().heightIn(min = SmallCardHeight))
    }
}

@Composable
internal fun RadarCard(snapshot: WeatherSnapshot, mapEpoch: Int) {
    RainPanel(snapshot, mapEpoch)
}

@Composable
private fun WindCard(snapshot: WeatherSnapshot) {
    val unit = LocalContext.current.displaySettings().getInt("speed",0).coerceIn(0,2)
    val factor = listOf(1.0,3.6,1.943844)[unit]
    val suffix = listOf("м/с","км/ч","уз")[unit]
    val speed = (snapshot.windMs * factor).roundToInt()
    val gust = (snapshot.windGustMs * factor).roundToInt().coerceAtLeast(speed)
    val deg = if (snapshot.windDeg < 0) 0 else snapshot.windDeg
    NightCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Canvas(Modifier.size(16.dp)) {
                val ink = Color(0xFFC5CAD6)
                listOf(0.28f, 0.52f, 0.76f).forEach { yf ->
                    val path = Path()
                    val y = size.height * yf
                    path.moveTo(size.width * 0.05f, y)
                    path.quadraticBezierTo(size.width * 0.38f, y - size.height * 0.22f, size.width * 0.95f, y)
                    drawPath(path, ink, style = Stroke(2f, cap = StrokeCap.Round))
                }
            }
            Text("ВЕТЕР", color = Soft, fontSize = 12.sp, letterSpacing = 1.2.sp)
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                WindLine("Ветер", "$speed $suffix")
                WindLine("Порывы ветра", "$gust $suffix")
                WindLine("Направление", if (snapshot.windDeg < 0) "—" else "$deg° ${compass(deg)}", last = true)
            }
            Spacer(Modifier.width(8.dp))
            WindDial(degrees = deg, speed = speed, suffix = suffix)
        }
    }
}

@Composable
private fun WindLine(title: String, value: String, last: Boolean = false) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, color = Color.White, fontSize = 16.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(value, color = Color(0xFFB7C0D0), fontSize = 16.sp, maxLines = 1)
        }
        if (!last) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0x22FFFFFF)))
        }
    }
}

@Composable
private fun WindDial(degrees: Int, speed: Int, suffix: String) {
    Box(Modifier.size(148.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val c = Offset(size.width / 2f, size.height / 2f)
            val r = size.minDimension / 2f - 2f
            for (index in 0 until 72) {
                val a = Math.toRadians(index * 5.0 - 90.0)
                val major = index % 18 == 0
                val inner = r - if (major) 14f else 8f
                drawLine(
                    Color(if (major) 0xCCFFFFFF else 0x66FFFFFF),
                    Offset(c.x + cos(a).toFloat() * inner, c.y + sin(a).toFloat() * inner),
                    Offset(c.x + cos(a).toFloat() * r, c.y + sin(a).toFloat() * r),
                    strokeWidth = if (major) 2.4f else 1.4f,
                    cap = StrokeCap.Round,
                )
            }
            fun at(bearing: Int, radius: Float): Offset {
                val a = Math.toRadians(bearing - 90.0)
                return Offset(c.x + cos(a).toFloat() * radius, c.y + sin(a).toFloat() * radius)
            }
            val from = at(degrees, r - 18f)
            val tip = at(degrees + 180, r - 16f)
            val base = at(degrees + 180, r - 30f)
            drawLine(Color.White, from, base, strokeWidth = 3f, cap = StrokeCap.Round)
            drawCircle(Color.White, 7.5f, from)
            val dir = Math.toRadians(degrees + 180 - 90.0)
            val px = -sin(dir).toFloat()
            val py = cos(dir).toFloat()
            val head = Path()
            head.moveTo(tip.x, tip.y)
            head.lineTo(base.x + px * 7f, base.y + py * 7f)
            head.lineTo(base.x - px * 7f, base.y - py * 7f)
            head.close()
            drawPath(head, Color.White)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$speed", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Medium, lineHeight = 34.sp)
            Text(suffix, color = Soft, fontSize = 12.sp)
        }
        Text("С", color = Soft, fontSize = 13.sp, modifier = Modifier.align(Alignment.TopCenter).padding(top = 16.dp))
        Text("В", color = Soft, fontSize = 13.sp, modifier = Modifier.align(Alignment.CenterEnd).padding(end = 16.dp))
        Text("Ю", color = Soft, fontSize = 13.sp, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp))
        Text("З", color = Soft, fontSize = 13.sp, modifier = Modifier.align(Alignment.CenterStart).padding(start = 16.dp))
    }
}

@Composable
private fun MoonCard(snapshot: WeatherSnapshot) {
    val moon = remember(snapshot.latitude, snapshot.longitude, snapshot.updatedAtEpochMs) {
        Moon.now(snapshot.latitude, snapshot.longitude, runCatching { java.time.ZoneId.of(snapshot.zoneId) }.getOrDefault(java.time.ZoneId.systemDefault()))
    }
    NightCard {
        DetailLabel(moon.title)
        Spacer(Modifier.height(8.dp))
        Metric("Освещённость", "${moon.illumination} %")
        Metric("Заход луны", moon.moonset)
        Metric("Следующее полнолуние", if (moon.daysToFull == 0) "сегодня" else "через ${moon.daysToFull} дн.")
    }
}

@Composable
private fun SunCard(snapshot: WeatherSnapshot, modifier: Modifier) {
    val now = java.time.LocalTime.now(runCatching { java.time.ZoneId.of(snapshot.zoneId) }.getOrDefault(java.time.ZoneId.systemDefault())).let { it.hour * 60 + it.minute }
    val rise = minutes(snapshot.sunrise)
    val set = minutes(snapshot.sunset)
    val upcomingRise = when {
        rise != null && now < rise -> snapshot.sunrise
        snapshot.sunriseNext.isNotBlank() -> snapshot.sunriseNext
        else -> snapshot.sunrise
    }
    val showSet = set != null && (rise == null || now >= rise) && now < set
    val hero = if (showSet) snapshot.sunset else upcomingRise
    val other = if (showSet) snapshot.sunrise else snapshot.sunset
    NightCard(modifier) {
        DetailLabel(if (showSet) "Заход солнца" else "Восход")
        Text(clock(hero), color = Color.White, fontSize = 36.sp, fontWeight = FontWeight.Light)
        SunCurve(if (showSet) snapshot.sunrise else upcomingRise, if (showSet) snapshot.sunset else other, snapshot)
        Text(
            if (showSet) "Заход солнца в ${clock(snapshot.sunset)}." else "Восход в ${clock(hero)}.",
            color = Soft,
            fontSize = 13.sp,
        )
        Text(
            if (showSet) "Восход: ${clock(other)}" else "Заход: ${clock(other)}",
            color = Soft,
            fontSize = 13.sp,
        )
    }
}

@Composable
private fun SunCurve(sunrise: String, sunset: String, snapshot: WeatherSnapshot) {
    val progress = dayProgress(sunrise, sunset, snapshot)
    Canvas(Modifier.fillMaxWidth().height(54.dp).padding(vertical = 6.dp)) {
        val path = Path()
        path.moveTo(0f, size.height * 0.85f)
        path.quadraticBezierTo(size.width / 2f, -size.height * 0.15f, size.width, size.height * 0.85f)
        drawPath(path, Color(0xFFB7C0CC), style = Stroke(3f, cap = StrokeCap.Round))
        drawLine(Color(0x55FFFFFF), Offset(0f, size.height * 0.85f), Offset(size.width, size.height * 0.85f), 1.5f)
        val t = progress.coerceIn(0f, 1f)
        val x = size.width * t
        val y = size.height * 0.85f + (t * (1f - t)) * -3.4f * size.height
        drawCircle(Color(0xFFD7DCE6), 6f, Offset(x, y))
    }
}

@Composable
private fun UvCard(snapshot: WeatherSnapshot, modifier: Modifier) {
    val uv = if (snapshot.uvIndex >= 0) snapshot.uvIndex else snapshot.days.firstOrNull()?.uvMax ?: -1.0
    val value = if (uv < 0) 0 else uv.roundToInt()
    NightCard(modifier) {
        DetailLabel("УФ-индекс")
        Text("$value", color = Color.White, fontSize = 36.sp, fontWeight = FontWeight.Light)
        Text(uvTitle(value), color = Color.White, fontSize = 20.sp)
        Spacer(Modifier.height(8.dp))
        BoxWithConstraints(Modifier.fillMaxWidth().height(16.dp)) {
            Box(
                Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Brush.horizontalGradient(listOf(Color(0xFF6EE28A), Color(0xFFE7E15A), Color(0xFFE37A3A), Color(0xFFD24B8A)))),
            )
            val travel = (maxWidth - 12.dp).coerceAtLeast(0.dp)
            Box(
                Modifier
                    .align(Alignment.CenterStart)
                    .offset(x = travel * (value / 11f).coerceIn(0f, 1f))
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(Color.White),
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(uvNote(value), color = Soft, fontSize = 13.sp)
    }
}

@Composable
private fun FeelCard(snapshot: WeatherSnapshot, celsius: Boolean, modifier: Modifier) {
    val feel = if (snapshot.apparentC.isNaN()) snapshot.tempC else snapshot.apparentC
    NightCard(modifier) {
        DetailLabel("Ощущ. как")
        Text(formatTemp(feel, celsius), color = Color.White, fontSize = 40.sp, fontWeight = FontWeight.Light)
        Spacer(Modifier.height(12.dp))
        Text(
            when {
                feel <= snapshot.tempC - 1.5 -> "Кажется холоднее, чем на термометре."
                feel >= snapshot.tempC + 1.5 -> "Кажется жарче, чем на термометре."
                else -> "Ощущается почти как температура воздуха."
            },
            color = Soft,
            fontSize = 13.sp,
        )
    }
}

@Composable
private fun AverageCard(snapshot: WeatherSnapshot, celsius: Boolean, modifier: Modifier) {
    val week = snapshot.days.take(7)
    val today = week.firstOrNull()
    val avg = if (week.isEmpty()) Double.NaN else week.map { it.maxC }.average()
    val delta = if (today == null || avg.isNaN()) Double.NaN else today.maxC - avg
    NightCard(modifier) {
        DetailLabel("К прогнозу недели")
        Text(if (delta.isNaN()) "—" else signedTemp(delta, celsius), color = Color.White, fontSize = 40.sp, fontWeight = FontWeight.Light)
        Text(
            when {
                delta.isNaN() -> "Нет данных за неделю."
                delta >= 1.0 -> "выше среднего максимума за неделю."
                delta <= -1.0 -> "ниже среднего максимума за неделю."
                else -> "около среднего максимума за неделю."
            },
            color = Soft,
            fontSize = 13.sp,
        )
        Spacer(Modifier.height(8.dp))
        Text("Сегодня:  макс. ${today?.let { formatTemp(it.maxC, celsius) } ?: "—"}", color = Soft, fontSize = 13.sp)
        Text("В среднем:  макс. ${if (avg.isNaN()) "—" else formatTemp(avg, celsius)}", color = Soft, fontSize = 13.sp)
    }
}

@Composable
private fun RainCard(snapshot: WeatherSnapshot, modifier: Modifier) {
    val today = snapshot.days.firstOrNull()
    val mm = today?.precipMm
    val next = snapshot.days.drop(1).firstOrNull { !it.precipMm.isNaN() && it.precipMm >= 0.2 }
    NightCard(modifier) {
        DetailLabel("Осадки")
        Text(if (mm == null || mm.isNaN()) "—" else rainText(mm), color = Color.White, fontSize = 36.sp)
        Text("сегодня", color = Color.White, fontSize = 18.sp)
        Spacer(Modifier.height(10.dp))
        Text(
            if (next == null) "В ближайшие дни заметных осадков не видно."
            else "${shortDate(next.date)} ожидается ${rainText(next.precipMm)} осадков.",
            color = Soft,
            fontSize = 13.sp,
        )
    }
}

@Composable
private fun VisibilityCard(snapshot: WeatherSnapshot, modifier: Modifier) {
    val km = if (snapshot.visibilityM < 0) null else snapshot.visibilityM / 1000.0
    NightCard(modifier) {
        DetailLabel("Видимость")
        Text(if (km == null) "—" else "${km.roundToInt()} км", color = Color.White, fontSize = 36.sp)
        Spacer(Modifier.height(12.dp))
        Text(
            when {
                km == null -> "Нет данных."
                km >= 20 -> "Сейчас видимость отличная."
                km >= 10 -> "Сейчас видимость хорошая."
                km >= 4 -> "Сейчас видимость средняя."
                else -> "Сейчас видимость ограниченная."
            },
            color = Soft,
            fontSize = 13.sp,
        )
    }
}

@Composable
private fun HumidityCard(snapshot: WeatherSnapshot, celsius: Boolean, modifier: Modifier) {
    NightCard(modifier) {
        DetailLabel("Влажность")
        Text(if (snapshot.humidity < 0) "—" else "${snapshot.humidity} %", color = Color.White, fontSize = 36.sp)
        Spacer(Modifier.height(12.dp))
        Text(
            if (snapshot.dewPointC.isNaN()) "Точка росы неизвестна." else "Точка росы сейчас: ${formatTemp(snapshot.dewPointC, celsius)}.",
            color = Soft,
            fontSize = 13.sp,
        )
    }
}

@Composable
private fun PressureCard(snapshot: WeatherSnapshot, modifier: Modifier) {
    val hpa = LocalContext.current.displaySettings().getInt("pressure",0) == 1
    val mm = if (snapshot.pressureHpa <= 0) null else (snapshot.pressureHpa * 0.750062).roundToInt()
    val fraction = (((mm ?: 760) - 730) / 60f).coerceIn(0f, 1f)
    NightCard(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Canvas(Modifier.size(16.dp)) {
                val c = Offset(size.width / 2f, size.height / 2f)
                val r = size.minDimension / 2f - 1f
                drawArc(Color(0x99FFFFFF), 130f, 270f, false, Offset(c.x - r, c.y - r), Size(r * 2, r * 2), style = Stroke(1.4f))
            }
            Spacer(Modifier.width(6.dp))
            DetailLabel("Давление")
        }
        Box(Modifier.fillMaxWidth().height(168.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val c = Offset(size.width / 2f, size.height / 2f)
                val r = size.minDimension * 0.46f
                val ticks = 46
                val start = 132.0
                val sweep = 276.0
                for (index in 0..ticks) {
                    val t = index / ticks.toFloat()
                    val math = Math.toRadians(start + sweep * t)
                    val major = index % 2 == 0
                    val inner = r - if (major) 11f else 7f
                    val alpha = when {
                        t <= fraction && fraction - t < 0.16f -> 0.45f + (1f - (fraction - t) / 0.16f) * 0.55f
                        t <= fraction -> 0.38f
                        else -> 0.2f
                    }
                    drawLine(
                        Color.White.copy(alpha = alpha),
                        Offset(c.x + cos(math).toFloat() * inner, c.y + sin(math).toFloat() * inner),
                        Offset(c.x + cos(math).toFloat() * r, c.y + sin(math).toFloat() * r),
                        strokeWidth = if (major) 2.4f else 1.6f,
                        cap = StrokeCap.Round,
                    )
                }
                val cap = Math.toRadians(start + sweep * fraction)
                val capInner = r - 14f
                drawLine(
                    Color.White,
                    Offset(c.x + cos(cap).toFloat() * capInner, c.y + sin(cap).toFloat() * capInner),
                    Offset(c.x + cos(cap).toFloat() * (r + 2f), c.y + sin(cap).toFloat() * (r + 2f)),
                    strokeWidth = 5.5f,
                    cap = StrokeCap.Round,
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Canvas(Modifier.size(22.dp, 10.dp)) {
                    drawLine(Color.White, Offset(4f, 2f), Offset(size.width - 4f, 2f), strokeWidth = 2.2f, cap = StrokeCap.Round)
                    drawLine(Color.White, Offset(4f, size.height - 2f), Offset(size.width - 4f, size.height - 2f), strokeWidth = 2.2f, cap = StrokeCap.Round)
                }
                Text(if (hpa && mm != null) snapshot.pressureHpa.roundToInt().toString() else mm?.toString() ?: "—", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Medium)
                Text(if (hpa) "гПа" else "мм рт. ст.", color = Color.White, fontSize = 12.sp)
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            Text("↓", color = if (snapshot.pressureTrend < 0) Color.White else Color(0x66FFFFFF), fontSize = 18.sp)
            Text("↑", color = if (snapshot.pressureTrend > 0) Color.White else Color(0x66FFFFFF), fontSize = 18.sp)
        }
    }
}

@Composable
private fun MapsRow(snapshot: WeatherSnapshot) {
    val context = LocalContext.current
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable {
                val uri = Uri.parse("geo:${snapshot.latitude},${snapshot.longitude}?q=${snapshot.latitude},${snapshot.longitude}(${Uri.encode(snapshot.city)})")
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (_: android.content.ActivityNotFoundException) {
                    android.widget.Toast.makeText(context, "Нет приложения с картами", android.widget.Toast.LENGTH_SHORT).show()
                }
            }
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Открыть в Картах", color = Color.White, fontSize = 16.sp, modifier = Modifier.weight(1f))
        Text("↗", color = Soft, fontSize = 18.sp)
    }
}

@Composable
private fun NightCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Night).padding(16.dp),
        content = content,
    )
}

@Composable
private fun DetailLabel(text: String) {
    Text(text.uppercase(Locale("ru")), color = Soft, fontSize = 12.sp, letterSpacing = 1.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun Metric(title: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = Color.White, fontSize = 16.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(value, color = Soft, fontSize = 16.sp, maxLines = 1)
    }
}

private fun rainText(mm: Double): String {
    if (mm <= 0.0 || mm >= 10.0) return "${mm.roundToInt()} мм"
    val tenths = (mm * 10).roundToInt()
    return if (tenths % 10 == 0) "${tenths / 10} мм" else "${tenths / 10},${tenths % 10} мм"
}

private fun compass(degrees: Int): String {
    val dirs = listOf("С", "ССВ", "СВ", "ВСВ", "В", "ВЮВ", "ЮВ", "ЮЮВ", "Ю", "ЮЮЗ", "ЮЗ", "ЗЮЗ", "З", "ЗСЗ", "СЗ", "ССЗ")
    return dirs[((((degrees % 360) + 360) % 360) / 22.5).roundToInt() % 16]
}

private fun clock(iso: String): String {
    val time = iso.substringAfter('T', "")
    return if (time.length >= 5) time.take(5) else "—"
}

private fun shortDate(iso: String): String {
    val date = runCatching { LocalDate.parse(iso) }.getOrNull() ?: return iso
    return date.format(DateTimeFormatter.ofPattern("d MMM", Locale("ru"))).replace(".", "")
}

private fun dayProgress(sunrise: String, sunset: String, snapshot: WeatherSnapshot): Float {
    val rise = minutes(sunrise) ?: return 0.15f
    val set = minutes(sunset) ?: return 0.5f
    val now = java.time.LocalTime.now(runCatching { java.time.ZoneId.of(snapshot.zoneId) }.getOrDefault(java.time.ZoneId.systemDefault())).let { it.hour * 60 + it.minute }
    if (set <= rise) return 0.5f
    return ((now - rise).toFloat() / (set - rise)).coerceIn(0f, 1f)
}

private fun minutes(iso: String): Int? {
    val time = iso.substringAfter('T', "")
    if (time.length < 5) return null
    val hour = time.take(2).toIntOrNull() ?: return null
    val minute = time.substring(2, 5).filter { it.isDigit() }.toIntOrNull() ?: return null
    return hour * 60 + minute
}

private fun uvTitle(value: Int) = when {
    value <= 2 -> "Низкий"
    value <= 5 -> "Средний"
    value <= 7 -> "Высокий"
    value <= 10 -> "Очень высокий"
    else -> "Экстремальный"
}

private fun uvNote(value: Int) = when {
    value <= 2 -> "Индекс низкий, защита почти не нужна."
    value <= 5 -> "В середине дня лучше не оставаться на солнце долго."
    else -> "Нужна защита от солнца."
}

private fun signedTemp(delta: Double, celsius: Boolean): String {
    val value = if (celsius) delta else delta * 9.0 / 5.0
    val rounded = value.roundToInt()
    return if (rounded > 0) "+$rounded°" else "$rounded°"
}

