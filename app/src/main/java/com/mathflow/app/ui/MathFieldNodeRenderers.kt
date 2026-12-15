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


@Composable
internal fun MathNodeItem(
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
    val errorMod = if (isErrorNode) Modifier.errorHighlight(colorScheme.error) else Modifier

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
        is MathSystem -> MathSystemNodeView(node, path, nodeIndex, cursor, cursorKey, fontSize, nestedSize, depth, readOnly, textColorOverride, baseColor, primary, onMoveCursor, onSystemAction)
        is MathDerivative -> MathDerivativeNodeView(node, path, nodeIndex, cursor, cursorKey, fontSize, nestedSize, depth, readOnly, textColorOverride, baseColor, primary, onMoveCursor, onSystemAction)
        is MathIntegral -> MathIntegralNodeView(node, path, nodeIndex, cursor, cursorKey, fontSize, nestedSize, depth, readOnly, textColorOverride, baseColor, primary, onMoveCursor, onSystemAction)
        is MathLimit -> MathLimitNodeView(node, path, nodeIndex, cursor, cursorKey, fontSize, nestedSize, depth, readOnly, textColorOverride, baseColor, primary, onMoveCursor, onSystemAction)
        is MathSum, is MathProduct -> MathSumOrProductNodeView(node, path, nodeIndex, cursor, cursorKey, fontSize, nestedSize, depth, readOnly, textColorOverride, baseColor, primary, onMoveCursor, onSystemAction)
        is MathPlaceholder -> {
            SlotPlaceholderBox(
                active = cursor != null && cursor.path == path && cursor.offset == 0,
                cursorKey = cursorKey,
                depth = depth,
                readOnly = readOnly,
                onClick = { onMoveCursor(path, 0) }
            )
        }
        is MathMatrix -> MathMatrixNodeView(node, path, nodeIndex, cursor, cursorKey, fontSize, nestedSize, depth, readOnly, textColorOverride, baseColor, primary, onMoveCursor, onSystemAction)
    }
}
