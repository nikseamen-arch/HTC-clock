package app.flipclock.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.flipclock.weather.WeatherScheduler
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Redraws the widget when the phone wakes, boots, or the refresh alarm fires. */
class DeskRefreshReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val pending = goAsync()
        val ready = CountDownLatch(1)
        thread(name = "desk-weather", isDaemon = true) {
            try {
                android.util.Log.i("DeskRefresh", "onReceive ${intent?.action}")
                WeatherScheduler.runDesk(context)
            } finally {
                ready.countDown()
            }
        }
        // Система ждёт приёмник около 10 секунд, а запрос погоды может идти дольше.
        thread(name = "desk-finish", isDaemon = true) {
            try {
                ready.await(8, TimeUnit.SECONDS)
            } finally {
                pending.finish()
            }
        }
    }
}
