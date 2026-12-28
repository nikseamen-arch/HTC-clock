package app.flipclock.ui

import java.time.format.DateTimeFormatter
import java.time.ZonedDateTime
import java.time.ZoneId
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.Image
import app.flipclock.data.SavedCity
import app.flipclock.weather.isOutdated
import app.flipclock.weather.CityNow
import android.app.Activity
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.viewinterop.AndroidView
import app.flipclock.R
import app.flipclock.location.LocationHelper
import app.flipclock.weather.Place
import app.flipclock.weather.WeatherCode
import app.flipclock.weather.formatTemp
import app.flipclock.data.WidgetPrefs
import app.flipclock.widget.WidgetTheme
import app.flipclock.widget.WidgetUpdater
import app.flipclock.widget.templateForWidget
import app.flipclock.widget.widgetKinds
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

class SettingsActivity : ComponentActivity() {
    private val model: SettingsViewModel by viewModels()
    private var widgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        widgetId = intent?.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID
        if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            setResult(
                Activity.RESULT_CANCELED,
                Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId),
            )
        }
        if (intent?.getBooleanExtra(app.flipclock.widget.TapZones.EXTRA_MISSING, false) == true) {
            model.message = "Приложение не найдено"
        }
        model.bind(widgetId)
        setContent {
            FlipTheme {
                SettingsScreen(
                    model = model,
                    configuring = widgetId != AppWidgetManager.INVALID_APPWIDGET_ID,
                    startTemplate = templateForWidget(this, widgetId),
                    onDone = { finishConfigure() },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Будильник и звук могли измениться, пока программа была свёрнута.
        model.resumes++
        // Виджет перечитывает будильники: так он обновляется и после выдачи доступа через ADB.
        val appContext = applicationContext
        kotlin.concurrent.thread {
            runCatching {
                app.flipclock.widget.WidgetUpdater.updateAll(appContext)
                if (app.flipclock.widget.hasAnyWidget(appContext)) app.flipclock.widget.Indicators.arm(appContext)
            }
        }
    }

    private fun finishConfigure() {
        if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            setResult(
                Activity.RESULT_OK,
                Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId),
            )
            runCatching { app.flipclock.widget.WidgetUpdater.updateAll(this) }
        }
        finish()
    }
}

@Composable
private fun SettingsScreen(
    model: SettingsViewModel,
    configuring: Boolean,
    startTemplate: String,
    onDone: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var askBackground by remember { mutableStateOf(false) }
    var backgroundLimited by remember { mutableStateOf(false) }
    fun refreshBackgroundNote() {
        backgroundLimited = model.followLocation && !LocationHelper.hasBackground(context)
    }
    val backgroundLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {
        refreshBackgroundNote()
        if (backgroundLimited) {
            model.message = "Без доступа «всегда» место обновляется при открытии приложения."
        }
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { granted ->
        if (granted.values.any { it }) {
            model.locate(context)
            if (LocationHelper.needsBackgroundRequest(context)) askBackground = true
        } else {
            model.message = "Разрешение на геолокацию не выдано. Оставлен прежний город."
        }
    }
    DisposableEffect(lifecycleOwner, model.followLocation) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshBackgroundNote()
                if (model.followLocation && LocationHelper.hasPermission(context)) {
                    model.locate(context)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    if (askBackground) {
        AlertDialog(
            onDismissRequest = {
                askBackground = false
                refreshBackgroundNote()
            },
            containerColor = Card,
            titleContentColor = Digit,
            textContentColor = Muted,
            title = { Text("Геолокация в фоне") },
            text = {
                Text("Чтобы город обновлялся, когда приложение закрыто, выберите «Разрешать всегда». Если отказать, место будет обновляться при открытии приложения.")
            },
            confirmButton = {
                TextButton(onClick = {
                    askBackground = false
                    if (Build.VERSION.SDK_INT >= 29) {
                        backgroundLauncher.launch(android.Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                    }
                }) { Text("Продолжить", color = Accent) }
            },
            dismissButton = {
                TextButton(onClick = {
                    askBackground = false
                    refreshBackgroundNote()
                    model.message = "Без доступа «всегда» место обновляется при открытии приложения."
                }) { Text("Не сейчас", color = Muted) }
            },
        )
    }
    val scroll = rememberScrollState()
    var tab by remember { mutableIntStateOf(0) }
    var template by remember { mutableStateOf(startTemplate) }
    val dual = remember { DualEditor(context) }
    Scaffold(
        containerColor = Ink,
        contentWindowInsets = WindowInsets.statusBars,
        bottomBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Ink)
                    .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(Color(0xFF2A3140)),
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(top = 10.dp, bottom = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (configuring) GradientButton("Готово", onClick = onDone)
                    if (tab == 0) {
                        GradientButton("Добавить на экран") {
                            pinWidget(context, model, template)
                        }
                    }
                    if (tab == 4) {
                        GradientButton("Добавить на экран") {
                            pinDual(context, dual) { model.message = it }
                        }
                    }
                    EditorNav(tab) { tab = it }
                }
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
        ) {
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Часы и погода", modifier = Modifier.weight(1f), color = Digit, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                Text("Прогноз ↗", color = Accent, modifier = Modifier.clickable {
                    context.startActivity(android.content.Intent(context, ForecastActivity::class.java))
                }.padding(10.dp))
            }
            Spacer(Modifier.height(12.dp))
            if (tab == 4) DualPreview(dual) else WidgetPreview(model, template)
            Spacer(Modifier.height(12.dp))
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(scroll),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                    when (tab) {
                        0 -> LookTab(model, template) {
                            template = it
                            model.useStyle(it)
                        }
                        1 -> CityTab(
                            model = model,
                            backgroundLimited = backgroundLimited,
                            onHere = {
                                model.chooseHere()
                                if (LocationHelper.hasPermission(context)) {
                                    model.locate(context)
                                    if (LocationHelper.needsBackgroundRequest(context)) askBackground = true
                                } else {
                                    permissionLauncher.launch(
                                        arrayOf(
                                            android.Manifest.permission.ACCESS_COARSE_LOCATION,
                                            android.Manifest.permission.ACCESS_FINE_LOCATION,
                                        ),
                                    )
                                }
                            },
                        )
                        2 -> TapActionsSection(model)
                        3 -> DataTab(model)
                        else -> PairTab(dual)
                    }
                    if (model.message.isNotEmpty()) {
                        Text(model.message, color = Accent, style = MaterialTheme.typography.bodyMedium)
                    }
                    Spacer(Modifier.height(8.dp))
                }
        }
    }
}

@Composable
private fun LookTab(
    model: SettingsViewModel,
    template: String,
    onTemplate: (String) -> Unit,
) {
    SettingsCard {
        if (template != "minimal") {
            Text("Стиль виджета", color = Muted, fontSize = 13.sp)
            Spacer(Modifier.height(6.dp))
            SkinPicker(model.skin) { model.chooseSkin(it) }
            Spacer(Modifier.height(8.dp))
        }
        if (template == "minimal" || model.skin == WidgetTheme.CLASSIC) {
            Text("Тема виджета", color = Muted, fontSize = 13.sp)
            ThemePicker(model.theme) { model.chooseTheme(it) }
            Spacer(Modifier.height(8.dp))
        }
        Text("Вид часов", color = Muted, fontSize = 13.sp)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("flip" to "Флип", "minimal" to "Минимал").forEach { (value, label) ->
                Segment(label, template == value, Modifier.weight(1f)) { onTemplate(value) }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text("Масштаб иконки погоды", color = Muted, fontSize = 13.sp)
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("От исходного размера", color = Muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
            Text("${model.iconScale}%", color = Muted, fontSize = 13.sp)
        }
        Slider(
            value = model.iconScale.coerceIn(100, 200).toFloat(),
            onValueChange = { model.chooseScale(it.roundToInt()) },
            valueRange = 100f..200f,
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = Accent,
                inactiveTrackColor = Field,
            ),
        )
        Spacer(Modifier.height(8.dp))
        val limit = app.flipclock.data.WidgetPrefs.SHIFT_MAX
        Text("Смещение по вертикали    ${model.iconShift - app.flipclock.data.WidgetPrefs.SHIFT_DEFAULT}", color = Muted, fontSize = 13.sp)
        Slider(value = model.iconShift.toFloat(), onValueChange = { model.moveIcon(it.roundToInt()) }, valueRange = 0f..limit.toFloat(), steps = limit - 1)
        val transparency = ((255 - model.bgAlpha) / 255f).coerceIn(0f, 1f)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Прозрачность панели", color = Muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
            Text("${(transparency * 100).roundToInt()}%", color = Muted, fontSize = 13.sp)
        }
        Slider(
            value = transparency,
            onValueChange = { model.setTransparency(it) },
            valueRange = 0f..1f,
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = Accent,
                inactiveTrackColor = Field,
            ),
        )
        if (template != "minimal") {
            val size = app.flipclock.widget.PanelSize
            PercentSlider("Высота нижней панели", model.panelHeight, size.HEIGHT_MIN, size.HEIGHT_MAX) { model.choosePanelHeight(it) }
            PercentSlider("Размер текста на панели", model.panelText, size.TEXT_MIN, size.TEXT_MAX) { model.choosePanelText(it) }
        }
        if (template != "minimal") {
            val context = LocalContext.current
            // Чтение полного списка будильников занимает время: не на главном потоке.
            val report by androidx.compose.runtime.produceState("", model.resumes) {
                value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    app.flipclock.widget.Indicators.report(context)
                }
            }
            Text(report, color = Muted, fontSize = 12.sp)
            Spacer(Modifier.height(8.dp))
        }
        Text("Формат", color = Muted, fontSize = 13.sp)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Segment("24 ч", model.use24, Modifier.weight(1f)) { model.choose24(true) }
            Segment("12 ч", !model.use24, Modifier.weight(1f)) { model.choose24(false) }
            Segment("°C", model.celsius, Modifier.weight(1f)) { model.chooseCelsius(true) }
            Segment("°F", !model.celsius, Modifier.weight(1f)) { model.chooseCelsius(false) }
        }
    }
}

@Composable
private fun SkinPicker(selected: String, onPick: (String) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            Triple(WidgetTheme.CLASSIC, "Классика", Color(0xFF2E2F33) to Color(0xFFF2F2F4)),
            Triple(WidgetTheme.FROST, "Frost", Color(0xFFE9ECF0) to Color(0xFF15171A)),
            Triple(WidgetTheme.SMOKED, "Smoked", Color(0x99959BA2) to Color.White),
            Triple(WidgetTheme.GRAPHITE, "Graphite", Color(0x993A3E45) to Color.White),
        ).forEach { (value, label, colors) ->
            val (card, digit) = colors
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .border(
                        if (selected == value) 2.dp else 1.dp,
                        if (selected == value) Accent else Field,
                        RoundedCornerShape(12.dp),
                    )
                    .clickable { onPick(value) }
                    .background(skinWallpaper)
                    .padding(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    listOf("16", "49").forEach { number ->
                        Box(
                            Modifier
                                .weight(1f)
                                .height(34.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(card),
                            contentAlignment = Alignment.Center,
                        ) { Text(number, color = digit, fontSize = 16.sp, fontWeight = FontWeight.Light) }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(label, color = Color.White, fontSize = 11.sp, maxLines = 1)
            }
        }
    }
}

/** Цветная подложка, чтобы прозрачность стекла была видна в настройках. */
private val skinWallpaper = Brush.linearGradient(
    listOf(Color(0xFF14161C), Color(0xFF8A1F24), Color(0xFF2A3A24)),
)

@Composable
private fun CityTab(
    model: SettingsViewModel,
    backgroundLimited: Boolean,
    onHere: () -> Unit,
) {
    var adding by remember { mutableStateOf(false) }
    var doomed by remember { mutableStateOf<SavedCity?>(null) }
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    val hereSelected = model.widgetCityId == app.flipclock.data.CityStore.HERE
    LaunchedEffect(model.cities, model.resumes, model.snapshot?.updatedAtEpochMs) { model.refreshCities() }
    // Местное время городов и серый цвет устаревшей погоды.
    LaunchedEffect(Unit) {
        while (true) {
            delay(15_000)
            now = System.currentTimeMillis()
        }
    }
    // Выбранный город виджет обновляет сам, поэтому берём более свежее из двух.
    fun latest(cached: CityNow?, selected: Boolean, latitude: Double?, longitude: Double?): CityNow? {
        val live = model.snapshot?.takeIf {
            selected && latitude != null && longitude != null &&
                kotlin.math.abs(it.latitude - latitude) < 0.05 && kotlin.math.abs(it.longitude - longitude) < 0.05
        }?.let { CityNow.from(it) }
        return listOfNotNull(cached, live).maxByOrNull { it.atMs }
    }
    val here = if (hereSelected) latest(null, true, model.saved?.latitude, model.saved?.longitude) else null
    val shown = model.cities.associate { city ->
        city.id to latest(model.cityNow[city.id], model.widgetCityId == city.id, city.latitude, city.longitude)
    }
    val updated = (shown.values.filterNotNull() + listOfNotNull(here)).maxOfOrNull { it.atMs }
    SettingsCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Показывать на виджете", color = Muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
            if (updated != null) {
                val pattern = if (model.use24) "HH:mm" else "h:mm a"
                Text(
                    "обновлено " + SimpleDateFormat(pattern, Locale.getDefault()).format(Date(updated)),
                    color = Accent,
                    fontSize = 12.sp,
                )
            }
        }
        CityRow(
            title = "Моё место",
            subtitle = if (backgroundLimited) "Обновляется при открытии приложения" else "По геолокации",
            selected = hereSelected,
            weather = here,
            celsius = model.celsius,
            outdated = here != null && isOutdated(here.atMs, model.intervalMinutes, now),
            onSelect = onHere,
            onLongPress = null,
        )
        model.cities.forEach { city ->
            val weather = shown[city.id]
            CityRow(
                title = city.name,
                subtitle = citySubtitle(city.country, weather, model.use24, now),
                selected = model.widgetCityId == city.id,
                weather = weather,
                celsius = model.celsius,
                outdated = weather != null && isOutdated(weather.atMs, model.intervalMinutes, now),
                onSelect = { model.selectSaved(city) },
                onLongPress = { doomed = city },
            )
        }
        Spacer(Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Field)
                .clickable {
                    model.message = ""
                    adding = true
                }
                .padding(vertical = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text("+ Добавить город", color = Accent, fontWeight = FontWeight.Bold)
        }
        if (model.cities.isNotEmpty()) {
            Text("Удерживайте город, чтобы удалить", color = Muted, fontSize = 12.sp)
        }
    }
    doomed?.let { city ->
        AlertDialog(
            onDismissRequest = { doomed = null },
            title = { Text("Удалить город?") },
            text = { Text(city.name) },
            confirmButton = {
                TextButton(onClick = {
                    doomed = null
                    model.deleteCity(city.id, onHere)
                }) { Text("Удалить") }
            },
            dismissButton = { TextButton(onClick = { doomed = null }) { Text("Отмена") } },
        )
    }
    if (adding) {
        AddCityDialog(
            model = model,
            onDismiss = {
                adding = false
                model.results = emptyList()
                model.query = ""
            },
        )
    }
}

private fun citySubtitle(country: String, weather: CityNow?, use24: Boolean, nowMs: Long): String {
    if (weather == null) return country.ifBlank { " " }
    val zone = runCatching { ZoneId.of(weather.zoneId) }.getOrNull() ?: return WeatherCode.label(weather.code)
    val pattern = DateTimeFormatter.ofPattern(if (use24) "HH:mm" else "h:mm a", Locale.getDefault())
    val local = ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(nowMs), zone).format(pattern)
    return WeatherCode.label(weather.code) + " · " + local
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CityRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    weather: CityNow?,
    celsius: Boolean,
    outdated: Boolean,
    onSelect: () -> Unit,
    onLongPress: (() -> Unit)?,
) {
    val shape = RoundedCornerShape(14.dp)
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .then(
                    if (selected) Modifier.background(Accent.copy(alpha = 0.12f)).border(1.dp, Accent, shape) else Modifier,
                )
                .combinedClickable(onClick = onSelect, onLongClick = onLongPress)
                .padding(start = 8.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                Text(title, color = Digit, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (subtitle.isNotBlank()) {
                    Text(
                        subtitle,
                        color = Muted,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (weather != null) {
                Image(
                    painter = painterResource(WeatherCode.icon(weather.code, weather.isDay)),
                    contentDescription = WeatherCode.label(weather.code),
                    modifier = Modifier.size(40.dp),
                )
                Column(Modifier.padding(start = 8.dp), horizontalAlignment = Alignment.End) {
                    Text(formatTemp(weather.tempC, celsius), color = if (outdated) Muted else Digit, fontSize = 22.sp, maxLines = 1)
                    Text(
                        formatTemp(weather.maxC, celsius) + " / " + formatTemp(weather.minC, celsius),
                        color = Muted,
                        fontSize = 11.sp,
                        maxLines = 1,
                    )
                }
            } else if (onLongPress == null && !selected) {
                Text("—", color = Muted, fontSize = 22.sp)
            }
            // Нажатие обрабатывает вся строка, отдельной цели у кружка нет.
            RadioButton(
                selected = selected,
                onClick = null,
                modifier = Modifier.padding(horizontal = 12.dp),
                colors = RadioButtonDefaults.colors(selectedColor = Accent, unselectedColor = Muted),
            )
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(Color(0x22FFFFFF)),
        )
    }
}

@Composable
private fun AddCityDialog(model: SettingsViewModel, onDismiss: () -> Unit) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(Card)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Добавить город", color = Digit, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
            OutlinedTextField(
                value = model.query,
                onValueChange = { model.query = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = { Text("Название города") },
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = Field,
                    unfocusedContainerColor = Field,
                    focusedBorderColor = Color.Transparent,
                    unfocusedBorderColor = Color.Transparent,
                    cursorColor = Accent,
                    focusedTextColor = Digit,
                    unfocusedTextColor = Digit,
                    focusedPlaceholderColor = Muted,
                    unfocusedPlaceholderColor = Muted,
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { model.search() }),
            )
            AccentButton("Найти", enabled = !model.busy) { model.search() }
            if (model.busy) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = Accent, trackColor = Field)
            }
            Column(Modifier.verticalScroll(rememberScrollState())) {
                model.results.forEach { place ->
                    Text(
                        place.label(),
                        color = Digit,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { model.addCity(place) }
                            .padding(vertical = 10.dp),
                    )
                }
            }
            if (model.message.isNotEmpty()) Text(model.message, color = Accent, fontSize = 13.sp)
            Text(
                "Закрыть",
                color = Muted,
                modifier = Modifier
                    .align(Alignment.End)
                    .clickable(onClick = onDismiss)
                    .padding(8.dp),
            )
        }
    }
}

@Composable
private fun DataTab(model: SettingsViewModel) {
    SettingsCard {
        Text("Интервал, мин", color = Muted, fontSize = 13.sp)
        Spacer(Modifier.height(6.dp))
        IntervalPicker(model.intervalMinutes) { model.chooseInterval(it) }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    updatedLabel(model.snapshot?.updatedAtEpochMs),
                    color = Digit,
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    nextLabel(model.snapshot?.updatedAtEpochMs, model.intervalMinutes),
                    color = Muted,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                "Обновить",
                color = Accent,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable(enabled = !model.busy) { model.refreshNow() },
            )
        }
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0x22FFFFFF)))
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Только по Wi‑Fi", color = Digit, fontSize = 15.sp)
                Text(
                    "Не обновлять по мобильной сети — так меньше тратится заряд",
                    color = Muted,
                    fontSize = 13.sp,
                )
            }
            Switch(
                checked = model.wifiOnly,
                onCheckedChange = { model.chooseWifi(it) },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = Accent,
                    uncheckedThumbColor = Color.White,
                    uncheckedTrackColor = Field,
                ),
            )
        }
        Spacer(Modifier.height(8.dp))
        val prefs = LocalContext.current.displaySettings()
        var effects by remember { mutableStateOf(prefs.getBoolean("effects", true)) }
        DisposableEffect(prefs) {
            val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { p, key ->
                if (key == "effects") effects = p.getBoolean("effects", true)
            }
            prefs.registerOnSharedPreferenceChangeListener(listener)
            onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Анимация погоды", Modifier.weight(1f), color = Digit)
            Switch(effects, { effects = it; prefs.edit().putBoolean("effects", it).apply() })
        }
        var speed by remember { mutableIntStateOf(prefs.getInt("speed", 0)) }
        var pressure by remember { mutableIntStateOf(prefs.getInt("pressure", 0)) }
        Text("Скорость ветра", color = Muted)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("м/с", "км/ч", "уз").forEachIndexed { i, label -> Segment(label, speed == i, Modifier.weight(1f)) {
                speed = i; prefs.edit().putInt("speed", i).apply()
            } }
        }
        Text("Давление", color = Muted)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("мм рт. ст.", "гПа").forEachIndexed { i, label -> Segment(label, pressure == i, Modifier.weight(1f)) {
                pressure = i; prefs.edit().putInt("pressure", i).apply()
            } }
        }
    }
}

@Composable
private fun EditorNav(selected: Int, onSelect: (Int) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        listOf(
            "Вид" to 0,
            "Город" to 2,
            "Действия" to 3,
            "Обновление" to 4,
            "Пара" to 1,
        ).forEachIndexed { index, (label, glyph) ->
            val on = index == selected
            val tint = if (on) Accent else Muted
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onSelect(index) }
                    .padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                NavGlyph(glyph, tint)
                Text(
                    label,
                    color = tint,
                    fontSize = 11.sp,
                    maxLines = 1,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun NavGlyph(index: Int, color: Color) {
    Canvas(Modifier.size(22.dp)) {
        val s = size.minDimension
        val stroke = Stroke(width = s * 0.08f, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round)
        when (index) {
            0 -> {
                drawRoundRect(
                    color,
                    topLeft = Offset(s * 0.08f, s * 0.10f),
                    size = Size(s * 0.84f, s * 0.58f),
                    cornerRadius = CornerRadius(s * 0.18f, s * 0.18f),
                    style = stroke,
                )
                val tail = Path().apply {
                    moveTo(s * 0.28f, s * 0.66f)
                    lineTo(s * 0.22f, s * 0.92f)
                    lineTo(s * 0.50f, s * 0.66f)
                }
                drawPath(tail, color, style = stroke)
            }
            1 -> {
                drawRoundRect(
                    color,
                    Offset(s * 0.10f, s * 0.16f),
                    Size(s * 0.50f, s * 0.50f),
                    CornerRadius(s * 0.1f),
                    style = stroke,
                )
                drawRoundRect(
                    color,
                    Offset(s * 0.38f, s * 0.34f),
                    Size(s * 0.50f, s * 0.50f),
                    CornerRadius(s * 0.1f),
                    style = stroke,
                )
            }
            2 -> {
                drawCircle(color, radius = s * 0.20f, center = Offset(s * 0.5f, s * 0.36f), style = stroke)
                drawCircle(color, radius = s * 0.07f, center = Offset(s * 0.5f, s * 0.36f))
                val pin = Path().apply {
                    moveTo(s * 0.30f, s * 0.50f)
                    lineTo(s * 0.70f, s * 0.50f)
                    lineTo(s * 0.50f, s * 0.94f)
                    close()
                }
                drawPath(pin, color)
            }
            3 -> {
                val hand = Path().apply {
                    moveTo(s * 0.42f, s * 0.08f)
                    lineTo(s * 0.42f, s * 0.46f)
                    lineTo(s * 0.24f, s * 0.40f)
                    lineTo(s * 0.16f, s * 0.58f)
                    lineTo(s * 0.62f, s * 0.92f)
                    lineTo(s * 0.84f, s * 0.58f)
                    lineTo(s * 0.62f, s * 0.42f)
                    lineTo(s * 0.58f, s * 0.08f)
                    close()
                }
                drawPath(hand, color, style = stroke)
            }
            else -> {
                drawArc(
                    color,
                    startAngle = 50f,
                    sweepAngle = 270f,
                    useCenter = false,
                    topLeft = Offset(s * 0.12f, s * 0.12f),
                    size = Size(s * 0.76f, s * 0.76f),
                    style = stroke,
                )
                val head = Path().apply {
                    moveTo(s * 0.72f, s * 0.12f)
                    lineTo(s * 0.90f, s * 0.34f)
                    lineTo(s * 0.62f, s * 0.36f)
                    close()
                }
                drawPath(head, color)
            }
        }
    }
}

@Composable
private fun PercentSlider(label: String, value: Int, min: Int, max: Int, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Text("$value%", color = Muted, fontSize = 13.sp)
    }
    Slider(
        value = value.toFloat(),
        onValueChange = { onChange((it / 5f).roundToInt() * 5) },
        valueRange = min.toFloat()..max.toFloat(),
        colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Accent, inactiveTrackColor = Field),
    )
}

@Composable
private fun WidgetPreview(
    model: SettingsViewModel,
    template: String,
) {
    val heightDp = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.26f).toInt().coerceIn(164,224)
    val layout = if (template == "minimal") R.layout.widget_minimal else R.layout.widget_4x2
    val scale = model.iconScale
    val alpha = model.bgAlpha
    val theme = model.theme
    val skin = model.skin
    val city = model.city
    val snapshot = model.snapshot
    val use24 = model.use24
    val refresh = listOf(model.iconShift, model.celsius, scale, alpha, theme, skin, city, snapshot?.updatedAtEpochMs, use24, model.panelHeight, model.panelText, model.resumes)
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .height(heightDp.dp)
            .then(
                if (template != "minimal" && skin != WidgetTheme.CLASSIC) {
                    Modifier.clip(RoundedCornerShape(16.dp)).background(skinWallpaper)
                } else {
                    Modifier
                },
            ),
    ) {
        val widthDp = maxWidth.value.toInt().coerceAtLeast(250)
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { context -> PreviewHost(context) },
            update = { host ->
                refresh
                val options = Bundle().apply {
                    putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, widthDp)
                    putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, widthDp)
                    putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, heightDp)
                    putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, heightDp)
                }
                host.updateAppWidget(WidgetUpdater.create(host.context, layout, options, 0))
            },
        )
    }
}

internal class PreviewHost(context: android.content.Context) : AppWidgetHostView(context) {
    init {
        super.setPadding(0, 0, 0, 0)
        clipToPadding = false
        clipChildren = false
    }

    override fun setPadding(left: Int, top: Int, right: Int, bottom: Int) {
        super.setPadding(0, 0, 0, 0)
    }
}

private class PreviewFace(
    val day: Boolean,
    val hour: String,
    val minute: String,
    val clock: String,
    val dateShort: String,
    val dateLong: String,
    val city: String,
    val condition: String,
    val temp: String,
    val maxTemp: String,
    val minTemp: String,
    val code: Int,
    val isDay: Boolean,
    val digit: Color,
    val crease: Color,
    val top: Brush,
    val bottom: Brush,
)

@Composable
private fun rememberPreviewFace(model: SettingsViewModel, now: Long): PreviewFace {
    val context = LocalContext.current
    val day = WidgetTheme.isDay(context, model.theme)
    val digit = if (day) Color(0xFF1C1C1E) else Color(0xFFF2F2F4)
    val crease = if (day) Color(0xFFB8B9BC) else Color(0xFF08080A)
    val top = if (day) {
        Brush.verticalGradient(listOf(Color.White, Color(0xFFDADBDD)))
    } else {
        Brush.verticalGradient(listOf(Color(0xFF35363A), Color(0xFF2A2B2F)))
    }
    val bottom = if (day) {
        Brush.verticalGradient(listOf(Color.White, Color(0xFFE4E5E7)))
    } else {
        Brush.verticalGradient(listOf(Color(0xFF343538), Color(0xFF2A2B2E)))
    }
    val locale = Locale.getDefault()
    val hourPattern = if (model.use24) "HH" else "hh"
    val clockPattern = if (model.use24) "HH:mm" else "hh:mm"
    val snapshot = model.snapshot
    val today = snapshot?.days?.firstOrNull()
    return PreviewFace(
        day = day,
        hour = SimpleDateFormat(hourPattern, locale).format(Date(now)),
        minute = SimpleDateFormat("mm", locale).format(Date(now)),
        clock = SimpleDateFormat(clockPattern, locale).format(Date(now)),
        dateShort = SimpleDateFormat("EEE, d MMM", locale).format(Date(now)),
        dateLong = SimpleDateFormat("EEE, d MMMM", locale).format(Date(now)),
        city = model.city.ifBlank { model.saved?.name ?: "Город" },
        condition = snapshot?.let { WeatherCode.label(it.code) } ?: "Нет данных",
        temp = snapshot?.let { formatTemp(it.tempC, model.celsius) } ?: "—°",
        maxTemp = today?.let { formatTemp(it.maxC, model.celsius) } ?: "—",
        minTemp = today?.let { formatTemp(it.minC, model.celsius) } ?: "—",
        code = snapshot?.code ?: 1,
        isDay = snapshot?.isDay ?: day,
        digit = digit,
        crease = crease,
        top = top,
        bottom = bottom,
    )
}

@Composable
private fun FlipPreview(
    face: PreviewFace,
    iconScale: Int,
    bgAlpha: Int,
    iconShift: Int,
) {
    val alpha = bgAlpha.coerceIn(0, 255) / 255f
    val scale = iconScale.coerceIn(100, 200) / 100f
    val base = 112.dp
    val clockH = 108.dp
    val total = 186.dp
    val centerFrac = 0.30f + iconShift.coerceIn(0, 16) / 16f * 0.64f
    Box(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth()) {
            ClockRow(face, height = clockH)
            Spacer(Modifier.height(6.dp))
            ClassicBar(face, alpha)
        }
        AnimatedWeatherIcon(
            code = face.code,
            isDay = face.isDay,
            contentDescription = face.condition,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = total * centerFrac - base / 2)
                .size(base)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                },
        )
    }
}

@Composable
private fun ClockRow(face: PreviewFace, height: Dp = 108.dp, fontSize: Int = 54) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PreviewCard(face.hour, face.top, face.bottom, face.crease, face.digit, Modifier.weight(1f), height, fontSize)
        PreviewCard(face.minute, face.top, face.bottom, face.crease, face.digit, Modifier.weight(1f), height, fontSize)
    }
}

@Composable
private fun WeatherStrip(face: PreviewFace, iconScale: Int, alpha: Float) {
    Strip(alpha) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(face.temp, color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.Light)
            WeatherGlyph(face, iconScale, 40)
            Spacer(Modifier.weight(1f))
            Text(
                face.condition,
                color = Color(0xFFB7C0CC),
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PanelStrip(face: PreviewFace, alpha: Float) {
    Strip(alpha) {
        Text(face.dateShort, color = Color(0xFFD0D0D4), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            face.city,
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ClassicBar(face: PreviewFace, alpha: Float) {
    val style = panelTextStyle(alpha)
    Strip(alpha) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(face.dateShort, color = Color(0xFFD0D0D4), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, style = style)
                Text(face.city, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, style = style)
                Text(face.condition, color = Color(0xFFB0B0B6), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, style = style)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(face.temp, color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.Light, style = style)
                Text("${face.maxTemp}/${face.minTemp}", color = Color(0xFFD0D0D4), fontSize = 13.sp, style = style)
            }
        }
    }
}

@Composable
private fun CombinedStrip(face: PreviewFace, iconScale: Int, alpha: Float) {
    Strip(alpha) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(face.dateShort, color = Color(0xFFD0D0D4), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(face.city, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(face.condition, color = Color(0xFFB0B0B6), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(face.temp, color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.Light)
            WeatherGlyph(face, iconScale, 44)
        }
    }
}

@Composable
private fun Strip(alpha: Float, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF141518).copy(alpha = alpha))
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) { content() }
}

private fun panelTextStyle(alpha: Float): TextStyle = TextStyle(
    shadow = if (alpha < 0.55f) Shadow(Color(0xCC000000), Offset(0f, 1f), 8f) else null,
)

private fun previewWallpaper(day: Boolean): Brush = if (day) {
    Brush.verticalGradient(listOf(Color(0xFF6EB4EA), Color(0xFFD7C4A2), Color(0xFFB98B62)))
} else {
    Brush.verticalGradient(listOf(Color(0xFF2A3E66), Color(0xFF10141C)))
}

@Composable
private fun WeatherGlyph(face: PreviewFace, iconScale: Int, base: Int) {
    val side = (base * iconScale.coerceIn(100, 200) / 100f).dp
    AnimatedWeatherIcon(
        code = face.code,
        isDay = face.isDay,
        contentDescription = face.condition,
        modifier = Modifier
            .padding(start = 6.dp)
            .requiredSize(side),
    )
}

@Composable
private fun MinimalPreview(face: PreviewFace, iconScale: Int, bgAlpha: Int) {
    val alpha = bgAlpha.coerceIn(0, 255) / 255f
    val glass = if (face.day) Color(0xB8F4F7FB) else Color(0x8C12161E)
    val fade = (1f - alpha).coerceIn(0f, 1f)
    val ink = if (face.day) {
        androidx.compose.ui.graphics.lerp(Color(0xFF1C2430), Color.White, fade)
    } else {
        Color.White
    }
    val soft = if (face.day) {
        androidx.compose.ui.graphics.lerp(Color(0xFF5C6778), Color.White.copy(alpha = 0.86f), fade)
    } else {
        Color.White.copy(alpha = 0.78f)
    }
    Box(Modifier.fillMaxWidth().height(176.dp)) {
        Box(
            Modifier
                .matchParentSize()
                .graphicsLayer { this.alpha = alpha }
                .clip(RoundedCornerShape(26.dp))
                .background(glass)
                .border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(26.dp)),
        )
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 14.dp)) {
            Column(Modifier.fillMaxWidth().padding(end = 112.dp)) {
                ShadowText(face.temp, ink, 36.sp, FontWeight.Light, alpha)
                ShadowText(face.city, soft, 14.sp, FontWeight.Normal, alpha)
            }
            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                    ShadowText(face.condition, ink, 16.sp, FontWeight.Medium, alpha)
                    ShadowText("↑${face.maxTemp} / ↓${face.minTemp}", soft, 13.sp, FontWeight.Normal, alpha)
                }
                Column(horizontalAlignment = Alignment.End) {
                    ShadowText(face.dateLong, soft, 13.sp, FontWeight.Normal, alpha, TextAlign.End)
                    ShadowText(face.clock, ink, 34.sp, FontWeight.Light, alpha, TextAlign.End)
                }
            }
        }
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .padding(top = 10.dp, end = 12.dp),
        ) {
            WeatherGlyph(face, iconScale, 102)
        }
    }
}

@Composable
private fun ShadowText(
    text: String,
    color: Color,
    size: androidx.compose.ui.unit.TextUnit,
    weight: FontWeight,
    alpha: Float,
    align: TextAlign = TextAlign.Start,
) {
    Text(
        text,
        color = color,
        fontSize = size,
        fontWeight = weight,
        textAlign = align,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        style = TextStyle(
            shadow = if (alpha < 0.45f) {
                Shadow(Color(0xCC000000), Offset(0f, 1f), 8f)
            } else {
                null
            },
        ),
    )
}

@Composable
private fun PreviewCard(
    value: String,
    top: Brush,
    bottom: Brush,
    crease: Color,
    digit: Color,
    modifier: Modifier,
    height: Dp = 108.dp,
    fontSize: Int = 54,
) {
    Box(
        modifier
            .height(height)
            .clip(RoundedCornerShape(16.dp)),
    ) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth().background(top))
            Box(Modifier.weight(1f).fillMaxWidth().background(bottom))
        }
        Box(
            Modifier
                .align(Alignment.Center)
                .fillMaxWidth()
                .padding(horizontal = 2.dp)
                .height(1.dp)
                .background(crease),
        )
        Text(
            value,
            color = digit,
            fontSize = fontSize.sp,
            fontWeight = FontWeight.Light,
            modifier = Modifier.align(Alignment.Center),
        )
    }
}

private fun styleName(template: String): String = when (template) {
    "minimal" -> "Минимал"
    else -> "Флип"
}

private fun pinWidget(
    context: android.content.Context,
    model: SettingsViewModel,
    template: String,
) {
    val manager = AppWidgetManager.getInstance(context)
    val kind = widgetKinds.firstOrNull { it.template == template && it.span == 4 && it.rows == 2 }
    val label = "${styleName(template)} 4×2"
    if (!manager.isRequestPinAppWidgetSupported || kind == null) {
        model.message = "Добавьте «$label» из списка виджетов рабочего стола. Размер меняется удержанием виджета."
        return
    }
    val pinned = manager.requestPinAppWidget(ComponentName(context, kind.type), null, null)
    model.message = if (pinned) {
        "Виджет добавлен. Размер меняется на рабочем столе: удержите его и потяните рамку."
    } else {
        "Не удалось добавить. Откройте «Виджеты» на рабочем столе и выберите «$label»."
    }
}

private fun updatedLabel(epochMs: Long?): String {
    if (epochMs == null || epochMs <= 0L) return "Ещё не обновлялось"
    val clock = SimpleDateFormat("HH:mm", Locale.getDefault())
    return "Обновлено в ${clock.format(Date(epochMs))}"
}

private fun nextLabel(epochMs: Long?, intervalMinutes: Int): String {
    if (epochMs == null || epochMs <= 0L) return "Следующее — после первого обновления"
    val clock = SimpleDateFormat("HH:mm", Locale.getDefault())
    val next = epochMs + intervalMinutes.coerceAtLeast(1) * 60_000L
    return "Попытка около ${clock.format(Date(next))}"
}

@Composable
internal fun SectionLabel(text: String) {
    Text(
        text.uppercase(),
        color = Accent,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 1.1.sp,
        modifier = Modifier.padding(start = 4.dp, top = 6.dp),
    )
}

@Composable
internal fun SettingsCard(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Card)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        content = { content() },
    )
}

@Composable
private fun Segment(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) Accent else Field)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (selected) OnAccent else Digit,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            fontSize = 14.sp,
        )
    }
}

@Composable
private fun ThemePicker(selected: String, onSelect: (String) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf("day" to "День", "night" to "Ночь", "system" to "Система").forEach { (value, label) ->
            Segment(label, value == selected, Modifier.weight(1f)) { onSelect(value) }
        }
    }
}

@Composable
private fun IntervalPicker(selected: Int, onSelect: (Int) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf(30, 45, 60).forEach { minutes ->
            Segment(minutes.toString(), minutes == selected, Modifier.weight(1f)) { onSelect(minutes) }
        }
    }
}

@Composable
private fun AccentButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (enabled) Accent else Field)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = if (enabled) OnAccent else Muted, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun GradientButton(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(Accent)
            .clickable(onClick = onClick)
            .padding(vertical = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = OnAccent, fontWeight = FontWeight.Bold, fontSize = 16.sp)
    }
}

private fun Place.label(): String =
    listOf(name, country).filter { it.isNotBlank() }.joinToString(", ")
