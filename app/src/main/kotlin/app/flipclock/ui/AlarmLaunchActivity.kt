package app.flipclock.ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.AlarmClock

class AlarmLaunchActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val target = listOf(
            Intent(AlarmClock.ACTION_SHOW_ALARMS),
            Intent(AlarmClock.ACTION_SET_ALARM),
        ).firstOrNull { it.resolveActivity(packageManager) != null }
        if (target != null) startActivity(target.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }
}
