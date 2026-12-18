package com.mathflow.app

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.mathflow.app.data.AppSettings
import com.mathflow.app.ui.CalculatorKey
import com.mathflow.app.ui.components.LocalReduceMotion
import com.mathflow.app.ui.theme.MathFlowTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class KeyFeedbackTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun rapidTapsCommitOnceEachAndCancelledContactDoesNotCommit() {
        var clicks = 0
        compose.setContent {
            MathFlowTheme(settings = AppSettings()) {
                CalculatorKey("7", Modifier.width(72.dp).testTag("digit"), 54.dp, onClick = { clicks++ })
            }
        }
        compose.onNodeWithTag("digit").performTouchInput {
            repeat(12) {
                click()
                advanceEventTime(25)
            }
            down(center)
            cancel()
            click()
        }
        compose.runOnIdle { assertEquals(13, clicks) }
    }

    @Test
    fun repeatKeySupportsSingleAccessibilityClickAndTouchWithReducedMotion() {
        var clicks = 0
        var repeats = 0
        compose.setContent {
            MathFlowTheme(settings = AppSettings()) {
                CompositionLocalProvider(LocalReduceMotion provides true) {
                    CalculatorKey(
                        "⌫", Modifier.width(72.dp).testTag("delete"), 54.dp,
                        onClick = { clicks++ }, onRepeatPress = { repeats++ }
                    )
                }
            }
        }
        val key = compose.onNodeWithTag("delete")
        key.performClick()
        key.performTouchInput { click() }
        compose.runOnIdle {
            assertEquals(2, clicks)
            assertEquals(0, repeats)
        }
    }
}
