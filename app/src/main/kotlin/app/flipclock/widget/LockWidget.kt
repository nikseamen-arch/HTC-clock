package app.flipclock.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import app.flipclock.R
import app.flipclock.data.WidgetPrefs
import app.flipclock.ui.ForecastActivity
import app.flipclock.weather.WeatherCode
import app.flipclock.weather.WeatherScheduler
import app.flipclock.weather.formatTemp
import app.flipclock.weather.isOutdated
import app.flipclock.weather.upToDate
import kotlin.concurrent.thread

/**
 * Погода для строки под часами на экране блокировки One UI: 1×1 и 2×1. Объявление — res/xml/lock_*.xml.
 * Своих запросов к сети нет: показывается сохранённая погода города виджета.
 */
abstract class LockWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        runCatching { LockWidget.updateAll(context) }
        runCatching {
            WeatherScheduler.ensure(context)
            WeatherScheduler.arm(context)
            thread(name = "desk-weather", isDaemon = true) { WeatherScheduler.runDesk(context) }
        }
    }

    override fun onDisabled(context: Context) {
        if (!hasAnyWidget(context)) WeatherScheduler.cancel(context)
    }
}

class LockTinyProvider : LockWidgetProvider()

class LockSmallProvider : LockWidgetProvider()

internal val lockProviders = listOf(LockTinyProvider::class.java, LockSmallProvider::class.java)

internal object LockWidget {
    private const val REQUEST = 7_101
    private const val WHITE = 0xFFFFFFFF.toInt()
    private const val OLD = 0x80FFFFFF.toInt()

    fun updateAll(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        lockProviders.forEach { type ->
            val ids = manager.getAppWidgetIds(ComponentName(context, type))
            if (ids.isNotEmpty()) manager.updateAppWidget(ids, views(context, wide = type == LockSmallProvider::class.java))
        }
    }

    fun views(context: Context, wide: Boolean): RemoteViews {
        val prefs = WidgetPrefs(context)
        val snapshot = prefs.citySnapshot(prefs.widgetCityId)?.upToDate()
        // Как и для лаунчера: если замер старше часа, значок берётся из почасового прогноза.
        val late = snapshot != null && System.currentTimeMillis() - snapshot.updatedAtEpochMs > 3_600_000
        val hour = if (late) snapshot?.hours?.firstOrNull() else null
        val color = if (snapshot == null || isOutdated(snapshot.updatedAtEpochMs, prefs.intervalMinutes)) OLD else WHITE
        val code = hour?.code ?: snapshot?.code
        val temp = snapshot?.let { formatTemp(it.tempC, prefs.celsius) } ?: "—°"
        val today = snapshot?.days?.firstOrNull()
        val range = today?.let { "${formatTemp(it.maxC, prefs.celsius)} / ${formatTemp(it.minC, prefs.celsius)}" }
        return RemoteViews(context.packageName, if (wide) R.layout.lock_small else R.layout.lock_tiny).apply {
            setImageViewResource(R.id.lock_icon, WeatherCode.lockIcon(code ?: 3, hour?.isDay ?: snapshot?.isDay ?: true))
            setInt(R.id.lock_icon, "setImageAlpha", color ushr 24)
            setTextViewText(R.id.lock_temp, temp)
            setTextColor(R.id.lock_temp, color)
            if (wide) {
                setViewVisibility(R.id.lock_range, if (range == null) View.GONE else View.VISIBLE)
                setTextViewText(R.id.lock_range, range.orEmpty())
            }
            val spoken = listOfNotNull(snapshot?.city, temp, code?.let(WeatherCode::label), range?.takeIf { wide })
            setContentDescription(R.id.lock_root, spoken.joinToString(", "))
            setOnClickPendingIntent(R.id.lock_root, forecast(context))
        }
    }

    private fun forecast(context: Context): PendingIntent = PendingIntent.getActivity(
        context, REQUEST,
        Intent(context, ForecastActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}
