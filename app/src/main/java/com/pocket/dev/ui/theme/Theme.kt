package com.pocket.dev.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

val PocketPrimary = Color(0xFF8B5CF6)
val PocketSecondary = Color(0xFF22D3EE)
val PocketOrange = PocketPrimary
val PocketBlue = PocketSecondary
val PocketGreen = PocketSecondary
val PocketBackground = Color(0xFF12101B)
val PocketSurface = Color(0xFF1C1929)
val PocketSurfaceVariant = Color(0xFF252036)
val PocketOutline = Color(0xFFFFFFFF12)

private val DarkColors = darkColorScheme(
    primary = PocketPrimary,
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF3B1F6B),
    onPrimaryContainer = Color(0xFFFFFFFF),
    secondary = PocketSecondary,
    onSecondary = Color(0xFF001F3D),
    tertiary = PocketSecondary,
    onTertiary = Color(0xFF001F3D),
    background = PocketBackground,
    onBackground = Color(0xFFFFFFFF),
    surface = PocketSurface,
    onSurface = Color(0xFFFFFFFF),
    surfaceVariant = PocketSurfaceVariant,
    onSurfaceVariant = Color(0xFFA8A2B8),
    outline = PocketOutline,
    outlineVariant = Color(0xFFFFFFFF12),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFFD85A20),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFE0D2),
    onPrimaryContainer = Color(0xFF451A08),
    secondary = Color(0xFF3366CC),
    onSecondary = Color(0xFFFFFFFF),
    tertiary = Color(0xFF1B8A5A),
    onTertiary = Color(0xFFFFFFFF),
    background = Color(0xFFF6F8FA),
    onBackground = Color(0xFF1F2328),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1F2328),
    surfaceVariant = Color(0xFFEAEFF5),
    onSurfaceVariant = Color(0xFF57606A),
    outline = Color(0xFFD0D7DE),
    outlineVariant = Color(0xFFD8DEE4),
)

enum class AppThemeMode { SYSTEM, DARK, LIGHT }

@Composable
fun PocketTheme(themeMode: AppThemeMode = AppThemeMode.SYSTEM, content: @Composable () -> Unit) {
    val isDark = when (themeMode) {
        AppThemeMode.DARK -> true
        AppThemeMode.LIGHT -> false
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = !isDark
            insetsController.isAppearanceLightNavigationBars = !isDark
        }
    }

    MaterialTheme(
        colorScheme = if (isDark) DarkColors else LightColors,
        content = content,
    )
}
