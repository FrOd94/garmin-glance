package com.personal.garminglance.widget

import android.content.Context
import android.os.Build
import androidx.compose.ui.graphics.Color
import androidx.core.content.ContextCompat

data class WidgetColorPalette(
    val background: Color,
    val card: Color,
    val cardBorder: Color,
    val textPrimary: Color,
    val textMuted: Color,
    val sleep: Color,
    val recovery: Color,
    val activity: Color,
    val stress: Color,
    val distance: Color,
    val warning: Color,
    val error: Color,
    val track: Color,
)

object WidgetPaletteProvider {
    val DefaultDark = WidgetColorPalette(
        background = Color(0xFF0A0D14),
        card = Color(0xFF131926),
        cardBorder = Color(0xFF232C40),
        textPrimary = Color(0xFFF4F7FB),
        textMuted = Color(0xFF8B96A8),
        sleep = Color(0xFF8B7CF6),
        recovery = Color(0xFF34D399),
        activity = Color(0xFFFB923C),
        stress = Color(0xFF2DD4BF),
        distance = Color(0xFF38BDF8),
        warning = Color(0xFFF59E0B),
        error = Color(0xFFF87171),
        track = Color(0xFF243044),
    )

    fun resolve(context: Context, useWallpaperColors: Boolean): WidgetColorPalette {
        if (!useWallpaperColors || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return DefaultDark
        }
        return runCatching {
            val bg = Color(ContextCompat.getColor(context, android.R.color.system_neutral1_900))
            val card = Color(ContextCompat.getColor(context, android.R.color.system_neutral1_800))
            val border = Color(ContextCompat.getColor(context, android.R.color.system_neutral2_700))
            val text = Color(ContextCompat.getColor(context, android.R.color.system_neutral1_50))
            val muted = Color(ContextCompat.getColor(context, android.R.color.system_neutral2_300))
            val accent1 = Color(ContextCompat.getColor(context, android.R.color.system_accent1_300))
            val accent2 = Color(ContextCompat.getColor(context, android.R.color.system_accent2_300))
            val accent3 = Color(ContextCompat.getColor(context, android.R.color.system_accent3_300))
            DefaultDark.copy(
                background = bg,
                card = card,
                cardBorder = border,
                textPrimary = text,
                textMuted = muted,
                sleep = accent3,
                recovery = accent1,
                activity = accent2,
                stress = accent1,
                distance = accent2,
                track = border,
            )
        }.getOrDefault(DefaultDark)
    }
}
