package app.flipclock.widget

import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.provider.Settings
import android.widget.RemoteViews
import app.flipclock.R
import kotlin.concurrent.thread

/** Режим звука в верхнем углу крупных часов. Разрешения не нужны. */
internal object Indicators {
    private const val JOB = 74_010

    /** Задание версий 3.89–3.91, перечитывавшее будильники: Android хранит его и после обновления. */
    private const val OLD_JOB = 74_020

    fun bind(context: Context, views: RemoteViews) {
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

        val modes = if (quiet) "android.settings.ZEN_MODE_SETTINGS" else Settings.ACTION_SOUND_SETTINGS
        tap(context, views, R.id.modeChip, if (quiet) 2 else 3, Intent(modes))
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
        scheduler.cancel(OLD_JOB)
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
