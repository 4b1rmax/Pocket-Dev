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
    // Design v2: light theme now shares the violet/cyan identity with dark
    // (deeper violet for contrast on white), instead of the old orange/blue.
    primary = Color(0xFF7C3AED),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFEDE9FE),
    onPrimaryContainer = Color(0xFF4C1D95),
    secondary = Color(0xFF0891B2),
    onSecondary = Color(0xFFFFFFFF),
    tertiary = Color(0xFF0891B2),
    onTertiary = Color(0xFFFFFFFF),
    background = Color(0xFFF8F7FC),
    onBackground = Color(0xFF1B1826),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1B1826),
    surfaceVariant = Color(0xFFECE9F5),
    onSurfaceVariant = Color(0xFF5E5A75),
    outline = Color(0xFFD9D4E8),
    outlineVariant = Color(0xFFE2DEF0),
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
        typography = PocketTypography,
        shapes = PocketShapes,
        content = content,
    )
}
