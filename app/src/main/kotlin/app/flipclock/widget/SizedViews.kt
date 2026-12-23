package app.flipclock.widget

import android.appwidget.AppWidgetManager
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.widget.RemoteViews

/**
 * На Android 12+ лаунчер сообщает все размеры виджета (портрет, альбом, оба экрана Fold).
 * Для каждого строится свой вид, и система сама показывает подходящий.
 */
internal fun sizedViews(options: Bundle, build: (Bundle, Int) -> RemoteViews): RemoteViews {
    if (Build.VERSION.SDK_INT >= 31) {
        @Suppress("DEPRECATION")
        val sizes = options.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES)
            .orEmpty()
            .filter { it.width > 0f && it.height > 0f }
            .distinct()
            .take(4)
        if (sizes.isNotEmpty()) {
            val views = sizes.associateWith { size ->
                val one = Bundle(options)
                one.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, size.width.toInt())
                one.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, size.width.toInt())
                one.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, size.height.toInt())
                one.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, size.height.toInt())
                build(one, sizes.size)
            }
            return if (views.size == 1) views.values.first() else RemoteViews(views)
        }
    }
    return build(options, 1)
}
