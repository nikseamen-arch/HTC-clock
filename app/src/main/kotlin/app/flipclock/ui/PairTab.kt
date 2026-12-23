package app.flipclock.ui

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import app.flipclock.data.DualPrefs
import app.flipclock.weather.Place
import app.flipclock.weather.WeatherCode
import app.flipclock.weather.WeatherRepository
import app.flipclock.weather.WeatherSnapshot
import app.flipclock.weather.formatTemp
import app.flipclock.weather.isOnline
import app.flipclock.widget.DualCardsProvider
import app.flipclock.widget.DualHalvesProvider
import app.flipclock.widget.DualRowsProvider
import app.flipclock.widget.DualStripProvider
import app.flipclock.widget.DualUpdater
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class DualEditor(private val context: Context) {
    private val store = DualPrefs(context)
    var style by mutableStateOf(store.style)
    var showWeather by mutableStateOf(store.showWeather)
    var showDate by mutableStateOf(store.showDate)
    var showOffset by mutableStateOf(store.showOffset)
    var use24 by mutableStateOf(store.use24)
    var celsius by mutableStateOf(store.celsius)
    var leftColor by mutableIntStateOf(store.leftColor)
    var rightColor by mutableIntStateOf(store.rightColor)
    var transparency by mutableIntStateOf(store.transparency)
    var left by mutableStateOf(store.place("L"))
    var right by mutableStateOf(store.place("R"))
    var leftFace by mutableStateOf(store.face("L"))
    var rightFace by mutableStateOf(store.face("R"))
    var busy by mutableStateOf(false)
    var picking by mutableStateOf<String?>(null)
    var query by mutableStateOf("")
    var results by mutableStateOf<List<Place>>(emptyList())
    var notice by mutableStateOf("")

    fun push() {
        store.style = style
        store.showWeather = showWeather
        store.showDate = showDate
        store.showOffset = showOffset
        store.use24 = use24
        store.celsius = celsius
        store.leftColor = leftColor
        store.rightColor = rightColor
        store.transparency = transparency
        DualUpdater.bind(context)
    }

    fun swap() {
        val place = left
        left = right
        right = place
        val face = leftFace
        leftFace = rightFace
        rightFace = face
        store.savePlace("L", left)
        store.savePlace("R", right)
        leftFace?.let { store.saveFace("L", it) }
        rightFace?.let { store.saveFace("R", it) }
        DualUpdater.bind(context)
    }

    fun search(scope: CoroutineScope) {
        val text = query.trim()
        if (text.length < 2) return
        scope.launch {
            busy = true
            notice = ""
            try {
                results = withContext(Dispatchers.IO) { WeatherRepository(context).search(text) }
                if (results.isEmpty()) notice = "Ничего не найдено"
            } catch (stopped: CancellationException) {
                throw stopped
            } catch (_: Exception) {
                notice = if (isOnline(context)) "Ошибка поиска" else "Нет сети"
            } finally {
                busy = false
            }
        }
    }

    fun choose(place: Place, scope: CoroutineScope) {
        val side = picking ?: return
        if (side == "L") {
            left = place
            leftFace = null
        } else {
            right = place
            rightFace = null
        }
        store.savePlace(side, place)
        picking = null
        query = ""
        results = emptyList()
        notice = ""
        reload(scope, force = true)
    }

    fun reload(scope: CoroutineScope, force: Boolean) {
        scope.launch {
            busy = true
            withContext(Dispatchers.IO) { DualUpdater.refresh(context, force) }
            leftFace = store.face("L")
            rightFace = store.face("R")
            busy = false
        }
    }
}

@Composable
internal fun DualPreview(editor: DualEditor) {
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            tick++
        }
    }
    if (editor.style == "cards") {
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
            val w = maxWidth.value.toInt()
            val h = (w * .49f).toInt().coerceIn(130, 226)
            val state = listOf(editor.left, editor.right, editor.leftFace, editor.rightFace,
                editor.leftColor, editor.rightColor, editor.transparency, editor.showWeather,
                editor.showDate, editor.showOffset, editor.use24, editor.celsius)
            androidx.compose.ui.viewinterop.AndroidView(
                modifier = Modifier.fillMaxWidth().height(h.dp),
                factory = { PreviewHost(it) },
                update = { host ->
                    state
                    val opts = android.os.Bundle().apply {
                        putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH,w)
                        putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH,w)
                        putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT,h)
                        putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT,h)
                    }
                    val rv = DualUpdater.render(host.context, app.flipclock.R.layout.widget_dual_halves, opts)
                    host.updateAppWidget(rv)
                    host.findViewById<android.view.View>(app.flipclock.R.id.dualRoot)?.setOnClickListener(null)
                })
        }
        return
    }
    val height = if (editor.style == "strip") 72.dp else 168.dp
    Row(Modifier.fillMaxWidth().height(height), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (editor.style == "rows") {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                DualPane(editor, "L", editor.left, editor.leftFace, tick, Modifier.weight(1f).fillMaxWidth())
                DualPane(editor, "R", editor.right, editor.rightFace, tick, Modifier.weight(1f).fillMaxWidth())
            }
        } else {
            DualPane(editor, "L", editor.left, editor.leftFace, tick, Modifier.weight(1f).fillMaxWidth())
            DualPane(editor, "R", editor.right, editor.rightFace, tick, Modifier.weight(1f).fillMaxWidth())
        }
    }
}

@Composable
private fun DualPane(
    editor: DualEditor,
    side: String,
    place: Place?,
    face: WeatherSnapshot?,
    tick: Int,
    modifier: Modifier,
) {
    val zone = face?.zoneId.orEmpty()
    val palette = if (side == "L") DualUpdater.leftColors else DualUpdater.rightColors
    val index = if (side == "L") editor.leftColor else editor.rightColor
    val argb = DualUpdater.color(index, editor.transparency, palette)
    val color = Color(argb)
    if (editor.style == "halves") {
        HalfPane(editor, place, face, zone, color, tick, modifier)
        return
    }
    val compact = editor.style == "strip" || editor.style == "rows"
    Column(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .background(color)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalAlignment = if (compact) Alignment.Start else Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceEvenly,
    ) {
        Text(
            place?.name ?: "Город",
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = if (compact) 13.sp else 16.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = if (compact) TextAlign.Start else TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        if (editor.showDate) {
            Text(DualUpdater.localDate(zone), color = Color(0xFFD5D8E0), fontSize = 11.sp, maxLines = 1)
        }
        Text(
            DualUpdater.localClock(zone, editor.use24),
            color = Color.White,
            fontSize = if (editor.style == "cards") 14.sp else if (compact) 16.sp else 26.sp,
            maxLines = 1,
        )
        if (editor.showOffset) {
            Text(DualUpdater.offsetLabel(zone), color = Color(0xFFD5D8E0), fontSize = 11.sp, maxLines = 1)
        }
        if (editor.showWeather && face != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painter = painterResource(WeatherCode.widgetIcon(face.code, face.isDay)),
                    contentDescription = null,
                    modifier = Modifier.size(if (compact) 18.dp else 22.dp),
                )
                Text(
                    " ${formatTemp(face.tempC, editor.celsius)} ${WeatherCode.label(face.code)}",
                    color = Color.White,
                    fontSize = if (editor.style == "cards") 22.sp else 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (tick < 0) Text("")
    }
}

@Composable
private fun HalfPane(
    editor: DualEditor,
    place: Place?,
    face: WeatherSnapshot?,
    zone: String,
    color: Color,
    tick: Int,
    modifier: Modifier,
) {
    val today = face?.days?.firstOrNull()
    Column(
        modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(18.dp))
            .background(color)
            .padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                place?.name ?: "Город",
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(DualUpdater.localClock(zone, editor.use24), color = Color.White, fontSize = 18.sp, maxLines = 1)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (editor.showDate) {
                Text(DualUpdater.localDate(zone), color = Color(0xFFC8CDD6), fontSize = 12.sp, maxLines = 1)
            }
            Box(Modifier.weight(1f))
            if (editor.showOffset) {
                Text(
                    DualUpdater.offsetLabel(zone),
                    color = Color.White,
                    fontSize = 11.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0x38FFFFFF))
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
        }
        Box(Modifier.weight(1f))
        if (editor.showWeather && face != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(formatTemp(face.tempC, editor.celsius), color = Color.White, fontSize = 36.sp)
                Box(Modifier.weight(1f))
                Image(
                    painter = painterResource(WeatherCode.widgetIcon(face.code, face.isDay)),
                    contentDescription = null,
                    modifier = Modifier.size(36.dp),
                )
            }
            Text(WeatherCode.label(face.code), color = Color.White, fontSize = 16.sp, maxLines = 1)
            if (today != null) {
                Text(
                    "↑${formatTemp(today.maxC, editor.celsius)}  ↓${formatTemp(today.minC, editor.celsius)}",
                    color = Color(0xFFC8CDD6),
                    fontSize = 13.sp,
                    maxLines = 1,
                )
            }
        }
        if (tick < 0) Text("")
    }
}

@Composable
internal fun PairTab(editor: DualEditor) {
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { editor.reload(scope, force = false) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SettingsCard {
            Text("Вид пары", color = Muted, fontSize = 13.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("cards" to "Карточки", "rows" to "Строки", "strip" to "Лента").forEach { (value, label) ->
                    PairChip(label, editor.style == value, Modifier.weight(1f)) {
                        editor.style = value
                        editor.push()
                    }
                }
            }
        }
        SettingsCard {
            SectionLabel("Города")
            CityLine(editor.left, "Левая карточка") { editor.picking = "L" }
            CityLine(editor.right, "Правая карточка") { editor.picking = "R" }
            Text(
                "⇄  Поменять местами",
                color = Accent,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { editor.swap() }
                    .padding(vertical = 8.dp),
                textAlign = TextAlign.Center,
            )
        }
        SettingsCard {
            SectionLabel("Отображение")
            PairSwitch("Погода", editor.showWeather) { editor.showWeather = it; editor.push() }
            PairSwitch("Дата", editor.showDate) { editor.showDate = it; editor.push() }
            PairSwitch("Разница во времени", editor.showOffset) { editor.showOffset = it; editor.push() }
            Text("Формат времени", color = Digit, modifier = Modifier.padding(top = 6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PairChip("12 ч", !editor.use24, Modifier.weight(1f)) { editor.use24 = false; editor.push() }
                PairChip("24 ч", editor.use24, Modifier.weight(1f)) { editor.use24 = true; editor.push() }
            }
            Text("Температура", color = Digit)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PairChip("°C", editor.celsius, Modifier.weight(1f)) { editor.celsius = true; editor.push() }
                PairChip("°F", !editor.celsius, Modifier.weight(1f)) { editor.celsius = false; editor.push() }
            }
        }
        SettingsCard {
            SectionLabel("Оформление")
            Text("Цвет левой карточки", color = Digit)
            ColorDots(DualUpdater.leftColors, editor.leftColor) { editor.leftColor = it; editor.push() }
            Text("Цвет правой карточки", color = Digit)
            ColorDots(DualUpdater.rightColors, editor.rightColor) { editor.rightColor = it; editor.push() }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Прозрачность фона", color = Digit, modifier = Modifier.weight(1f))
                Text("${editor.transparency}%", color = Muted, fontSize = 13.sp)
            }
            androidx.compose.material3.Slider(
                value = editor.transparency.toFloat(),
                onValueChange = { editor.transparency = it.toInt(); editor.push() },
                valueRange = 0f..80f,
                colors = androidx.compose.material3.SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = Accent,
                    inactiveTrackColor = Field,
                ),
            )
        }
        if (editor.busy) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = Accent, trackColor = Field)
        }
    }
    if (editor.picking != null) {
        Dialog(onDismissRequest = { editor.picking = null }) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 480.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Card)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    if (editor.picking == "L") "Левая карточка" else "Правая карточка",
                    color = Digit,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 18.sp,
                )
                OutlinedTextField(
                    value = editor.query,
                    onValueChange = { editor.query = it },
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
                    ),
                )
                PairChip("Найти", true, Modifier.fillMaxWidth()) { editor.search(scope) }
                if (editor.notice.isNotEmpty()) Text(editor.notice, color = Accent, fontSize = 13.sp)
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    editor.results.forEach { place ->
                        Text(
                            listOf(place.name, place.country).filter { it.isNotBlank() }.joinToString(", "),
                            color = Digit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { editor.choose(place, scope) }
                                .padding(vertical = 10.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CityLine(place: Place?, title: String, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
    ) {
        Text(title, color = Digit, fontSize = 16.sp)
        Text(place?.let { "${it.name}, ${it.country}" } ?: "Выберите город", color = Muted, fontSize = 13.sp)
    }
}

@Composable
private fun PairSwitch(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, color = Digit, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedTrackColor = Color(0xFF3D7EFE),
                uncheckedTrackColor = Field,
                checkedThumbColor = Color.White,
                uncheckedThumbColor = Color.White,
            ),
        )
    }
}

@Composable
private fun ColorDots(colors: IntArray, selected: Int, onSelect: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 6.dp)) {
        colors.forEachIndexed { index, argb ->
            Box(
                Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color(argb))
                    .border(2.dp, if (index == selected) Color.White else Color.Transparent, CircleShape)
                    .clickable { onSelect(index) },
            )
        }
    }
}

@Composable
private fun PairChip(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) Accent else Field)
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = if (selected) OnAccent else Digit, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
    }
}

internal fun pinDual(context: Context, editor: DualEditor, onMessage: (String) -> Unit) {
    val manager = AppWidgetManager.getInstance(context)
    val type = when (editor.style) {
        "cards" -> DualCardsProvider::class.java
        "rows" -> DualRowsProvider::class.java
        "strip" -> DualStripProvider::class.java
        else -> DualCardsProvider::class.java
    }
    val label = when (editor.style) {
        "cards" -> "Карточки"
        "rows" -> "Пара · строки"
        "strip" -> "Пара · полоска"
        else -> "Карточки"
    }
    if (!manager.isRequestPinAppWidgetSupported) {
        onMessage("Добавьте «$label» из списка виджетов рабочего стола.")
        return
    }
    val pinned = manager.requestPinAppWidget(ComponentName(context, type), null, null)
    onMessage(
        if (pinned) "Виджет «$label» добавлен. Он не связан с основным виджетом."
        else "Не удалось добавить. Откройте «Виджеты» и выберите «$label».",
    )
}
