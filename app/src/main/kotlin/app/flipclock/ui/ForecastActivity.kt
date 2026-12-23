package app.flipclock.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import app.flipclock.R
import app.flipclock.data.CityStore
import app.flipclock.data.WidgetPrefs
import app.flipclock.location.LocationHelper
import app.flipclock.weather.DayPoint
import app.flipclock.weather.HourPoint
import app.flipclock.weather.Place
import app.flipclock.weather.WeatherCode
import app.flipclock.weather.WeatherRepository
import app.flipclock.weather.WeatherSnapshot
import app.flipclock.weather.formatTemp
import app.flipclock.weather.isOnline
import app.flipclock.weather.upToDate
import app.flipclock.weather.WeatherScheduler
import app.flipclock.widget.WidgetUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

class ForecastActivity : ComponentActivity() {
    private fun closeForecast() {
        if (!isFinishing) finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    closeForecast()
                }
            },
        )
        setContent {
            FlipTheme {
                val prefs = displaySettings()
                var effects by remember { mutableStateOf(prefs.getBoolean("effects", true)) }
                var saving by remember { mutableStateOf(getSystemService(android.os.PowerManager::class.java).isPowerSaveMode) }
                DisposableEffect(Unit) {
                    val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { p, key ->
                        if (key == "effects") effects = p.getBoolean("effects", true)
                    }
                    val receiver = object : android.content.BroadcastReceiver() {
                        override fun onReceive(c: android.content.Context, i: Intent) {
                            saving = getSystemService(android.os.PowerManager::class.java).isPowerSaveMode
                        }
                    }
                    prefs.registerOnSharedPreferenceChangeListener(listener)
                    registerReceiver(receiver, android.content.IntentFilter(android.os.PowerManager.ACTION_POWER_SAVE_MODE_CHANGED))
                    onDispose { unregisterReceiver(receiver); prefs.unregisterOnSharedPreferenceChangeListener(listener) }
                }
                androidx.compose.runtime.CompositionLocalProvider(Effects provides (effects && !saving), ToggleEffects provides {
                    if (saving) android.widget.Toast.makeText(this, "Включено энергосбережение", android.widget.Toast.LENGTH_SHORT).show()
                    else { effects = !effects; prefs.edit().putBoolean("effects", effects).apply() }
                }) { ForecastScreen(onClose = ::closeForecast) }
            }
        }
    }
}

@Composable
private fun ForecastScreen(onClose: () -> Unit) {
    val context = LocalContext.current
    val store = remember { CityStore(context) }
    val prefs = remember { WidgetPrefs(context) }
    var pages by remember { mutableStateOf<List<ForecastTarget>>(emptyList()) }
    var widgetId by remember { mutableStateOf(CityStore.HERE) }
    var ready by remember { mutableStateOf(false) }
    var start by remember { mutableIntStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val pagerState = rememberPagerState(initialPage = 0) { pages.size.coerceAtLeast(1) }
    var liveScene by remember { mutableStateOf(SkyScene(SkyKind.CLOUD, SkyPhase.DAY, 2f)) }
    var preview by remember { mutableStateOf<SkyScene?>(null) }
    var picker by remember { mutableStateOf(false) }
    val scene = preview ?: liveScene
    suspend fun readPages(): Pair<String, List<ForecastTarget>> {
        val book = withContext(Dispatchers.IO) { store.load() }
        val here = if (book.widgetCityId == CityStore.HERE) prefs.place() ?: prefs.herePlace() else prefs.herePlace()
        val list = listOf(ForecastTarget(CityStore.HERE, here)) + book.cities.map { ForecastTarget(it.id, it.toPlace()) }
        return book.widgetCityId to list
    }
    LaunchedEffect(Unit) {
        val (id, list) = readPages()
        widgetId = id
        pages = list
        start = list.indexOfFirst { it.id == id }.coerceAtLeast(0)
        ready = true
        pagerState.scrollToPage(start)
    }
    DisposableEffect(lifecycleOwner) {
        var first = true
        val observer = LifecycleEventObserver { _, event ->
            if (event != Lifecycle.Event.ON_RESUME) return@LifecycleEventObserver
            if (first) {
                first = false
                return@LifecycleEventObserver
            }
            scope.launch {
                val (id, list) = readPages()
                widgetId = id
                val current = pages.getOrNull(pagerState.currentPage)?.id
                pages = list
                if (current == null || list.none { it.id == current }) {
                    val index = list.indexOfFirst { it.id == id }.coerceAtLeast(0)
                    pagerState.scrollToPage(index)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    if (!ready || pages.isEmpty()) {
        Box(Modifier.fillMaxSize().background(Ink), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = Accent)
        }
        return
    }
    Box(Modifier.fillMaxSize().skyHold {
        picker = !picker
        if (!picker) preview = null
    }) {
        SkyBackdrop(scene, Modifier.fillMaxSize())
        Scaffold(containerColor = Color.Transparent, contentWindowInsets = WindowInsets.safeDrawing) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            HorizontalPager(state = pagerState, modifier = Modifier.weight(1f)) { index ->
                val page = pages[index]
                CityForecastPage(
                    onClose = onClose,
                    page = page,
                    publishWidget = page.id == widgetId,
                    active = index == pagerState.currentPage,
                    onScene = { liveScene = it },
                )
            }
            if (picker) {
                SkyPicker(scene) { picked ->
                    preview = picked
                    if (picked == null) picker = false
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.Center,
            ) {
                pages.forEachIndexed { index, _ ->
                    val on = index == pagerState.currentPage
                    Box(
                        Modifier
                            .padding(horizontal = 3.dp)
                            .size(if (on) 8.dp else 6.dp)
                            .clip(CircleShape)
                            .background(if (on) Accent else Muted),
                    )
                }
            }
        }
        }
    }
}

private data class ForecastTarget(val id: String, val place: Place?)

@Composable
private fun CityForecastPage(
    onClose: () -> Unit,
    page: ForecastTarget,
    publishWidget: Boolean,
    active: Boolean,
    onScene: (SkyScene) -> Unit,
) {
    val context = LocalContext.current
    val repository = remember { WeatherRepository(context) }
    var place by remember(page.id) { mutableStateOf(page.place) }
    var snapshot by remember(page.id) { mutableStateOf(repository.cached(page.id)) }
    var message by remember(page.id) { mutableStateOf(initialMessage(context, snapshot)) }
    var failed by remember(page.id) { mutableStateOf(snapshot == null && !isOnline(context)) }
    var loading by remember(page.id) { mutableStateOf(false) }
    var refreshing by remember(page.id) { mutableStateOf(false) }
    var mapEpoch by remember(page.id) { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val celsius = repository.prefs.celsius

    fun reload(force: Boolean) {
        val target = place
        if (target == null) {
            message = if (page.id == CityStore.HERE) {
                if (LocationHelper.hasPermission(context)) {
                    "Не удалось получить координаты."
                } else {
                    "Разрешите геолокацию, чтобы видеть своё место."
                }
            } else {
                "Город недоступен."
            }
            failed = true
            refreshing = false
            return
        }
        if (!isOnline(context)) {
            message = if (repository.prefs.wifiOnly) "Ожидание Wi-Fi" else if (snapshot == null) "Нет сохранённой погоды." else "Нет сети · сохранённые данные"
            failed = snapshot == null
            refreshing = false
            WeatherScheduler.refreshWhenOnline(context)
            return
        }
        if (force) refreshing = true
        loading = snapshot == null || force
        failed = false
        scope.launch {
            try {
                snapshot = withContext(Dispatchers.IO) {
                    repository.refreshCity(target, page.id, force, publishWidget && repository.prefs.widgetCityId == page.id)
                }
                message = ""
                if (publishWidget) WidgetUpdater.updateAll(context)
            } catch (_: Exception) {
                if (snapshot != null && !isOnline(context)) {
                    failed = false
                    message = ""
                    WeatherScheduler.refreshWhenOnline(context)
                } else {
                    failed = snapshot == null
                    message = if (snapshot != null) "Не удалось обновить прогноз." else "Не удалось загрузить прогноз."
                }
            } finally {
                loading = false
                refreshing = false
                if (force) mapEpoch += 1
            }
        }
    }

    LaunchedEffect(page.id) {
        if (place == null && page.id == CityStore.HERE && LocationHelper.hasPermission(context)) {
            val location = LocationHelper.await(context)
            if (location != null) {
                // Без сети адрес не определить: раньше исключение закрывало приложение.
                val resolved = withContext(Dispatchers.IO) {
                    runCatching { repository.reverse(location.latitude, location.longitude) }.getOrNull()
                }
                if (resolved != null) {
                    repository.prefs.saveHere(resolved)
                    if (repository.prefs.widgetCityId == CityStore.HERE) {
                        repository.prefs.savePlace(resolved)
                        repository.prefs.followLocation = true
                    }
                    place = resolved
                }
            }
        }
        reload(force = false)
    }
    var minute by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(60_000)
            minute += 1
        }
    }
    val shown = remember(snapshot, minute) { snapshot?.upToDate() }
    LaunchedEffect(shown, active) {
        if (active) onScene(skyScene(shown))
    }

    Column(Modifier.fillMaxSize()) {
    val toggle = ToggleEffects.current
    Row(Modifier.fillMaxWidth().background(Ink.copy(alpha = .94f)).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        androidx.compose.material3.IconButton(onClick = onClose, modifier = Modifier.size(48.dp).background(Card, CircleShape)) {
            Text("×", fontSize = 25.sp, color = Digit, modifier = Modifier.semantics { contentDescription = "Закрыть прогноз" })
        }
        Text(place?.name ?: if (page.id == CityStore.HERE) "Моё место" else "Прогноз",
            Modifier.weight(1f), color = Digit, fontSize = 20.sp, fontWeight = FontWeight.SemiBold,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        androidx.compose.material3.TextButton(onClick = toggle) {
            Text(if (Effects.current) "Ⅱ Эффекты" else "▷ Эффекты", color = Accent, fontSize = 13.sp)
        }
    }
    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = { reload(force = true) },
        modifier = Modifier.fillMaxSize(),
    ) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Header(
            snapshot = shown,
            loading = loading,
            celsius = celsius,
            onRefresh = { reload(force = true) },
        )
        if (message.isNotEmpty()) {
            Text(message, color = Accent, style = MaterialTheme.typography.bodyMedium)
        }
        if (failed) {
            Text(
                "Повторить",
                color = Accent,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable(enabled = !loading) { reload(force = true) },
            )
        }
        val current = shown
        if (current != null) {
            val wide = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 680
            val summary: @Composable () -> Unit = {
                if (current.hours.isNotEmpty()) HourCard(current.hours, celsius)
                if (active) RadarCard(current, mapEpoch)
                if (current.days.isNotEmpty()) WeekCard(current.days.take(10), current.days.first().date, celsius)
            }
            if (wide) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) { summary() }
                    Column(Modifier.weight(1f)) { WeatherDetails(current, celsius) }
                }
            } else {
                summary()
                WeatherDetails(current, celsius)
            }
        } else if (!loading) {
            Text("Погоды пока нет.", color = Digit, fontSize = 18.sp)
        }
        Text(
            "Данные: Open-Meteo · RainViewer · OpenStreetMap",
            color = Muted,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
    }
    }
    }
}

@Composable
private fun Header(
    snapshot: WeatherSnapshot?,
    loading: Boolean,
    celsius: Boolean,
    onRefresh: () -> Unit,
) {
    val label = snapshot?.let { WeatherCode.label(it.code) } ?: "Нет данных"
    val temp = snapshot?.let { formatTemp(it.tempC, celsius) } ?: "—"
    val today = snapshot?.days?.firstOrNull()
    val high = today?.let { formatTemp(it.maxC, celsius) } ?: "—"
    val low = today?.let { formatTemp(it.minC, celsius) } ?: "—"
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
        .background(Brush.horizontalGradient(listOf(Color(0xEF121B29), Color(0x99172538))))
        .padding(horizontal = 14.dp, vertical = 8.dp)) {
        Text(if (loading) "Обновление…" else "↻  " + updatedText(snapshot?.updatedAtEpochMs), color = Color(0xFFD4DEEF), fontSize = 13.sp, modifier = Modifier.clickable(enabled = !loading, onClick = onRefresh).padding(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(temp, color = Color.White, fontSize = 68.sp, fontWeight = FontWeight.Light, lineHeight = 72.sp)
                Text(label, color = Color.White, fontSize = 20.sp)
                if (snapshot != null && snapshot.apparentC.isFinite()) Text("Ощущается как " + formatTemp(snapshot.apparentC, celsius), color = Digit, fontSize = 14.sp)
                Text("Макс. $high   Мин. $low", color = Digit, fontSize = 14.sp)
            }
            if (snapshot != null) {
                val glow = remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
                val enabled = Effects.current
                LaunchedEffect(enabled) {
                    glow.floatValue = 0f
                    if (enabled) while (true) {
                        androidx.compose.runtime.withFrameMillis { glow.floatValue = kotlin.math.sin(it / 1450.0).toFloat() }
                        kotlinx.coroutines.delay(33)
                    }
                }
                AnimatedWeatherIcon(snapshot.code, snapshot.isDay, label, Modifier.fillMaxWidth(.37f).height(116.dp).graphicsLayer {
                    translationY = glow.floatValue * 3.dp.toPx()
                    scaleX = 1f + glow.floatValue * .018f
                    scaleY = scaleX
                })
            }
        }
    }
}

@Composable
private fun NowCard(snapshot: WeatherSnapshot, celsius: Boolean, animate: Boolean) {
    val clock = FontFamily(Font(R.font.bebas_neue))
    val today = snapshot.days.firstOrNull()
    val feel = if (snapshot.apparentC.isNaN()) snapshot.tempC else snapshot.apparentC
    val high = today?.let { "↑ ${formatTemp(it.maxC, celsius)}" } ?: "↑ —°"
    val low = today?.let { "↓ ${formatTemp(it.minC, celsius)}" } ?: "↓ —°"
    val label = WeatherCode.label(snapshot.code)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Brush.linearGradient(listOf(Color(0xC01B2430), Color(0xC0141C28))))
            .padding(horizontal = 18.dp, vertical = 16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    formatTemp(snapshot.tempC, celsius),
                    color = Color.White,
                    fontFamily = clock,
                    fontSize = 64.sp,
                    maxLines = 1,
                    softWrap = false,
                )
                Text(label, color = Color.White, fontSize = 20.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    "Ощущается ${formatTemp(feel, celsius)} · $high $low",
                    color = Color(0xFFD5E4EA),
                    fontSize = 14.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            AnimatedWeatherIcon(
                code = snapshot.code,
                isDay = snapshot.isDay,
                contentDescription = label,
                modifier = Modifier.width(132.dp).height(74.dp),
            )
        }
    }
}

@Composable
private fun HourCard(hours: List<HourPoint>, celsius: Boolean) {
    ForecastCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .nestedScroll(remember {
                    object : NestedScrollConnection {
                        override fun onPostScroll(
                            consumed: Offset,
                            available: Offset,
                            source: NestedScrollSource,
                        ): Offset = Offset(available.x, 0f)
                    }
                })
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            hours.take(24).forEachIndexed { index, hour ->
                Column(
                    modifier = Modifier.widthIn(min = 52.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        if (index == 0) "Сейчас" else hourLabel(hour.time),
                        color = Muted,
                        fontSize = 12.sp,
                        maxLines = 1,
                        softWrap = false,
                    )
                    Image(
                        painter = painterResource(WeatherCode.icon(hour.code, hour.isDay)),
                        contentDescription = WeatherCode.label(hour.code),
                        modifier = Modifier.size(40.dp),
                    )
                    if (hour.precipProbability > 0) {
                        Text(
                            "${hour.precipProbability}%",
                            color = Color(0xFF64D2FF),
                            fontSize = 11.sp,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                    Text(
                        formatTemp(hour.tempC, celsius),
                        color = Digit,
                        fontSize = 14.sp,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

@Composable
private fun WeekCard(days: List<DayPoint>, todayIso: String?, celsius: Boolean) {
    val weekMin = days.minOf { it.minC }
    val weekMax = days.maxOf { it.maxC }
    val span = weekMax - weekMin
    ForecastCard {
        days.forEach { day ->
            val start = fraction(day.minC, weekMin, span)
            val end = fraction(day.maxC, weekMin, span)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    dayTitle(day.date, todayIso),
                    color = Digit,
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(min = 78.dp, max = 108.dp),
                )
                Image(
                    painter = painterResource(WeatherCode.icon(day.code, isDay = true)),
                    contentDescription = WeatherCode.label(day.code),
                    modifier = Modifier
                        .padding(horizontal = 6.dp)
                        .size(36.dp),
                )
                Text(
                    formatTemp(day.minC, celsius),
                    color = Muted,
                    fontSize = 14.sp,
                    maxLines = 1,
                    softWrap = false,
                    textAlign = TextAlign.End,
                    modifier = Modifier.widthIn(min = 36.dp),
                )
                TempBar(
                    start = start,
                    end = end,
                    lowC = day.minC,
                    highC = day.maxC,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp),
                )
                Text(
                    formatTemp(day.maxC, celsius),
                    color = Digit,
                    fontSize = 14.sp,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.widthIn(min = 36.dp),
                )
            }
        }
    }
}

@Composable
private fun TempBar(start: Float, end: Float, lowC: Double, highC: Double, modifier: Modifier = Modifier) {
    val from = start.coerceIn(0f, 1f)
    val to = end.coerceIn(from, 1f)
    val widthFraction = (to - from).coerceAtLeast(0.08f).coerceAtMost(1f - from)
    BoxWithConstraints(
        modifier
            .height(6.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(Color(0xFF10161C)),
    ) {
        Box(
            Modifier
                .offset(x = maxWidth * from)
                .width(maxWidth * widthFraction)
                .fillMaxHeight()
                .clip(RoundedCornerShape(3.dp))
                .background(Brush.horizontalGradient(listOf(tempHue(lowC), tempHue(highC)))),
        )
    }
}

private fun tempHue(celsius: Double): Color {
    val t = ((celsius + 15.0) / 45.0).coerceIn(0.0, 1.0)
    val stops = listOf(
        0.0 to Color(0xFF4C8DFF),
        0.28 to Color(0xFF3DDCB0),
        0.55 to Color(0xFFE6D34A),
        0.78 to Color(0xFFF0A03A),
        1.0 to Color(0xFFE85D4C),
    )
    val upper = stops.firstOrNull { it.first >= t } ?: stops.last()
    val lower = stops.lastOrNull { it.first <= t } ?: stops.first()
    if (upper.first == lower.first) return upper.second
    val f = ((t - lower.first) / (upper.first - lower.first)).toFloat()
    return Color(
        red = lower.second.red + (upper.second.red - lower.second.red) * f,
        green = lower.second.green + (upper.second.green - lower.second.green) * f,
        blue = lower.second.blue + (upper.second.blue - lower.second.blue) * f,
    )
}

@Composable
private fun DetailsGrid(snapshot: WeatherSnapshot) {
    val wind = windText(snapshot)
    val humidity = if (snapshot.humidity < 0) "—" else "${snapshot.humidity}%"
    val pressure = if (snapshot.pressureHpa <= 0.0) {
        "—"
    } else {
        "${(snapshot.pressureHpa * 0.750062).roundToInt()} мм"
    }
    val pop = if (snapshot.precipProbability < 0) "—" else "${snapshot.precipProbability}%"
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DetailCard("Ветер", wind, Modifier.weight(1f))
            DetailCard("Влажность", humidity, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DetailCard("Давление", pressure, Modifier.weight(1f))
            DetailCard("Осадки", pop, Modifier.weight(1f))
        }
    }
}

@Composable
private fun DetailCard(title: String, value: String, modifier: Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xC01B212C))
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Text(title, color = Muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            value,
            color = Digit,
            fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ForecastCard(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xC01B212C))
            .padding(14.dp),
        content = { content() },
    )
}

private fun fraction(value: Double, low: Double, span: Double): Float {
    if (span < 0.5) return 0.46f
    return ((value - low) / span).toFloat().coerceIn(0f, 1f)
}

private fun hourLabel(time: String): String {
    val hour = time.substringAfter('T', "").take(2)
    return hour.ifBlank { time }
}

private fun dayTitle(iso: String, todayIso: String?): String {
    val date = runCatching { LocalDate.parse(iso) }.getOrNull() ?: return iso
    val today = todayIso?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    if (today != null && date == today) return "Сегодня"
    if (today != null && date == today.plusDays(1)) return "Завтра"
    val dow = date.format(DateTimeFormatter.ofPattern("EE", Locale("ru")))
        .replace(".", "")
        .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale("ru")) else it.toString() }
    return "$dow ${date.dayOfMonth}"
}

private fun updatedText(updatedAt: Long?): String {
    if (updatedAt == null || updatedAt <= 0L) return "ещё не обновлялось"
    val clock = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(updatedAt))
    val day = SimpleDateFormat("d MMM", Locale("ru"))
    val date = day.format(Date(updatedAt))
    return if (date == day.format(Date())) "обновлено в $clock" else "обновлено $date в $clock"
}

private fun subtitle(country: String, updatedAt: Long?): String {
    val whenText = if (updatedAt == null || updatedAt <= 0L) {
        "ещё не обновлялось"
    } else {
        val clock = SimpleDateFormat("HH:mm", Locale.getDefault())
        "обновлено в ${clock.format(Date(updatedAt))}"
    }
    return if (country.isBlank()) whenText else "$country · $whenText"
}

private fun windText(snapshot: WeatherSnapshot): String {
    val speed = "${snapshot.windMs.roundToInt()} м/с"
    if (snapshot.windDeg < 0) return speed
    return "$speed, ${compass(snapshot.windDeg)}"
}

private fun compass(degrees: Int): String {
    val dirs = listOf("С", "СВ", "В", "ЮВ", "Ю", "ЮЗ", "З", "СЗ")
    val index = (((degrees % 360) + 360) % 360 / 45.0).roundToInt() % 8
    return dirs[index]
}

private fun initialMessage(context: android.content.Context, snapshot: WeatherSnapshot?): String {
    if (snapshot == null && !isOnline(context)) return "Нет сохранённой погоды."
    return ""
}
