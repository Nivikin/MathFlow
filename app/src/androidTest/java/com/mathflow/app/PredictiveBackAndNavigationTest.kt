package com.mathflow.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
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
import com.mathflow.app.ui.theme.MathFlowTheme
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PredictiveBackAndNavigationTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var settingsRepository: SettingsRepository

    @Before
    fun setup() {
        val appContext = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
        settingsRepository = SettingsRepository(appContext)
        runBlocking {
            settingsRepository.setOnboardingCompleted(true)
        }
    }

    @Test
    fun openSettingsOverlay_andReturnCleanlyToCalculator() {
        val appContext = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
        composeRule.setContent {
            val settings = AppSettings()
            MathFlowTheme(settings = settings) {
                MathFlowApp(
                    appContext = appContext,
                    settingsRepository = settingsRepository,
                    settings = settings
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithContentDescription("Настройки").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onAllNodesWithContentDescription("Настройки").onFirst().performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Настройки").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onAllNodesWithText("Настройки").onFirst().assertIsDisplayed()

        composeRule.onAllNodesWithContentDescription("Назад").onFirst().performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("DEG").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onAllNodesWithText("DEG").onFirst().assertIsDisplayed()
    }

    @Test
    fun navigateToolsToGraph2D_andPopOverlay() {
        val appContext = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
        composeRule.setContent {
            val settings = AppSettings()
            MathFlowTheme(settings = settings) {
                MathFlowApp(
                    appContext = appContext,
                    settingsRepository = settingsRepository,
                    settings = settings
                )
            }
        }

        val toolsTabMatcher = hasText("Инструменты") or hasText("Студия")
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodes(toolsTabMatcher).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onAllNodes(toolsTabMatcher).onFirst().performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Графики 2D").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Графики 2D").assertIsDisplayed().performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("График", substring = true).fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onAllNodesWithContentDescription("Назад").onFirst().performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Графики 2D").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Графики 2D").assertIsDisplayed()
    }
}
