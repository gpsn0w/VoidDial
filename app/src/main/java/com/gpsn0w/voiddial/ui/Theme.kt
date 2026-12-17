package com.gpsn0w.voiddial.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object VD {
    // Deep graphite with a green tint + mint/emerald accent.
    val Bg = Color(0xFF080B0A)
    val Surface = Color(0xFF101614)
    val Surface2 = Color(0xFF17201C)
    val Outline = Color(0xFF243029)
    val Accent = Color(0xFF3DDC97)
    /** Text/icons placed on a filled Accent surface. */
    val OnAccent = Color(0xFF03140C)
    /** Darker emerald for large filled areas (bubbles, avatars, gradients). */
    val AccentDeep = Color(0xFF0F5C3F)
    val Text = Color(0xFFE7EEEA)
    val Muted = Color(0xFF8A9A92)
    val Green = Color(0xFF22C55E)
    val Red = Color(0xFFEF4444)
    val Amber = Color(0xFFF59E0B)
}

private val scheme = darkColorScheme(
    primary = VD.Accent, onPrimary = VD.OnAccent,
    primaryContainer = VD.AccentDeep, onPrimaryContainer = VD.Text,
    secondary = VD.Muted, onSecondary = VD.Bg,
    background = VD.Bg, onBackground = VD.Text,
    surface = VD.Bg, onSurface = VD.Text,
    surfaceVariant = VD.Surface2, onSurfaceVariant = VD.Muted,
    surfaceContainer = VD.Surface, surfaceContainerHigh = VD.Surface2,
    surfaceContainerHighest = VD.Surface2, surfaceContainerLow = VD.Surface,
    outline = VD.Outline, outlineVariant = VD.Outline,
    error = VD.Red,
)

private val type = Typography(
    displaySmall = TextStyle(fontSize = 34.sp, fontWeight = FontWeight.Light, letterSpacing = 1.sp),
    headlineMedium = TextStyle(fontSize = 28.sp, fontWeight = FontWeight.SemiBold),
    headlineSmall = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.SemiBold),
    titleLarge = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Medium),
    bodyLarge = TextStyle(fontSize = 16.sp),
    bodyMedium = TextStyle(fontSize = 14.sp),
    labelLarge = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.3.sp),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.4.sp),
    labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.6.sp),
)

@Composable
fun VoidTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = scheme, typography = type, content = content)
