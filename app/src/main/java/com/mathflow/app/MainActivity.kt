package com.mathflow.app

import android.content.Intent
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
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mathflow.app.data.AppSettings
import com.mathflow.app.data.CrashReportManager
import com.mathflow.app.data.SettingsRepository
import com.mathflow.app.ui.AppOverlay
import com.mathflow.app.ui.MathFlowApp
import com.mathflow.app.ui.resolveShortcutOverlay
import com.mathflow.app.ui.theme.LocalizedAppContainer
import com.mathflow.app.ui.theme.MathFlowTheme
import com.mathflow.app.ui.theme.resolveIsDarkTheme
import kotlinx.coroutines.delay

private val LIGHT_BAR_SCRIM = AndroidColor.argb(0xE6, 0xFF, 0xFF, 0xFF)
private val DARK_BAR_SCRIM = AndroidColor.argb(0x80, 0x1B, 0x1B, 0x1B)

class MainActivity : ComponentActivity() {
    private var shortcutOverlayRequest by mutableStateOf<Pair<Long, AppOverlay>?>(null)
    private var shortcutRequestSeq = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        var isSettingsLoaded = false
        splashScreen.setKeepOnScreenCondition { !isSettingsLoaded }
        super.onCreate(savedInstanceState)
        CrashReportManager.install(applicationContext)
        handleShortcutIntent(intent)

        val initialSystemDark =
            (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        applyBarStyle(initialSystemDark)

        val settingsRepository = SettingsRepository(applicationContext)

        setContent {
            val loadedSettings by settingsRepository.settings.collectAsStateWithLifecycle(initialValue = null)
            var splashTimedOut by remember { mutableStateOf(false) }

            if (loadedSettings == null) {
                LaunchedEffect(Unit) {
                    delay(120L)
                    splashTimedOut = true
                }
            }

            val settings = loadedSettings ?: AppSettings()
            val settingsReady = loadedSettings != null || splashTimedOut
            val systemDark = isSystemInDarkTheme()
            val isDark = resolveIsDarkTheme(settings.themeMode, systemDark)
            var lastAppliedDark by remember { mutableStateOf(initialSystemDark) }

            LaunchedEffect(settingsReady, isDark) {
                if (settingsReady) {
                    if (lastAppliedDark != isDark) {
                        lastAppliedDark = isDark
                        applyBarStyle(isDark)
                    }
                    isSettingsLoaded = true
                }
            }

            if (settingsReady) {
                LocalizedAppContainer(appLanguageSetting = settings.appLanguage) {
                    MathFlowTheme(settings = settings) {
                        MathFlowApp(
                            appContext = applicationContext,
                            settingsRepository = settingsRepository,
                            settings = settings,
                            shortcutOverlayRequest = shortcutOverlayRequest,
                            onConsumeShortcutOverlay = { shortcutOverlayRequest = null }
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShortcutIntent(intent)
    }

    private fun handleShortcutIntent(intent: Intent?) {
        val overlay = resolveShortcutOverlay(intent?.action) ?: return
        shortcutRequestSeq += 1L
        shortcutOverlayRequest = shortcutRequestSeq to overlay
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
