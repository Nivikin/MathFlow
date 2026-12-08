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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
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
import com.mathflow.app.ui.components.LiquidSegmentedSlider
import com.mathflow.app.ui.components.LocalHapticsEnabled
import com.mathflow.app.ui.components.LocalReduceMotion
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

private val TRACE_DASH_EFFECT = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)

private enum class GraphInteractionMode(val label: String) {
    PAN("Панорама"),
    TRACE("Точка"),
    INTEGRAL("∫ₐᵇ"),
    TABLE("Таблица")
}

private data class GraphCurveEntry(
    val id: Int,
    val expression: String,
    val visible: Boolean = true
)

private data class GraphPreset(val label: String, val expression: String)

private val GRAPH_PRESETS = listOf(
    GraphPreset("a·sin(b·x)+c", "a*sin(b*x)+c"),
    GraphPreset("x²−4; x+2", "x^2 - 4; x + 2"),
    GraphPreset("r = a + cos(θ)", "r = a + cos(θ)"),
    GraphPreset("Параметр.", "x = a*cos(t); y = b*sin(t)"),
    GraphPreset("x² + y² = a²", "x^2 + y^2 = a^2")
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
    val angle = if (angleMode == "RAD") AngleMode.RAD else AngleMode.DEG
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
    var showTangent by remember { mutableStateOf(false) }
    var integralA by remember { mutableDoubleStateOf(-1.0) }
    var integralB by remember { mutableDoubleStateOf(2.0) }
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

    // Avoid recalculating expensive root-finding at 60 FPS during active slider playback
    val keyPoints = remember(spec, xMin, xMax, yMinApprox, yMaxApprox, angle, if (anyAnimating) null else paramsSnapshot, decimalSeparator) {
        if (spec == null || anyAnimating) emptyList()
        else GraphEngine.findKeyPoints(spec, xMin, xMax, yMinApprox, yMaxApprox, angle, paramsSnapshot, decimalSeparator)
    }

    val titleText = remember(spec, activeExpression) {
        when (spec) {
            is CompiledGraphSpec.EquationComparison, is CompiledGraphSpec.ImplicitEquation ->
                MathDisplayFormatter.format(activeExpression).replace(Regex("\\s*=\\s*"), " = ")
            is CompiledGraphSpec.DerivativeComparison -> "f(x) и f'(x)"
            is CompiledGraphSpec.RegressionPlot -> MathDisplayFormatter.format(spec.equationLabel)
            is CompiledGraphSpec.MultiFunction -> "Графики (${spec.functions.size})"
            is CompiledGraphSpec.PolarCurve -> MathDisplayFormatter.format(spec.source)
            is CompiledGraphSpec.ParametricCurve -> "Параметрическая кривая"
            is CompiledGraphSpec.SingleFunction -> {
                val formatted = MathDisplayFormatter.format(activeExpression)
                if (formatted.startsWith("y =", ignoreCase = true) || formatted.startsWith("y=", ignoreCase = true)) {
                    formatted
                } else {
                    "y = $formatted"
                }
            }
            else -> if (activeExpression.isBlank()) "Графики 2D" else MathDisplayFormatter.format(activeExpression)
        }
    }

    val isDark = surfaceColor.red < 0.5f && surfaceColor.green < 0.5f
    val isAmoled = surfaceColor == Color.Black
    val glassColorScheme = MaterialTheme.colorScheme
    val glassSurface = remember(glassColorScheme, isDark, isAmoled) {
        liquidGlassSurfaceColor(glassColorScheme, isDark, isAmoled, alpha = if (isDark) 0.78f else 0.92f)
    }
    val glassBorder = remember(isDark) { liquidGlassBorderBrush(isDark) }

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
                            GraphInteractionMode.INTEGRAL -> "Перетащите границы a и b для площади ∫ₐᵇ"
                            GraphInteractionMode.TABLE -> "Нажмите строку таблицы для фокуса"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = labelColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (regressionPlot == null) {
                    Surface(
                        onClick = { editorExpanded = !editorExpanded },
                        shape = RoundedCornerShape(999.dp),
                        color = if (editorExpanded) primaryColor else MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = if (editorExpanded) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(end = 4.dp)
                    ) {
                        Text(
                            text = if (editorExpanded) "Готово" else "f(x) +",
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                TextButton(
                    onClick = {
                        centerX = initialViewport.first
                        centerY = initialViewport.second
                        halfWidth = initialViewport.third
                        selectedPoint = null
                    },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text("Сброс", fontSize = 12.sp)
                }
            }

            // Collapsible Desmos-style Multi-Curve Editor
            AnimatedVisibility(
                visible = editorExpanded && regressionPlot == null,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(18.dp),
                    color = glassSurface,
                    border = BorderStroke(1.dp, glassBorder)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        // Quick preset chips
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            GRAPH_PRESETS.forEach { preset ->
                                Surface(
                                    onClick = {
                                        curveEntries = splitInitialCurves(preset.expression)
                                        nextCurveId = curveEntries.size + 1
                                        selectedPoint = null
                                    },
                                    shape = RoundedCornerShape(999.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f)
                                ) {
                                    Text(
                                        text = preset.label,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                }
                            }
                        }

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
                                        .size(22.dp)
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
                                    shape = RoundedCornerShape(12.dp)
                                )
                                if (curveEntries.size > 1) {
                                    IconButton(
                                        onClick = {
                                            curveEntries = curveEntries.filterNot { it.id == entry.id }
                                            selectedPoint = null
                                        },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Text("✕", fontSize = 13.sp, color = labelColor)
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
                                modifier = Modifier.height(32.dp)
                            ) {
                                Text("+ Добавить функцию", style = MaterialTheme.typography.labelMedium)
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
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                height = 32.dp,
                cornerRadius = 14.dp,
                fontSize = 11.5.sp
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
                        text = if (activeExpression.isBlank()) "Введите функцию в панели «f(x) +»" else "Не удалось построить график",
                        modifier = Modifier.align(Alignment.Center).padding(16.dp),
                        color = if (activeExpression.isBlank()) labelColor else MaterialTheme.colorScheme.error
                    )
                } else {
                    val latestKeyPoints by rememberUpdatedState(keyPoints)
                    val latestCenterX by rememberUpdatedState(centerX)
                    val latestHalfWidth by rememberUpdatedState(halfWidth)
                    val latestParams by rememberUpdatedState(paramsSnapshot)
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
                                    contentDescription = if (expression.isNotBlank()) {
                                        "Интерактивный график функции $expression"
                                    } else {
                                        "Полотно графика функции"
                                    }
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

                        fun paramThetaMax(): Double = (if (angle == AngleMode.DEG) 360.0 else 2.0 * PI) * paramTurns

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
                                val thRad = if (angle == AngleMode.DEG) th * PI / 180.0 else th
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
                                val segCount = GraphEngine.computeImplicitSegments(
                                    left = spec.left,
                                    right = spec.right,
                                    xMin = vXMin,
                                    xMax = vXMax,
                                    yMin = vYMin,
                                    yMax = vYMax,
                                    angleMode = angle,
                                    scratch = implicitScratch,
                                    params = curParams
                                )
                                scratchPath.reset()
                                val segs = implicitScratch.segments
                                for (i in 0 until segCount) {
                                    val b = i * 4
                                    scratchPath.moveTo(toScreenX(segs[b]), toScreenY(segs[b + 1]))
                                    scratchPath.lineTo(toScreenX(segs[b + 2]), toScreenY(segs[b + 3]))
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
                            text = if (showTangent) "Касательная: ВКЛ" else "Касательная",
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold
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
                    } else "не опр."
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
                                GraphKeyPointKind.ROOT -> "Корень: "
                                GraphKeyPointKind.INTERSECTION -> "Пересечение: "
                                GraphKeyPointKind.MIN -> "Мин.: "
                                GraphKeyPointKind.MAX -> "Макс.: "
                                GraphKeyPointKind.Y_INTERCEPT -> "Точка: "
                            }
                            Text(
                                text = "$prefix${pt.label}$slopeSuffix",
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            // Desmos-style Interactive Parameter Sliders
            if (sliderParams.isNotEmpty() && interactionMode != GraphInteractionMode.TABLE) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                    shape = RoundedCornerShape(18.dp),
                    color = glassSurface,
                    border = BorderStroke(1.dp, glassBorder)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        sliderParams.forEach { paramName ->
                            val curVal = paramValues[paramName] ?: 1.0
                            val isPlaying = animatingParams[paramName] == true
                            val formattedVal = String.format(Locale.ROOT, "%.1f", curVal)
                                .replace('.', decimalSeparator)
                                .replace('-', '−')
                            Row(
                                modifier = Modifier.fillMaxWidth().height(34.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Surface(
                                    onClick = { animatingParams[paramName] = !isPlaying },
                                    shape = CircleShape,
                                    color = if (isPlaying) primaryColor else MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = if (isPlaying) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            painter = painterResource(if (isPlaying) R.drawable.ic_pause else R.drawable.ic_play),
                                            contentDescription = if (isPlaying) "Пауза" else "Анимировать параметр",
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = "$paramName = $formattedVal",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFeatureSettings = "tnum",
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.width(66.dp),
                                    maxLines = 1
                                )
                                Slider(
                                    value = curVal.toFloat().coerceIn(-10f, 10f),
                                    onValueChange = { next ->
                                        animatingParams[paramName] = false
                                        paramValues[paramName] = (next * 10f).roundToInt() / 10.0
                                    },
                                    valueRange = -10f..10f,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }

            if (interactionMode == GraphInteractionMode.TABLE && spec != null) {
                val stepOptions = remember { listOf(0.5, 1.0, 2.0) }
                val rows = remember(spec, centerX, tableStep, angle, paramsSnapshot) {
                    GraphEngine.buildValueTable(spec, centerX, tableStep, halfCount = 12, angleMode = angle, params = paramsSnapshot)
                }
                Surface(
                    modifier = Modifier
                        .weight(0.44f)
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(20.dp),
                    color = glassSurface,
                    border = BorderStroke(1.dp, glassBorder)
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
                                        0.5 -> "0${decimalSeparator}5"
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
                                val xStr = GraphEngine.formatAxisNumber(rx, decimalSeparator)
                                val yStr = if (ry.isFinite()) GraphEngine.formatAxisNumber(ry, decimalSeparator) else "—"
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
