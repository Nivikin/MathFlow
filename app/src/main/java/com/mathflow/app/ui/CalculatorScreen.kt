package com.mathflow.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.abs
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import com.mathflow.app.R
import com.mathflow.app.data.AppSettings
import com.mathflow.app.data.CalculationEntity
import com.mathflow.app.data.CalculationRecord
import com.mathflow.app.ui.theme.liquidGlassBorderBrush
import com.mathflow.app.ui.theme.liquidGlassSurfaceColor
import com.mathflow.app.engine.ExpressionStatus
import com.mathflow.app.engine.LimitDirection
import com.mathflow.app.engine.MathDisplayFormatter
import com.mathflow.app.engine.MathResult
import com.mathflow.app.engine.PhysicalConstantSpec
import com.mathflow.app.engine.SmartPasteNormalizer
import com.mathflow.app.engine.SolutionStep
import com.mathflow.app.engine.UserVariable
import com.mathflow.app.engine.solutionSteps
import com.mathflow.app.input.MathFieldSerializer
import com.mathflow.app.input.MathSlotRef
import com.mathflow.app.ui.components.LiquidTogglePill
import kotlinx.coroutines.launch

@Composable
fun CalculatorScreen(
    historyCount: Int,
    recentHistory: List<CalculationEntity> = emptyList(),
    lastHistoryAnswer: String? = null,
    settings: AppSettings,
    restoredCalculation: RestoredCalculation? = null,
    onConsumeRestore: () -> Unit = {},
    pendingInsert: Pair<Long, String>? = null,
    onConsumePendingInsert: () -> Unit = {},
    pendingTemplate: Pair<Long, QuickToolTemplate>? = null,
    onConsumeTemplate: () -> Unit = {},
    onExpressionUpdated: (String) -> Unit = {},
    onOpenSettings: () -> Unit,
    onOpenScanner: () -> Unit = {},
    onOpenGraph: (String) -> Unit,
    onOpenSolutionSteps: (expression: String, result: String, steps: List<SolutionStep>) -> Unit = { _, _, _ -> },
    userVariables: Map<String, UserVariable> = emptyMap(),
    onSaveVariable: (UserVariable) -> Unit = {},
    onOpenVariables: () -> Unit = {},
    onSetAngleMode: (String) -> Unit,
    onSaveCalculation: (CalculationRecord) -> Unit,
    onScrubbingChanged: (Boolean) -> Unit = {},
    onHistoryGestureLockChanged: (Boolean) -> Unit = {},
    onboardingActive: Boolean = false,
    onboardingReplayNonce: Long = 0L,
    onCompleteOnboarding: () -> Unit = {}
) {
    var savedDocumentEncoded by rememberSaveable { mutableStateOf("") }
    val vm = remember { CalculatorViewModel(savedDocumentEncoded) }
    var expandedKeyboardOpen by rememberSaveable { mutableStateOf(false) }
    var expandedTab by rememberSaveable { mutableStateOf(ExpandedKeyboardTab.ANALYSIS) }
    var historyDrawerOpen by rememberSaveable { mutableStateOf(false) }
    var isPullingHistory by remember { mutableStateOf(false) }

    val keyboardController = LocalSoftwareKeyboardController.current
    val context = LocalContext.current
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var equalsPulseNonce by remember { mutableIntStateOf(0) }

    var onboardingStep by rememberSaveable(onboardingActive, onboardingReplayNonce) {
        mutableStateOf(OnboardingStep.LIVE_SCRUB)
    }
    var onboardingStepDone by remember(onboardingActive, onboardingReplayNonce) { mutableStateOf(false) }
    var rootCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var onboardingAnchors by remember { mutableStateOf(OnboardingAnchorBounds()) }
    var baselineExprForStep by remember { mutableStateOf("") }
    var baselineEqualsForStep by remember { mutableIntStateOf(0) }

    LaunchedEffect(onboardingActive, onboardingReplayNonce) {
        if (onboardingActive) {
            expandedKeyboardOpen = false
            historyDrawerOpen = false
            onboardingStep = OnboardingStep.LIVE_SCRUB
            onboardingStepDone = false
            vm.loadOnboardingDemo()
            baselineExprForStep = vm.serializedExpression
        } else {
            vm.setDemoHistorySuppression(false)
        }
    }

    val finishOnboardingCleanly = remember(vm, onCompleteOnboarding) {
        {
            historyDrawerOpen = false
            expandedKeyboardOpen = false
            onboardingStepDone = false
            vm.clearOnboardingDemo()
            onCompleteOnboarding()
        }
    }

    LaunchedEffect(onboardingActive, onboardingStep) {
        if (onboardingActive) {
            onboardingStepDone = false
            baselineExprForStep = vm.serializedExpression
            baselineEqualsForStep = equalsPulseNonce
        }
    }

    LaunchedEffect(onboardingActive, onboardingStep, vm.isScrubbing, vm.serializedExpression) {
        if (onboardingActive && onboardingStep == OnboardingStep.LIVE_SCRUB && !onboardingStepDone) {
            if (vm.isScrubbing || vm.serializedExpression != baselineExprForStep) {
                onboardingStepDone = true
                delay(550L)
                onboardingStep = OnboardingStep.PULL_HISTORY
                onboardingStepDone = false
            }
        }
    }

    LaunchedEffect(onboardingActive, onboardingStep, historyDrawerOpen) {
        if (onboardingActive && onboardingStep == OnboardingStep.PULL_HISTORY && historyDrawerOpen && !onboardingStepDone) {
            onboardingStepDone = true
            delay(550L)
            historyDrawerOpen = false
            onboardingStep = OnboardingStep.MODE_SLIDER
            onboardingStepDone = false
        }
    }

    LaunchedEffect(onboardingActive, onboardingStep, vm.keyboardMode) {
        if (onboardingActive && onboardingStep == OnboardingStep.MODE_SLIDER && vm.keyboardMode != CalculatorKeyboardMode.BASIC && !onboardingStepDone) {
            onboardingStepDone = true
            delay(550L)
            vm.selectMode(CalculatorKeyboardMode.BASIC)
            onboardingStep = OnboardingStep.SOLVE_AND_CHIPS
            onboardingStepDone = false
        }
    }

    LaunchedEffect(onboardingActive, onboardingStep, equalsPulseNonce) {
        if (onboardingActive && onboardingStep == OnboardingStep.SOLVE_AND_CHIPS && equalsPulseNonce > baselineEqualsForStep && !onboardingStepDone) {
            onboardingStepDone = true
            delay(650L)
            finishOnboardingCleanly()
        }
    }

    BackHandler(enabled = historyDrawerOpen || expandedKeyboardOpen) {
        if (historyDrawerOpen) {
            historyDrawerOpen = false
        } else {
            expandedKeyboardOpen = false
        }
    }

    val triggerHaptic: (HapticFeedbackType) -> Unit = remember(settings.hapticsEnabled, haptic) {
        { type -> if (settings.hapticsEnabled) haptic.performHapticFeedback(type) }
    }
    val onLongPressCopy: (String) -> Unit = remember(context, triggerHaptic) {
        { textToCopy ->
            triggerHaptic(HapticFeedbackType.LongPress)
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            clipboard?.setPrimaryClip(ClipData.newPlainText("MathFlow", textToCopy))
        }
    }

    LaunchedEffect(
        settings.angleMode,
        settings.precision,
        settings.decimalSeparatorChar,
        lastHistoryAnswer,
        userVariables
    ) {
        vm.updateEnvironment(settings, lastHistoryAnswer, userVariables)
    }
    SideEffect {
        onExpressionUpdated(vm.serializedExpression)
    }
    LaunchedEffect(vm.encodedDocument) {
        savedDocumentEncoded = vm.encodedDocument
    }
    LaunchedEffect(vm.isScrubbing) {
        onScrubbingChanged(vm.isScrubbing)
        if (vm.isScrubbing && historyDrawerOpen) historyDrawerOpen = false
    }
    LaunchedEffect(historyDrawerOpen, isPullingHistory) {
        onHistoryGestureLockChanged(historyDrawerOpen || isPullingHistory)
    }

    val decSep = settings.decimalSeparatorChar
    val scrubCallbacks = remember(vm, vm.isScrubbing, decSep) {
        NumberScrubCallbacks(
            isScrubbing = vm.isScrubbing,
            decimalSeparator = decSep,
            onBegin = { vm.beginNumberScrub() },
            onUpdate = { path, start, end, next -> vm.updateNumberScrub(path, start, end, next) },
            onEnd = { commit -> vm.endNumberScrub(commit) }
        )
    }

    DisposableEffect(Unit) {
        onDispose { vm.flushPendingRecord(onSaveCalculation) }
    }

    LaunchedEffect(restoredCalculation?.nonce) {
        val restored = restoredCalculation ?: return@LaunchedEffect
        expandedKeyboardOpen = false
        vm.restoreFromHistory(restored)
        onConsumeRestore()
    }

    LaunchedEffect(pendingInsert?.first) {
        val pending = pendingInsert ?: return@LaunchedEffect
        vm.applyInputAfterEquals(isBinaryOperator = false) { it.insertText(pending.second) }
        onConsumePendingInsert()
    }

    LaunchedEffect(pendingTemplate?.first) {
        val tpl = pendingTemplate ?: return@LaunchedEffect
        expandedKeyboardOpen = false
        vm.applyInputAfterEquals(isBinaryOperator = false) { doc ->
            when (tpl.second) {
                QuickToolTemplate.SYSTEM -> doc.insertSystemAtCursor()
                QuickToolTemplate.MATRIX -> doc.insertMatrixAtCursor(2, 2)
                QuickToolTemplate.DERIVATIVE -> doc.insertDerivativeAtCursor()
                QuickToolTemplate.INTEGRAL -> doc.insertIndefiniteIntegralAtCursor()
            }
        }
        onConsumeTemplate()
    }

    LaunchedEffect(Unit) {
        keyboardController?.hide()
        vm.observeAndAutoSave(onSaveCalculation)
    }

    val moveCursor: (List<MathSlotRef>, Int) -> Unit = remember {
        { path, offset ->
            keyboardController?.hide()
            vm.moveCursor(path, offset)
        }
    }

    val onEditAction: (String) -> Unit = remember(triggerHaptic) {
        { action ->
            triggerHaptic(HapticFeedbackType.TextHandleMove)
            when (action) {
                "⌫" -> vm.mutate { it.backspace() }
                "←" -> vm.moveLeft()
                "→" -> vm.moveRight()
                "a/b" -> vm.applyInputAfterEquals(isBinaryOperator = false) { it.insertFractionAtCursor(liftPrecedingTerm = true) }
                "(" -> vm.applyInputAfterEquals(isBinaryOperator = false) { it.insertParenthesisSymbol("(") }
                ")" -> vm.applyInputAfterEquals(isBinaryOperator = false) { it.insertParenthesisSymbol(")") }
                "^" -> vm.applyBinaryOperatorInput { it.insertSuperscriptAtCursor(liftPrecedingTerm = true) }
            }
        }
    }

    val onEditLongAction: (String) -> Unit = remember(triggerHaptic) {
        { action ->
            when (action) {
                "x²" -> {
                    triggerHaptic(HapticFeedbackType.LongPress)
                    vm.applyBinaryOperatorInput { it.insertSquareAtCursor() }
                }
                "()" -> {
                    triggerHaptic(HapticFeedbackType.LongPress)
                    vm.applyInputAfterEquals(isBinaryOperator = false) { it.insertSmartParenthesis() }
                }
                ";" -> {
                    triggerHaptic(HapticFeedbackType.LongPress)
                    vm.applyInputAfterEquals(isBinaryOperator = false) { it.insertText(";") }
                }
            }
        }
    }

    val onInsertTokenAction: (String) -> Unit = remember(triggerHaptic) {
        { token ->
            triggerHaptic(HapticFeedbackType.TextHandleMove)
            when (token) {
                "x", "y", "π", "e", "i", "∞",
                "a", "b", "c", "t", "n", "k", "z", "α", "β", "θ", "φ" ->
                    vm.applyInputAfterEquals(isBinaryOperator = false) { it.insertText(token) }
                "∠" ->
                    vm.applyBinaryOperatorInput { it.insertText("∠") }
                "=", "<", ">", "≤", "≥" ->
                    vm.applyInputAfterEquals(isBinaryOperator = true) { it.insertText(token) }
                "{}" -> vm.applyInputAfterEquals(isBinaryOperator = false) { it.insertSystemAtCursor() }
                "sqrt" -> vm.applyInputAfterEquals(isBinaryOperator = false) { it.insertRootAtCursor() }
                "cbrt" -> vm.applyInputAfterEquals(isBinaryOperator = false) { it.insertCubeRootAtCursor() }
                "root" -> vm.applyInputAfterEquals(isBinaryOperator = false) { it.insertNthRootAtCursor() }
                "diff" -> vm.applyInputAfterEquals(isBinaryOperator = false) { it.insertDerivativeAtCursor() }
                "diffn" -> vm.applyInputAfterEquals(isBinaryOperator = false) { it.insertDerivativeAtCursor(order = 2, editableOrder = true) }
                "diff_var" -> vm.applyInputAfterEquals(isBinaryOperator = false) { it.insertDerivativeAtCursor(editableVar = true) }
                "int" -> vm.applyInputAfterEquals(isBinaryOperator = false) { it.insertIndefiniteIntegralAtCursor() }
                "int_var" -> vm.applyInputAfterEquals(isBinaryOperator = false) { it.insertIndefiniteIntegralAtCursor(editableVar = true) }
                "defint" -> vm.applyInputAfterEquals(isBinaryOperator = false) { it.insertDefiniteIntegralAtCursor() }
                "limit" -> vm.applyInputAfterEquals(isBinaryOperator = false) { it.insertLimitAtCursor() }
                "limit_plus" -> vm.applyInputAfterEquals(isBinaryOperator = false) { it.insertLimitAtCursor(LimitDirection.RIGHT) }
                "limit_minus" -> vm.applyInputAfterEquals(isBinaryOperator = false) { it.insertLimitAtCursor(LimitDirection.LEFT) }
                "sum" -> vm.applyInputAfterEquals(isBinaryOperator = false) { it.insertSumAtCursor() }
                "prod" -> vm.applyInputAfterEquals(isBinaryOperator = false) { it.insertProductAtCursor() }
                "log_base" -> vm.applyInputAfterEquals(isBinaryOperator = false) { it.insertLogBaseAtCursor() }
                "matrix" -> vm.applyInputAfterEquals(isBinaryOperator = false) { it.insertMatrixAtCursor(2, 2) }
                "vec2" -> vm.applyInputAfterEquals(isBinaryOperator = false) { it.insertVectorAtCursor(2) }
                "vec3" -> vm.applyInputAfterEquals(isBinaryOperator = false) { it.insertVectorAtCursor(3) }
                else -> vm.applyInputAfterEquals(isBinaryOperator = false) { it.insertFunctionAtCursor(token) }
            }
        }
    }

    val onInsertLongTokenAction: (String) -> Unit = remember(triggerHaptic) {
        { token ->
            triggerHaptic(HapticFeedbackType.LongPress)
            when (token) {
                "∠" -> vm.applyBinaryOperatorInput { it.insertText("∠") }
                "e", "π", "∞", "i", "z", "n", "φ" ->
                    vm.applyInputAfterEquals(isBinaryOperator = false) { it.insertText(token) }
                "cbrt" -> vm.applyInputAfterEquals(isBinaryOperator = false) { it.insertCubeRootAtCursor() }
                "root" -> vm.applyInputAfterEquals(isBinaryOperator = false) { it.insertNthRootAtCursor() }
                "defint" -> vm.applyInputAfterEquals(isBinaryOperator = false) { it.insertDefiniteIntegralAtCursor() }
                "limit" -> vm.applyInputAfterEquals(isBinaryOperator = false) { it.insertLimitAtCursor() }
                "log_base" -> vm.applyInputAfterEquals(isBinaryOperator = false) { it.insertLogBaseAtCursor() }
                else -> vm.applyInputAfterEquals(isBinaryOperator = false) { it.insertFunctionAtCursor(token) }
            }
        }
    }

    val onInsertConstantSpec: (PhysicalConstantSpec) -> Unit = remember(triggerHaptic) {
        { spec ->
            triggerHaptic(HapticFeedbackType.TextHandleMove)
            vm.applyInputAfterEquals(isBinaryOperator = false) { it.insertText(spec.symbol) }
        }
    }

    val onSelectMode: (CalculatorKeyboardMode) -> Unit = remember(triggerHaptic) {
        { mode ->
            triggerHaptic(HapticFeedbackType.TextHandleMove)
            vm.selectMode(mode)
        }
    }

    val onMainKey: (String) -> Unit = remember(triggerHaptic) {
        { key ->
            val isSolve = key == "=" || key == "Решить"
            triggerHaptic(if (isSolve) HapticFeedbackType.LongPress else HapticFeedbackType.TextHandleMove)
            when (key) {
                "AC" -> vm.clearAll()
                "()" -> vm.applyInputAfterEquals(isBinaryOperator = false) { it.insertSmartParenthesis() }
                "%" -> vm.applyBinaryOperatorInput { it.insertText("%") }
                "÷", "×", "+" -> vm.applyBinaryOperatorInput { it.insertText(key) }
                "−" -> vm.applyInputAfterEquals(isBinaryOperator = true) { it.insertText(key) }
                "±" -> vm.mutate { it.toggleSign() }
                "=", "Решить" -> {
                    equalsPulseNonce += 1
                    scope.launch { vm.performCalculate(onSaveCalculation) }
                }
                else -> vm.applyInputAfterEquals(isBinaryOperator = false) { it.insertText(key) }
            }
        }
    }

    val onMainLongKey: (String) -> Unit = remember(triggerHaptic) {
        { key ->
            when (key) {
                "AC" -> {
                    if (vm.effectiveLastAnswer != null) {
                        triggerHaptic(HapticFeedbackType.LongPress)
                        vm.applyInputAfterEquals(isBinaryOperator = false) { it.insertText("Ans") }
                    }
                }
                "()" -> {
                    triggerHaptic(HapticFeedbackType.LongPress)
                    vm.applyInputAfterEquals(isBinaryOperator = false) { it.insertFunctionAtCursor("abs") }
                }
                "%" -> {
                    triggerHaptic(HapticFeedbackType.LongPress)
                    vm.applyBinaryOperatorInput { it.insertText("!") }
                }
                "=" -> {
                    triggerHaptic(HapticFeedbackType.LongPress)
                    vm.applyInputAfterEquals(isBinaryOperator = false) { it.insertText("x") }
                }
            }
        }
    }

    val evaluated = vm.evaluated
    val rawPrimary = vm.confirmedResult.ifBlank { evaluated.primary }
    val rawSecondary = vm.confirmedSecondary.ifBlank { evaluated.secondary }
    val hasResult = rawPrimary.isNotBlank() && vm.errorMessage.isBlank()
    val resultIsError = vm.errorMessage.isNotBlank() || evaluated.validation.status in setOf(
        ExpressionStatus.INVALID_SYNTAX,
        ExpressionStatus.UNSUPPORTED,
        ExpressionStatus.DOMAIN_ERROR
    )

    val engDisplayRaw = remember(evaluated.result, hasResult, decSep) {
        if (!hasResult) null else CalculatorViewModel.formatEngineeringForResult(evaluated.result, decSep)
    }
    val activeDisplayRaw = remember(rawPrimary, rawSecondary, vm.showDecimalPrimary, vm.showEngPrimary, engDisplayRaw, hasResult) {
        when {
            hasResult && vm.showEngPrimary && !engDisplayRaw.isNullOrBlank() -> engDisplayRaw
            hasResult && vm.showDecimalPrimary && rawSecondary.isNotBlank() -> rawSecondary
            else -> rawPrimary
        }
    }
    val chips = remember(
        evaluated.result,
        evaluated.validation,
        rawPrimary,
        rawSecondary,
        activeDisplayRaw,
        hasResult,
        vm.serializedExpression,
        vm.showEngPrimary,
        decSep,
        userVariables,
        settings.angleMode,
        settings.precision,
        vm.effectiveLastAnswer
    ) {
        if (!hasResult) {
            CalculatorViewModel.buildErrorAlternativeChips(
                serializedExpression = vm.serializedExpression,
                validation = evaluated.validation,
                angleMode = settings.angleMode,
                precision = settings.precision,
                decimalSeparator = decSep,
                userVariables = userVariables,
                lastAnswer = vm.effectiveLastAnswer
            )
        } else CalculatorViewModel.buildAlternativeChips(
            result = evaluated.result,
            rawPrimary = rawPrimary,
            rawSecondary = rawSecondary,
            serializedExpression = vm.serializedExpression,
            decimalSeparator = decSep,
            activePrimaryDisplay = activeDisplayRaw,
            userVariables = userVariables,
            angleMode = settings.angleMode,
            precision = settings.precision,
            lastAnswer = vm.effectiveLastAnswer,
            showEngPrimary = vm.showEngPrimary
        )
    }
    val resultDocument = remember(activeDisplayRaw, evaluated.result, hasResult, vm.showDecimalPrimary, vm.showEngPrimary, resultIsError, decSep) {
        if (!hasResult || resultIsError || vm.showEngPrimary) null
        else if (evaluated.result is MathResult.Matrix) {
            val mat = evaluated.result
            val targetRows = if (vm.showDecimalPrimary && mat.decimalRows != null) mat.decimalRows else mat.rows
            MathFieldSerializer.fromMatrixRows(targetRows.map { r -> r.map { MathDisplayFormatter.format(it, decSep) } })
        } else if (vm.showDecimalPrimary) {
            null
        } else if (evaluated.result is MathResult.ExactScalar && '/' in activeDisplayRaw) {
            MathFieldSerializer.fromTextForDisplay(activeDisplayRaw)
        } else if (evaluated.result is MathResult.ApproximateScalar &&
            evaluated.result.exactDisplay != null &&
            ('/' in activeDisplayRaw || '√' in activeDisplayRaw || '^' in activeDisplayRaw)
        ) {
            MathFieldSerializer.fromTextForDisplay(activeDisplayRaw)
        } else if ((evaluated.result is MathResult.Expression || evaluated.result is MathResult.CalculusResult) &&
            ('/' in activeDisplayRaw || '^' in activeDisplayRaw || "sqrt(" in activeDisplayRaw || '√' in activeDisplayRaw)
        ) {
            MathFieldSerializer.fromTextForDisplay(activeDisplayRaw)
        } else null
    }
    val isIncomplete = evaluated.validation.status == ExpressionStatus.INCOMPLETE && vm.errorMessage.isBlank()
    val displayResultText = vm.errorMessage.ifBlank {
        if (activeDisplayRaw.isNotBlank()) MathDisplayFormatter.format(activeDisplayRaw, decSep)
        else evaluated.validation.message ?: if (evaluated.validation.status == ExpressionStatus.INCOMPLETE) "Продолжите ввод" else ""
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (onboardingActive) {
                    Modifier.onGloballyPositioned { coords ->
                        if (rootCoords != coords) rootCoords = coords
                    }
                } else Modifier
            )
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize().padding(start = 12.dp, top = 2.dp, end = 12.dp, bottom = 9.dp)) {
            val compact = maxHeight < 570.dp
            val rowGap = if (compact) 3.dp else 5.dp
            val heightBoost = when (settings.keypadHeightMode) {
                "COMPACT" -> -3.dp
                "LARGE" -> 3.dp
                else -> 0.dp
            }
            val modeRowHeight = if (compact) 26.dp else 32.dp
            val utilityRowHeight = ((if (compact) 30.dp else 40.dp) + heightBoost).coerceAtLeast(28.dp)
            val reservedForNonKeypad = when (settings.keypadHeightMode) {
                "COMPACT" -> if (compact) 348.dp else 362.dp
                "LARGE" -> if (compact) 320.dp else 322.dp
                else -> if (compact) 336.dp else 340.dp
            }
            val keyHeight = ((maxHeight - reservedForNonKeypad) / 5f).coerceIn(32.dp, 56.dp)
            val totalKeypadHeight = modeRowHeight +
                utilityRowHeight * 2 +
                keyHeight * 5 +
                rowGap * 3 +
                20.dp

            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(rowGap)
            ) {
                CalculatorHeader(
                    onOpenSettings = onOpenSettings,
                    onOpenScanner = onOpenScanner,
                    angleMode = settings.angleMode,
                    onSelectAngle = onSetAngleMode,
                    hapticsEnabled = settings.hapticsEnabled,
                    compact = compact
                )

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    CalculatorDisplayCard(
                        document = vm.document,
                        serializedExpression = vm.serializedExpression,
                        onMoveCursor = moveCursor,
                        resultDocument = resultDocument,
                        resultText = displayResultText,
                        alternativeChips = chips,
                        onChipClick = { chip ->
                            triggerHaptic(HapticFeedbackType.TextHandleMove)
                            when {
                                chip.evaluateComplexRealRoot -> vm.applyComplexRealRoot()
                                chip.saveVariable != null -> onSaveVariable(chip.saveVariable)
                                chip.opensSteps -> {
                                    val stepItems = evaluated.result?.solutionSteps().orEmpty()
                                    if (stepItems.size >= 2) {
                                        onOpenSolutionSteps(vm.serializedExpression, activeDisplayRaw, stepItems)
                                    }
                                }
                                chip.opensGraph -> onOpenGraph(vm.serializedExpression)
                                chip.targetVariable != null -> vm.selectTargetVariable(chip.targetVariable)
                                chip.togglesEng -> vm.selectEngFormat(!vm.showEngPrimary)
                                chip.togglesFormat -> vm.selectDecimalFormat(chip.preferDecimal)
                                chip.copyValue.isNotBlank() -> onLongPressCopy(chip.copyValue)
                            }
                        },
                        onLongPressCopy = onLongPressCopy,
                        resultIsError = resultIsError,
                        isIncomplete = isIncomplete,
                        hasResult = hasResult,
                        showDecimalPrimary = vm.showDecimalPrimary,
                        equalsPulseNonce = equalsPulseNonce,
                        algebraMode = vm.keyboardMode == CalculatorKeyboardMode.ALGEBRA,
                        compact = compact,
                        canUndo = vm.canUndo,
                        canRedo = vm.canRedo,
                        onUndo = {
                            triggerHaptic(HapticFeedbackType.TextHandleMove)
                            vm.undo()
                        },
                        onRedo = {
                            triggerHaptic(HapticFeedbackType.TextHandleMove)
                            vm.redo()
                        },
                        onSmartPaste = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            val clipText = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                            val normalized = SmartPasteNormalizer.normalize(clipText)
                            if (normalized.isNotBlank()) {
                                triggerHaptic(HapticFeedbackType.TextHandleMove)
                                vm.applyInputAfterEquals(isBinaryOperator = false) { it.insertText(normalized) }
                            }
                        },
                        onSwipeBackspace = {
                            if (vm.serializedExpression.isNotEmpty()) {
                                vm.mutate { it.backspace() }
                            }
                        },
                        variableCount = userVariables.size,
                        onOpenVariables = {
                            triggerHaptic(HapticFeedbackType.TextHandleMove)
                            onOpenVariables()
                        },
                        scrubCallbacks = scrubCallbacks,
                        historyDrawerOpen = historyDrawerOpen,
                        onToggleHistoryDrawer = { open -> historyDrawerOpen = open },
                        onPullingHistoryChanged = { pulling -> isPullingHistory = pulling },
                        modifier = Modifier
                            .fillMaxSize()
                            .then(
                                if (onboardingActive) {
                                    Modifier.onGloballyPositioned { coords ->
                                        val rc = rootCoords
                                        if (rc != null && rc.isAttached && coords.isAttached) {
                                            val box = rc.localBoundingBoxOf(coords, clipBounds = false)
                                            val handleW = with(density) { 132.dp.toPx() }
                                            val handleH = with(density) { 38.dp.toPx() }
                                            val formulaTop = box.top + with(density) { 36.dp.toPx() }
                                            val formulaBot = (box.top + with(density) { 70.dp.toPx() })
                                                .coerceAtLeast(formulaTop + with(density) { 32.dp.toPx() })
                                                .coerceAtMost(box.bottom - with(density) { 8.dp.toPx() })
                                            val next = onboardingAnchors.copy(
                                                displayCardRect = box,
                                                formulaNumberRect = Rect(
                                                    left = box.left + with(density) { 10.dp.toPx() },
                                                    top = formulaTop,
                                                    right = box.right - with(density) { 10.dp.toPx() },
                                                    bottom = formulaBot
                                                ),
                                                topHandleRect = Rect(
                                                    left = box.center.x - handleW * 0.5f,
                                                    top = box.top,
                                                    right = box.center.x + handleW * 0.5f,
                                                    bottom = (box.top + handleH).coerceAtMost(box.bottom)
                                                )
                                            )
                                            if (next != onboardingAnchors) onboardingAnchors = next
                                        }
                                    }
                                } else Modifier
                            ),
                        onSystemAction = { action ->
                            triggerHaptic(HapticFeedbackType.TextHandleMove)
                            when (action) {
                                is SystemRowAction.AddRow -> vm.mutate { it.addSystemRowAt(action.path, action.nodeIndex) }
                                is SystemRowAction.RemoveRow -> vm.mutate { it.removeSystemRow(action.path, action.nodeIndex, action.rowIndex) }
                                is SystemRowAction.MatrixAddRow -> vm.mutate { it.addMatrixRowAt(action.path, action.nodeIndex) }
                                is SystemRowAction.MatrixRemoveRow -> vm.mutate { it.removeMatrixRowAt(action.path, action.nodeIndex) }
                                is SystemRowAction.MatrixAddCol -> vm.mutate { it.addMatrixColAt(action.path, action.nodeIndex) }
                                is SystemRowAction.MatrixRemoveCol -> vm.mutate { it.removeMatrixColAt(action.path, action.nodeIndex) }
                            }
                        }
                    )
                    if (historyDrawerOpen) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(Unit) {
                                    val touchSlop = viewConfiguration.touchSlop
                                    val closeThresholdPx = with(density) { 36.dp.toPx() }
                                    awaitEachGesture {
                                        val down = awaitFirstDown(requireUnconsumed = false)
                                        var accDy = 0f
                                        var accDx = 0f
                                        var closed = false
                                        while (true) {
                                            val ev = awaitPointerEvent(PointerEventPass.Initial)
                                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: ev.changes.firstOrNull()
                                            if (ch == null || !ch.pressed) {
                                                if (!closed && abs(accDy) <= touchSlop && abs(accDx) <= touchSlop) {
                                                    historyDrawerOpen = false
                                                }
                                                break
                                            }
                                            val d = ch.position - ch.previousPosition
                                            accDx += d.x
                                            accDy += d.y
                                            if (abs(accDy) > touchSlop * 0.5f && abs(accDy) > abs(accDx) * 1.15f) {
                                                ch.consume()
                                            }
                                            if (!closed && accDy <= -closeThresholdPx) {
                                                closed = true
                                                ch.consume()
                                                historyDrawerOpen = false
                                                break
                                            }
                                        }
                                    }
                                }
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(totalKeypadHeight)
                ) {
                    AnimatedContent(
                        targetState = expandedKeyboardOpen,
                        transitionSpec = {
                            (fadeIn(tween(durationMillis = 150)) +
                                slideInVertically(spring(dampingRatio = 1.0f, stiffness = 500f)) { it / 14 }) togetherWith
                                (fadeOut(tween(durationMillis = 120)) +
                                    slideOutVertically(spring(dampingRatio = 1.0f, stiffness = 520f)) { -it / 16 })
                        },
                        label = "in_place_keypad_morph"
                    ) { isExpanded ->
                        if (isExpanded) {
                            ExpandedKeyboardPanel(
                                selectedTab = expandedTab,
                                modeRowHeight = modeRowHeight,
                                bottomRowHeight = keyHeight,
                                onSelectTab = { tab ->
                                    triggerHaptic(HapticFeedbackType.TextHandleMove)
                                    expandedTab = tab
                                },
                                onInsertAction = onInsertTokenAction,
                                onInsertPhysicalConstant = onInsertConstantSpec,
                                onEditAction = onEditAction,
                                onClose = {
                                    triggerHaptic(HapticFeedbackType.TextHandleMove)
                                    expandedKeyboardOpen = false
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.spacedBy(rowGap)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .then(
                                            if (onboardingActive) {
                                                Modifier.onGloballyPositioned { coords ->
                                                    val rc = rootCoords
                                                    if (rc != null && rc.isAttached && coords.isAttached) {
                                                        val next = onboardingAnchors.copy(
                                                            modeSliderRect = rc.localBoundingBoxOf(coords, clipBounds = false)
                                                        )
                                                        if (next != onboardingAnchors) onboardingAnchors = next
                                                    }
                                                }
                                            } else Modifier
                                        )
                                ) {
                                    KeyboardModeRow(vm.keyboardMode, modeRowHeight, onSelectMode)
                                }
                                EditingToolbar(
                                    keyHeight = utilityRowHeight,
                                    onAction = onEditAction,
                                    onLongAction = onEditLongAction
                                )
                                ContextFunctionRow(
                                    mode = vm.keyboardMode,
                                    rowHeight = utilityRowHeight,
                                    onAction = onInsertTokenAction,
                                    onLongAction = onInsertLongTokenAction,
                                    onOpenMore = {
                                        triggerHaptic(HapticFeedbackType.TextHandleMove)
                                        expandedTab = when (vm.keyboardMode) {
                                            CalculatorKeyboardMode.TRIGONOMETRY -> ExpandedKeyboardTab.TRIG
                                            CalculatorKeyboardMode.ANALYSIS -> ExpandedKeyboardTab.ANALYSIS
                                            CalculatorKeyboardMode.ALGEBRA ->
                                                if (expandedTab == ExpandedKeyboardTab.MATRICES) ExpandedKeyboardTab.MATRICES
                                                else ExpandedKeyboardTab.SYMBOLS
                                            CalculatorKeyboardMode.BASIC -> expandedTab
                                        }
                                        expandedKeyboardOpen = true
                                    }
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .then(
                                            if (onboardingActive) {
                                                Modifier.onGloballyPositioned { coords ->
                                                    val rc = rootCoords
                                                    if (rc != null && rc.isAttached && coords.isAttached) {
                                                        val grid = rc.localBoundingBoxOf(coords, clipBounds = false)
                                                        val eqW = grid.width * 0.25f
                                                        val eqH = grid.height * 0.20f
                                                        val next = onboardingAnchors.copy(
                                                            equalsAreaRect = Rect(
                                                                left = grid.right - eqW,
                                                                top = grid.bottom - eqH,
                                                                right = grid.right,
                                                                bottom = grid.bottom
                                                            )
                                                        )
                                                        if (next != onboardingAnchors) onboardingAnchors = next
                                                    }
                                                }
                                            } else Modifier
                                        )
                                ) {
                                    MainKeypadGrid(
                                        keyHeight = keyHeight,
                                        algebraMode = vm.keyboardMode == CalculatorKeyboardMode.ALGEBRA,
                                        canCalculate = if (vm.keyboardMode == CalculatorKeyboardMode.ALGEBRA) {
                                            evaluated.validation.canEvaluate && !vm.hasPlaceholders
                                        } else true,
                                        onKey = onMainKey,
                                        onLongKey = onMainLongKey
                                    )
                                }
                            }
                        }
                    }

                    androidx.compose.animation.AnimatedVisibility(
                        visible = historyDrawerOpen,
                        enter = fadeIn(tween(180, easing = FastOutSlowInEasing)) +
                            slideInVertically(spring(dampingRatio = 0.94f, stiffness = 420f)) { -it / 3 },
                        exit = fadeOut(tween(140, easing = FastOutSlowInEasing)) +
                            slideOutVertically(tween(150, easing = FastOutSlowInEasing)) { -it / 3 }
                    ) {
                        PullDownHistoryDrawer(
                            entries = recentHistory,
                            decimalSeparator = decSep,
                            onTapResult = { entry ->
                                triggerHaptic(HapticFeedbackType.TextHandleMove)
                                val rawRes = entry.result.trim().removePrefix("≈").trim()
                                val cleanText = MathDisplayFormatter.format(rawRes, decSep).replace(" ", "")
                                val fallback = rawRes.replace('-', '−')
                                vm.applyInputAfterEquals(isBinaryOperator = false) {
                                    it.insertText(if (cleanText.isNotBlank()) cleanText else fallback)
                                }
                                historyDrawerOpen = false
                            },
                            onLongPressRestore = { entry ->
                                triggerHaptic(HapticFeedbackType.LongPress)
                                vm.restoreFromHistory(
                                    RestoredCalculation(
                                        nonce = 0L,
                                        expression = entry.expression,
                                        calculationType = entry.calculationType,
                                        encodedDocument = entry.encodedDocument
                                    )
                                )
                                if (entry.angleMode == "DEG" || entry.angleMode == "RAD") {
                                    onSetAngleMode(entry.angleMode)
                                }
                                historyDrawerOpen = false
                            },
                            onClose = { historyDrawerOpen = false },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }

        OnboardingOverlay(
            visible = onboardingActive,
            step = onboardingStep,
            stepCompleted = onboardingStepDone,
            anchors = onboardingAnchors,
            onNextOrFinish = {
                val next = onboardingStep.next()
                if (next != null) {
                    if (historyDrawerOpen) historyDrawerOpen = false
                    if (vm.keyboardMode != CalculatorKeyboardMode.BASIC) vm.selectMode(CalculatorKeyboardMode.BASIC)
                    onboardingStep = next
                    onboardingStepDone = false
                } else {
                    finishOnboardingCleanly()
                }
            },
            onSkipAll = { finishOnboardingCleanly() }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PullDownHistoryDrawer(
    entries: List<CalculationEntity>,
    decimalSeparator: Char,
    onTapResult: (CalculationEntity) -> Unit,
    onLongPressRestore: (CalculationEntity) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.background.red < 0.5f && colorScheme.background.green < 0.5f
    val isAmoled = colorScheme.background == Color.Black
    val surfaceColor = remember(colorScheme, isDark, isAmoled) {
        liquidGlassSurfaceColor(colorScheme, isDark, isAmoled, alpha = if (isDark) 0.92f else 0.97f)
    }
    val borderBrush = remember(isDark) { liquidGlassBorderBrush(isDark) }
    var dragSum by remember { mutableIntStateOf(0) }

    Surface(
        modifier = modifier.pointerInput(onClose) {
            var accY = 0f
            detectVerticalDragGestures(
                onDragStart = { accY = 0f; dragSum = 0 },
                onVerticalDrag = { _, dragAmount ->
                    accY += dragAmount
                    if (accY < -72f) {
                        onClose()
                    }
                }
            )
        },
        shape = RoundedCornerShape(24.dp),
        color = surfaceColor,
        border = BorderStroke(1.dp, borderBrush),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Column(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Последние расчёты",
                    style = MaterialTheme.typography.titleSmall.copy(fontSize = 13.5.sp),
                    color = colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold
                )
                Surface(
                    onClick = onClose,
                    shape = RoundedCornerShape(999.dp),
                    color = colorScheme.surfaceVariant.copy(alpha = 0.7f),
                    contentColor = colorScheme.onSurfaceVariant
                ) {
                    Text(
                        text = "Скрыть",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
            if (entries.isEmpty()) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "Пока нет вычислений",
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant
                    )
                }
            } else {
                Text(
                    text = "Нажатие — вставить результат · Удержание — открыть выражение",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                    modifier = Modifier.padding(bottom = 6.dp)
                )
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    contentPadding = PaddingValues(bottom = 4.dp)
                ) {
                    itemsIndexed(entries.take(6), key = { idx, item -> "${item.id}_$idx" }) { _, item ->
                        val exprPretty = remember(item.expression, decimalSeparator) {
                            MathDisplayFormatter.format(item.expression, decimalSeparator)
                        }
                        val resPretty = remember(item.result, decimalSeparator) {
                            MathDisplayFormatter.format(item.result, decimalSeparator)
                        }
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .combinedClickable(
                                    onClick = { onTapResult(item) },
                                    onLongClick = { onLongPressRestore(item) }
                                ),
                            shape = RoundedCornerShape(14.dp),
                            color = colorScheme.surfaceVariant.copy(alpha = if (isDark) 0.55f else 0.78f),
                            border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.45f))
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = exprPretty,
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                                    color = colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "= $resPretty",
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontSize = 14.5.sp,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CalculatorHeader(
    onOpenSettings: () -> Unit,
    onOpenScanner: () -> Unit,
    angleMode: String,
    onSelectAngle: (String) -> Unit,
    hapticsEnabled: Boolean,
    compact: Boolean
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth().height(if (compact) 31.dp else 44.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            "MathFlow",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = colorScheme.onBackground,
            modifier = Modifier.weight(1f)
        )
        LiquidTogglePill(
            options = remember { listOf("DEG", "RAD") },
            selected = angleMode,
            label = { it },
            onSelect = { chosen ->
                if (chosen != angleMode) {
                    onSelectAngle(chosen)
                }
            },
            height = if (compact) 26.dp else 30.dp,
            fontSize = 11.sp,
            horizontalItemPadding = 6.dp,
            hapticsEnabled = hapticsEnabled,
            modifier = Modifier
                .width(if (compact) 86.dp else 96.dp)
                .padding(end = 2.dp)
        )
        IconButton(onClick = onOpenScanner, modifier = Modifier.size(36.dp)) {
            Icon(
                painterResource(R.drawable.ic_camera_scan),
                contentDescription = "Сканер формул",
                tint = colorScheme.onBackground
            )
        }
        IconButton(onClick = onOpenSettings, modifier = Modifier.size(36.dp)) {
            Icon(
                painterResource(R.drawable.ic_settings),
                contentDescription = "Настройки",
                tint = colorScheme.onBackground
            )
        }
    }
}
