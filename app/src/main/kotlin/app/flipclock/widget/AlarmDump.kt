package app.flipclock.widget

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.SystemClock
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** «Будильник» из системного списка: когда и чьё окно открывает. */
internal data class ClockEntry(val time: Long, val owner: String)

/**
 * Полный список будильников. Android отдаёт программе только ближайший; все остальные видны в `dumpsys alarm`, если
 * через ADB выданы DUMP и PACKAGE_USAGE_STATS.
 */
internal object AlarmDump {
    private var at = 0L
    private var cached: List<ClockEntry>? = null

    fun granted(context: Context) =
        listOf(Manifest.permission.DUMP, Manifest.permission.PACKAGE_USAGE_STATS)
            .all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    /** Будильники, открывающие окно; null: прочитать список не получилось. */
    @Synchronized
    fun read(context: Context): List<ClockEntry>? {
        if (!granted(context)) return null
        // Один разбор на все виджеты одного обновления.
        if (at != 0L && SystemClock.elapsedRealtime() - at < 3_000) return cached
        cached = runCatching {
            val process = ProcessBuilder("/system/bin/dumpsys", "alarm").redirectErrorStream(true).start()
            var found: List<ClockEntry>? = null
            val reader = thread(name = "alarm-dump", isDaemon = true) {
                runCatching { process.inputStream.bufferedReader().useLines { found = parse(it) } }
            }
            reader.join(3_000)
            if (!process.waitFor(100, TimeUnit.MILLISECONDS)) process.destroy()
            found
        }.getOrNull()
        at = SystemClock.elapsedRealtime()
        return cached
    }

    /**
     * Разбирает вывод: после строки «Alarm clock:» идут triggerTime и showIntent. Берутся только записи, где showIntent
     * открывает окно (startActivity). null: это не список будильников.
     */
    fun parse(lines: Sequence<String>): List<ClockEntry>? {
        val format = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
        val intent = Regex("""PendingIntentRecord\{\S+ (\S+) startActivity""")
        val out = ArrayList<ClockEntry>()
        var listed = false
        var time = 0L
        for (raw in lines) {
            val line = raw.trim()
            if (line.startsWith("Current Alarm Manager state")) listed = true
            if (line.startsWith("triggerTime=")) {
                time = runCatching { format.parse(line.removePrefix("triggerTime="))!!.time }.getOrDefault(0L)
            } else if (line.startsWith("showIntent=") && time != 0L) {
                intent.find(line)?.let { out.add(ClockEntry(time, it.groupValues[1])) }
                time = 0L
            }
        }
        return out.takeIf { listed }
    }
}
