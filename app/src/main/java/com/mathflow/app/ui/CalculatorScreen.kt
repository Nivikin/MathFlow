package com.mathflow.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mathflow.app.R
import com.mathflow.app.data.AppSettings
import com.mathflow.app.data.CalculationRecord
import com.mathflow.app.engine.ExpressionStatus
import com.mathflow.app.engine.MathDisplayFormatter
import com.mathflow.app.engine.MathResult
import com.mathflow.app.engine.PhysicalConstantSpec
import com.mathflow.app.input.MathFieldSerializer
import com.mathflow.app.input.MathSlotRef
import kotlinx.coroutines.launch

@Composable
fun CalculatorScreen(
    historyCount: Int,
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
    onOpenGraph: (String) -> Unit,
    onSetAngleMode: (String) -> Unit,
    onSaveCalculation: (CalculationRecord) -> Unit
) {
    var savedDocumentEncoded by rememberSaveable { mutableStateOf("") }
    val vm = remember { CalculatorViewModel(savedDocumentEncoded) }
    var expandedKeyboardOpen by rememberSaveable { mutableStateOf(false) }
    var expandedTab by rememberSaveable { mutableStateOf(ExpandedKeyboardTab.ANALYSIS) }

    val keyboardController = LocalSoftwareKeyboardController.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var equalsPulseNonce by remember { mutableIntStateOf(0) }

    BackHandler(enabled = expandedKeyboardOpen) {
        expandedKeyboardOpen = false
    }

    val triggerHaptic: (HapticFeedbackType) -> Unit = remember(settings.hapticsEnabled, haptic) {
        { type -> if (settings.hapticsEnabled) haptic.performHapticFeedback(type) }
    }

    vm.updateEnvironment(settings, lastHistoryAnswer)
    SideEffect {
        onExpressionUpdated(vm.serializedExpression)
    }
    LaunchedEffect(vm.encodedDocument) {
        savedDocumentEncoded = vm.encodedDocument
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
                "^" -> vm.applyBinaryOperatorInput { it.insertSuperscriptAtCursor(liftPrecedingTerm = true) }
            }
        }
    }

    val onEditLongAction: (String) -> Unit = remember(triggerHaptic) {
        { action ->
            if (action == "x²") {
                triggerHaptic(HapticFeedbackType.LongPress)
                vm.applyBinaryOperatorInput { it.insertSquareAtCursor() }
            }
        }
    }

    val onInsertTokenAction: (String) -> Unit = remember(triggerHaptic) {
        { token ->
            triggerHaptic(HapticFeedbackType.TextHandleMove)
            when (token) {
                "x", "y", "π", "e", "i", "∞" ->
                    vm.applyInputAfterEquals(isBinaryOperator = false) { it.insertText(token) }
                "=", "<", ">", "≤", "≥" ->
                    vm.applyInputAfterEquals(isBinaryOperator = true) { it.insertText(token) }
                "{}" -> vm.applyInputAfterEquals(isBinaryOperator = false) { it.insertSystemAtCursor() }
                "sqrt" -> vm.applyInputAfterEquals(isBinaryOperator = false) { it.insertRootAtCursor() }
                "cbrt" -> vm.applyInputAfterEquals(isBinaryOperator = false) { it.insertCubeRootAtCursor() }
                "root" -> vm.applyInputAfterEquals(isBinaryOperator = false) { it.insertNthRootAtCursor() }
                "diff" -> vm.applyInputAfterEquals(isBinaryOperator = false) { it.insertDerivativeAtCursor() }
                "int" -> vm.applyInputAfterEquals(isBinaryOperator = false) { it.insertIndefiniteIntegralAtCursor() }
                "defint" -> vm.applyInputAfterEquals(isBinaryOperator = false) { it.insertDefiniteIntegralAtCursor() }
                "limit" -> vm.applyInputAfterEquals(isBinaryOperator = false) { it.insertLimitAtCursor() }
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

    val decSep = settings.decimalSeparatorChar
    val evaluated = vm.evaluated
    val rawPrimary = vm.confirmedResult.ifBlank { evaluated.primary }
    val rawSecondary = vm.confirmedSecondary.ifBlank { evaluated.secondary }
    val hasResult = rawPrimary.isNotBlank() && vm.errorMessage.isBlank()
    val resultIsError = vm.errorMessage.isNotBlank() || evaluated.validation.status in setOf(
        ExpressionStatus.INVALID_SYNTAX,
        ExpressionStatus.UNSUPPORTED,
        ExpressionStatus.DOMAIN_ERROR
    )

    val activeDisplayRaw = remember(rawPrimary, rawSecondary, vm.showDecimalPrimary, hasResult) {
        if (hasResult && vm.showDecimalPrimary && rawSecondary.isNotBlank()) rawSecondary else rawPrimary
    }
    val chips = remember(evaluated.result, rawPrimary, rawSecondary, activeDisplayRaw, hasResult, vm.serializedExpression, decSep) {
        if (!hasResult) emptyList()
        else CalculatorViewModel.buildAlternativeChips(
            result = evaluated.result,
            rawPrimary = rawPrimary,
            rawSecondary = rawSecondary,
            serializedExpression = vm.serializedExpression,
            decimalSeparator = decSep,
            activePrimaryDisplay = activeDisplayRaw
        )
    }
    val resultDocument = remember(activeDisplayRaw, evaluated.result, hasResult, vm.showDecimalPrimary, resultIsError, decSep) {
        if (!hasResult || resultIsError) null
        else if (evaluated.result is MathResult.Matrix) {
            val mat = evaluated.result
            val targetRows = if (vm.showDecimalPrimary && mat.decimalRows != null) mat.decimalRows else mat.rows
            MathFieldSerializer.fromMatrixRows(targetRows.map { r -> r.map { MathDisplayFormatter.format(it, decSep) } })
        } else if (vm.showDecimalPrimary) {
            null
        } else if (evaluated.result is MathResult.ExactScalar && '/' in activeDisplayRaw) {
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

    Box(modifier = Modifier.fillMaxSize()) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 2.dp)) {
            val compact = maxHeight < 570.dp
            val rowGap = if (compact) 3.dp else 5.dp
            val heightBoost = when (settings.keypadHeightMode) {
                "COMPACT" -> -3.dp
                "LARGE" -> 3.dp
                else -> 0.dp
            }
            val modeRowHeight = if (compact) 26.dp else 32.dp
            val utilityRowHeight = ((if (compact) 32.dp else 40.dp) + heightBoost).coerceAtLeast(28.dp)
            val reservedForNonKeypad = when (settings.keypadHeightMode) {
                "COMPACT" -> if (compact) 340.dp else 362.dp
                "LARGE" -> if (compact) 312.dp else 322.dp
                else -> if (compact) 326.dp else 340.dp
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
                    angleMode = settings.angleMode,
                    onToggleAngle = remember(settings.angleMode, onSetAngleMode, triggerHaptic) {
                        {
                            triggerHaptic(HapticFeedbackType.TextHandleMove)
                            onSetAngleMode(if (settings.angleMode == "DEG") "RAD" else "DEG")
                        }
                    },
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
                                chip.opensGraph -> onOpenGraph(vm.serializedExpression)
                                chip.targetVariable != null -> vm.selectTargetVariable(chip.targetVariable)
                                chip.togglesFormat -> vm.selectDecimalFormat(chip.preferDecimal)
                            }
                        },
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
                        modifier = Modifier.fillMaxSize(),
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
                                KeyboardModeRow(vm.keyboardMode, modeRowHeight, onSelectMode)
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
                                        expandedKeyboardOpen = true
                                    }
                                )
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
            }
        }
    }
}

@Composable
private fun CalculatorHeader(
    onOpenSettings: () -> Unit,
    angleMode: String,
    onToggleAngle: () -> Unit,
    compact: Boolean
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.background.red < 0.5f && colorScheme.background.green < 0.5f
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
        Surface(
            onClick = onToggleAngle,
            shape = RoundedCornerShape(999.dp),
            color = colorScheme.primaryContainer.copy(alpha = if (isDark) 0.78f else 0.90f),
            contentColor = colorScheme.onPrimaryContainer,
            border = BorderStroke(1.dp, if (isDark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.08f)),
            modifier = Modifier.padding(end = 4.dp)
        ) {
            AnimatedContent(
                targetState = angleMode,
                transitionSpec = {
                    (slideInVertically(tween(150)) { it / 2 } + fadeIn(tween(150))) togetherWith
                        (slideOutVertically(tween(120)) { -it / 2 } + fadeOut(tween(120)))
                },
                label = "angle_mode_flip"
            ) { modeText ->
                Text(
                    text = modeText,
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
        IconButton(onClick = onOpenSettings, modifier = Modifier.size(38.dp)) {
            Icon(
                painterResource(R.drawable.ic_settings),
                contentDescription = "Настройки",
                tint = colorScheme.onBackground
            )
        }
    }
}
