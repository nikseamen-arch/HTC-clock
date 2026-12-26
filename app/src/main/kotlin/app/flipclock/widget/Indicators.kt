package app.flipclock.widget

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.media.AudioManager
import android.provider.AlarmClock
import android.provider.Settings
import android.text.format.DateFormat
import android.util.TypedValue
import android.widget.RemoteViews
import app.flipclock.R
import kotlin.concurrent.thread

/** Ближайший будильник и режим звука в верхних углах крупных часов. Разрешения не нужны. */
internal object Indicators {
    private const val JOB = 74_010
    private const val REFRESH_JOB = 74_020
    private val CLOCKS = setOf("com.sec.android.app.clockpackage", "com.google.android.deskclock", "com.android.deskclock")

    fun bind(context: Context, views: RemoteViews, use24: Boolean) {
        val alarm = clockAlarm(context)
        val label =
            alarm?.let {
                val time = if (use24) "HH:mm" else "h:mm"
                val soon = it - System.currentTimeMillis() < 24 * 3_600_000L
                DateFormat.format(if (soon) time else "EE $time", it)
            } ?: ""
        // Нет будильника в часах: ничего не видно, но нажатие по углу по-прежнему открывает будильники.
        views.setTextViewText(R.id.alarmChip, label)
        views.setTextViewCompoundDrawablesRelative(R.id.alarmChip, if (alarm != null) R.drawable.ind_alarm else 0, 0, 0, 0)

        val quiet =
            context.getSystemService(NotificationManager::class.java).currentInterruptionFilter >
                NotificationManager.INTERRUPTION_FILTER_ALL
        val ringer = context.getSystemService(AudioManager::class.java).ringerMode
        views.setImageViewResource(
            R.id.modeChip,
            when {
                quiet -> R.drawable.ind_dnd
                ringer == AudioManager.RINGER_MODE_SILENT -> R.drawable.ind_mute
                ringer == AudioManager.RINGER_MODE_VIBRATE -> R.drawable.ind_vibrate
                else -> R.drawable.ind_sound
            },
        )

        tap(context, views, R.id.alarmChip, 1, Intent(AlarmClock.ACTION_SHOW_ALARMS))
        val modes = if (quiet) "android.settings.ZEN_MODE_SETTINGS" else Settings.ACTION_SOUND_SETTINGS
        tap(context, views, R.id.modeChip, if (quiet) 2 else 3, Intent(modes))
    }

    /**
     * Время будильника из приложения часов. С доступом через ADB берётся из полного списка. Без него Android отдаёт только
     * ближайший «будильник», а ставить такие могут и другие программы: их записи не показываются.
     */
    private fun clockAlarm(context: Context): Long? {
        AlarmDump.read(context)?.let { all ->
            val now = System.currentTimeMillis()
            return all.filter { it.time > now && isClock(context, it.owner) }.minOfOrNull { it.time }
        }
        val next = context.getSystemService(AlarmManager::class.java).nextAlarmClock ?: return null
        val show = next.showIntent ?: return null
        // Настоящий будильник по нажатию открывает окно часов. Напоминания о сне Samsung и календарь
        // тоже записаны как «будильники», но вместо окна шлют сообщение самому приложению.
        if (Build.VERSION.SDK_INT >= 31 && !show.isActivity) return null
        val owner = show.creatorPackage ?: return null
        return next.triggerTime.takeIf { isClock(context, owner) }
    }

    private fun isClock(context: Context, owner: String) =
        owner in CLOCKS ||
            context.packageManager.queryIntentActivities(Intent(AlarmClock.ACTION_SET_ALARM), 0)
                .any { it.activityInfo.packageName == owner }

    /** Что видно о будильниках: строка для настроек, чтобы понимать, почему значка нет. */
    fun report(context: Context): String {
        if (AlarmDump.read(context) != null) {
            val time = clockAlarm(context)
                ?: return "Доступ через ADB есть: виден весь список, будильников из «Часов» в нём нет."
            return "Доступ через ADB есть: виден весь список, ближайший будильник из «Часов»: " +
                "${DateFormat.format("EE HH:mm", time)}."
        }
        val access =
            if (AlarmDump.granted(context)) " Доступ через ADB выдан, но список прочитать не удалось." else ""
        val next =
            context.getSystemService(AlarmManager::class.java).nextAlarmClock
                ?: return "Android не сообщает ни об одном будильнике.$access"
        val time = DateFormat.format("EE HH:mm", next.triggerTime)
        val owner = next.showIntent?.creatorPackage ?: "не указано"
        val shown = if (clockAlarm(context) != null) "на виджете показан" else "на виджете скрыт: это не будильник из «Часов»"
        return "Ближайший будильник по данным Android: $time, поставило приложение $owner, $shown.$access"
    }

    private fun tap(context: Context, views: RemoteViews, id: Int, code: Int, intent: Intent) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        views.setOnClickPendingIntent(id, PendingIntent.getActivity(context, JOB + code, intent, flags))
    }

    /** Смену звука и «не беспокоить» система не рассылает остановленным приложениям: ждём изменения настроек. */
    fun arm(context: Context) {
        val job = JobInfo.Builder(JOB, ComponentName(context, IndicatorJob::class.java))
        listOf("mode_ringer", "zen_mode").forEach {
            job.addTriggerContentUri(JobInfo.TriggerContentUri(Settings.Global.getUriFor(it), 0))
        }
        job.setTriggerContentUpdateDelay(500).setTriggerContentMaxDelay(3000)
        val scheduler = context.getSystemService(JobScheduler::class.java)
        scheduler.schedule(job.build())
        // Будильник позже ближайшего «будильника» Android ни о чём не сообщает: перечитываем список сами.
        if (AlarmDump.granted(context) && scheduler.getPendingJob(REFRESH_JOB) == null) {
            val refresh = JobInfo.Builder(REFRESH_JOB, ComponentName(context, IndicatorJob::class.java))
            scheduler.schedule(refresh.setPeriodic(15 * 60_000L).build())
        }
    }
}

class IndicatorJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        thread(name = "indicators") {
            runCatching { WidgetUpdater.updateAll(applicationContext) }
            jobFinished(params, false)
            if (hasAnyWidget(applicationContext)) Indicators.arm(applicationContext)
        }
        return true
    }

    override fun onStopJob(params: JobParameters) = false
}

/** Будильник поставили, сняли или он прозвенел. */
class AlarmChangedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED) return
        runCatching { WidgetUpdater.updateAll(context) }
    }
}
