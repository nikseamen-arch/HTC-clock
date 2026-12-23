package app.flipclock.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.os.Bundle
import app.flipclock.weather.WeatherScheduler
import kotlin.concurrent.thread

abstract class DualWidgetProvider : AppWidgetProvider() {
    abstract val layout: Int

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetIds.forEach { id ->
            val options = appWidgetManager.getAppWidgetOptions(id)
            appWidgetManager.updateAppWidget(id, DualUpdater.render(context, layout, options))
        }
        thread(name = "dual-refresh", isDaemon = true) { DualUpdater.refresh(context, false) }
    }

    override fun onEnabled(context: Context) {
        WeatherScheduler.ensure(context)
        WeatherScheduler.arm(context)
    }

    override fun onDisabled(context: Context) {
        if (!hasAnyWidget(context)) WeatherScheduler.cancel(context)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle,
    ) {
        appWidgetManager.updateAppWidget(appWidgetId, DualUpdater.render(context, layout, newOptions))
    }
}

internal val dualProviders: List<Class<out DualWidgetProvider>> = listOf(
    DualHalvesProvider::class.java,
    DualCardsProvider::class.java,
    DualRowsProvider::class.java,
    DualStripProvider::class.java,
)

class DualHalvesProvider : DualWidgetProvider() {
    override val layout: Int = app.flipclock.R.layout.widget_dual_halves
}

class DualCardsProvider : DualWidgetProvider() {
    override val layout: Int = app.flipclock.R.layout.widget_dual_cards
}

class DualRowsProvider : DualWidgetProvider() {
    override val layout: Int = app.flipclock.R.layout.widget_dual_rows
}

class DualStripProvider : DualWidgetProvider() {
    override val layout: Int = app.flipclock.R.layout.widget_dual_strip
}
