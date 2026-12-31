package com.example.llegadadelbebe.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

object ThemeModes {
    const val SYSTEM = "SYSTEM"
    const val LIGHT = "LIGHT"
    const val AMOLED_DARK = "AMOLED_DARK"
}

@Composable
fun LlegadaDelBebeTheme(
    themeMode: String = ThemeModes.SYSTEM,
    darkTheme: Boolean = when (themeMode) {
        ThemeModes.LIGHT -> false
        ThemeModes.AMOLED_DARK -> true
        else -> isSystemInDarkTheme()
    },
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) BabyBoyAmoledDarkColorScheme else BabyBoyLightColorScheme
    val maternalColors = if (darkTheme) DarkMaternalColors else LightMaternalColors

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !darkTheme
            controller.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    CompositionLocalProvider(LocalMaternalColors provides maternalColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content
        )
    }
}
