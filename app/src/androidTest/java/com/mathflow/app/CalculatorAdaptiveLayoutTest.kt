package com.mathflow.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mathflow.app.data.AppSettings
import com.mathflow.app.ui.CalculatorScreen
import com.mathflow.app.ui.theme.LocalLiquidPalette
import com.mathflow.app.ui.theme.MathFlowTheme
import com.mathflow.app.ui.theme.rememberLiquidVisualPalette
import org.junit.Assert.assertEquals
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
                            historyCount = 0,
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
                            historyCount = 0,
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
                            historyCount = 0,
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
}
