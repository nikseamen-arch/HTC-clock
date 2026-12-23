package app.flipclock.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Ink = Color(0xFF0B0F16)
val Card = Color(0xFF191F2B)
val Field = Color(0xFF12161E)
val Muted = Color(0xFFAAB3C1)
val Digit = Color(0xFFF4F7F8)
val Accent = Color(0xFFB4E65C)
val AccentStart = Color(0xFFB6DE55)
val AccentEnd = Color(0xFF7EAE24)
val OnAccent = Color(0xFF121A05)

private val Scheme = darkColorScheme(
    primary = Accent,
    onPrimary = OnAccent,
    background = Ink,
    onBackground = Digit,
    surface = Card,
    onSurface = Digit,
    surfaceVariant = Field,
    onSurfaceVariant = Muted,
    outline = Color(0xFF2C3842),
)

@Composable
fun FlipTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, content = content)
}

internal val Effects = androidx.compose.runtime.compositionLocalOf { true }
internal val ToggleEffects = androidx.compose.runtime.compositionLocalOf<() -> Unit> { {} }
internal fun android.content.Context.displaySettings() = getSharedPreferences("display370", 0)
