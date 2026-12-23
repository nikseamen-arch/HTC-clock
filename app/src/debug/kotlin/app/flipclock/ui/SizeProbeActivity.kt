package app.flipclock.ui

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.io.File
import android.os.Bundle
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import app.flipclock.data.WidgetPrefs
import app.flipclock.widget.WidgetUpdater

class SizeProbeActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val land = intent.getBooleanExtra("land", false)
        requestedOrientation = if (land) {
            ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
        val ready = if (land) {
            resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        } else {
            resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE
        }
        if (!ready) return
        WidgetPrefs(this).use24 = intent.getBooleanExtra("use24", true)
        val density = resources.displayMetrics.density
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#101418"))
            val pad = (12 * density).toInt()
            setPadding(pad, pad, pad, pad)
        }
        setContentView(ScrollView(this).apply { addView(column) })
        if (land) {
            show(column, density, "5x2 landscape", app.flipclock.R.layout.widget_5x2, 280, 420, 120, 180)
            show(column, density, "4x2 landscape", app.flipclock.R.layout.widget_4x2, 180, 360, 100, 160)
        } else {
            show(column, density, "4x2 min", app.flipclock.R.layout.widget_4x2, 250, 512, 110, 110)
            show(column, density, "4x2 max", app.flipclock.R.layout.widget_4x2, 250, 512, 110, 320)
            show(column, density, "5x2", app.flipclock.R.layout.widget_5x2, 320, 640, 110, 160)
            show(column, density, "4x1 min", app.flipclock.R.layout.widget_4x1, 250, 512, 40, 40)
            show(column, density, "4x1 max", app.flipclock.R.layout.widget_4x1, 250, 512, 40, 110)
        }
        val shot = intent.getStringExtra("shot") ?: "probe"
        Handler(Looper.getMainLooper()).postDelayed({
            val width = column.width.coerceAtLeast(1)
            val height = column.height.coerceAtLeast(1)
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            column.draw(Canvas(bitmap))
            val file = File(filesDir, "$shot.png")
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            Log.i("SizeProbe", "saved ${file.absolutePath} ${bitmap.width}x${bitmap.height}")
        }, 700)
    }

    private fun show(
        column: LinearLayout,
        density: Float,
        label: String,
        layout: Int,
        minW: Int,
        maxW: Int,
        minH: Int,
        maxH: Int,
    ) {
        val options = Bundle().apply {
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, minW)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, maxW)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, minH)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, maxH)
        }
        val portrait = resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE
        val width = if (portrait) minW else maxW
        val height = if (portrait) maxH else minH
        column.addView(TextView(this).apply {
            text = "$label  ${width}×${height}dp  шрифт ${"%.1f".format(resources.configuration.fontScale)}"
            setTextColor(Color.WHITE)
            textSize = 13f
        })
        val host = FrameLayout(this)
        column.addView(
            host,
            LinearLayout.LayoutParams((width * density).toInt(), (height * density).toInt()).apply {
                bottomMargin = (16 * density).toInt()
            },
        )
        val rendered = WidgetUpdater.create(this, layout, options).apply(this, host)
        host.addView(
            rendered,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
        )
    }
}
