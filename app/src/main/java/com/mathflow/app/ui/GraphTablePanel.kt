package com.mathflow.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import com.mathflow.app.ui.theme.currentLiquidPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mathflow.app.R
import com.mathflow.app.engine.AngleMode
import com.mathflow.app.engine.CompiledGraphSpec
import com.mathflow.app.engine.ExpressionNode
import com.mathflow.app.engine.ExpressionParser
import com.mathflow.app.engine.GraphEngine
import com.mathflow.app.engine.GraphKeyPoint
import com.mathflow.app.engine.GraphKeyPointKind
import com.mathflow.app.engine.ImplicitGridScratch
import com.mathflow.app.engine.MathDisplayFormatter
import com.mathflow.app.engine.NumericExpressionEngine
import com.mathflow.app.engine.RegressionResult
import com.mathflow.app.ui.components.LiquidHeaderActionPill
import com.mathflow.app.ui.components.LiquidScrollableTabRibbon
import com.mathflow.app.ui.components.LiquidSegmentedSlider
import com.mathflow.app.ui.components.LocalHapticsEnabled
import com.mathflow.app.ui.components.LocalReduceMotion
import com.mathflow.app.ui.components.MathFlowChromeTokens
import com.mathflow.app.ui.components.MathFlowTopBar
import com.mathflow.app.ui.theme.liquidGlassBorderBrush
import com.mathflow.app.ui.theme.liquidGlassSurfaceColor
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.delay

import androidx.compose.runtime.MutableDoubleState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.snapshots.SnapshotStateMap

@Composable
internal fun GraphValueTablePanel(
    spec: CompiledGraphSpec,
    angle: AngleMode,
    paramsSnapshot: Map<String, Double>,
    tableStep: Double,
    decimalSeparator: Char,
    primaryColor: Color,
    labelColor: Color,
    glassSurface: Color,
    glassBorder: Brush,
    selectedPointState: MutableState<GraphKeyPoint?>,
    centerXState: MutableDoubleState,
    centerYState: MutableDoubleState,
    modifier: Modifier = Modifier
) {
    var selectedPoint by selectedPointState
    var centerX by centerXState
    var centerY by centerYState
    Box(modifier = modifier) {
    var tableStartText by rememberSaveable { mutableStateOf("-5") }
    var tableEndText by rememberSaveable { mutableStateOf("5") }
    var tableStepText by rememberSaveable { mutableStateOf("1") }
    val parsedStart = tableStartText.trim().replace(',', '.').replace('−', '-').toDoubleOrNull() ?: -5.0
    val parsedEnd = tableEndText.trim().replace(',', '.').replace('−', '-').toDoubleOrNull() ?: 5.0
    val parsedStep = tableStepText.trim().replace(',', '.').replace('−', '-').toDoubleOrNull()?.takeIf { it > 0.0 } ?: tableStep
    val rows by produceState<List<GraphEngine.GraphTableRow>>(
        initialValue = emptyList(),
        spec, parsedStart, parsedEnd, parsedStep, angle, paramsSnapshot
    ) {
        value = withContext(Dispatchers.Default) {
            GraphEngine.buildValueTableRange(
                spec = spec,
                start = parsedStart,
                end = parsedEnd,
                step = parsedStep,
                angleMode = angle,
                params = paramsSnapshot
            )
        }
    }
    Surface(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 4.dp),
        shape = RoundedCornerShape(MathFlowChromeTokens.CardRadius),
        color = glassSurface,
        border = BorderStroke(1.dp, glassBorder)
    ) {
        Column(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = tableStartText,
                    onValueChange = { tableStartText = it.take(10) },
                    label = { Text(stringResource(R.string.graph_table_start), fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = tableEndText,
                    onValueChange = { tableEndText = it.take(10) },
                    label = { Text(stringResource(R.string.graph_table_end), fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = tableStepText,
                    onValueChange = { tableStepText = it.take(10) },
                    label = { Text(stringResource(R.string.graph_table_step), fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 3.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("x", style = MaterialTheme.typography.labelSmall, color = labelColor, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(0.85f))
                Text("f(x)", style = MaterialTheme.typography.labelSmall, color = labelColor, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1.1f))
                Text("f'(x)", style = MaterialTheme.typography.labelSmall, color = labelColor, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 2.dp)
            ) {
                itemsIndexed(rows) { _, row ->
                    val rx = row.x
                    val ry = row.y
                    val rdy = row.dy
                    val xStr = GraphEngine.formatAxisNumber(rx, decimalSeparator)
                    val yStr = if (ry.isFinite()) GraphEngine.formatAxisNumber(ry, decimalSeparator) else "—"
                    val dyStr = if (rdy.isFinite()) GraphEngine.formatAxisNumber(rdy, decimalSeparator) else "—"
                    val isRowSelected = selectedPoint != null && abs(selectedPoint!!.x - rx) < 1e-6
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (isRowSelected) primaryColor.copy(alpha = 0.14f) else Color.Transparent
                            )
                            .clickable(enabled = ry.isFinite()) {
                                selectedPoint = GraphKeyPoint(
                                    rx,
                                    ry,
                                    GraphKeyPointKind.Y_INTERCEPT,
                                    GraphEngine.formatCoord(rx, ry, decimalSeparator)
                                )
                                centerX = rx
                                centerY = ry
                            }
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = xStr,
                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = if (isRowSelected) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier.weight(0.85f),
                            maxLines = 1
                        )
                        Text(
                            text = yStr,
                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                            color = if (ry.isFinite()) primaryColor else labelColor,
                            fontWeight = if (ry.isFinite()) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier.weight(1.1f),
                            maxLines = 1
                        )
                        Text(
                            text = dyStr,
                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                            color = if (rdy.isFinite()) MaterialTheme.colorScheme.tertiary else labelColor,
                            modifier = Modifier.weight(1f),
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
    }
}