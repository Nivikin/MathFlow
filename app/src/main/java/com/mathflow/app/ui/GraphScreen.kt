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
import com.mathflow.app.engine.EngineStrings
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

internal val TRACE_DASH_EFFECT = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)

internal enum class GraphInteractionMode(private val labelRu: String, private val labelEn: String) {
    PAN("Обзор", "Pan"),
    TRACE("Точка", "Trace"),
    INTEGRAL("∫ₐᵇ", "∫ₐᵇ"),
    TABLE("Таблица", "Table");

    val label: String get() = EngineStrings.t(labelRu, labelEn)
}

private data class GraphCurveEntry(
    val id: Int,
    val expression: String,
    val visible: Boolean = true
)

private data class GraphPreset(
    private val labelRu: String,
    private val labelEn: String,
    val expression: String
) {
    val label: String get() = EngineStrings.t(labelRu, labelEn)
}

private val GRAPH_PRESETS = listOf(
    GraphPreset("a·sin(b·x)+c", "a·sin(b·x)+c", "a*sin(b*x)+c"),
    GraphPreset("x²−4; x+2", "x²−4; x+2", "x^2 - 4; x + 2"),
    GraphPreset("r = a + cos(θ)", "r = a + cos(θ)", "r = a + cos(θ)"),
    GraphPreset("Параметр.", "Parametric", "x = a*cos(t); y = b*sin(t)"),
    GraphPreset("x² + y² = a²", "x² + y² = a²", "x^2 + y^2 = a^2")
)

private fun splitInitialCurves(source: String): List<GraphCurveEntry> {
    val trimmed = source.trim()
    if (trimmed.isEmpty()) return listOf(GraphCurveEntry(0, "a*sin(b*x) + c", true))
    val hasEquals = '=' in trimmed
    if (!hasEquals && ';' in trimmed) {
        val parts = trimmed.split(';').map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.size >= 2) {
            return parts.mapIndexed { idx, p -> GraphCurveEntry(idx, p, true) }
        }
    }
    return listOf(GraphCurveEntry(0, trimmed, true))
}

@Composable
fun GraphScreen(
    expression: String,
    angleMode: String,
    onClose: () -> Unit,
    regressionPlot: RegressionResult? = null,
    decimalSeparator: Char = ','
) {
    val angle = AngleMode.fromCode(angleMode)
    val reduceMotion = LocalReduceMotion.current

    var curveEntries by remember(expression, regressionPlot) {
        mutableStateOf(splitInitialCurves(expression))
    }
    var nextCurveId by remember(expression, regressionPlot) {
        mutableIntStateOf(curveEntries.size + 1)
    }
    var editorExpanded by remember(expression, regressionPlot) {
        mutableStateOf(regressionPlot == null && expression.isBlank())
    }

    val activeExpression = remember(curveEntries, regressionPlot, expression) {
        if (regressionPlot != null) {
            expression
        } else {
            val visibleExprs = curveEntries.filter { it.visible && it.expression.isNotBlank() }.map { it.expression.trim() }
            when {
                visibleExprs.isEmpty() -> ""
                visibleExprs.size == 1 -> visibleExprs.first()
                visibleExprs.any { '=' in it } -> visibleExprs.first()
                else -> visibleExprs.joinToString("; ")
            }
        }
    }

    val spec = remember(activeExpression, regressionPlot, decimalSeparator) {
        if (regressionPlot != null) {
            runCatching {
                val parsed = ExpressionParser(regressionPlot.expressionForGraph).parse()
                val r2 = MathDisplayFormatter.format(
                    NumericExpressionEngine.formatApproximation(regressionPlot.rSquared, 4)
                        .replace('.', decimalSeparator)
                )
                CompiledGraphSpec.RegressionPlot(
                    source = regressionPlot.expressionForGraph,
                    curve = parsed,
                    points = regressionPlot.points,
                    equationLabel = regressionPlot.equationText,
                    rSquaredText = "R² = $r2"
                )
            }.getOrNull()
        } else {
            GraphEngine.compile(activeExpression)
        }
    }

    // Desmos-style interactive parameter sliders (e.g. a, b, c, k)
    val sliderParams = remember(spec) {
        if (spec == null) emptyList() else GraphEngine.extractSliderParameters(spec)
    }
    val showTangentState = remember { mutableStateOf(false) }
    var showTangent by showTangentState
    val integralAState = remember { mutableDoubleStateOf(-1.0) }
    var integralA by integralAState
    val integralBState = remember { mutableDoubleStateOf(2.0) }
    var integralB by integralBState
    var paramTurns by remember { mutableIntStateOf(1) }
    val fillPath = remember { Path() }
    val paramValues = remember { mutableStateMapOf<String, Double>() }
    val animatingParams = remember { mutableStateMapOf<String, Boolean>() }
    val paramDirections = remember { mutableStateMapOf<String, Double>() }

    LaunchedEffect(sliderParams) {
        sliderParams.forEach { name ->
            if (name !in paramValues) {
                paramValues[name] = if (name == "c" || name == "d") 0.0 else 1.0
            }
        }
        val activeSet = sliderParams.toSet()
        animatingParams.keys.toList().forEach { k ->
            if (k !in activeSet) animatingParams.remove(k)
        }
    }

    val anyAnimating = sliderParams.any { animatingParams[it] == true }
    LaunchedEffect(anyAnimating, sliderParams, reduceMotion) {
        if (!anyAnimating) return@LaunchedEffect
        var lastFrameNanos = 0L
        while (true) {
            if (reduceMotion) {
                delay(180L)
                sliderParams.forEach { p ->
                    if (animatingParams[p] == true) {
                        val dir = paramDirections[p] ?: 1.0
                        val next = (paramValues[p] ?: 1.0) + dir * 0.25
                        when {
                            next >= 5.0 -> {
                                paramValues[p] = 5.0
                                paramDirections[p] = -1.0
                            }
                            next <= -5.0 -> {
                                paramValues[p] = -5.0
                                paramDirections[p] = 1.0
                            }
                            else -> paramValues[p] = (next * 20.0).roundToInt() / 20.0
                        }
                    }
                }
            } else {
                withFrameNanos { frameNanos ->
                    if (lastFrameNanos != 0L) {
                        val dtSec = ((frameNanos - lastFrameNanos) / 1_000_000_000.0).coerceIn(0.0, 0.05)
                        sliderParams.forEach { p ->
                            if (animatingParams[p] == true) {
                                val dir = paramDirections[p] ?: 1.0
                                val next = (paramValues[p] ?: 1.0) + dir * dtSec * 1.8
                                when {
                                    next >= 5.0 -> {
                                        paramValues[p] = 5.0
                                        paramDirections[p] = -1.0
                                    }
                                    next <= -5.0 -> {
                                        paramValues[p] = -5.0
                                        paramDirections[p] = 1.0
                                    }
                                    else -> paramValues[p] = next
                                }
                            }
                        }
                    }
                    lastFrameNanos = frameNanos
                }
            }
        }
    }

    val paramsSnapshot: Map<String, Double> = if (sliderParams.isEmpty()) {
        emptyMap()
    } else {
        sliderParams.associateWith { paramValues[it] ?: 1.0 }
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
    val centerXState = remember(expression, regressionPlot) { mutableDoubleStateOf(initialViewport.first) }
    var centerX by centerXState
    val centerYState = remember(expression, regressionPlot) { mutableDoubleStateOf(initialViewport.second) }
    var centerY by centerYState
    val halfWidthState = remember(expression, regressionPlot) { mutableDoubleStateOf(initialViewport.third) }
    var halfWidth by halfWidthState
    val selectedPointState = remember(expression, regressionPlot) { mutableStateOf<GraphKeyPoint?>(null) }
    var selectedPoint by selectedPointState
    var interactionMode by rememberSaveable { mutableStateOf(GraphInteractionMode.PAN) }
    var tableStep by remember { mutableDoubleStateOf(1.0) }
    val haptic = LocalHapticFeedback.current
    val hapticsEnabled = LocalHapticsEnabled.current

    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary
    val errorColor = MaterialTheme.colorScheme.error
    val multiPalette = remember(primaryColor, tertiaryColor, secondaryColor, errorColor) {
        listOf(
            primaryColor,
            tertiaryColor,
            secondaryColor,
            errorColor,
            Color(0xFF009688),
            Color(0xFFE67E22)
        )
    }
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
    val axisColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val surfaceColor = MaterialTheme.colorScheme.background
    val textMeasurer = rememberTextMeasurer()
    val implicitScratch = remember { ImplicitGridScratch(96) }
    val scratchPath = remember { Path() }

    val xMin = centerX - halfWidth
    val xMax = centerX + halfWidth
    val aspectApprox = 1.15
    val yMinApprox = centerY - halfWidth * aspectApprox
    val yMaxApprox = centerY + halfWidth * aspectApprox

    // Offload root/extremum/intersection bisection off Main Thread (debounced during active pan/zoom)
    val keyPoints by produceState<List<GraphKeyPoint>>(
        initialValue = emptyList(),
        spec, xMin, xMax, yMinApprox, yMaxApprox, angle, if (anyAnimating) null else paramsSnapshot, decimalSeparator
    ) {
        if (spec == null || anyAnimating) {
            value = emptyList()
        } else {
            delay(60L)
            value = withContext(Dispatchers.Default) {
                GraphEngine.findKeyPoints(spec, xMin, xMax, yMinApprox, yMaxApprox, angle, paramsSnapshot, decimalSeparator)
            }
        }
    }

    // Offload 97x97 implicit Marching Squares evaluation off Canvas.onDraw into an immutable FloatArray snapshot
    val implicitSegmentsSnapshot by produceState<FloatArray>(
        initialValue = FloatArray(0),
        spec, xMin, xMax, yMinApprox, yMaxApprox, angle, paramsSnapshot
    ) {
        val imp = spec as? CompiledGraphSpec.ImplicitEquation
        if (imp == null) {
            value = FloatArray(0)
        } else {
            val padY = (yMaxApprox - yMinApprox) * 0.25
            value = withContext(Dispatchers.Default) {
                val segCount = GraphEngine.computeImplicitSegments(
                    left = imp.left,
                    right = imp.right,
                    xMin = xMin,
                    xMax = xMax,
                    yMin = yMinApprox - padY,
                    yMax = yMaxApprox + padY,
                    angleMode = angle,
                    scratch = implicitScratch,
                    params = paramsSnapshot
                )
                FloatArray(segCount * 4) { idx -> implicitScratch.segments[idx].toFloat() }
            }
        }
    }

    val titleText = when (spec) {
        is CompiledGraphSpec.EquationComparison, is CompiledGraphSpec.ImplicitEquation ->
            remember(activeExpression) { MathDisplayFormatter.format(activeExpression).replace(Regex("\\s*=\\s*"), " = ") }
        is CompiledGraphSpec.DerivativeComparison -> stringResource(R.string.graph_title_derivative)
        is CompiledGraphSpec.RegressionPlot -> remember(spec) { MathDisplayFormatter.format(spec.equationLabel) }
        is CompiledGraphSpec.MultiFunction -> stringResource(R.string.graph_title_multi, spec.functions.size)
        is CompiledGraphSpec.PolarCurve -> remember(spec) { MathDisplayFormatter.format(spec.source) }
        is CompiledGraphSpec.ParametricCurve -> stringResource(R.string.graph_title_parametric)
        is CompiledGraphSpec.SingleFunction -> remember(activeExpression) {
            val formatted = MathDisplayFormatter.format(activeExpression)
            if (formatted.startsWith("y =", ignoreCase = true) || formatted.startsWith("y=", ignoreCase = true)) {
                formatted
            } else {
                "y = $formatted"
            }
        }
        else -> if (activeExpression.isBlank()) {
            stringResource(R.string.graph_title_default)
        } else {
            remember(activeExpression) { MathDisplayFormatter.format(activeExpression) }
        }
    }

    val liquid = currentLiquidPalette()
    val isDark = liquid.isDark
    val glassSurface = liquid.cardSurface
    val glassBorder = liquid.cardBorder

    Surface(modifier = Modifier.fillMaxSize(), color = surfaceColor) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Unified Top Bar
            MathFlowTopBar(
                title = titleText,
                onBack = onClose,
                actions = {
                    if (regressionPlot == null) {
                        LiquidHeaderActionPill(
                            text = if (editorExpanded) stringResource(R.string.graph_action_done) else "f(x) +",
                            emphasized = editorExpanded,
                            onClick = { editorExpanded = !editorExpanded }
                        )
                    }
                    LiquidHeaderActionPill(
                        text = stringResource(R.string.graph_action_reset),
                        onClick = {
                            centerX = initialViewport.first
                            centerY = initialViewport.second
                            halfWidth = initialViewport.third
                            selectedPoint = null
                        }
                    )
                }
            )

            // Collapsible Desmos-style Multi-Curve Editor
            AnimatedVisibility(
                visible = editorExpanded && regressionPlot == null,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(MathFlowChromeTokens.CardRadius),
                    color = glassSurface,
                    border = BorderStroke(1.dp, glassBorder)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Unified Liquid Glass preset ribbon
                        LiquidScrollableTabRibbon(
                            options = GRAPH_PRESETS,
                            selected = GRAPH_PRESETS.firstOrNull { it.expression == activeExpression.trim() },
                            label = { it.label },
                            onSelect = { preset ->
                                curveEntries = splitInitialCurves(preset.expression)
                                nextCurveId = curveEntries.size + 1
                                selectedPoint = null
                            },
                            horizontalPadding = 0.dp,
                            height = 34.dp,
                            fontSize = 11.5.sp,
                            allowReselect = true
                        )

                        // Curve expression rows
                        curveEntries.forEachIndexed { idx, entry ->
                            val dotColor = multiPalette[idx % multiPalette.size]
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .background(if (entry.visible) dotColor else dotColor.copy(alpha = 0.22f))
                                        .clickable {
                                            curveEntries = curveEntries.map {
                                                if (it.id == entry.id) it.copy(visible = !it.visible) else it
                                            }
                                        }
                                )
                                OutlinedTextField(
                                    value = entry.expression,
                                    onValueChange = { updated ->
                                        curveEntries = curveEntries.map {
                                            if (it.id == entry.id) it.copy(expression = updated) else it
                                        }
                                        selectedPoint = null
                                    },
                                    modifier = Modifier.weight(1f),
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodySmall.copy(fontSize = 13.5.sp),
                                    placeholder = {
                                        Text(
                                            text = "sin(x), a*x^2+b, r=1+cos(θ)",
                                            style = MaterialTheme.typography.bodySmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    shape = RoundedCornerShape(14.dp)
                                )
                                if (curveEntries.size > 1) {
                                    IconButton(
                                        onClick = {
                                            curveEntries = curveEntries.filterNot { it.id == entry.id }
                                            selectedPoint = null
                                        },
                                        modifier = Modifier.size(44.dp)
                                    ) {
                                        Text("✕", fontSize = 14.sp, color = labelColor)
                                    }
                                }
                            }
                        }

                        if (curveEntries.size < 6 && curveEntries.none { '=' in it.expression }) {
                            TextButton(
                                onClick = {
                                    curveEntries = curveEntries + GraphCurveEntry(nextCurveId++, "", true)
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                modifier = Modifier.height(34.dp)
                            ) {
                                Text(
                                    stringResource(R.string.graph_add_function),
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            LiquidSegmentedSlider(
                options = GraphInteractionMode.entries,
                selected = interactionMode,
                label = { it.label },
                onSelect = { mode ->
                    interactionMode = mode
                    if (mode == GraphInteractionMode.TRACE && selectedPoint == null && spec != null) {
                        val yCenter = GraphEngine.evalSpecY(spec, centerX, angle, paramsSnapshot)
                        if (yCenter.isFinite()) {
                            selectedPoint = GraphKeyPoint(
                                centerX,
                                yCenter,
                                GraphKeyPointKind.Y_INTERCEPT,
                                GraphEngine.formatCoord(centerX, yCenter, decimalSeparator)
                            )
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
                height = MathFlowChromeTokens.SegmentedHeight,
                cornerRadius = MathFlowChromeTokens.SegmentedCornerRadius,
                fontSize = 12.sp
            )

            // Legend for all multi/special curve types
            if (spec is CompiledGraphSpec.EquationComparison ||
                spec is CompiledGraphSpec.ImplicitEquation ||
                spec is CompiledGraphSpec.DerivativeComparison ||
                spec is CompiledGraphSpec.RegressionPlot ||
                spec is CompiledGraphSpec.MultiFunction ||
                spec is CompiledGraphSpec.PolarCurve ||
                spec is CompiledGraphSpec.ParametricCurve
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    when (spec) {
                        is CompiledGraphSpec.RegressionPlot -> {
                            LegendDot(stringResource(R.string.graph_legend_model), primaryColor)
                            LegendDot(stringResource(R.string.graph_legend_points, spec.points.size), tertiaryColor)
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
                        is CompiledGraphSpec.MultiFunction -> {
                            spec.labels.forEachIndexed { index, label ->
                                LegendDot(MathDisplayFormatter.format(label), multiPalette[index % multiPalette.size])
                            }
                        }
                        is CompiledGraphSpec.PolarCurve -> {
                            LegendDot("r(${spec.polarVariable})", primaryColor)
                            listOf(1, 2, 4).forEach { turns ->
                                val active = paramTurns == turns
                                Surface(
                                    onClick = { paramTurns = turns },
                                    shape = RoundedCornerShape(999.dp),
                                    color = if (active) primaryColor else MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                ) {
                                    Text(
                                        text = if (angle == AngleMode.DEG) "${turns * 360}°" else "${turns * 2}π",
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        is CompiledGraphSpec.ParametricCurve -> {
                            LegendDot("x(${spec.parameter}), y(${spec.parameter})", primaryColor)
                            listOf(1, 2, 4).forEach { turns ->
                                val active = paramTurns == turns
                                Surface(
                                    onClick = { paramTurns = turns },
                                    shape = RoundedCornerShape(999.dp),
                                    color = if (active) primaryColor else MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                ) {
                                    Text(
                                        text = if (angle == AngleMode.DEG) "${turns * 360}°" else "${turns * 2}π",
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        else -> {
                            LegendDot("f(x)", primaryColor)
                            LegendDot("g(x)", tertiaryColor)
                        }
                    }
                }
            }


            // Interactive Canvas
            GraphCanvasView(
                spec = spec,
                activeExpression = activeExpression,
                expression = expression,
                interactionMode = interactionMode,
                keyPoints = keyPoints,
                implicitSegmentsSnapshot = implicitSegmentsSnapshot,
                paramsSnapshot = paramsSnapshot,
                angle = angle,
                paramTurns = paramTurns,
                decimalSeparator = decimalSeparator,
                hapticsEnabled = hapticsEnabled,
                primaryColor = primaryColor,
                secondaryColor = secondaryColor,
                tertiaryColor = tertiaryColor,
                gridColor = gridColor,
                axisColor = axisColor,
                labelColor = labelColor,
                multiPalette = multiPalette,
                scratchPath = scratchPath,
                fillPath = fillPath,
                textMeasurer = textMeasurer,
                haptic = haptic,
                centerXState = centerXState,
                centerYState = centerYState,
                halfWidthState = halfWidthState,
                selectedPointState = selectedPointState,
                integralAState = integralAState,
                integralBState = integralBState,
                showTangentState = showTangentState,
                modifier = Modifier.weight(if (interactionMode == GraphInteractionMode.TABLE) 0.56f else 1f)
            )

            // Desmos-style Interactive Parameter Sliders
            if (sliderParams.isNotEmpty() && interactionMode != GraphInteractionMode.TABLE) {
                GraphParameterSlidersPanel(
                    sliderParams = sliderParams,
                    paramValues = paramValues,
                    animatingParams = animatingParams,
                    decimalSeparator = decimalSeparator,
                    primaryColor = primaryColor,
                    glassSurface = glassSurface,
                    glassBorder = glassBorder
                )
            }

            if (interactionMode == GraphInteractionMode.TABLE && spec != null) {
                GraphValueTablePanel(
                    spec = spec,
                    angle = angle,
                    paramsSnapshot = paramsSnapshot,
                    tableStep = tableStep,
                    decimalSeparator = decimalSeparator,
                    primaryColor = primaryColor,
                    labelColor = labelColor,
                    glassSurface = glassSurface,
                    glassBorder = glassBorder,
                    selectedPointState = selectedPointState,
                    centerXState = centerXState,
                    centerYState = centerYState,
                    modifier = Modifier.weight(0.50f).fillMaxWidth()
                )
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
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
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

