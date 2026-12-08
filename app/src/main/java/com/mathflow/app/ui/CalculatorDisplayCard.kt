package com.mathflow.app.ui

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.annotation.DrawableRes
import androidx.compose.ui.res.painterResource
import com.mathflow.app.R
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mathflow.app.input.MathFieldDocument
import com.mathflow.app.input.MathSlotRef
import com.mathflow.app.ui.components.LocalHapticsEnabled
import com.mathflow.app.ui.theme.horizontalFadingEdge
import com.mathflow.app.ui.theme.liquidGlassBorderBrush
import com.mathflow.app.ui.theme.liquidGlassSurfaceColor
import kotlin.math.abs
import kotlin.math.hypot
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CalculatorDisplayCard(
    document: MathFieldDocument,
    serializedExpression: String,
    onMoveCursor: (List<MathSlotRef>, Int) -> Unit,
    resultDocument: MathFieldDocument?,
    resultText: String,
    alternativeChips: List<AlternativeChip>,
    onChipClick: (AlternativeChip) -> Unit,
    onLongPressCopy: (String) -> Unit,
    resultIsError: Boolean,
    isIncomplete: Boolean,
    hasResult: Boolean,
    showDecimalPrimary: Boolean,
    equalsPulseNonce: Int,
    algebraMode: Boolean,
    compact: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onSmartPaste: (() -> Unit)? = null,
    onSwipeBackspace: (() -> Unit)? = null,
    variableCount: Int = 0,
    onOpenVariables: () -> Unit = {},
    scrubCallbacks: NumberScrubCallbacks? = null,
    historyDrawerOpen: Boolean = false,
    onToggleHistoryDrawer: (Boolean) -> Unit = {},
    onPullingHistoryChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
    onSystemAction: (SystemRowAction) -> Unit = {}
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.background.red < 0.5f && colorScheme.background.green < 0.5f
    val isAmoled = colorScheme.background == Color.Black
    val glassShape = remember { RoundedCornerShape(26.dp) }
    val surfaceColor = remember(colorScheme, isDark, isAmoled) {
        liquidGlassSurfaceColor(colorScheme, isDark, isAmoled, alpha = if (isDark) 0.72f else 0.88f)
    }
    val borderBrush = remember(isDark) { liquidGlassBorderBrush(isDark) }

    val answerPulseScale = remember { Animatable(1f) }
    val cardTopSheenPulse = remember { Animatable(0f) }
    val chipsEnterAnim = remember { Animatable(1f) }
    var copyFeedbackNonce by remember { mutableIntStateOf(0) }
    var showInlineCopiedStatus by remember { mutableStateOf(false) }

    val triggerQuietCopy: (String) -> Unit = remember(onLongPressCopy) {
        { raw ->
            val clean = raw.trim().removePrefix("≈").removeSuffix("…").trim()
            if (clean.isNotBlank()) {
                onLongPressCopy(clean)
                copyFeedbackNonce += 1
            }
        }
    }

    LaunchedEffect(copyFeedbackNonce) {
        if (copyFeedbackNonce > 0) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                showInlineCopiedStatus = true
            }
            launch {
                cardTopSheenPulse.snapTo(1f)
                cardTopSheenPulse.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = 360, easing = LinearOutSlowInEasing)
                )
            }
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                delay(1100L)
                showInlineCopiedStatus = false
            }
        }
    }

    LaunchedEffect(equalsPulseNonce) {
        if (equalsPulseNonce > 0) {
            launch {
                answerPulseScale.snapTo(1.04f)
                answerPulseScale.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(dampingRatio = 0.62f, stiffness = 460f)
                )
            }
            launch {
                cardTopSheenPulse.snapTo(1f)
                cardTopSheenPulse.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = 360, easing = LinearOutSlowInEasing)
                )
            }
        }
    }

    val hasChips = alternativeChips.isNotEmpty()
    LaunchedEffect(hasChips) {
        if (hasChips) {
            chipsEnterAnim.snapTo(0f)
            chipsEnterAnim.animateTo(1f, tween(durationMillis = 160, easing = LinearOutSlowInEasing))
        }
    }

    val sheenPrimary = colorScheme.primary
    val exprVerticalScroll = rememberScrollState()
    val chipsScroll = rememberScrollState()
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val hapticsEnabled = LocalHapticsEnabled.current
    val latestIsScrubbing by rememberUpdatedState(scrubCallbacks?.isScrubbing == true)
    val latestDrawerOpen by rememberUpdatedState(historyDrawerOpen)
    val latestToggleDrawer by rememberUpdatedState(onToggleHistoryDrawer)
    val latestPullingChanged by rememberUpdatedState(onPullingHistoryChanged)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .pointerInput(exprVerticalScroll, density, hapticsEnabled) {
                val touchSlop = viewConfiguration.touchSlop
                val earlySlop = touchSlop * 0.5f
                val pullThresholdPx = with(density) { 40.dp.toPx() }
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var accDx = 0f
                    var accDy = 0f
                    var committedPull = false
                    var toggledInGesture = false
                    try {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                            if (change == null || !change.pressed) break
                            if (latestIsScrubbing || exprVerticalScroll.value != 0) {
                                break
                            }
                            val d = change.position - change.previousPosition
                            accDx += d.x
                            accDy += d.y

                            if (!committedPull) {
                                val verticalDominant = abs(accDy) > earlySlop && abs(accDy) > abs(accDx) * 1.15f
                                val validDirection = if (latestDrawerOpen) accDy < 0f else accDy > 0f
                                if (verticalDominant && validDirection) {
                                    committedPull = true
                                    latestPullingChanged(true)
                                    change.consume()
                                } else if (abs(accDx) > touchSlop && abs(accDx) > abs(accDy)) {
                                    // Horizontal gesture (e.g. pager or inner formula scroll)
                                    break
                                }
                            } else {
                                change.consume()
                                if (!toggledInGesture) {
                                    if (!latestDrawerOpen && accDy >= pullThresholdPx) {
                                        toggledInGesture = true
                                        if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        latestToggleDrawer(true)
                                        break
                                    } else if (latestDrawerOpen && accDy <= -pullThresholdPx) {
                                        toggledInGesture = true
                                        if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        latestToggleDrawer(false)
                                        break
                                    }
                                }
                            }
                        }
                    } finally {
                        if (committedPull) {
                            latestPullingChanged(false)
                        }
                    }
                }
            }
            .drawWithContent {
                drawContent()
                val sheenAlpha = cardTopSheenPulse.value
                if (sheenAlpha > 0.01f) {
                    val w = size.width
                    drawLine(
                        brush = Brush.horizontalGradient(
                            0f to Color.Transparent,
                            0.25f to sheenPrimary.copy(alpha = 0.65f * sheenAlpha),
                            0.5f to Color.White.copy(alpha = 0.80f * sheenAlpha),
                            0.75f to sheenPrimary.copy(alpha = 0.65f * sheenAlpha),
                            1f to Color.Transparent
                        ),
                        start = Offset(24.dp.toPx(), 1.5.dp.toPx()),
                        end = Offset(w - 24.dp.toPx(), 1.5.dp.toPx()),
                        strokeWidth = 2.4.dp.toPx()
                    )
                }
            },
        shape = glassShape,
        color = surfaceColor,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        border = BorderStroke(1.dp, borderBrush)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = if (compact) 4.dp else 10.dp),
            verticalArrangement = Arrangement.spacedBy(if (compact) 1.dp else 5.dp)
        ) {
            Box(
                modifier = Modifier.fillMaxWidth()
            ) {
                // Subtle centered top handle pill hinting pull-down history drawer
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 1.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .combinedClickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onToggleHistoryDrawer(!historyDrawerOpen) },
                            onClickLabel = "Быстрая история"
                        )
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(32.dp)
                            .height(3.5.dp)
                            .background(colorScheme.onSurfaceVariant.copy(alpha = 0.24f), RoundedCornerShape(999.dp))
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(24.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                if (algebraMode) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = colorScheme.primaryContainer.copy(alpha = 0.55f),
                        contentColor = colorScheme.onPrimaryContainer
                    ) {
                        Text(
                            text = "Алгебра",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
                if (variableCount > 0) {
                    Surface(
                        onClick = onOpenVariables,
                        shape = RoundedCornerShape(999.dp),
                        color = colorScheme.secondaryContainer.copy(alpha = 0.65f),
                        contentColor = colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(start = if (algebraMode) 6.dp else 0.dp)
                    ) {
                        Text(
                            text = "Перем. · $variableCount",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
                AnimatedVisibility(
                    visible = showInlineCopiedStatus,
                    enter = fadeIn(tween(120)),
                    exit = fadeOut(tween(180))
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = colorScheme.primary.copy(alpha = 0.14f),
                        contentColor = colorScheme.primary,
                        modifier = Modifier.padding(start = if (algebraMode || variableCount > 0) 6.dp else 0.dp)
                    ) {
                        Text(
                            text = "Скопировано",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                if (onSmartPaste != null) {
                    Surface(
                        onClick = onSmartPaste,
                        shape = RoundedCornerShape(999.dp),
                        color = colorScheme.surfaceVariant.copy(alpha = 0.65f),
                        contentColor = colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(end = if (canUndo || canRedo) 6.dp else 0.dp)
                    ) {
                        Text(
                            text = "Вставить",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
                if (canUndo || canRedo) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        MiniHistoryActionButton(
                            iconRes = R.drawable.ic_undo,
                            description = "Отменить",
                            enabled = canUndo,
                            onClick = onUndo
                        )
                        MiniHistoryActionButton(
                            iconRes = R.drawable.ic_redo,
                            description = "Повторить",
                            enabled = canRedo,
                            onClick = onRedo
                        )
                    }
                }
            }
            }

            // Formula + answer + chips centered vertically by default, cleanly scrollable for tall 2D structures.
            LaunchedEffect(serializedExpression) {
                if (exprVerticalScroll.maxValue > 0) {
                    exprVerticalScroll.scrollTo(exprVerticalScroll.maxValue)
                }
            }
            val showAnswerSection = serializedExpression.isNotBlank() && (hasResult || resultIsError || resultText.isNotBlank())
            val latestSwipeBackspace by rememberUpdatedState(onSwipeBackspace)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clipToBounds()
                    .pointerInput(density, hapticsEnabled) {
                        val swipeThreshold = with(density) { 54.dp.toPx() }
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            var accDx = 0f
                            var accDy = 0f
                            var fired = false
                            while (true) {
                                val ev = awaitPointerEvent(PointerEventPass.Main)
                                val ch = ev.changes.firstOrNull { it.id == down.id } ?: ev.changes.firstOrNull()
                                if (ch == null || !ch.pressed) break
                                if (latestIsScrubbing || fired) break
                                val d = ch.position - ch.previousPosition
                                accDx += d.x
                                accDy += d.y
                                if (accDx < -swipeThreshold && abs(accDx) > abs(accDy) * 1.8f) {
                                    fired = true
                                    ch.consume()
                                    if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    latestSwipeBackspace?.invoke()
                                }
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(exprVerticalScroll, enabled = scrubCallbacks?.isScrubbing != true),
                    verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 7.dp, Alignment.CenterVertically)
                ) {
                    MathFieldView(
                        document = document,
                        serializedText = serializedExpression,
                        compact = compact,
                        onMoveCursor = onMoveCursor,
                        fadeColor = surfaceColor,
                        scrubCallbacks = scrubCallbacks,
                        onSystemAction = onSystemAction,
                        modifier = Modifier.fillMaxWidth()
                    )

                    AnimatedVisibility(
                        visible = showAnswerSection,
                        enter = fadeIn(tween(durationMillis = 140)) + slideInVertically(tween(durationMillis = 140)) { it / 6 },
                        exit = fadeOut(tween(durationMillis = 100))
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 6.dp)) {
                            HorizontalDivider(color = colorScheme.outline.copy(alpha = 0.22f))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = if (compact) 24.dp else 36.dp)
                                    .graphicsLayer {
                                        val s = answerPulseScale.value
                                        scaleX = s
                                        scaleY = s
                                    },
                                contentAlignment = Alignment.CenterStart
                            ) {
                                when {
                                    resultIsError -> {
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = colorScheme.errorContainer.copy(alpha = if (isDark) 0.55f else 0.85f)
                                                .compositeOver(surfaceColor),
                                            border = BorderStroke(1.dp, colorScheme.error.copy(alpha = 0.28f))
                                        ) {
                                            Text(
                                                text = resultText,
                                                style = MaterialTheme.typography.bodySmall.copy(
                                                    fontSize = 12.5.sp,
                                                    lineHeight = 16.sp
                                                ),
                                                color = colorScheme.error,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                            )
                                        }
                                    }
                                    isIncomplete && !hasResult -> {
                                        Text(
                                            text = resultText,
                                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                                            color = colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                                            fontWeight = FontWeight.Normal,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    else -> {
                                        val copyableAnswer = resultText.trim().removePrefix("≈").removeSuffix("…").trim()
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .then(
                                                    if (hasResult && copyableAnswer.isNotBlank()) {
                                                        Modifier
                                                            .clip(RoundedCornerShape(10.dp))
                                                            .combinedClickable(
                                                                interactionSource = remember { MutableInteractionSource() },
                                                                indication = null,
                                                                onClickLabel = "Скопировать ответ",
                                                                onClick = { triggerQuietCopy(copyableAnswer) },
                                                                onLongClickLabel = "Скопировать ответ",
                                                                onLongClick = { triggerQuietCopy(copyableAnswer) }
                                                            )
                                                    } else Modifier
                                                ),
                                            contentAlignment = Alignment.CenterStart
                                        ) {
                                            AnimatedContent(
                                                targetState = Pair(showDecimalPrimary, resultDocument != null),
                                                transitionSpec = {
                                                    (fadeIn(tween(durationMillis = 140)) +
                                                        slideInVertically(tween(durationMillis = 140)) { it / 3 }) togetherWith
                                                        (fadeOut(tween(durationMillis = 110)) +
                                                            slideOutVertically(tween(durationMillis = 110)) { -it / 3 })
                                                },
                                                label = "answer_format_morph"
                                            ) { (_, has2D) ->
                                                if (has2D && resultDocument != null) {
                                                    MathFieldView(
                                                        document = resultDocument,
                                                        serializedText = resultText,
                                                        compact = true,
                                                        onMoveCursor = { _, _ -> },
                                                        readOnly = true,
                                                        textSize = if (resultText.startsWith("[")) {
                                                            if (compact) 14.sp else 18.sp
                                                        } else {
                                                            if (compact) 19.sp else 24.sp
                                                        },
                                                        textColor = colorScheme.primary,
                                                        fadeColor = surfaceColor
                                                    )
                                                } else {
                                                    val baseSize = if (compact) 23.sp else 27.sp
                                                    val fontSize = when {
                                                        resultText.length > 26 -> if (compact) 15.sp else 18.sp
                                                        resultText.length > 16 -> if (compact) 18.sp else 22.sp
                                                        else -> baseSize
                                                    }
                                                    Text(
                                                        text = resultText,
                                                        style = MaterialTheme.typography.headlineSmall.copy(
                                                            fontSize = fontSize,
                                                            lineHeight = fontSize * 1.14f,
                                                            fontFeatureSettings = "tnum"
                                                        ),
                                                        color = colorScheme.primary,
                                                        fontWeight = FontWeight.SemiBold,
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            if (hasChips) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalFadingEdge(chipsScroll, fadeWidth = 18.dp, fadeColor = surfaceColor)
                                        .horizontalScroll(chipsScroll)
                                        .padding(top = if (compact) 0.dp else 2.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    alternativeChips.forEachIndexed { idx, chip ->
                                        val isActionChip = chip.opensGraph || chip.opensSteps || chip.saveVariable != null
                                        val chipBorder = if (isDark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.08f)
                                        val chipColor = if (isActionChip) {
                                            colorScheme.primaryContainer
                                        } else {
                                            colorScheme.surfaceVariant.copy(alpha = if (isDark) 0.74f else 0.90f)
                                                .compositeOver(surfaceColor)
                                        }
                                        val chipCopyText = if (isActionChip) {
                                            ""
                                        } else {
                                            chip.copyValue.ifBlank { chip.label }.trim().removePrefix("≈").trim()
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = chipColor,
                                            contentColor = if (isActionChip) {
                                                colorScheme.onPrimaryContainer
                                            } else {
                                                colorScheme.onSurfaceVariant
                                            },
                                            border = BorderStroke(1.dp, chipBorder),
                                            modifier = Modifier
                                                .graphicsLayer {
                                                    val stagger = (chipsEnterAnim.value * 1.4f - idx * 0.12f).coerceIn(0f, 1f)
                                                    alpha = stagger
                                                    translationY = (1f - stagger) * 8.dp.toPx()
                                                }
                                                .clip(RoundedCornerShape(999.dp))
                                                .combinedClickable(
                                                    onClick = { onChipClick(chip) },
                                                    onLongClickLabel = if (chipCopyText.isNotBlank()) "Скопировать форму" else null,
                                                    onLongClick = if (chipCopyText.isNotBlank()) {
                                                        { triggerQuietCopy(chipCopyText) }
                                                    } else null
                                                )
                                        ) {
                                            Text(
                                                text = chip.label,
                                                modifier = Modifier.padding(horizontal = 11.dp, vertical = if (compact) 3.dp else 5.dp),
                                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                                fontWeight = if (isActionChip) FontWeight.SemiBold else FontWeight.Medium,
                                                maxLines = 1
                                            )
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

@Composable
private fun MiniHistoryActionButton(
    @DrawableRes iconRes: Int,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(10.dp),
        color = colorScheme.onSurface.copy(alpha = if (enabled) 0.14f else 0.05f),
        contentColor = colorScheme.onSurface.copy(alpha = if (enabled) 0.92f else 0.35f),
        modifier = Modifier
            .size(width = 28.dp, height = 24.dp)
            .semantics { contentDescription = description }
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
