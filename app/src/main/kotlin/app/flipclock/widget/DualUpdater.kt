package app.flipclock.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.content.res.Configuration
import android.view.View
import android.widget.RemoteViews
import app.flipclock.R
import app.flipclock.data.DualPrefs
import app.flipclock.data.WidgetPrefs
import app.flipclock.ui.SettingsActivity
import app.flipclock.weather.WeatherCode
import app.flipclock.weather.WeatherRepository
import app.flipclock.weather.WeatherSnapshot
import app.flipclock.weather.formatTemp
import app.flipclock.weather.isOnline
import app.flipclock.weather.upToDate
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.math.roundToInt

object DualUpdater {
    private val gate = ReentrantLock()
    val leftColors = intArrayOf(0xFF111111.toInt(), 0xFF24306E.toInt(), 0xFF4A5160.toInt(), 0xFF1E6B45.toInt())
    val rightColors = intArrayOf(0xFF111111.toInt(), 0xFF2C2A86.toInt(), 0xFF6A3A78.toInt(), 0xFF1E6B45.toInt())

    fun refresh(context: Context, force: Boolean) {
        val app = context.applicationContext
        // Ручное обновление ждёт фоновое, иначе новый город остался бы без погоды.
        if (force) gate.lock() else if (!gate.tryLock()) return
        try {
            if (!canFetch(app)) {
                bind(app)
                return
            }
            val store = DualPrefs(app)
            val repo = WeatherRepository(app)
            val jobs = listOf("L" to store.place("L"), "R" to store.place("R")).filter { it.second != null }
            if (jobs.isEmpty()) {
                bind(app)
                return
            }
            val latch = CountDownLatch(jobs.size)
            jobs.forEach { (side, place) ->
                thread(name = "dual-$side", isDaemon = true) {
                    try {
                        val snapshot = repo.refreshCity(place!!, "dual-$side", force, false)
                        if (store.place(side) == place) store.saveFace(side, snapshot)
                    } catch (_: Exception) {
                    } finally {
                        latch.countDown()
                    }
                }
            }
            latch.await(25, TimeUnit.SECONDS)
            bind(app)
        } finally {
            gate.unlock()
        }
    }

    fun bind(context: Context) {
        val app = context.applicationContext
        val manager = AppWidgetManager.getInstance(app)
        listOf(
            DualHalvesProvider::class.java to R.layout.widget_dual_halves,
            DualCardsProvider::class.java to R.layout.widget_dual_cards,
            DualRowsProvider::class.java to R.layout.widget_dual_rows,
            DualStripProvider::class.java to R.layout.widget_dual_strip,
        ).forEach { (type, layout) ->
            val ids = manager.getAppWidgetIds(ComponentName(app, type))
            if (ids.isEmpty()) return@forEach
            ids.forEach { id ->
                val options = manager.getAppWidgetOptions(id)
                val views = render(app, layout, options)
                manager.updateAppWidget(id, views)
            }
        }
    }

    fun render(context: Context, layout: Int, options: android.os.Bundle): RemoteViews =
        sizedViews(options) { one, count -> renderSize(context, layout, one, count) }

    private fun renderSize(context: Context, layout: Int, options: android.os.Bundle, variants: Int): RemoteViews {
        val store = DualPrefs(context)
        val cards = layout == R.layout.widget_dual_halves || layout == R.layout.widget_dual_cards
        val views = RemoteViews(context.packageName, if (cards) R.layout.widget_dual_halves else layout)
        val density = context.resources.displayMetrics.density
        val (widthDp, heightDp) = cellSize(context, options, if (layout == R.layout.widget_dual_strip) 40 else 110)
        val widthPx = (widthDp * density).roundToInt()
        val heightPx = (heightDp * density).roundToInt()
        val open = PendingIntent.getActivity(
            context,
            layout,
            Intent(context, SettingsActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        views.setOnClickPendingIntent(R.id.dualRoot, open)
        val left = store.face("L")
        val right = store.face("R")
        val interval = app.flipclock.data.WidgetPrefs(context).intervalMinutes
        val rows = layout == R.layout.widget_dual_rows
        val paneW = (if (rows) widthPx else widthPx / 2).coerceAtLeast(8)
        val paneH = (if (rows) heightPx / 2 else heightPx).coerceAtLeast(8)
        paint(views, R.id.leftBg, color(store.leftColor, store.transparency, leftColors), paneW, paneH, cards, variants)
        paint(views, R.id.rightBg, color(store.rightColor, store.transparency, rightColors), paneW, paneH, cards, variants)
        side(views, store, interval, "L", left, R.id.leftCity, R.id.leftDate, R.id.leftClock, R.id.leftOffset, R.id.leftWeather, R.id.leftIcon, R.id.leftTemp, R.id.leftCond, R.id.leftExtra)
        side(views, store, interval, "R", right, R.id.rightCity, R.id.rightDate, R.id.rightClock, R.id.rightOffset, R.id.rightWeather, R.id.rightIcon, R.id.rightTemp, R.id.rightCond, R.id.rightExtra)
        if (cards) {
            for (leftSide in listOf(true,false)) {
                val key = if (leftSide) "L" else "R"
                val face = if (leftSide) left else right
                val width = (widthDp - 4f) / 2
                val scale = minOf(width / 176f, heightDp / 166f).coerceIn(.50f, 2.45f)
                val inset = (11 * scale).coerceIn(5f,24f)
                val pad = (inset * density).roundToInt()
                views.setViewPadding(if(leftSide) R.id.leftBody else R.id.rightBody,pad,pad,pad,pad)
                val room = width - 2*inset
                val brush = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 100f }
                fun fit(label:String, available:Float, preferred:Float): Float =
                    minOf(preferred, available * 96f / brush.measureText(label).coerceAtLeast(1f))
                fun size(l:Int,r:Int,dp:Float) {
                    views.setTextViewTextSize(if(leftSide) l else r,android.util.TypedValue.COMPLEX_UNIT_DIP,dp)
                }
                val time = if (store.use24) "08:58" else "12:58 PM"
                val clockSize = fit(time, room*.49f, minOf(25f*scale,42f))
                size(R.id.leftClock,R.id.rightClock,clockSize)
                val title = store.place(key)?.name ?: "Город"
                size(R.id.leftCity,R.id.rightCity,fit(title,room*.48f,minOf(18f*scale,30f)).coerceAtLeast(9f))
                val offset = offsetLabel(face?.zoneId.orEmpty())
                if (face != null && offset == "Местный пояс") views.setTextViewText(if(leftSide) R.id.leftOffset else R.id.rightOffset,"±0 ч")
                size(R.id.leftDate,R.id.rightDate,minOf(12f*scale,18f).coerceAtLeast(8f))
                size(R.id.leftOffset,R.id.rightOffset,minOf(10f*scale,16f).coerceAtLeast(7f))
                val temp = face?.let { formatTemp(it.tempC,store.celsius) } ?: "—°"
                size(R.id.leftTemp,R.id.rightTemp,fit(temp,room*.50f,minOf(44f*scale,72f)))
                val condition = face?.let { WeatherCode.label(it.code) }.orEmpty()
                size(R.id.leftCond,R.id.rightCond,fit(condition,room, minOf(15f*scale,24f)).coerceAtLeast(8f))
                size(R.id.leftExtra,R.id.rightExtra,minOf(12f*scale,20f).coerceAtLeast(8f))
                if (android.os.Build.VERSION.SDK_INT >= 31) {
                    val icon = if(leftSide) R.id.leftIcon else R.id.rightIcon
                    val unit = android.util.TypedValue.COMPLEX_UNIT_DIP
                    views.setViewLayoutWidth(icon,minOf(room*.48f,110f),unit)
                    views.setViewLayoutHeight(icon,minOf(scale*56f,110f),unit)
                }
            }
        }
        if (!cards) {
            // Строки и полоска: шрифты и значки растут вместе с виджетом.
            val k = if (rows) minOf(widthDp / 320f, heightDp / 2f / 80f).coerceIn(.6f, 2f)
                else minOf(widthDp / 320f, heightDp / 56f).coerceIn(.7f, 1.8f)
            val dip = android.util.TypedValue.COMPLEX_UNIT_DIP
            val sizes = if (rows) {
                listOf(
                    R.id.leftCity to 14f, R.id.rightCity to 14f, R.id.leftDate to 11f, R.id.rightDate to 11f,
                    R.id.leftOffset to 11f, R.id.rightOffset to 11f, R.id.leftClock to 26f, R.id.rightClock to 26f,
                    R.id.leftTemp to 16f, R.id.rightTemp to 16f, R.id.leftCond to 11f, R.id.rightCond to 11f,
                    R.id.leftExtra to 10f, R.id.rightExtra to 10f,
                )
            } else {
                listOf(
                    R.id.leftCity to 11f, R.id.rightCity to 11f, R.id.leftClock to 16f, R.id.rightClock to 16f,
                    R.id.leftTemp to 18f, R.id.rightTemp to 18f,
                )
            }
            sizes.forEach { (id, size) -> views.setTextViewTextSize(id, dip, size * k) }
            if (android.os.Build.VERSION.SDK_INT >= 31) {
                for (id in listOf(R.id.leftIcon, R.id.rightIcon)) {
                    views.setViewLayoutWidth(id, 22f * k, dip)
                    views.setViewLayoutHeight(id, 22f * k, dip)
                }
            }
        }
        return views
    }

    private fun side(
        views: RemoteViews,
        store: DualPrefs,
        interval: Int,
        side: String,
        face: WeatherSnapshot?,
        cityId: Int,
        dateId: Int,
        clockId: Int,
        offsetId: Int,
        weatherId: Int,
        iconId: Int,
        tempId: Int,
        condId: Int,
        extraId: Int,
    ) {
        val place = store.place(side)
        views.setTextViewText(cityId, place?.name ?: "Город")
        val zone = face?.zoneId?.takeIf { it.isNotBlank() } ?: ""
        clock(views, clockId, zone, store.use24)
        clock(views, dateId, zone, true)
        views.setViewVisibility(dateId, if (store.showDate) View.VISIBLE else View.GONE)
        views.setTextViewText(offsetId, if (place != null && face == null) "—" else offsetLabel(zone))
        views.setViewVisibility(offsetId, if (store.showOffset) View.VISIBLE else View.GONE)
        val show = store.showWeather && face != null
        views.setViewVisibility(weatherId, if (show) View.VISIBLE else View.GONE)
        views.setViewVisibility(iconId, if (show) View.VISIBLE else View.GONE)
        views.setViewVisibility(tempId, if (show) View.VISIBLE else View.GONE)
        views.setViewVisibility(condId, if (show) View.VISIBLE else View.GONE)
        views.setViewVisibility(extraId, if (show) View.VISIBLE else View.GONE)
        if (!show || face == null) return
        views.setImageViewResource(iconId, WeatherCode.widgetIcon(face.code, face.isDay))
        views.setTextViewText(tempId, WidgetUpdater.tempText(face, store.celsius, interval))
        views.setTextViewText(condId, WeatherCode.label(face.code))
        val today = face.upToDate().days.firstOrNull()
        val extra = if (today == null) "" else "↑${formatTemp(today.maxC, store.celsius)}  ↓${formatTemp(today.minC, store.celsius)}"
        views.setTextViewText(extraId, extra)
        views.setViewVisibility(extraId, if (extra.isEmpty()) View.GONE else View.VISIBLE)
    }

    private fun cellSize(context: Context, options: android.os.Bundle, lowest: Int): Pair<Int, Int> {
        val minW = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)
        val maxW = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 0)
        val minH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)
        val maxH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0)
        val portrait = context.resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE
        val width = when {
            minW <= 0 -> maxW
            maxW <= 0 -> minW
            portrait -> minW
            else -> maxW
        }.coerceAtLeast(220)
        val height = when {
            minH <= 0 -> maxH
            maxH <= 0 -> minH
            portrait -> maxH
            else -> minH
        }.coerceAtLeast(lowest)
        return width to height
    }

    private fun clock(views: RemoteViews, id: Int, zone: String, use24: Boolean) {
        val pattern = if (use24) "HH:mm" else "h:mm a"
        if (id == R.id.leftDate || id == R.id.rightDate) {
            views.setCharSequence(id, "setFormat12Hour", "EEE, d MMM")
            views.setCharSequence(id, "setFormat24Hour", "EEE, d MMM")
        } else {
            views.setCharSequence(id, "setFormat12Hour", pattern)
            views.setCharSequence(id, "setFormat24Hour", pattern)
        }
        // null возвращает пояс телефона: лаунчер переиспользует View, и прежний пояс иначе остался бы.
        views.setString(id, "setTimeZone", zone.ifBlank { null })
    }

    fun localClock(zone: String, use24: Boolean): String {
        val pattern = if (use24) "HH:mm" else "h:mm a"
        return DateTimeFormatter.ofPattern(pattern, java.util.Locale.getDefault()).format(zoned(zone))
    }

    fun localDate(zone: String): String {
        return DateTimeFormatter.ofPattern("EEE, d MMM", java.util.Locale.getDefault()).format(zoned(zone))
    }

    private fun zoned(zone: String): ZonedDateTime {
        val id = runCatching { if (zone.isBlank()) ZoneId.systemDefault() else ZoneId.of(zone) }
            .getOrDefault(ZoneId.systemDefault())
        return ZonedDateTime.now(id)
    }

    fun offsetLabel(zone: String): String {
        if (zone.isBlank()) return "Местный пояс"
        val there = runCatching { ZoneId.of(zone) }.getOrNull() ?: return "Местный пояс"
        val now = java.time.Instant.now()
        val delta = there.rules.getOffset(now).totalSeconds - ZoneId.systemDefault().rules.getOffset(now).totalSeconds
        if (delta == 0) return "Местный пояс"
        val sign = if (delta > 0) "+" else "−"
        val minutes = abs(delta) / 60
        val hours = minutes / 60
        val rest = minutes % 60
        return if (rest == 0) "$sign$hours ч" else "$sign$hours:${rest.toString().padStart(2, '0')}"
    }

    fun dayWord(zone: String): String {
        val there = runCatching { LocalDate.now(if (zone.isBlank()) ZoneId.systemDefault() else ZoneId.of(zone)) }
            .getOrElse { LocalDate.now() }
        val shift = ChronoUnit.DAYS.between(LocalDate.now(), there)
        return when (shift) {
            0L -> "Сегодня"
            -1L -> "Вчера"
            1L -> "Завтра"
            else -> "Другой день"
        }
    }

    fun color(index: Int, transparency: Int, palette: IntArray): Int {
        val base = palette[index.coerceIn(0, palette.lastIndex)]
        val alpha = ((100 - transparency.coerceIn(0, 80)) * 255 / 100).coerceIn(40, 255)
        return (base and 0x00FFFFFF) or (alpha shl 24)
    }

    private fun paint(views: RemoteViews, id: Int, color: Int, width: Int, height: Int, cards:Boolean, variants: Int) {
        // Память виджета ограничена: делим запас пикселей между размерами, сохраняя пропорции.
        val fit = minOf(1f, kotlin.math.sqrt(1_200_000f / variants / (width.toFloat() * height)))
        val w = (width * fit).roundToInt().coerceAtLeast(8)
        val h = (height * fit).roundToInt().coerceAtLeast(8)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        if (cards) {
            fun shift(n:Int) = android.graphics.Color.argb(color ushr 24,
                (android.graphics.Color.red(color)+n).coerceIn(0,255),
                (android.graphics.Color.green(color)+n).coerceIn(0,255),
                (android.graphics.Color.blue(color)+n).coerceIn(0,255))
            paint.shader = android.graphics.LinearGradient(0f,0f,0f,h.toFloat(),shift(21),shift(-5),android.graphics.Shader.TileMode.CLAMP)
        }
        val radius = if(cards) minOf(w,h)*.10f else minOf(h * 0.12f, 56f * fit)
        canvas.drawRoundRect(0f, 0f, w.toFloat(), h.toFloat(), radius, radius, paint)
        if (cards) {
            paint.shader = null
            paint.style = Paint.Style.STROKE
            paint.color = 0x29FFFFFF
            paint.strokeWidth = 2f * fit.coerceAtLeast(.5f)
            canvas.drawRoundRect(1f,1f,w-1f,h-1f,radius,radius,paint)
        }
        views.setImageViewBitmap(id, bitmap)
    }

    private fun canFetch(context: Context): Boolean {
        if (!isOnline(context)) return false
        if (!WidgetPrefs(context).wifiOnly) return true
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = manager.getNetworkCapabilities(manager.activeNetwork) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }
}
