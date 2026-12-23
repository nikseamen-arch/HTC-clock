package app.flipclock.location

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

object LocationHelper {
    private const val FRESH_MS = 10 * 60 * 1000L
    private const val GPS_WAIT_MS = 8_000L
    private const val NETWORK_WAIT_MS = 12_000L

    fun hasPermission(context: Context): Boolean {
        val coarse = ContextCompat.checkSelfPermission(context, android.Manifest.permission.ACCESS_COARSE_LOCATION)
        val fine = ContextCompat.checkSelfPermission(context, android.Manifest.permission.ACCESS_FINE_LOCATION)
        return coarse == PackageManager.PERMISSION_GRANTED || fine == PackageManager.PERMISSION_GRANTED
    }

    fun hasBackground(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 29) return hasPermission(context)
        return ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.ACCESS_BACKGROUND_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun needsBackgroundRequest(context: Context): Boolean {
        return Build.VERSION.SDK_INT >= 29 && hasPermission(context) && !hasBackground(context)
    }

    suspend fun await(context: Context): Location? = withTimeoutOrNull(GPS_WAIT_MS + NETWORK_WAIT_MS + 2_000) {
        suspendCancellableCoroutine { continuation ->
            request(context) { location ->
                if (continuation.isActive) continuation.resume(location)
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun request(context: Context, onResult: (Location?) -> Unit) {
        if (!hasPermission(context)) {
            onResult(null)
            return
        }
        val manager = context.getSystemService(LocationManager::class.java)
        if (manager == null) {
            onResult(null)
            return
        }
        val fine = ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        val now = System.currentTimeMillis()
        fun enabled(provider: String): Boolean {
            return runCatching { manager.isProviderEnabled(provider) }.getOrDefault(false)
        }
        fun lastOf(provider: String): Location? {
            if (!enabled(provider)) return null
            return runCatching { manager.getLastKnownLocation(provider) }.getOrNull()
        }
        val gpsOn = fine && enabled(LocationManager.GPS_PROVIDER)
        val netOn = enabled(LocationManager.NETWORK_PROVIDER)
        val gps = if (gpsOn) lastOf(LocationManager.GPS_PROVIDER) else null
        val network = if (netOn) lastOf(LocationManager.NETWORK_PROVIDER) else null
        val freshGps = gps?.takeIf { now - it.time in 0..FRESH_MS }
        if (freshGps != null) {
            onResult(freshGps)
            return
        }
        val freshNet = network?.takeIf { now - it.time in 0..FRESH_MS }
        if (!gpsOn && freshNet != null) {
            onResult(freshNet)
            return
        }
        if (!gpsOn && !netOn) {
            onResult(null)
            return
        }
        fun finishNet(fallback: Location?) {
            if (!netOn) {
                onResult(fallback)
                return
            }
            ask(context, manager, LocationManager.NETWORK_PROVIDER, NETWORK_WAIT_MS) { fix ->
                onResult(fix ?: freshNet ?: network ?: fallback)
            }
        }
        if (gpsOn) {
            ask(context, manager, LocationManager.GPS_PROVIDER, GPS_WAIT_MS) { fix ->
                if (fix != null) onResult(fix) else finishNet(gps)
            }
        } else {
            finishNet(null)
        }
    }

    @SuppressLint("MissingPermission")
    private fun ask(
        context: Context,
        manager: LocationManager,
        provider: String,
        waitMs: Long,
        onResult: (Location?) -> Unit,
    ) {
        var done = false
        val main = Handler(Looper.getMainLooper())
        var release: () -> Unit = {}
        fun finish(location: Location?) {
            if (done) return
            done = true
            onResult(location)
        }
        main.postDelayed({
            if (!done) {
                release()
                finish(null)
            }
        }, waitMs)
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                val signal = CancellationSignal()
                release = { signal.cancel() }
                manager.getCurrentLocation(provider, signal, context.mainExecutor) { location ->
                    finish(location)
                }
            } else {
                // До Android 11 остальные методы интерфейса абстрактные: лямбда вызвала бы AbstractMethodError.
                val listener = object : LocationListener {
                    override fun onLocationChanged(location: Location) = finish(location)
                    override fun onProviderEnabled(provider: String) = Unit
                    override fun onProviderDisabled(provider: String) = Unit

                    @Deprecated("Deprecated in Java")
                    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
                }
                release = { manager.removeUpdates(listener) }
                @Suppress("DEPRECATION")
                manager.requestSingleUpdate(provider, listener, Looper.getMainLooper())
            }
        } catch (_: SecurityException) {
            finish(null)
        } catch (_: IllegalArgumentException) {
            finish(null)
        }
    }
}
