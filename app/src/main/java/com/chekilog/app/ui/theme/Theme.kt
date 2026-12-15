package com.chekilog.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.chekilog.app.data.OshiColorOption

private fun buildLightColorScheme(accent: Color): ColorScheme {
    val onPrimary = if (accent.red * 0.299f + accent.green * 0.587f + accent.blue * 0.114f > 0.68f) {
        Color(0xFF18181B)
    } else {
        Color.White
    }
    return lightColorScheme(
        primary = accent,
        onPrimary = onPrimary,
        primaryContainer = lerp(Color.White, accent, 0.14f),
        onPrimaryContainer = lerp(Color(0xFF111827), accent, 0.45f),
        secondary = lerp(accent, Color(0xFF6366F1), 0.35f),
        onSecondary = Color.White,
        secondaryContainer = lerp(Color.White, accent, 0.09f),
        onSecondaryContainer = Color(0xFF1E293B),
        background = Color(0xFFF8F9FC),
        onBackground = Color(0xFF0F172A),
        surface = Color.White,
        onSurface = Color(0xFF0F172A),
        surfaceVariant = Color(0xFFF1F5F9),
        onSurfaceVariant = Color(0xFF475569),
        outline = Color(0xFFCBD5E1),
        outlineVariant = Color(0xFFE2E8F0)
    )
}

private fun buildDarkColorScheme(accent: Color): ColorScheme {
    val liftedAccent = if (accent == Color(0xFF18181B)) Color(0xFFE4E4E7) else lerp(accent, Color.White, 0.18f)
    val onPrimary = if (liftedAccent.red * 0.299f + liftedAccent.green * 0.587f + liftedAccent.blue * 0.114f > 0.62f) {
        Color(0xFF111218)
    } else {
        Color.White
    }
    return darkColorScheme(
        primary = liftedAccent,
        onPrimary = onPrimary,
        primaryContainer = lerp(Color(0xFF1E202B), liftedAccent, 0.24f),
        onPrimaryContainer = Color(0xFFF8FAFC),
        secondary = lerp(liftedAccent, Color(0xFFA78BFA), 0.35f),
        onSecondary = Color(0xFF111218),
        secondaryContainer = Color(0xFF252836),
        onSecondaryContainer = Color(0xFFE2E8F0),
        background = Color(0xFF0F1117),
        onBackground = Color(0xFFF1F5F9),
        surface = Color(0xFF181A24),
        onSurface = Color(0xFFF1F5F9),
        surfaceVariant = Color(0xFF232635),
        onSurfaceVariant = Color(0xFF94A3B8),
        outline = Color(0xFF3B4058),
        outlineVariant = Color(0xFF2A2D3E)
    )
}

@Composable
fun ChekiLogTheme(
    oshiColor: OshiColorOption,
    themeMode: Int,
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        1 -> false
        2 -> true
        else -> isSystemInDarkTheme()
    }
    val scheme = if (isDark) buildDarkColorScheme(oshiColor.primaryColor) else buildLightColorScheme(oshiColor.primaryColor)

    MaterialTheme(
        colorScheme = scheme,
        content = content
    )
}
