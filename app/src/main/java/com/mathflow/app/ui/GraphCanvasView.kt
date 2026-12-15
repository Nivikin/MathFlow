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
import androidx.compose.ui.text.TextMeasurer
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
internal fun GraphCanvasView(
    spec: CompiledGraphSpec?,
    activeExpression: String,
    expression: String,
    interactionMode: GraphInteractionMode,
    keyPoints: List<GraphKeyPoint>,
    implicitSegmentsSnapshot: FloatArray,
    paramsSnapshot: Map<String, Double>,
    angle: AngleMode,
    paramTurns: Int,
    decimalSeparator: Char,
    hapticsEnabled: Boolean,
    primaryColor: Color,
    secondaryColor: Color,
    tertiaryColor: Color,
    gridColor: Color,
    axisColor: Color,
    labelColor: Color,
    multiPalette: List<Color>,
    scratchPath: Path,
    fillPath: Path,
    textMeasurer: TextMeasurer,
    haptic: androidx.compose.ui.hapticfeedback.HapticFeedback,
    centerXState: MutableDoubleState,
    centerYState: MutableDoubleState,
    halfWidthState: MutableDoubleState,
    selectedPointState: MutableState<GraphKeyPoint?>,
    integralAState: MutableDoubleState,
    integralBState: MutableDoubleState,
    showTangentState: MutableState<Boolean>,
    modifier: Modifier = Modifier
) {
    var centerX by centerXState
    var centerY by centerYState
    var halfWidth by halfWidthState
    var selectedPoint by selectedPointState
    var integralA by integralAState
    var integralB by integralBState
    var showTangent by showTangentState
Box(
    modifier = modifier.fillMaxWidth()
        .padding(horizontal = 8.dp, vertical = 4.dp)
        .clip(RoundedCornerShape(20.dp))
        .background(MaterialTheme.colorScheme.surface)
) {
    if (spec == null) {
        Text(
            text = if (activeExpression.isBlank()) {
                stringResource(R.string.graph_empty_hint)
            } else {
                stringResource(R.string.graph_plot_error)
            },
            modifier = Modifier.align(Alignment.Center).padding(16.dp),
            color = if (activeExpression.isBlank()) labelColor else MaterialTheme.colorScheme.error
        )
    } else {
        val latestKeyPoints by rememberUpdatedState(keyPoints)
        val latestCenterX by rememberUpdatedState(centerX)
        val latestHalfWidth by rememberUpdatedState(halfWidth)
        val latestParams by rememberUpdatedState(paramsSnapshot)
        val canvasContentDescription = if (expression.isNotBlank()) {
            stringResource(R.string.graph_cd_function, expression)
        } else {
            stringResource(R.string.graph_cd_canvas)
        }
            val labelStyle = remember(labelColor) { TextStyle(color = labelColor, fontSize = 10.sp) }
            val calloutStyle = remember(primaryColor) { TextStyle(color = primaryColor, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
            val density = LocalDensity.current
            val curveStroke = remember(density) {
                Stroke(width = with(density) { 2.4.dp.toPx() }, cap = StrokeCap.Round, join = StrokeJoin.Round)
            }
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .semantics {
                        contentDescription = canvasContentDescription
                    }
                .then(
                    if (interactionMode == GraphInteractionMode.TRACE) {
                        Modifier.pointerInput(spec, interactionMode, hapticsEnabled, decimalSeparator) {
                            val snapPx = 16.dp.toPx()
                            var lastSnapLabel: String? = null
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                var curX = down.position.x
                                fun updateTraceAt(pxX: Float) {
                                    val w = size.width.toDouble().coerceAtLeast(1.0)
                                    val xRangeMin = latestCenterX - latestHalfWidth
                                    val xRangeMax = latestCenterX + latestHalfWidth
                                    val candidates = latestKeyPoints + if (spec is CompiledGraphSpec.RegressionPlot) {
                                        spec.points.map { (px, py) ->
                                            GraphKeyPoint(
                                                px,
                                                py,
                                                GraphKeyPointKind.INTERSECTION,
                                                GraphEngine.formatCoord(px, py, decimalSeparator)
                                            )
                                        }
                                    } else emptyList()
                                    val snapped = GraphEngine.findMagneticSnapPoint(
                                        pointerPxX = pxX,
                                        xMin = xRangeMin,
                                        xMax = xRangeMax,
                                        canvasWidthPx = w.toFloat(),
                                        snapThresholdPx = snapPx,
                                        candidates = candidates
                                    )
                                    if (snapped != null) {
                                        selectedPoint = snapped
                                        if (snapped.label != lastSnapLabel && hapticsEnabled) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                        lastSnapLabel = snapped.label
                                    } else {
                                        lastSnapLabel = null
                                        val wx = xRangeMin + (pxX / w) * (xRangeMax - xRangeMin)
                                        val wy = GraphEngine.evalSpecY(spec, wx, angle, latestParams)
                                        if (wy.isFinite()) {
                                            selectedPoint = GraphKeyPoint(
                                                x = wx,
                                                y = wy,
                                                kind = GraphKeyPointKind.Y_INTERCEPT,
                                                label = GraphEngine.formatCoord(wx, wy, decimalSeparator)
                                            )
                                        }
                                    }
                                }
                                down.consume()
                                updateTraceAt(curX)
                                while (true) {
                                    val ev = awaitPointerEvent(PointerEventPass.Main)
                                    val ch = ev.changes.firstOrNull { it.id == down.id } ?: ev.changes.firstOrNull()
                                    if (ch == null || !ch.pressed) {
                                        ch?.consume()
                                        break
                                    }
                                    ch.consume()
                                    curX = ch.position.x.coerceIn(0f, size.width.toFloat())
                                    updateTraceAt(curX)
                                }
                            }
                        }
                    } else if (interactionMode == GraphInteractionMode.INTEGRAL) {
                        Modifier.pointerInput(spec, interactionMode) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val w = size.width.toDouble().coerceAtLeast(1.0)
                                val xMin = latestCenterX - latestHalfWidth
                                val xMax = latestCenterX + latestHalfWidth
                                fun pxToWorld(px: Float): Double = xMin + (px / w) * (xMax - xMin)
                                val startWorld = pxToWorld(down.position.x)
                                val draggingA = abs(startWorld - integralA) <= abs(startWorld - integralB)
                                if (draggingA) integralA = startWorld else integralB = startWorld
                                down.consume()
                                while (true) {
                                    val ev = awaitPointerEvent(PointerEventPass.Main)
                                    val ch = ev.changes.firstOrNull { it.id == down.id } ?: ev.changes.firstOrNull()
                                    if (ch == null || !ch.pressed) {
                                        ch?.consume()
                                        break
                                    }
                                    ch.consume()
                                    val wx = pxToWorld(ch.position.x.coerceIn(0f, size.width.toFloat()))
                                    if (draggingA) integralA = wx else integralB = wx
                                }
                            }
                        }
                    } else {
                        Modifier.pointerInput(spec, interactionMode) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val w = size.width.toDouble().coerceAtLeast(1.0)
                                val unitsPerPx = (2.0 * halfWidth) / w
                                val safeZoom = zoom.toDouble().coerceIn(0.5, 2.0)
                                val nextHalf = (halfWidth / safeZoom).coerceIn(0.05, 5000.0)
                                halfWidth = nextHalf
                                centerX -= pan.x * unitsPerPx
                                centerY += pan.y * unitsPerPx
                            }
                        }
                    }
                )
                .pointerInput(spec, keyPoints, centerX, centerY, halfWidth, interactionMode, decimalSeparator) {
                    if (interactionMode == GraphInteractionMode.TRACE) return@pointerInput
                    detectTapGestures { tapOffset ->
                        val w = size.width.toDouble().coerceAtLeast(1.0)
                        val h = size.height.toDouble().coerceAtLeast(1.0)
                        val xRangeMin = centerX - halfWidth
                        val xRangeMax = centerX + halfWidth
                        val halfHeight = halfWidth * (h / w)
                        val yRangeMin = centerY - halfHeight
                        val yRangeMax = centerY + halfHeight
                        val toPxX: (Double) -> Float = { wx -> ((wx - xRangeMin) / (xRangeMax - xRangeMin) * w).toFloat() }
                        val toPxY: (Double) -> Float = { wy -> (h - (wy - yRangeMin) / (yRangeMax - yRangeMin) * h).toFloat() }

                        val hitThreshold = 34.dp.toPx()
                        val candidatePoints = keyPoints + if (spec is CompiledGraphSpec.RegressionPlot) {
                            spec.points.map { (px, py) ->
                                GraphKeyPoint(
                                    px,
                                    py,
                                    GraphKeyPointKind.INTERSECTION,
                                    GraphEngine.formatCoord(px, py, decimalSeparator)
                                )
                            }
                        } else emptyList()
                        val nearest = candidatePoints
                            .map { pt -> pt to hypot(toPxX(pt.x) - tapOffset.x, toPxY(pt.y) - tapOffset.y) }
                            .filter { it.second <= hitThreshold }
                            .minByOrNull { it.second }
                            ?.first

                        selectedPoint = if (nearest != null) {
                            nearest
                        } else if (spec is CompiledGraphSpec.ImplicitEquation) {
                            null
                        } else {
                            val worldX = xRangeMin + (tapOffset.x / w) * (xRangeMax - xRangeMin)
                            val sampleY = GraphEngine.evalSpecY(spec, worldX, angle, latestParams)
                            if (sampleY.isFinite()) {
                                GraphKeyPoint(
                                    x = worldX,
                                    y = sampleY,
                                    kind = GraphKeyPointKind.Y_INTERCEPT,
                                    label = GraphEngine.formatCoord(worldX, sampleY, decimalSeparator)
                                )
                            } else null
                        }
                    }
                }
        ) {
            val w = size.width.toDouble()
            val h = size.height.toDouble()
            if (w <= 1.0 || h <= 1.0) return@Canvas

            val halfH = halfWidth * (h / w)
            val vXMin = centerX - halfWidth
            val vXMax = centerX + halfWidth
            val vYMin = centerY - halfH
            val vYMax = centerY + halfH
            val step = niceGridStep((vXMax - vXMin) / 6.0)
            val curParams = paramsSnapshot

            fun toScreenX(wx: Double): Float = ((wx - vXMin) / (vXMax - vXMin) * w).toFloat()
            fun toScreenY(wy: Double): Float = (h - (wy - vYMin) / (vYMax - vYMin) * h).toFloat()

            val canDrawAxisLabels = w >= 64.0 && h >= 44.0
            val maxAxisLabelY = (h - 24.0).toFloat().coerceAtLeast(4f)
            val maxAxisLabelX = (w - 36.0).toFloat().coerceAtLeast(4f)

            // Grid vertical lines
            val firstGridX = ceil(vXMin / step) * step
            var gx = firstGridX
            while (gx <= vXMax + step * 0.001) {
                val sx = toScreenX(gx)
                drawLine(gridColor, Offset(sx, 0f), Offset(sx, h.toFloat()), strokeWidth = 1.dp.toPx())
                if (canDrawAxisLabels && abs(gx) > step * 0.05) {
                    val text = GraphEngine.formatAxisNumber(gx, decimalSeparator)
                    val axisScreenY = toScreenY(0.0).coerceIn(4f, maxAxisLabelY)
                    drawText(
                        textMeasurer = textMeasurer,
                        text = text,
                        topLeft = Offset(sx + 2.dp.toPx(), axisScreenY + 2.dp.toPx()),
                        style = labelStyle
                    )
                }
                gx += step
            }

            // Grid horizontal lines
            val firstGridY = ceil(vYMin / step) * step
            var gy = firstGridY
            while (gy <= vYMax + step * 0.001) {
                val sy = toScreenY(gy)
                drawLine(gridColor, Offset(0f, sy), Offset(w.toFloat(), sy), strokeWidth = 1.dp.toPx())
                if (canDrawAxisLabels && abs(gy) > step * 0.05) {
                    val text = GraphEngine.formatAxisNumber(gy, decimalSeparator)
                    val axisScreenX = toScreenX(0.0).coerceIn(4f, maxAxisLabelX)
                    drawText(
                        textMeasurer = textMeasurer,
                        text = text,
                        topLeft = Offset(axisScreenX + 4.dp.toPx(), sy - 14.dp.toPx()),
                        style = labelStyle
                    )
                }
                gy += step
            }

            // Axes
            val xAxisY = toScreenY(0.0)
            if (xAxisY in 0f..h.toFloat()) {
                drawLine(axisColor, Offset(0f, xAxisY), Offset(w.toFloat(), xAxisY), strokeWidth = 1.5.dp.toPx())
            }
            val yAxisX = toScreenX(0.0)
            if (yAxisX in 0f..w.toFloat()) {
                drawLine(axisColor, Offset(yAxisX, 0f), Offset(yAxisX, h.toFloat()), strokeWidth = 1.5.dp.toPx())
            }

            // Curves (reusing preallocated scratchPath and curveStroke for 0 GC churn at 60-120 FPS)
            fun drawCurve(body: ExpressionNode, color: Color) {
                val samples = 240
                scratchPath.reset()
                var hasPoint = false
                var prevY = Double.NaN
                for (i in 0..samples) {
                    val wx = vXMin + (i.toDouble() / samples) * (vXMax - vXMin)
                    val wy = GraphEngine.evalFast(body, wx, angle, curParams)
                    val sy = toScreenY(wy)
                    val sx = toScreenX(wx)
                    if (!wy.isFinite() || (hasPoint && GraphEngine.shouldBreakCurve(prevY, wy, vYMin, vYMax))) {
                        hasPoint = false
                    } else {
                        if (!hasPoint) {
                            scratchPath.moveTo(sx, sy)
                            hasPoint = true
                        } else {
                            scratchPath.lineTo(sx, sy)
                        }
                    }
                    prevY = wy
                }
                drawPath(path = scratchPath, color = color, style = curveStroke)
            }

            fun paramThetaMax(): Double = angle.fullTurn() * paramTurns

            fun drawPolarCurve(polar: CompiledGraphSpec.PolarCurve) {
                val samples = 720
                scratchPath.reset()
                var hasPoint = false
                for (i in 0..samples) {
                    val th = paramThetaMax() * i / samples
                    val r = GraphEngine.evalWithParameter(polar.rExpression, th, polar.polarVariable, angle, curParams)
                    if (!r.isFinite()) {
                        hasPoint = false
                        continue
                    }
                    val thRad = angle.toRadians(th)
                    val wx = r * cos(thRad)
                    val wy = r * sin(thRad)
                    val sx = toScreenX(wx)
                    val sy = toScreenY(wy)
                    if (sx < -2 * w || sx > 3 * w || sy < -2 * h || sy > 3 * h) {
                        hasPoint = false
                    } else {
                        if (!hasPoint) {
                            scratchPath.moveTo(sx, sy)
                            hasPoint = true
                        } else {
                            scratchPath.lineTo(sx, sy)
                        }
                    }
                }
                drawPath(path = scratchPath, color = primaryColor, style = curveStroke)
            }

            fun drawParametricCurve(paramSpec: CompiledGraphSpec.ParametricCurve) {
                val samples = 600
                scratchPath.reset()
                var hasPoint = false
                for (i in 0..samples) {
                    val t = paramThetaMax() * i / samples
                    val wx = GraphEngine.evalWithParameter(paramSpec.xExpression, t, paramSpec.parameter, angle, curParams)
                    val wy = GraphEngine.evalWithParameter(paramSpec.yExpression, t, paramSpec.parameter, angle, curParams)
                    if (!wx.isFinite() || !wy.isFinite()) {
                        hasPoint = false
                        continue
                    }
                    val sx = toScreenX(wx)
                    val sy = toScreenY(wy)
                    if (sx < -2 * w || sx > 3 * w || sy < -2 * h || sy > 3 * h) {
                        hasPoint = false
                    } else {
                        if (!hasPoint) {
                            scratchPath.moveTo(sx, sy)
                            hasPoint = true
                        } else {
                            scratchPath.lineTo(sx, sy)
                        }
                    }
                }
                drawPath(path = scratchPath, color = primaryColor, style = curveStroke)
            }

            when (spec) {
                is CompiledGraphSpec.SingleFunction -> drawCurve(spec.body, primaryColor)
                is CompiledGraphSpec.EquationComparison -> {
                    drawCurve(spec.left, primaryColor)
                    drawCurve(spec.right, tertiaryColor)
                }
                is CompiledGraphSpec.ImplicitEquation -> {
                    scratchPath.reset()
                    val segs = implicitSegmentsSnapshot
                    val segCount = segs.size / 4
                    for (i in 0 until segCount) {
                        val b = i * 4
                        scratchPath.moveTo(toScreenX(segs[b].toDouble()), toScreenY(segs[b + 1].toDouble()))
                        scratchPath.lineTo(toScreenX(segs[b + 2].toDouble()), toScreenY(segs[b + 3].toDouble()))
                    }
                    drawPath(path = scratchPath, color = primaryColor, style = curveStroke)
                }
                is CompiledGraphSpec.DerivativeComparison -> {
                    drawCurve(spec.original, primaryColor)
                    drawCurve(spec.derivative, tertiaryColor)
                }
                is CompiledGraphSpec.RegressionPlot -> {
                    drawCurve(spec.curve, primaryColor)
                    spec.points.forEach { (px, py) ->
                        val sx = toScreenX(px)
                        val sy = toScreenY(py)
                        if (sx in -20f..(w + 20).toFloat() && sy in -20f..(h + 20).toFloat()) {
                            drawCircle(Color.White, radius = 6.5.dp.toPx(), center = Offset(sx, sy))
                            drawCircle(tertiaryColor, radius = 4.5.dp.toPx(), center = Offset(sx, sy))
                        }
                    }
                }
                is CompiledGraphSpec.MultiFunction -> {
                    spec.functions.forEachIndexed { index, body ->
                        drawCurve(body, multiPalette[index % multiPalette.size])
                    }
                }
                is CompiledGraphSpec.PolarCurve -> drawPolarCurve(spec)
                is CompiledGraphSpec.ParametricCurve -> drawParametricCurve(spec)
            }

            // Live Definite Integral shaded region & draggable a/b markers
            if (interactionMode == GraphInteractionMode.INTEGRAL &&
                spec !is CompiledGraphSpec.ImplicitEquation &&
                spec !is CompiledGraphSpec.PolarCurve &&
                spec !is CompiledGraphSpec.ParametricCurve
            ) {
                val lo = minOf(integralA, integralB)
                val hi = maxOf(integralA, integralB)
                if (hi - lo > 1e-6) {
                    val steps = 120
                    val zeroY = toScreenY(0.0).coerceIn(0f, h.toFloat())
                    fillPath.reset()
                    var started = false
                    for (i in 0..steps) {
                        val wx = lo + (hi - lo) * i / steps
                        val wy = GraphEngine.evalSpecY(spec, wx, angle, curParams)
                        if (!wy.isFinite()) continue
                        val sx = toScreenX(wx)
                        val sy = toScreenY(wy).coerceIn(-h.toFloat(), (2 * h).toFloat())
                        if (!started) {
                            fillPath.moveTo(sx, zeroY)
                            fillPath.lineTo(sx, sy)
                            started = true
                        } else {
                            fillPath.lineTo(sx, sy)
                        }
                    }
                    if (started) {
                        fillPath.lineTo(toScreenX(hi), zeroY)
                        fillPath.close()
                        drawPath(fillPath, color = primaryColor.copy(alpha = 0.24f))
                    }
                }
                listOf(integralA to "a", integralB to "b").forEach { (boundX, tag) ->
                    val bx = toScreenX(boundX)
                    if (bx in -8f..(w + 8).toFloat()) {
                        drawLine(
                            color = tertiaryColor,
                            start = Offset(bx, 0f),
                            end = Offset(bx, h.toFloat()),
                            strokeWidth = 2.dp.toPx(),
                            pathEffect = TRACE_DASH_EFFECT
                        )
                        val handleY = toScreenY(0.0).coerceIn(22f, (h - 22.0).toFloat().coerceAtLeast(22f))
                        drawCircle(Color.White, radius = 8.dp.toPx(), center = Offset(bx, handleY))
                        drawCircle(tertiaryColor, radius = 6.dp.toPx(), center = Offset(bx, handleY))
                        if (w >= 80.0 && h >= 44.0) {
                            drawText(
                                textMeasurer = textMeasurer,
                                text = tag,
                                topLeft = Offset((bx + 8.dp.toPx()).coerceIn(4f, (w - 22.0).toFloat().coerceAtLeast(4f)), (handleY - 18.dp.toPx()).coerceAtLeast(4f)),
                                style = calloutStyle
                            )
                        }
                    }
                }
            }

            // Key points markers
            keyPoints.forEach { pt ->
                val sx = toScreenX(pt.x)
                val sy = toScreenY(pt.y)
                if (sx in -20f..(w + 20).toFloat() && sy in -20f..(h + 20).toFloat()) {
                    val dotColor = when (pt.kind) {
                        GraphKeyPointKind.ROOT -> primaryColor
                        GraphKeyPointKind.Y_INTERCEPT -> secondaryColor
                        GraphKeyPointKind.INTERSECTION -> tertiaryColor
                        GraphKeyPointKind.MIN, GraphKeyPointKind.MAX -> secondaryColor
                    }
                    drawCircle(Color.White, radius = 6.dp.toPx(), center = Offset(sx, sy))
                    drawCircle(dotColor, radius = 4.2.dp.toPx(), center = Offset(sx, sy))
                }
            }

            // Highlight selected point + trace crosshair + optional live tangent line + inline callout label
            selectedPoint?.let { pt ->
                val sx = toScreenX(pt.x)
                val sy = toScreenY(pt.y)
                if (interactionMode == GraphInteractionMode.TRACE && sx in 0f..w.toFloat()) {
                    drawLine(
                        color = primaryColor.copy(alpha = 0.45f),
                        start = Offset(sx, 0f),
                        end = Offset(sx, h.toFloat()),
                        strokeWidth = 1.2.dp.toPx(),
                        pathEffect = TRACE_DASH_EFFECT
                    )
                    if (showTangent && spec !is CompiledGraphSpec.ImplicitEquation && spec !is CompiledGraphSpec.PolarCurve && spec !is CompiledGraphSpec.ParametricCurve) {
                        val eps = (halfWidth * 1e-4).coerceIn(1e-6, 1e-3)
                        val yPlus = GraphEngine.evalSpecY(spec, pt.x + eps, angle, curParams)
                        val yMinus = GraphEngine.evalSpecY(spec, pt.x - eps, angle, curParams)
                        if (yPlus.isFinite() && yMinus.isFinite()) {
                            val slope = (yPlus - yMinus) / (2.0 * eps)
                            if (slope.isFinite()) {
                                val yAtLeft = pt.y + slope * (vXMin - pt.x)
                                val yAtRight = pt.y + slope * (vXMax - pt.x)
                                drawLine(
                                    color = tertiaryColor,
                                    start = Offset(toScreenX(vXMin), toScreenY(yAtLeft)),
                                    end = Offset(toScreenX(vXMax), toScreenY(yAtRight)),
                                    strokeWidth = 2.dp.toPx(),
                                    cap = StrokeCap.Round
                                )
                            }
                        }
                    }
                }
                if (sx in 0f..w.toFloat() && sy in 0f..h.toFloat()) {
                    drawCircle(primaryColor.copy(alpha = 0.25f), radius = 12.dp.toPx(), center = Offset(sx, sy))
                    drawCircle(primaryColor, radius = 5.dp.toPx(), center = Offset(sx, sy))
                    if (w >= 110.0 && h >= 44.0) {
                        val maxLabelX = (w - 90.0).toFloat().coerceAtLeast(8f)
                        val maxLabelY = (h - 24.0).toFloat().coerceAtLeast(6f)
                        val lx = (sx + 8.dp.toPx()).coerceIn(8f, maxLabelX)
                        val ly = (sy - 22.dp.toPx()).coerceIn(6f, maxLabelY)
                        drawText(
                            textMeasurer = textMeasurer,
                            text = pt.label,
                            topLeft = Offset(lx, ly),
                            style = calloutStyle
                        )
                    }
                }
            }
        }
    }

    // Live Tangent toggle pill (in TRACE mode)
    if (interactionMode == GraphInteractionMode.TRACE &&
        spec != null &&
        spec !is CompiledGraphSpec.ImplicitEquation &&
        spec !is CompiledGraphSpec.PolarCurve &&
        spec !is CompiledGraphSpec.ParametricCurve
    ) {
        Surface(
            onClick = { showTangent = !showTangent },
            modifier = Modifier.align(Alignment.TopStart).padding(10.dp),
            shape = RoundedCornerShape(999.dp),
            color = if (showTangent) tertiaryColor else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.88f),
            contentColor = if (showTangent) MaterialTheme.colorScheme.onTertiary else MaterialTheme.colorScheme.onSurfaceVariant
        ) {
            Text(
                text = if (showTangent) stringResource(R.string.graph_tangent_on) else stringResource(R.string.graph_tangent_off),
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }

    // Live Integral value pill (in INTEGRAL mode)
    if (interactionMode == GraphInteractionMode.INTEGRAL &&
        spec != null &&
        spec !is CompiledGraphSpec.ImplicitEquation &&
        spec !is CompiledGraphSpec.PolarCurve &&
        spec !is CompiledGraphSpec.ParametricCurve
    ) {
        val integralVal = remember(spec, integralA, integralB, angle, paramsSnapshot) {
            val n = 200
            val hStep = (integralB - integralA) / n
            var sum = 0.0
            var ok = true
            for (i in 0..n) {
                val wx = integralA + i * hStep
                val wy = GraphEngine.evalSpecY(spec, wx, angle, paramsSnapshot)
                if (!wy.isFinite()) {
                    ok = false
                    break
                }
                val weight = when {
                    i == 0 || i == n -> 1.0
                    i % 2 == 1 -> 4.0
                    else -> 2.0
                }
                sum += weight * wy
            }
            if (ok) sum * hStep / 3.0 else Double.NaN
        }
        val aTxt = NumericExpressionEngine.formatApproximation(integralA, 2).replace('.', decimalSeparator).replace('-', '−')
        val bTxt = NumericExpressionEngine.formatApproximation(integralB, 2).replace('.', decimalSeparator).replace('-', '−')
        val valTxt = if (integralVal.isFinite()) {
            NumericExpressionEngine.formatApproximation(integralVal, 4).replace('.', decimalSeparator).replace('-', '−')
        } else stringResource(R.string.graph_undefined)
        Surface(
            modifier = Modifier.align(Alignment.TopEnd).padding(10.dp),
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.primaryContainer
        ) {
            Text(
                text = "∫[$aTxt; $bTxt] ≈ $valTxt",
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                fontWeight = FontWeight.Bold
            )
        }
    }

    // Selected coordinate + slope pill overlay
    selectedPoint?.let { pt ->
        if (interactionMode != GraphInteractionMode.INTEGRAL) {
            val slopeSuffix = if (interactionMode == GraphInteractionMode.TRACE && showTangent && spec != null) {
                val eps = (halfWidth * 1e-4).coerceIn(1e-6, 1e-3)
                val yP = GraphEngine.evalSpecY(spec, pt.x + eps, angle, paramsSnapshot)
                val yM = GraphEngine.evalSpecY(spec, pt.x - eps, angle, paramsSnapshot)
                val s = (yP - yM) / (2.0 * eps)
                if (s.isFinite()) {
                    " · f' ≈ ${NumericExpressionEngine.formatApproximation(s, 3).replace('.', decimalSeparator).replace('-', '−')}"
                } else ""
            } else ""
            Surface(
                modifier = Modifier.align(Alignment.TopEnd).padding(10.dp),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                val prefix = when (pt.kind) {
                    GraphKeyPointKind.ROOT -> stringResource(R.string.graph_point_root)
                    GraphKeyPointKind.INTERSECTION -> stringResource(R.string.graph_point_intersection)
                    GraphKeyPointKind.MIN -> stringResource(R.string.graph_point_min)
                    GraphKeyPointKind.MAX -> stringResource(R.string.graph_point_max)
                    GraphKeyPointKind.Y_INTERCEPT -> stringResource(R.string.graph_point_point)
                }
                Text(
                    text = "$prefix: ${pt.label}$slopeSuffix",
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
}

internal fun niceGridStep(rawStep: Double): Double {
    if (rawStep <= 0.0 || !rawStep.isFinite()) return 1.0
    val exp = floor(log10(rawStep))
    val base = 10.0.pow(exp)
    val frac = rawStep / base
    return when {
        frac < 1.5 -> 1.0 * base
        frac < 3.5 -> 2.0 * base
        frac < 7.5 -> 5.0 * base
        else -> 10.0 * base
    }
}