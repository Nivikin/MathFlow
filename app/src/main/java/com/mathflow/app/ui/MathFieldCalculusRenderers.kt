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
internal fun MathDerivativeNodeView(
    node: MathDerivative,
    path: List<MathSlotRef>,
    nodeIndex: Int,
    cursor: MathFieldCursor?,
    cursorKey: String,
    fontSize: TextUnit,
    nestedSize: TextUnit,
    depth: Int,
    readOnly: Boolean,
    textColorOverride: Color?,
    baseColor: Color,
    primary: Color,
    onMoveCursor: (List<MathSlotRef>, Int) -> Unit,
    onSystemAction: (SystemRowAction) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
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

@Composable
internal fun MathIntegralNodeView(
    node: MathIntegral,
    path: List<MathSlotRef>,
    nodeIndex: Int,
    cursor: MathFieldCursor?,
    cursorKey: String,
    fontSize: TextUnit,
    nestedSize: TextUnit,
    depth: Int,
    readOnly: Boolean,
    textColorOverride: Color?,
    baseColor: Color,
    primary: Color,
    onMoveCursor: (List<MathSlotRef>, Int) -> Unit,
    onSystemAction: (SystemRowAction) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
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

@Composable
internal fun MathLimitNodeView(
    node: MathLimit,
    path: List<MathSlotRef>,
    nodeIndex: Int,
    cursor: MathFieldCursor?,
    cursorKey: String,
    fontSize: TextUnit,
    nestedSize: TextUnit,
    depth: Int,
    readOnly: Boolean,
    textColorOverride: Color?,
    baseColor: Color,
    primary: Color,
    onMoveCursor: (List<MathSlotRef>, Int) -> Unit,
    onSystemAction: (SystemRowAction) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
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

@Composable
internal fun MathSumOrProductNodeView(
    node: MathFieldNode,
    path: List<MathSlotRef>,
    nodeIndex: Int,
    cursor: MathFieldCursor?,
    cursorKey: String,
    fontSize: TextUnit,
    nestedSize: TextUnit,
    depth: Int,
    readOnly: Boolean,
    textColorOverride: Color?,
    baseColor: Color,
    primary: Color,
    onMoveCursor: (List<MathSlotRef>, Int) -> Unit,
    onSystemAction: (SystemRowAction) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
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
