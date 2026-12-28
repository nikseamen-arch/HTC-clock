package app.flipclock.weather

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.flipclock.data.CityStore
import app.flipclock.data.WidgetPrefs
import app.flipclock.location.LocationHelper
import app.flipclock.widget.DualUpdater
import app.flipclock.widget.WidgetUpdater
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import app.flipclock.widget.DeskRefreshReceiver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

class WeatherWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): ListenableWorker.Result {
        val repository = WeatherRepository(applicationContext)
        val book = app.flipclock.data.CityStore(applicationContext).load()
        if (repository.prefs.followLocation) {
            repository.prefs.place()?.let { saved ->
                if (repository.prefs.herePlace() == null) repository.prefs.saveHere(saved)
            }
        }
        return try {
            withContext(Dispatchers.IO) { DualUpdater.refresh(applicationContext, false) }
            if (repository.prefs.wifiOnly && !onWifi(applicationContext)) {
                WidgetUpdater.updateAll(applicationContext)
                return ListenableWorker.Result.success()
            }
            // Неудача списка городов не должна мешать погоде виджета.
            runCatching {
                withContext(Dispatchers.IO) {
                    repository.refreshCityList(book.cities, inputData.getBoolean(WeatherScheduler.KEY_FORCE, false))
                }
            }
            if (repository.prefs.followLocation && LocationHelper.hasPermission(applicationContext)) {
                val location = LocationHelper.await(applicationContext)
                val saved = repository.prefs.place()
                val moved = location != null && (
                    saved == null ||
                        abs(saved.latitude - location.latitude) > 0.02 ||
                        abs(saved.longitude - location.longitude) > 0.02
                    )
                if (location != null && moved) {
                    runCatching {
                        val place = withContext(Dispatchers.IO) { repository.reverse(location.latitude, location.longitude) }
                        repository.prefs.savePlace(place)
                        repository.prefs.saveHere(place)
                        repository.prefs.remember(place)
                    }
                }
            }
            if (repository.prefs.place() == null) {
                return ListenableWorker.Result.success()
            }
            val force = inputData.getBoolean(WeatherScheduler.KEY_FORCE, false)
            withContext(Dispatchers.IO) { repository.refresh(force = force) }
            WidgetUpdater.updateAll(applicationContext)
            ListenableWorker.Result.success()
        } catch (stopped: CancellationException) {
            throw stopped
        } catch (_: Exception) {
            WidgetUpdater.updateAll(applicationContext)
            if (runAttemptCount >= 4) {
                ListenableWorker.Result.success()
            } else {
                ListenableWorker.Result.retry()
            }
        }
    }
}

object WeatherScheduler {
    private const val PERIODIC = "flipclock-weather-periodic"
    private const val NOW = "flipclock-weather-now"
    private const val STALE = "flipclock-weather-stale"
    private const val ONLINE = "flipclock-weather-online"
    const val KEY_FORCE = "force"
    private const val TICK = "app.flipclock.action.DESK_REFRESH"
    private const val ALARM_REQUEST = 42
    private fun ageLimit(context: Context) = WidgetPrefs(context).intervalMinutes * 60_000L
    private val busy = AtomicBoolean(false)

    fun ensure(context: Context) {
        val prefs = WidgetPrefs(context)
        val minutes = prefs.intervalMinutes.toLong()
        val stamp = minutes.toInt() + if (prefs.wifiOnly) 1000 else 0
        val policy = if (prefs.scheduledMinutes == stamp) {
            ExistingPeriodicWorkPolicy.KEEP
        } else {
            ExistingPeriodicWorkPolicy.UPDATE
        }
        val network = if (prefs.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(network)
            .build()
        val request = PeriodicWorkRequestBuilder<WeatherWorker>(minutes, TimeUnit.MINUTES, 10, TimeUnit.MINUTES)
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(PERIODIC, policy, request)
        prefs.scheduledMinutes = stamp
    }

    fun refreshNow(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = OneTimeWorkRequestBuilder<WeatherWorker>()
            .setInputData(androidx.work.workDataOf(KEY_FORCE to true))
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(NOW, ExistingWorkPolicy.KEEP, request)
    }

    fun refreshWhenOnline(context: Context) {
        val prefs = WidgetPrefs(context)
        val network = if (prefs.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
        val request = OneTimeWorkRequestBuilder<WeatherWorker>()
            .setInputData(androidx.work.workDataOf(KEY_FORCE to false))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(network).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(ONLINE, ExistingWorkPolicy.KEEP, request)
    }

    fun refreshIfStale(context: Context) {
        val prefs = WidgetPrefs(context)
        if (prefs.place() == null) return
        val request = OneTimeWorkRequestBuilder<WeatherWorker>()
            .setInputData(androidx.work.workDataOf(KEY_FORCE to false))
            .setConstraints(
                Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build(),
            )
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(STALE, ExistingWorkPolicy.KEEP, request)
    }

    fun arm(context: Context) {
        val app = context.applicationContext
        val intent = Intent(app, DeskRefreshReceiver::class.java).setAction(TICK)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val pending = PendingIntent.getBroadcast(app, ALARM_REQUEST, intent, flags)
        val alarm = app.getSystemService(AlarmManager::class.java) ?: return
        val updated = WidgetPrefs(app).snapshot()?.updatedAtEpochMs ?: 0L
        val now = System.currentTimeMillis()
        val due = if (updated <= 0L || updated > now) now + ageLimit(app) else if (updated + ageLimit(app) <= now) now + 15 * 60_000L else updated + ageLimit(app)
        alarm.set(AlarmManager.RTC, due, pending)
    }

    fun runDesk(context: Context) {
        if (!busy.compareAndSet(false, true)) return
        val app = context.applicationContext
        try {
            val repository = WeatherRepository(app)
            val prefs = repository.prefs
            val place = prefs.place()
            val snapshot = prefs.snapshot()
            val age = if (snapshot == null) Long.MAX_VALUE else System.currentTimeMillis() - snapshot.updatedAtEpochMs
            val due = place != null && (snapshot == null || age >= ageLimit(app))
            val allowed = place != null && (!prefs.wifiOnly || onWifi(app))
            val online = isOnline(app)
            android.util.Log.i("DeskRefresh", "run place=${place != null} ageMs=$age due=$due allowed=$allowed online=$online")
            if (due && allowed && online) {
                runCatching { repository.refresh(force = false) }
                    .onSuccess { android.util.Log.i("DeskRefresh", "weather refreshed") }
                    .onFailure {
                        android.util.Log.w("DeskRefresh", "weather failed ${it.message}")
                        refreshWhenOnline(app)
                    }
            } else if (due) {
                refreshWhenOnline(app)
            }
            if (online && (!prefs.wifiOnly || onWifi(app))) {
                runCatching {
                    val book = kotlinx.coroutines.runBlocking { CityStore(app).load() }
                    repository.refreshCityList(book.cities, false)
                }
            }
            WidgetUpdater.updateAll(app)
            DualUpdater.refresh(app, false)
        } finally {
            busy.set(false)
            arm(app)
        }
    }

    fun cancel(context: Context) {
        val manager = WorkManager.getInstance(context)
        manager.cancelUniqueWork(PERIODIC)
        manager.cancelUniqueWork(NOW)
        manager.cancelUniqueWork(STALE)
        manager.cancelUniqueWork(ONLINE)
        val app = context.applicationContext
        val intent = Intent(app, DeskRefreshReceiver::class.java).setAction(TICK)
        val pending = PendingIntent.getBroadcast(
            app,
            ALARM_REQUEST,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        app.getSystemService(AlarmManager::class.java)?.cancel(pending)
    }
}

internal fun onWifi(context: Context): Boolean {
    val manager = context.getSystemService(ConnectivityManager::class.java) ?: return false
    val network = manager.activeNetwork ?: return false
    val caps = manager.getNetworkCapabilities(network) ?: return false
    return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
}
