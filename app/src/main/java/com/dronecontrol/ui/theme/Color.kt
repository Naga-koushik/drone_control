package com.dronecontrol.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * DroneControl design tokens.
 *
 * Surfaces are separated by tone, never by borders:
 *   background  <  surface  <  surfaceRaised        (sunken is for wells / tracks)
 * One accent colour for interaction; green / amber / red are reserved for status.
 */
@Immutable
data class GcsColors(
    val background: Color,
    val surface: Color,
    val surfaceRaised: Color,
    val surfaceSunken: Color,
    val divider: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val accent: Color,
    val onAccent: Color,
    val success: Color,
    val warning: Color,
    val danger: Color,
    val isDark: Boolean
) {
    val accentSoft: Color get() = accent.copy(alpha = if (isDark) 0.16f else 0.10f)
    val successSoft: Color get() = success.copy(alpha = if (isDark) 0.16f else 0.12f)
    val warningSoft: Color get() = warning.copy(alpha = if (isDark) 0.16f else 0.14f)
    val dangerSoft: Color get() = danger.copy(alpha = if (isDark) 0.16f else 0.10f)
}

val DarkGcsColors = GcsColors(
    background = Color(0xFF0B0C10),
    surface = Color(0xFF15171D),
    surfaceRaised = Color(0xFF1E2129),
    surfaceSunken = Color(0xFF0F1115),
    divider = Color(0xFF262A33),
    textPrimary = Color(0xFFF3F4F6),
    textSecondary = Color(0xFFA3A9B5),
    textMuted = Color(0xFF6B7280),
    accent = Color(0xFF6EA8FE),
    onAccent = Color(0xFF07122A),
    success = Color(0xFF3DD68C),
    warning = Color(0xFFF5B947),
    danger = Color(0xFFFF5F5F),
    isDark = true
)

val LightGcsColors = GcsColors(
    background = Color(0xFFF4F5F7),
    surface = Color(0xFFFFFFFF),
    surfaceRaised = Color(0xFFEFF1F4),
    surfaceSunken = Color(0xFFE8EBEF),
    divider = Color(0xFFE4E7EC),
    textPrimary = Color(0xFF0F1115),
    textSecondary = Color(0xFF4B5260),
    textMuted = Color(0xFF8A919E),
    accent = Color(0xFF2563EB),
    onAccent = Color(0xFFFFFFFF),
    success = Color(0xFF12A15A),
    warning = Color(0xFFC7850A),
    danger = Color(0xFFDC3B3B),
    isDark = false
)

// Attitude indicator
val HorizonSkyTop = Color(0xFF2F6FB3)
val HorizonSkyBottom = Color(0xFF6FA8DC)
val HorizonGroundTop = Color(0xFF8C5E33)
val HorizonGroundBottom = Color(0xFF5A3A1E)
val InstrumentYellow = Color(0xFFFFC940)

val LocalGcsColors = staticCompositionLocalOf { DarkGcsColors }

object GcsTheme {
    val colors: GcsColors
        @Composable
        get() = LocalGcsColors.current
}
