package com.mathflow.app.ui

import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mathflow.app.engine.PhysicalConstantSpec
import com.mathflow.app.engine.PhysicalConstants
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class KeypadKeyRole {
    DIGIT,
    OPERATOR,
    CLEAR,
    UTILITY,
    PRIMARY_GLASS
}

enum class ExpandedKeyboardTab(val label: String) {
    ANALYSIS("Анализ"),
    MATRICES("Матрицы"),
    CONSTANTS("Конст.")
}

data class KeypadSlotSpec(
    val id: String,
    val label: String,
    val secondaryLabel: String? = null,
    val longId: String? = null,
    val isComparisonMenu: Boolean = false
)

private val EDITING_ROW_KEYS = listOf(
    KeypadSlotSpec(id = "←", label = "←"),
    KeypadSlotSpec(id = "→", label = "→"),
    KeypadSlotSpec(id = "a/b", label = "a/b"),
    KeypadSlotSpec(id = "^", label = "^", secondaryLabel = "x²", longId = "x²"),
    KeypadSlotSpec(id = "⌫", label = "⌫")
)

private val MAIN_KEYPAD_ROWS = listOf(
    listOf("AC", "()", "%", "÷"),
    listOf("7", "8", "9", "×"),
    listOf("4", "5", "6", "−"),
    listOf("1", "2", "3", "+"),
    listOf("±", "0", ",", "=")
)

private val EXPANDED_ANALYSIS_ROWS = listOf(
    listOf(
        KeypadSlotSpec("diff", "d/dx"),
        KeypadSlotSpec("int", "∫dx"),
        KeypadSlotSpec("defint", "∫ₐᵇ"),
        KeypadSlotSpec("limit", "lim")
    ),
    listOf(
        KeypadSlotSpec("∞", "∞"),
        KeypadSlotSpec("ln", "ln"),
        KeypadSlotSpec("log_base", "logₐ"),
        KeypadSlotSpec("abs", "|x|")
    ),
    listOf(
        KeypadSlotSpec("root", "ⁿ√"),
        KeypadSlotSpec("cbrt", "∛"),
        KeypadSlotSpec("asin", "asin"),
        KeypadSlotSpec("acos", "acos")
    ),
    listOf(
        KeypadSlotSpec("atan", "atan"),
        KeypadSlotSpec("i", "i"),
        KeypadSlotSpec("π", "π"),
        KeypadSlotSpec("e", "e")
    )
)

private val EXPANDED_MATRIX_ROWS = listOf(
    listOf(
        KeypadSlotSpec("matrix", "Матрица"),
        KeypadSlotSpec("vec2", "vec₂"),
        KeypadSlotSpec("vec3", "vec₃"),
        KeypadSlotSpec("det", "det")
    ),
    listOf(
        KeypadSlotSpec("inv", "A⁻¹"),
        KeypadSlotSpec("trans", "Aᵀ"),
        KeypadSlotSpec("rank", "rank"),
        KeypadSlotSpec("trace", "tr")
    ),
    listOf(
        KeypadSlotSpec("norm", "|v|"),
        KeypadSlotSpec("dot", "u·v"),
        KeypadSlotSpec("cross", "u×v"),
        KeypadSlotSpec("angle", "∠(u,v)")
    )
)

private fun contextKeysForMode(mode: CalculatorKeyboardMode): List<KeypadSlotSpec> = when (mode) {
    CalculatorKeyboardMode.BASIC -> listOf(
        KeypadSlotSpec("sin", "sin", secondaryLabel = "sin⁻¹", longId = "asin"),
        KeypadSlotSpec("cos", "cos", secondaryLabel = "cos⁻¹", longId = "acos"),
        KeypadSlotSpec("tan", "tan", secondaryLabel = "tan⁻¹", longId = "atan"),
        KeypadSlotSpec("sqrt", "√", secondaryLabel = "∛", longId = "cbrt")
    )
    CalculatorKeyboardMode.ALGEBRA -> listOf(
        KeypadSlotSpec("x", "x"),
        KeypadSlotSpec("y", "y"),
        KeypadSlotSpec("=", "=", secondaryLabel = "≤ ≥", isComparisonMenu = true),
        KeypadSlotSpec("{}", "{ }")
    )
    CalculatorKeyboardMode.TRIGONOMETRY -> listOf(
        KeypadSlotSpec("asin", "asin"),
        KeypadSlotSpec("acos", "acos"),
        KeypadSlotSpec("atan", "atan"),
        KeypadSlotSpec("π", "π")
    )
    CalculatorKeyboardMode.ANALYSIS -> listOf(
        KeypadSlotSpec("diff", "d/dx", secondaryLabel = "lim", longId = "limit"),
        KeypadSlotSpec("int", "∫dx", secondaryLabel = "∫ₐᵇ", longId = "defint"),
        KeypadSlotSpec("ln", "ln", secondaryLabel = "logₐ", longId = "log_base"),
        KeypadSlotSpec("abs", "|x|", secondaryLabel = "ⁿ√", longId = "root")
    )
}

@Composable
fun KeyboardModeRow(
    selected: CalculatorKeyboardMode,
    rowHeight: Dp,
    onSelect: (CalculatorKeyboardMode) -> Unit
) {
    val bgColor = MaterialTheme.colorScheme.background
    val isDark = bgColor.red < 0.5f && bgColor.green < 0.5f
    Row(
        modifier = Modifier.fillMaxWidth().height(rowHeight),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CalculatorKeyboardMode.entries.forEach { mode ->
            val isSelected = mode == selected
            Surface(
                onClick = { onSelect(mode) },
                modifier = Modifier.weight(1f).fillMaxHeight(),
                shape = RoundedCornerShape(14.dp),
                color = if (isSelected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (isDark) 0.72f else 0.88f)
                        .compositeOver(bgColor)
                },
                contentColor = if (isSelected) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp)) {
                    Text(
                        text = mode.label,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Clip
                    )
                }
            }
        }
    }
}

@Composable
fun EditingToolbar(
    keyHeight: Dp,
    onAction: (String) -> Unit,
    onLongAction: (String) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().height(keyHeight),
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        EDITING_ROW_KEYS.forEach { spec ->
            CalculatorKey(
                label = spec.label,
                secondaryLabel = spec.secondaryLabel,
                modifier = Modifier.weight(1f).fillMaxHeight(),
                height = keyHeight,
                role = KeypadKeyRole.UTILITY,
                cornerRadius = 16.dp,
                fontSize = when (spec.id) {
                    "←", "→", "⌫" -> 16.sp
                    "a/b" -> 13.5.sp
                    else -> 17.sp
                },
                onClick = { onAction(spec.id) },
                onLongClick = spec.longId?.let { target -> { onLongAction(target) } },
                onRepeatPress = if (spec.id == "⌫") { { onAction("⌫") } } else null
            )
        }
    }
}

@Composable
fun ContextFunctionRow(
    mode: CalculatorKeyboardMode,
    rowHeight: Dp,
    onAction: (String) -> Unit,
    onLongAction: (String) -> Unit,
    onOpenMore: () -> Unit
) {
    var comparisonMenuOpen by remember { mutableStateOf(false) }
    val contextKeys = remember(mode) { contextKeysForMode(mode) }
    Row(
        modifier = Modifier.fillMaxWidth().height(rowHeight),
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        contextKeys.forEach { spec ->
            val fontSize = when {
                spec.label.length >= 4 -> 13.sp
                spec.label.length == 3 -> 14.sp
                else -> 16.sp
            }
            if (spec.isComparisonMenu) {
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    CalculatorKey(
                        label = spec.label,
                        secondaryLabel = spec.secondaryLabel,
                        modifier = Modifier.fillMaxSize(),
                        height = rowHeight,
                        role = KeypadKeyRole.UTILITY,
                        cornerRadius = 16.dp,
                        fontSize = fontSize,
                        onClick = { onAction(spec.id) },
                        onLongClick = { comparisonMenuOpen = true }
                    )
                    DropdownMenu(
                        expanded = comparisonMenuOpen,
                        onDismissRequest = { comparisonMenuOpen = false }
                    ) {
                        listOf("=", "<", ">", "≤", "≥").forEach { cmp ->
                            DropdownMenuItem(
                                text = { Text(cmp, style = MaterialTheme.typography.titleMedium) },
                                onClick = {
                                    comparisonMenuOpen = false
                                    onAction(cmp)
                                }
                            )
                        }
                    }
                }
            } else {
                CalculatorKey(
                    label = spec.label,
                    secondaryLabel = spec.secondaryLabel,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    height = rowHeight,
                    role = KeypadKeyRole.UTILITY,
                    cornerRadius = 16.dp,
                    fontSize = fontSize,
                    onClick = { onAction(spec.id) },
                    onLongClick = spec.longId?.let { alt -> { onLongAction(alt) } }
                )
            }
        }
        CalculatorKey(
            label = "Ещё",
            modifier = Modifier.weight(1f).fillMaxHeight(),
            height = rowHeight,
            role = KeypadKeyRole.DIGIT,
            cornerRadius = 16.dp,
            fontSize = 13.sp,
            onClick = onOpenMore
        )
    }
}

@Composable
fun MainKeypadGrid(
    keyHeight: Dp,
    algebraMode: Boolean,
    canCalculate: Boolean,
    onKey: (String) -> Unit,
    onLongKey: (String) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        MAIN_KEYPAD_ROWS.forEach { row ->
            Row(modifier = Modifier.fillMaxWidth().height(keyHeight), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { rawKey ->
                    val isEqualsSlot = rawKey == "="
                    val displayLabel = if (isEqualsSlot && algebraMode) "Решить" else rawKey
                    val isOperator = rawKey in setOf("÷", "×", "−", "+")
                    val role = when {
                        isEqualsSlot -> KeypadKeyRole.PRIMARY_GLASS
                        rawKey == "AC" -> KeypadKeyRole.CLEAR
                        isOperator -> KeypadKeyRole.OPERATOR
                        rawKey in setOf("()", "%") -> KeypadKeyRole.UTILITY
                        else -> KeypadKeyRole.DIGIT
                    }
                    val hint = when {
                        rawKey == "AC" -> "Ans"
                        rawKey == "()" -> "|x|"
                        rawKey == "%" -> "!"
                        isEqualsSlot && !algebraMode -> "x"
                        else -> null
                    }
                    val enabled = if (isEqualsSlot && algebraMode) canCalculate else true
                    CalculatorKey(
                        label = displayLabel,
                        secondaryLabel = hint,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        height = keyHeight,
                        role = role,
                        cornerRadius = 18.dp,
                        enabled = enabled,
                        fontSize = when {
                            displayLabel == "Решить" -> 13.sp
                            isOperator || isEqualsSlot -> 22.sp
                            rawKey == "AC" || rawKey == "()" -> 16.sp
                            else -> 20.sp
                        },
                        onClick = { onKey(displayLabel) },
                        onLongClick = hint?.let { { onLongKey(rawKey) } }
                    )
                }
            }
        }
    }
}

@Composable
fun ExpandedKeyboardPanel(
    selectedTab: ExpandedKeyboardTab,
    modeRowHeight: Dp,
    bottomRowHeight: Dp,
    onSelectTab: (ExpandedKeyboardTab) -> Unit,
    onInsertAction: (String) -> Unit,
    onInsertPhysicalConstant: (PhysicalConstantSpec) -> Unit,
    onEditAction: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bgColor = MaterialTheme.colorScheme.background
    val isDark = bgColor.red < 0.5f && bgColor.green < 0.5f
    val physConstants = remember { PhysicalConstants.all }

    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        // 4 equal tabs fitting 100% width with zero scroll
        Row(
            modifier = Modifier.fillMaxWidth().height(modeRowHeight),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ExpandedKeyboardTab.entries.forEach { tab ->
                val isSelected = tab == selectedTab
                Surface(
                    onClick = { onSelectTab(tab) },
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    shape = RoundedCornerShape(14.dp),
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (isDark) 0.72f else 0.88f)
                            .compositeOver(bgColor)
                    },
                    contentColor = if (isSelected) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp)) {
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Clip
                        )
                    }
                }
            }
        }

        // Uniform in-place content matching exact keypad center budget
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (selectedTab) {
                ExpandedKeyboardTab.ANALYSIS -> {
                    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        EXPANDED_ANALYSIS_ROWS.forEach { row ->
                            Row(
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                row.forEach { spec ->
                                    CalculatorKey(
                                        label = spec.label,
                                        modifier = Modifier.weight(1f).fillMaxHeight(),
                                        height = bottomRowHeight,
                                        role = KeypadKeyRole.UTILITY,
                                        cornerRadius = 16.dp,
                                        fontSize = if (spec.label.length >= 4) 13.5.sp else 15.5.sp,
                                        onClick = { onInsertAction(spec.id) }
                                    )
                                }
                            }
                        }
                    }
                }
                ExpandedKeyboardTab.MATRICES -> {
                    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        EXPANDED_MATRIX_ROWS.forEach { row ->
                            Row(
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                row.forEach { spec ->
                                    CalculatorKey(
                                        label = spec.label,
                                        modifier = Modifier.weight(1f).fillMaxHeight(),
                                        height = bottomRowHeight,
                                        role = KeypadKeyRole.UTILITY,
                                        cornerRadius = 16.dp,
                                        fontSize = when {
                                            spec.label.length >= 7 -> 11.5.sp
                                            spec.label.length >= 4 -> 13.sp
                                            else -> 15.sp
                                        },
                                        onClick = { onInsertAction(spec.id) }
                                    )
                                }
                            }
                        }
                    }
                }
                ExpandedKeyboardTab.CONSTANTS -> {
                    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        physConstants.chunked(3).forEach { rowSpecs ->
                            Row(
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                rowSpecs.forEach { spec ->
                                    ConstantGridKey(
                                        spec = spec,
                                        modifier = Modifier.weight(1f).fillMaxHeight(),
                                        onClick = { onInsertPhysicalConstant(spec) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Fixed bottom utility & return row aligned cleanly with main "=" position
        Row(
            modifier = Modifier.fillMaxWidth().height(bottomRowHeight),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            CalculatorKey(
                label = "←",
                modifier = Modifier.weight(1f).fillMaxHeight(),
                height = bottomRowHeight,
                role = KeypadKeyRole.UTILITY,
                cornerRadius = 16.dp,
                fontSize = 17.sp,
                onClick = { onEditAction("←") }
            )
            CalculatorKey(
                label = "→",
                modifier = Modifier.weight(1f).fillMaxHeight(),
                height = bottomRowHeight,
                role = KeypadKeyRole.UTILITY,
                cornerRadius = 16.dp,
                fontSize = 17.sp,
                onClick = { onEditAction("→") }
            )
            CalculatorKey(
                label = "⌫",
                modifier = Modifier.weight(1f).fillMaxHeight(),
                height = bottomRowHeight,
                role = KeypadKeyRole.UTILITY,
                cornerRadius = 16.dp,
                fontSize = 17.sp,
                onClick = { onEditAction("⌫") },
                onRepeatPress = { onEditAction("⌫") }
            )
            CalculatorKey(
                label = "123",
                modifier = Modifier.weight(1f).fillMaxHeight(),
                height = bottomRowHeight,
                role = KeypadKeyRole.PRIMARY_GLASS,
                cornerRadius = 16.dp,
                fontSize = 15.sp,
                onClick = onClose
            )
        }
    }
}

@Composable
private fun ConstantGridKey(
    spec: PhysicalConstantSpec,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.background.red < 0.5f && colorScheme.background.green < 0.5f
    val bgColor = remember(colorScheme, isDark) {
        colorScheme.secondaryContainer.copy(alpha = if (isDark) 0.68f else 0.86f)
            .compositeOver(colorScheme.background)
    }
    Surface(
        onClick = onClick,
        modifier = modifier.semantics { contentDescription = "${spec.symbol}, ${spec.name}" },
        shape = RoundedCornerShape(16.dp),
        color = bgColor,
        contentColor = colorScheme.onSurface,
        shadowElevation = 0.dp
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp, vertical = 3.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = spec.symbol,
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.5.sp),
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
            Text(
                text = spec.unit,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, lineHeight = 11.sp),
                color = colorScheme.onSurfaceVariant,
                maxLines = 1,
                textAlign = TextAlign.Center,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CalculatorKey(
    label: String,
    modifier: Modifier = Modifier,
    height: Dp,
    secondaryLabel: String? = null,
    isPrimary: Boolean = false,
    isUtility: Boolean = false,
    role: KeypadKeyRole? = null,
    cornerRadius: Dp = 18.dp,
    enabled: Boolean = true,
    fontSize: TextUnit = 19.sp,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    onRepeatPress: (() -> Unit)? = null
) {
    val resolvedRole = role ?: when {
        isPrimary -> KeypadKeyRole.PRIMARY_GLASS
        isUtility -> KeypadKeyRole.UTILITY
        else -> KeypadKeyRole.DIGIT
    }
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.background.red < 0.5f && colorScheme.background.green < 0.5f

    val background = remember(colorScheme, resolvedRole, isDark) {
        when (resolvedRole) {
            KeypadKeyRole.PRIMARY_GLASS -> colorScheme.primary
            KeypadKeyRole.OPERATOR -> colorScheme.primaryContainer.copy(alpha = if (isDark) 0.72f else 0.88f)
                .compositeOver(colorScheme.background)
            KeypadKeyRole.CLEAR -> colorScheme.surfaceVariant.copy(alpha = if (isDark) 0.80f else 0.90f)
                .compositeOver(colorScheme.background)
            KeypadKeyRole.UTILITY -> colorScheme.secondaryContainer.copy(alpha = if (isDark) 0.68f else 0.86f)
                .compositeOver(colorScheme.background)
            KeypadKeyRole.DIGIT -> colorScheme.surface.copy(alpha = if (isDark) 0.84f else 0.96f)
                .compositeOver(colorScheme.background)
        }
    }
    val foreground = when (resolvedRole) {
        KeypadKeyRole.PRIMARY_GLASS -> colorScheme.onPrimary
        KeypadKeyRole.OPERATOR -> colorScheme.onPrimaryContainer
        KeypadKeyRole.CLEAR -> if (isDark) Color(0xFFFF7A73) else Color(0xFFD13438)
        KeypadKeyRole.UTILITY, KeypadKeyRole.DIGIT -> colorScheme.onSurface
    }

    val interactionSource = remember { MutableInteractionSource() }
    val pressedState = interactionSource.collectIsPressedAsState()
    val pressProgressState = animateFloatAsState(
        targetValue = if (pressedState.value && enabled) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.92f, stiffness = 560f),
        label = "key_press"
    )
    val latestOnClick by rememberUpdatedState(onClick)
    val latestOnRepeat by rememberUpdatedState(onRepeatPress)

    val shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
    val interactiveModifier = if (onRepeatPress != null) {
        Modifier.pointerInput(enabled) {
            if (!enabled) return@pointerInput
            coroutineScope {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val press = PressInteraction.Press(down.position)
                    interactionSource.tryEmit(press)
                    latestOnClick()
                    val repeatJob = launch {
                        delay(380L)
                        while (true) {
                            latestOnRepeat?.invoke()
                            delay(65L)
                        }
                    }
                    val up = waitForUpOrCancellation()
                    repeatJob.cancel()
                    interactionSource.tryEmit(
                        if (up != null) PressInteraction.Release(press) else PressInteraction.Cancel(press)
                    )
                }
            }
        }
    } else {
        Modifier.combinedClickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled,
            role = Role.Button,
            onClick = onClick,
            onLongClick = onLongClick
        )
    }

    val topGlintBrush = remember(isDark, resolvedRole) {
        if (resolvedRole == KeypadKeyRole.PRIMARY_GLASS) {
            Brush.horizontalGradient(
                0f to Color.Transparent,
                0.2f to Color.White.copy(alpha = if (isDark) 0.24f else 0.42f),
                0.8f to Color.White.copy(alpha = if (isDark) 0.24f else 0.42f),
                1f to Color.Transparent
            )
        } else null
    }
    val primaryGlassBrush = remember(background, resolvedRole) {
        if (resolvedRole == KeypadKeyRole.PRIMARY_GLASS) {
            Brush.verticalGradient(
                colors = listOf(
                    background,
                    background.copy(alpha = 0.88f)
                )
            )
        } else null
    }
    val primaryBorder = if (resolvedRole == KeypadKeyRole.PRIMARY_GLASS) {
        BorderStroke(1.dp, Color.White.copy(alpha = if (isDark) 0.22f else 0.40f))
    } else null

    Surface(
        modifier = modifier
            .height(height)
            .graphicsLayer {
                val s = 1f - 0.06f * pressProgressState.value
                scaleX = s
                scaleY = s
            }
            .then(interactiveModifier)
            .semantics {
                contentDescription = if (secondaryLabel != null) "$label, долгое нажатие $secondaryLabel" else label
            },
        shape = shape,
        color = if (resolvedRole == KeypadKeyRole.PRIMARY_GLASS && enabled) {
            Color.Transparent
        } else if (enabled) {
            background
        } else {
            background.copy(alpha = 0.55f).compositeOver(colorScheme.background)
        },
        contentColor = if (enabled) foreground else foreground.copy(alpha = 0.5f),
        shadowElevation = 0.dp,
        border = primaryBorder
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithContent {
                    if (primaryGlassBrush != null && enabled) {
                        drawRect(brush = primaryGlassBrush)
                    }
                    drawContent()
                    if (topGlintBrush != null) {
                        drawLine(
                            brush = topGlintBrush,
                            start = Offset(12f, 1.5f),
                            end = Offset(size.width - 12f, 1.5f),
                            strokeWidth = 1.4f
                        )
                    }
                    val glow = pressProgressState.value
                    if (glow > 0.01f) {
                        drawCircle(
                            color = foreground.copy(alpha = 0.14f * glow),
                            radius = size.maxDimension * 0.62f,
                            center = Offset(size.width * 0.5f, size.height * 0.5f)
                        )
                    }
                }
        ) {
            if (secondaryLabel != null) {
                val smallCorner = cornerRadius <= 16.dp
                Text(
                    text = secondaryLabel,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = if (smallCorner) 8.sp else 8.5.sp,
                        lineHeight = if (smallCorner) 8.5.sp else 9.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = foreground.copy(alpha = 0.72f),
                    maxLines = 1,
                    modifier = Modifier.align(Alignment.TopEnd).padding(
                        top = if (smallCorner) 3.dp else 4.dp,
                        end = if (smallCorner) 6.dp else 7.dp
                    )
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium.copy(fontSize = fontSize),
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(top = if (secondaryLabel != null) 4.dp else 0.dp)
            )
        }
    }
}
