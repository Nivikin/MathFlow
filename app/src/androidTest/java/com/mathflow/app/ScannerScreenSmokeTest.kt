package com.mathflow.app

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.core.graphics.createBitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mathflow.app.data.AppSettings
import com.mathflow.app.ui.scanner.ScanReviewContent
import com.mathflow.app.ui.scanner.ScannerPermissionView
import com.mathflow.app.ui.theme.LocalLiquidPalette
import com.mathflow.app.ui.theme.LocalizedAppContainer
import com.mathflow.app.ui.theme.MathFlowTheme
import com.mathflow.app.ui.theme.rememberLiquidVisualPalette
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ScannerScreenSmokeTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun scannerPermissionView_rendersCleanCyrillicWithoutMojibake() {
        composeRule.setContent {
            LocalizedAppContainer(appLanguageSetting = "RU") {
                MathFlowTheme(settings = AppSettings(appLanguage = "RU")) {
                    val palette = rememberLiquidVisualPalette(isDark = false, isAmoled = false)
                    CompositionLocalProvider(LocalLiquidPalette provides palette) {
                        ScannerPermissionView(
                            permissionRequested = false,
                            onRequestCamera = {},
                            onPickGallery = {},
                            onClose = {}
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithText("Выбрать фото из галереи").assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithText("Рљ", substring = true).fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithText("Р ", substring = true).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun scanReviewPanel_renders2DPreviewEqualityBadgeAndQuickFixOperatorsInEnglish() {
        val sampleBmp = createBitmap(240, 80)
        composeRule.setContent {
            LocalizedAppContainer(appLanguageSetting = "EN") {
                MathFlowTheme(settings = AppSettings(appLanguage = "EN")) {
                    val palette = rememberLiquidVisualPalette(isDark = true, isAmoled = false)
                    CompositionLocalProvider(LocalLiquidPalette provides palette) {
                        ScanReviewContent(
                            bitmap = sampleBmp,
                            ocrResult = null,
                            editableFormula = "log(5; 25) = 2",
                            onFormulaChange = {},
                            latexText = "\\log_{5}(25) = 2",
                            onLatexChange = {},
                            isProcessing = false,
                            statusError = null,
                            angleMode = "DEG",
                            precision = 8,
                            decimalSeparator = '.',
                            onRetake = {},
                            onCropAndRescan = { _, _, _, _ -> },
                            onRotateAndRescan = {},
                            onInvertAndRescan = {},
                            onPickGallery = {},
                            onClose = {},
                            onSendToCalculator = { _, _ -> },
                            onOpenGraph = {}
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithText("Preview and quick answer").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("True", substring = true).performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithText("+").onFirst().assertExists()
        composeRule.onAllNodesWithText("*").onFirst().assertExists()
        composeRule.onAllNodesWithText("=").onFirst().assertExists()
    }
}
