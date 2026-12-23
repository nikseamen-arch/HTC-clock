package app.flipclock.ui

import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import app.flipclock.widget.TapZones
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.Collator
import java.util.Locale

private data class InstalledApp(
    val label: String,
    val component: String,
)

@Composable
fun TapActionsSection(model: SettingsViewModel) {
    var picking by remember { mutableStateOf<String?>(null) }
    SettingsCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Нажатие открывает",
                color = Muted,
                fontSize = 13.sp,
                modifier = Modifier.weight(1f),
            )
            Text(
                "Сбросить",
                color = Accent,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clickable { model.resetTaps() }
                    .padding(vertical = 4.dp),
            )
        }
        ActionRow(TapZones.HOUR, "Часы", model.hourTap) { picking = TapZones.HOUR }
        ActionRow(TapZones.MINUTE, "Минуты", model.minuteTap) { picking = TapZones.MINUTE }
        ActionRow(TapZones.WEATHER, "Погода", model.weatherTap) { picking = TapZones.WEATHER }
        Text(
            "Нажмите на строку, чтобы выбрать приложение.",
            color = Muted,
            fontSize = 13.sp,
        )
    }
    val zone = picking
    if (zone != null) {
        AppPickerSheet(
            zone = zone,
            selected = model.tapRaw(zone),
            onCancel = { picking = null },
            onDone = { value ->
                model.setTap(zone, value)
                picking = null
            },
        )
    }
}

@Composable
private fun ActionRow(zone: String, title: String, stored: String?, onClick: () -> Unit) {
    val context = LocalContext.current
    val subtitle = remember(stored, zone) { actionLabel(context, zone, stored) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ActionGlyph(zone, stored, subtitle)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(title, color = Digit, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                subtitle,
                color = Muted,
                fontSize = 13.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text("›", color = Muted, fontSize = 22.sp)
    }
}

@Composable
private fun ActionGlyph(zone: String, stored: String?, label: String) {
    val context = LocalContext.current
    val component = stored?.takeIf { it != TapZones.NONE && it != TapZones.FORECAST }
    val bitmap by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, component) {
        value = component?.let { loadIcon(context, it) }
    }
    val image = bitmap
    if (image != null) {
        Image(
            bitmap = image,
            contentDescription = null,
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp)),
        )
        return
    }
    val (letter, color) = when {
        stored == TapZones.NONE -> "—" to Color(0xFF5C6770)
        stored == TapZones.FORECAST || (stored == null && zone == TapZones.WEATHER) -> "П" to Color(0xFF2F9B63)
        stored == null -> "Ч" to Color(0xFF3B82F6)
        else -> label.take(1).uppercase() to badgeColor(label)
    }
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(color),
        contentAlignment = Alignment.Center,
    ) {
        Text(letter, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppPickerSheet(
    zone: String,
    selected: String?,
    onCancel: () -> Unit,
    onDone: (String?) -> Unit,
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var draft by remember(zone, selected) { mutableStateOf(selected) }
    var apps by remember { mutableStateOf<List<InstalledApp>>(emptyList()) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.IO) { loadApps(context.packageManager) }
    }
    val filtered = remember(apps, query) {
        val needle = query.trim()
        if (needle.isEmpty()) apps else apps.filter { it.label.contains(needle, ignoreCase = true) }
    }
    ModalBottomSheet(
        onDismissRequest = onCancel,
        sheetState = sheetState,
        containerColor = Color(0xFF151C23),
        dragHandle = {
            Box(
                Modifier
                    .padding(top = 10.dp, bottom = 6.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color(0xFF3A4650)),
            )
        },
    ) {
        Column(
            Modifier
                .fillMaxHeight(0.92f)
                .padding(horizontal = 16.dp),
        ) {
            Text(
                "Открывать по нажатию на ${TapZones.title(zone)}",
                color = Digit,
                fontSize = 26.sp,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 30.sp,
            )
            Spacer(Modifier.height(12.dp))
            BasicTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                textStyle = androidx.compose.ui.text.TextStyle(color = Digit, fontSize = 16.sp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Field)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                decorationBox = { inner ->
                    if (query.isEmpty()) Text("Поиск приложения", color = Muted)
                    inner()
                },
            )
            Spacer(Modifier.height(8.dp))
            LazyColumn(Modifier.weight(1f)) {
                item {
                    PickRow("По умолчанию", TapZones.defaultLabel(zone), draft == null) { draft = null }
                }
                item {
                    PickRow("Не открывать ничего", null, draft == TapZones.NONE) { draft = TapZones.NONE }
                }
                if (zone == TapZones.WEATHER) {
                    item {
                        PickRow("Прогноз погоды", null, draft == TapZones.FORECAST) { draft = TapZones.FORECAST }
                    }
                }
                items(filtered, key = { it.component }) { app ->
                    PickRow(app.label, null, draft == app.component, app.component) { draft = app.component }
                }
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFF2A333C))
                        .clickable(onClick = onCancel)
                        .padding(vertical = 14.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Отмена", color = Digit, fontWeight = FontWeight.SemiBold)
                }
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(AccentStart, AccentEnd)))
                        .clickable { onDone(draft) }
                        .padding(vertical = 14.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Готово", color = OnAccent, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun PickRow(
    title: String,
    subtitle: String?,
    selected: Boolean,
    component: String? = null,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (component == null) {
            val letter = if (title.startsWith("Не")) "—" else title.take(1)
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(if (title.startsWith("Не")) Color(0xFF5C6770) else badgeColor(title)),
                contentAlignment = Alignment.Center,
            ) {
                Text(letter, color = Color.White, fontWeight = FontWeight.Bold)
            }
        } else {
            val context = LocalContext.current
            val bitmap by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, component) {
                value = loadIcon(context, component)
            }
            val image = bitmap
            if (image != null) {
                Image(image, null, Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)))
            } else {
                Box(Modifier.size(40.dp))
            }
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(title, color = Digit, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, color = Muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        RadioButton(
            selected = selected,
            onClick = onClick,
            colors = RadioButtonDefaults.colors(selectedColor = Accent, unselectedColor = Muted),
        )
    }
}

private fun actionLabel(context: android.content.Context, zone: String, stored: String?): String {
    return when (stored) {
        null -> TapZones.defaultLabel(zone)
        TapZones.NONE -> "Не открывать ничего"
        TapZones.FORECAST -> "Прогноз погоды"
        else -> appLabel(context, stored) ?: "Приложение не найдено"
    }
}

private fun appLabel(context: android.content.Context, flat: String): String? {
    val component = ComponentName.unflattenFromString(flat) ?: return null
    return runCatching {
        val info = context.packageManager.getActivityInfo(component, 0)
        info.loadLabel(context.packageManager).toString()
    }.getOrNull()
}

private suspend fun loadIcon(
    context: android.content.Context,
    flat: String,
): androidx.compose.ui.graphics.ImageBitmap? = withContext(Dispatchers.IO) {
    val component = ComponentName.unflattenFromString(flat) ?: return@withContext null
    runCatching {
        context.packageManager.getActivityIcon(component).toBitmap(128, 128).asImageBitmap()
    }.getOrNull()
}

private fun loadApps(manager: PackageManager): List<InstalledApp> {
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val resolved = if (Build.VERSION.SDK_INT >= 33) {
        manager.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
    } else {
        @Suppress("DEPRECATION")
        manager.queryIntentActivities(intent, 0)
    }
    val collator = Collator.getInstance(Locale("ru"))
    return resolved
        .mapNotNull { info ->
            val activity = info.activityInfo ?: return@mapNotNull null
            val label = info.loadLabel(manager)?.toString().orEmpty().ifBlank { activity.packageName }
            InstalledApp(label, ComponentName(activity.packageName, activity.name).flattenToString())
        }
        .distinctBy { it.component }
        .sortedWith { left, right -> collator.compare(left.label, right.label) }
}

private fun badgeColor(seed: String): Color {
    val palette = listOf(
        Color(0xFF3B82F6),
        Color(0xFF8B5CF6),
        Color(0xFFE15B64),
        Color(0xFF2F9B63),
        Color(0xFFD97706),
        Color(0xFFCA8A04),
    )
    return palette[kotlin.math.abs(seed.hashCode()) % palette.size]
}
