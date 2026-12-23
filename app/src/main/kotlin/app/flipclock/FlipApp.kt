package app.flipclock

import android.app.Application
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import app.flipclock.weather.WeatherScheduler
import app.flipclock.widget.DeskRefreshReceiver
import app.flipclock.widget.DualUpdater
import app.flipclock.widget.WidgetUpdater
import kotlin.concurrent.thread

class FlipApp : Application() {
    companion object { lateinit var instance: FlipApp }
    private val desk = DeskRefreshReceiver()

    override fun onCreate() {
        super.onCreate()
        instance = this
        WeatherScheduler.ensure(this)
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        val flags = if (Build.VERSION.SDK_INT >= 33) RECEIVER_NOT_EXPORTED else 0
        registerReceiver(desk, filter, flags)
        val networks = getSystemService(ConnectivityManager::class.java)
        networks?.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                thread(name = "desk-weather", isDaemon = true) { WeatherScheduler.runDesk(this@FlipApp) }
            }
        })
        thread(name = "desk-weather", isDaemon = true) { WeatherScheduler.runDesk(this) }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        WidgetUpdater.updateAll(this)
        thread(name = "dual-bind", isDaemon = true) { DualUpdater.bind(this) }
    }
}