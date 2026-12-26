package app.flipclock.weather

import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Build
import android.os.Bundle
import app.flipclock.data.WidgetPrefs

/** Свой лаунчер и его сертификат: больше никому погода не отдаётся. */
private const val LAUNCHER = "com.premiumnews.launcher"
private const val LAUNCHER_CERT = "e6bdb2282a588a1355d8584bb4fb5ad87f5cd1d40861bf05744ca5828ec1b443"

/**
 * Текущая погода города виджета для эффектов на рабочем столе лаунчера. Только сохранённые данные, сеть не
 * используется.
 */
class WeatherProvider : ContentProvider() {
    override fun onCreate() = true

    private fun allowed(): Boolean {
        val app = context ?: return false
        val uid = Binder.getCallingUid()
        if (uid == android.os.Process.myUid()) return true
        if (Build.VERSION.SDK_INT < 28) return false
        if (app.packageManager.getPackagesForUid(uid)?.contains(LAUNCHER) != true) return false
        val cert = LAUNCHER_CERT.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        return app.packageManager.hasSigningCertificate(LAUNCHER, cert, PackageManager.CERT_INPUT_SHA256)
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        if (!allowed()) throw SecurityException("Погода доступна только своему лаунчеру")
        val answer = Bundle()
        if (method != "now") return answer
        val prefs = WidgetPrefs(requireNotNull(context))
        val snapshot = prefs.citySnapshot(prefs.widgetCityId)?.upToDate() ?: return answer
        // Если замер старше часа, код и время суток берутся из почасового прогноза.
        val stale = System.currentTimeMillis() - snapshot.updatedAtEpochMs > 3_600_000
        val hour = if (stale) snapshot.hours.firstOrNull() else null
        answer.putInt("code", hour?.code ?: snapshot.code)
        answer.putBoolean("day", hour?.isDay ?: snapshot.isDay)
        answer.putString("city", snapshot.city)
        answer.putFloat("wind", snapshot.windMs.toFloat())
        answer.putInt("wdir", snapshot.windDeg)
        answer.putLong("at", snapshot.updatedAtEpochMs)
        return answer
    }

    override fun getType(uri: Uri): String? = null
    override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
}
