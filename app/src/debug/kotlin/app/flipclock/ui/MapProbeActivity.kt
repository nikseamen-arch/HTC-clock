package app.flipclock.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier

/** Debug-only full-screen map so the emulator can open tiles without a saved city. */
class MapProbeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val lat = intent.getDoubleExtra("lat", 43.585472)
        val lon = intent.getDoubleExtra("lon", 39.723098)
        setContent {
            FlipTheme {
                PrecipMap(latitude = lat, longitude = lon, modifier = Modifier.fillMaxSize())
            }
        }
    }
}
