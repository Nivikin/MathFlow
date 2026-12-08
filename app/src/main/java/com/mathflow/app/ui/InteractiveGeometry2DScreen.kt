package com.mathflow.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mathflow.app.R
import com.mathflow.app.engine.NumericExpressionEngine
import com.mathflow.app.engine.PlanarGeometryEngine
import com.mathflow.app.engine.SolutionStep
import com.mathflow.app.engine.TriangleSolution
import com.mathflow.app.engine.TriangleSolveMode
import com.mathflow.app.ui.components.DirectionalSlideSwitch
import com.mathflow.app.ui.components.LiquidSegmentedSlider
import com.mathflow.app.ui.theme.liquidGlassBorderBrush
import com.mathflow.app.ui.theme.liquidGlassSurfaceColor
import kotlin.math.abs

private val PLANAR_DASH = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)

private enum class Geometry2DTab(val label: String) {
    TRIANGLE("Треугольник 2D"),
    MATRIX_2X2("Матрица 2×2")
}

private data class MatrixPreset(val label: String, val a: String, val b: String, val c: String, val d: String)

private val MATRIX_PRESETS = listOf(
    MatrixPreset("Сдвиг", "1", "1", "0", "1"),
    MatrixPreset("Поворот 45°", "0.707", "-0.707", "0.707", "0.707"),
    MatrixPreset("Масштаб", "2", "0", "0", "1.5"),
    MatrixPreset("Отражение", "-1", "0", "0", "1"),
    MatrixPreset("Сжатие (det=0)", "1", "2", "0.5", "1")
)

@Composable
fun InteractiveGeometry2DScreen(
    decimalSeparator: Char,
    onOpenSteps: (expression: String, result: String, steps: List<SolutionStep>) -> Unit,
    onClose: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.background.red < 0.5f && colorScheme.background.green < 0.5f
    val isAmoled = colorScheme.background == Color.Black
    val glassSurface = remember(colorScheme, isDark, isAmoled) {
        liquidGlassSurfaceColor(colorScheme, isDark, isAmoled, alpha = if (isDark) 0.78f else 0.90f)
    }
    val glassBorder = remember(isDark) { liquidGlassBorderBrush(isDark) }

    var selectedTab by remember { mutableStateOf(Geometry2DTab.TRIANGLE) }

    // Triangle state
    var triMode by remember { mutableStateOf(TriangleSolveMode.SSS) }
    var p1 by remember { mutableStateOf("5") }
    var p2 by remember { mutableStateOf("6") }
    var p3 by remember { mutableStateOf("7") }
    var showCircles by remember { mutableStateOf(true) }

    // Matrix 2x2 morph state
    var mA by remember { mutableStateOf("1") }
    var mB by remember { mutableStateOf("1") }
    var mC by remember { mutableStateOf("0") }
    var mD by remember { mutableStateOf("1") }
    var morphT by remember { mutableFloatStateOf(1f) }
    var playingMorph by remember { mutableStateOf(false) }

    LaunchedEffect(playingMorph) {
        if (!playingMorph) return@LaunchedEffect
        var dir = if (morphT >= 0.98f) -1f else 1f
        var lastNs = 0L
        while (playingMorph) {
            withFrameNanos { now ->
                if (lastNs != 0L) {
                    val dt = ((now - lastNs) / 1e9f).coerceAtMost(0.05f)
                    var next = morphT + dir * dt * 0.55f
                    if (next >= 1f) {
                        next = 1f
                        dir = -1f
                    } else if (next <= 0f) {
                        next = 0f
                        dir = 1f
                    }
                    morphT = next
                }
                lastNs = now
            }
        }
    }

    fun parseD(s: String): Double? = s.trim().replace(',', '.').replace('−', '-').toDoubleOrNull()
    fun fmt(v: Double): String = NumericExpressionEngine.formatApproximation(if (abs(v) < 1e-10) 0.0 else v, 4)
        .replace('.', decimalSeparator)
        .replace('-', '−')

    Surface(modifier = Modifier.fillMaxSize(), color = colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClose, modifier = Modifier.size(44.dp)) {
                    Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Назад")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Планиметрия и Матрицы 2D",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Живой чертёж треугольника и визуализация линейных преобразований",
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.onSurfaceVariant
                    )
                }
            }

            LiquidSegmentedSlider(
                options = Geometry2DTab.entries,
                selected = selectedTab,
                label = { it.label },
                onSelect = { selectedTab = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
                height = 36.dp,
                cornerRadius = 16.dp,
                fontSize = 12.sp
            )

            DirectionalSlideSwitch(
                targetState = selectedTab,
                ordinalOf = { it.ordinal },
                modifier = Modifier.weight(1f).fillMaxWidth()
            ) { tab ->
                when (tab) {
                    Geometry2DTab.TRIANGLE -> {
                        val triResult = remember(triMode, p1, p2, p3) {
                            runCatching {
                                val v1 = parseD(p1) ?: error("Введите первый параметр")
                                val v2 = parseD(p2) ?: error("Введите второй параметр")
                                val v3 = parseD(p3) ?: error("Введите третий параметр")
                                when (triMode) {
                                    TriangleSolveMode.SSS -> PlanarGeometryEngine.solveTriangleSSS(v1, v2, v3)
                                    TriangleSolveMode.SAS -> PlanarGeometryEngine.solveTriangleSAS(v1, v2, v3)
                                    TriangleSolveMode.ASA -> PlanarGeometryEngine.solveTriangleASA(v1, v2, v3)
                                }
                            }
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = glassSurface,
                                border = BorderStroke(1.dp, glassBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    LiquidSegmentedSlider(
                                        options = TriangleSolveMode.entries,
                                        selected = triMode,
                                        label = { it.label },
                                        onSelect = { next ->
                                            triMode = next
                                            when (next) {
                                                TriangleSolveMode.SSS -> { p1 = "5"; p2 = "6"; p3 = "7" }
                                                TriangleSolveMode.SAS -> { p1 = "6"; p2 = "8"; p3 = "60" }
                                                TriangleSolveMode.ASA -> { p1 = "10"; p2 = "45"; p3 = "60" }
                                            }
                                        },
                                        height = 32.dp,
                                        cornerRadius = 14.dp,
                                        fontSize = 11.sp
                                    )
                                    val labels = when (triMode) {
                                        TriangleSolveMode.SSS -> Triple("a", "b", "c")
                                        TriangleSolveMode.SAS -> Triple("a", "b", "γ (°)")
                                        TriangleSolveMode.ASA -> Triple("c", "α (°)", "β (°)")
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedTextField(
                                            value = p1, onValueChange = { p1 = it }, label = { Text(labels.first) },
                                            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                            shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f)
                                        )
                                        OutlinedTextField(
                                            value = p2, onValueChange = { p2 = it }, label = { Text(labels.second) },
                                            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                            shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f)
                                        )
                                        OutlinedTextField(
                                            value = p3, onValueChange = { p3 = it }, label = { Text(labels.third) },
                                            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                            shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }

                            val sol = triResult.getOrNull()
                            if (sol == null) {
                                Text(
                                    text = triResult.exceptionOrNull()?.message ?: "Некорректные параметры треугольника",
                                    color = colorScheme.error,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(4.dp)
                                )
                            } else {
                                Surface(
                                    shape = RoundedCornerShape(22.dp),
                                    color = glassSurface,
                                    border = BorderStroke(1.dp, glassBorder),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text("Живой чертёж", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                Surface(
                                                    onClick = { showCircles = !showCircles },
                                                    shape = RoundedCornerShape(999.dp),
                                                    color = if (showCircles) colorScheme.primaryContainer else colorScheme.surfaceVariant,
                                                    contentColor = if (showCircles) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant
                                                ) {
                                                    Text("r / R", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                                                }
                                                OutlinedButton(
                                                    onClick = { onOpenSteps("Треугольник (${fmt(sol.a)}; ${fmt(sol.b)}; ${fmt(sol.c)})", "S = ${fmt(sol.area)}", sol.steps) },
                                                    shape = RoundedCornerShape(10.dp),
                                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                                    modifier = Modifier.height(28.dp)
                                                ) {
                                                    Text("Шаги", fontSize = 11.sp)
                                                }
                                            }
                                        }
                                        TriangleDrawingCanvas(
                                            solution = sol,
                                            showCircles = showCircles,
                                            decimalSeparator = decimalSeparator,
                                            modifier = Modifier.fillMaxWidth().height(210.dp)
                                        )
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            MetricBadge("Площадь S", fmt(sol.area), Modifier.weight(1f))
                                            MetricBadge("Периметр P", fmt(sol.perimeter), Modifier.weight(1f))
                                        }
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            MetricBadge("Радиус r / R", "${fmt(sol.inradius)} / ${fmt(sol.circumradius)}", Modifier.weight(1f))
                                            MetricBadge("Высота h_c / m_c", "${fmt(sol.heightC)} / ${fmt(sol.medianC)}", Modifier.weight(1f))
                                        }
                                        Text(
                                            text = "Углы: α = ${fmt(sol.alphaDeg)}° · β = ${fmt(sol.betaDeg)}° · γ = ${fmt(sol.gammaDeg)}°",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Geometry2DTab.MATRIX_2X2 -> {
                        val aVal = parseD(mA) ?: 1.0
                        val bVal = parseD(mB) ?: 0.0
                        val cVal = parseD(mC) ?: 0.0
                        val dVal = parseD(mD) ?: 1.0
                        val analysis = remember(aVal, bVal, cVal, dVal) {
                            PlanarGeometryEngine.analyzeMatrix2x2(aVal, bVal, cVal, dVal)
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                MATRIX_PRESETS.forEach { p ->
                                    Surface(
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            mA = p.a; mB = p.b; mC = p.c; mD = p.d
                                            morphT = 0f
                                            playingMorph = true
                                        },
                                        shape = RoundedCornerShape(999.dp),
                                        color = colorScheme.surfaceVariant,
                                        contentColor = colorScheme.onSurfaceVariant
                                    ) {
                                        Text(p.label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                                    }
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = glassSurface,
                                border = BorderStroke(1.dp, glassBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedTextField(value = mA, onValueChange = { mA = it }, label = { Text("a₁₁") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f))
                                        OutlinedTextField(value = mB, onValueChange = { mB = it }, label = { Text("a₁₂") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f))
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedTextField(value = mC, onValueChange = { mC = it }, label = { Text("a₂₁") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f))
                                        OutlinedTextField(value = mD, onValueChange = { mD = it }, label = { Text("a₂₂") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f))
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Surface(
                                            onClick = { playingMorph = !playingMorph },
                                            shape = CircleShape,
                                            color = if (playingMorph) colorScheme.primary else colorScheme.surfaceVariant,
                                            contentColor = if (playingMorph) colorScheme.onPrimary else colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(34.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    painterResource(if (playingMorph) R.drawable.ic_pause else R.drawable.ic_play),
                                                    contentDescription = if (playingMorph) "Пауза" else "Анимировать преобразование",
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                        Text("t = ${(morphT * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                                        Slider(
                                            value = morphT,
                                            onValueChange = {
                                                playingMorph = false
                                                morphT = it
                                            },
                                            valueRange = 0f..1f,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(22.dp),
                                color = glassSurface,
                                border = BorderStroke(1.dp, glassBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    MatrixTransformCanvas(
                                        a = aVal, b = bVal, c = cVal, d = dVal,
                                        t = morphT,
                                        modifier = Modifier.fillMaxWidth().height(236.dp)
                                    )
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        MetricBadge("det(A)", fmt(analysis.determinant), Modifier.weight(1f))
                                        MetricBadge("trace(A)", fmt(analysis.trace), Modifier.weight(1f))
                                    }
                                    Text(
                                        text = "Собственные значения: ${analysis.eigenvaluesDisplay}",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Medium,
                                        color = colorScheme.onSurface
                                    )
                                    Text(
                                        text = analysis.geometricMeaning,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TriangleDrawingCanvas(
    solution: TriangleSolution,
    showCircles: Boolean,
    decimalSeparator: Char,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val textMeasurer = rememberTextMeasurer()
    val labelStyle = remember(colorScheme) {
        TextStyle(color = colorScheme.onSurface, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
    val density = LocalDensity.current
    val triStroke = remember(density) { Stroke(width = with(density) { 2.4.dp.toPx() }, cap = StrokeCap.Round, join = StrokeJoin.Round) }
    val circleStroke = remember(density) { Stroke(width = with(density) { 1.4.dp.toPx() }, pathEffect = PLANAR_DASH) }
    val path = remember { Path() }

    Canvas(
        modifier = modifier.semantics {
            contentDescription = "Чертёж треугольника со сторонами ${solution.a}, ${solution.b}, ${solution.c}"
        }
    ) {
        val pad = 24.dp.toPx()
        val xs = listOf(solution.ax, solution.bx, solution.cx)
        val ys = listOf(solution.ay, solution.by, solution.cy)
        val minX = if (showCircles) minOf(xs.min(), solution.circumcenterX - solution.circumradius) else xs.min()
        val maxX = if (showCircles) maxOf(xs.max(), solution.circumcenterX + solution.circumradius) else xs.max()
        val minY = if (showCircles) minOf(ys.min(), solution.circumcenterY - solution.circumradius) else ys.min()
        val maxY = if (showCircles) maxOf(ys.max(), solution.circumcenterY + solution.circumradius) else ys.max()

        val spanX = (maxX - minX).coerceAtLeast(1e-4)
        val spanY = (maxY - minY).coerceAtLeast(1e-4)
        val usableW = (size.width - pad * 2f).coerceAtLeast(1f)
        val usableH = (size.height - pad * 2f).coerceAtLeast(1f)
        val scale = minOf(usableW / spanX, usableH / spanY).toFloat()

        val offsetX = pad + (usableW - (spanX * scale).toFloat()) * 0.5f
        val offsetY = pad + (usableH - (spanY * scale).toFloat()) * 0.5f
        fun toPx(x: Double, y: Double): Offset = Offset(
            offsetX + ((x - minX) * scale).toFloat(),
            size.height - offsetY - ((y - minY) * scale).toFloat()
        )

        val pA = toPx(solution.ax, solution.ay)
        val pB = toPx(solution.bx, solution.by)
        val pC = toPx(solution.cx, solution.cy)

        if (showCircles) {
            val cCenter = toPx(solution.circumcenterX, solution.circumcenterY)
            drawCircle(colorScheme.tertiary.copy(alpha = 0.55f), radius = (solution.circumradius * scale).toFloat(), center = cCenter, style = circleStroke)
            val iCenter = toPx(solution.incenterX, solution.incenterY)
            drawCircle(colorScheme.secondary.copy(alpha = 0.70f), radius = (solution.inradius * scale).toFloat(), center = iCenter, style = circleStroke)
        }

        path.reset()
        path.moveTo(pA.x, pA.y)
        path.lineTo(pB.x, pB.y)
        path.lineTo(pC.x, pC.y)
        path.close()
        drawPath(path, color = colorScheme.primary.copy(alpha = 0.16f), style = Fill)
        drawPath(path, color = colorScheme.primary, style = triStroke)

        // Vertex dots & labels
        listOf(pA to "A", pB to "B", pC to "C").forEach { (pt, lbl) ->
            drawCircle(colorScheme.primary, radius = 4.dp.toPx(), center = pt)
            val lx = (pt.x + 5.dp.toPx()).coerceIn(2f, (size.width - 18f).coerceAtLeast(2f))
            val ly = (pt.y - 14.dp.toPx()).coerceIn(2f, (size.height - 16f).coerceAtLeast(2f))
            drawText(textMeasurer, lbl, Offset(lx, ly), labelStyle)
        }

        // Side length midpoint labels
        fun fmtS(v: Double) = NumericExpressionEngine.formatApproximation(v, 2).replace('.', decimalSeparator)
        val midAB = Offset((pA.x + pB.x) * 0.5f, (pA.y + pB.y) * 0.5f + 4.dp.toPx())
        val midBC = Offset((pB.x + pC.x) * 0.5f + 4.dp.toPx(), (pB.y + pC.y) * 0.5f)
        val midAC = Offset((pA.x + pC.x) * 0.5f - 22.dp.toPx(), (pA.y + pC.y) * 0.5f)
        drawText(textMeasurer, "c=${fmtS(solution.c)}", Offset(midAB.x.coerceIn(2f, (size.width - 42f).coerceAtLeast(2f)), midAB.y.coerceIn(2f, (size.height - 16f).coerceAtLeast(2f))), labelStyle)
        drawText(textMeasurer, "a=${fmtS(solution.a)}", Offset(midBC.x.coerceIn(2f, (size.width - 42f).coerceAtLeast(2f)), midBC.y.coerceIn(2f, (size.height - 16f).coerceAtLeast(2f))), labelStyle)
        drawText(textMeasurer, "b=${fmtS(solution.b)}", Offset(midAC.x.coerceIn(2f, (size.width - 42f).coerceAtLeast(2f)), midAC.y.coerceIn(2f, (size.height - 16f).coerceAtLeast(2f))), labelStyle)
    }
}

@Composable
private fun MatrixTransformCanvas(
    a: Double,
    b: Double,
    c: Double,
    d: Double,
    t: Float,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val unitSquarePath = remember { Path() }
    Canvas(
        modifier = modifier.semantics {
            contentDescription = "Визуализация линейного преобразования матрицы 2 на 2 при t = ${(t * 100).toInt()} процентов"
        }
    ) {
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        val scale = minOf(size.width, size.height) * 0.13f

        // Interpolated matrix M(t) = (1 - t)*I + t*A
        val m00 = (1.0 - t) * 1.0 + t * a
        val m01 = t * b
        val m10 = t * c
        val m11 = (1.0 - t) * 1.0 + t * d

        fun toScreen(x: Double, y: Double): Offset = Offset(
            cx + (x * scale).toFloat(),
            cy - (y * scale).toFloat()
        )
        fun transform(x: Double, y: Double): Offset = toScreen(
            m00 * x + m01 * y,
            m10 * x + m11 * y
        )

        val bgGridColor = colorScheme.outlineVariant.copy(alpha = 0.28f)
        val warpedGridColor = colorScheme.primary.copy(alpha = 0.28f)
        for (k in -4..4) {
            drawLine(bgGridColor, toScreen(k.toDouble(), -4.0), toScreen(k.toDouble(), 4.0), 0.8.dp.toPx())
            drawLine(bgGridColor, toScreen(-4.0, k.toDouble()), toScreen(4.0, k.toDouble()), 0.8.dp.toPx())
            drawLine(warpedGridColor, transform(k.toDouble(), -4.0), transform(k.toDouble(), 4.0), 1.2.dp.toPx())
            drawLine(warpedGridColor, transform(-4.0, k.toDouble()), transform(4.0, k.toDouble()), 1.2.dp.toPx())
        }

        // Transformed unit square parallelogram (area = |det(M(t))|)
        val p0 = transform(0.0, 0.0)
        val p1 = transform(1.0, 0.0)
        val p11 = transform(1.0, 1.0)
        val p01 = transform(0.0, 1.0)
        unitSquarePath.reset()
        unitSquarePath.moveTo(p0.x, p0.y)
        unitSquarePath.lineTo(p1.x, p1.y)
        unitSquarePath.lineTo(p11.x, p11.y)
        unitSquarePath.lineTo(p01.x, p01.y)
        unitSquarePath.close()
        drawPath(unitSquarePath, color = colorScheme.secondary.copy(alpha = 0.25f))

        // Basis vectors î (primary) and ĵ (tertiary)
        drawLine(colorScheme.primary, p0, p1, 3.dp.toPx(), StrokeCap.Round)
        drawCircle(colorScheme.primary, radius = 4.5.dp.toPx(), center = p1)
        drawLine(colorScheme.tertiary, p0, p01, 3.dp.toPx(), StrokeCap.Round)
        drawCircle(colorScheme.tertiary, radius = 4.5.dp.toPx(), center = p01)
        drawCircle(colorScheme.onSurface, radius = 3.5.dp.toPx(), center = p0)
    }
}

@Composable
private fun MetricBadge(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = colorScheme.surfaceVariant.copy(alpha = 0.55f),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = colorScheme.onSurfaceVariant)
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Bold,
                color = colorScheme.primary
            )
        }
    }
}
