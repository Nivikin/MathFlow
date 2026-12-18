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


@Composable
internal fun MathSystemNodeView(
    node: MathSystem,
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
                    text = stringResource(R.string.mf_add_row),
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

@Composable
internal fun MathMatrixNodeView(
    node: MathMatrix,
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
                    MatrixActionBadge(stringResource(R.string.mf_mat_add_row), primary) {
                        onSystemAction(SystemRowAction.MatrixAddRow(path, nodeIndex))
                    }
                }
                if (node.rows > 1) {
                    MatrixActionBadge(stringResource(R.string.mf_mat_rem_row), baseColor.copy(alpha = 0.75f)) {
                        onSystemAction(SystemRowAction.MatrixRemoveRow(path, nodeIndex))
                    }
                }
                if (node.cols < 6) {
                    MatrixActionBadge(stringResource(R.string.mf_mat_add_col), primary) {
                        onSystemAction(SystemRowAction.MatrixAddCol(path, nodeIndex))
                    }
                }
                if (node.cols > 1) {
                    MatrixActionBadge(stringResource(R.string.mf_mat_rem_col), baseColor.copy(alpha = 0.75f)) {
                        onSystemAction(SystemRowAction.MatrixRemoveCol(path, nodeIndex))
                    }
                }
            }
        }
    }
}
