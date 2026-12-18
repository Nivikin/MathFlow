package com.mathflow.app

import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mathflow.app.data.AppSettings
import com.mathflow.app.data.SettingsRepository
import com.mathflow.app.ui.MathFlowApp
import com.mathflow.app.ui.theme.LocalizedAppContainer
import com.mathflow.app.ui.theme.MathFlowTheme
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PredictiveBackAndNavigationTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var settingsRepository: SettingsRepository

    @Before
    fun setup() {
        val appContext = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
        settingsRepository = SettingsRepository(appContext)
    }

    private fun showCalculator() {
        val appContext = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
        composeRule.setContent {
            val settings = AppSettings(appLanguage = "EN", hasCompletedOnboarding = true)
            LocalizedAppContainer(appLanguageSetting = "EN") {
                MathFlowTheme(settings = settings) {
                    MathFlowApp(
                        appContext = appContext,
                        settingsRepository = settingsRepository,
                        settings = settings
                    )
                }
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithContentDescription("Settings").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun unconfirmedExpressionSurvivesHistoryRoundTrip() {
        showCalculator()
        composeRule.onNodeWithContentDescription("Clear history").assertDoesNotExist()
        listOf("1", "2", "+", "3", "4").forEach { label ->
            composeRule.onAllNodesWithText(label).onFirst().performClick()
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("46").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onAllNodesWithContentDescription("History").onFirst().performClick()
        composeRule.onNodeWithContentDescription("Clear history").assertIsDisplayed()
        composeRule.onAllNodesWithContentDescription("Calculator").onFirst().performClick()
        composeRule.onAllNodesWithText("46").onFirst().assertIsDisplayed()
        composeRule.onAllNodesWithText("5").onFirst().performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("357").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun cancelledBackKeepsSettingsInteractiveForNextGesture() {
        showCalculator()
        composeRule.onAllNodesWithContentDescription("Settings").onFirst().performClick()
        composeRule.onNodeWithText("Settings").assertIsDisplayed()
        val back = composeRule.activity.onBackPressedDispatcher
        repeat(2) { iteration ->
            composeRule.runOnIdle {
                back.dispatchOnBackStarted(BackEventCompat(0f, 200f, 0f, BackEventCompat.EDGE_LEFT))
                back.dispatchOnBackProgressed(BackEventCompat(250f, 200f, 0.65f, BackEventCompat.EDGE_LEFT))
            }
            composeRule.mainClock.advanceTimeBy(64L)
            composeRule.runOnIdle {
                if (iteration == 0) back.dispatchOnBackCancelled() else back.onBackPressed()
            }
            if (iteration == 0) composeRule.onNodeWithText("Settings").assertIsDisplayed()
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Settings").fetchSemanticsNodes().isEmpty()
        }
        composeRule.onAllNodesWithText("7").onFirst().assertIsDisplayed().performClick()
    }

    @Test
    fun openSettingsOverlay_andReturnCleanlyToCalculatorInEnglish() {
        showCalculator()
        composeRule.onAllNodesWithContentDescription("Settings").onFirst().performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Settings").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onAllNodesWithText("Settings").onFirst().assertIsDisplayed()

        composeRule.onAllNodesWithContentDescription("Back").onFirst().performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("DEG").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onAllNodesWithText("DEG").onFirst().assertIsDisplayed()
    }

    @Test
    fun navigateToolsToGraph2D_andPopOverlayInRussian() {
        val appContext = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
        composeRule.setContent {
            val settings = AppSettings(appLanguage = "RU", hasCompletedOnboarding = true)
            LocalizedAppContainer(appLanguageSetting = "RU") {
                MathFlowTheme(settings = settings) {
                    MathFlowApp(
                        appContext = appContext,
                        settingsRepository = settingsRepository,
                        settings = settings
                    )
                }
            }
        }

        // Match the bottom-bar Tools tab specifically (not ToolsHub's off-screen "Студия" header)
        val toolsTabMatcher = hasText("Инструменты")
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodes(toolsTabMatcher).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onAllNodes(toolsTabMatcher).onFirst().performClick()

        composeRule.waitUntil(timeoutMillis = 8_000) {
            runCatching {
                composeRule.onNodeWithText("2D-график").assertIsDisplayed()
            }.isSuccess
        }
        composeRule.onNodeWithText("2D-график").performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("График", substring = true, ignoreCase = true).fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onAllNodesWithContentDescription("Назад").onFirst().performClick()
        composeRule.waitUntil(timeoutMillis = 8_000) {
            runCatching {
                composeRule.onNodeWithText("2D-график").assertIsDisplayed()
            }.isSuccess
        }
        composeRule.onNodeWithText("2D-график").assertIsDisplayed()
    }
}
