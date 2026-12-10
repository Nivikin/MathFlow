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

private enum class MainTabPage { CALCULATOR, TOOLS, HISTORY }

sealed interface AppOverlay {
    data object Settings : AppOverlay
    data class Graph(
        val expression: String,
        val regressionPlot: RegressionResult? = null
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

    val overlayStack = remember {
        mutableStateListOf<AppOverlay>().apply {
            shortcutOverlayRequest?.second?.let { add(it) }
        }
    }
    val activeOverlay: AppOverlay? = overlayStack.lastOrNull()
    var lastRenderedOverlay by remember { mutableStateOf<AppOverlay?>(shortcutOverlayRequest?.second) }
    if (activeOverlay != null) {
        lastRenderedOverlay = activeOverlay
    }
    fun pushOverlay(ov: AppOverlay) {
        keyboardController?.hide()
        if (overlayStack.lastOrNull() != ov) {
            overlayStack.add(ov)
        }
    }
    fun clearOverlays() {
        keyboardController?.hide()
        overlayStack.clear()
    }
    LaunchedEffect(shortcutOverlayRequest?.first) {
        val req = shortcutOverlayRequest ?: return@LaunchedEffect
        clearOverlays()
        overlayStack.add(req.second)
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

    val openSettingsOverlay = remember { { pushOverlay(AppOverlay.Settings) } }
    val openStatsOverlay = remember { { pushOverlay(AppOverlay.StatsRegression) } }
    val openConverterOverlay = remember { { pushOverlay(AppOverlay.Converter) } }
    val openFinanceOverlay = remember { { pushOverlay(AppOverlay.Finance) } }
    val openGeometry3DOverlay = remember { { pushOverlay(AppOverlay.Geometry3D) } }
    val openVariablesOverlay = remember { { pushOverlay(AppOverlay.Variables) } }
    val openScannerOverlay = remember { { pushOverlay(AppOverlay.Scanner) } }
    val openAdvancedAnalysisOverlay = remember { { pushOverlay(AppOverlay.AdvancedAnalysis) } }
    val openTrigCircleOverlay = remember { { pushOverlay(AppOverlay.TrigCircle) } }
    val openLiveSheetOverlay = remember { { pushOverlay(AppOverlay.LiveSheet) } }
    val openSurface3DOverlay = remember { { pushOverlay(AppOverlay.Surface3D) } }
    val openBitwiseOverlay = remember { { pushOverlay(AppOverlay.Bitwise) } }
    val openGeometry2DOverlay = remember { { pushOverlay(AppOverlay.Geometry2D) } }
    val openGraphOverlay: (String) -> Unit = remember {
        { expr ->
            val cleanExpr = expr.ifBlank { currentExprHolder.value.ifBlank { "x^2" } }
            pushOverlay(AppOverlay.Graph(expression = cleanExpr))
        }
    }

    val closeTopOverlay: () -> Unit = remember {
        {
            keyboardController?.hide()
            if (overlayStack.isNotEmpty()) {
                overlayStack.removeAt(overlayStack.lastIndex)
            }
        }
    }

    fun insertToCalculatorAndClose(valTxt: String) {
        clearOverlays()
        insertCounter += 1L
        pendingInsert = insertCounter to valTxt
        if (pagerState.currentPage != 0) animateToTab(0)
    }

    val onConsumeRestore = remember { { pendingRestore = null } }
    val onConsumePendingInsert = remember { { pendingInsert = null } }
    val onConsumeTemplate = remember { { pendingTemplate = null } }
    val onSetAngleMode: (String) -> Unit = remember(settingsRepository, scope) {
        { value -> scope.launch { settingsRepository.setAngleMode(value) } }
    }
    val onSetNumberFormatMode: (String) -> Unit = remember(settingsRepository, scope) {
        { value -> scope.launch { settingsRepository.setNumberFormatMode(value) } }
    }
    val onSetMemoryValue: (String) -> Unit = remember(settingsRepository, scope) {
        { value -> scope.launch { settingsRepository.setMemoryValue(value) } }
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
    val liquidPalette = rememberLiquidVisualPalette(isDark = isDark, isAmoled = isAmoled)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colorScheme.background)
    ) {
        CompositionLocalProvider(
            LocalContentColor provides colorScheme.onBackground,
            LocalHapticsEnabled provides settings.hapticsEnabled,
            LocalReduceMotion provides reduceMotion,
            LocalLiquidPalette provides liquidPalette
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                val useCompactRail = maxHeight < 480.dp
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
                    Row(modifier = Modifier.fillMaxSize()) {
                        if (useCompactRail && activeOverlay == null) {
                            NavigationRail(
                                modifier = Modifier
                                    .width(64.dp)
                                    .fillMaxHeight(),
                                containerColor = colorScheme.surface
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxHeight(),
                                    verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    listOf(
                                        Triple(0, R.drawable.ic_calculate, "Кальк."),
                                        Triple(1, R.drawable.ic_tools, "Студия"),
                                        Triple(2, R.drawable.ic_history, "История")
                                    ).forEach { (idx, iconRes, label) ->
                                        NavigationRailItem(
                                            selected = pagerState.currentPage == idx,
                                            onClick = { animateToTab(idx) },
                                            icon = {
                                                Icon(
                                                    painter = painterResource(iconRes),
                                                    contentDescription = label,
                                                    modifier = Modifier.size(22.dp)
                                                )
                                            },
                                            label = {
                                                Text(
                                                    text = label,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    maxLines = 1
                                                )
                                            }
                                        )
                                    }
                                }
                            }
                        }
                        HorizontalPager(
                            state = pagerState,
                            beyondViewportPageCount = if (allowPagerPreload) 2 else 0,
                            userScrollEnabled = activeOverlay == null && !calculatorScrubbing && !calculatorHistoryLock,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .padding(bottom = if (useCompactRail) 0.dp else 68.dp)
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
                                pushOverlay(AppOverlay.SolutionSteps(exprText, resText, stepsList))
                            },
                            userVariables = userVariables,
                            onSaveVariable = { variable ->
                                scope.launch { userVariableRepository.saveVariable(variable) }
                            },
                            onOpenVariables = openVariablesOverlay,
                            onSetAngleMode = onSetAngleMode,
                            onSetNumberFormatMode = onSetNumberFormatMode,
                            onSetMemoryValue = onSetMemoryValue,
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
                                if (entry.angleMode == "DEG" || entry.angleMode == "RAD" || entry.angleMode == "GRAD") {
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
                    }

                    if (!useCompactRail && activeOverlay == null) {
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
                                    clearOverlays()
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
                                onInsertResult = ::insertToCalculatorAndClose
                            )
                            AppOverlay.Finance -> FinanceScreen(
                                decimalSeparator = settings.decimalSeparatorChar,
                                onClose = closeTopOverlay,
                                onInsertResult = ::insertToCalculatorAndClose
                            )
                            AppOverlay.Geometry3D -> Geometry3DScreen(
                                angleMode = settings.angleMode,
                                precision = settings.precision,
                                decimalSeparator = settings.decimalSeparatorChar,
                                onClose = closeTopOverlay,
                                onInsertResult = ::insertToCalculatorAndClose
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
                                onInsertVariable = ::insertToCalculatorAndClose,
                                onClose = closeTopOverlay
                            )
                            AppOverlay.Scanner -> CameraScanScreen(
                                angleMode = settings.angleMode,
                                precision = settings.precision,
                                decimalSeparator = settings.decimalSeparatorChar,
                                onClose = closeTopOverlay,
                                onSendToCalculator = { scannedExpr, isAlgebra ->
                                    clearOverlays()
                                    val nextNonce = restoreCounter + 1L
                                    restoreCounter = nextNonce
                                    pendingRestore = RestoredCalculation(
                                        nonce = nextNonce,
                                        expression = scannedExpr,
                                        calculationType = if (isAlgebra) "ALGEBRA" else "BASIC",
                                        encodedDocument = null
                                    )
                                    if (pagerState.currentPage != 0) animateToTab(0)
                                },
                                onOpenGraph = { scannedExpr ->
                                    pushOverlay(AppOverlay.Graph(expression = scannedExpr))
                                }
                            )
                            AppOverlay.TrigCircle -> TrigUnitCircleScreen(
                                angleMode = settings.angleMode,
                                decimalSeparator = settings.decimalSeparatorChar,
                                onInsertResult = ::insertToCalculatorAndClose,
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
                                    onInsertResult = ::insertToCalculatorAndClose,
                                    onClose = closeTopOverlay
                                )
                            }
                            AppOverlay.Surface3D -> Surface3DScreen(
                                angleMode = settings.angleMode,
                                decimalSeparator = settings.decimalSeparatorChar,
                                onClose = closeTopOverlay
                            )
                            AppOverlay.Bitwise -> BitwiseCalculatorScreen(
                                onInsertResult = ::insertToCalculatorAndClose,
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
