package com.mathflow.app

import android.content.res.Configuration
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mathflow.app.data.AppSettings
import com.mathflow.app.data.SettingsRepository
import com.mathflow.app.ui.MathFlowApp
import com.mathflow.app.ui.theme.MathFlowTheme
import com.mathflow.app.ui.theme.resolveIsDarkTheme

private val LIGHT_BAR_SCRIM = AndroidColor.argb(0xE6, 0xFF, 0xFF, 0xFF)
private val DARK_BAR_SCRIM = AndroidColor.argb(0x80, 0x1B, 0x1B, 0x1B)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val initialSystemDark =
            (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        applyBarStyle(initialSystemDark)

        val settingsRepository = SettingsRepository(applicationContext)

        setContent {
            val settings by settingsRepository.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
            val systemDark = isSystemInDarkTheme()
            val isDark = resolveIsDarkTheme(settings.themeMode, systemDark)
            var lastAppliedDark by remember { mutableStateOf(initialSystemDark) }

            LaunchedEffect(isDark) {
                if (lastAppliedDark != isDark) {
                    lastAppliedDark = isDark
                    applyBarStyle(isDark)
                }
            }

            MathFlowTheme(settings = settings) {
                MathFlowApp(
                    appContext = applicationContext,
                    settingsRepository = settingsRepository,
                    settings = settings
                )
            }
        }
    }

    private fun applyBarStyle(isDark: Boolean) {
        if (isDark) {
            enableEdgeToEdge(
                statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
                navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
            )
        } else {
            enableEdgeToEdge(
                statusBarStyle = SystemBarStyle.light(AndroidColor.TRANSPARENT, DARK_BAR_SCRIM),
                navigationBarStyle = SystemBarStyle.light(LIGHT_BAR_SCRIM, DARK_BAR_SCRIM)
            )
        }
    }
}
