package app.flipclock.ui

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import app.flipclock.weather.WeatherCode

@Composable
fun AnimatedWeatherIcon(
    code: Int,
    isDay: Boolean,
    contentDescription: String?,
    modifier: Modifier = Modifier,
) {
    Image(
        painter = painterResource(WeatherCode.widgetIcon(code, isDay)),
        contentDescription = contentDescription,
        contentScale = ContentScale.Fit,
        modifier = modifier,
    )
}
