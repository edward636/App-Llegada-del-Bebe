package com.example.llegadadelbebe

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.example.llegadadelbebe.core.storage.LocalPreferences
import com.example.llegadadelbebe.presentation.splash.MaternalSplashOverlay
import com.example.llegadadelbebe.ui.theme.LlegadaDelBebeTheme
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)

        // Optimización Display Cutout para Oppo Reno 12F (ColorOS) y Redmi Note 13 Pro+ (HyperOS)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }

        val localPreferences = LocalPreferences(this)

        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }

        setContent {
            var themeMode by remember { mutableStateOf(localPreferences.getThemeMode()) }
            val babyName = remember { localPreferences.getBabyName() }
            var showBrandSplash by remember { mutableStateOf(true) }

            LaunchedEffect(Unit) {
                delay(1350L)
                showBrandSplash = false
            }

            LlegadaDelBebeTheme(themeMode = themeMode) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        MainNavigation(
                            currentThemeMode = themeMode,
                            onThemeModeChanged = { newMode ->
                                themeMode = newMode
                                localPreferences.saveThemeMode(newMode)
                            }
                        )
                        MaternalSplashOverlay(
                            babyName = babyName,
                            visible = showBrandSplash
                        )
                    }
                }
            }
        }
    }
}
