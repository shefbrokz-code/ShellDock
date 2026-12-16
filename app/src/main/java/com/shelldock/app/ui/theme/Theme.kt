package com.shelldock.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object Palette {
    val Bg = Color(0xFF0B0E14)
    val Surface = Color(0xFF131722)
    val SurfaceHigh = Color(0xFF1A1F2C)
    val SurfaceHighest = Color(0xFF232A3A)
    val Border = Color(0xFF262C3A)
    val Primary = Color(0xFF7AA2F7)
    val Accent = Color(0xFF3DDC97)
    val Danger = Color(0xFFF7768E)
    val Warning = Color(0xFFE0AF68)
    val Text = Color(0xFFE6E9F0)
    val TextDim = Color(0xFF8A93A6)

    val hostColors = listOf(
        Color(0xFF7AA2F7), Color(0xFF3DDC97), Color(0xFFBB9AF7),
        Color(0xFFE0AF68), Color(0xFFF7768E), Color(0xFF7DCFFF),
    )

    fun hostColor(i: Int) = hostColors[((i % hostColors.size) + hostColors.size) % hostColors.size]
}

private val scheme = darkColorScheme(
    primary = Palette.Primary,
    onPrimary = Color(0xFF0B1020),
    primaryContainer = Color(0xFF223154),
    onPrimaryContainer = Color(0xFFD8E3FF),
    secondary = Palette.Accent,
    onSecondary = Color(0xFF04130D),
    secondaryContainer = Color(0xFF15382A),
    onSecondaryContainer = Color(0xFFB7F5DA),
    tertiary = Palette.Warning,
    background = Palette.Bg,
    onBackground = Palette.Text,
    surface = Palette.Bg,
    onSurface = Palette.Text,
    surfaceVariant = Palette.SurfaceHigh,
    onSurfaceVariant = Palette.TextDim,
    surfaceContainerLowest = Color(0xFF080A0F),
    surfaceContainerLow = Color(0xFF10141C),
    surfaceContainer = Palette.Surface,
    surfaceContainerHigh = Palette.SurfaceHigh,
    surfaceContainerHighest = Palette.SurfaceHighest,
    outline = Palette.Border,
    outlineVariant = Color(0xFF1E2430),
    error = Palette.Danger,
    onError = Color(0xFF2A0710),
)

@Composable
fun ShellDockTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, typography = Typography(), content = content)
}
