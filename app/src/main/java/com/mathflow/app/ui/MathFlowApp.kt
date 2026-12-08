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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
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
import com.mathflow.app.ui.theme.isAmoledTheme
import com.mathflow.app.ui.theme.resolveIsDarkTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class MainTabPage { CALCULATOR, TOOLS, HISTORY }

sealed interface AppOverlay {
    data object Settings : AppOverlay
    data class Graph(
        val expression: String,
        val regressionPlot: RegressionResult? = null,
        val returnToStats: Boolean = false
    ) : AppOverlay
    data object StatsRegression : AppOverlay
    data object Converter : AppOverlay
    data object Finance : AppOverlay
    data object Geometry3D : AppOverlay
    data object Variables : AppOverlay
    data object Scanner : AppOverlay
    data object AdvancedAnalysis : AppOverlay
    data object TrigCircle : AppOverlay
    data object LiveSheet : AppOverlay
    data object Surface3D : AppOverlay
    data object Bitwise : AppOverlay
    data object Geometry2D : AppOverlay
    data class SolutionSteps(
        val expression: String,
        val result: String,
        val steps: List<SolutionStep>
    ) : AppOverlay
}

data class RestoredCalculation(
    val nonce: Long,
    val expression: String,
    val calculationType: String,
    val encodedDocument: String? = null
)

@Composable
fun MathFlowApp(
    appContext: Context,
    settingsRepository: SettingsRepository,
    settings: AppSettings,
    shortcutOverlayRequest: Pair<Long, AppOverlay>? = null,
    onConsumeShortcutOverlay: () -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    val keyboardController = LocalSoftwareKeyboardController.current
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 3 })
    var allowPagerPreload by remember { mutableStateOf(false) }

    var calculatorScrubbing by remember { mutableStateOf(false) }
    var calculatorHistoryLock by remember { mutableStateOf(false) }
    var replayOnboardingNonce by remember { mutableLongStateOf(0L) }
    var replayOnboardingRequested by remember { mutableStateOf(false) }

    val userVariableRepository = remember(appContext) { UserVariableRepository(appContext) }
    val userVariables by userVariableRepository.variables.collectAsStateWithLifecycle(initialValue = emptyMap())

    var activeOverlay by remember { mutableStateOf<AppOverlay?>(shortcutOverlayRequest?.second) }
    var lastRenderedOverlay by remember { mutableStateOf<AppOverlay?>(shortcutOverlayRequest?.second) }
    if (activeOverlay != null) {
        lastRenderedOverlay = activeOverlay
    }
    LaunchedEffect(shortcutOverlayRequest?.first) {
        val req = shortcutOverlayRequest ?: return@LaunchedEffect
        keyboardController?.hide()
        activeOverlay = req.second
        onConsumeShortcutOverlay()
    }
    val currentExprHolder = remember { object { var value: String = "" } }
    val pagerNavigator = remember(pagerState, scope, keyboardController) {
        LiquidPagerNavigator(
            pagerState = pagerState,
            scope = scope,
            onBeforeNavigate = { targetPage ->
                if (targetPage != MainTabPage.HISTORY.ordinal) {
                    keyboardController?.hide()
                }
            }
        )
    }

    // Defer Room database creation & multi-page preload off Frame 1 so startup stays fast
    var repository by remember { mutableStateOf<CalculationRepository?>(null) }
    var pendingCrashReport by remember { mutableStateOf<String?>(null) }
    var crashPromptDismissed by remember { mutableStateOf(false) }
    val uiContext = LocalContext.current

    LaunchedEffect(Unit) {
        val repo = withContext(Dispatchers.IO) {
            CalculationRepository(CalculationDatabase.getInstance(appContext).calculationDao())
        }
        repository = repo
        val crash = withContext(Dispatchers.IO) {
            CrashReportManager.readPendingReport(appContext)
        }
        pendingCrashReport = crash
        delay(500L)
        allowPagerPreload = true
    }

    val historyFlow = remember(repository) {
        repository?.observeHistory() ?: flowOf(emptyList<CalculationEntity>())
    }
    val history by historyFlow.collectAsStateWithLifecycle(initialValue = emptyList())

    var restoreCounter by remember { mutableLongStateOf(0L) }
    var pendingRestore by remember { mutableStateOf<RestoredCalculation?>(null) }
    var insertCounter by remember { mutableLongStateOf(0L) }
    var pendingInsert by remember { mutableStateOf<Pair<Long, String>?>(null) }
    var templateCounter by remember { mutableLongStateOf(0L) }
    var pendingTemplate by remember { mutableStateOf<Pair<Long, QuickToolTemplate>?>(null) }

    val onboardingActive = (replayOnboardingRequested || !settings.hasCompletedOnboarding) &&
        activeOverlay == null &&
        pagerState.currentPage == 0 &&
        pendingRestore == null &&
        pendingTemplate == null

    LaunchedEffect(pagerState.settledPage) {
        if (activeOverlay == null && pagerState.settledPage != MainTabPage.HISTORY.ordinal) {
            keyboardController?.hide()
        }
    }

    val animateToTab: (Int) -> Unit = pagerNavigator::animateToTab

    val openSettingsOverlay = remember {
        {
            keyboardController?.hide()
            activeOverlay = AppOverlay.Settings
        }
    }
    val openStatsOverlay = remember {
        {
            keyboardController?.hide()
            activeOverlay = AppOverlay.StatsRegression
        }
    }
    val openConverterOverlay = remember {
        {
            keyboardController?.hide()
            activeOverlay = AppOverlay.Converter
        }
    }
    val openFinanceOverlay = remember {
        {
            keyboardController?.hide()
            activeOverlay = AppOverlay.Finance
        }
    }
    val openGeometry3DOverlay = remember {
        {
            keyboardController?.hide()
            activeOverlay = AppOverlay.Geometry3D
        }
    }
    val openVariablesOverlay = remember {
        {
            keyboardController?.hide()
            activeOverlay = AppOverlay.Variables
        }
    }
    val openScannerOverlay = remember {
        {
            keyboardController?.hide()
            activeOverlay = AppOverlay.Scanner
        }
    }
    val openAdvancedAnalysisOverlay = remember {
        {
            keyboardController?.hide()
            activeOverlay = AppOverlay.AdvancedAnalysis
        }
    }
    val openTrigCircleOverlay = remember {
        {
            keyboardController?.hide()
            activeOverlay = AppOverlay.TrigCircle
        }
    }
    val openLiveSheetOverlay = remember {
        {
            keyboardController?.hide()
            activeOverlay = AppOverlay.LiveSheet
        }
    }
    val openSurface3DOverlay = remember {
        {
            keyboardController?.hide()
            activeOverlay = AppOverlay.Surface3D
        }
    }
    val openBitwiseOverlay = remember {
        {
            keyboardController?.hide()
            activeOverlay = AppOverlay.Bitwise
        }
    }
    val openGeometry2DOverlay = remember {
        {
            keyboardController?.hide()
            activeOverlay = AppOverlay.Geometry2D
        }
    }
    val openGraphOverlay: (String) -> Unit = remember {
        { expr ->
            keyboardController?.hide()
            val cleanExpr = expr.ifBlank { currentExprHolder.value.ifBlank { "x^2" } }
            activeOverlay = AppOverlay.Graph(expression = cleanExpr)
        }
    }

    val closeTopOverlay: () -> Unit = remember {
        {
            keyboardController?.hide()
            when (val ov = activeOverlay) {
                is AppOverlay.Graph -> {
                    activeOverlay = if (ov.returnToStats) AppOverlay.StatsRegression else null
                }
                else -> activeOverlay = null
            }
        }
    }

    val onConsumeRestore = remember { { pendingRestore = null } }
    val onConsumePendingInsert = remember { { pendingInsert = null } }
    val onConsumeTemplate = remember { { pendingTemplate = null } }
    val onSetAngleMode: (String) -> Unit = remember(settingsRepository, scope) {
        { value -> scope.launch { settingsRepository.setAngleMode(value) } }
    }
    val onSaveCalculation: (CalculationRecord) -> Unit = remember(appContext, scope) {
        { record ->
            scope.launch(Dispatchers.IO) {
                val repo = repository ?: CalculationRepository(
                    CalculationDatabase.getInstance(appContext).calculationDao()
                ).also { repository = it }
                repo.save(
                    record.expression,
                    record.result,
                    record.angleMode,
                    record.decimalResult,
                    record.calculationType,
                    record.encodedDocument
                )
            }
        }
    }

    val reduceMotion = remember(uiContext) { isReduceMotionEnabled(uiContext) }
    val predictiveProgressAnim = remember { Animatable(0f) }
    var predictiveEdge by remember { mutableIntStateOf(BackEventCompat.EDGE_LEFT) }

    LaunchedEffect(activeOverlay) {
        if (activeOverlay != null) {
            predictiveProgressAnim.snapTo(0f)
        } else {
            delay(250L)
            predictiveProgressAnim.snapTo(0f)
        }
    }

    PredictiveBackHandler(enabled = activeOverlay != null) { backFlow ->
        try {
            backFlow.collect { backEvent ->
                predictiveEdge = backEvent.swipeEdge
                predictiveProgressAnim.snapTo(backEvent.progress.coerceIn(0f, 1f))
            }
            closeTopOverlay()
        } catch (ce: CancellationException) {
            if (activeOverlay != null) {
                scope.launch(FullMotionDurationScale) {
                    predictiveProgressAnim.animateTo(
                        targetValue = 0f,
                        animationSpec = if (reduceMotion) snap() else spring(dampingRatio = 0.94f, stiffness = 460f)
                    )
                }
            }
            throw ce
        }
    }

    BackHandler(enabled = activeOverlay == null && pagerState.currentPage != 0) {
        animateToTab(0)
    }

    val overlayTransitionAnim = remember { Animatable(if (activeOverlay != null) 1f else 0f) }
    var isOverlayMounted by remember { mutableStateOf(activeOverlay != null) }
    LaunchedEffect(activeOverlay != null, reduceMotion) {
        if (activeOverlay != null) {
            isOverlayMounted = true
            if (reduceMotion) {
                overlayTransitionAnim.snapTo(1f)
            } else {
                withContext(FullMotionDurationScale) {
                    overlayTransitionAnim.animateTo(
                        targetValue = 1f,
                        animationSpec = spring(dampingRatio = 0.92f, stiffness = 430f)
                    )
                }
            }
        } else {
            if (reduceMotion) {
                overlayTransitionAnim.snapTo(0f)
            } else {
                withContext(FullMotionDurationScale) {
                    overlayTransitionAnim.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing)
                    )
                }
            }
            isOverlayMounted = false
        }
    }
    fun currentParallaxDepth(): Float = if (reduceMotion) {
        0f
    } else {
        (overlayTransitionAnim.value * (1f - predictiveProgressAnim.value * 0.85f)).coerceIn(0f, 1f)
    }

    val colorScheme = MaterialTheme.colorScheme
    val systemDark = isSystemInDarkTheme()
    val isDark = resolveIsDarkTheme(settings.themeMode, systemDark)
    val isAmoled = isAmoledTheme(settings.themeMode)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colorScheme.background)
    ) {
        CompositionLocalProvider(
            LocalContentColor provides colorScheme.onBackground,
            LocalHapticsEnabled provides settings.hapticsEnabled,
            LocalReduceMotion provides reduceMotion
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            translationX = -size.width * 0.08f * currentParallaxDepth()
                        }
                        .drawWithContent {
                            drawContent()
                            val depth = currentParallaxDepth()
                            if (depth > 0.005f) {
                                drawRect(Color.Black.copy(alpha = 0.22f * depth))
                            }
                        }
                ) {
                    HorizontalPager(
                        state = pagerState,
                        beyondViewportPageCount = if (allowPagerPreload) 2 else 0,
                        userScrollEnabled = activeOverlay == null && !calculatorScrubbing && !calculatorHistoryLock,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = 68.dp)
                    ) { pageIndex ->
                    when (pageIndex) {
                        MainTabPage.CALCULATOR.ordinal -> CalculatorScreen(
                            historyCount = history.size,
                            recentHistory = history.take(6),
                            lastHistoryAnswer = history.firstOrNull { it.calculationType != "ALGEBRA" }?.result,
                            settings = settings,
                            restoredCalculation = pendingRestore,
                            onConsumeRestore = onConsumeRestore,
                            pendingInsert = pendingInsert,
                            onConsumePendingInsert = onConsumePendingInsert,
                            pendingTemplate = pendingTemplate,
                            onConsumeTemplate = onConsumeTemplate,
                            onExpressionUpdated = { currentExprHolder.value = it },
                            onOpenSettings = openSettingsOverlay,
                            onOpenScanner = openScannerOverlay,
                            onOpenGraph = openGraphOverlay,
                            onOpenSolutionSteps = { exprText, resText, stepsList ->
                                keyboardController?.hide()
                                activeOverlay = AppOverlay.SolutionSteps(exprText, resText, stepsList)
                            },
                            userVariables = userVariables,
                            onSaveVariable = { variable ->
                                scope.launch { userVariableRepository.saveVariable(variable) }
                            },
                            onOpenVariables = openVariablesOverlay,
                            onSetAngleMode = onSetAngleMode,
                            onSaveCalculation = onSaveCalculation,
                            onScrubbingChanged = { calculatorScrubbing = it },
                            onHistoryGestureLockChanged = { calculatorHistoryLock = it },
                            onboardingActive = onboardingActive,
                            onboardingReplayNonce = replayOnboardingNonce,
                            onCompleteOnboarding = {
                                replayOnboardingRequested = false
                                scope.launch { settingsRepository.setOnboardingCompleted(true) }
                            }
                        )
                        MainTabPage.TOOLS.ordinal -> ToolsHubScreen(
                            variableCount = userVariables.size,
                            onOpenVariables = openVariablesOverlay,
                            onOpenScanner = openScannerOverlay,
                            onOpenConverter = openConverterOverlay,
                            onOpenFinance = openFinanceOverlay,
                            onOpenGeometry3D = openGeometry3DOverlay,
                            onOpenStats = openStatsOverlay,
                            onOpenAdvancedAnalysis = openAdvancedAnalysisOverlay,
                            onOpenTrigCircle = openTrigCircleOverlay,
                            onOpenLiveSheet = openLiveSheetOverlay,
                            onOpenSurface3D = openSurface3DOverlay,
                            onOpenBitwise = openBitwiseOverlay,
                            onOpenGeometry2D = openGeometry2DOverlay,
                            onOpenGraph = { openGraphOverlay(currentExprHolder.value) },
                            onSelectTemplate = { tpl ->
                                val next = templateCounter + 1L
                                templateCounter = next
                                pendingTemplate = next to tpl
                                animateToTab(0)
                            },
                            onInsertExpression = { exprTxt ->
                                insertCounter += 1L
                                pendingInsert = insertCounter to exprTxt
                                animateToTab(0)
                            },
                            onOpenSettings = openSettingsOverlay
                        )
                        else -> HistoryScreen(
                            items = history,
                            decimalSeparator = settings.decimalSeparatorChar,
                            onOpenCalculator = { animateToTab(0) },
                            onSelectEntry = { entry ->
                                val nextNonce = restoreCounter + 1L
                                restoreCounter = nextNonce
                                pendingRestore = RestoredCalculation(
                                    nonce = nextNonce,
                                    expression = entry.expression,
                                    calculationType = entry.calculationType,
                                    encodedDocument = entry.encodedDocument
                                )
                                if (entry.angleMode == "DEG" || entry.angleMode == "RAD") {
                                    scope.launch { settingsRepository.setAngleMode(entry.angleMode) }
                                }
                                animateToTab(0)
                            },
                            onOpenSettings = openSettingsOverlay,
                            onClear = { scope.launch { repository?.clear() } },
                            onDelete = { id -> scope.launch { repository?.delete(id) } },
                            onToggleFavorite = { id, favorite -> scope.launch { repository?.setFavorite(id, favorite) } }
                        )
                    }
                }

                if (activeOverlay == null) {
                    LiquidGlassNavBar(
                        navigator = pagerNavigator,
                        isDark = isDark,
                        isAmoled = isAmoled,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                }
                }

                // Top-level root overlays: One UI horizontal slide + live Predictive Back (FullMotionDurationScale, 0 recompositions)
                if (isOverlayMounted || activeOverlay != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val enterT = overlayTransitionAnim.value.coerceIn(0f, 1f)
                                val backProgress = if (reduceMotion) 0f else predictiveProgressAnim.value
                                val swipeDir = if (predictiveEdge == BackEventCompat.EDGE_RIGHT) -1f else 1f
                                val s = 1f - 0.10f * backProgress
                                scaleX = s
                                scaleY = s
                                translationX = (1f - enterT) * size.width * 0.28f + swipeDir * size.width * 0.08f * backProgress
                                alpha = (enterT * 1.15f).coerceIn(0f, 1f)
                                if (backProgress > 0.005f) {
                                    shape = RoundedCornerShape((24f * backProgress).dp)
                                    clip = true
                                } else {
                                    clip = false
                                }
                            }
                            .background(colorScheme.background)
                            .imePadding()
                    ) {
                        when (val ov = activeOverlay ?: lastRenderedOverlay) {
                            AppOverlay.Settings -> SettingsScreen(
                                settingsRepository = settingsRepository,
                                settings = settings,
                                onBack = closeTopOverlay,
                                onReplayOnboarding = {
                                    activeOverlay = null
                                    replayOnboardingNonce += 1L
                                    replayOnboardingRequested = true
                                    scope.launch {
                                        settingsRepository.setOnboardingCompleted(false)
                                    }
                                    if (pagerState.currentPage != 0) animateToTab(0)
                                }
                            )
                            AppOverlay.StatsRegression -> StatsRegressionScreen(
                                precision = settings.precision,
                                decimalSeparator = settings.decimalSeparatorChar,
                                onClose = closeTopOverlay,
                                onOpenRegressionGraph = { reg ->
                                    keyboardController?.hide()
                                    activeOverlay = AppOverlay.Graph(
                                        expression = reg.expressionForGraph,
                                        regressionPlot = reg,
                                        returnToStats = true
                                    )
                                }
                            )
                            AppOverlay.Converter -> ConverterScreen(
                                precision = settings.precision,
                                decimalSeparator = settings.decimalSeparatorChar,
                                onClose = closeTopOverlay,
                                onInsertResult = { valTxt ->
                                    keyboardController?.hide()
                                    insertCounter += 1L
                                    pendingInsert = insertCounter to valTxt
                                    activeOverlay = null
                                    if (pagerState.currentPage != 0) animateToTab(0)
                                }
                            )
                            AppOverlay.Finance -> FinanceScreen(
                                decimalSeparator = settings.decimalSeparatorChar,
                                onClose = closeTopOverlay,
                                onInsertResult = { valTxt ->
                                    keyboardController?.hide()
                                    insertCounter += 1L
                                    pendingInsert = insertCounter to valTxt
                                    activeOverlay = null
                                    if (pagerState.currentPage != 0) animateToTab(0)
                                }
                            )
                            AppOverlay.Geometry3D -> Geometry3DScreen(
                                angleMode = settings.angleMode,
                                precision = settings.precision,
                                decimalSeparator = settings.decimalSeparatorChar,
                                onClose = closeTopOverlay,
                                onInsertResult = { valTxt ->
                                    keyboardController?.hide()
                                    insertCounter += 1L
                                    pendingInsert = insertCounter to valTxt
                                    activeOverlay = null
                                    if (pagerState.currentPage != 0) animateToTab(0)
                                }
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
                                onInsertVariable = { name ->
                                    keyboardController?.hide()
                                    insertCounter += 1L
                                    pendingInsert = insertCounter to name
                                    activeOverlay = null
                                    if (pagerState.currentPage != 0) animateToTab(0)
                                },
                                onClose = closeTopOverlay
                            )
                            AppOverlay.Scanner -> CameraScanScreen(
                                angleMode = settings.angleMode,
                                precision = settings.precision,
                                decimalSeparator = settings.decimalSeparatorChar,
                                onClose = closeTopOverlay,
                                onSendToCalculator = { scannedExpr, isAlgebra ->
                                    keyboardController?.hide()
                                    val nextNonce = restoreCounter + 1L
                                    restoreCounter = nextNonce
                                    pendingRestore = RestoredCalculation(
                                        nonce = nextNonce,
                                        expression = scannedExpr,
                                        calculationType = if (isAlgebra) "ALGEBRA" else "BASIC",
                                        encodedDocument = null
                                    )
                                    activeOverlay = null
                                    if (pagerState.currentPage != 0) animateToTab(0)
                                },
                                onOpenGraph = { scannedExpr ->
                                    keyboardController?.hide()
                                    activeOverlay = AppOverlay.Graph(expression = scannedExpr)
                                }
                            )
                            AppOverlay.TrigCircle -> TrigUnitCircleScreen(
                                angleMode = settings.angleMode,
                                decimalSeparator = settings.decimalSeparatorChar,
                                onInsertResult = { valTxt ->
                                    keyboardController?.hide()
                                    insertCounter += 1L
                                    pendingInsert = insertCounter to valTxt
                                    activeOverlay = null
                                    if (pagerState.currentPage != 0) animateToTab(0)
                                },
                                onClose = closeTopOverlay
                            )
                            AppOverlay.LiveSheet -> {
                                val savedSheetLines by settingsRepository.liveSheetLines.collectAsStateWithLifecycle(initialValue = null)
                                LiveSheetScreen(
                                    angleMode = settings.angleMode,
                                    precision = settings.precision,
                                    decimalSeparator = settings.decimalSeparatorChar,
                                    userVariables = userVariables,
                                    initialSavedLines = savedSheetLines,
                                    onSaveLines = { nextLines ->
                                        scope.launch { settingsRepository.setLiveSheetLines(nextLines) }
                                    },
                                    onOpenGraph = { graphExpr ->
                                        keyboardController?.hide()
                                        activeOverlay = AppOverlay.Graph(expression = graphExpr)
                                    },
                                    onInsertResult = { valTxt ->
                                        keyboardController?.hide()
                                        insertCounter += 1L
                                        pendingInsert = insertCounter to valTxt
                                        activeOverlay = null
                                        if (pagerState.currentPage != 0) animateToTab(0)
                                    },
                                    onClose = closeTopOverlay
                                )
                            }
                            AppOverlay.Surface3D -> Surface3DScreen(
                                angleMode = settings.angleMode,
                                decimalSeparator = settings.decimalSeparatorChar,
                                onClose = closeTopOverlay
                            )
                            AppOverlay.Bitwise -> BitwiseCalculatorScreen(
                                onInsertResult = { valTxt ->
                                    keyboardController?.hide()
                                    insertCounter += 1L
                                    pendingInsert = insertCounter to valTxt
                                    activeOverlay = null
                                    if (pagerState.currentPage != 0) animateToTab(0)
                                },
                                onClose = closeTopOverlay
                            )
                            AppOverlay.Geometry2D -> InteractiveGeometry2DScreen(
                                decimalSeparator = settings.decimalSeparatorChar,
                                onOpenSteps = { expr, res, steps ->
                                    activeOverlay = AppOverlay.SolutionSteps(expr, res, steps)
                                },
                                onClose = closeTopOverlay
                            )
                            AppOverlay.AdvancedAnalysis -> AdvancedAnalysisScreen(
                                angleMode = settings.angleMode,
                                decimalSeparator = settings.decimalSeparatorChar,
                                onClose = closeTopOverlay,
                                onOpenGraph = { graphExpr ->
                                    keyboardController?.hide()
                                    activeOverlay = AppOverlay.Graph(expression = graphExpr)
                                },
                                onOpenSteps = { exprText, resText, stepsList ->
                                    keyboardController?.hide()
                                    activeOverlay = AppOverlay.SolutionSteps(exprText, resText, stepsList)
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
                }

                val crashText = pendingCrashReport
                if (crashText != null && !crashPromptDismissed) {
                    AlertDialog(
                        onDismissRequest = { crashPromptDismissed = true },
                        title = { Text("Обнаружен отчёт о сбое") },
                        text = {
                            Text("В предыдущей сессии произошла ошибка. Можно отправить отчёт разработчику через почту или мессенджер (разрешение на интернет не требуется).")
                        },
                        confirmButton = {
                            TextButton(
                                onClick = {
                                    crashPromptDismissed = true
                                    runCatching {
                                        uiContext.startActivity(CrashReportManager.buildShareIntent(crashText))
                                    }
                                }
                            ) {
                                Text("Отправить отчёт")
                            }
                        },
                        dismissButton = {
                            TextButton(
                                onClick = {
                                    pendingCrashReport = null
                                    crashPromptDismissed = true
                                    scope.launch(Dispatchers.IO) {
                                        CrashReportManager.clearPendingReport(appContext)
                                    }
                                }
                            ) {
                                Text("Удалить")
                            }
                        }
                    )
                }
            }
        }
    }
}
