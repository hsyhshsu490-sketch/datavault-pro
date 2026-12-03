package com.datavault.pro.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object VaultColors {
    val ObsidianBg = Color(0xFF070B12)
    val SurfaceDark = Color(0xFF0D1422)
    val SurfaceElevated = Color(0xFF131D31)
    val BorderSubtle = Color(0xFF1E2D47)
    val Emerald = Color(0xFF00E59B)
    val EmeraldDim = Color(0xFF064E3B)
    val Cyan = Color(0xFF38BDF8)
    val Violet = Color(0xFFA855F7)
    val Amber = Color(0xFFF59E0B)
    val Rose = Color(0xFFF43F5E)
    val TextPrimary = Color(0xFFF8FAFC)
    val TextSecondary = Color(0xFF94A3B8)
}

private val DarkScheme = darkColorScheme(
    primary = VaultColors.Emerald,
    onPrimary = VaultColors.ObsidianBg,
    secondary = VaultColors.Cyan,
    onSecondary = VaultColors.ObsidianBg,
    tertiary = VaultColors.Violet,
    background = VaultColors.ObsidianBg,
    onBackground = VaultColors.TextPrimary,
    surface = VaultColors.SurfaceDark,
    onSurface = VaultColors.TextPrimary,
    surfaceVariant = VaultColors.SurfaceElevated,
    onSurfaceVariant = VaultColors.TextSecondary,
    error = VaultColors.Rose
)

@Composable
fun DataVaultTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkScheme,
        content = content
    )
}
