package app.flipclock.ui

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.os.Bundle
import android.util.Log
import android.widget.FrameLayout
import android.widget.LinearLayout
import app.flipclock.R
import app.flipclock.widget.SenseWidgetProvider
import app.flipclock.widget.SenseWidgetSmallProvider
import app.flipclock.widget.WidgetUpdater

class WidgetCheckActivity : Activity() {
    private var host: AppWidgetHost? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        setContentView(column)
        inflate("large", R.layout.widget_4x2, column)
        inflate("wide", R.layout.widget_5x2, column)
        inflate("small", R.layout.widget_4x1, column)
        hostWidget(column, ComponentName(this, SenseWidgetProvider::class.java), "host-large")
        hostWidget(column, ComponentName(this, SenseWidgetSmallProvider::class.java), "host-small")
    }

    private fun inflate(name: String, layout: Int, parent: LinearLayout) {
        try {
            val views = WidgetUpdater.create(this, layout)
            val slot = FrameLayout(this)
            parent.addView(slot, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 400))
            views.apply(this, slot)
            logClicks(name, views)
            Log.i(TAG, "inflate-ok $name children=${slot.childCount}")
        } catch (error: Throwable) {
            Log.e(TAG, "inflate-fail $name", error)
        }
    }

    private fun logClicks(name: String, views: android.widget.RemoteViews) {
        val actions = android.widget.RemoteViews::class.java.getDeclaredField("mActions").apply {
            isAccessible = true
        }.get(views) as List<*>
        val clicks = actions.mapNotNull { action ->
            if (action?.javaClass?.simpleName?.contains("Click") != true) return@mapNotNull null
            val id = action.javaClass.superclass?.getDeclaredField("viewId")?.apply { isAccessible = true }?.getInt(action)
                ?: return@mapNotNull action.javaClass.simpleName
            resources.getResourceEntryName(id)
        }
        Log.i(TAG, "clicks $name ${clicks.joinToString(",")}")
    }

    private fun hostWidget(parent: LinearLayout, provider: ComponentName, name: String) {
        try {
            val manager = AppWidgetManager.getInstance(this)
            val widgetHost = host ?: AppWidgetHost(this, 2048).also {
                it.startListening()
                host = it
            }
            val id = widgetHost.allocateAppWidgetId()
            val bound = manager.bindAppWidgetIdIfAllowed(id, provider)
            Log.i(TAG, "bind $name allowed=$bound id=$id")
            if (!bound) return
            val info = manager.getAppWidgetInfo(id) ?: return
            val view: AppWidgetHostView = widgetHost.createView(this, id, info)
            view.setAppWidget(id, info)
            parent.addView(view, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 420))
            Log.i(TAG, "host-ok $name")
        } catch (error: Throwable) {
            Log.e(TAG, "host-fail $name", error)
        }
    }

    private companion object {
        const val TAG = "WidgetCheck"
    }
}
