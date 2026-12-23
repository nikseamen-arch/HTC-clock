package app.flipclock.ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle

class BackProbeActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        startActivity(Intent(this, SettingsActivity::class.java))
        startActivity(
            Intent(this, ForecastActivity::class.java).addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP,
            ),
        )
        finish()
    }
}
