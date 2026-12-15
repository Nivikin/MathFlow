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
internal fun MatrixActionBadge(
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
internal fun ScalableSquareBracket(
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
internal fun ScalableParenthesis(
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
internal fun AtomText(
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
internal fun ScalableAbsBar(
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
internal fun SlotPlaceholderBox(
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
internal fun CursorBar(height: Dp, cursorKey: String) {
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

internal fun containsTallNode(sequence: MathSequence): Boolean = sequence.children.any { node ->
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

internal fun nestedFontSize(parent: TextUnit, depth: Int): TextUnit {
    val factor = when (depth) {
        0 -> 0.78f
        1 -> 0.82f
        else -> 0.88f
    }
    return (parent.value * factor).coerceAtLeast(12f).sp
}

internal fun Modifier.errorHighlight(errorColor: Color): Modifier = this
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
