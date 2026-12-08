package com.mathflow.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mathflow.app.engine.AngleMode
import com.mathflow.app.engine.ExpressionParser
import com.mathflow.app.engine.GraphEngine
import com.mathflow.app.engine.NumericExpressionEngine
import com.mathflow.app.ui.components.FullMotionDurationScale
import com.mathflow.app.ui.components.LiquidHeaderActionPill
import com.mathflow.app.ui.components.LiquidPanelCard
import com.mathflow.app.ui.components.LiquidScrollableTabRibbon
import com.mathflow.app.ui.components.LiquidSegmentedSlider
import com.mathflow.app.ui.components.LiquidTogglePill
import com.mathflow.app.ui.components.MathFlowChromeTokens
import com.mathflow.app.ui.components.MathFlowTopBar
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

internal data class Surface3DPreset(val title: String, val formula: String)

internal val SURFACE_3D_PRESETS: List<Surface3DPreset> = listOf(
    Surface3DPreset("Волна", "sin(sqrt(x^2 + y^2))"),
    Surface3DPreset("Седло", "(x^2 - y^2) / 5"),
    Surface3DPreset("Холмы", "cos(x) * sin(y)"),
    Surface3DPreset("Гаусс", "3 * exp(-(x^2 + y^2) / 6)"),
    Surface3DPreset("Воронка", "ln(x^2 + y^2 + 0.4)")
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
    val angle = if (angleMode == "RAD") AngleMode.RAD else AngleMode.DEG

    var expr by remember { mutableStateOf(SURFACE_3D_PRESETS.first().formula) }
    var domain by remember { mutableStateOf(SurfaceDomainRange.R5) }
    var wireframeOnly by remember { mutableStateOf(false) }
    var sliceEnabled by remember { mutableStateOf(false) }
    var sliceFrac by remember { mutableFloatStateOf(0.5f) }
    var inspectedVertexIdx by remember(expr, domain) { mutableIntStateOf(-1) }

    val yawAnim = remember { Animatable(-38f) }
    val pitchAnim = remember { Animatable(28f) }
    var zoomScale by remember { mutableFloatStateOf(1f) }
    val lastProjectedX = remember { FloatArray(22 * 22) }
    val lastProjectedY = remember { FloatArray(22 * 22) }
    val lastProjectedValid = remember { BooleanArray(22 * 22) }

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

    val matchedPreset = remember(expr) {
        val clean = expr.trim()
        SURFACE_3D_PRESETS.firstOrNull { it.formula == clean }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize()) {
            MathFlowTopBar(
                title = "3D-поверхности",
                onBack = onClose
            )

            // Unified Liquid Glass scrollable preset ribbon (matches 3D-геометрия)
            LiquidScrollableTabRibbon(
                options = SURFACE_3D_PRESETS,
                selected = matchedPreset,
                label = { it.title },
                onSelect = { preset -> expr = preset.formula },
                horizontalPadding = 14.dp,
                height = 36.dp,
                fontSize = 12.sp,
                allowReselect = true
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Formula input + domain + render/slice controls
                LiquidPanelCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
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
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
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
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }

                        LiquidSegmentedSlider(
                            options = SurfaceDomainRange.entries,
                            selected = domain,
                            label = { it.label },
                            onSelect = { domain = it },
                            height = MathFlowChromeTokens.SegmentedHeight,
                            cornerRadius = MathFlowChromeTokens.SegmentedCornerRadius,
                            fontSize = 12.sp
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            LiquidTogglePill(
                                options = listOf(false, true),
                                selected = wireframeOnly,
                                label = { if (it) "Сетка" else "Заливка" },
                                onSelect = { wireframeOnly = it },
                                modifier = Modifier.weight(1f),
                                height = MathFlowChromeTokens.HeaderActionHeight,
                                fontSize = 11.5.sp,
                                horizontalItemPadding = 8.dp
                            )
                            LiquidHeaderActionPill(
                                text = "Срез z",
                                emphasized = sliceEnabled,
                                onClick = { sliceEnabled = !sliceEnabled }
                            )
                        }

                        if (sliceEnabled) {
                            val g = sampledResult.getOrNull()
                            val zSliceVal = if (g != null) g.zMin + (g.zMax - g.zMin) * sliceFrac else 0.0
                            val zSliceTxt = NumericExpressionEngine.formatApproximation(zSliceVal, 2)
                                .replace('.', decimalSeparator)
                                .replace('-', '−')
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "z₀ = $zSliceTxt",
                                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                    color = colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Slider(
                                    value = sliceFrac,
                                    onValueChange = { sliceFrac = it },
                                    valueRange = 0f..1f,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                // Interactive 3D surface Canvas
                LiquidPanelCard(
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
                                .pointerInput(grid) {
                                    detectTapGestures(
                                        onTap = { tapPos ->
                                            var bestIdx = -1
                                            var bestDistSq = 44.dp.toPx().let { it * it }
                                            for (idx in 0 until grid.n * grid.n) {
                                                if (!lastProjectedValid[idx]) continue
                                                val dx = lastProjectedX[idx] - tapPos.x
                                                val dy = lastProjectedY[idx] - tapPos.y
                                                val d2 = dx * dx + dy * dy
                                                if (d2 < bestDistSq) {
                                                    bestDistSq = d2
                                                    bestIdx = idx
                                                }
                                            }
                                            if (bestIdx >= 0) {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            }
                                            inspectedVertexIdx = bestIdx
                                        },
                                        onDoubleTap = {
                                            zoomScale = 1f
                                            inspectedVertexIdx = -1
                                            scope.launch(FullMotionDurationScale) {
                                                launch { yawAnim.animateTo(-38f, tween(280)) }
                                                launch { pitchAnim.animateTo(28f, tween(280)) }
                                            }
                                        }
                                    )
                                }
                                .pointerInput(Unit) {
                                    detectTransformGestures { _, pan, zoom, _ ->
                                        if (kotlin.math.abs(zoom - 1f) > 0.005f) {
                                            zoomScale = (zoomScale * zoom).coerceIn(0.55f, 2.3f)
                                        }
                                        if (pan != Offset.Zero) {
                                            val nextYaw = yawAnim.value + pan.x * 0.48f
                                            val nextPitch = (pitchAnim.value + pan.y * 0.45f).coerceIn(-78f, 80f)
                                            scope.launch {
                                                yawAnim.snapTo(nextYaw)
                                                pitchAnim.snapTo(nextPitch)
                                            }
                                        }
                                    }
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
                                        lastProjectedValid[idx] = false
                                    } else {
                                        val nx = (grid.xs[i] * invBound).toFloat()
                                        val nz = (z.toFloat() - zMid) * zScale
                                        val (sx, sy, sz) = project(nx, ny, nz)
                                        pxArr[idx] = sx
                                        pyArr[idx] = sy
                                        depthArr[idx] = sz
                                        normZArr[idx] = ((z.toFloat() - grid.zMin.toFloat()) / zSpan).coerceIn(0f, 1f)
                                        lastProjectedX[idx] = sx
                                        lastProjectedY[idx] = sy
                                        lastProjectedValid[idx] = true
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
                                val onSliceBand = sliceEnabled && kotlin.math.abs(t - sliceFrac) <= 0.055f
                                val heat = if (onSliceBand) {
                                    Color(0xFFFACC15)
                                } else if (t < 0.5f) {
                                    lerp(lowColor, midColor, t * 2f)
                                } else {
                                    lerp(midColor, highColor, (t - 0.5f) * 2f)
                                }

                                if (!wireframeOnly || onSliceBand) {
                                    drawPath(
                                        scratchPath,
                                        color = heat.copy(alpha = if (onSliceBand) 0.94f else if (isDark) 0.72f else 0.78f),
                                        style = Fill
                                    )
                                }
                                drawPath(
                                    scratchPath,
                                    color = if (onSliceBand) Color.White else if (wireframeOnly) heat else meshLineColor,
                                    style = quadStroke
                                )
                            }

                            // Inspected point highlight on the 3D surface
                            if (inspectedVertexIdx in 0 until (n * n) && depthArr[inspectedVertexIdx].isFinite()) {
                                val pt = Offset(pxArr[inspectedVertexIdx], pyArr[inspectedVertexIdx])
                                drawCircle(colorScheme.primary.copy(alpha = 0.28f), radius = 14.dp.toPx(), center = pt)
                                drawCircle(Color.White, radius = 6.dp.toPx(), center = pt)
                                drawCircle(colorScheme.primary, radius = 4.2.dp.toPx(), center = pt)
                            }
                        }

                        // Inspected point + gradient readout or height range legend pill
                        fun fmtVal(v: Double): String = NumericExpressionEngine.formatApproximation(v, 2)
                            .replace('.', decimalSeparator)
                            .replace('-', '−')

                        val pillText = if (inspectedVertexIdx in 0 until (grid.n * grid.n) && grid.zs[inspectedVertexIdx].isFinite()) {
                            val j = inspectedVertexIdx / grid.n
                            val i = inspectedVertexIdx % grid.n
                            val x0 = grid.xs[i]
                            val y0 = grid.ys[j]
                            val z0 = grid.zs[inspectedVertexIdx]
                            val dx = (grid.xs[1] - grid.xs[0]).coerceAtLeast(1e-6)
                            val dy = (grid.ys[1] - grid.ys[0]).coerceAtLeast(1e-6)
                            val zL = if (i > 0 && grid.zs[j * grid.n + i - 1].isFinite()) grid.zs[j * grid.n + i - 1] else z0
                            val zR = if (i < grid.n - 1 && grid.zs[j * grid.n + i + 1].isFinite()) grid.zs[j * grid.n + i + 1] else z0
                            val zD = if (j > 0 && grid.zs[(j - 1) * grid.n + i].isFinite()) grid.zs[(j - 1) * grid.n + i] else z0
                            val zU = if (j < grid.n - 1 && grid.zs[(j + 1) * grid.n + i].isFinite()) grid.zs[(j + 1) * grid.n + i] else z0
                            val spanX = if (i in 1 until grid.n - 1) 2.0 * dx else dx
                            val spanY = if (j in 1 until grid.n - 1) 2.0 * dy else dy
                            val dfdx = (zR - zL) / spanX
                            val dfdy = (zU - zD) / spanY
                            "(${fmtVal(x0)}; ${fmtVal(y0)}; ${fmtVal(z0)}) · ∇f = (${fmtVal(dfdx)}; ${fmtVal(dfdy)})"
                        } else {
                            "z ∈ [${fmtVal(grid.zMin)}; ${fmtVal(grid.zMax)}] · тап по точке — ∇f"
                        }
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = colorScheme.surface.copy(alpha = 0.88f),
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(10.dp)
                        ) {
                            Text(
                                text = pillText,
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = if (inspectedVertexIdx >= 0) colorScheme.primary else colorScheme.onSurfaceVariant,
                                fontWeight = if (inspectedVertexIdx >= 0) FontWeight.SemiBold else FontWeight.Normal,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }
            }
        }
    }
}
