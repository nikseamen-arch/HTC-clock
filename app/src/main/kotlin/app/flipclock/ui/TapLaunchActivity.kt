package app.flipclock.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.appwidget.AppWidgetManager
import android.os.Bundle
import app.flipclock.data.WidgetPrefs
import app.flipclock.widget.TapZones

class TapLaunchActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val zone = intent?.getStringExtra(TapZones.EXTRA_ZONE)
        val widgetId = intent?.getIntExtra(TapZones.EXTRA_WIDGET, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        if (zone != null) {
            val prefs = WidgetPrefs(this)
            val stored = if (prefs.hasLook(widgetId)) prefs.look(widgetId).tap(zone) else prefs.tapAction(zone)
            open(zone, stored)
        }
        finish()
    }

    private fun open(zone: String, stored: String?) {
        when (stored) {
            TapZones.NONE -> Unit
            TapZones.FORECAST -> openForecast()
            null -> if (zone == TapZones.WEATHER) openForecast() else Unit
            else -> openComponent(stored)
        }
    }

    private fun openForecast() {
        startActivity(
            Intent(this, ForecastActivity::class.java).addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP,
            ),
        )
    }

    private fun openComponent(flat: String) {
        val component = ComponentName.unflattenFromString(flat)
        if (component == null) {
            missing()
            return
        }
        val launch = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setComponent(component)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (launch.resolveActivity(packageManager) == null) {
            missing()
            return
        }
        try {
            startActivity(launch)
        } catch (_: ActivityNotFoundException) {
            missing()
        }
    }

    private fun missing() {
        startActivity(
            Intent(this, SettingsActivity::class.java)
                .putExtra(TapZones.EXTRA_MISSING, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        )
    }
}
