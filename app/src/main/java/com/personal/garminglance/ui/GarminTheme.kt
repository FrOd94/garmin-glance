package com.personal.garminglance.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object AppColors {
    val Background = Color(0xFF090C12)
    val Surface = Color(0xFF111622)
    val SurfaceElevated = Color(0xFF171E2E)
    val Border = Color(0xFF232C40)
    val TextPrimary = Color(0xFFF4F7FB)
    val TextSecondary = Color(0xFF94A0B4)
    val TextMuted = Color(0xFF6B778D)
    val Sleep = Color(0xFF8B7CF6)
    val Distance = Color(0xFF38BDF8)
    val Steps = Color(0xFF34D399)
    val BatteryMid = Color(0xFFFBBF24)
    val Warning = Color(0xFFF59E0B)
    val Error = Color(0xFFF87171)
}

private val DarkPalette = darkColorScheme(
    primary = AppColors.Distance,
    onPrimary = Color(0xFF05131E),
    secondary = AppColors.Steps,
    onSecondary = Color(0xFF041A12),
    background = AppColors.Background,
    onBackground = AppColors.TextPrimary,
    surface = AppColors.Surface,
    onSurface = AppColors.TextPrimary,
    surfaceVariant = AppColors.SurfaceElevated,
    onSurfaceVariant = AppColors.TextSecondary,
    error = AppColors.Error,
    onError = Color(0xFF240606),
    outline = AppColors.Border,
)

@Composable
fun GarminGlanceTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkPalette,
        content = content,
    )
}
