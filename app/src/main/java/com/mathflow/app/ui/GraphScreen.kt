package com.mathflow.app.ui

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mathflow.app.R
import com.mathflow.app.ui.components.LiquidSegmentedSlider
import com.mathflow.app.ui.components.LocalHapticsEnabled
import com.mathflow.app.ui.theme.liquidGlassBorderBrush
import com.mathflow.app.ui.theme.liquidGlassSurfaceColor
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
import kotlin.math.max
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.pow

private enum class GraphInteractionMode(val label: String) {
    PAN("Панорама"),
    TRACE("Точка"),
    TABLE("Таблица")
}

@Composable
fun GraphScreen(
    expression: String,
    angleMode: String,
    onClose: () -> Unit,
    regressionPlot: RegressionResult? = null
) {
    val angle = if (angleMode == "RAD") AngleMode.RAD else AngleMode.DEG
    val spec = remember(expression, regressionPlot) {
        if (regressionPlot != null) {
            runCatching {
                val parsed = ExpressionParser(regressionPlot.expressionForGraph).parse()
                val r2 = MathDisplayFormatter.format(NumericExpressionEngine.formatApproximation(regressionPlot.rSquared, 4))
                CompiledGraphSpec.RegressionPlot(
                    source = regressionPlot.expressionForGraph,
                    curve = parsed,
                    points = regressionPlot.points,
                    equationLabel = regressionPlot.equationText,
                    rSquaredText = "R² = $r2"
                )
            }.getOrNull()
        } else {
            GraphEngine.compile(expression)
        }
    }

    val initialViewport = remember(regressionPlot) {
        if (regressionPlot != null && regressionPlot.points.isNotEmpty()) {
            val minX = regressionPlot.points.minOf { it.first }
            val maxX = regressionPlot.points.maxOf { it.first }
            val minY = regressionPlot.points.minOf { it.second }
            val maxY = regressionPlot.points.maxOf { it.second }
            val cx = 0.5 * (minX + maxX)
            val cy = 0.5 * (minY + maxY)
            val span = max(maxX - minX, maxY - minY).coerceAtLeast(2.0)
            Triple(cx, cy, (span * 0.72).coerceAtLeast(2.0))
        } else {
            Triple(0.0, 0.0, 6.0)
        }
    }
    var centerX by remember(expression, regressionPlot) { mutableDoubleStateOf(initialViewport.first) }
    var centerY by remember(expression, regressionPlot) { mutableDoubleStateOf(initialViewport.second) }
    var halfWidth by remember(expression, regressionPlot) { mutableDoubleStateOf(initialViewport.third) }
    var selectedPoint by remember(expression, regressionPlot) { mutableStateOf<GraphKeyPoint?>(null) }
    var interactionMode by rememberSaveable { mutableStateOf(GraphInteractionMode.PAN) }
    var tableStep by remember { mutableDoubleStateOf(1.0) }
    val haptic = LocalHapticFeedback.current
    val hapticsEnabled = LocalHapticsEnabled.current

    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
    val axisColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val surfaceColor = MaterialTheme.colorScheme.background
    val textMeasurer = rememberTextMeasurer()
    val implicitScratch = remember { ImplicitGridScratch(96) }
    val implicitPath = remember { Path() }

    val xMin = centerX - halfWidth
    val xMax = centerX + halfWidth
    val aspectApprox = 1.15
    val yMinApprox = centerY - halfWidth * aspectApprox
    val yMaxApprox = centerY + halfWidth * aspectApprox

    val keyPoints = remember(spec, xMin, xMax, yMinApprox, yMaxApprox, angle) {
        if (spec == null) emptyList()
        else GraphEngine.findKeyPoints(spec, xMin, xMax, yMinApprox, yMaxApprox, angle)
    }

    val titleText = remember(spec, expression) {
        when (spec) {
            is CompiledGraphSpec.EquationComparison, is CompiledGraphSpec.ImplicitEquation ->
                MathDisplayFormatter.format(expression).replace(Regex("\\s*=\\s*"), " = ")
            is CompiledGraphSpec.DerivativeComparison -> "f(x) и f'(x)"
            is CompiledGraphSpec.RegressionPlot -> MathDisplayFormatter.format(spec.equationLabel)
            else -> "y = ${MathDisplayFormatter.format(expression)}"
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = surfaceColor) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClose, modifier = Modifier.size(44.dp)) {
                    Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Назад")
                }
                Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
                    Text(
                        text = titleText,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = when (interactionMode) {
                            GraphInteractionMode.PAN -> "Панорама · зум 2 пальцами"
                            GraphInteractionMode.TRACE -> "Водите пальцем по кривой"
                            GraphInteractionMode.TABLE -> "Нажмите строку таблицы для фокуса"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = labelColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                TextButton(
                    onClick = {
                        centerX = initialViewport.first
                        centerY = initialViewport.second
                        halfWidth = initialViewport.third
                        selectedPoint = null
                    }
                ) {
                    Text("Сброс вида")
                }
            }

            LiquidSegmentedSlider(
                options = GraphInteractionMode.entries,
                selected = interactionMode,
                label = { it.label },
                onSelect = { mode ->
                    interactionMode = mode
                    if (mode == GraphInteractionMode.TRACE && selectedPoint == null && spec != null) {
                        val yCenter = GraphEngine.evalSpecY(spec, centerX, angle)
                        if (yCenter.isFinite()) {
                            selectedPoint = GraphKeyPoint(centerX, yCenter, GraphKeyPointKind.Y_INTERCEPT, GraphEngine.formatCoord(centerX, yCenter))
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                height = 32.dp,
                cornerRadius = 14.dp,
                fontSize = 11.5.sp
            )

            // Legend for dual curves, implicit equations, or regression scatter plot
            if (spec is CompiledGraphSpec.EquationComparison ||
                spec is CompiledGraphSpec.ImplicitEquation ||
                spec is CompiledGraphSpec.DerivativeComparison ||
                spec is CompiledGraphSpec.RegressionPlot
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    when (spec) {
                        is CompiledGraphSpec.RegressionPlot -> {
                            LegendDot("Модель", primaryColor)
                            LegendDot("Точки (${spec.points.size})", tertiaryColor)
                            Text(
                                text = spec.rSquaredText,
                                style = MaterialTheme.typography.labelMedium,
                                color = labelColor,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        is CompiledGraphSpec.DerivativeComparison -> {
                            LegendDot("f(x)", primaryColor)
                            LegendDot("f'(x)", tertiaryColor)
                        }
                        is CompiledGraphSpec.ImplicitEquation -> {
                            LegendDot(titleText, primaryColor)
                        }
                        else -> {
                            LegendDot("f(x)", primaryColor)
                            LegendDot("g(x)", tertiaryColor)
                        }
                    }
                }
            }

            // Interactive Canvas
            Box(
                modifier = Modifier
                    .weight(if (interactionMode == GraphInteractionMode.TABLE) 0.56f else 1f)
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.surface)
            ) {
                if (spec == null) {
                    Text(
                        "Не удалось построить график",
                        modifier = Modifier.align(Alignment.Center),
                        color = MaterialTheme.colorScheme.error
                    )
                } else {
                    val latestKeyPoints by rememberUpdatedState(keyPoints)
                    val latestCenterX by rememberUpdatedState(centerX)
                    val latestHalfWidth by rememberUpdatedState(halfWidth)
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .then(
                                if (interactionMode == GraphInteractionMode.TRACE) {
                                    Modifier.pointerInput(spec, interactionMode, hapticsEnabled) {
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
                                                        GraphKeyPoint(px, py, GraphKeyPointKind.INTERSECTION, GraphEngine.formatCoord(px, py))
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
                                                    val wy = GraphEngine.evalSpecY(spec, wx, angle)
                                                    if (wy.isFinite()) {
                                                        selectedPoint = GraphKeyPoint(
                                                            x = wx,
                                                            y = wy,
                                                            kind = GraphKeyPointKind.Y_INTERCEPT,
                                                            label = GraphEngine.formatCoord(wx, wy)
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
                            .pointerInput(spec, keyPoints, centerX, centerY, halfWidth, interactionMode) {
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
                                            GraphKeyPoint(px, py, GraphKeyPointKind.INTERSECTION, GraphEngine.formatCoord(px, py))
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
                                        val sampleY = GraphEngine.evalSpecY(spec, worldX, angle)
                                        if (sampleY.isFinite()) {
                                            GraphKeyPoint(
                                                x = worldX,
                                                y = sampleY,
                                                kind = GraphKeyPointKind.Y_INTERCEPT,
                                                label = GraphEngine.formatCoord(worldX, sampleY)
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

                        fun toScreenX(wx: Double): Float = ((wx - vXMin) / (vXMax - vXMin) * w).toFloat()
                        fun toScreenY(wy: Double): Float = (h - (wy - vYMin) / (vYMax - vYMin) * h).toFloat()

                        // Grid vertical lines
                        val labelStyle = TextStyle(color = labelColor, fontSize = 10.sp)
                        val firstGridX = ceil(vXMin / step) * step
                        var gx = firstGridX
                        while (gx <= vXMax + step * 0.001) {
                            val sx = toScreenX(gx)
                            drawLine(gridColor, Offset(sx, 0f), Offset(sx, h.toFloat()), strokeWidth = 1.dp.toPx())
                            if (abs(gx) > step * 0.05) {
                                val text = GraphEngine.formatAxisNumber(gx)
                                val axisScreenY = toScreenY(0.0).coerceIn(4f, (h - 24.0).toFloat())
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
                            if (abs(gy) > step * 0.05) {
                                val text = GraphEngine.formatAxisNumber(gy)
                                val axisScreenX = toScreenX(0.0).coerceIn(4f, (w - 36.0).toFloat())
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

                        // Curves
                        fun drawCurve(body: ExpressionNode, color: Color) {
                            val samples = 240
                            val path = Path()
                            var hasPoint = false
                            var prevY = Double.NaN
                            for (i in 0..samples) {
                                val wx = vXMin + (i.toDouble() / samples) * (vXMax - vXMin)
                                val wy = GraphEngine.evalFast(body, wx, angle)
                                val sy = toScreenY(wy)
                                val sx = toScreenX(wx)
                                if (!wy.isFinite() || (hasPoint && GraphEngine.shouldBreakCurve(prevY, wy, vYMin, vYMax))) {
                                    hasPoint = false
                                } else {
                                    if (!hasPoint) {
                                        path.moveTo(sx, sy)
                                        hasPoint = true
                                    } else {
                                        path.lineTo(sx, sy)
                                    }
                                }
                                prevY = wy
                            }
                            drawPath(
                                path = path,
                                color = color,
                                style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                            )
                        }

                        when (spec) {
                            is CompiledGraphSpec.SingleFunction -> drawCurve(spec.body, primaryColor)
                            is CompiledGraphSpec.EquationComparison -> {
                                drawCurve(spec.left, primaryColor)
                                drawCurve(spec.right, tertiaryColor)
                            }
                            is CompiledGraphSpec.ImplicitEquation -> {
                                val segCount = GraphEngine.computeImplicitSegments(
                                    left = spec.left,
                                    right = spec.right,
                                    xMin = vXMin,
                                    xMax = vXMax,
                                    yMin = vYMin,
                                    yMax = vYMax,
                                    angleMode = angle,
                                    scratch = implicitScratch
                                )
                                implicitPath.reset()
                                val segs = implicitScratch.segments
                                for (i in 0 until segCount) {
                                    val b = i * 4
                                    implicitPath.moveTo(toScreenX(segs[b]), toScreenY(segs[b + 1]))
                                    implicitPath.lineTo(toScreenX(segs[b + 2]), toScreenY(segs[b + 3]))
                                }
                                drawPath(
                                    path = implicitPath,
                                    color = primaryColor,
                                    style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                                )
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

                        // Highlight selected point + trace crosshair + inline callout label
                        selectedPoint?.let { pt ->
                            val sx = toScreenX(pt.x)
                            val sy = toScreenY(pt.y)
                            if (interactionMode == GraphInteractionMode.TRACE && sx in 0f..w.toFloat()) {
                                drawLine(
                                    color = primaryColor.copy(alpha = 0.45f),
                                    start = Offset(sx, 0f),
                                    end = Offset(sx, h.toFloat()),
                                    strokeWidth = 1.2.dp.toPx(),
                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
                                )
                            }
                            if (sx in 0f..w.toFloat() && sy in 0f..h.toFloat()) {
                                drawCircle(primaryColor.copy(alpha = 0.25f), radius = 12.dp.toPx(), center = Offset(sx, sy))
                                drawCircle(primaryColor, radius = 5.dp.toPx(), center = Offset(sx, sy))
                                val lx = (sx + 8.dp.toPx()).coerceIn(8f, (w - 90.0).toFloat())
                                val ly = (sy - 22.dp.toPx()).coerceIn(6f, (h - 24.0).toFloat())
                                drawText(
                                    textMeasurer = textMeasurer,
                                    text = pt.label,
                                    topLeft = Offset(lx, ly),
                                    style = TextStyle(color = primaryColor, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                )
                            }
                        }
                    }
                }

                // Selected coordinate pill overlay
                selectedPoint?.let { pt ->
                    Surface(
                        modifier = Modifier.align(Alignment.TopEnd).padding(10.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        val prefix = when (pt.kind) {
                            GraphKeyPointKind.ROOT -> "Корень: "
                            GraphKeyPointKind.INTERSECTION -> "Пересечение: "
                            GraphKeyPointKind.MIN -> "Мин.: "
                            GraphKeyPointKind.MAX -> "Макс.: "
                            GraphKeyPointKind.Y_INTERCEPT -> "Точка: "
                        }
                        Text(
                            text = "$prefix${pt.label}",
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            if (interactionMode == GraphInteractionMode.TABLE && spec != null) {
                val isDark = surfaceColor.red < 0.5f && surfaceColor.green < 0.5f
                val isAmoled = surfaceColor == Color.Black
                val tableColorScheme = MaterialTheme.colorScheme
                val tableSurface = remember(tableColorScheme, isDark, isAmoled) {
                    liquidGlassSurfaceColor(tableColorScheme, isDark, isAmoled, alpha = if (isDark) 0.78f else 0.92f)
                }
                val tableBorder = remember(isDark) { liquidGlassBorderBrush(isDark) }
                val stepOptions = remember { listOf(0.5, 1.0, 2.0) }
                val rows = remember(spec, centerX, tableStep, angle) {
                    GraphEngine.buildValueTable(spec, centerX, tableStep, halfCount = 12, angleMode = angle)
                }
                Surface(
                    modifier = Modifier
                        .weight(0.44f)
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(20.dp),
                    color = tableSurface,
                    border = BorderStroke(1.dp, tableBorder)
                ) {
                    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Таблица значений",
                                style = MaterialTheme.typography.titleSmall.copy(fontSize = 13.sp),
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            LiquidSegmentedSlider(
                                options = stepOptions,
                                selected = tableStep,
                                label = { s ->
                                    when (s) {
                                        0.5 -> "0,5"
                                        2.0 -> "2"
                                        else -> "1"
                                    }
                                },
                                onSelect = { tableStep = it },
                                modifier = Modifier.width(136.dp),
                                height = 26.dp,
                                cornerRadius = 11.dp,
                                fontSize = 11.sp
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 3.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("x", style = MaterialTheme.typography.labelSmall, color = labelColor, fontWeight = FontWeight.SemiBold)
                            Text("f(x)", style = MaterialTheme.typography.labelSmall, color = labelColor, fontWeight = FontWeight.SemiBold)
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                        LazyColumn(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            contentPadding = PaddingValues(vertical = 2.dp)
                        ) {
                            itemsIndexed(rows) { _, (rx, ry) ->
                                val xStr = GraphEngine.formatAxisNumber(rx)
                                val yStr = if (ry.isFinite()) GraphEngine.formatAxisNumber(ry) else "—"
                                val isRowSelected = selectedPoint != null && abs(selectedPoint!!.x - rx) < 1e-6
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(
                                            if (isRowSelected) primaryColor.copy(alpha = 0.14f) else Color.Transparent
                                        )
                                        .clickable(enabled = ry.isFinite()) {
                                            selectedPoint = GraphKeyPoint(rx, ry, GraphKeyPointKind.Y_INTERCEPT, GraphEngine.formatCoord(rx, ry))
                                            centerX = rx
                                            centerY = ry
                                        }
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = xStr,
                                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontWeight = if (isRowSelected) FontWeight.SemiBold else FontWeight.Normal
                                    )
                                    Text(
                                        text = yStr,
                                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                        color = if (ry.isFinite()) primaryColor else labelColor,
                                        fontWeight = if (ry.isFinite()) FontWeight.SemiBold else FontWeight.Normal
                                    )
                                }
                            }
                        }
                    }
                }
            } else if (keyPoints.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    keyPoints.forEach { pt ->
                        val isSelected = selectedPoint?.label == pt.label
                        val tag = when (pt.kind) {
                            GraphKeyPointKind.ROOT -> "x₀"
                            GraphKeyPointKind.Y_INTERCEPT -> "OY"
                            GraphKeyPointKind.INTERSECTION -> "∩"
                            GraphKeyPointKind.MIN -> "min"
                            GraphKeyPointKind.MAX -> "max"
                        }
                        Surface(
                            onClick = {
                                selectedPoint = pt
                                centerX = pt.x
                                centerY = pt.y
                            },
                            shape = RoundedCornerShape(999.dp),
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                        ) {
                            Text(
                                text = "$tag ${pt.label}",
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LegendDot(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Canvas(modifier = Modifier.size(8.dp)) { drawCircle(color = color) }
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun niceGridStep(rawStep: Double): Double {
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
