package com.mathflow.app.ui

import com.mathflow.app.ui.theme.currentLiquidPalette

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
    val isDark = currentLiquidPalette().isDark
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

