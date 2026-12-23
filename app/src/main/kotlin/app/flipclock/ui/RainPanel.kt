package app.flipclock.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.flipclock.weather.WeatherSnapshot
import app.flipclock.weather.isOnline

@Composable
internal fun RainPanel(data: WeatherSnapshot, epoch: Int) {
    var full by remember { mutableStateOf(false) }
    var chart by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val content: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Card).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!full) Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Осадки", Modifier.weight(1f), color = Digit, fontSize = 18.sp)
                androidx.compose.material3.TextButton(onClick = { full = true }) { Text("Развернуть ↗", color = Accent) }
            }
            Row(Modifier.fillMaxWidth().background(Field, RoundedCornerShape(16.dp)).padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf("Радар · история","По часам").forEachIndexed { i,title ->
                    val selected = chart == (i == 1)
                    Box(Modifier.weight(1f).clip(RoundedCornerShape(13.dp)).background(if(selected) Accent else Field)
                        .clickable { chart = i == 1 }.heightIn(min = 44.dp).padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
                        Text(title, color = if(selected) Ink else Digit, fontSize = 14.sp)
                    }
                }
            }
            if (!chart) {
                if (isOnline(context)) {
                    PrecipMap(latitude = data.latitude, longitude = data.longitude, city = data.city,
                        zone = data.zoneId, reloadEpoch = epoch, expanded = full,
                        modifier = Modifier.fillMaxWidth().height(if(full) 340.dp else 182.dp))
                    Text("Пустой слой может означать отсутствие покрытия радара.", color = Muted, fontSize = 12.sp)
                } else Text("Карта недоступна · проверьте сеть и режим Wi-Fi", color = Muted)
            }
            if(chart || full) {
                Text("Вероятность осадков · " + data.city, color = Digit)
                if(data.hours.none { it.precipProbability in 0..100 }) Text("Нет почасовых данных", color = Muted)
                else Row(Modifier.horizontalScroll(rememberScrollState())) {
                    data.hours.take(24).forEach { hour ->
                        val v = hour.precipProbability
                        Column(Modifier.width(54.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(if(v in 0..100) "$v%" else "—", color = Digit, fontSize = 13.sp)
                            Box(Modifier.size(25.dp,84.dp), contentAlignment = Alignment.BottomCenter) {
                                if(v in 0..100) Box(Modifier.fillMaxWidth().height((v * .8f + 2f).dp).background(Color(0xFF419CF9), RoundedCornerShape(5.dp)))
                            }
                            Text(hour.time.substringAfter('T').take(5), color = Digit, fontSize = 12.sp)
                        }
                    }
                }
                Text("Open-Meteo · местное время города", color = Muted, fontSize = 12.sp)
            }
        }
    }
    if(full) {
        Spacer(Modifier.fillMaxWidth().height(420.dp))
        Dialog({ full = false }, DialogProperties(usePlatformDefaultWidth = false)) {
            Column(Modifier.fillMaxSize().background(Ink).systemBarsPadding().padding(horizontal = 10.dp)) {
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Осадки", Modifier.weight(1f).padding(start = 6.dp), color = Digit, fontSize = 21.sp)
                    androidx.compose.material3.TextButton(onClick = { full = false },
                        modifier = Modifier.background(Card, RoundedCornerShape(24.dp))) {
                        Text("Закрыть  ×", color = Accent, fontSize = 16.sp)
                    }
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) { content() }
            }
        }
    } else content()
}
