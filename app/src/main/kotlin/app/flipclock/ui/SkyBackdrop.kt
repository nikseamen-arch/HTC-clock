package app.flipclock.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import app.flipclock.weather.WeatherSnapshot
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.abs
import kotlin.math.sin

internal enum class SkyKind { CLEAR, FEW, CLOUD, FOG, DRIZZLE, RAIN, SNOW, STORM }

internal enum class SkyPhase { DAY, DAWN, DUSK, NIGHT }

internal data class SkyScene(val kind: SkyKind, val phase: SkyPhase, val wind: Float)

internal fun skyScene(snapshot: WeatherSnapshot?): SkyScene {
    if (snapshot == null) return SkyScene(SkyKind.CLOUD, SkyPhase.NIGHT, 1f)
    val kind = when (snapshot.code) {
        0 -> if (snapshot.cloudCover >= 35) SkyKind.FEW else SkyKind.CLEAR
        1, 2 -> SkyKind.FEW
        3 -> SkyKind.CLOUD
        45, 48 -> SkyKind.FOG
        51, 53, 55, 56, 57 -> SkyKind.DRIZZLE
        61, 63, 65, 66, 67, 80, 81, 82 -> SkyKind.RAIN
        71, 73, 75, 77, 85, 86 -> SkyKind.SNOW
        95, 96, 99 -> SkyKind.STORM
        else -> SkyKind.CLOUD
    }
    return SkyScene(kind, skyPhase(snapshot), snapshot.windMs.toFloat().coerceIn(0f, 18f))
}

private fun skyPhase(snapshot: WeatherSnapshot): SkyPhase {
    val now = System.currentTimeMillis()
    val rise = clock(snapshot.sunrise, snapshot.zoneId)
    val set = clock(snapshot.sunset, snapshot.zoneId)
    if (rise != null && abs(now - rise) <= 40 * 60_000L) return SkyPhase.DAWN
    if (set != null && abs(now - set) <= 40 * 60_000L) return SkyPhase.DUSK
    return if (snapshot.isDay) SkyPhase.DAY else SkyPhase.NIGHT
}

private fun clock(text: String, zone: String): Long? {
    if (text.length < 16) return null
    return runCatching {
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.US).apply { if (zone.isNotBlank()) timeZone = java.util.TimeZone.getTimeZone(zone) }.parse(text.take(16))?.time
    }.getOrNull()
}

internal fun Modifier.skyHold(onHold: () -> Unit): Modifier = pointerInput(onHold) {
    while (true) {
        awaitPointerEventScope {
            val down = awaitFirstDown(pass = PointerEventPass.Initial, requireUnconsumed = false)
            val origin = down.position
            val start = down.uptimeMillis
            val slop = viewConfiguration.touchSlop
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) break
                val moved = (change.position - origin).getDistance() > slop
                if (moved) break
                if (change.uptimeMillis - start >= 500L) {
                    onHold()
                    break
                }
            }
        }
    }
}

@Composable
internal fun SkyBackdrop(scene: SkyScene, modifier: Modifier = Modifier) {
    val owner = LocalLifecycleOwner.current
    var running by remember { mutableStateOf(owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            running = event.targetState.isAtLeast(Lifecycle.State.RESUMED)
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    var clock by remember { mutableLongStateOf(0L) }
    val enabled = Effects.current
    LaunchedEffect(running, enabled) {
        if (!running || !enabled) return@LaunchedEffect
        while (isActive) {
            clock = android.os.SystemClock.uptimeMillis()
            delay(33)
        }
    }
    var shown by remember { mutableStateOf(scene) }
    var previous by remember { mutableStateOf(scene) }
    var blend by remember { mutableFloatStateOf(1f) }
    LaunchedEffect(scene, running, enabled) {
        if (scene == shown && blend >= 1f) return@LaunchedEffect
        previous = shown
        shown = scene
        if (!running || !enabled) {
            blend = 1f
            return@LaunchedEffect
        }
        val started = android.os.SystemClock.uptimeMillis()
        while (isActive) {
            val gone = android.os.SystemClock.uptimeMillis() - started
            blend = (gone / 3500f).coerceIn(0f, 1f)
            if (blend >= 1f) break
            delay(33)
        }
    }
    Canvas(modifier.fillMaxSize()) {
        if (blend < 1f) drawSky(previous, clock, 1f - blend)
        drawSky(shown, clock, blend)
    }
}

@Composable
internal fun SkyPicker(current: SkyScene, onPick: (SkyScene?) -> Unit) {
    Column(
        Modifier
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .background(Color(0xCC10141C), RoundedCornerShape(16.dp))
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SkyKind.entries.forEach { kind ->
                val on = current.kind == kind
                Text(
                    skyKindLabel(kind),
                    color = if (on) Color(0xFF10141C) else Color.White,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .background(if (on) Color.White else Color(0xFF2A3344), RoundedCornerShape(12.dp))
                        .clickable { onPick(current.copy(kind = kind)) }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SkyPhase.entries.forEach { phase ->
                val on = current.phase == phase
                Text(
                    skyPhaseLabel(phase),
                    color = if (on) Color(0xFF10141C) else Color.White,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .background(if (on) Color.White else Color(0xFF2A3344), RoundedCornerShape(12.dp))
                        .clickable { onPick(current.copy(phase = phase)) }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
            Text(
                "Город",
                color = Color.White,
                fontSize = 12.sp,
                modifier = Modifier
                    .background(Color(0xFF3D6B4F), RoundedCornerShape(12.dp))
                    .clickable { onPick(null) }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
    }
}

private fun skyKindLabel(kind: SkyKind): String = when (kind) {
    SkyKind.CLEAR -> "Ясно"
    SkyKind.FEW -> "Малооблачно"
    SkyKind.CLOUD -> "Облачно"
    SkyKind.FOG -> "Туман"
    SkyKind.DRIZZLE -> "Морось"
    SkyKind.RAIN -> "Дождь"
    SkyKind.SNOW -> "Снег"
    SkyKind.STORM -> "Гроза"
}

private fun skyPhaseLabel(phase: SkyPhase): String = when (phase) {
    SkyPhase.DAY -> "День"
    SkyPhase.DAWN -> "Рассвет"
    SkyPhase.DUSK -> "Закат"
    SkyPhase.NIGHT -> "Ночь"
}

private fun DrawScope.drawSky(scene: SkyScene, timeMs: Long, alpha: Float) {
    if (alpha <= 0.01f) return
    val sky = palette(scene)
    drawRect(Brush.verticalGradient(sky), alpha = alpha)
    if (scene.phase == SkyPhase.NIGHT || scene.phase == SkyPhase.DUSK) drawStars(timeMs, alpha)
    // The foreground weather icon represents the sun or moon.
    drawClouds(scene, timeMs, alpha)
    drawHills(scene, alpha)
    drawWater(scene, timeMs, alpha)
    when (scene.kind) {
        SkyKind.DRIZZLE -> drawRain(scene, timeMs, alpha, 28, 0.35f)
        SkyKind.RAIN -> drawRain(scene, timeMs, alpha, 70, 0.55f)
        SkyKind.STORM -> {
            drawRain(scene, timeMs, alpha, 90, 0.7f)
            drawBolt(timeMs, alpha)
        }
        SkyKind.SNOW -> drawSnow(scene, timeMs, alpha)
        SkyKind.FOG -> drawRect(Color.White.copy(alpha = 0.28f * alpha))
        else -> Unit
    }
    drawRect(
        Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.38f * alpha), Color.Transparent)),
        size = Size(size.width, size.height * 0.34f),
    )
}

private fun palette(scene: SkyScene): List<Color> {
    val storm = scene.kind == SkyKind.STORM || scene.kind == SkyKind.RAIN || scene.kind == SkyKind.CLOUD
    return when (scene.phase) {
        SkyPhase.DAY -> if (storm) {
            listOf(Color(0xFF5C6B78), Color(0xFF8B98A3), Color(0xFFC5CDD2))
        } else {
            listOf(Color(0xFF3C8ED9), Color(0xFF7EC4F0), Color(0xFFF3E2BC))
        }
        SkyPhase.DAWN -> listOf(Color(0xFF6A4C86), Color(0xFFE28A62), Color(0xFFF6D7A4))
        SkyPhase.DUSK -> listOf(Color(0xFF2A1848), Color(0xFFC45A3A), Color(0xFFF0B15A))
        SkyPhase.NIGHT -> if (storm) {
            listOf(Color(0xFF12161E), Color(0xFF1C2430), Color(0xFF2A3340))
        } else {
            listOf(Color(0xFF070B16), Color(0xFF15233F), Color(0xFF24385C))
        }
    }
}

private fun DrawScope.drawStars(timeMs: Long, alpha: Float) {
    val tw = 0.55f + 0.45f * sin(timeMs / 700f).absolute()
    repeat(28) { index ->
        val x = ((index * 97) % 1000) / 1000f * size.width
        val y = ((index * 53) % 520) / 1000f * size.height
        drawCircle(Color.White.copy(alpha = alpha * tw * 0.8f), radius = if (index % 7 == 0) 2.2f else 1.2f, center = Offset(x, y))
    }
}

private fun Float.absolute(): Float = if (this < 0f) -this else this

private fun DrawScope.drawOrb(scene: SkyScene, alpha: Float) {
    val night = scene.phase == SkyPhase.NIGHT
    val x = when (scene.phase) {
        SkyPhase.DAWN -> size.width * 0.22f
        SkyPhase.DUSK -> size.width * 0.78f
        else -> size.width * 0.72f
    }
    val y = when (scene.phase) {
        SkyPhase.DAY -> size.height * 0.16f
        SkyPhase.NIGHT -> size.height * 0.14f
        else -> size.height * 0.28f
    }
    val color = if (night) Color(0xFFF4F1E4) else Color(0xFFFFE08A)
    if (!night) drawCircle(color.copy(alpha = alpha * 0.28f), radius = 54f, center = Offset(x, y))
    drawCircle(color.copy(alpha = alpha), radius = if (night) 16f else 22f, center = Offset(x, y))
}

private fun DrawScope.drawClouds(scene: SkyScene, timeMs: Long, alpha: Float) {
    val count = when (scene.kind) {
        SkyKind.CLEAR -> 1
        SkyKind.FEW, SkyKind.DRIZZLE -> 3
        SkyKind.FOG -> 4
        else -> 6
    }
    val puff = if (scene.phase == SkyPhase.NIGHT || scene.kind == SkyKind.STORM) Color(0xFFD5D8DE) else Color.White
    val pace = 8f + scene.wind * 4f
    val travel = (timeMs / 1000f) * pace
    repeat(count) { index ->
        val depth = 0.45f + (index % 3) * 0.22f
        val base = ((index * 0.23f) + travel * depth / size.width) % 1.3f
        val x = (base - 0.15f) * size.width
        val y = size.height * (0.16f + (index % 4) * 0.07f)
        val scale = 0.7f + depth
        val cloudAlpha = alpha * (if (scene.kind == SkyKind.CLEAR) 0.55f else 0.9f)
        blob(Offset(x, y), 54f * scale, 22f * scale, puff.copy(alpha = cloudAlpha))
        blob(Offset(x + 28f * scale, y - 10f * scale), 36f * scale, 18f * scale, puff.copy(alpha = cloudAlpha))
        blob(Offset(x + 52f * scale, y + 2f), 30f * scale, 14f * scale, puff.copy(alpha = cloudAlpha))
    }
}

private fun DrawScope.blob(center: Offset, rx: Float, ry: Float, color: Color) {
    drawOval(color, topLeft = Offset(center.x - rx, center.y - ry), size = Size(rx * 2f, ry * 2f))
}

private fun DrawScope.drawHills(scene: SkyScene, alpha: Float) {
    val far = if (scene.phase == SkyPhase.NIGHT) Color(0xFF1A2740) else Color(0xFF6E8EA4)
    val near = if (scene.phase == SkyPhase.NIGHT) Color(0xFF101826) else Color(0xFF3E5C48)
    hill(0.62f, far.copy(alpha = alpha * 0.85f), 0.08f)
    hill(0.72f, near.copy(alpha = alpha), 0.12f)
}

private fun DrawScope.hill(baseline: Float, color: Color, lift: Float) {
    val path = Path()
    val y = size.height * baseline
    path.moveTo(0f, size.height)
    path.lineTo(0f, y)
    path.quadraticBezierTo(size.width * 0.28f, y - size.height * lift, size.width * 0.55f, y + size.height * 0.02f)
    path.quadraticBezierTo(size.width * 0.82f, y + size.height * lift * 0.4f, size.width, y - size.height * 0.03f)
    path.lineTo(size.width, size.height)
    path.close()
    drawPath(path, color)
}

private fun DrawScope.drawWater(scene: SkyScene, timeMs: Long, alpha: Float) {
    val top = size.height * 0.8f
    val water = if (scene.phase == SkyPhase.NIGHT) Color(0xFF0E1A2C) else Color(0xFF2E6C86)
    drawRect(water.copy(alpha = alpha * 0.92f), topLeft = Offset(0f, top), size = Size(size.width, size.height - top))
    val shine = (sin(timeMs / 900f) * 0.5f + 0.5f)
    drawOval(
        Color.White.copy(alpha = alpha * 0.16f * shine),
        topLeft = Offset(size.width * 0.58f, top + 8f),
        size = Size(size.width * 0.18f, 10f),
    )
}

private fun DrawScope.drawRain(scene: SkyScene, timeMs: Long, alpha: Float, count: Int, strength: Float) {
    val slant = scene.wind * 1.6f
    val drop = 18f + scene.wind
    val cycle = 420f
    val shift = (timeMs % cycle.toLong()) / cycle * size.height
    repeat(count) { index ->
        val x = ((index * 67) % 1000) / 1000f * size.width
        val y = (((index * 41) % 1000) / 1000f * size.height + shift) % size.height
        drawLine(
            Color(0xFFD7E7F5).copy(alpha = alpha * strength),
            Offset(x, y),
            Offset(x + slant, y + drop),
            strokeWidth = if (scene.kind == SkyKind.DRIZZLE) 1.1f else 1.7f,
        )
    }
}

private fun DrawScope.drawSnow(scene: SkyScene, timeMs: Long, alpha: Float) {
    val shift = (timeMs % 5000L) / 5000f * size.height
    val drift = sin(timeMs / 800f) * (6f + scene.wind)
    repeat(36) { index ->
        val x = ((index * 83) % 1000) / 1000f * size.width + drift
        val y = (((index * 47) % 1000) / 1000f * size.height + shift * (0.4f + (index % 3) * 0.2f)) % size.height
        drawCircle(Color.White.copy(alpha = alpha * 0.85f), radius = 1.4f + (index % 3), center = Offset(x, y))
    }
}

private fun DrawScope.drawBolt(timeMs: Long, alpha: Float) {
    val slot = (timeMs / 280L) % 18L
    if (slot != 0L && slot != 1L) return
    val x = size.width * 0.62f
    val ink = Color.White.copy(alpha = alpha * 0.9f)
    val a = Offset(x, size.height * 0.12f)
    val b = Offset(x - 16f, size.height * 0.28f)
    val c = Offset(x + 8f, size.height * 0.3f)
    val d = Offset(x - 20f, size.height * 0.5f)
    drawLine(ink, a, b, strokeWidth = 2.4f)
    drawLine(ink, b, c, strokeWidth = 2.4f)
    drawLine(ink, c, d, strokeWidth = 2.4f)
}
