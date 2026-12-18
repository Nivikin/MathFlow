package com.mathflow.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mathflow.app.data.AppSettings
import com.mathflow.app.data.SettingsRepository
import com.mathflow.app.ui.CalculatorScreen
import com.mathflow.app.ui.SettingsScreen
import com.mathflow.app.ui.theme.LocalLiquidPalette
import com.mathflow.app.ui.theme.LocalizedAppContainer
import com.mathflow.app.ui.theme.MathFlowTheme
import com.mathflow.app.ui.theme.rememberLiquidVisualPalette
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CalculatorAdaptiveLayoutTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun compactPortrait_showsStatusModesAndCyclesAngleAndFormat() {
        var latestAngle = "DEG"
        var latestFormat = "NORM"

        composeRule.setContent {
            var settings by remember { mutableStateOf(AppSettings()) }
            MathFlowTheme(settings = settings) {
                val palette = rememberLiquidVisualPalette(isDark = false, isAmoled = false)
                CompositionLocalProvider(LocalLiquidPalette provides palette) {
                    Box(modifier = Modifier.size(360.dp, 640.dp)) {
                        CalculatorScreen(
                            settings = settings,
                            onOpenSettings = {},
                            onOpenGraph = {},
                            onSetAngleMode = {
                                latestAngle = it
                                settings = settings.copy(angleMode = it)
                            },
                            onSetNumberFormatMode = {
                                latestFormat = it
                                settings = settings.copy(numberFormatMode = it)
                            },
                            onSaveCalculation = {}
                        )
                    }
                }
            }
        }

        composeRule.onAllNodesWithText("DEG").onFirst().assertIsDisplayed()
        composeRule.onAllNodesWithText("RAD").onFirst().assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals("RAD", latestAngle)
        composeRule.onAllNodesWithText("GRD").onFirst().assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals("GRAD", latestAngle)

        composeRule.onAllNodesWithText("NORM").onFirst().assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals("FIX", latestFormat)

        composeRule.onAllNodesWithText("7").onFirst().assertIsDisplayed()
        composeRule.onAllNodesWithText("=").onFirst().assertIsDisplayed()
    }

    @Test
    fun landscapeTwoPane_rendersDisplayAndPrimaryKeysSimultaneously() {
        composeRule.setContent {
            val settings = AppSettings()
            MathFlowTheme(settings = settings) {
                val palette = rememberLiquidVisualPalette(isDark = true, isAmoled = false)
                CompositionLocalProvider(LocalLiquidPalette provides palette) {
                    Box(modifier = Modifier.requiredSize(720.dp, 360.dp)) {
                        CalculatorScreen(
                            settings = settings,
                            onOpenSettings = {},
                            onOpenGraph = {},
                            onSetAngleMode = {},
                            onSaveCalculation = {}
                        )
                    }
                }
            }
        }

        composeRule.onAllNodesWithText("DEG").onFirst().assertExists()
        composeRule.onAllNodesWithText("NORM").onFirst().assertExists()
        composeRule.onAllNodesWithText("AC").onFirst().assertExists()
        composeRule.onAllNodesWithText("=").onFirst().assertExists()
    }

    @Test
    fun tabletLayout_rendersKeypadAndMemoryIndicator() {
        composeRule.setContent {
            val settings = AppSettings(memoryValue = "42")
            MathFlowTheme(settings = settings) {
                val palette = rememberLiquidVisualPalette(isDark = false, isAmoled = false)
                CompositionLocalProvider(LocalLiquidPalette provides palette) {
                    Box(modifier = Modifier.requiredSize(800.dp, 1080.dp)) {
                        CalculatorScreen(
                            settings = settings,
                            onOpenSettings = {},
                            onOpenGraph = {},
                            onSetAngleMode = {},
                            onSaveCalculation = {}
                        )
                    }
                }
            }
        }

        composeRule.onAllNodesWithText("DEG").onFirst().assertExists()
        composeRule.onAllNodesWithText("M", substring = true).onFirst().assertExists()
        composeRule.onAllNodesWithText("=").onFirst().assertExists()
    }

    @Test
    fun compact360dp_rendersUnclippedButtonsInEnglishAndRussian() {
        var activeLang by mutableStateOf("EN")

        composeRule.setContent {
            val settings = AppSettings(appLanguage = activeLang)
            LocalizedAppContainer(appLanguageSetting = activeLang) {
                MathFlowTheme(settings = settings) {
                    val palette = rememberLiquidVisualPalette(isDark = false, isAmoled = false)
                    CompositionLocalProvider(LocalLiquidPalette provides palette) {
                        Box(modifier = Modifier.size(360.dp, 640.dp)) {
                            CalculatorScreen(
                                settings = settings,
                                onOpenSettings = {},
                                onOpenGraph = {},
                                onSetAngleMode = {},
                                onSaveCalculation = {}
                            )
                        }
                    }
                }
            }
        }

        // Verify EN at 360dp width: controls displayed and inside 360dp bounds
        composeRule.waitForIdle()
        val enMore = composeRule.onAllNodesWithText("More").onFirst().assertIsDisplayed()
        assertTrue(enMore.getUnclippedBoundsInRoot().right <= 361.dp)
        val enEq = composeRule.onAllNodesWithText("=").onFirst().assertIsDisplayed()
        assertTrue(enEq.getUnclippedBoundsInRoot().right <= 361.dp)

        // Instant switch to RU at 360dp width
        composeRule.runOnIdle { activeLang = "RU" }
        composeRule.waitForIdle()
        val ruMore = composeRule.onAllNodesWithText("Ещё").onFirst().assertIsDisplayed()
        assertTrue(ruMore.getUnclippedBoundsInRoot().right <= 361.dp)
        val ruEq = composeRule.onAllNodesWithText("=").onFirst().assertIsDisplayed()
        assertTrue(ruEq.getUnclippedBoundsInRoot().right <= 361.dp)
    }

    @Test
    fun settings360dp_showsLanguageSwitcherAnd15DigitPrecisionInBothLocales() {
        val appContext = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
        val repo = SettingsRepository(appContext)
        val original = runBlocking { repo.settings.first() }
        try {
            runBlocking {
                repo.setAppLanguage("EN")
                repo.setPrecision(8)
            }
            verifyLanguageAndPrecision(repo)
        } finally {
            runBlocking {
                repo.setAppLanguage(original.appLanguage)
                repo.setPrecision(original.precision)
            }
        }
    }

    private fun verifyLanguageAndPrecision(repo: SettingsRepository) {
        composeRule.setContent {
            val settings by repo.settings.collectAsState(initial = AppSettings(appLanguage = "EN"))
            LocalizedAppContainer(appLanguageSetting = settings.appLanguage) {
                MathFlowTheme(settings = settings) {
                    val palette = rememberLiquidVisualPalette(isDark = false, isAmoled = false)
                    CompositionLocalProvider(LocalLiquidPalette provides palette) {
                        Box(modifier = Modifier.size(360.dp, 640.dp)) {
                            SettingsScreen(
                                settingsRepository = repo,
                                settings = settings,
                                onBack = {}
                            )
                        }
                    }
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("Settings").assertIsDisplayed()
        composeRule.onNodeWithText("English").assertIsDisplayed()
        composeRule.onNodeWithText("15").performScrollTo().assertIsDisplayed().performClick()
        runBlocking { withTimeout(5_000) { repo.settings.first { it.precision == 15 } } }
        composeRule.onNodeWithText("15").assertIsSelected()
        composeRule.onNodeWithText("Русский").performScrollTo().assertIsDisplayed().performClick()
        runBlocking { withTimeout(5_000) { repo.settings.first { it.appLanguage == "RU" && it.precision == 15 } } }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Настройки").assertIsDisplayed()
        composeRule.onNodeWithText("15").performScrollTo().assertIsDisplayed().assertIsSelected()
    }
}
