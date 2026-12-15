package com.mathflow.app.ui

import android.content.Context
import androidx.activity.BackEventCompat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.res.painterResource
import com.mathflow.app.R
import com.mathflow.app.engine.UnitCategory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import com.mathflow.app.ui.components.FullMotionDurationScale
import com.mathflow.app.ui.components.LocalReduceMotion
import com.mathflow.app.ui.components.isReduceMotionEnabled
import com.mathflow.app.ui.scanner.CameraScanScreen
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.roundToInt
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mathflow.app.data.AppSettings
import com.mathflow.app.data.LiveSheetRepository
import com.mathflow.app.data.CalculationDatabase
import com.mathflow.app.data.CalculationEntity
import com.mathflow.app.data.CalculationRecord
import com.mathflow.app.data.CalculationRepository
import com.mathflow.app.data.CrashReportManager
import com.mathflow.app.data.SettingsRepository
import com.mathflow.app.data.UserVariableRepository
import com.mathflow.app.engine.RegressionResult
import com.mathflow.app.engine.SolutionStep
import com.mathflow.app.ui.components.LocalHapticsEnabled
import com.mathflow.app.ui.theme.LocalLiquidPalette
import com.mathflow.app.ui.theme.isAmoledTheme
import com.mathflow.app.ui.theme.rememberLiquidVisualPalette
import com.mathflow.app.ui.theme.resolveIsDarkTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext


import com.mathflow.app.engine.UserVariable
import kotlinx.coroutines.CoroutineScope

@Composable
internal fun OverlayRouter(
    overlay: AppOverlay?,
    appContext: Context,
    scope: CoroutineScope,
    settingsRepository: SettingsRepository,
    userVariableRepository: UserVariableRepository,
    settings: AppSettings,
    userVariables: Map<String, UserVariable>,
    history: List<CalculationEntity>,
    onCloseTopOverlay: () -> Unit,
    onPushOverlay: (AppOverlay) -> Unit,
    onInsertToCalculator: (String) -> Unit,
    onReplayOnboarding: () -> Unit,
    onSendScannedToCalculator: (String, Boolean) -> Unit
) {
    val closeTopOverlay = onCloseTopOverlay
    val pushOverlay = onPushOverlay
    when (val ov = overlay) {
        AppOverlay.Settings -> SettingsScreen(
            settingsRepository = settingsRepository,
            settings = settings,
            onBack = closeTopOverlay,
            onReplayOnboarding = onReplayOnboarding
        )
        AppOverlay.StatsRegression -> StatsRegressionScreen(
            precision = settings.precision,
            decimalSeparator = settings.decimalSeparatorChar,
            onClose = closeTopOverlay,
            onOpenRegressionGraph = { reg ->
                pushOverlay(
                    AppOverlay.Graph(
                        expression = reg.expressionForGraph,
                        regressionPlot = reg
                    )
                )
            }
        )
        AppOverlay.Converter -> ConverterScreen(
            precision = settings.precision,
            decimalSeparator = settings.decimalSeparatorChar,
            initialCategory = UnitCategory.entries.firstOrNull {
                it.name == settings.lastConverterCategory
            } ?: UnitCategory.LENGTH,
            onCategoryChanged = { cat ->
                scope.launch { settingsRepository.setLastConverterCategory(cat.name) }
            },
            onClose = closeTopOverlay,
            onInsertResult = onInsertToCalculator
        )
        AppOverlay.Finance -> FinanceScreen(
            decimalSeparator = settings.decimalSeparatorChar,
            onClose = closeTopOverlay,
            onInsertResult = onInsertToCalculator
        )
        AppOverlay.Geometry3D -> Geometry3DScreen(
            angleMode = settings.angleMode,
            precision = settings.precision,
            decimalSeparator = settings.decimalSeparatorChar,
            onClose = closeTopOverlay,
            onInsertResult = onInsertToCalculator
        )
        AppOverlay.Variables -> VariablesScreen(
            variables = userVariables,
            angleMode = settings.angleMode,
            precision = settings.precision,
            decimalSeparator = settings.decimalSeparatorChar,
            lastAnswer = history.firstOrNull { it.calculationType != "ALGEBRA" }?.result,
            onSaveVariable = { variable ->
                scope.launch { userVariableRepository.saveVariable(variable) }
            },
            onDeleteVariable = { name ->
                scope.launch { userVariableRepository.deleteVariable(name) }
            },
            onClearAll = {
                scope.launch { userVariableRepository.clearAll() }
            },
            onInsertVariable = onInsertToCalculator,
            onClose = closeTopOverlay
        )
        AppOverlay.Scanner -> CameraScanScreen(
            angleMode = settings.angleMode,
            precision = settings.precision,
            decimalSeparator = settings.decimalSeparatorChar,
            onClose = closeTopOverlay,
            onSendToCalculator = onSendScannedToCalculator,
            onOpenGraph = { scannedExpr ->
                pushOverlay(AppOverlay.Graph(expression = scannedExpr))
            }
        )
        AppOverlay.TrigCircle -> TrigUnitCircleScreen(
            angleMode = settings.angleMode,
            decimalSeparator = settings.decimalSeparatorChar,
            onInsertResult = onInsertToCalculator,
            onClose = closeTopOverlay
        )
        AppOverlay.LiveSheet -> {
            val savedSheetLines by settingsRepository.liveSheetLines.collectAsStateWithLifecycle(initialValue = null)
            val liveSheetRepo = remember(appContext) {
                LiveSheetRepository(CalculationDatabase.getInstance(appContext).liveSheetDao())
            }
            val roomSheets by liveSheetRepo.sheets.collectAsStateWithLifecycle(initialValue = emptyList())
            val roomTemplates by liveSheetRepo.templates.collectAsStateWithLifecycle(initialValue = emptyList())
            LaunchedEffect(liveSheetRepo, savedSheetLines) {
                withContext(Dispatchers.IO) {
                    liveSheetRepo.ensureInitializedFromLegacy(savedSheetLines)
                }
            }
            LiveSheetScreen(
                angleMode = settings.angleMode,
                precision = settings.precision,
                decimalSeparator = settings.decimalSeparatorChar,
                userVariables = userVariables,
                sheets = roomSheets,
                userTemplates = roomTemplates,
                initialSavedLines = savedSheetLines,
                onCreateSheet = { title, initLines ->
                    scope.launch(Dispatchers.IO) { liveSheetRepo.createSheet(title, initLines) }
                },
                onUpdateSheetLines = { sheetId, nextLines ->
                    scope.launch(Dispatchers.IO) { liveSheetRepo.updateLines(sheetId, nextLines) }
                },
                onRenameSheet = { sheetId, nextTitle ->
                    scope.launch(Dispatchers.IO) { liveSheetRepo.renameSheet(sheetId, nextTitle) }
                },
                onDeleteSheet = { sheetId ->
                    scope.launch(Dispatchers.IO) { liveSheetRepo.deleteSheet(sheetId) }
                },
                onSaveAsTemplate = { title, tplLines ->
                    scope.launch(Dispatchers.IO) { liveSheetRepo.saveAsTemplate(title, tplLines) }
                },
                onSaveLines = { nextLines ->
                    scope.launch { settingsRepository.setLiveSheetLines(nextLines) }
                },
                onOpenGraph = { graphExpr ->
                    pushOverlay(AppOverlay.Graph(expression = graphExpr))
                },
                onInsertResult = onInsertToCalculator,
                onClose = closeTopOverlay
            )
        }
        AppOverlay.Surface3D -> Surface3DScreen(
            angleMode = settings.angleMode,
            decimalSeparator = settings.decimalSeparatorChar,
            onClose = closeTopOverlay
        )
        AppOverlay.Bitwise -> BitwiseCalculatorScreen(
            onInsertResult = onInsertToCalculator,
            onClose = closeTopOverlay
        )
        AppOverlay.Geometry2D -> InteractiveGeometry2DScreen(
            decimalSeparator = settings.decimalSeparatorChar,
            onOpenSteps = { expr, res, steps ->
                pushOverlay(AppOverlay.SolutionSteps(expr, res, steps))
            },
            onClose = closeTopOverlay
        )
        AppOverlay.AdvancedAnalysis -> AdvancedAnalysisScreen(
            angleMode = settings.angleMode,
            decimalSeparator = settings.decimalSeparatorChar,
            onClose = closeTopOverlay,
            onOpenGraph = { graphExpr ->
                pushOverlay(AppOverlay.Graph(expression = graphExpr))
            },
            onOpenSteps = { exprText, resText, stepsList ->
                pushOverlay(AppOverlay.SolutionSteps(exprText, resText, stepsList))
            }
        )
        is AppOverlay.SolutionSteps -> SolutionStepsScreen(
            expression = ov.expression,
            result = ov.result,
            steps = ov.steps,
            decimalSeparator = settings.decimalSeparatorChar,
            onClose = closeTopOverlay
        )
        is AppOverlay.Graph -> GraphScreen(
            expression = ov.expression,
            angleMode = settings.angleMode,
            regressionPlot = ov.regressionPlot,
            decimalSeparator = settings.decimalSeparatorChar,
            onClose = closeTopOverlay
        )
        null -> Unit
    }
}