package app.flipclock.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.res.ResourcesCompat
import app.flipclock.R
import app.flipclock.data.WidgetLook
import app.flipclock.data.WidgetPrefs
import app.flipclock.weather.WeatherCode
import app.flipclock.weather.WeatherSnapshot
import app.flipclock.weather.formatTemp
import app.flipclock.weather.isOutdated
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import app.flipclock.weather.isOnline
import app.flipclock.weather.upToDate
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min

object WidgetUpdater {
    fun updateAll(context: Context) {
        updateStyle(context, "flip")
        updateStyle(context, "minimal")
        runCatching { LockWidget.updateAll(context) }
    }

    fun updateStyle(context: Context, template: String) {
        val manager = AppWidgetManager.getInstance(context)
        widgetKinds.filter { it.template == template }.forEach { kind ->
            update(
                context,
                manager,
                manager.getAppWidgetIds(ComponentName(context, kind.type)),
                kind.layout,
            )
        }
    }

    fun update(context: Context, manager: AppWidgetManager, ids: IntArray, layout: Int) {
        if (ids.isEmpty()) return
        ids.forEach { id ->
            val options = manager.getAppWidgetOptions(id)
            manager.updateAppWidget(id, sizedViews(options) { one, _ -> create(context, layout, one, id) })
        }
    }

    fun updateIds(context: Context, ids: IntArray) {
        if (ids.isEmpty()) return
        val manager = AppWidgetManager.getInstance(context)
        ids.forEach { id ->
            val kind = kindForWidget(context, id) ?: return@forEach
            update(context, manager, intArrayOf(id), kind.layout)
        }
    }

    fun create(
        context: Context,
        layout: Int = R.layout.widget_4x2,
        options: Bundle = Bundle(),
        appWidgetId: Int = 0,
    ): RemoteViews {
        val prefs = WidgetPrefs(context)
        prefs.ensureStyles()
        val style = if (layout == R.layout.widget_minimal) "minimal" else "flip"
        val look = prefs.templateLook(style)
        val snapshot = snapshotFor(prefs, look)
        if (layout == R.layout.widget_minimal) {
            val views = RemoteViews(context.packageName, layout)
            bindStyle(context, views, prefs, look, snapshot, layout, options, appWidgetId)
            return views
        }
        val size = sizeLayout(layout)
        val views = RemoteViews(context.packageName, WidgetTheme.visual(size, look.theme, look.skin))
        bind(context, views, prefs, look, snapshot, size, options, appWidgetId)
        return views
    }

    private fun snapshotFor(prefs: WidgetPrefs, look: WidgetLook): WeatherSnapshot? {
        val saved = prefs.citySnapshot(look.cityId)?.takeIf { matches(it, look) }
            ?: prefs.snapshot()?.takeIf { matches(it, look) }
        return saved?.upToDate()
    }

    /** Не показываем погоду прежнего города под именем нового. */
    private fun matches(snapshot: WeatherSnapshot, look: WidgetLook): Boolean {
        if (look.cityName.isBlank()) return true
        return abs(snapshot.latitude - look.latitude) < 0.3 && abs(snapshot.longitude - look.longitude) < 0.3
    }

    private fun bindStyle(
        context: Context,
        views: RemoteViews,
        prefs: WidgetPrefs,
        look: WidgetLook,
        snapshot: WeatherSnapshot?,
        layout: Int,
        options: Bundle,
        appWidgetId: Int,
    ) {
        val day = WidgetTheme.isDay(context, look.theme)
        val city = look.cityName.ifBlank { prefs.place()?.name ?: "Город" }
        val condition = conditionText(context, city != "Город" || snapshot != null, snapshot, prefs.intervalMinutes)
        val temp = tempText(snapshot, look.celsius, prefs.intervalMinutes)
        val today = snapshot?.days?.firstOrNull()
        val range = if (today == null) {
            "↑— / ↓—"
        } else {
            "↑${formatTemp(today.maxC, look.celsius)} / ↓${formatTemp(today.minC, look.celsius)}"
        }
        val alpha = look.bgAlpha.coerceIn(0, 255)
        views.setViewVisibility(R.id.plateDay, if (day) View.VISIBLE else View.GONE)
        views.setViewVisibility(R.id.plateNight, if (day) View.GONE else View.VISIBLE)
        views.setInt(R.id.plateDay, "setImageAlpha", alpha)
        views.setInt(R.id.plateNight, "setImageAlpha", alpha)
        val fade = 1f - alpha / 255f
        val ink = if (day) blend(0xFF1C2430.toInt(), 0xFFFFFFFF.toInt(), fade) else 0xFFFFFFFF.toInt()
        val soft = if (day) blend(0xFF5C6778.toInt(), 0xE6FFFFFF.toInt(), fade) else 0xC8FFFFFF.toInt()
        views.setTextColor(R.id.temp, ink)
        views.setTextColor(R.id.city, soft)
        views.setTextColor(R.id.condition, ink)
        views.setTextColor(R.id.range, soft)
        views.setTextColor(R.id.clock, ink)
        views.setTextColor(R.id.dateClock, soft)
        views.setTextViewText(R.id.temp, temp)
        views.setTextViewText(R.id.city, city)
        views.setTextViewText(R.id.condition, condition)
        views.setTextViewText(R.id.range, range)
        views.setImageViewResource(R.id.weatherStill, WeatherCode.widgetIcon(snapshot?.code ?: 2, snapshot?.isDay ?: day))
        val (w, h) = widgetDp(context, layout, options)
        val k = min(w / 320f, h / 150f).coerceIn(0.6f, 2.4f)
        listOf(
            R.id.temp to 36f, R.id.city to 14f, R.id.condition to 16f,
            R.id.range to 13f, R.id.dateClock to 13f, R.id.clock to 34f,
        ).forEach { (view, size) -> views.setTextViewTextSize(view, TypedValue.COMPLEX_UNIT_DIP, size * k) }
        sizeIcon(views, R.id.weatherStill, look.iconScale, 102f * k, 102f * k)
        val pattern = if (look.use24) "HH:mm" else "hh:mm"
        views.setCharSequence(R.id.clock, "setFormat12Hour", pattern)
        views.setCharSequence(R.id.clock, "setFormat24Hour", pattern)
        val base = appWidgetId * 10 + 7
        bindTap(context, views, R.id.hourTap, TapZones.HOUR, base + 1, look.tap(TapZones.HOUR))
        bindTap(context, views, R.id.minuteTap, TapZones.MINUTE, base + 2, look.tap(TapZones.MINUTE))
        bindTap(context, views, R.id.weatherBlock, TapZones.WEATHER, base + 3, look.tap(TapZones.WEATHER))
        bindTap(context, views, R.id.weatherStill, TapZones.WEATHER, base + 4, look.tap(TapZones.WEATHER))
    }

    private fun bind(
        context: Context,
        views: RemoteViews,
        prefs: WidgetPrefs,
        look: WidgetLook,
        snapshot: WeatherSnapshot?,
        layout: Int,
        options: Bundle,
        appWidgetId: Int,
    ) {
        val large = layout != R.layout.widget_4x1
        applyDigitSize(context, views, layout, options, look.panelHeight)
        if (large) applyPanelHeight(context, views, layout, options, look.panelHeight)
        val hourPattern = if (look.use24) "HH" else "hh"
        views.setCharSequence(R.id.hour, "setFormat12Hour", hourPattern)
        views.setCharSequence(R.id.hour, "setFormat24Hour", hourPattern)
        views.setCharSequence(R.id.minute, "setFormat12Hour", "mm")
        views.setCharSequence(R.id.minute, "setFormat24Hour", "mm")

        val city = look.cityName.ifBlank { prefs.place()?.name ?: "Город" }
        val known = snapshot != null || look.cityName.isNotBlank() || prefs.place() != null
        val condition = conditionText(context, known, snapshot, prefs.intervalMinutes)
        val temp = tempText(snapshot, look.celsius, prefs.intervalMinutes)
        val code = snapshot?.code ?: 2
        val icon = WeatherCode.widgetIcon(code, snapshot?.isDay ?: true)
        if (look.skin == WidgetTheme.CLASSIC) {
            views.setInt(R.id.panel, "setImageAlpha", look.bgAlpha.coerceIn(0, 255))
        } else {
            val glass = WidgetTheme.glassAlpha(look.skin, look.bgAlpha)
            listOf(R.id.panel, R.id.cardHour, R.id.cardMinute).forEach { views.setInt(it, "setImageAlpha", glass) }
        }
        views.setTextViewText(R.id.temp, temp)
        views.setImageViewResource(R.id.weatherStill, icon)
        views.setContentDescription(R.id.weatherStill, condition)
        if (large) {
            views.setViewVisibility(R.id.ampm, if (look.use24) View.GONE else View.VISIBLE)
            views.setTextViewText(R.id.city, city)
            views.setTextViewText(R.id.condition, condition)
            views.setTextViewText(R.id.updated, updatedLabel(snapshot, look.use24))
            val today = snapshot?.days?.firstOrNull()
            val range = if (today == null) {
                "—°/—°"
            } else {
                "${formatTemp(today.maxC, look.celsius)}/${formatTemp(today.minC, look.celsius)}"
            }
            views.setTextViewText(R.id.range, range)
            val (w,h) = widgetDp(context, layout, options)
            val panelHeight = (if (Build.VERSION.SDK_INT >= 31) PanelSize.split(h, look.panelHeight).panel else h * 0.30f) - 4f
            val base = min(panelHeight / 4.2f, w / 26f).coerceIn(9f, 24f)
            val textScale = look.panelText / 100f
            // Крупный текст ограничен высотой панели, чтобы три строки не обрезались.
            val small = min(base * textScale, (panelHeight / 3.8f).coerceAtLeast(8f))
            val temp = (minOf(panelHeight / 1.25f - base, w * .10f) * textScale)
                .coerceAtMost((panelHeight - small) / 1.15f).coerceIn(14f, 96f)
            views.setTextViewTextSize(R.id.temp, TypedValue.COMPLEX_UNIT_DIP, temp)
            views.setTextViewTextSize(R.id.date, TypedValue.COMPLEX_UNIT_DIP, small)
            views.setTextViewTextSize(R.id.range, TypedValue.COMPLEX_UNIT_DIP, small)
            // Длинные подписи не обрезаем, а уменьшаем под ширину левой колонки (52% панели).
            val column = (w - 20f) * 0.52f
            views.setTextViewTextSize(R.id.condition, TypedValue.COMPLEX_UNIT_DIP, fitDp(condition, column, small))
            views.setTextViewTextSize(R.id.city, TypedValue.COMPLEX_UNIT_DIP, fitDp(city, column, small + 2f, bold = true))
            applyIconShift(context, views, layout, options, look.iconShift, look.iconScale)
        } else {
            views.setTextViewText(R.id.city, "$city · $condition")
            val (w, h) = widgetDp(context, layout, options)
            val k = min(w / 320f, h / 64f).coerceIn(0.7f, 2f)
            views.setTextViewTextSize(R.id.temp, TypedValue.COMPLEX_UNIT_DIP, 22f * k)
            val room = (w - 14f) / 2.35f - 8f - 64f * k * look.iconScale.coerceIn(100, 200) / 100f - 6f
            views.setTextViewTextSize(R.id.city, TypedValue.COMPLEX_UNIT_DIP, fitDp("$city · $condition", room, 11f * k))
            sizeIcon(views, R.id.weatherStill, look.iconScale, 64f * k, 36f * k)
        }

        val base = appWidgetId * 10 + when (layout) {
            R.layout.widget_5x2 -> 3
            R.layout.widget_4x1 -> 2
            else -> 1
        }
        bindTap(context, views, R.id.hourTap, TapZones.HOUR, base * 10 + 1, look.tap(TapZones.HOUR))
        bindTap(context, views, R.id.minuteTap, TapZones.MINUTE, base * 10 + 2, look.tap(TapZones.MINUTE))
        bindTap(context, views, R.id.weatherBlock, TapZones.WEATHER, base * 10 + 3, look.tap(TapZones.WEATHER))
        if (large) {
            Indicators.bind(context, views, look.use24)
            bindTap(context, views, R.id.hourHit, TapZones.HOUR, base * 10 + 4, look.tap(TapZones.HOUR))
            bindTap(context, views, R.id.minuteHit, TapZones.MINUTE, base * 10 + 5, look.tap(TapZones.MINUTE))
            listOf(R.id.weatherHit, R.id.gapHit, R.id.cloudHit).forEachIndexed { i, id ->
                bindTap(context, views, id, TapZones.WEATHER, base * 10 + 6 + i, look.tap(TapZones.WEATHER))
            }
        }
    }

    /** Размер шрифта, при котором строка помещается в отведённую ширину. */
    internal fun fitDp(text: String, available: Float, preferred: Float, bold: Boolean = false): Float {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 100f
            if (bold) typeface = Typeface.create("sans-serif", Typeface.BOLD)
        }
        val width = paint.measureText(text).coerceAtLeast(1f)
        return min(preferred, available * 96f / width).coerceAtLeast(8f)
    }

    private fun blend(from: Int, to: Int, amount: Float): Int {
        val t = amount.coerceIn(0f, 1f)
        fun channel(start: Int, end: Int, shift: Int): Int {
            val a = (start ushr shift) and 0xFF
            val b = (end ushr shift) and 0xFF
            return (a + (b - a) * t).toInt().coerceIn(0, 255)
        }
        return (channel(from, to, 24) shl 24) or
            (channel(from, to, 16) shl 16) or
            (channel(from, to, 8) shl 8) or
            channel(from, to, 0)
    }

    private fun sizeIcon(views: RemoteViews, id: Int, percent: Int, baseWidthDp: Float, baseHeightDp: Float) {
        val scale = percent.coerceIn(100, 200) / 100f
        if (Build.VERSION.SDK_INT >= 31) {
            views.setViewLayoutWidth(id, baseWidthDp * scale, TypedValue.COMPLEX_UNIT_DIP)
            views.setViewLayoutHeight(id, baseHeightDp * scale, TypedValue.COMPLEX_UNIT_DIP)
        }
    }

    private fun bindTap(
        context: Context,
        views: RemoteViews,
        viewId: Int,
        zone: String,
        requestCode: Int,
        stored: String?,
    ) {
        val intent = zoneIntent(context, zone, stored)
        if (intent == null) {
            // Лаунчер переиспользует View: без сброса осталось бы прежнее действие.
            views.setOnClickPendingIntent(viewId, null)
            return
        }
        val pending = PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        views.setOnClickPendingIntent(viewId, pending)
    }

    private fun applyPanelHeight(context: Context, views: RemoteViews, layout: Int, options: Bundle, percent: Int) {
        // До Android 12 высоту через RemoteViews не поменять.
        if (Build.VERSION.SDK_INT < 31) return
        val split = PanelSize.split(widgetDp(context, layout, options).second, percent)
        // Значения задаются всегда, в том числе нули: лаунчер переиспользует View.
        listOf(R.id.clockBlock, R.id.clockHit).forEach {
            views.setViewLayoutHeight(it, split.clockBase, TypedValue.COMPLEX_UNIT_DIP)
        }
        listOf(R.id.panelFrame, R.id.weatherHit).forEach {
            views.setViewLayoutHeight(it, split.panelBase, TypedValue.COMPLEX_UNIT_DIP)
        }
    }

    private fun applyDigitSize(context: Context, views: RemoteViews, layout: Int, options: Bundle, percent: Int) {
        val large = layout != R.layout.widget_4x1
        val (widthDp, heightDp) = widgetDp(context, layout, options)
        val (cardWidth, cardHeight) = if (large) {
            ((widthDp - 14f) / 2f).coerceAtLeast(48f) to (if (Build.VERSION.SDK_INT >= 31) PanelSize.split(heightDp, percent).clock else heightDp * 0.65f).coerceAtLeast(40f)
        } else {
            val clocks = (widthDp - 22f) * 1.35f / 2.35f
            ((clocks - 6f) / 2f).coerceAtLeast(28f) to (heightDp - 8f).coerceAtLeast(24f)
        }
        val scale = if (large) 1.22f else 1f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = if (large) {
                Typeface.create("sans-serif-light", Typeface.NORMAL)
            } else {
                ResourcesCompat.getFont(context, R.font.bebas_neue)
                    ?: Typeface.create("sans-serif", Typeface.NORMAL)
            }
            textSize = 100f
        }
        val measuredWidth = paint.measureText("00").coerceAtLeast(1f)
        val metrics = paint.fontMetrics
        val measuredHeight = (metrics.descent - metrics.ascent).coerceAtLeast(1f)
        val byWidth = cardWidth * 0.90f / (measuredWidth / 100f * scale)
        val byHeight = cardHeight * 0.86f / (measuredHeight / 100f * scale)
        val size = min(byWidth, byHeight).coerceIn(18f, 200f)
        views.setTextViewTextSize(R.id.hour, TypedValue.COMPLEX_UNIT_DIP, size)
        views.setTextViewTextSize(R.id.minute, TypedValue.COMPLEX_UNIT_DIP, size)
    }

    private fun widgetDp(context: Context, layout: Int, options: Bundle): Pair<Float, Float> {
        val portrait = context.resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE
        val minW = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)
        val maxW = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 0)
        val minH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)
        val maxH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0)
        val width = when {
            portrait && minW > 0 -> minW
            !portrait && maxW > 0 -> maxW
            minW > 0 -> minW
            maxW > 0 -> maxW
            else -> if (layout == R.layout.widget_5x2) 320 else 250
        }
        val height = when {
            portrait && maxH > 0 -> maxH
            !portrait && minH > 0 -> minH
            maxH > 0 -> maxH
            minH > 0 -> minH
            else -> if (layout == R.layout.widget_4x1) 40 else 110
        }
        return width.toFloat() to height.toFloat()
    }

    private fun applyIconShift(
        context: Context,
        views: RemoteViews,
        layout: Int,
        options: Bundle,
        step: Int,
        scalePercent: Int,
    ) {
        val (widthDp, heightDp) = widgetDp(context, layout, options)
        val density = context.resources.displayMetrics.density
        val widthPx = (widthDp * density).toInt().coerceAtLeast(1)
        val heightPx = (heightDp * density).toInt().coerceAtLeast(1)
        val scale = scalePercent.coerceIn(100, 200) / 100f
        val heightFrac = (0.60f * scale).coerceAtMost(0.90f)
        val widthFrac = (0.46f * scale).coerceAtMost(0.92f)
        val rest = (heightPx * (1f - heightFrac)).toInt().coerceAtLeast(1)
        val bleed = (heightPx * 0.24f).toInt()
        val clamped = step.coerceIn(0, WidgetPrefs.SHIFT_MAX)
        val shift = (rest + bleed) * clamped / WidgetPrefs.SHIFT_MAX
        val padTop = shift.coerceAtMost(rest)
        val side = (widthPx * (1f - widthFrac) / 2f).toInt().coerceAtLeast(0)
        views.setViewPadding(R.id.iconShift, side, padTop, side, rest - padTop)
        // До Android 12 этот метод недоступен через RemoteViews.
        if (Build.VERSION.SDK_INT >= 31) views.setFloat(R.id.iconShift, "setTranslationY", (shift - padTop).toFloat())
    }

    private fun sizeLayout(layout: Int): Int = when (layout) {
        R.layout.widget_5x2 -> R.layout.widget_5x2
        R.layout.widget_4x1,
        R.layout.widget_4x1_day,
        R.layout.widget_4x1_night,
        R.layout.widget_4x1_auto,
        -> R.layout.widget_4x1
        else -> R.layout.widget_4x2
    }

    /** Устаревшая температура серая. Цвет задаётся в самом тексте, поэтому цвета стилей не меняются. */
    internal fun tempText(snapshot: WeatherSnapshot?, celsius: Boolean, intervalMinutes: Int): CharSequence {
        snapshot ?: return "—°"
        val text = formatTemp(snapshot.tempC, celsius)
        if (!isOutdated(snapshot.updatedAtEpochMs, intervalMinutes)) return text
        return SpannableString(text).apply {
            setSpan(ForegroundColorSpan(0xFF9AA0A8.toInt()), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    private fun updatedLabel(snapshot: WeatherSnapshot?, use24: Boolean): String {
        val at = snapshot?.updatedAtEpochMs ?: return "↻ —"
        val pattern = if (use24) "HH:mm" else "h:mm"
        val text = SimpleDateFormat(pattern, Locale.getDefault()).format(Date(at))
        return "↻ $text"
    }

    private fun zoneIntent(context: Context, zone: String, stored: String?): Intent? {
        if (stored == TapZones.NONE) return null
        if (stored == null && zone != TapZones.WEATHER) return null
        if (stored == null || stored == TapZones.FORECAST) {
            return Intent(context, app.flipclock.ui.ForecastActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val component = ComponentName.unflattenFromString(stored) ?: return Intent(context, app.flipclock.ui.SettingsActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setComponent(component)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    private fun conditionText(
        context: Context,
        hasCity: Boolean,
        snapshot: WeatherSnapshot?,
        intervalMinutes: Int,
    ): String {
        val label = snapshot?.let { WeatherCode.label(it.code) }
        val online = isOnline(context)
        val stale = snapshot != null &&
            System.currentTimeMillis() - snapshot.updatedAtEpochMs > intervalMinutes * 60_000L
        return when {
            !hasCity -> "Выберите город"
            snapshot == null -> "Нет данных"
            online && stale -> "$label · устарело"
            else -> label.orEmpty()
        }
    }
}
