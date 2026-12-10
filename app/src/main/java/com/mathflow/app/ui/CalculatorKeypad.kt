package com.mathflow.app.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mathflow.app.R
import com.mathflow.app.engine.PhysicalConstantCategory
import com.mathflow.app.engine.PhysicalConstantSpec
import com.mathflow.app.engine.PhysicalConstants
import com.mathflow.app.ui.components.DirectionalSlideSwitch
import com.mathflow.app.ui.components.FullMotionDurationScale
import com.mathflow.app.ui.components.LiquidSegmentedSlider
import com.mathflow.app.ui.components.LocalReduceMotion
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class KeypadKeyRole {
    DIGIT,
    OPERATOR,
    CLEAR,
    UTILITY,
    PRIMARY_GLASS
}

enum class ExpandedKeyboardTab(val label: String) {
    ANALYSIS("Анализ"),
    TRIG("Триг."),
    MATRICES("Матрицы"),
    SYMBOLS("Символы")
}

private enum class TrigSubTab(val label: String) {
    TRIG("Триг. / Обр."),
    HYP("Гиперб.")
}

private enum class AnalysisSubTab(val label: String) {
    CALCULUS("Матан"),
    DISCRETE("Числа"),
    PROB("Вероятн.")
}

private enum class SymbolsSubTab(val label: String) {
    LETTERS("abc / αβγ"),
    CONSTANTS("Конст.")
}

@Immutable
data class KeypadSlotSpec(
    val id: String,
    val label: String,
    val secondaryLabel: String? = null,
    val longId: String? = null,
    val isComparisonMenu: Boolean = false,
    @param:DrawableRes val iconRes: Int? = null
)

private val EDITING_ROW_KEYS = listOf(
    KeypadSlotSpec(id = "←", label = "←", iconRes = R.drawable.ic_arrow_left),
    KeypadSlotSpec(id = "→", label = "→", iconRes = R.drawable.ic_arrow_right),
    KeypadSlotSpec(id = "(", label = "(", secondaryLabel = "()", longId = "()"),
    KeypadSlotSpec(id = ")", label = ")", secondaryLabel = ";", longId = ";"),
    KeypadSlotSpec(id = "a/b", label = "a/b"),
    KeypadSlotSpec(id = "^", label = "^", secondaryLabel = "x²", longId = "x²"),
    KeypadSlotSpec(id = "⌫", label = "⌫", iconRes = R.drawable.ic_backspace)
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
        KeypadSlotSpec("limit", "lim"),
        KeypadSlotSpec("limit_plus", "lim⁺"),
        KeypadSlotSpec("limit_minus", "lim⁻"),
        KeypadSlotSpec("∞", "∞")
    ),
    listOf(
        KeypadSlotSpec("diff", "d/dx"),
        KeypadSlotSpec("diffn", "dⁿ/dxⁿ"),
        KeypadSlotSpec("diff_var", "d/d□"),
        KeypadSlotSpec("int", "∫ dx")
    ),
    listOf(
        KeypadSlotSpec("defint", "∫ₐᵇ"),
        KeypadSlotSpec("sum", "∑"),
        KeypadSlotSpec("prod", "∏"),
        KeypadSlotSpec("int_var", "∫ d□")
    )
)

private val EXPANDED_DISCRETE_ROWS = listOf(
    listOf(
        KeypadSlotSpec("ncr", "nCr"),
        KeypadSlotSpec("npr", "nPr"),
        KeypadSlotSpec("gcd", "НОД"),
        KeypadSlotSpec("lcm", "НОК")
    ),
    listOf(
        KeypadSlotSpec("mod", "mod"),
        KeypadSlotSpec("log2", "log₂"),
        KeypadSlotSpec("hypot", "hypot"),
        KeypadSlotSpec("sign", "sgn")
    ),
    listOf(
        KeypadSlotSpec("floor", "⌊x⌋"),
        KeypadSlotSpec("ceil", "⌈x⌉"),
        KeypadSlotSpec("round", "round"),
        KeypadSlotSpec("deg", "deg", secondaryLabel = "rad", longId = "rad")
    )
)

private val EXPANDED_PROB_ROWS = listOf(
    listOf(
        KeypadSlotSpec("gamma", "Γ(x)"),
        KeypadSlotSpec("normpdf", "normPdf"),
        KeypadSlotSpec("normcdf", "normCdf"),
        KeypadSlotSpec("invnorm", "invNorm")
    ),
    listOf(
        KeypadSlotSpec("binompdf", "binom"),
        KeypadSlotSpec("poissonpdf", "poisson"),
        KeypadSlotSpec("ncr", "nCr"),
        KeypadSlotSpec("npr", "nPr")
    ),
    listOf(
        KeypadSlotSpec("fact", "n!"),
        KeypadSlotSpec("exp", "eˣ"),
        KeypadSlotSpec("ln", "ln"),
        KeypadSlotSpec("abs", "|x|")
    )
)

private val EXPANDED_TRIG_STD_ROWS = listOf(
    listOf(
        KeypadSlotSpec("sin", "sin"),
        KeypadSlotSpec("cos", "cos"),
        KeypadSlotSpec("tan", "tan"),
        KeypadSlotSpec("cot", "cot")
    ),
    listOf(
        KeypadSlotSpec("sec", "sec"),
        KeypadSlotSpec("csc", "csc"),
        KeypadSlotSpec("asin", "arcsin"),
        KeypadSlotSpec("acos", "arccos")
    ),
    listOf(
        KeypadSlotSpec("atan", "arctan"),
        KeypadSlotSpec("acot", "arccot"),
        KeypadSlotSpec("asec", "arcsec"),
        KeypadSlotSpec("acsc", "arccsc")
    )
)

private val EXPANDED_TRIG_HYP_ROWS = listOf(
    listOf(
        KeypadSlotSpec("sinh", "sinh"),
        KeypadSlotSpec("cosh", "cosh"),
        KeypadSlotSpec("tanh", "tanh"),
        KeypadSlotSpec("coth", "coth")
    ),
    listOf(
        KeypadSlotSpec("sech", "sech"),
        KeypadSlotSpec("csch", "csch"),
        KeypadSlotSpec("asinh", "arsinh"),
        KeypadSlotSpec("acosh", "arcosh")
    ),
    listOf(
        KeypadSlotSpec("atanh", "artanh"),
        KeypadSlotSpec("acoth", "arcoth"),
        KeypadSlotSpec("asech", "arsech"),
        KeypadSlotSpec("acsch", "arcsch")
    )
)

private val EXPANDED_SYMBOL_ROWS = listOf(
    listOf(
        KeypadSlotSpec("e", "e", secondaryLabel = "eˣ", longId = "exp"),
        KeypadSlotSpec("π", "π", secondaryLabel = "∞", longId = "∞"),
        KeypadSlotSpec("i", "i", secondaryLabel = "∠", longId = "∠"),
        KeypadSlotSpec("t", "t", secondaryLabel = "z", longId = "z")
    ),
    listOf(
        KeypadSlotSpec("a", "a"),
        KeypadSlotSpec("b", "b"),
        KeypadSlotSpec("c", "c"),
        KeypadSlotSpec("k", "k", secondaryLabel = "n", longId = "n")
    ),
    listOf(
        KeypadSlotSpec("α", "α"),
        KeypadSlotSpec("β", "β"),
        KeypadSlotSpec("θ", "θ"),
        KeypadSlotSpec("φ", "φ")
    )
)

private val EXPANDED_MATRIX_ROWS = listOf(
    listOf(
        KeypadSlotSpec("matrix", "Матрица"),
        KeypadSlotSpec("vec2", "vec₂", secondaryLabel = "vec₃", longId = "vec3"),
        KeypadSlotSpec("rref", "rref"),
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
        KeypadSlotSpec("y", "y", secondaryLabel = "i", longId = "i"),
        KeypadSlotSpec("=", "=", secondaryLabel = "≤ ≥", isComparisonMenu = true),
        KeypadSlotSpec("{}", "{ }")
    )
    CalculatorKeyboardMode.TRIGONOMETRY -> listOf(
        KeypadSlotSpec("asin", "asin"),
        KeypadSlotSpec("acos", "acos"),
        KeypadSlotSpec("atan", "atan"),
        KeypadSlotSpec("π", "π", secondaryLabel = "e", longId = "e")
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
    LiquidSegmentedSlider(
        options = CalculatorKeyboardMode.entries,
        selected = selected,
        label = { it.label },
        onSelect = onSelect,
        modifier = Modifier.fillMaxWidth(),
        height = rowHeight,
        cornerRadius = 14.dp,
        fontSize = 11.5.sp
    )
}

@Composable
fun EditingToolbar(
    keyHeight: Dp,
    onAction: (String) -> Unit,
    onLongAction: (String) -> Unit
) {
    // Trackpad-style horizontal cursor glide across the editing toolbar
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(keyHeight)
            .pointerInput(onAction) {
                var accumPx = 0f
                val stepPx = 26.dp.toPx().coerceAtLeast(18f)
                detectHorizontalDragGestures(
                    onDragStart = { accumPx = 0f },
                    onDragEnd = { accumPx = 0f },
                    onDragCancel = { accumPx = 0f },
                    onHorizontalDrag = { change, dragAmount ->
                        accumPx += dragAmount
                        while (accumPx >= stepPx) {
                            change.consume()
                            accumPx -= stepPx
                            onAction("→")
                        }
                        while (accumPx <= -stepPx) {
                            change.consume()
                            accumPx += stepPx
                            onAction("←")
                        }
                    }
                )
            },
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        EDITING_ROW_KEYS.forEach { spec ->
            CalculatorKey(
                label = spec.label,
                secondaryLabel = spec.secondaryLabel,
                iconRes = spec.iconRes,
                modifier = Modifier.weight(1f).fillMaxHeight(),
                height = keyHeight,
                role = KeypadKeyRole.UTILITY,
                cornerRadius = 15.dp,
                fontSize = when (spec.id) {
                    "←", "→", "⌫" -> 15.5.sp
                    "a/b" -> 13.sp
                    "(", ")" -> 16.sp
                    else -> 16.5.sp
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
    Row(
        modifier = Modifier.fillMaxWidth().height(rowHeight),
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        DirectionalSlideSwitch(
            targetState = mode,
            ordinalOf = { it.ordinal },
            modifier = Modifier.weight(4f).fillMaxHeight(),
            slideFraction = 0.16f
        ) { currentMode ->
            val contextKeys = remember(currentMode) { contextKeysForMode(currentMode) }
            Row(
                modifier = Modifier.fillMaxSize(),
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
    decimalSeparator: Char = ',',
    onKey: (String) -> Unit,
    onLongKey: (String) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        MAIN_KEYPAD_ROWS.forEach { row ->
            Row(modifier = Modifier.fillMaxWidth().height(keyHeight), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { rawKey ->
                    val isEqualsSlot = rawKey == "="
                    val displayLabel = when {
                        isEqualsSlot && algebraMode -> "Решить"
                        rawKey == "," -> decimalSeparator.toString()
                        else -> rawKey
                    }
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
                            rawKey == "," || rawKey == "." -> 23.sp
                            isOperator || isEqualsSlot -> 22.sp
                            rawKey == "AC" || rawKey == "()" -> 16.sp
                            else -> 20.sp
                        },
                        verticalGlyphOffset = if (rawKey == "," || rawKey == ".") (-3).dp else 0.dp,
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
    val physConstants = remember { PhysicalConstants.all }
    var selectedConstCategory by remember { mutableStateOf(PhysicalConstantCategory.UNIVERSAL) }
    var analysisSubTab by remember { mutableStateOf(AnalysisSubTab.CALCULUS) }
    var trigSubTab by remember { mutableStateOf(TrigSubTab.TRIG) }
    var symbolsSubTab by remember { mutableStateOf(SymbolsSubTab.LETTERS) }

    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        LiquidSegmentedSlider(
            options = ExpandedKeyboardTab.entries,
            selected = selectedTab,
            label = { it.label },
            onSelect = onSelectTab,
            modifier = Modifier.fillMaxWidth(),
            height = modeRowHeight,
            cornerRadius = 14.dp,
            fontSize = 11.sp,
            horizontalItemPadding = 2.dp
        )

        // Uniform in-place content matching exact keypad center budget
        DirectionalSlideSwitch(
            targetState = selectedTab,
            ordinalOf = { it.ordinal },
            modifier = Modifier.weight(1f).fillMaxWidth()
        ) { tab ->
            when (tab) {
                ExpandedKeyboardTab.ANALYSIS -> {
                    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        LiquidSegmentedSlider(
                            options = AnalysisSubTab.entries,
                            selected = analysisSubTab,
                            label = { it.label },
                            onSelect = { analysisSubTab = it },
                            modifier = Modifier.fillMaxWidth(),
                            height = 36.dp,
                            cornerRadius = 14.dp,
                            fontSize = 11.5.sp
                        )
                        DirectionalSlideSwitch(
                            targetState = analysisSubTab,
                            ordinalOf = { it.ordinal },
                            modifier = Modifier.weight(1f).fillMaxWidth()
                        ) { subTab ->
                            val rows = when (subTab) {
                                AnalysisSubTab.CALCULUS -> EXPANDED_ANALYSIS_ROWS
                                AnalysisSubTab.DISCRETE -> EXPANDED_DISCRETE_ROWS
                                AnalysisSubTab.PROB -> EXPANDED_PROB_ROWS
                            }
                            Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                rows.forEach { row ->
                                    Row(
                                        modifier = Modifier.weight(1f).fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        row.forEach { spec ->
                                            CalculatorKey(
                                                label = spec.label,
                                                secondaryLabel = spec.secondaryLabel,
                                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                                height = bottomRowHeight,
                                                role = KeypadKeyRole.UTILITY,
                                                cornerRadius = 16.dp,
                                                fontSize = when {
                                                    spec.label.length >= 6 -> 12.sp
                                                    spec.label.length >= 4 -> 13.5.sp
                                                    else -> 16.sp
                                                },
                                                onClick = { onInsertAction(spec.id) },
                                                onLongClick = spec.longId?.let { lid -> { onInsertAction(lid) } }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                ExpandedKeyboardTab.TRIG -> {
                    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        LiquidSegmentedSlider(
                            options = TrigSubTab.entries,
                            selected = trigSubTab,
                            label = { it.label },
                            onSelect = { trigSubTab = it },
                            modifier = Modifier.fillMaxWidth(),
                            height = 36.dp,
                            cornerRadius = 14.dp,
                            fontSize = 11.5.sp
                        )
                        DirectionalSlideSwitch(
                            targetState = trigSubTab,
                            ordinalOf = { it.ordinal },
                            modifier = Modifier.weight(1f).fillMaxWidth()
                        ) { subTab ->
                            val rows = if (subTab == TrigSubTab.TRIG) EXPANDED_TRIG_STD_ROWS else EXPANDED_TRIG_HYP_ROWS
                                Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    rows.forEach { row ->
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
                                        cornerRadius = 15.dp,
                                        fontSize = when {
                                            spec.label.length >= 6 -> 11.sp
                                            spec.label.length >= 4 -> 12.5.sp
                                            else -> 14.5.sp
                                        },
                                        onClick = { onInsertAction(spec.id) }
                                    )
                                }
                            }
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
                                        secondaryLabel = spec.secondaryLabel,
                                        modifier = Modifier.weight(1f).fillMaxHeight(),
                                        height = bottomRowHeight,
                                        role = KeypadKeyRole.UTILITY,
                                        cornerRadius = 16.dp,
                                        fontSize = when {
                                            spec.label.length >= 7 -> 11.5.sp
                                            spec.label.length >= 4 -> 13.sp
                                            else -> 15.sp
                                        },
                                        onClick = { onInsertAction(spec.id) },
                                        onLongClick = spec.longId?.let { lid -> { onInsertAction(lid) } }
                                    )
                                }
                            }
                        }
                    }
                }
                ExpandedKeyboardTab.SYMBOLS -> {
                    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        LiquidSegmentedSlider(
                            options = SymbolsSubTab.entries,
                            selected = symbolsSubTab,
                            label = { it.label },
                            onSelect = { symbolsSubTab = it },
                            modifier = Modifier.fillMaxWidth(),
                            height = 36.dp,
                            cornerRadius = 14.dp,
                            fontSize = 11.5.sp
                        )
                        DirectionalSlideSwitch(
                            targetState = symbolsSubTab,
                            ordinalOf = { it.ordinal },
                            modifier = Modifier.weight(1f).fillMaxWidth()
                        ) { subTab ->
                            Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        if (subTab == SymbolsSubTab.LETTERS) {
                            EXPANDED_SYMBOL_ROWS.forEach { row ->
                                Row(
                                    modifier = Modifier.weight(1f).fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    row.forEach { spec ->
                                        CalculatorKey(
                                            label = spec.label,
                                            secondaryLabel = spec.secondaryLabel,
                                            modifier = Modifier.weight(1f).fillMaxHeight(),
                                            height = bottomRowHeight,
                                            role = KeypadKeyRole.UTILITY,
                                            cornerRadius = 15.dp,
                                            fontSize = 16.sp,
                                            onClick = { onInsertAction(spec.id) },
                                            onLongClick = spec.longId?.let { lid -> { onInsertAction(lid) } }
                                        )
                                    }
                                }
                            }
                        } else {
                            val filteredConstants = remember(selectedConstCategory, physConstants) {
                                physConstants.filter { it.category == selectedConstCategory }
                            }
                            LiquidSegmentedSlider(
                                options = PhysicalConstantCategory.entries,
                                selected = selectedConstCategory,
                                label = { it.label },
                                onSelect = { selectedConstCategory = it },
                                modifier = Modifier.fillMaxWidth(),
                                height = 32.dp,
                                cornerRadius = 12.dp,
                                fontSize = 10.5.sp,
                                horizontalItemPadding = 2.dp
                            )
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                filteredConstants.chunked(3).forEach { rowSpecs ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth().height(52.dp),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        rowSpecs.forEach { spec ->
                                            ConstantGridKey(
                                                spec = spec,
                                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                                onClick = { onInsertPhysicalConstant(spec) }
                                            )
                                        }
                                        repeat(3 - rowSpecs.size) {
                                            Spacer(Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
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
                iconRes = R.drawable.ic_arrow_left,
                modifier = Modifier.weight(1f).fillMaxHeight(),
                height = bottomRowHeight,
                role = KeypadKeyRole.UTILITY,
                cornerRadius = 16.dp,
                fontSize = 17.sp,
                onClick = { onEditAction("←") }
            )
            CalculatorKey(
                label = "→",
                iconRes = R.drawable.ic_arrow_right,
                modifier = Modifier.weight(1f).fillMaxHeight(),
                height = bottomRowHeight,
                role = KeypadKeyRole.UTILITY,
                cornerRadius = 16.dp,
                fontSize = 17.sp,
                onClick = { onEditAction("→") }
            )
            CalculatorKey(
                label = "⌫",
                iconRes = R.drawable.ic_backspace,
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
            val styledSymbol = remember(spec.symbol) { formatConstantSymbolStyled(spec.symbol) }
            Text(
                text = styledSymbol,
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

internal fun formatConstantSymbolStyled(symbol: String): AnnotatedString = buildAnnotatedString {
    val idx = symbol.indexOf('_')
    if (idx > 0 && idx < symbol.lastIndex) {
        append(symbol.substring(0, idx))
        withStyle(SpanStyle(baselineShift = BaselineShift.Subscript, fontSize = 11.sp, fontWeight = FontWeight.Medium)) {
            append(symbol.substring(idx + 1))
        }
    } else {
        append(symbol)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CalculatorKey(
    label: String,
    modifier: Modifier = Modifier,
    height: Dp,
    secondaryLabel: String? = null,
    @DrawableRes iconRes: Int? = null,
    isPrimary: Boolean = false,
    isUtility: Boolean = false,
    role: KeypadKeyRole? = null,
    cornerRadius: Dp = 18.dp,
    enabled: Boolean = true,
    fontSize: TextUnit = 19.sp,
    verticalGlyphOffset: Dp = 0.dp,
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
        KeypadKeyRole.CLEAR -> if (isDark) Color(0xFFFF7A73) else Color(0xFFBA1A1A)
        KeypadKeyRole.UTILITY, KeypadKeyRole.DIGIT -> colorScheme.onSurface
    }

    val interactionSource = remember { MutableInteractionSource() }
    val pressedState = interactionSource.collectIsPressedAsState()
    val reduceMotion = LocalReduceMotion.current
    val pressAnim = remember { Animatable(0f) }
    var wasPressedOnce by remember { mutableStateOf(false) }

    LaunchedEffect(pressedState.value, enabled, reduceMotion) {
        if (reduceMotion || !enabled) {
            pressAnim.snapTo(0f)
        } else if (pressedState.value) {
            wasPressedOnce = true
            withContext(FullMotionDurationScale) {
                pressAnim.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(dampingRatio = 0.86f, stiffness = 1500f)
                )
            }
        } else if (wasPressedOnce) {
            withContext(FullMotionDurationScale) {
                // Guarantee visible tactile cushion even on ultra-fast 15ms taps
                if (pressAnim.value < 0.72f) {
                    pressAnim.animateTo(
                        targetValue = 0.85f,
                        animationSpec = tween(durationMillis = 36, easing = FastOutSlowInEasing)
                    )
                }
                pressAnim.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(dampingRatio = 0.62f, stiffness = 520f)
                )
            }
        }
    }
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
    val primaryBorder = remember(isDark, resolvedRole) {
        if (resolvedRole == KeypadKeyRole.PRIMARY_GLASS) {
            BorderStroke(1.dp, Color.White.copy(alpha = if (isDark) 0.22f else 0.40f))
        } else null
    }

    Surface(
        modifier = modifier
            .height(height)
            .graphicsLayer {
                if (!reduceMotion) {
                    val s = 1f - 0.068f * pressAnim.value
                    scaleX = s
                    scaleY = s
                }
            }
            .then(interactiveModifier)
            .semantics {
                contentDescription = buildAccessibleKeyDescription(label, secondaryLabel)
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
                    val glow = pressAnim.value
                    if (glow > 0.01f) {
                        drawRect(
                            color = (if (resolvedRole == KeypadKeyRole.PRIMARY_GLASS) Color.White else colorScheme.primary)
                                .copy(alpha = (if (isDark) 0.18f else 0.14f) * glow)
                        )
                    }
                }
        ) {
            if (secondaryLabel != null) {
                val smallCorner = cornerRadius <= 16.dp
                Text(
                    text = secondaryLabel,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = if (smallCorner) 9.5.sp else 10.sp,
                        lineHeight = if (smallCorner) 10.sp else 10.5.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = foreground.copy(alpha = if (pressedState.value) 0.98f else 0.80f),
                    maxLines = 1,
                    modifier = Modifier.align(Alignment.TopEnd).padding(
                        top = if (smallCorner) 2.5.dp else 3.5.dp,
                        end = if (smallCorner) 5.dp else 6.5.dp
                    )
                )
            }
            if (iconRes != null) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    tint = if (enabled) foreground else foreground.copy(alpha = 0.5f),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(top = if (secondaryLabel != null) 4.dp else 0.dp)
                        .size(20.dp)
                )
            } else {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = fontSize),
                    fontWeight = if (label == "," || label == ".") FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .offset(y = verticalGlyphOffset)
                        .padding(top = if (secondaryLabel != null) 4.dp else 0.dp)
                )
            }
        }
    }
}

internal fun accessibleSymbolName(symbol: String): String = when (symbol) {
    "−", "-" -> "минус"
    "÷" -> "деление"
    "×" -> "умножение"
    "+" -> "плюс"
    "√" -> "квадратный корень"
    "∛" -> "кубический корень"
    "ⁿ√" -> "корень n-й степени"
    "a/b" -> "дробь"
    "^" -> "степень"
    "x²" -> "квадрат"
    "⌫" -> "удалить"
    "AC" -> "очистить"
    "=" -> "равно"
    "Решить" -> "решить уравнение"
    "±" -> "смена знака"
    "←" -> "курсор влево"
    "→" -> "курсор вправо"
    "(" -> "открывающая скобка"
    ")" -> "закрывающая скобка"
    "()" -> "скобки"
    "|x|" -> "модуль"
    "%" -> "процент"
    "!" -> "факториал"
    "Ans" -> "предыдущий ответ"
    "," -> "десятичная запятая"
    "." -> "десятичная точка"
    "{ }" -> "система уравнений"
    else -> symbol
}

private fun buildAccessibleKeyDescription(label: String, secondaryLabel: String?): String {
    val primary = accessibleSymbolName(label)
    return if (secondaryLabel != null) {
        "$primary, долгое нажатие: ${accessibleSymbolName(secondaryLabel)}"
    } else {
        primary
    }
}
