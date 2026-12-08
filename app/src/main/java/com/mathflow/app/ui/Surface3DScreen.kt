package com.mathflow.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mathflow.app.R
import com.mathflow.app.engine.AngleMode
import com.mathflow.app.engine.ExpressionParser
import com.mathflow.app.engine.GraphEngine
import com.mathflow.app.engine.MathDisplayFormatter
import com.mathflow.app.engine.NumericExpressionEngine
import com.mathflow.app.ui.components.FullMotionDurationScale
import com.mathflow.app.ui.components.LiquidSegmentedSlider
import com.mathflow.app.ui.theme.liquidGlassBorderBrush
import com.mathflow.app.ui.theme.liquidGlassSurfaceColor
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.launch

private enum class SurfaceDomainRange(val label: String, val bound: Double) {
    R3("[−3; 3]", 3.0),
    R5("[−5; 5]", 5.0),
    R8("[−8; 8]", 8.0)
}

private data class SampledSurfaceGrid(
    val n: Int,
    val bound: Double,
    val xs: DoubleArray,
    val ys: DoubleArray,
    val zs: DoubleArray, // size n*n, NaN if undefined
    val zMin: Double,
    val zMax: Double
)

private val SURFACE_PRESETS = listOf(
    "Волна" to "sin(sqrt(x^2 + y^2))",
    "Седло" to "(x^2 - y^2) / 5",
    "Холмы" to "cos(x) * sin(y)",
    "Гаусс" to "3 * exp(-(x^2 + y^2) / 6)",
    "Воронка" to "ln(x^2 + y^2 + 0.4)"
)

@Composable
fun Surface3DScreen(
    angleMode: String,
    decimalSeparator: Char,
    onClose: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val isDark = colorScheme.background.red < 0.5f && colorScheme.background.green < 0.5f
    val isAmoled = colorScheme.background == Color.Black
    val glassSurface = remember(colorScheme, isDark, isAmoled) {
        liquidGlassSurfaceColor(colorScheme, isDark, isAmoled, alpha = if (isDark) 0.78f else 0.90f)
    }
    val glassBorder = remember(isDark) { liquidGlassBorderBrush(isDark) }
    val angle = if (angleMode == "RAD") AngleMode.RAD else AngleMode.DEG

    var expr by remember { mutableStateOf("sin(sqrt(x^2 + y^2))") }
    var domain by remember { mutableStateOf(SurfaceDomainRange.R5) }
    var wireframeOnly by remember { mutableStateOf(false) }

    val yawAnim = remember { Animatable(-38f) }
    val pitchAnim = remember { Animatable(28f) }
    var zoomScale by remember { mutableFloatStateOf(1f) }

    val sampledResult = remember(expr, domain, angle) {
        runCatching {
            val clean = expr.trim().removePrefix("z=").removePrefix("z =").trim()
            require(clean.isNotEmpty()) { "Введите функцию z = f(x, y)" }
            val ast = ExpressionParser(clean).parse()
            val n = 22
            val bound = domain.bound
            val xs = DoubleArray(n) { i -> -bound + (2.0 * bound) * i / (n - 1) }
            val ys = DoubleArray(n) { j -> -bound + (2.0 * bound) * j / (n - 1) }
            val zs = DoubleArray(n * n)
            var zMin = Double.POSITIVE_INFINITY
            var zMax = Double.NEGATIVE_INFINITY
            for (j in 0 until n) {
                val y = ys[j]
                val rowOff = j * n
                for (i in 0 until n) {
                    val v = GraphEngine.evalImplicitFast(ast, xs[i], y, angle)
                    val clamped = if (v.isFinite()) v.coerceIn(-bound * 2.5, bound * 2.5) else Double.NaN
                    zs[rowOff + i] = clamped
                    if (clamped.isFinite()) {
                        if (clamped < zMin) zMin = clamped
                        if (clamped > zMax) zMax = clamped
                    }
                }
            }
            if (!zMin.isFinite() || !zMax.isFinite()) error("Функция не определена на выбранной области")
            if (zMax - zMin < 1e-6) {
                zMin -= 1.0
                zMax += 1.0
            }
            SampledSurfaceGrid(n, bound, xs, ys, zs, zMin, zMax)
        }
    }

    val density = LocalDensity.current
    val quadStroke = remember(density) {
        Stroke(width = with(density) { 0.85.dp.toPx() }, cap = StrokeCap.Round, join = StrokeJoin.Round)
    }
    val scratchPath = remember { Path() }

    Surface(modifier = Modifier.fillMaxSize(), color = colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClose, modifier = Modifier.size(44.dp)) {
                    Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Назад")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "3D-поверхности z = f(x, y)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Вращайте пальцем · двойной тап — сброс ракурса",
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.onSurfaceVariant
                    )
                }
                Surface(
                    onClick = { wireframeOnly = !wireframeOnly },
                    shape = RoundedCornerShape(999.dp),
                    color = if (wireframeOnly) colorScheme.primaryContainer else colorScheme.surfaceVariant,
                    contentColor = if (wireframeOnly) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant
                ) {
                    Text(
                        text = if (wireframeOnly) "Сетка" else "Заливка",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            // Formula input + presets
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
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SURFACE_PRESETS.forEach { (title, formula) ->
                            val selected = expr.trim() == formula
                            Surface(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    expr = formula
                                },
                                shape = RoundedCornerShape(999.dp),
                                color = if (selected) colorScheme.primary else colorScheme.surfaceVariant,
                                contentColor = if (selected) colorScheme.onPrimary else colorScheme.onSurfaceVariant
                            ) {
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = expr,
                        onValueChange = { expr = it },
                        label = { Text("z = f(x, y)") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        listOf("x", "y", "^2", "+", "-", "*", "/", "sin(", "cos(", "sqrt(", "exp(", "(", ")").forEach { tok ->
                            Surface(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    expr += tok
                                },
                                shape = RoundedCornerShape(10.dp),
                                color = colorScheme.secondaryContainer.copy(alpha = 0.65f),
                                contentColor = colorScheme.onSecondaryContainer
                            ) {
                                Text(
                                    text = tok,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }

                    LiquidSegmentedSlider(
                        options = SurfaceDomainRange.entries,
                        selected = domain,
                        label = { it.label },
                        onSelect = { domain = it },
                        height = 32.dp,
                        cornerRadius = 14.dp,
                        fontSize = 11.5.sp
                    )
                }
            }

            // Interactive 3D surface Canvas
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = glassSurface,
                border = BorderStroke(1.dp, glassBorder),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                val grid = sampledResult.getOrNull()
                if (grid == null) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = sampledResult.exceptionOrNull()?.message ?: "Не удалось построить поверхность",
                            color = colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(20.dp)
                        )
                    }
                } else {
                    val axisColor = colorScheme.onSurfaceVariant.copy(alpha = 0.42f)
                    val meshLineColor = colorScheme.onSurface.copy(alpha = if (isDark) 0.28f else 0.22f)
                    val lowColor = Color(0xFF2563EB)
                    val midColor = Color(0xFF06B6D4)
                    val highColor = Color(0xFFF59E0B)

                    Box(modifier = Modifier.fillMaxSize()) {
                        Canvas(
                            modifier = Modifier
                                .fillMaxSize()
                                .semantics {
                                    contentDescription = "Интерактивная 3D-поверхность z = $expr на области ${domain.label}"
                                }
                                .pointerInput(Unit) {
                                    detectTapGestures(
                                        onDoubleTap = {
                                            zoomScale = 1f
                                            scope.launch(FullMotionDurationScale) {
                                                launch { yawAnim.animateTo(-38f, tween(280)) }
                                                launch { pitchAnim.animateTo(28f, tween(280)) }
                                            }
                                        }
                                    )
                                }
                                .pointerInput(Unit) {
                                    val tracker = VelocityTracker()
                                    detectDragGestures(
                                        onDragStart = {
                                            tracker.resetTracking()
                                            scope.launch {
                                                yawAnim.stop()
                                                pitchAnim.stop()
                                            }
                                        },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            tracker.addPosition(change.uptimeMillis, change.position)
                                            val nextYaw = yawAnim.value + dragAmount.x * 0.48f
                                            val nextPitch = (pitchAnim.value + dragAmount.y * 0.45f).coerceIn(-78f, 80f)
                                            scope.launch {
                                                yawAnim.snapTo(nextYaw)
                                                pitchAnim.snapTo(nextPitch)
                                            }
                                        },
                                        onDragEnd = {
                                            val vel = tracker.calculateVelocity()
                                            val vYaw = (vel.x * 0.12f).coerceIn(-260f, 260f)
                                            val vPitch = (vel.y * 0.10f).coerceIn(-200f, 200f)
                                            scope.launch {
                                                launch { yawAnim.animateDecay(vYaw, exponentialDecay(frictionMultiplier = 3.2f)) }
                                                launch {
                                                    pitchAnim.animateDecay(vPitch, exponentialDecay(frictionMultiplier = 3.6f)) {
                                                        if (value > 80f || value < -78f) {
                                                            val c = value.coerceIn(-78f, 80f)
                                                            scope.launch {
                                                                pitchAnim.stop()
                                                                pitchAnim.snapTo(c)
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    )
                                }
                        ) {
                            val w = size.width
                            val h = size.height
                            if (w < 16f || h < 16f) return@Canvas

                            val yawRad = yawAnim.value * (PI / 180.0)
                            val pitchRad = pitchAnim.value * (PI / 180.0)
                            val cosY = cos(yawRad).toFloat()
                            val sinY = sin(yawRad).toFloat()
                            val cosP = cos(pitchRad).toFloat()
                            val sinP = sin(pitchRad).toFloat()

                            val cx = w * 0.5f
                            val cy = h * 0.54f
                            val camDist = 5.4f
                            val viewScale = minOf(w, h) * 0.34f * zoomScale
                            val invBound = (1.0 / grid.bound).toFloat()
                            val zSpan = (grid.zMax - grid.zMin).toFloat().coerceAtLeast(1e-4f)
                            val zMid = ((grid.zMax + grid.zMin) * 0.5).toFloat()
                            val zScale = (1.1f / zSpan).coerceAtMost(0.55f)

                            fun project(nx: Float, ny: Float, nz: Float): Triple<Float, Float, Float> {
                                // Map math (x, y, z) -> 3D screen (X=x, Y=z_up, Z=y)
                                val x1 = nx * cosY + ny * sinY
                                val z1 = -nx * sinY + ny * cosY
                                val y2 = nz * cosP - z1 * sinP
                                val z2 = nz * sinP + z1 * cosP
                                val denom = (camDist - z2).coerceAtLeast(1.4f)
                                val k = viewScale * (camDist / denom)
                                return Triple(cx + x1 * k, cy - y2 * k, z2)
                            }

                            // 3D coordinate axes
                            val (ox, oy, _) = project(0f, 0f, 0f)
                            val (xx, xy, _) = project(1.25f, 0f, 0f)
                            val (yx, yy, _) = project(0f, 1.25f, 0f)
                            val (zx, zy, _) = project(0f, 0f, 1.15f)
                            drawLine(axisColor, Offset(ox, oy), Offset(xx, xy), 1.4.dp.toPx())
                            drawLine(axisColor, Offset(ox, oy), Offset(yx, yy), 1.4.dp.toPx())
                            drawLine(axisColor, Offset(ox, oy), Offset(zx, zy), 1.4.dp.toPx())

                            val n = grid.n
                            val pxArr = FloatArray(n * n)
                            val pyArr = FloatArray(n * n)
                            val depthArr = FloatArray(n * n)
                            val normZArr = FloatArray(n * n)

                            for (j in 0 until n) {
                                val ny = (grid.ys[j] * invBound).toFloat()
                                val rowOff = j * n
                                for (i in 0 until n) {
                                    val idx = rowOff + i
                                    val z = grid.zs[idx]
                                    if (!z.isFinite()) {
                                        depthArr[idx] = Float.NaN
                                    } else {
                                        val nx = (grid.xs[i] * invBound).toFloat()
                                        val nz = (z.toFloat() - zMid) * zScale
                                        val (sx, sy, sz) = project(nx, ny, nz)
                                        pxArr[idx] = sx
                                        pyArr[idx] = sy
                                        depthArr[idx] = sz
                                        normZArr[idx] = ((z.toFloat() - grid.zMin.toFloat()) / zSpan).coerceIn(0f, 1f)
                                    }
                                }
                            }

                            // Collect & back-to-front sort quads
                            val quadCount = (n - 1) * (n - 1)
                            val quadIdx = IntArray(quadCount)
                            val quadDepth = FloatArray(quadCount)
                            var validCount = 0
                            for (j in 0 until n - 1) {
                                val r0 = j * n
                                val r1 = (j + 1) * n
                                for (i in 0 until n - 1) {
                                    val i00 = r0 + i
                                    val i10 = r0 + i + 1
                                    val i11 = r1 + i + 1
                                    val i01 = r1 + i
                                    val d0 = depthArr[i00]
                                    val d1 = depthArr[i10]
                                    val d2 = depthArr[i11]
                                    val d3 = depthArr[i01]
                                    if (d0.isFinite() && d1.isFinite() && d2.isFinite() && d3.isFinite()) {
                                        quadIdx[validCount] = (j shl 8) or i
                                        quadDepth[validCount] = (d0 + d1 + d2 + d3) * 0.25f
                                        validCount++
                                    }
                                }
                            }

                            val order = Array(validCount) { it }
                            order.sortWith { a, b -> quadDepth[a].compareTo(quadDepth[b]) }

                            for (k in 0 until validCount) {
                                val packed = quadIdx[order[k]]
                                val j = packed ushr 8
                                val i = packed and 0xFF
                                val i00 = j * n + i
                                val i10 = i00 + 1
                                val i01 = i00 + n
                                val i11 = i01 + 1

                                scratchPath.reset()
                                scratchPath.moveTo(pxArr[i00], pyArr[i00])
                                scratchPath.lineTo(pxArr[i10], pyArr[i10])
                                scratchPath.lineTo(pxArr[i11], pyArr[i11])
                                scratchPath.lineTo(pxArr[i01], pyArr[i01])
                                scratchPath.close()

                                val t = (normZArr[i00] + normZArr[i10] + normZArr[i11] + normZArr[i01]) * 0.25f
                                val heat = if (t < 0.5f) {
                                    lerp(lowColor, midColor, t * 2f)
                                } else {
                                    lerp(midColor, highColor, (t - 0.5f) * 2f)
                                }

                                if (!wireframeOnly) {
                                    drawPath(scratchPath, color = heat.copy(alpha = if (isDark) 0.72f else 0.78f), style = Fill)
                                }
                                drawPath(
                                    scratchPath,
                                    color = if (wireframeOnly) heat else meshLineColor,
                                    style = quadStroke
                                )
                            }
                        }

                        // Height range legend pill
                        val zMinTxt = NumericExpressionEngine.formatApproximation(grid.zMin, 2).replace('.', decimalSeparator).replace('-', '−')
                        val zMaxTxt = NumericExpressionEngine.formatApproximation(grid.zMax, 2).replace('.', decimalSeparator).replace('-', '−')
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = colorScheme.surface.copy(alpha = 0.84f),
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(10.dp)
                        ) {
                            Text(
                                text = "z ∈ [$zMinTxt; $zMaxTxt]",
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
