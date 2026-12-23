package app.flipclock.ui

import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.input.pointer.pointerInput
import android.graphics.BitmapFactory
import android.util.Log
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sin

private data class RadarFrame(
    val time: Long,
    val path: String,
    val host: String,
    val forecast: Boolean,
)

private data class Fetched(val bitmap: ImageBitmap?, val error: String?)

private val http: OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(6, TimeUnit.SECONDS)
    .readTimeout(6, TimeUnit.SECONDS)
    .followRedirects(true)
    .build()

private const val TAG = "PrecipMap"
private const val USER_AGENT = "FlipClock/3.70 (Android weather map)"

private class SavedMap {
    var frames: List<RadarFrame> = emptyList()
    var token: Int = -1
    val tiles = LinkedHashMap<String, ImageBitmap>()
}

private val savedMaps = LinkedHashMap<String, SavedMap>()

private fun savedMap(key: String): SavedMap {
    savedMaps.remove(key)?.let { kept ->
        savedMaps[key] = kept
        return kept
    }
    while (savedMaps.size >= 3) {
        val eldest = savedMaps.keys.firstOrNull() ?: break
        savedMaps.remove(eldest)
    }
    return SavedMap().also { savedMaps[key] = it }
}

@Composable
fun PrecipMap(
    latitude: Double,
    longitude: Double,
    modifier: Modifier = Modifier,
    city: String = "",
    precipMm: Double = Double.NaN,
    windMs: Double = 0.0,
    windDeg: Int = -1,
    pressureHpa: Double = 0.0,
    reloadEpoch: Int = 0,
    zone: String = "",
    expanded: Boolean = true,
) {
    val placeKey = "%d:%d".format((latitude * 100).roundToInt(), (longitude * 100).roundToInt())
    var zoom by remember(placeKey) { mutableIntStateOf(6) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val mode = "radar"
    var lat by remember(placeKey) { mutableStateOf(latitude) }
    var lon by remember(placeKey) { mutableStateOf(longitude) }
    var fetching by remember { mutableStateOf(true) }
    var playing by remember(placeKey) { mutableStateOf(false) }
    var cursor by remember(placeKey) {
        mutableIntStateOf(((savedMaps[placeKey]?.frames?.size ?: 1) - 1).coerceAtLeast(0))
    }
    var frames by remember(placeKey) { mutableStateOf(savedMaps[placeKey]?.frames ?: emptyList()) }
    var status by remember(placeKey) {
        mutableStateOf(if (savedMaps[placeKey]?.tiles?.isNotEmpty() == true) "" else "Загрузка карты…")
    }
    val tiles = remember(placeKey) {
        mutableStateMapOf<String, ImageBitmap>().apply {
            savedMaps[placeKey]?.tiles?.let { putAll(it) }
        }
    }
    val gate = remember { Semaphore(6) }
    val frame = shownFrame(frames, mode, cursor)
    val showRadar = frame != null

    LaunchedEffect(placeKey, reloadEpoch) {
        val saved = savedMap(placeKey)
        if (saved.token != -1 && saved.token != reloadEpoch) {
            saved.frames = emptyList()
            saved.tiles.clear()
            tiles.clear()
            frames = emptyList()
            status = "Загрузка карты…"
        }
        saved.token = reloadEpoch
        if (saved.frames.isEmpty() || System.currentTimeMillis()/1000 - saved.frames.last().time > 900) {
            val loaded = loadRadarFrames()
            saved.frames = loaded
            frames = loaded
            cursor = (loaded.size - 1).coerceAtLeast(0)
        } else if (frames.isEmpty()) {
            frames = saved.frames
            cursor = (frames.size - 1).coerceAtLeast(0)
        }
    }
    LaunchedEffect(playing, frames, mode) {
        val shown = framesFor(frames, mode)
        if (!playing || shown.isEmpty()) return@LaunchedEffect
        while (true) {
            delay(850)
            if (fetching) continue
            cursor = (cursor + 1) % shown.size
        }
    }
    LaunchedEffect(zoom, lat, lon, size, frame?.path, showRadar) {
        fetching = true
        delay(150)
        if (size.width < 8 || size.height < 8) {
            Log.i(TAG, "wait size=${size.width}x${size.height}")
            return@LaunchedEffect
        }
        val needed = visibleTiles(lat, lon, zoom, size.width, size.height, pad = 0).distinct()
        Log.i(TAG, "fetch z=$zoom tiles=${needed.size} radar=$showRadar ${frame?.path}")
        val errors = ArrayList<String>()
        val jobs = coroutineScope {
            needed.flatMap { (x, y) ->
                listOf(
                    async {
                        val osmKey = "o/$zoom/$x/$y"
                        if (tiles[osmKey] == null) {
                            val image = gate.withPermit { fetchBasemap(zoom, x, y) }
                            if (image.bitmap != null) {
                                tiles[osmKey] = image.bitmap
                                savedMap(placeKey).tiles[osmKey] = image.bitmap
                            } else image.error?.let { synchronized(errors) { errors += it } }
                        }
                    },
                    async {
                        val current = frame
                        if (showRadar && current != null) {
                            val radarKey = "r/${current.path}/$zoom/$x/$y"
                            if (tiles[radarKey] == null) {
                                val url = "${current.host}${current.path}/256/$zoom/$x/$y/2/1_1.png"
                                val image = gate.withPermit { fetchTile(url) }
                                if (image.bitmap != null) {
                                    tiles[radarKey] = image.bitmap
                                    savedMap(placeKey).tiles[radarKey] = image.bitmap
                                }
                            }
                        }
                    },
                )
            }
        }
        jobs.awaitAll()
        fetching = false
        val memo = savedMap(placeKey).tiles
        while (memo.size > 144) {
            val old = memo.keys.first()
            memo.remove(old)
            tiles.remove(old)
        }
        val osm = tiles.keys.count { it.startsWith("o/") }
        Log.i(TAG, "done osm=$osm errors=${errors.size}")
        status = when {
            frame == null -> "Нет кадров радара"
            needed.any { (x,y) -> tiles["r/${frame.path}/$zoom/$x/$y"] == null } -> "Слой загружен не полностью"
            osm > 0 -> ""
            errors.isNotEmpty() -> errors.first()
            else -> "Нет сети. Карта не загрузилась."
        }
    }

    val tileRevision = tiles.size
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Box(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF16324F))
            .onSizeChanged { size = it }
            .pointerInput(expanded, placeKey) {
                if (expanded) {
                    var scale = 1f
                    detectTransformGestures { _, pan, ratio, _ ->
                        scale *= ratio
                        if (scale > 1.35f || scale < .74f) {
                            zoom = (zoom + if (scale > 1f) 1 else -1).coerceIn(3,7)
                            scale = 1f
                        }
                        val span = (1 shl zoom).toDouble()
                        lon = ((lon - pan.x * 360.0 / (640 * span) + 540) % 360) - 180
                        val y = (latToY(lat, zoom) - pan.y / 640.0).coerceIn(0.0,span)
                        lat = Math.toDegrees(kotlin.math.atan(kotlin.math.sinh(Math.PI * (1 - 2*y/span))))
                    }
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize().clipToBounds()) {
            if (tileRevision >= 0) {
                drawTiles(tiles, lat, lon, zoom, size, "o")
                val radar = frame
                if (showRadar && radar != null) {
                    drawTiles(tiles, lat, lon, zoom, size, "r/${radar.path}", alpha = 0.78f)
                }
            }
            if (size.width > 0 && size.height > 0) {
                val center = Offset(size.width / 2f + ((lonToX(longitude,zoom)-lonToX(lon,zoom))*640).toFloat(),
                    size.height / 2f + ((latToY(latitude,zoom)-latToY(lat,zoom))*640).toFloat())
                drawCircle(Color.White, radius = 14f, center = center, style = Stroke(width = 4f))
                drawCircle(Color(0xFF14200A), radius = 8f, center = center)
                drawCircle(Color(0xFF9CCC3C), radius = 5f, center = center)
                if (windDeg >= 0) drawWindArrow(center, windDeg)
            }
        }
        if (expanded) Column(Modifier.align(Alignment.TopEnd).padding(top = 8.dp, end = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            MapButton("+") { if (zoom < 7) zoom += 1 }
            MapButton("−") { if (zoom > 3) zoom -= 1 }
            MapButton("⌖") { zoom = 6; lat = latitude; lon = longitude }
        }
        if (status.isNotEmpty()) {
            Text(
                status,
                color = Color.White,
                fontSize = 13.sp,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 8.dp, top = 6.dp, end = 56.dp)
                    .background(Color(0xE012182A), RoundedCornerShape(10.dp))
                    .padding(8.dp),
            )
        }
    }
        Column(Modifier.fillMaxWidth().background(Field, RoundedCornerShape(16.dp)).padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.material3.IconButton(
                    onClick = { playing = !playing }, enabled = frames.size > 1,
                    modifier = Modifier.size(44.dp).background(if (frames.size > 1) Accent else Card, RoundedCornerShape(14.dp))
                ) { Text(if (playing) "Ⅱ" else "▶", color = if (frames.size > 1) Ink else Muted, fontSize = 17.sp) }
                Text(
                    frameLabel(frame, cursor, framesFor(frames, mode).size, mode, zone),
                    color = Color.White,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            if (expanded && frames.size > 1) androidx.compose.material3.Slider(
                value = cursor.coerceIn(0,frames.lastIndex).toFloat(),
                onValueChange = { playing = false; cursor = it.roundToInt() },
                valueRange = 0f..frames.lastIndex.toFloat(), steps = frames.size - 2
            )
            Text(
                "© Esri, OpenStreetMap · радар RainViewer",
                color = Color(0xFF8E95A3),
                fontSize = 11.sp,
            )
        }
    }
}

@Composable
private fun ModeButton(text: String, on: Boolean, click: () -> Unit) {
    Text(
        text,
        color = if (on) Color(0xFF14200A) else Color.White,
        fontSize = 12.sp,
        modifier = Modifier
            .background(if (on) Color(0xFF9CCC3C) else Color(0xE012182A), RoundedCornerShape(10.dp))
            .clickable(onClick = click)
            .padding(horizontal = 8.dp, vertical = 6.dp),
    )
}

@Composable
private fun MapButton(text: String, click: () -> Unit) {
    Box(
        Modifier
            .size(36.dp)
            .background(Color(0xE012182A), RoundedCornerShape(10.dp))
            .clickable(onClick = click),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = Color.White, fontSize = 18.sp)
    }
}

private fun DrawScope.drawWindFlow(fromDeg: Int, speedMs: Double, timeMs: Long, view: IntSize) {
    val blow = (fromDeg + 180) % 360
    val rad = Math.toRadians(blow.toDouble())
    val dx = sin(rad).toFloat()
    val dy = -cos(rad).toFloat()
    val px = -dy
    val py = dx
    val pace = 18f + speedMs.toFloat().coerceIn(0f, 16f) * 7f
    val travel = timeMs / 1000f * pace
    val span = hypot(view.width.toFloat(), view.height.toFloat()) + 120f
    val origin = Offset(view.width / 2f, view.height / 2f)
    val ink = Color.White.copy(alpha = 0.62f)
    repeat(20) { index ->
        val lane = ((index * 97) % 1000) / 1000f
        val start = ((index * 53) % 1000) / 1000f
        val across = (lane - 0.5f) * span
        val along = ((start * span + travel) % span) - span / 2f
        val head = origin + Offset(dx * along + px * across, dy * along + py * across)
        val tail = head - Offset(dx * 26f, dy * 26f)
        drawLine(ink, tail, head, strokeWidth = 2.4f, cap = StrokeCap.Round)
    }
}

private fun DrawScope.drawWindArrow(center: Offset, fromDeg: Int) {
    val blow = (fromDeg + 180) % 360
    val rad = Math.toRadians(blow.toDouble())
    val dx = sin(rad).toFloat()
    val dy = -cos(rad).toFloat()
    val start = center + Offset(dx * 16f, dy * 16f)
    val tip = center + Offset(dx * 58f, dy * 58f)
    val back = Offset(dx * 16f, dy * 16f)
    val side = Offset(-dy * 9f, dx * 9f)
    fun shaft(color: Color, width: Float) {
        drawLine(color, start, tip, width, cap = StrokeCap.Round)
        drawLine(color, tip, tip - back + side, width, cap = StrokeCap.Round)
        drawLine(color, tip, tip - back - side, width, cap = StrokeCap.Round)
    }
    shaft(Color(0xFF14200A), 7f)
    shaft(Color.White, 3.4f)
}

private fun DrawScope.drawTiles(
    tiles: Map<String, ImageBitmap>,
    lat: Double,
    lon: Double,
    zoom: Int,
    view: IntSize,
    prefix: String,
    alpha: Float = 1f,
) {
    if (view.width == 0 || view.height == 0) return
    val span = 1 shl zoom
    val fx = lonToX(lon, zoom)
    val fy = latToY(lat, zoom)
    val left = fx * 640f - view.width / 2f
    val top = fy * 640f - view.height / 2f
    val x0 = floor(left / 640f).toInt() - 1
    val y0 = floor(top / 640f).toInt() - 1
    val x1 = floor((left + view.width) / 640f).toInt() + 1
    val y1 = floor((top + view.height) / 640f).toInt() + 1
    for (x in x0..x1) {
        val wrapped = Math.floorMod(x, span)
        for (y in y0..y1) {
            if (y !in 0 until span) continue
            val image = tiles["$prefix/$zoom/$wrapped/$y"] ?: continue
            val dx = (x * 640f - left).toInt()
            val dy = (y * 640f - top).toInt()
            drawImage(image, dstOffset = IntOffset(dx, dy), dstSize = IntSize(640, 640), alpha = alpha)
        }
    }
}

private fun visibleTiles(lat: Double, lon: Double, zoom: Int, width: Int, height: Int, pad: Int): List<Pair<Int, Int>> {
    val span = 1 shl zoom
    val fx = lonToX(lon, zoom)
    val fy = latToY(lat, zoom)
    val left = fx * 640.0 - width / 2.0
    val top = fy * 640.0 - height / 2.0
    val x0 = floor(left / 640.0).toInt() - pad
    val y0 = floor(top / 640.0).toInt() - pad
    val x1 = floor((left + width) / 640.0).toInt() + pad
    val y1 = floor((top + height) / 640.0).toInt() + pad
    val out = ArrayList<Pair<Int, Int>>()
    for (x in x0..x1) {
        val wrapped = Math.floorMod(x, span)
        for (y in y0..y1) {
            if (y in 0 until span) out += wrapped to y
        }
    }
    return out
}

private fun precipLabel(mm: Double): String {
    if (mm.isNaN()) return "осадки неизвестны"
    if (mm < 0.05) return "осадков нет, 0 мм"
    val text = if (mm < 10) ((mm * 10).roundToInt() / 10.0).toString() else mm.roundToInt().toString()
    return "$text мм"
}

private fun lonToX(lon: Double, zoom: Int): Double = (lon + 180.0) / 360.0 * (1 shl zoom)

private fun latToY(lat: Double, zoom: Int): Double {
    val clamped = lat.coerceIn(-85.05112878, 85.05112878)
    val s = sin(clamped * PI / 180.0)
    return (1.0 - ln((1.0 + s) / (1.0 - s)) / (2.0 * PI)) / 2.0 * (1 shl zoom)
}

private fun frameLabel(frame: RadarFrame?, index: Int, count: Int, mode: String, zone: String): String {
    if (frame == null || count == 0) return if (mode == "forecast") "Нет прогноза" else "Нет кадров"
    val now = System.currentTimeMillis() / 1000
    val delta = frame.time - now
    val mark = when {
        frame.forecast && delta > 60 -> "+${(delta / 60).coerceAtLeast(1)} мин"
        kotlin.math.abs(now - frame.time) < 12 * 60 -> "Сейчас"
        else -> "−${((now - frame.time) / 60).coerceAtLeast(1)} мин"
    }
    val clock = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).apply { if (zone.isNotBlank()) timeZone = java.util.TimeZone.getTimeZone(zone) }.format(java.util.Date(frame.time * 1000))
    return "$mark · $clock  ${index + 1}/$count"
}

private fun framesFor(frames: List<RadarFrame>, mode: String): List<RadarFrame> {
    val picked = when (mode) {
        "forecast" -> frames.filter { it.forecast }
        "radar" -> frames.filter { !it.forecast }
        else -> frames
    }
    return picked
}

private fun shownFrame(frames: List<RadarFrame>, mode: String, cursor: Int): RadarFrame? {
    val shown = framesFor(frames, mode)
    if (shown.isEmpty()) return null
    return shown[cursor.coerceIn(0, shown.lastIndex)]
}

private suspend fun loadRadarFrames(): List<RadarFrame> = withContext(Dispatchers.IO) {
    val fetched = fetchBytes("https://api.rainviewer.com/public/weather-maps.json")
    val text = fetched.bytes?.decodeToString()
    if (text == null) {
        Log.w(TAG, "radar json ${fetched.error}")
        return@withContext emptyList()
    }
    runCatching {
        val root = JSONObject(text)
        val host = root.optString("host")
        val radar = root.optJSONObject("radar")
        val now = System.currentTimeMillis() / 1000
        buildList {
            val past = radar?.optJSONArray("past")
            if (past != null) {
                for (i in 0 until past.length()) {
                    val item = past.optJSONObject(i) ?: continue
                    val time = item.optLong("time")
                    if (now - time <= 2 * 3600) add(RadarFrame(time, item.optString("path"), host, false))
                }
            }
        }
    }.getOrElse {
        Log.w(TAG, "radar parse ${it.message}")
        emptyList()
    }
}

private suspend fun fetchBasemap(zoom: Int, x: Int, y: Int): Fetched {
    val esri = fetchTile(
        "https://server.arcgisonline.com/ArcGIS/rest/services/Canvas/World_Dark_Gray_Base/MapServer/tile/$zoom/$y/$x",
    )
    if (esri.bitmap != null) return esri
    val mirror = "abc"[(x + y).mod(3)]
    val osm = fetchTile("https://$mirror.tile.openstreetmap.fr/osmfr/$zoom/$x/$y.png")
    return if (osm.bitmap != null) osm else esri
}

private val permit = kotlinx.coroutines.sync.Mutex()
private var nextTile = 0L
private suspend fun fetchTile(url: String): Fetched = withContext(Dispatchers.IO) {
    if ("rainviewer" in url) {
        permit.lock()
        try {
            delay((nextTile - android.os.SystemClock.elapsedRealtime()).coerceAtLeast(0))
            nextTile = android.os.SystemClock.elapsedRealtime() + 660
        } finally { permit.unlock() }
    }
    val raw = fetchBytes(url)
    val bytes = raw.bytes ?: return@withContext Fetched(null, raw.error)
    val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    if (bitmap == null) Fetched(null, "не картинка") else Fetched(bitmap.asImageBitmap(), null)
}

private data class RawBody(val bytes: ByteArray?, val error: String?)

private fun fetchBytes(url: String): RawBody {
    if (!app.flipclock.weather.isOnline(app.flipclock.FlipApp.instance)) return RawBody(null, "Проверьте сеть и режим Wi-Fi")
    return try {
        val request = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
        http.newCall(request).execute().use { response ->
            val body = response.body?.bytes()
            if (!response.isSuccessful || body == null || body.isEmpty()) {
                Log.w(TAG, "HTTP ${response.code} $url")
                RawBody(null, "HTTP ${response.code}")
            } else {
                RawBody(body, null)
            }
        }
    } catch (error: Exception) {
        Log.w(TAG, "fail $url ${error.javaClass.simpleName} ${error.message}")
        RawBody(null, error.javaClass.simpleName + (error.message?.let { ": $it" } ?: ""))
    }
}
