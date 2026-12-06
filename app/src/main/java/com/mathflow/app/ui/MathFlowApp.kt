package com.mathflow.app.ui

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mathflow.app.data.AppSettings
import com.mathflow.app.data.CalculationDatabase
import com.mathflow.app.data.CalculationEntity
import com.mathflow.app.data.CalculationRecord
import com.mathflow.app.data.CalculationRepository
import com.mathflow.app.data.SettingsRepository
import com.mathflow.app.engine.RegressionResult
import com.mathflow.app.ui.theme.isAmoledTheme
import com.mathflow.app.ui.theme.resolveIsDarkTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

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
    settings: AppSettings
) {
    val scope = rememberCoroutineScope()
    val keyboardController = LocalSoftwareKeyboardController.current
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 3 })
    var allowPagerPreload by remember { mutableStateOf(false) }

    var activeOverlay by remember { mutableStateOf<AppOverlay?>(null) }
    var lastRenderedOverlay by remember { mutableStateOf<AppOverlay?>(null) }
    if (activeOverlay != null) {
        lastRenderedOverlay = activeOverlay
    }
    var navAnimJob by remember { mutableStateOf<Job?>(null) }
    val currentExprHolder = remember { object { var value: String = "" } }

    // Defer Room database creation & multi-page preload off Frame 1 so startup stays fast
    var repository by remember { mutableStateOf<CalculationRepository?>(null) }
    LaunchedEffect(Unit) {
        val repo = withContext(Dispatchers.IO) {
            CalculationRepository(CalculationDatabase.getInstance(appContext).calculationDao())
        }
        repository = repo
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

    LaunchedEffect(pagerState.settledPage) {
        if (activeOverlay == null && pagerState.settledPage != MainTabPage.HISTORY.ordinal) {
            keyboardController?.hide()
        }
    }

    val animateToTab: (Int) -> Unit = remember(pagerState, scope) {
        { targetIndex ->
            val clamped = targetIndex.coerceIn(0, 2)
            if (clamped != MainTabPage.HISTORY.ordinal) keyboardController?.hide()
            navAnimJob?.cancel()
            navAnimJob = scope.launch {
                pagerState.animateScrollToPage(
                    page = clamped,
                    animationSpec = spring(dampingRatio = 0.92f, stiffness = 480f)
                )
            }
        }
    }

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

    BackHandler(enabled = activeOverlay != null || pagerState.currentPage != 0) {
        if (activeOverlay != null) {
            closeTopOverlay()
        } else {
            animateToTab(0)
        }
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
        CompositionLocalProvider(LocalContentColor provides colorScheme.onBackground) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                HorizontalPager(
                    state = pagerState,
                    beyondViewportPageCount = if (allowPagerPreload) 2 else 0,
                    userScrollEnabled = activeOverlay == null,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = 68.dp)
                ) { pageIndex ->
                    when (pageIndex) {
                        MainTabPage.CALCULATOR.ordinal -> CalculatorScreen(
                            historyCount = history.size,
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
                            onOpenGraph = openGraphOverlay,
                            onSetAngleMode = onSetAngleMode,
                            onSaveCalculation = onSaveCalculation
                        )
                        MainTabPage.TOOLS.ordinal -> ToolsHubScreen(
                            onOpenConverter = openConverterOverlay,
                            onOpenStats = openStatsOverlay,
                            onOpenGraph = { openGraphOverlay(currentExprHolder.value) },
                            onSelectTemplate = { tpl ->
                                val next = templateCounter + 1L
                                templateCounter = next
                                pendingTemplate = next to tpl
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
                        pagerProgressProvider = {
                            (pagerState.currentPage + pagerState.currentPageOffsetFraction).coerceIn(0f, 2f)
                        },
                        isDark = isDark,
                        isAmoled = isAmoled,
                        onSelectTab = animateToTab,
                        onScrubToFraction = { frac ->
                            navAnimJob?.cancel()
                            val clamped = frac.coerceIn(0f, 2f)
                            val targetPage = clamped.roundToInt().coerceIn(0, 2)
                            val offset = clamped - targetPage
                            pagerState.scrollToPage(targetPage, offset)
                        },
                        onSettleToTab = animateToTab,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                }

                // Top-level root overlays: completely decoupled from HorizontalPager
                AnimatedVisibility(
                    visible = activeOverlay != null,
                    enter = fadeIn(tween(durationMillis = 160)) +
                        scaleIn(spring(dampingRatio = 1.0f, stiffness = 500f), initialScale = 0.96f),
                    exit = fadeOut(tween(durationMillis = 140)) +
                        scaleOut(spring(dampingRatio = 1.0f, stiffness = 540f), targetScale = 0.96f)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(colorScheme.background)
                    ) {
                        when (val ov = activeOverlay ?: lastRenderedOverlay) {
                            AppOverlay.Settings -> SettingsScreen(
                                settingsRepository = settingsRepository,
                                settings = settings,
                                onBack = closeTopOverlay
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
                            is AppOverlay.Graph -> GraphScreen(
                                expression = ov.expression,
                                angleMode = settings.angleMode,
                                regressionPlot = ov.regressionPlot,
                                onClose = closeTopOverlay
                            )
                            null -> Unit
                        }
                    }
                }
            }
        }
    }
}
