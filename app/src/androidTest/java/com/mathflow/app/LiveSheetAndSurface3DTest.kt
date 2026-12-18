package com.mathflow.app

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mathflow.app.data.AppSettings
import com.mathflow.app.data.LiveSheetEntity
import com.mathflow.app.data.LiveSheetRepository
import com.mathflow.app.ui.LiveSheetScreen
import com.mathflow.app.ui.Surface3DScreen
import com.mathflow.app.ui.theme.LocalLiquidPalette
import com.mathflow.app.ui.theme.LocalizedAppContainer
import com.mathflow.app.ui.theme.MathFlowTheme
import com.mathflow.app.ui.theme.rememberLiquidVisualPalette
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LiveSheetAndSurface3DTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun liveSheet_evaluatesOhmsLawCapitalIAndRendersSheetSwitcher() {
        val ohmLines = listOf(
            "U = 220",
            "I = U / 44"
        )
        val sheet1 = LiveSheetEntity(
            id = 1L,
            title = "Закон Ома",
            linesSerialized = LiveSheetRepository.serializeLines(ohmLines),
            isTemplate = false
        )
        val sheet2 = LiveSheetEntity(
            id = 2L,
            title = "Синус",
            linesSerialized = LiveSheetRepository.serializeLines(listOf("a = 2", "f(x) = a*sin(x)")),
            isTemplate = false
        )

        composeRule.setContent {
            LocalizedAppContainer(appLanguageSetting = "RU") {
                MathFlowTheme(settings = AppSettings(appLanguage = "RU")) {
                    val palette = rememberLiquidVisualPalette(isDark = false, isAmoled = false)
                    CompositionLocalProvider(LocalLiquidPalette provides palette) {
                        LiveSheetScreen(
                            angleMode = "DEG",
                            precision = 8,
                            decimalSeparator = ',',
                            userVariables = emptyMap(),
                            sheets = listOf(sheet1, sheet2),
                            onClose = {}
                        )
                    }
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNode(hasScrollToIndexAction()).performScrollToIndex(1)
        composeRule.waitUntil(timeoutMillis = 8_000) {
            composeRule.onAllNodesWithText("= 5", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
        assertTrue(
            composeRule.onAllNodesWithText("Недопустимый символ", substring = true).fetchSemanticsNodes().isEmpty()
        )
        composeRule.onAllNodesWithText("Синус").onFirst().assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollToIndexAction()).performScrollToIndex(1)
        composeRule.waitUntil(timeoutMillis = 8_000) {
            composeRule.onAllNodesWithText("Открыть 2D", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("Открыть 2D", substring = true).onFirst().assertExists()
    }

    @Test
    fun surface3DScreen_selectsSpherePresetAndEnablesZSliceInEnglish() {
        composeRule.setContent {
            LocalizedAppContainer(appLanguageSetting = "EN") {
                MathFlowTheme(settings = AppSettings(appLanguage = "EN")) {
                    val palette = rememberLiquidVisualPalette(isDark = true, isAmoled = false)
                    CompositionLocalProvider(LocalLiquidPalette provides palette) {
                        Surface3DScreen(
                            angleMode = "RAD",
                            decimalSeparator = '.',
                            onClose = {}
                        )
                    }
                }
            }
        }

        composeRule.onAllNodesWithText("Sphere +").onFirst().performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("Slice z").onFirst().assertIsDisplayed().performClick()
        composeRule.waitUntil(timeoutMillis = 8_000) {
            composeRule.onAllNodesWithText("z₀ =", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("z₀ =", substring = true).onFirst().assertExists()
    }
}
