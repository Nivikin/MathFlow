package com.mathflow.app.ui

import android.os.Build
import com.mathflow.app.ui.components.rememberCopyController
import com.mathflow.app.ui.theme.currentLiquidPalette
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mathflow.app.R
import com.mathflow.app.engine.EngineStrings
import com.mathflow.app.engine.MathDisplayFormatter
import com.mathflow.app.engine.SolutionStep
import com.mathflow.app.export.MathLatexExporter
import com.mathflow.app.input.MathFieldSerializer
import com.mathflow.app.ui.components.FullMotionDurationScale
import com.mathflow.app.ui.components.LiquidHeaderActionPill
import com.mathflow.app.ui.components.LiquidSegmentedSlider
import com.mathflow.app.ui.components.MathFlowChromeTokens
import com.mathflow.app.ui.components.MathFlowTopBar
import com.mathflow.app.ui.export.MathCardExporter
import com.mathflow.app.ui.export.MathPdfExporter
import com.mathflow.app.ui.export.PdfSection
import com.mathflow.app.ui.components.LocalReduceMotion
import com.mathflow.app.ui.theme.liquidGlassBorderBrush
import com.mathflow.app.ui.theme.liquidGlassSurfaceColor
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private enum class StepWalkthroughMode(private val labelRu: String, private val labelEn: String) {
    ALL("Все шаги", "All steps"),
    INTERACTIVE("По шагам", "Step-by-step");

    val label: String get() = EngineStrings.t(labelRu, labelEn)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SolutionStepsScreen(
    expression: String,
    result: String,
    steps: List<SolutionStep>,
    decimalSeparator: Char,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val haptic = LocalHapticFeedback.current
    val colorScheme = MaterialTheme.colorScheme
    val reduceMotion = LocalReduceMotion.current
    val liquid = currentLiquidPalette()
    val isDark = liquid.isDark
    val isAmoled = liquid.isAmoled
    val copyController = rememberCopyController("MathFlow")

    val glassSurface = liquid.cardSurface
    val glassBorder = liquid.cardBorder

    var walkthroughMode by remember { mutableStateOf(StepWalkthroughMode.ALL) }
    var activeStepIdx by remember(steps.size) { mutableIntStateOf(0) }
    val expandedHints = remember { mutableStateMapOf<Int, Boolean>() }
    val listState = rememberLazyListState()

    var copiedFlag by remember { mutableStateOf(false) }
    LaunchedEffect(copiedFlag) {
        if (copiedFlag) {
            delay(1100L)
            copiedFlag = false
        }
    }

    LaunchedEffect(walkthroughMode, activeStepIdx) {
        if (walkthroughMode == StepWalkthroughMode.INTERACTIVE && steps.isNotEmpty()) {
            val targetItemIndex = (activeStepIdx + 1).coerceAtMost(steps.size + 1)
            runCatching {
                withContext(FullMotionDurationScale) {
                    listState.animateScrollToItem(targetItemIndex)
                }
            }
        }
    }

    fun copyFormulaQuietly(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        copyController.copy(clean)
        copiedFlag = true
    }

    val formattedExpression = remember(expression, decimalSeparator) {
        MathDisplayFormatter.format(expression, decimalSeparator)
    }
    val formattedResult = remember(result, decimalSeparator) {
        MathDisplayFormatter.format(result, decimalSeparator)
    }

    val visibleSteps = if (walkthroughMode == StepWalkthroughMode.INTERACTIVE) {
        steps.take((activeStepIdx + 1).coerceIn(1, steps.size.coerceAtLeast(1)))
    } else {
        steps
    }
    val showFinalAnswer = walkthroughMode == StepWalkthroughMode.ALL || activeStepIdx >= steps.lastIndex

    Surface(modifier = Modifier.fillMaxSize(), color = colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize()) {
            MathFlowTopBar(
                title = stringResource(R.string.steps_title),
                onBack = onClose,
                actions = {
                    if (copiedFlag) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = colorScheme.primaryContainer
                        ) {
                            Text(
                                text = stringResource(R.string.common_copied),
                                style = MaterialTheme.typography.labelSmall,
                                color = colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                    LiquidHeaderActionPill(
                        text = "LaTeX",
                        onClick = {
                            val latexBody = buildString {
                                append(MathLatexExporter.expressionToLatex(expression))
                                val resLatex = MathLatexExporter.expressionToLatex(result)
                                if (resLatex.isNotBlank()) {
                                    append(" = ")
                                    append(resLatex)
                                }
                            }
                            copyFormulaQuietly(latexBody)
                        }
                    )
                    LiquidHeaderActionPill(
                        text = "PDF",
                        onClick = {
                            val sections = buildList {
                                add(PdfSection(resources.getString(R.string.steps_pdf_source), MathDisplayFormatter.format(expression, decimalSeparator)))
                                steps.forEachIndexed { idx, s ->
                                    add(
                                        PdfSection(
                                            heading = resources.getString(R.string.steps_pdf_step_heading, idx + 1, s.title),
                                            body = MathDisplayFormatter.format(s.formula, decimalSeparator),
                                            detail = s.explanation
                                        )
                                    )
                                }
                            }
                            MathPdfExporter.shareVectorPdf(
                                context = context,
                                fileName = "mathflow_solution.pdf",
                                title = resources.getString(R.string.steps_title),
                                subtitle = resources.getString(R.string.steps_pdf_subtitle),
                                sections = sections,
                                footer = resources.getString(R.string.steps_export_answer, MathDisplayFormatter.format(result, decimalSeparator))
                            )
                        }
                    )
                    LiquidHeaderActionPill(
                        text = "PNG",
                        onClick = {
                            val cardLines = buildList {
                                add(resources.getString(R.string.steps_card_task, MathDisplayFormatter.format(expression, decimalSeparator)))
                                steps.forEachIndexed { idx, s ->
                                    add("${idx + 1}. ${s.title}: ${MathDisplayFormatter.format(s.formula, decimalSeparator)}")
                                }
                            }
                            MathCardExporter.shareResultCard(
                                context = context,
                                title = resources.getString(R.string.steps_title),
                                lines = cardLines,
                                highlightFooter = resources.getString(R.string.steps_export_answer, MathDisplayFormatter.format(result, decimalSeparator))
                            )
                        }
                    )
                }
            )

            if (steps.size >= 2) {
                LiquidSegmentedSlider(
                    options = StepWalkthroughMode.entries,
                    selected = walkthroughMode,
                    label = { it.label },
                    onSelect = { chosen ->
                        walkthroughMode = chosen
                        if (chosen == StepWalkthroughMode.INTERACTIVE) {
                            activeStepIdx = 0
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 4.dp),
                    height = MathFlowChromeTokens.SegmentedHeight,
                    cornerRadius = MathFlowChromeTokens.SegmentedCornerRadius,
                    fontSize = 11.5.sp
                )
            }

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (formattedExpression.isNotBlank()) {
                    item(key = "source_expr") {
                        val givenDesc = stringResource(R.string.steps_given_cd, formattedExpression)
                        val copyExprLabel = stringResource(R.string.steps_copy_expr_label)
                        AnimatedStepReveal(staggerDelayMs = 0L, reduceMotion = reduceMotion) {
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = glassSurface,
                                border = BorderStroke(1.dp, glassBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(20.dp))
                                    .semantics { contentDescription = givenDesc }
                                    .combinedClickable(
                                        onClick = { copyFormulaQuietly(formattedExpression) },
                                        onLongClickLabel = copyExprLabel,
                                        onLongClick = { copyFormulaQuietly(formattedExpression) }
                                    )
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.steps_given_label),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colorScheme.onSurfaceVariant,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    StepFormulaView(
                                        rawFormula = expression,
                                        formattedText = formattedExpression,
                                        textSize = 20.sp,
                                        textColor = colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }

                itemsIndexed(visibleSteps, key = { index, step -> "$index-${step.title}" }) { index, step ->
                    val formulaText = remember(step.formula, decimalSeparator) {
                        MathDisplayFormatter.format(step.formula, decimalSeparator)
                    }
                    val prevFormulaText = remember(index, steps, formattedExpression, decimalSeparator) {
                        if (index == 0) formattedExpression
                        else MathDisplayFormatter.format(steps[index - 1].formula, decimalSeparator)
                    }
                    val explanationText = remember(step.explanation, decimalSeparator) {
                        step.explanation?.let { MathDisplayFormatter.format(it, decimalSeparator) }
                    }
                    val isFocused = walkthroughMode == StepWalkthroughMode.INTERACTIVE && index == activeStepIdx
                    val hintOpen = isFocused || (expandedHints[index] ?: (index == 0 && explanationText != null))
                    val staggerMs = if (walkthroughMode == StepWalkthroughMode.INTERACTIVE) 0L else (index + 1) * 55L

                    AnimatedStepReveal(staggerDelayMs = staggerMs, reduceMotion = reduceMotion) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Min),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            // Vertical Photomath-style timeline badge + connector rail
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.fillMaxHeight()
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = if (isFocused) colorScheme.primary else colorScheme.primaryContainer,
                                    contentColor = if (isFocused) colorScheme.onPrimary else colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = (index + 1).toString(),
                                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                                if (index < visibleSteps.lastIndex || showFinalAnswer) {
                                    Box(
                                        modifier = Modifier
                                            .width(2.dp)
                                            .weight(1f)
                                            .padding(top = 4.dp)
                                            .background(
                                                colorScheme.primary.copy(alpha = if (isFocused) 0.55f else 0.24f),
                                                RoundedCornerShape(1.dp)
                                            )
                                    )
                                }
                            }

                            // Step card
                            val stepCardDesc = stringResource(R.string.steps_item_cd, index + 1, steps.size, step.title, formulaText)
                            val copyStepLabel = stringResource(R.string.steps_copy_step_label)
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = if (isFocused) {
                                    colorScheme.primaryContainer.copy(alpha = if (isDark) 0.34f else 0.52f)
                                } else {
                                    glassSurface
                                },
                                border = if (isFocused) {
                                    BorderStroke(1.5.dp, colorScheme.primary.copy(alpha = 0.72f))
                                } else {
                                    BorderStroke(1.dp, glassBorder)
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(20.dp))
                                    .semantics { contentDescription = stepCardDesc }
                                    .combinedClickable(
                                        onClick = {
                                            if (explanationText != null) {
                                                expandedHints[index] = !(expandedHints[index] ?: (index == 0))
                                            }
                                        },
                                        onLongClickLabel = copyStepLabel,
                                        onLongClick = { copyFormulaQuietly(formulaText) }
                                    )
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = step.title,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (isFocused) colorScheme.primary else colorScheme.onSurfaceVariant,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (explanationText != null && !isFocused) {
                                            Text(
                                                text = if (hintOpen) stringResource(R.string.common_hide) else stringResource(R.string.steps_why),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = colorScheme.primary,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .clickable {
                                                        expandedHints[index] = !hintOpen
                                                    }
                                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }

                                    StepFormulaView(
                                        rawFormula = step.formula,
                                        formattedText = formulaText,
                                        previousFormattedText = prevFormulaText,
                                        highlightColor = colorScheme.primary,
                                        highlightBg = colorScheme.primaryContainer.copy(alpha = if (isDark) 0.45f else 0.72f),
                                        textSize = 19.sp,
                                        textColor = colorScheme.onSurface
                                    )

                                    if (explanationText != null && hintOpen) {
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = colorScheme.surfaceVariant.copy(alpha = if (isDark) 0.55f else 0.75f),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                text = explanationText,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (formattedResult.isNotBlank() && showFinalAnswer) {
                    item(key = "final_result") {
                        val finalDelay = if (walkthroughMode == StepWalkthroughMode.INTERACTIVE) 40L else (steps.size + 1) * 55L
                        val finalDesc = stringResource(R.string.steps_final_answer_cd, formattedResult)
                        val copyAnswerLabel = stringResource(R.string.steps_copy_answer_label)
                        AnimatedStepReveal(staggerDelayMs = finalDelay, reduceMotion = reduceMotion) {
                            Surface(
                                shape = RoundedCornerShape(22.dp),
                                color = colorScheme.primaryContainer.copy(alpha = if (isDark) 0.44f else 0.76f),
                                border = BorderStroke(1.2.dp, colorScheme.primary.copy(alpha = 0.45f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(22.dp))
                                    .semantics { contentDescription = finalDesc }
                                    .combinedClickable(
                                        onClick = { copyFormulaQuietly(formattedResult) },
                                        onLongClickLabel = copyAnswerLabel,
                                        onLongClick = { copyFormulaQuietly(formattedResult) }
                                    )
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 15.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.steps_answer_label),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = colorScheme.primary
                                    )
                                    StepFormulaView(
                                        rawFormula = result,
                                        formattedText = formattedResult,
                                        textSize = 23.sp,
                                        textColor = colorScheme.onSurface
                                    )
                                    val intervals = remember(result) { parseIntervalNumberLine(result) }
                                    if (intervals.isNotEmpty()) {
                                        InequalityNumberLineView(
                                            intervals = intervals,
                                            decimalSeparator = decimalSeparator,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(top = 6.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Bottom Interactive Photomath Step Player Bar
            if (walkthroughMode == StepWalkthroughMode.INTERACTIVE && steps.isNotEmpty()) {
                Surface(
                    color = glassSurface,
                    border = BorderStroke(1.dp, glassBorder),
                    shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                if (activeStepIdx > 0) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    activeStepIdx -= 1
                                }
                            },
                            enabled = activeStepIdx > 0,
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_arrow_left),
                                contentDescription = stringResource(R.string.steps_prev_cd),
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        Text(
                            text = stringResource(R.string.onb_step_counter, activeStepIdx + 1, steps.size),
                            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.SemiBold,
                            color = colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )

                        Button(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                if (activeStepIdx < steps.lastIndex) {
                                    activeStepIdx += 1
                                } else {
                                    walkthroughMode = StepWalkthroughMode.ALL
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
                        ) {
                            Text(
                                if (activeStepIdx < steps.lastIndex) stringResource(R.string.steps_next) else stringResource(R.string.common_done),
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

@Composable
private fun AnimatedStepReveal(
    staggerDelayMs: Long,
    reduceMotion: Boolean,
    content: @Composable () -> Unit
) {
    val progress = remember { Animatable(if (reduceMotion) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!reduceMotion && progress.value < 0.99f) {
            if (staggerDelayMs > 0L) delay(staggerDelayMs)
            withContext(FullMotionDurationScale) {
                progress.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(dampingRatio = 0.84f, stiffness = 420f)
                )
            }
        } else {
            progress.snapTo(1f)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                val p = progress.value.coerceIn(0f, 1f)
                alpha = p
                translationY = (1f - p) * 26.dp.toPx()
                val s = 0.95f + 0.05f * p
                scaleX = s
                scaleY = s
            }
    ) {
        content()
    }
}

@Composable
private fun StepFormulaView(
    rawFormula: String,
    formattedText: String,
    textSize: TextUnit,
    textColor: Color,
    previousFormattedText: String? = null,
    highlightColor: Color = textColor,
    highlightBg: Color = Color.Transparent
) {
    val doc = remember(rawFormula) {
        val trimmed = rawFormula.trim()
        val has2DStructure = '/' in trimmed || '^' in trimmed || '√' in trimmed || "sqrt(" in trimmed
        val safeFor2D = has2DStructure &&
            '\n' !in trimmed &&
            '[' !in trimmed &&
            '⇒' !in trimmed &&
            '∈' !in trimmed &&
            trimmed.count { it == '=' } <= 1 &&
            !trimmed.any { it.code in 0x0400..0x04FF }
        if (!safeFor2D) null
        else if ('=' in trimmed) {
            // Если формула вида "левая часть = правая часть", рендерим 2D только если обе части корректно сериализуются
            val parts = trimmed.split('=')
            if (parts.size == 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
                runCatching { MathFieldSerializer.fromTextForDisplay(trimmed) }.getOrNull()
            } else null
        } else {
            runCatching { MathFieldSerializer.fromTextForDisplay(trimmed) }.getOrNull()
        }
    }

    if (doc != null) {
        MathFieldView(
            document = doc,
            serializedText = rawFormula,
            compact = true,
            onMoveCursor = { _, _ -> },
            modifier = Modifier.fillMaxWidth(),
            readOnly = true,
            textSize = textSize,
            textColor = textColor
        )
    } else {
        val styledText = remember(formattedText, previousFormattedText, highlightColor, highlightBg) {
            buildHighlightedStepFormula(
                previous = previousFormattedText,
                current = formattedText,
                accentColor = highlightColor,
                highlightBackground = highlightBg
            )
        }
        Text(
            text = styledText,
            style = MaterialTheme.typography.titleMedium.copy(
                fontSize = textSize,
                fontFeatureSettings = "tnum"
            ),
            fontWeight = FontWeight.SemiBold,
            color = textColor
        )
    }
}

/**
 * Photomath-style diff highlighter: visually emphasizes either the changed span compared to
 * [previous] or the newly derived right-hand side after `⇒` / `=`.
 */
internal fun buildHighlightedStepFormula(
    previous: String?,
    current: String,
    accentColor: Color,
    highlightBackground: Color
): AnnotatedString {
    if (current.isEmpty() || highlightBackground == Color.Transparent) {
        return AnnotatedString(current)
    }
    val highlightRange: IntRange? = run {
        // 1) If the step explicitly introduces a consequence ("... ⇒ result"), highlight after ⇒
        val arrowIdx = current.lastIndexOf('⇒')
        if (arrowIdx >= 0 && arrowIdx + 1 < current.length) {
            val start = (arrowIdx + 1).let { idx ->
                var s = idx
                while (s < current.length && current[s] == ' ') s++
                s
            }
            if (start < current.length) return@run start until current.length
        }
        // 2) Compare against previous step formula to isolate the exact simplified/changed span
        val prev = previous?.trim().orEmpty()
        if (prev.isNotEmpty() && prev != current) {
            var prefix = 0
            val minLen = minOf(prev.length, current.length)
            while (prefix < minLen && prev[prefix] == current[prefix]) prefix++
            var suffix = 0
            while (suffix < minLen - prefix &&
                prev[prev.length - 1 - suffix] == current[current.length - 1 - suffix]
            ) {
                suffix++
            }
            val start = prefix
            val endExclusive = current.length - suffix
            if (endExclusive > start && (prefix > 0 || suffix > 0) && (endExclusive - start) < current.length) {
                return@run start until endExclusive
            }
        }
        // 3) Fallback for "= result" lines: highlight the computed RHS after the last '='
        val eqIdx = current.lastIndexOf('=')
        if (eqIdx > 0 && eqIdx + 1 < current.length) {
            var start = eqIdx + 1
            while (start < current.length && current[start] == ' ') start++
            if (start < current.length) return@run start until current.length
        }
        null
    }

    if (highlightRange == null || highlightRange.first > highlightRange.last) {
        return AnnotatedString(current)
    }
    return buildAnnotatedString {
        if (highlightRange.first > 0) append(current.substring(0, highlightRange.first))
        withStyle(
            SpanStyle(
                color = accentColor,
                background = highlightBackground,
                fontWeight = FontWeight.Bold
            )
        ) {
            append(current.substring(highlightRange.first, highlightRange.last + 1))
        }
        if (highlightRange.last + 1 < current.length) {
            append(current.substring(highlightRange.last + 1))
        }
    }
}

internal data class IntervalSegment(
    val left: Double?,      // null = -∞
    val right: Double?,     // null = +∞
    val leftClosed: Boolean,
    val rightClosed: Boolean,
    val leftLabel: String? = null,
    val rightLabel: String? = null
)

/**
 * Parses MathFlow inequality solutions like `x ∈ (−∞; 2) ∪ (3; +∞)`, `x ∈ [−√2; √2]`,
 * or `x ∈ ℝ` into visual intervals for the school-style number line (метод интервалов).
 */
internal fun parseIntervalNumberLine(result: String): List<IntervalSegment> {
    if ('∈' !in result && '∪' !in result) return emptyList()
    if ('ℝ' in result) {
        return listOf(IntervalSegment(left = null, right = null, leftClosed = false, rightClosed = false))
    }
    val norm = result
        .replace('−', '-')
        .replace('–', '-')
        .replace("inf", "∞", ignoreCase = true)
    val regex = Regex("""([(\[])\s*([^;()\[\]]+)\s*;\s*([^;()\[\]]+)\s*([)\]])""")
    val out = ArrayList<IntervalSegment>()
    for (m in regex.findAll(norm)) {
        val leftBracket = m.groupValues[1]
        val leftRaw = m.groupValues[2].trim()
        val rightRaw = m.groupValues[3].trim()
        val rightBracket = m.groupValues[4]
        val leftVal = if ('∞' in leftRaw) null else parseIntervalBound(leftRaw) ?: return emptyList()
        val rightVal = if ('∞' in rightRaw) null else parseIntervalBound(rightRaw) ?: return emptyList()
        out += IntervalSegment(
            left = leftVal,
            right = rightVal,
            leftClosed = leftBracket == "[",
            rightClosed = rightBracket == "]",
            leftLabel = if (leftVal != null) leftRaw.replace('-', '−') else null,
            rightLabel = if (rightVal != null) rightRaw.replace('-', '−') else null
        )
    }
    return out
}

private fun parseIntervalBound(raw: String): Double? {
    val clean = raw.trim().replace(',', '.')
    clean.toDoubleOrNull()?.let { return it }
    if ('/' in clean && '√' !in clean && 'π' !in clean) {
        val parts = clean.split('/')
        if (parts.size == 2) {
            val a = parts[0].trim().toDoubleOrNull()
            val b = parts[1].trim().toDoubleOrNull()
            if (a != null && b != null && b != 0.0) return a / b
        }
    }
    // Support exact symbolic bounds such as `−√2`, `√3/2`, `π/2`, `1 + √5`
    val evalExpr = clean
        .replace(Regex("""√(\d+(?:\.\d+)?)"""), "sqrt($1)")
        .replace("√(", "sqrt(")
        .replace("pi", "π", ignoreCase = true)
    return runCatching {
        when (val v = com.mathflow.app.engine.NumericExpressionEngine.evaluateValue(evalExpr, com.mathflow.app.engine.AngleMode.RAD)) {
            is com.mathflow.app.engine.NumericValue.Exact -> v.value.numerator.toDouble() / v.value.denominator.toDouble()
            is com.mathflow.app.engine.NumericValue.Approximate -> v.value.takeIf { it.isFinite() }
        }
    }.getOrNull()
}

@Composable
private fun InequalityNumberLineView(
    intervals: List<IntervalSegment>,
    decimalSeparator: Char,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val textMeasurer = rememberTextMeasurer()
    val labelStyle = remember(colorScheme) {
        TextStyle(color = colorScheme.onSurface, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
    val finiteBoundsWithLabels = remember(intervals) {
        val map = LinkedHashMap<Double, String>()
        for (seg in intervals) {
            if (seg.left != null) map.putIfAbsent(seg.left, seg.leftLabel ?: "")
            if (seg.right != null) map.putIfAbsent(seg.right, seg.rightLabel ?: "")
        }
        map.entries.sortedBy { it.key }
    }
    val summary = stringResource(R.string.steps_number_line_cd, intervals.size)

    Canvas(
        modifier = modifier
            .height(58.dp)
            .semantics { contentDescription = summary }
    ) {
        val padX = 20.dp.toPx()
        val axisY = size.height * 0.44f
        val leftEdge = padX
        val rightEdge = (size.width - padX).coerceAtLeast(leftEdge + 24f)
        val spanPx = rightEdge - leftEdge

        // Axis line + right arrow
        drawLine(colorScheme.onSurfaceVariant.copy(alpha = 0.6f), Offset(leftEdge, axisY), Offset(rightEdge, axisY), 1.6.dp.toPx(), StrokeCap.Round)
        val arr = 6.dp.toPx()
        drawLine(colorScheme.onSurfaceVariant.copy(alpha = 0.6f), Offset(rightEdge - arr, axisY - arr * 0.65f), Offset(rightEdge, axisY), 1.6.dp.toPx(), StrokeCap.Round)
        drawLine(colorScheme.onSurfaceVariant.copy(alpha = 0.6f), Offset(rightEdge - arr, axisY + arr * 0.65f), Offset(rightEdge, axisY), 1.6.dp.toPx(), StrokeCap.Round)

        fun mapBoundToX(v: Double): Float {
            if (finiteBoundsWithLabels.size <= 1) return leftEdge + spanPx * 0.5f
            val lo = finiteBoundsWithLabels.first().key
            val hi = finiteBoundsWithLabels.last().key
            val t = if (hi - lo > 1e-12) ((v - lo) / (hi - lo)).toFloat().coerceIn(0f, 1f) else 0.5f
            return leftEdge + spanPx * (0.20f + 0.60f * t)
        }

        val accent = colorScheme.primary
        val hatchColor = accent.copy(alpha = 0.35f)
        val hatchH = 9.dp.toPx()
        val hatchStep = 7.dp.toPx()

        for (seg in intervals) {
            val sx = if (seg.left == null) leftEdge + 4.dp.toPx() else mapBoundToX(seg.left)
            val ex = if (seg.right == null) rightEdge - 8.dp.toPx() else mapBoundToX(seg.right)
            if (ex > sx) {
                drawLine(accent, Offset(sx, axisY), Offset(ex, axisY), 4.dp.toPx(), StrokeCap.Round)
                var hx = sx + 3.dp.toPx()
                while (hx < ex - 2.dp.toPx()) {
                    drawLine(hatchColor, Offset(hx, axisY), Offset((hx + hatchH * 0.55f).coerceAtMost(ex), axisY - hatchH), 1.4.dp.toPx(), StrokeCap.Round)
                    hx += hatchStep
                }
            }
            if (seg.left != null) {
                val x = mapBoundToX(seg.left)
                if (seg.leftClosed) {
                    drawCircle(accent, radius = 5.dp.toPx(), center = Offset(x, axisY))
                } else {
                    drawCircle(colorScheme.surface, radius = 5.dp.toPx(), center = Offset(x, axisY))
                    drawCircle(accent, radius = 5.dp.toPx(), center = Offset(x, axisY), style = Stroke(width = 2.dp.toPx()))
                }
            }
            if (seg.right != null) {
                val x = mapBoundToX(seg.right)
                if (seg.rightClosed) {
                    drawCircle(accent, radius = 5.dp.toPx(), center = Offset(x, axisY))
                } else {
                    drawCircle(colorScheme.surface, radius = 5.dp.toPx(), center = Offset(x, axisY))
                    drawCircle(accent, radius = 5.dp.toPx(), center = Offset(x, axisY), style = Stroke(width = 2.dp.toPx()))
                }
            }
        }

        for ((v, rawLbl) in finiteBoundsWithLabels) {
            val x = mapBoundToX(v)
            val txt = if (rawLbl.isNotBlank() && ('√' in rawLbl || 'π' in rawLbl || '/' in rawLbl)) {
                rawLbl.replace('.', decimalSeparator)
            } else {
                com.mathflow.app.engine.NumericExpressionEngine.formatApproximation(v, 3)
                    .replace('.', decimalSeparator)
                    .replace('-', '−')
            }
            val measured = textMeasurer.measure(txt, labelStyle)
            val tx = (x - measured.size.width * 0.5f).coerceIn(2f, (size.width - measured.size.width - 2f).coerceAtLeast(2f))
            drawText(textMeasurer, txt, Offset(tx, axisY + 9.dp.toPx()), labelStyle)
        }
    }
}
