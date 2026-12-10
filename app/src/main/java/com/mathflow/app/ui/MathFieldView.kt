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

private val LocalNumberScrubCallbacks = compositionLocalOf<NumberScrubCallbacks?> { null }
private val LocalErrorNodeKeys = compositionLocalOf<Set<Pair<List<MathSlotRef>, Int>>> { emptySet() }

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

    val rootModifier = if (readOnly) {
        modifier
            .semantics {
                if (serializedText.isNotBlank()) contentDescription = "Результат: $serializedText"
            }
            .nestedScroll(blockPagerHorizontalConflict)
            .horizontalFadingEdge(scrollState, fadeWidth = 14.dp, fadeColor = fadeColor)
            .horizontalScroll(scrollState)
    } else {
        modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = if (compact) 34.dp else 44.dp)
            .semantics {
                contentDescription = if (serializedText.isBlank()) "Поле ввода выражения" else "Выражение: $serializedText"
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
                        text = "Введите выражение",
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
private fun MathSequenceRow(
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
                val errMod = if (isErr) errorHighlightModifier(colorScheme.error) else Modifier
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

@Composable
private fun MathNodeItem(
    node: MathFieldNode,
    path: List<MathSlotRef>,
    nodeIndex: Int,
    cursor: MathFieldCursor?,
    cursorKey: String,
    fontSize: TextUnit,
    depth: Int,
    readOnly: Boolean,
    textColorOverride: Color?,
    parenHighlight: Boolean? = null,
    onMoveCursor: (List<MathSlotRef>, Int) -> Unit,
    onSystemAction: (SystemRowAction) -> Unit = {}
) {
    val nestedSize = nestedFontSize(fontSize, depth)
    val colorScheme = MaterialTheme.colorScheme
    val isErrorNode = !readOnly && (path to nodeIndex) in LocalErrorNodeKeys.current
    val baseColor = if (isErrorNode) colorScheme.error else (textColorOverride ?: colorScheme.onSurface)
    val primary = if (isErrorNode) colorScheme.error else (textColorOverride ?: colorScheme.primary)
    val errorMod = if (isErrorNode) errorHighlightModifier(colorScheme.error) else Modifier

    when (node) {
        is MathSequence -> MathSequenceRow(node, path, cursor, cursorKey, fontSize, depth, readOnly, textColorOverride, onMoveCursor, onSystemAction)
        is MathNumber -> AtomText(node.text, fontSize, baseColor, errorMod, FontWeight.Normal, readOnly) { onMoveCursor(path, nodeIndex + 1) }
        is MathVariable -> AtomText(node.name, fontSize, primary, errorMod, FontWeight.Medium, readOnly) { onMoveCursor(path, nodeIndex + 1) }
        is MathOperator -> {
            val displaySymbol = when (node.symbol) {
                "*" -> "×"
                "/" -> "÷"
                "-" -> "−"
                else -> node.symbol
            }
            val isAccentOp = displaySymbol in setOf("+", "−", "×", "÷", "=", "<", ">", "≤", "≥", "∠")
            val horizontalPad = if (isAccentOp) 3.dp else 0.dp
            val (opColor, opWeight, opBgMod) = when {
                isErrorNode -> Triple(colorScheme.error, FontWeight.SemiBold, errorMod)
                parenHighlight == true -> Triple(
                    colorScheme.primary,
                    FontWeight.SemiBold,
                    Modifier
                        .background(colorScheme.primary.copy(alpha = 0.14f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 1.dp)
                )
                parenHighlight == false -> Triple(
                    colorScheme.error,
                    FontWeight.SemiBold,
                    Modifier
                        .background(colorScheme.error.copy(alpha = 0.14f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 1.dp)
                )
                else -> Triple(
                    if (isAccentOp) primary else baseColor,
                    if (readOnly) FontWeight.SemiBold else FontWeight.Normal,
                    Modifier
                )
            }
            AtomText(
                text = displaySymbol,
                fontSize = fontSize,
                color = opColor,
                modifier = opBgMod.padding(horizontal = horizontalPad),
                fontWeight = opWeight,
                readOnly = readOnly
            ) { onMoveCursor(path, nodeIndex + 1) }
        }
        is MathGroup -> {
            val tall = remember(node.body) { containsTallNode(node.body) }
            val bodyPath = path + MathSlotRef(nodeIndex, MathFieldSlot.BODY)
            val isGroupHighlighted = !readOnly && cursor != null && (
                (cursor.path == path && (cursor.offset == nodeIndex || cursor.offset == nodeIndex + 1)) ||
                    cursor.path == bodyPath
                )
            val parenColor = when {
                isErrorNode -> colorScheme.error
                isGroupHighlighted -> colorScheme.primary
                else -> baseColor.copy(alpha = 0.78f)
            }
            val parenHighlightMod = if (isGroupHighlighted && !isErrorNode) {
                Modifier.background(colorScheme.primary.copy(alpha = 0.14f), RoundedCornerShape(6.dp))
            } else Modifier
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = errorMod.then(if (tall) Modifier.height(IntrinsicSize.Min) else Modifier)
            ) {
                if (tall) {
                    Box(modifier = parenHighlightMod.fillMaxHeight()) {
                        ScalableParenthesis(
                            isOpen = true,
                            color = parenColor,
                            readOnly = readOnly,
                            onClick = { onMoveCursor(bodyPath, 0) }
                        )
                    }
                } else {
                    AtomText(
                        "(",
                        fontSize,
                        parenColor,
                        parenHighlightMod,
                        if (isGroupHighlighted) FontWeight.SemiBold else FontWeight.Normal,
                        readOnly
                    ) {
                        onMoveCursor(bodyPath, 0)
                    }
                }
                MathSequenceRow(
                    sequence = node.body,
                    path = bodyPath,
                    cursor = cursor,
                    cursorKey = cursorKey,
                    fontSize = fontSize,
                    depth = depth,
                    readOnly = readOnly,
                    textColorOverride = textColorOverride,
                    onMoveCursor = onMoveCursor
                )
                if (tall) {
                    Box(modifier = parenHighlightMod.fillMaxHeight()) {
                        ScalableParenthesis(
                            isOpen = false,
                            color = parenColor,
                            readOnly = readOnly,
                            onClick = { onMoveCursor(path, nodeIndex + 1) }
                        )
                    }
                } else {
                    AtomText(
                        ")",
                        fontSize,
                        parenColor,
                        parenHighlightMod,
                        if (isGroupHighlighted) FontWeight.SemiBold else FontWeight.Normal,
                        readOnly
                    ) {
                        onMoveCursor(path, nodeIndex + 1)
                    }
                }
            }
        }
        is MathFraction -> {
            val dividerThickness = (1.75f - depth * 0.25f).coerceAtLeast(1.0f).dp
            val hPad = if (depth == 0) 4.dp else 2.dp
            Column(
                modifier = Modifier
                    .padding(horizontal = if (depth == 0) 3.dp else 2.dp)
                    .width(IntrinsicSize.Max),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = hPad, vertical = 1.dp),
                    contentAlignment = Alignment.Center
                ) {
                    MathSequenceRow(
                        sequence = node.numerator,
                        path = path + MathSlotRef(nodeIndex, MathFieldSlot.NUMERATOR),
                        cursor = cursor,
                        cursorKey = cursorKey,
                        fontSize = nestedSize,
                        depth = depth + 1,
                        readOnly = readOnly,
                        textColorOverride = textColorOverride,
                        onMoveCursor = onMoveCursor
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(dividerThickness)
                        .background(baseColor)
                )
                Box(
                    modifier = Modifier.padding(horizontal = hPad, vertical = 1.dp),
                    contentAlignment = Alignment.Center
                ) {
                    MathSequenceRow(
                        sequence = node.denominator,
                        path = path + MathSlotRef(nodeIndex, MathFieldSlot.DENOMINATOR),
                        cursor = cursor,
                        cursorKey = cursorKey,
                        fontSize = nestedSize,
                        depth = depth + 1,
                        readOnly = readOnly,
                        textColorOverride = textColorOverride,
                        onMoveCursor = onMoveCursor
                    )
                }
            }
        }
        is MathSuperscript -> {
            val tallBase = remember(node.base) { containsTallNode(node.base) }
            val basePadTop = if (tallBase) (fontSize.value * 0.14f).dp else (fontSize.value * 0.18f).dp
            val expPadBottom = if (tallBase) 0.dp else (fontSize.value * 0.34f).dp
            Row(verticalAlignment = Alignment.Top) {
                Box(modifier = Modifier.padding(top = basePadTop)) {
                    MathSequenceRow(
                        sequence = node.base,
                        path = path + MathSlotRef(nodeIndex, MathFieldSlot.BASE),
                        cursor = cursor,
                        cursorKey = cursorKey,
                        fontSize = fontSize,
                        depth = depth,
                        readOnly = readOnly,
                        textColorOverride = textColorOverride,
                        onMoveCursor = onMoveCursor
                    )
                }
                Box(modifier = Modifier.padding(start = 1.dp, bottom = expPadBottom)) {
                    MathSequenceRow(
                        sequence = node.exponent,
                        path = path + MathSlotRef(nodeIndex, MathFieldSlot.EXPONENT),
                        cursor = cursor,
                        cursorKey = cursorKey,
                        fontSize = nestedSize,
                        depth = depth + 1,
                        readOnly = readOnly,
                        textColorOverride = textColorOverride,
                        onMoveCursor = onMoveCursor
                    )
                }
            }
        }
        is MathRoot -> {
            val strokeColor = baseColor
            val radicalWidth = (fontSize.value * 0.62f).dp
            val indexFont = (fontSize.value * 0.50f).coerceAtLeast(11f).sp
            val strokeDp = (1.8f - depth * 0.15f).coerceAtLeast(1.1f).dp
            val roofTopPad = (strokeDp.value + 3.5f).dp
            val metrics = remember { IntArray(3) } // [radicalStartX, radicalWidthPx, notchY]
            val radicalPath = remember { Path() }

            Layout(
                modifier = Modifier
                    .padding(horizontal = 2.dp, vertical = 1.dp)
                    .drawBehind {
                        val rx = metrics[0].toFloat()
                        val rw = metrics[1].toFloat().coerceAtLeast(8f)
                        val notchY = metrics[2].toFloat()
                        val strokePx = strokeDp.toPx()
                        val roofY = strokePx * 0.75f
                        val bottomY = (size.height - strokePx * 0.65f).coerceAtLeast(roofY + strokePx * 3f)
                        val clampedNotchY = notchY.coerceIn(roofY + strokePx * 2.2f, bottomY - strokePx * 1.6f)
                        val endX = (size.width - 1.dp.toPx()).coerceAtLeast(rx + rw)

                        radicalPath.reset()
                        radicalPath.moveTo(rx + rw * 0.04f, clampedNotchY + rw * 0.08f)
                        radicalPath.lineTo(rx + rw * 0.28f, clampedNotchY)
                        radicalPath.lineTo(rx + rw * 0.52f, bottomY)
                        radicalPath.lineTo(rx + rw * 0.94f, roofY)
                        radicalPath.lineTo(endX, roofY)

                        drawPath(
                            path = radicalPath,
                            color = strokeColor,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                    },
                content = {
                    Box(
                        modifier = Modifier
                            .padding(top = roofTopPad, end = 4.dp, bottom = 1.dp)
                            .then(
                                if (readOnly) Modifier else Modifier.clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) {
                                    onMoveCursor(path + MathSlotRef(nodeIndex, MathFieldSlot.RADICAND), 0)
                                }
                            )
                    ) {
                        MathSequenceRow(
                            sequence = node.radicand,
                            path = path + MathSlotRef(nodeIndex, MathFieldSlot.RADICAND),
                            cursor = cursor,
                            cursorKey = cursorKey,
                            fontSize = fontSize,
                            depth = depth,
                            readOnly = readOnly,
                            textColorOverride = textColorOverride,
                            onMoveCursor = onMoveCursor,
                            onSystemAction = onSystemAction
                        )
                    }
                    if (node.index != null) {
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 1.dp)
                                .then(
                                    if (readOnly) Modifier else Modifier.clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null
                                    ) {
                                        onMoveCursor(path + MathSlotRef(nodeIndex, MathFieldSlot.INDEX), node.index.children.size)
                                    }
                                )
                        ) {
                            MathSequenceRow(
                                sequence = node.index,
                                path = path + MathSlotRef(nodeIndex, MathFieldSlot.INDEX),
                                cursor = cursor,
                                cursorKey = cursorKey,
                                fontSize = indexFont,
                                depth = depth + 1,
                                readOnly = readOnly,
                                textColorOverride = textColorOverride,
                                onMoveCursor = onMoveCursor,
                                onSystemAction = onSystemAction
                            )
                        }
                    }
                }
            ) { measurables, constraints ->
                val loose = constraints.copy(minWidth = 0, minHeight = 0)
                val radicandPlaceable = measurables[0].measure(loose)
                val indexPlaceable = measurables.getOrNull(1)?.measure(loose)
                val radW = radicalWidth.roundToPx().coerceAtLeast(10)
                val minH = (fontSize.value * 1.25f).dp.roundToPx()
                val gapAfterRadical = 2.dp.roundToPx()

                val radicalStartX = if (indexPlaceable != null) {
                    (indexPlaceable.width - (radW * 0.24f)).roundToInt().coerceAtLeast(0)
                } else 0
                val contentH = radicandPlaceable.height.coerceAtLeast(minH)
                val notchY = (contentH * 0.56f).roundToInt()
                val totalH = if (indexPlaceable != null) {
                    maxOf(contentH, (indexPlaceable.height + (contentH * 0.44f)).roundToInt())
                } else contentH
                val topShiftForIndex = totalH - contentH
                val radicandX = radicalStartX + radW + gapAfterRadical
                val totalW = radicandX + radicandPlaceable.width

                metrics[0] = radicalStartX
                metrics[1] = radW
                metrics[2] = topShiftForIndex + notchY

                layout(totalW, totalH) {
                    val radY = topShiftForIndex + (contentH - radicandPlaceable.height) / 2
                    radicandPlaceable.placeRelative(radicandX, radY)
                    indexPlaceable?.let { idx ->
                        val strokePad = strokeDp.roundToPx()
                        val idxY = (topShiftForIndex + notchY - idx.height - strokePad).coerceAtLeast(0)
                        idx.placeRelative(0, idxY)
                    }
                }
            }
        }
        is MathFunctionCall -> {
            if (node.name == "abs" && node.arguments.size == 1) {
                val argSeq = node.arguments[0]
                val tall = remember(argSeq) { containsTallNode(argSeq) }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = if (tall) Modifier.height(IntrinsicSize.Min) else Modifier
                ) {
                    if (tall) {
                        ScalableAbsBar(color = baseColor.copy(alpha = 0.85f), readOnly = readOnly) {
                            onMoveCursor(path + MathSlotRef(nodeIndex, MathFieldSlot.ARGUMENT, 0), 0)
                        }
                    } else {
                        AtomText("|", fontSize, baseColor.copy(alpha = 0.85f), Modifier.padding(end = 1.dp), FontWeight.Normal, readOnly) {
                            onMoveCursor(path + MathSlotRef(nodeIndex, MathFieldSlot.ARGUMENT, 0), 0)
                        }
                    }
                    MathSequenceRow(
                        sequence = argSeq,
                        path = path + MathSlotRef(nodeIndex, MathFieldSlot.ARGUMENT, 0),
                        cursor = cursor,
                        cursorKey = cursorKey,
                        fontSize = fontSize,
                        depth = depth,
                        readOnly = readOnly,
                        textColorOverride = textColorOverride,
                        onMoveCursor = onMoveCursor,
                        onSystemAction = onSystemAction
                    )
                    if (tall) {
                        ScalableAbsBar(color = baseColor.copy(alpha = 0.85f), readOnly = readOnly) {
                            onMoveCursor(path, nodeIndex + 1)
                        }
                    } else {
                        AtomText("|", fontSize, baseColor.copy(alpha = 0.85f), Modifier.padding(start = 1.dp), FontWeight.Normal, readOnly) {
                            onMoveCursor(path, nodeIndex + 1)
                        }
                    }
                }
            } else if (node.name == "log" && node.arguments.size == 2) {
                val baseSeq = node.arguments[0]
                val argSeq = node.arguments[1]
                val tall = remember(argSeq) { containsTallNode(argSeq) }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = if (tall) Modifier.height(IntrinsicSize.Min) else Modifier
                ) {
                    AtomText("log", fontSize, primary, Modifier, FontWeight.Medium, readOnly) {
                        onMoveCursor(path + MathSlotRef(nodeIndex, MathFieldSlot.ARGUMENT, 0), 0)
                    }
                    Box(modifier = Modifier.padding(top = (fontSize.value * 0.35f).dp, end = 1.dp)) {
                        MathSequenceRow(
                            sequence = baseSeq,
                            path = path + MathSlotRef(nodeIndex, MathFieldSlot.ARGUMENT, 0),
                            cursor = cursor,
                            cursorKey = cursorKey,
                            fontSize = (fontSize.value * 0.62f).coerceAtLeast(11f).sp,
                            depth = depth + 1,
                            readOnly = readOnly,
                            textColorOverride = textColorOverride,
                            onMoveCursor = onMoveCursor
                        )
                    }
                    if (tall) {
                        ScalableParenthesis(
                            isOpen = true,
                            color = baseColor.copy(alpha = 0.78f),
                            readOnly = readOnly,
                            onClick = { onMoveCursor(path + MathSlotRef(nodeIndex, MathFieldSlot.ARGUMENT, 1), 0) }
                        )
                    } else {
                        AtomText("(", fontSize, baseColor.copy(alpha = 0.78f), Modifier, FontWeight.Normal, readOnly) {
                            onMoveCursor(path + MathSlotRef(nodeIndex, MathFieldSlot.ARGUMENT, 1), 0)
                        }
                    }
                    MathSequenceRow(
                        sequence = argSeq,
                        path = path + MathSlotRef(nodeIndex, MathFieldSlot.ARGUMENT, 1),
                        cursor = cursor,
                        cursorKey = cursorKey,
                        fontSize = fontSize,
                        depth = depth,
                        readOnly = readOnly,
                        textColorOverride = textColorOverride,
                        onMoveCursor = onMoveCursor
                    )
                    if (tall) {
                        ScalableParenthesis(
                            isOpen = false,
                            color = baseColor.copy(alpha = 0.78f),
                            readOnly = readOnly,
                            onClick = { onMoveCursor(path, nodeIndex + 1) }
                        )
                    } else {
                        AtomText(")", fontSize, baseColor.copy(alpha = 0.78f), Modifier, FontWeight.Normal, readOnly) {
                            onMoveCursor(path, nodeIndex + 1)
                        }
                    }
                }
            } else {
                val tall = remember(node.arguments) { node.arguments.any(::containsTallNode) }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = if (tall) Modifier.height(IntrinsicSize.Min) else Modifier
                ) {
                    AtomText(node.name, fontSize, primary, Modifier, FontWeight.Medium, readOnly) {
                        onMoveCursor(path + MathSlotRef(nodeIndex, MathFieldSlot.ARGUMENT, 0), 0)
                    }
                    if (tall) {
                        ScalableParenthesis(
                            isOpen = true,
                            color = baseColor.copy(alpha = 0.78f),
                            readOnly = readOnly,
                            onClick = { onMoveCursor(path + MathSlotRef(nodeIndex, MathFieldSlot.ARGUMENT, 0), 0) }
                        )
                    } else {
                        AtomText("(", fontSize, baseColor.copy(alpha = 0.78f), Modifier, FontWeight.Normal, readOnly) {
                            onMoveCursor(path + MathSlotRef(nodeIndex, MathFieldSlot.ARGUMENT, 0), 0)
                        }
                    }
                    node.arguments.forEachIndexed { argIdx, argSeq ->
                        if (argIdx > 0) {
                            AtomText(";", fontSize, baseColor.copy(alpha = 0.78f), Modifier, FontWeight.Normal, readOnly) {}
                        }
                        MathSequenceRow(
                            sequence = argSeq,
                            path = path + MathSlotRef(nodeIndex, MathFieldSlot.ARGUMENT, argIdx),
                            cursor = cursor,
                            cursorKey = cursorKey,
                            fontSize = fontSize,
                            depth = depth,
                            readOnly = readOnly,
                            textColorOverride = textColorOverride,
                            onMoveCursor = onMoveCursor
                        )
                    }
                    if (tall) {
                        ScalableParenthesis(
                            isOpen = false,
                            color = baseColor.copy(alpha = 0.78f),
                            readOnly = readOnly,
                            onClick = { onMoveCursor(path, nodeIndex + 1) }
                        )
                    } else {
                        AtomText(")", fontSize, baseColor.copy(alpha = 0.78f), Modifier, FontWeight.Normal, readOnly) {
                            onMoveCursor(path, nodeIndex + 1)
                        }
                    }
                }
            }
        }
        is MathSystem -> {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .height(IntrinsicSize.Min)
                    .padding(horizontal = 2.dp, vertical = 2.dp)
            ) {
                Canvas(
                    modifier = Modifier
                        .width(12.dp)
                        .fillMaxHeight()
                        .padding(vertical = 2.dp)
                ) {
                    val w = size.width
                    val h = size.height
                    val bracePath = Path().apply {
                        moveTo(w * 0.85f, 0f)
                        quadraticTo(w * 0.42f, 0f, w * 0.42f, h * 0.25f)
                        lineTo(w * 0.42f, h * 0.44f)
                        quadraticTo(w * 0.42f, h * 0.5f, w * 0.08f, h * 0.5f)
                        quadraticTo(w * 0.42f, h * 0.5f, w * 0.42f, h * 0.56f)
                        lineTo(w * 0.42f, h * 0.75f)
                        quadraticTo(w * 0.42f, h, w * 0.85f, h)
                    }
                    drawPath(
                        path = bracePath,
                        color = primary,
                        style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    node.rows.forEachIndexed { rowIdx, rowSeq ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            MathSequenceRow(
                                sequence = rowSeq,
                                path = path + MathSlotRef(nodeIndex, MathFieldSlot.ROW, rowIdx),
                                cursor = cursor,
                                cursorKey = cursorKey,
                                fontSize = nestedSize,
                                depth = depth + 1,
                                readOnly = readOnly,
                                textColorOverride = textColorOverride,
                                onMoveCursor = onMoveCursor,
                                onSystemAction = onSystemAction
                            )
                            if (!readOnly && node.rows.size > 2) {
                                AtomText(
                                    text = "−",
                                    fontSize = 13.sp,
                                    color = baseColor.copy(alpha = 0.65f),
                                    modifier = Modifier
                                        .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(6.dp))
                                        .padding(horizontal = 5.dp, vertical = 1.dp),
                                    readOnly = false
                                ) {
                                    onSystemAction(SystemRowAction.RemoveRow(path, nodeIndex, rowIdx))
                                }
                            }
                        }
                    }
                    if (!readOnly && node.rows.size < 6) {
                        AtomText(
                            text = "+ строка",
                            fontSize = 11.sp,
                            color = primary,
                            modifier = Modifier
                                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                                .padding(horizontal = 6.dp, vertical = 1.dp),
                            fontWeight = FontWeight.Medium,
                            readOnly = false
                        ) {
                            onSystemAction(SystemRowAction.AddRow(path, nodeIndex))
                        }
                    }
                }
            }
        }
        is MathDerivative -> {
            val fractionFont = nestedFontSize(fontSize, depth + 1)
            val supSize = (fractionFont.value * 0.72f).coerceAtLeast(10f).sp
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 2.dp)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(end = 3.dp)) {
                    Row(verticalAlignment = Alignment.Top) {
                        Text("d", style = MaterialTheme.typography.labelSmall.copy(fontSize = fractionFont), color = primary, fontWeight = FontWeight.SemiBold)
                        if (node.orderSeq != null) {
                            MathSequenceRow(
                                sequence = node.orderSeq,
                                path = path + MathSlotRef(nodeIndex, MathFieldSlot.ORDER),
                                cursor = cursor,
                                cursorKey = cursorKey,
                                fontSize = supSize,
                                depth = depth + 1,
                                readOnly = readOnly,
                                textColorOverride = textColorOverride ?: primary,
                                onMoveCursor = onMoveCursor,
                                onSystemAction = onSystemAction
                            )
                        } else if (node.order > 1) {
                            Text(node.order.toString(), style = MaterialTheme.typography.labelSmall.copy(fontSize = supSize), color = primary, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Box(modifier = Modifier.width(if (node.variableSeq != null || node.order > 1 || node.orderSeq != null) 24.dp else 18.dp).height(1.3.dp).background(primary))
                    Row(verticalAlignment = Alignment.Top) {
                        Text("d", style = MaterialTheme.typography.labelSmall.copy(fontSize = fractionFont), color = primary, fontWeight = FontWeight.SemiBold)
                        if (node.variableSeq != null) {
                            MathSequenceRow(
                                sequence = node.variableSeq,
                                path = path + MathSlotRef(nodeIndex, MathFieldSlot.VARIABLE),
                                cursor = cursor,
                                cursorKey = cursorKey,
                                fontSize = fractionFont,
                                depth = depth + 1,
                                readOnly = readOnly,
                                textColorOverride = textColorOverride ?: primary,
                                onMoveCursor = onMoveCursor,
                                onSystemAction = onSystemAction
                            )
                        } else {
                            Text(node.variable, style = MaterialTheme.typography.labelSmall.copy(fontSize = fractionFont), color = primary, fontWeight = FontWeight.SemiBold)
                        }
                        if (node.orderSeq == null && node.order > 1) {
                            Text(node.order.toString(), style = MaterialTheme.typography.labelSmall.copy(fontSize = supSize), color = primary, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                AtomText("[", fontSize, baseColor.copy(alpha = 0.78f), Modifier, FontWeight.Normal, readOnly) {
                    onMoveCursor(path + MathSlotRef(nodeIndex, MathFieldSlot.BODY), 0)
                }
                MathSequenceRow(
                    sequence = node.body,
                    path = path + MathSlotRef(nodeIndex, MathFieldSlot.BODY),
                    cursor = cursor,
                    cursorKey = cursorKey,
                    fontSize = fontSize,
                    depth = depth,
                    readOnly = readOnly,
                    textColorOverride = textColorOverride,
                    onMoveCursor = onMoveCursor,
                    onSystemAction = onSystemAction
                )
                AtomText("]", fontSize, baseColor.copy(alpha = 0.78f), Modifier, FontWeight.Normal, readOnly) {
                    onMoveCursor(path, nodeIndex + 1)
                }
            }
        }
        is MathIntegral -> {
            val boundSize = (fontSize.value * 0.56f).coerceAtLeast(11f).sp
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 2.dp)) {
                Canvas(modifier = Modifier.width(12.dp).height((fontSize.value * 1.55f).dp)) {
                    val w = size.width
                    val h = size.height
                    val p = Path().apply {
                        moveTo(w * 0.85f, h * 0.08f)
                        quadraticTo(w * 0.55f, h * 0.02f, w * 0.50f, h * 0.50f)
                        quadraticTo(w * 0.45f, h * 0.98f, w * 0.15f, h * 0.92f)
                    }
                    drawPath(p, color = primary, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
                }
                if (node.lower != null && node.upper != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.padding(end = 3.dp)) {
                        MathSequenceRow(
                            sequence = node.upper,
                            path = path + MathSlotRef(nodeIndex, MathFieldSlot.UPPER),
                            cursor = cursor,
                            cursorKey = cursorKey,
                            fontSize = boundSize,
                            depth = depth + 1,
                            readOnly = readOnly,
                            textColorOverride = textColorOverride,
                            onMoveCursor = onMoveCursor,
                            onSystemAction = onSystemAction
                        )
                        MathSequenceRow(
                            sequence = node.lower,
                            path = path + MathSlotRef(nodeIndex, MathFieldSlot.LOWER),
                            cursor = cursor,
                            cursorKey = cursorKey,
                            fontSize = boundSize,
                            depth = depth + 1,
                            readOnly = readOnly,
                            textColorOverride = textColorOverride,
                            onMoveCursor = onMoveCursor,
                            onSystemAction = onSystemAction
                        )
                    }
                }
                MathSequenceRow(
                    sequence = node.body,
                    path = path + MathSlotRef(nodeIndex, MathFieldSlot.BODY),
                    cursor = cursor,
                    cursorKey = cursorKey,
                    fontSize = fontSize,
                    depth = depth,
                    readOnly = readOnly,
                    textColorOverride = textColorOverride,
                    onMoveCursor = onMoveCursor,
                    onSystemAction = onSystemAction
                )
                AtomText(" d", fontSize, primary, Modifier, FontWeight.Medium, readOnly) {
                    if (node.variableSeq != null) {
                        onMoveCursor(path + MathSlotRef(nodeIndex, MathFieldSlot.VARIABLE), 0)
                    } else {
                        onMoveCursor(path, nodeIndex + 1)
                    }
                }
                if (node.variableSeq != null) {
                    MathSequenceRow(
                        sequence = node.variableSeq,
                        path = path + MathSlotRef(nodeIndex, MathFieldSlot.VARIABLE),
                        cursor = cursor,
                        cursorKey = cursorKey,
                        fontSize = fontSize,
                        depth = depth,
                        readOnly = readOnly,
                        textColorOverride = textColorOverride ?: primary,
                        onMoveCursor = onMoveCursor,
                        onSystemAction = onSystemAction
                    )
                } else {
                    AtomText(node.variable, fontSize, primary, Modifier, FontWeight.Medium, readOnly) {
                        onMoveCursor(path, nodeIndex + 1)
                    }
                }
            }
        }
        is MathLimit -> {
            val subSize = (fontSize.value * 0.58f).coerceAtLeast(11f).sp
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 2.dp)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(end = 4.dp)) {
                    AtomText("lim", fontSize, primary, Modifier, FontWeight.SemiBold, readOnly) {
                        onMoveCursor(path + MathSlotRef(nodeIndex, MathFieldSlot.TARGET), 0)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (node.variableSeq != null) {
                            MathSequenceRow(
                                sequence = node.variableSeq,
                                path = path + MathSlotRef(nodeIndex, MathFieldSlot.VARIABLE),
                                cursor = cursor,
                                cursorKey = cursorKey,
                                fontSize = subSize,
                                depth = depth + 1,
                                readOnly = readOnly,
                                textColorOverride = textColorOverride,
                                onMoveCursor = onMoveCursor,
                                onSystemAction = onSystemAction
                            )
                            Text("→", style = MaterialTheme.typography.labelSmall.copy(fontSize = subSize), color = baseColor)
                        } else {
                            Text("${node.variable}→", style = MaterialTheme.typography.labelSmall.copy(fontSize = subSize), color = baseColor)
                        }
                        MathSequenceRow(
                            sequence = node.target,
                            path = path + MathSlotRef(nodeIndex, MathFieldSlot.TARGET),
                            cursor = cursor,
                            cursorKey = cursorKey,
                            fontSize = subSize,
                            depth = depth + 1,
                            readOnly = readOnly,
                            textColorOverride = textColorOverride,
                            onMoveCursor = onMoveCursor,
                            onSystemAction = onSystemAction
                        )
                        val dirBadge = when (node.direction) {
                            com.mathflow.app.engine.LimitDirection.LEFT -> "⁻"
                            com.mathflow.app.engine.LimitDirection.RIGHT -> "⁺"
                            com.mathflow.app.engine.LimitDirection.BOTH -> ""
                        }
                        if (dirBadge.isNotEmpty()) {
                            Text(
                                text = dirBadge,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = subSize, fontWeight = FontWeight.Bold),
                                color = primary
                            )
                        }
                    }
                }
                MathSequenceRow(
                    sequence = node.body,
                    path = path + MathSlotRef(nodeIndex, MathFieldSlot.BODY),
                    cursor = cursor,
                    cursorKey = cursorKey,
                    fontSize = fontSize,
                    depth = depth,
                    readOnly = readOnly,
                    textColorOverride = textColorOverride,
                    onMoveCursor = onMoveCursor,
                    onSystemAction = onSystemAction
                )
            }
        }
        is MathSum, is MathProduct -> {
            val isProd = node is MathProduct
            val glyph = if (isProd) "∏" else "∑"
            val upperSeq = if (isProd) (node as MathProduct).upper else (node as MathSum).upper
            val lowerSeq = if (isProd) (node as MathProduct).lower else (node as MathSum).lower
            val bodySeq = if (isProd) (node as MathProduct).body else (node as MathSum).body
            val varName = if (isProd) (node as MathProduct).variable else (node as MathSum).variable
            val varSeq = if (isProd) (node as MathProduct).variableSeq else (node as MathSum).variableSeq
            val subSize = (fontSize.value * 0.56f).coerceAtLeast(10.5f).sp
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 2.dp)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(end = 4.dp)) {
                    MathSequenceRow(
                        sequence = upperSeq,
                        path = path + MathSlotRef(nodeIndex, MathFieldSlot.UPPER),
                        cursor = cursor,
                        cursorKey = cursorKey,
                        fontSize = subSize,
                        depth = depth + 1,
                        readOnly = readOnly,
                        textColorOverride = textColorOverride,
                        onMoveCursor = onMoveCursor,
                        onSystemAction = onSystemAction
                    )
                    AtomText(glyph, (fontSize.value * 1.28f).sp, primary, Modifier, FontWeight.Medium, readOnly) {
                        onMoveCursor(path + MathSlotRef(nodeIndex, MathFieldSlot.LOWER), 0)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (varSeq != null) {
                            MathSequenceRow(
                                sequence = varSeq,
                                path = path + MathSlotRef(nodeIndex, MathFieldSlot.VARIABLE),
                                cursor = cursor,
                                cursorKey = cursorKey,
                                fontSize = subSize,
                                depth = depth + 1,
                                readOnly = readOnly,
                                textColorOverride = textColorOverride,
                                onMoveCursor = onMoveCursor,
                                onSystemAction = onSystemAction
                            )
                            Text("=", style = MaterialTheme.typography.labelSmall.copy(fontSize = subSize), color = baseColor)
                        } else {
                            Text("$varName=", style = MaterialTheme.typography.labelSmall.copy(fontSize = subSize), color = baseColor)
                        }
                        MathSequenceRow(
                            sequence = lowerSeq,
                            path = path + MathSlotRef(nodeIndex, MathFieldSlot.LOWER),
                            cursor = cursor,
                            cursorKey = cursorKey,
                            fontSize = subSize,
                            depth = depth + 1,
                            readOnly = readOnly,
                            textColorOverride = textColorOverride,
                            onMoveCursor = onMoveCursor,
                            onSystemAction = onSystemAction
                        )
                    }
                }
                MathSequenceRow(
                    sequence = bodySeq,
                    path = path + MathSlotRef(nodeIndex, MathFieldSlot.BODY),
                    cursor = cursor,
                    cursorKey = cursorKey,
                    fontSize = fontSize,
                    depth = depth,
                    readOnly = readOnly,
                    textColorOverride = textColorOverride,
                    onMoveCursor = onMoveCursor,
                    onSystemAction = onSystemAction
                )
            }
        }
        is MathPlaceholder -> {
            SlotPlaceholderBox(
                active = cursor != null && cursor.path == path && cursor.offset == 0,
                cursorKey = cursorKey,
                depth = depth,
                readOnly = readOnly,
                onClick = { onMoveCursor(path, 0) }
            )
        }
        is MathMatrix -> {
            val isFocusedInside = !readOnly && cursor != null &&
                cursor.path.size > path.size &&
                cursor.path.take(path.size) == path &&
                cursor.path[path.size].nodeIndex == nodeIndex &&
                cursor.path[path.size].slot == MathFieldSlot.CELL
            val cellFont = nestedFontSize(fontSize, depth + 1)
            val outlineColor = MaterialTheme.colorScheme.outlineVariant
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.padding(horizontal = 2.dp)
            ) {
                Row(
                    modifier = Modifier.height(IntrinsicSize.Min),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ScalableSquareBracket(
                        isOpen = true,
                        color = if (readOnly) baseColor else primary.copy(alpha = 0.85f),
                        readOnly = readOnly
                    ) { onMoveCursor(path + MathSlotRef(nodeIndex, MathFieldSlot.CELL, 0), 0) }
                    Column(
                        verticalArrangement = Arrangement.spacedBy(if (readOnly) 1.dp else 2.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(horizontal = 3.dp, vertical = 1.dp)
                    ) {
                        for (r in 0 until node.rows) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(if (readOnly) 6.dp else 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                for (c in 0 until node.cols) {
                                    val cellIdx = r * node.cols + c
                                    val cellPath = path + MathSlotRef(nodeIndex, MathFieldSlot.CELL, cellIdx)
                                    val isCellActive = !readOnly && cursor != null && cursor.path == cellPath
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .defaultMinSize(minWidth = if (readOnly) 14.dp else 22.dp, minHeight = if (readOnly) 14.dp else 18.dp)
                                            .then(
                                                if (readOnly) Modifier
                                                else Modifier
                                                    .border(
                                                        width = if (isCellActive) 1.2.dp else 0.7.dp,
                                                        color = if (isCellActive) primary else outlineColor.copy(alpha = 0.45f),
                                                        shape = RoundedCornerShape(6.dp)
                                                    )
                                                    .padding(horizontal = 4.dp, vertical = 1.dp)
                                            )
                                            .then(
                                                if (readOnly) Modifier else Modifier.clickable(
                                                    interactionSource = remember { MutableInteractionSource() },
                                                    indication = null
                                                ) {
                                                    val childCount = if (node.cells[cellIdx].children.singleOrNull() is MathPlaceholder) 0 else node.cells[cellIdx].children.size
                                                    onMoveCursor(cellPath, childCount)
                                                }
                                            )
                                    ) {
                                        MathSequenceRow(
                                            sequence = node.cells[cellIdx],
                                            path = cellPath,
                                            cursor = cursor,
                                            cursorKey = cursorKey,
                                            fontSize = cellFont,
                                            depth = depth + 1,
                                            readOnly = readOnly,
                                            textColorOverride = textColorOverride,
                                            onMoveCursor = onMoveCursor,
                                            onSystemAction = onSystemAction
                                        )
                                    }
                                }
                            }
                        }
                    }
                    ScalableSquareBracket(
                        isOpen = false,
                        color = if (readOnly) baseColor else primary.copy(alpha = 0.85f),
                        readOnly = readOnly
                    ) { onMoveCursor(path, nodeIndex + 1) }
                }
                if (isFocusedInside) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (node.rows < 6) {
                            MatrixActionBadge("+стр", primary) {
                                onSystemAction(SystemRowAction.MatrixAddRow(path, nodeIndex))
                            }
                        }
                        if (node.rows > 1) {
                            MatrixActionBadge("−стр", baseColor.copy(alpha = 0.75f)) {
                                onSystemAction(SystemRowAction.MatrixRemoveRow(path, nodeIndex))
                            }
                        }
                        if (node.cols < 6) {
                            MatrixActionBadge("+стлб", primary) {
                                onSystemAction(SystemRowAction.MatrixAddCol(path, nodeIndex))
                            }
                        }
                        if (node.cols > 1) {
                            MatrixActionBadge("−стлб", baseColor.copy(alpha = 0.75f)) {
                                onSystemAction(SystemRowAction.MatrixRemoveCol(path, nodeIndex))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MatrixActionBadge(
    label: String,
    color: Color,
    onClick: () -> Unit
) {
    Text(
        text = label,
        color = color,
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .border(1.dp, color.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 1.dp)
    )
}

@Composable
private fun ScalableSquareBracket(
    isOpen: Boolean,
    color: Color,
    readOnly: Boolean,
    onClick: () -> Unit
) {
    val mod = Modifier
        .width(7.dp)
        .fillMaxHeight()
        .padding(vertical = 1.dp)
        .then(
            if (readOnly) Modifier else Modifier.clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
        )
    Canvas(modifier = mod) {
        val w = size.width
        val h = size.height
        val strokeWidth = 1.7.dp.toPx()
        val path = Path().apply {
            if (isOpen) {
                moveTo(w * 0.9f, 0f)
                lineTo(w * 0.25f, 0f)
                lineTo(w * 0.25f, h)
                lineTo(w * 0.9f, h)
            } else {
                moveTo(w * 0.1f, 0f)
                lineTo(w * 0.75f, 0f)
                lineTo(w * 0.75f, h)
                lineTo(w * 0.1f, h)
            }
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

@Composable
private fun ScalableParenthesis(
    isOpen: Boolean,
    color: Color,
    readOnly: Boolean,
    onClick: () -> Unit
) {
    val mod = Modifier
        .width(9.dp)
        .fillMaxHeight()
        .padding(vertical = 2.dp)
        .then(
            if (readOnly) Modifier else Modifier.clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
        )
    Canvas(modifier = mod) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            if (isOpen) {
                moveTo(w * 0.85f, 0f)
                quadraticTo(w * 0.1f, h * 0.5f, w * 0.85f, h)
            } else {
                moveTo(w * 0.15f, 0f)
                quadraticTo(w * 0.9f, h * 0.5f, w * 0.15f, h)
            }
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(width = 1.7.dp.toPx(), cap = StrokeCap.Round)
        )
    }
}

@Composable
private fun AtomText(
    text: String,
    fontSize: TextUnit,
    color: Color,
    modifier: Modifier = Modifier,
    fontWeight: FontWeight = FontWeight.Normal,
    readOnly: Boolean = false,
    onClick: () -> Unit
) {
    Text(
        text = text,
        style = MaterialTheme.typography.headlineSmall.copy(
            fontSize = fontSize,
            fontFeatureSettings = "tnum"
        ),
        color = color,
        fontWeight = fontWeight,
        maxLines = 1,
        modifier = if (readOnly) modifier else modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = onClick
        )
    )
}

@Composable
private fun ScalableAbsBar(
    color: Color,
    readOnly: Boolean,
    onClick: () -> Unit
) {
    val mod = Modifier
        .width(6.dp)
        .fillMaxHeight()
        .padding(vertical = 2.dp)
        .then(
            if (readOnly) Modifier else Modifier.clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
        )
    Canvas(modifier = mod) {
        val x = size.width * 0.5f
        drawLine(
            color = color,
            start = androidx.compose.ui.geometry.Offset(x, 0f),
            end = androidx.compose.ui.geometry.Offset(x, size.height),
            strokeWidth = 1.7.dp.toPx(),
            cap = StrokeCap.Round
        )
    }
}

@Composable
private fun SlotPlaceholderBox(
    active: Boolean,
    cursorKey: String,
    depth: Int,
    readOnly: Boolean,
    onClick: () -> Unit
) {
    val width = when {
        depth >= 3 -> 13.dp
        depth == 2 -> 15.dp
        depth == 1 -> 18.dp
        else -> 22.dp
    }
    val height = when {
        depth >= 3 -> 14.dp
        depth == 2 -> 17.dp
        depth == 1 -> 20.dp
        else -> 26.dp
    }
    val borderColor = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
    val fillColor = if (active) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (active && !readOnly) CursorBar(height = height, cursorKey = cursorKey)
        Box(
            modifier = Modifier
                .width(width)
                .height(height)
                .background(fillColor, RoundedCornerShape(6.dp))
                .border(1.2.dp, borderColor, RoundedCornerShape(6.dp))
                .then(
                    if (readOnly) Modifier else Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onClick
                    )
                )
        )
    }
}

@Composable
private fun CursorBar(height: Dp, cursorKey: String) {
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    val visibleState = remember { mutableStateOf(true) }
    LaunchedEffect(cursorKey) {
        visibleState.value = true
        bringIntoViewRequester.bringIntoView()
        while (true) {
            delay(530L)
            visibleState.value = !visibleState.value
        }
    }
    val primary = MaterialTheme.colorScheme.primary
    Box(
        modifier = Modifier
            .bringIntoViewRequester(bringIntoViewRequester)
            .width(2.dp)
            .height(height)
            .drawWithContent {
                if (visibleState.value) {
                    drawRect(color = primary)
                }
            }
    )
}

private fun containsTallNode(sequence: MathSequence): Boolean = sequence.children.any { node ->
    when (node) {
        is MathFraction, is MathRoot, is MathSuperscript,
        is MathMatrix, is MathSystem, is MathIntegral,
        is MathLimit, is MathDerivative -> true
        is MathGroup -> containsTallNode(node.body)
        is MathFunctionCall -> node.arguments.any(::containsTallNode)
        is MathSequence -> containsTallNode(node)
        else -> false
    }
}

private fun nestedFontSize(parent: TextUnit, depth: Int): TextUnit {
    val factor = when (depth) {
        0 -> 0.78f
        1 -> 0.82f
        else -> 0.88f
    }
    return (parent.value * factor).coerceAtLeast(12f).sp
}

private fun errorHighlightModifier(errorColor: Color): Modifier = Modifier
    .background(errorColor.copy(alpha = 0.12f), RoundedCornerShape(6.dp))
    .drawBehind {
        val y = size.height - 1.dp.toPx()
        drawLine(
            color = errorColor,
            start = Offset(0f, y),
            end = Offset(size.width, y),
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round
        )
    }

/**
 * Finds matching (or unmatched) flat parenthesis tokens in [children] when the cursor sits
 * immediately before or after `(` or `)`. Value `true` = matched pair, `false` = unmatched paren.
 */
internal fun findFlatParenHighlights(
    children: List<MathFieldNode>,
    cursorOffset: Int
): Map<Int, Boolean> {
    fun parenChar(idx: Int): Char? {
        val op = children.getOrNull(idx) as? MathOperator ?: return null
        return when (op.symbol) {
            "(", "（" -> '('
            ")", "）" -> ')'
            else -> null
        }
    }

    val anchorIdx = when {
        parenChar(cursorOffset - 1) != null -> cursorOffset - 1
        parenChar(cursorOffset) != null -> cursorOffset
        else -> return emptyMap()
    }
    val ch = parenChar(anchorIdx) ?: return emptyMap()
    if (ch == '(') {
        var depth = 0
        for (i in anchorIdx until children.size) {
            when (parenChar(i)) {
                '(' -> depth++
                ')' -> {
                    depth--
                    if (depth == 0) return mapOf(anchorIdx to true, i to true)
                }
            }
        }
        return mapOf(anchorIdx to false)
    } else {
        var depth = 0
        for (i in anchorIdx downTo 0) {
            when (parenChar(i)) {
                ')' -> depth++
                '(' -> {
                    depth--
                    if (depth == 0) return mapOf(anchorIdx to true, i to true)
                }
            }
        }
        return mapOf(anchorIdx to false)
    }
}
