package com.mathflow.app.ui

import com.mathflow.app.ui.theme.LocalAppLanguage
import com.mathflow.app.ui.theme.currentLiquidPalette

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick as accessibilityClick
import androidx.compose.ui.semantics.role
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
import com.mathflow.app.engine.EngineStrings
import com.mathflow.app.engine.PhysicalConstantCategory
import com.mathflow.app.engine.PhysicalConstantSpec
import com.mathflow.app.engine.PhysicalConstants
import com.mathflow.app.ui.components.DirectionalSlideSwitch
import com.mathflow.app.ui.components.LiquidSegmentedSlider
import com.mathflow.app.ui.components.LocalReduceMotion
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.launch


@Composable
fun KeyboardModeRow(
    selected: CalculatorKeyboardMode,
    rowHeight: Dp,
    onSelect: (CalculatorKeyboardMode) -> Unit
) {
    @Suppress("UNUSED_VARIABLE")
    val appLanguage = LocalAppLanguage.current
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
            label = stringResource(R.string.calc_more),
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
    val solveLabel = stringResource(R.string.calc_solve)
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        MAIN_KEYPAD_ROWS.forEach { row ->
            Row(modifier = Modifier.fillMaxWidth().height(keyHeight), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { rawKey ->
                    val isEqualsSlot = rawKey == "="
                    val displayLabel = when {
                        isEqualsSlot && algebraMode -> solveLabel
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
                            isEqualsSlot && algebraMode -> 13.sp
                            rawKey == "," || rawKey == "." -> 23.sp
                            isOperator || isEqualsSlot -> 22.sp
                            rawKey == "AC" || rawKey == "()" -> 16.sp
                            else -> 20.sp
                        },
                        verticalGlyphOffset = if (rawKey == "," || rawKey == ".") (-3).dp else 0.dp,
                        onClick = { onKey(if (isEqualsSlot) "=" else displayLabel) },
                        onLongClick = hint?.let { { onLongKey(rawKey) } }
                    )
                }
            }
        }
    }
}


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
    @Suppress("UNUSED_VARIABLE")
    val appLanguage = LocalAppLanguage.current
    val resolvedRole = role ?: when {
        isPrimary -> KeypadKeyRole.PRIMARY_GLASS
        isUtility -> KeypadKeyRole.UTILITY
        else -> KeypadKeyRole.DIGIT
    }
    val colorScheme = MaterialTheme.colorScheme
    val isDark = currentLiquidPalette().isDark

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
    val reduceMotion = LocalReduceMotion.current
    val pressAnim = remember { Animatable(0f) }
    var touchPoint by remember { mutableStateOf(Offset.Unspecified) }

    // Collect press/release pairs directly so a fast tap cannot be conflated into
    // a single Boolean and does not recompose the key or its text.
    LaunchedEffect(interactionSource, enabled, reduceMotion) {
        pressAnim.snapTo(0f)
        if (!enabled) return@LaunchedEffect
        interactionSource.interactions.filterIsInstance<PressInteraction>().collectLatest { event ->
            when {
                event is PressInteraction.Press -> {
                    touchPoint = event.pressPosition
                    pressAnim.snapTo(1f)
                }
                reduceMotion || event is PressInteraction.Cancel -> pressAnim.snapTo(0f)
                else -> pressAnim.animateTo(0f, tween(88, easing = LinearOutSlowInEasing))
            }
        }
    }
    val latestOnClick by rememberUpdatedState(onClick)
    val latestOnRepeat by rememberUpdatedState(onRepeatPress)

    val shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
    val interactiveModifier = if (onRepeatPress != null) {
        Modifier.semantics {
            this.role = Role.Button
            if (!enabled) disabled()
            accessibilityClick {
                if (enabled) latestOnClick()
                enabled
            }
        }.pointerInput(enabled) {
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
            .then(interactiveModifier)
            .graphicsLayer {
                val s = if (reduceMotion) 1f else 1f - 0.026f * pressAnim.value
                scaleX = s
                scaleY = s
            }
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
                .drawWithCache {
                    // Rebuild the lens for a new contact, never for a frame of the fade.
                    val point = touchPoint
                    val tint = if (primaryGlassBrush != null) Color.White else colorScheme.primary
                    val lens = if (point.isSpecified && size.minDimension > 0f) {
                        Brush.radialGradient(
                            colors = listOf(
                                tint.copy(alpha = if (isDark) 0.28f else 0.21f),
                                tint.copy(alpha = 0.045f)
                            ),
                            center = Offset(point.x.coerceIn(0f, size.width), point.y.coerceIn(0f, size.height)),
                            radius = size.maxDimension * 0.85f
                        )
                    } else null
                    onDrawBehind {
                        if (primaryGlassBrush != null && enabled) drawRect(brush = primaryGlassBrush)
                        val intensity = pressAnim.value
                        if (intensity > 0f && enabled) {
                            if (lens != null) drawRect(brush = lens, alpha = intensity)
                            else drawRect(color = tint, alpha = 0.14f * intensity)
                        }
                        if (topGlintBrush != null) {
                            drawLine(
                                brush = topGlintBrush,
                                start = Offset(12f, 1.5f),
                                end = Offset(size.width - 12f, 1.5f),
                                strokeWidth = 1.4f
                            )
                        }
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
                    color = foreground.copy(alpha = 0.84f),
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
                    overflow = TextOverflow.Ellipsis,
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
    "−", "-" -> EngineStrings.t("минус", "minus")
    "÷" -> EngineStrings.t("деление", "divide")
    "×" -> EngineStrings.t("умножение", "multiply")
    "+" -> EngineStrings.t("плюс", "plus")
    "√" -> EngineStrings.t("квадратный корень", "square root")
    "∛" -> EngineStrings.t("кубический корень", "cube root")
    "ⁿ√" -> EngineStrings.t("корень n-й степени", "nth root")
    "a/b" -> EngineStrings.t("дробь", "fraction")
    "^" -> EngineStrings.t("степень", "power")
    "x²" -> EngineStrings.t("квадрат", "squared")
    "⌫" -> EngineStrings.t("удалить", "backspace")
    "AC" -> EngineStrings.t("очистить", "all clear")
    "=" -> EngineStrings.t("равно", "equals")
    EngineStrings.t("Решить", "Solve"), "Solve" -> EngineStrings.t("решить уравнение", "solve equation")
    "±" -> EngineStrings.t("смена знака", "toggle sign")
    "←" -> EngineStrings.t("курсор влево", "cursor left")
    "→" -> EngineStrings.t("курсор вправо", "cursor right")
    "(" -> EngineStrings.t("открывающая скобка", "open parenthesis")
    ")" -> EngineStrings.t("закрывающая скобка", "close parenthesis")
    "()" -> EngineStrings.t("скобки", "parentheses")
    "|x|" -> EngineStrings.t("модуль", "absolute value")
    "%" -> EngineStrings.t("процент", "percent")
    "!" -> EngineStrings.t("факториал", "factorial")
    "Ans" -> EngineStrings.t("предыдущий ответ", "previous answer")
    "," -> EngineStrings.t("десятичная запятая", "decimal comma")
    "." -> EngineStrings.t("десятичная точка", "decimal point")
    "{ }" -> EngineStrings.t("система уравнений", "system of equations")
    else -> symbol
}

private fun buildAccessibleKeyDescription(label: String, secondaryLabel: String?): String {
    val primary = accessibleSymbolName(label)
    return if (secondaryLabel != null) {
        val secondary = accessibleSymbolName(secondaryLabel)
        EngineStrings.t("$primary, долгое нажатие: $secondary", "$primary, long press: $secondary")
    } else {
        primary
    }
}
