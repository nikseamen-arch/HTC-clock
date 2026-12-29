package app.flipclock.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import app.flipclock.R
import app.flipclock.data.WidgetPrefs
import app.flipclock.weather.WeatherScheduler
import kotlin.concurrent.thread

abstract class BaseWidgetProvider : AppWidgetProvider() {
    abstract val layout: Int

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        runCatching { WidgetUpdater.update(context, appWidgetManager, appWidgetIds, layout) }
        runCatching { Indicators.arm(context) }
        runCatching {
            WeatherScheduler.ensure(context)
            WeatherScheduler.arm(context)
            thread(name = "desk-weather", isDaemon = true) { WeatherScheduler.runDesk(context) }
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle,
    ) {
        runCatching { WidgetUpdater.update(context, appWidgetManager, intArrayOf(appWidgetId), layout) }
    }

    override fun onEnabled(context: Context) {
        WeatherScheduler.ensure(context)
        WeatherScheduler.arm(context)
        thread(name = "desk-weather", isDaemon = true) { WeatherScheduler.runDesk(context) }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        val prefs = WidgetPrefs(context)
        appWidgetIds.forEach { prefs.clearLook(it) }
    }

    override fun onDisabled(context: Context) {
        if (!hasAnyWidget(context)) WeatherScheduler.cancel(context)
    }
}

class SenseWidgetProvider : BaseWidgetProvider() {
    override val layout: Int = R.layout.widget_4x2
}

class SenseWidgetWideProvider : BaseWidgetProvider() {
    override val layout: Int = R.layout.widget_5x2
}

class SenseWidgetSixProvider : BaseWidgetProvider() {
    override val layout: Int = R.layout.widget_5x2
}

class SenseWidgetSmallProvider : BaseWidgetProvider() {
    override val layout: Int = R.layout.widget_4x1
}

class MinimalWidgetProvider : BaseWidgetProvider() {
    override val layout: Int = R.layout.widget_minimal
}

class MinimalWidgetWideProvider : BaseWidgetProvider() {
    override val layout: Int = R.layout.widget_minimal
}

class MinimalWidgetSixProvider : BaseWidgetProvider() {
    override val layout: Int = R.layout.widget_minimal
}

/** Обновление погоды общее для обычных и парных виджетов. */
internal fun hasAnyWidget(context: Context): Boolean {
    val manager = AppWidgetManager.getInstance(context)
    val types = widgetKinds.map { it.type } + dualProviders + lockProviders
    return types.any { manager.getAppWidgetIds(ComponentName(context, it)).isNotEmpty() }
}

internal data class WidgetKind(
    val type: Class<out BaseWidgetProvider>,
    val layout: Int,
    val template: String,
    val span: Int,
    val rows: Int,
)

internal val widgetKinds = listOf(
    WidgetKind(SenseWidgetProvider::class.java, R.layout.widget_4x2, "flip", 4, 2),
    WidgetKind(SenseWidgetWideProvider::class.java, R.layout.widget_5x2, "flip", 5, 2),
    WidgetKind(SenseWidgetSixProvider::class.java, R.layout.widget_5x2, "flip", 6, 2),
    WidgetKind(SenseWidgetSmallProvider::class.java, R.layout.widget_4x1, "flip", 4, 1),
    WidgetKind(MinimalWidgetProvider::class.java, R.layout.widget_minimal, "minimal", 4, 2),
    WidgetKind(MinimalWidgetWideProvider::class.java, R.layout.widget_minimal, "minimal", 5, 2),
    WidgetKind(MinimalWidgetSixProvider::class.java, R.layout.widget_minimal, "minimal", 6, 2),
)

internal fun templateForWidget(context: Context, appWidgetId: Int): String {
    return kindForWidget(context, appWidgetId)?.template ?: "flip"
}

internal fun kindForWidget(context: Context, appWidgetId: Int): WidgetKind? {
    if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return null
    val manager = AppWidgetManager.getInstance(context)
    val provider = manager.getAppWidgetInfo(appWidgetId)?.provider
    if (provider != null) {
        widgetKinds.firstOrNull { it.type.name == provider.className }?.let { return it }
    }
    return widgetKinds.firstOrNull { kind ->
        appWidgetId in manager.getAppWidgetIds(ComponentName(context, kind.type))
    }
}
