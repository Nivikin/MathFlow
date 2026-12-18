package com.mathflow.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import com.mathflow.app.R
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import com.mathflow.app.ui.components.LocalHapticsEnabled
import com.mathflow.app.ui.theme.horizontalFadingEdge
import kotlin.math.abs
import kotlin.math.roundToInt
import com.mathflow.app.engine.SourceRange
import com.mathflow.app.input.MathDerivative
import com.mathflow.app.input.MathFieldCursor
import com.mathflow.app.input.MathFieldDocument
import com.mathflow.app.input.MathFieldNode
import com.mathflow.app.input.MathFieldSerializer
import com.mathflow.app.input.MathFieldSlot
import com.mathflow.app.input.MathFraction
import com.mathflow.app.input.MathFunctionCall
import com.mathflow.app.input.MathGroup
import com.mathflow.app.input.MathIntegral
import com.mathflow.app.input.MathLimit
import com.mathflow.app.input.MathMatrix
import com.mathflow.app.input.MathNumber
import com.mathflow.app.input.MathOperator
import com.mathflow.app.input.MathPlaceholder
import com.mathflow.app.input.MathProduct
import com.mathflow.app.input.MathRoot
import com.mathflow.app.input.MathSequence
import com.mathflow.app.input.MathSlotRef
import com.mathflow.app.input.MathSum
import com.mathflow.app.input.MathSuperscript
import com.mathflow.app.input.MathSystem
import com.mathflow.app.input.MathVariable
import com.mathflow.app.input.computeScrubAcceleration
import com.mathflow.app.input.formatScrubTokenSeparator
import com.mathflow.app.input.scrubNumericToken
import kotlinx.coroutines.delay

@Immutable
data class NumberScrubCallbacks(
    val isScrubbing: Boolean,
    val decimalSeparator: Char = ',',
    val onBegin: () -> Unit,
    val onUpdate: (path: List<MathSlotRef>, spanStart: Int, spanEndExclusive: Int, newRaw: String) -> Pair<Int, Int>?,
    val onEnd: (Boolean) -> Unit
)

internal val LocalNumberScrubCallbacks = compositionLocalOf<NumberScrubCallbacks?> { null }
internal val LocalErrorNodeKeys = compositionLocalOf<Set<Pair<List<MathSlotRef>, Int>>> { emptySet() }

sealed interface SystemRowAction {
    data class AddRow(val path: List<MathSlotRef>, val nodeIndex: Int) : SystemRowAction
    data class RemoveRow(val path: List<MathSlotRef>, val nodeIndex: Int, val rowIndex: Int) : SystemRowAction
    data class MatrixAddRow(val path: List<MathSlotRef>, val nodeIndex: Int) : SystemRowAction
    data class MatrixRemoveRow(val path: List<MathSlotRef>, val nodeIndex: Int) : SystemRowAction
    data class MatrixAddCol(val path: List<MathSlotRef>, val nodeIndex: Int) : SystemRowAction
    data class MatrixRemoveCol(val path: List<MathSlotRef>, val nodeIndex: Int) : SystemRowAction
}

/**
 * Pure Compose 2D mathematical expression renderer and tap-target editor.
 * Does not create a platform text input session, so system IME (Gboard) never opens on touch.
 */
@Composable
fun MathFieldView(
    document: MathFieldDocument,
    serializedText: String,
    compact: Boolean,
    onMoveCursor: (List<MathSlotRef>, Int) -> Unit,
    modifier: Modifier = Modifier,
    readOnly: Boolean = false,
    textSize: TextUnit = if (compact) 22.sp else 25.sp,
    textColor: Color? = null,
    fadeColor: Color? = null,
    errorRange: SourceRange? = null,
    scrubCallbacks: NumberScrubCallbacks? = null,
    onSystemAction: (SystemRowAction) -> Unit = {}
) {
    val scrollState = rememberScrollState()
    val isEmptyRoot = document.root.children.isEmpty()
    val scrubActive = scrubCallbacks?.isScrubbing == true
    val adaptiveTextSize = if (readOnly) {
        textSize
    } else {
        val len = serializedText.length
        val base = textSize.value
        when {
            len > 28 -> (base - 7f).coerceAtLeast(18f).sp
            len > 18 -> (base - 4f).coerceAtLeast(20f).sp
            else -> textSize
        }
    }
    val errorNodeKeys = remember(document, errorRange, readOnly) {
        if (readOnly || errorRange == null) emptySet()
        else MathFieldSerializer.matchingErrorNodes(document, errorRange)
    }
    // Absorb horizontal overscroll/residual flings when scrolling a long formula so HorizontalPager never flips accidentally.
    val blockPagerHorizontalConflict = remember(scrollState) {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset = if (scrollState.maxValue > 0) Offset(available.x, 0f) else Offset.Zero

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity =
                if (scrollState.maxValue > 0) Velocity(available.x, 0f) else Velocity.Zero
        }
    }

    val resultDesc = stringResource(R.string.mf_result_desc, serializedText)
    val emptyDesc = stringResource(R.string.mf_input_empty_desc)
    val exprDesc = stringResource(R.string.mf_expr_desc, serializedText)
    val rootModifier = if (readOnly) {
        modifier
            .semantics {
                if (serializedText.isNotBlank()) contentDescription = resultDesc
            }
            .nestedScroll(blockPagerHorizontalConflict)
            .horizontalFadingEdge(scrollState, fadeWidth = 14.dp, fadeColor = fadeColor)
            .horizontalScroll(scrollState)
    } else {
        modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = if (compact) 34.dp else 44.dp)
            .semantics {
                contentDescription = if (serializedText.isBlank()) emptyDesc else exprDesc
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                if (!scrubActive) onMoveCursor(emptyList(), document.root.children.size)
            }
            .nestedScroll(blockPagerHorizontalConflict)
            .horizontalFadingEdge(scrollState, fadeWidth = 16.dp, fadeColor = fadeColor)
            .horizontalScroll(scrollState, enabled = !scrubActive)
    }

    CompositionLocalProvider(
        LocalNumberScrubCallbacks provides if (readOnly) null else scrubCallbacks,
        LocalErrorNodeKeys provides errorNodeKeys
    ) {
        Box(modifier = rootModifier, contentAlignment = Alignment.CenterStart) {
            if (isEmptyRoot && !readOnly) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (document.cursor.path.isEmpty() && document.cursor.offset == 0) {
                        CursorBar(height = if (compact) 24.dp else 28.dp, cursorKey = "empty")
                    }
                    Text(
                        text = stringResource(R.string.mf_placeholder),
                        style = MaterialTheme.typography.headlineSmall.copy(fontSize = if (compact) 21.sp else 23.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
                    )
                }
            } else {
                MathSequenceRow(
                    sequence = document.root,
                    path = emptyList(),
                    cursor = if (readOnly) null else document.cursor,
                    cursorKey = if (readOnly) "" else "$serializedText@${document.cursor.path}:${document.cursor.offset}",
                    fontSize = adaptiveTextSize,
                    depth = 0,
                    readOnly = readOnly,
                    textColorOverride = textColor,
                    onMoveCursor = onMoveCursor,
                    onSystemAction = onSystemAction
                )
            }
        }
    }
}

@Composable
internal fun MathSequenceRow(
    sequence: MathSequence,
    path: List<MathSlotRef>,
    cursor: MathFieldCursor?,
    cursorKey: String,
    fontSize: TextUnit,
    depth: Int,
    readOnly: Boolean,
    textColorOverride: Color?,
    onMoveCursor: (List<MathSlotRef>, Int) -> Unit,
    onSystemAction: (SystemRowAction) -> Unit = {}
) {
    val isActiveSlot = cursor != null && cursor.path == path
    val children = sequence.children
    val onlyPlaceholder = children.singleOrNull() is MathPlaceholder
    val cursorHeight = (fontSize.value * 1.15f).dp
    val parenHighlights = remember(children, isActiveSlot, cursor?.offset, readOnly) {
        if (readOnly || !isActiveSlot) emptyMap()
        else findFlatParenHighlights(children, cursor!!.offset)
    }

    val rowModifier = if (readOnly) {
        Modifier
    } else {
        Modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null
        ) {
            val endOffset = if (onlyPlaceholder) 0 else children.size
            onMoveCursor(path, endOffset)
        }
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = rowModifier
    ) {
        if (onlyPlaceholder) {
            val placeholderActive = isActiveSlot && cursor?.offset == 0
            SlotPlaceholderBox(
                active = placeholderActive,
                cursorKey = cursorKey,
                depth = depth,
                readOnly = readOnly,
                onClick = { onMoveCursor(path, 0) }
            )
            return@Row
        }

        if (isActiveSlot && cursor?.offset == 0) {
            CursorBar(height = cursorHeight, cursorKey = cursorKey)
        }

        var index = 0
        while (index < children.size) {
            val scrubCallbacks = LocalNumberScrubCallbacks.current
            val spanEnd = if (!readOnly && scrubCallbacks != null) numericSpanEnd(children, index) else -1
            if (spanEnd > index) {
                ScrubbableNumericSpan(
                    children = children,
                    path = path,
                    spanStart = index,
                    spanEndExclusive = spanEnd,
                    cursor = cursor,
                    isActiveSlot = isActiveSlot,
                    cursorHeight = cursorHeight,
                    cursorKey = cursorKey,
                    fontSize = fontSize,
                    depth = depth,
                    textColorOverride = textColorOverride,
                    scrubCallbacks = scrubCallbacks!!,
                    onMoveCursor = onMoveCursor
                )
                index = spanEnd
            } else {
                val node = children[index]
                MathNodeItem(
                    node = node,
                    path = path,
                    nodeIndex = index,
                    cursor = cursor,
                    cursorKey = cursorKey,
                    fontSize = fontSize,
                    depth = depth,
                    readOnly = readOnly,
                    textColorOverride = textColorOverride,
                    parenHighlight = parenHighlights[index],
                    onMoveCursor = onMoveCursor,
                    onSystemAction = onSystemAction
                )
                if (isActiveSlot && cursor?.offset == index + 1) {
                    CursorBar(height = cursorHeight, cursorKey = cursorKey)
                }
                index++
            }
        }
    }
}

private fun isBinaryOpToken(node: MathFieldNode): Boolean =
    node is MathOperator && node.symbol.length == 1 && node.symbol[0] in "+−-*/÷×^("

private fun numericSpanEnd(children: List<MathFieldNode>, start: Int): Int {
    val node = children.getOrNull(start) ?: return -1
    if (node is MathNumber) {
        var end = start + 1
        while (end < children.size && children[end] is MathNumber) end++
        return end
    }
    val isUnaryMinus = node is MathOperator && (node.symbol == "−" || node.symbol == "-") &&
        (start == 0 || isBinaryOpToken(children[start - 1]))
    if (isUnaryMinus && children.getOrNull(start + 1) is MathNumber) {
        var end = start + 2
        while (end < children.size && children[end] is MathNumber) end++
        return end
    }
    return -1
}

private fun renderNumericSpan(children: List<MathFieldNode>, start: Int, endExclusive: Int): String =
    buildString {
        for (i in start until endExclusive) {
            when (val n = children[i]) {
                is MathNumber -> append(n.text)
                is MathOperator -> append(if (n.symbol == "-") "−" else n.symbol)
                else -> Unit
            }
        }
    }

@Composable
private fun ScrubbableNumericSpan(
    children: List<MathFieldNode>,
    path: List<MathSlotRef>,
    spanStart: Int,
    spanEndExclusive: Int,
    cursor: MathFieldCursor?,
    isActiveSlot: Boolean,
    cursorHeight: Dp,
    cursorKey: String,
    fontSize: TextUnit,
    depth: Int,
    textColorOverride: Color?,
    scrubCallbacks: NumberScrubCallbacks,
    onMoveCursor: (List<MathSlotRef>, Int) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val baseColor = textColorOverride ?: colorScheme.onSurface
    val haptic = LocalHapticFeedback.current
    val hapticsEnabled = LocalHapticsEnabled.current
    val density = LocalDensity.current
    val popupOffsetPx = remember(density) { with(density) { -42.dp.roundToPx() } }

    var activePopupToken by remember { mutableStateOf<String?>(null) }

    val latestEnd by rememberUpdatedState(spanEndExclusive)
    val latestRaw by rememberUpdatedState(renderNumericSpan(children, spanStart, spanEndExclusive))
    val latestCallbacks by rememberUpdatedState(scrubCallbacks)
    val latestMoveCursor by rememberUpdatedState(onMoveCursor)

    Box(
        modifier = Modifier
            .then(
                if (activePopupToken != null) {
                    Modifier
                        .background(colorScheme.primary.copy(alpha = 0.14f), RoundedCornerShape(8.dp))
                        .border(1.dp, colorScheme.primary.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 3.dp)
                } else Modifier
            )
            .pointerInput(path, spanStart, hapticsEnabled) {
                val touchSlop = viewConfiguration.touchSlop
                val longPressMs = viewConfiguration.longPressTimeoutMillis
                val stepPx = with(density) { 14.dp.toPx() }
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val downPos = down.position
                    val downTime = System.currentTimeMillis()
                    var triggeredLongPress = false
                    var movedTooMuch = false
                    var releasedPos = downPos

                    while (true) {
                        val elapsed = System.currentTimeMillis() - downTime
                        val remaining = (longPressMs - elapsed).coerceAtLeast(1L)
                        val event = withTimeoutOrNull(remaining) {
                            awaitPointerEvent(PointerEventPass.Initial)
                        }
                        if (event == null) {
                            triggeredLongPress = true
                            break
                        }
                        val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                        if (change == null || !change.pressed) {
                            releasedPos = change?.position ?: downPos
                            break
                        }
                        val dist = (change.position - downPos).getDistance()
                        if (dist > touchSlop) {
                            movedTooMuch = true
                            break
                        }
                    }

                    if (!triggeredLongPress) {
                        if (!movedTooMuch) {
                            val widthF = size.width.coerceAtLeast(1).toFloat()
                            val count = (latestEnd - spanStart).coerceAtLeast(1)
                            val frac = (releasedPos.x / widthF).coerceIn(0f, 1f)
                            val targetOffset = (spanStart + (frac * count).roundToInt()).coerceIn(spanStart, latestEnd)
                            latestMoveCursor(path, targetOffset)
                        }
                        return@awaitEachGesture
                    }

                    val sep = latestCallbacks.decimalSeparator
                    var curStart = spanStart
                    var curEnd = latestEnd
                    var curToken = formatScrubTokenSeparator(latestRaw, sep)
                    var residualDx = 0f
                    var totalDx = 0f
                    var smoothedSpeedDp = 0f
                    var lastTimeNs = System.nanoTime()

                    latestCallbacks.onBegin()
                    if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    activePopupToken = curToken

                    try {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                            if (change == null || !change.pressed) {
                                change?.consume()
                                break
                            }
                            val delta = change.position - change.previousPosition
                            change.consume()

                            val nowNs = System.nanoTime()
                            val dtSec = ((nowNs - lastTimeNs).coerceAtLeast(1_000_000L)) / 1_000_000_000f
                            lastTimeNs = nowNs

                            totalDx += delta.x
                            val instSpeedDp = (abs(delta.x) / density.density) / dtSec
                            smoothedSpeedDp = smoothedSpeedDp * 0.65f + instSpeedDp * 0.35f
                            residualDx += delta.x

                            val rawSteps = (residualDx / stepPx).toInt()
                            if (rawSteps != 0) {
                                residualDx -= rawSteps * stepPx
                                val mult = computeScrubAcceleration(
                                    absVelocityDpPerSec = smoothedSpeedDp,
                                    absTotalDisplacementDp = abs(totalDx) / density.density
                                )
                                val nextRaw = scrubNumericToken(curToken, rawSteps, mult, sep)
                                if (nextRaw != curToken) {
                                    val updated = latestCallbacks.onUpdate(path, curStart, curEnd, nextRaw)
                                    if (updated != null) {
                                        curStart = updated.first
                                        curEnd = updated.second
                                        curToken = nextRaw
                                        activePopupToken = nextRaw
                                        if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                }
                            }
                        }
                    } finally {
                        activePopupToken = null
                        latestCallbacks.onEnd(true)
                    }
                }
            }
    ) {
        if (activePopupToken != null) {
            Popup(
                alignment = Alignment.TopCenter,
                offset = IntOffset(0, popupOffsetPx)
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = colorScheme.surface.copy(alpha = 0.96f),
                    border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.45f)),
                    shadowElevation = 6.dp
                ) {
                    Text(
                        text = "◀ ${activePopupToken.orEmpty()} ▶",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = 13.sp,
                            fontFeatureSettings = "tnum"
                        ),
                        color = colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
        }
        val errorKeys = LocalErrorNodeKeys.current
        Row(verticalAlignment = Alignment.CenterVertically) {
            for (i in spanStart until spanEndExclusive) {
                val n = children[i]
                val isErr = (path to i) in errorKeys
                val errMod = if (isErr) Modifier.errorHighlight(colorScheme.error) else Modifier
                when (n) {
                    is MathNumber -> AtomText(n.text, fontSize, if (isErr) colorScheme.error else baseColor, errMod, FontWeight.Normal, readOnly = true) {}
                    is MathOperator -> AtomText(
                        if (n.symbol == "-") "−" else n.symbol,
                        fontSize,
                        if (isErr) colorScheme.error else colorScheme.primary,
                        errMod.padding(end = 1.dp),
                        FontWeight.Normal,
                        readOnly = true
                    ) {}
                    else -> MathNodeItem(
                        node = n,
                        path = path,
                        nodeIndex = i,
                        cursor = cursor,
                        cursorKey = cursorKey,
                        fontSize = fontSize,
                        depth = depth,
                        readOnly = true,
                        textColorOverride = textColorOverride,
                        onMoveCursor = onMoveCursor
                    )
                }
                if (isActiveSlot && cursor?.offset == i + 1) {
                    CursorBar(height = cursorHeight, cursorKey = cursorKey)
                }
            }
        }
    }
}

