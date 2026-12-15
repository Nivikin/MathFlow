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
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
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
import com.mathflow.app.engine.EngineStrings
import com.mathflow.app.engine.NumericExpressionEngine
import com.mathflow.app.engine.Surface3DEngine
import com.mathflow.app.engine.Surface3DGrid
import com.mathflow.app.engine.Surface3DRenderScratch
import com.mathflow.app.ui.components.FullMotionDurationScale
import com.mathflow.app.ui.components.LiquidHeaderActionPill
import com.mathflow.app.ui.components.LiquidPanelCard
import com.mathflow.app.ui.components.LiquidScrollableTabRibbon
import com.mathflow.app.ui.components.LiquidSegmentedSlider
import com.mathflow.app.ui.components.LiquidTogglePill
import com.mathflow.app.ui.components.MathFlowChromeTokens
import com.mathflow.app.ui.components.MathFlowTopBar
import com.mathflow.app.ui.theme.currentLiquidPalette
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal enum class SurfaceDomainRange(val label: String, val bound: Double) {
    R3("[−3; 3]", 3.0),
    R5("[−5; 5]", 5.0),
    R8("[−8; 8]", 8.0)
}

internal data class Surface3DPreset(
    private val titleRu: String,
    private val titleEn: String,
    val formula: String,
    val defaultDomain: SurfaceDomainRange = SurfaceDomainRange.R5
) {
    val title: String get() = EngineStrings.t(titleRu, titleEn)
}

internal val SURFACE_3D_PRESETS: List<Surface3DPreset> = listOf(
    Surface3DPreset("Волна", "Wave", "sin(sqrt(x^2 + y^2))", SurfaceDomainRange.R5),
    Surface3DPreset("Седло", "Saddle", "(x^2 - y^2) / 5", SurfaceDomainRange.R5),
    Surface3DPreset("Холмы", "Hills", "cos(x) * sin(y)", SurfaceDomainRange.R5),
    Surface3DPreset("Гаусс", "Gaussian", "3 * exp(-(x^2 + y^2) / 6)", SurfaceDomainRange.R5),
    Surface3DPreset("Воронка", "Funnel", "ln(x^2 + y^2 + 0.4)", SurfaceDomainRange.R5),
    Surface3DPreset("Сфера +", "Sphere +", "sqrt(16 - x^2 - y^2)", SurfaceDomainRange.R5)
)

@Composable
fun Surface3DScreen(
    @Suppress("UNUSED_PARAMETER") angleMode: String,
    decimalSeparator: Char,
    onClose: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val isDark = currentLiquidPalette().isDark

    // 3D Cartesian plotting standard is RAD (so sin/cos waves render accurately even if Calculator is in DEG)
    var surfaceAngleMode by remember { mutableStateOf(AngleMode.RAD) }
    var expr by remember { mutableStateOf(SURFACE_3D_PRESETS.first().formula) }
    var domain by remember { mutableStateOf(SurfaceDomainRange.R5) }
    var wireframeOnly by remember { mutableStateOf(false) }
    var sliceEnabled by remember { mutableStateOf(false) }
    var sliceFrac by remember { mutableFloatStateOf(0.5f) }
    var inspectedVertexIdx by remember(expr, domain, surfaceAngleMode) { mutableIntStateOf(-1) }
    val paramValues = remember { mutableStateMapOf<String, Double>() }

    val yawAnim = remember { Animatable(-38f) }
    val pitchAnim = remember { Animatable(28f) }
    var zoomScale by remember { mutableFloatStateOf(1f) }
    val renderScratch = remember { Surface3DRenderScratch(maxN = 32) }

    val paramSnapshot = paramValues.toMap()
    val sampledResult by produceState<Result<Surface3DGrid>?>(
        initialValue = null,
        expr,
        domain,
        surfaceAngleMode,
        paramSnapshot
    ) {
        delay(45L)
        value = withContext(Dispatchers.Default) {
            runCatching {
                Surface3DEngine.sampleSurface(
                    rawExpr = expr,
                    bound = domain.bound,
                    angleMode = surfaceAngleMode,
                    gridSize = 28,
                    params = paramSnapshot
                )
            }
        }
    }

    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val quadStroke = remember(density) {
        Stroke(width = with(density) { 0.8.dp.toPx() }, cap = StrokeCap.Round, join = StrokeJoin.Round)
    }
    val axisLabelStyle = remember(colorScheme) {
        TextStyle(color = colorScheme.onSurfaceVariant, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
    val scratchPath = remember { Path() }

    val matchedPreset = remember(expr) {
        val clean = expr.trim()
        SURFACE_3D_PRESETS.firstOrNull { it.formula == clean }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize()) {
            MathFlowTopBar(
                title = stringResource(R.string.s3d_title),
                onBack = onClose,
                actions = {
                    LiquidTogglePill(
                        options = listOf(AngleMode.RAD, AngleMode.DEG),
                        selected = surfaceAngleMode,
                        label = { if (it == AngleMode.RAD) "RAD" else "DEG" },
                        onSelect = { surfaceAngleMode = it },
                        modifier = Modifier.width(106.dp),
                        height = MathFlowChromeTokens.HeaderActionHeight,
                        fontSize = 11.5.sp,
                        horizontalItemPadding = 6.dp
                    )
                }
            )

            // Unified Liquid Glass scrollable preset ribbon (matches 3D-геометрия)
            LiquidScrollableTabRibbon(
                options = SURFACE_3D_PRESETS,
                selected = matchedPreset,
                label = { it.title },
                onSelect = { preset ->
                    expr = preset.formula
                    domain = preset.defaultDomain
                },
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
                // Formula input + domain + render/slice/parameter controls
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
                            listOf("x", "y", "a", "^2", "+", "-", "*", "/", "sin(", "cos(", "sqrt(", "exp(", "ln(", "(", ")").forEach { tok ->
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

                        val wireframeLabel = stringResource(R.string.s3d_mode_wireframe)
                        val fillLabel = stringResource(R.string.s3d_mode_fill)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            LiquidTogglePill(
                                options = listOf(false, true),
                                selected = wireframeOnly,
                                label = { if (it) wireframeLabel else fillLabel },
                                onSelect = { wireframeOnly = it },
                                modifier = Modifier.weight(1f),
                                height = MathFlowChromeTokens.HeaderActionHeight,
                                fontSize = 11.5.sp,
                                horizontalItemPadding = 8.dp
                            )
                            LiquidHeaderActionPill(
                                text = stringResource(R.string.s3d_slice_z),
                                emphasized = sliceEnabled,
                                onClick = { sliceEnabled = !sliceEnabled }
                            )
                        }

                        val activeGrid = sampledResult?.getOrNull()
                        if (activeGrid != null && activeGrid.detectedParams.isNotEmpty()) {
                            activeGrid.detectedParams.forEach { pName ->
                                val curVal = (paramValues[pName] ?: 1.0).toFloat()
                                val fmtP = NumericExpressionEngine.formatApproximation(curVal.toDouble(), 2)
                                    .replace('.', decimalSeparator)
                                    .replace('-', '−')
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "$pName = $fmtP",
                                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                        color = colorScheme.primary,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        modifier = Modifier.width(72.dp)
                                    )
                                    Slider(
                                        value = curVal.coerceIn(-5f, 5f),
                                        onValueChange = { paramValues[pName] = it.toDouble() },
                                        valueRange = -5f..5f,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }

                        if (sliceEnabled && activeGrid != null) {
                            val zSliceVal = activeGrid.zMin + activeGrid.zSpan * sliceFrac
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
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    modifier = Modifier.width(84.dp)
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

                // Interactive 3D surface Canvas (zero per-frame allocations)
                LiquidPanelCard(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    val grid = sampledResult?.getOrNull()
                    val errorMsg = sampledResult?.exceptionOrNull()?.message
                    if (grid == null) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                text = errorMsg ?: stringResource(R.string.s3d_computing),
                                color = if (errorMsg != null) colorScheme.error else colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(20.dp)
                            )
                        }
                    } else {
                        val axisColor = colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                        val meshLineColor = colorScheme.onSurface.copy(alpha = if (isDark) 0.24f else 0.18f)
                        val lowColor = Color(0xFF2563EB)
                        val midColor = Color(0xFF06B6D4)
                        val highColor = Color(0xFFF59E0B)
                        val contourColor = Color(0xFFFACC15)
                        val surfaceCd = stringResource(R.string.s3d_cd_surface, expr, domain.label)

                        Box(modifier = Modifier.fillMaxSize()) {
                            Canvas(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .semantics {
                                        contentDescription = surfaceCd
                                    }
                                    .pointerInput(grid) {
                                        detectTapGestures(
                                            onTap = { tapPos ->
                                                var bestIdx = -1
                                                var bestDistSq = 44.dp.toPx().let { it * it }
                                                for (idx in 0 until grid.n * grid.n) {
                                                    if (!renderScratch.valid[idx]) continue
                                                    val dx = renderScratch.px[idx] - tapPos.x
                                                    val dy = renderScratch.py[idx] - tapPos.y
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
                                            if (abs(zoom - 1f) > 0.005f) {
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

                                val yaw = yawAnim.value
                                val pitch = pitchAnim.value
                                val yawRad = yaw * (PI / 180.0)
                                val pitchRad = pitch * (PI / 180.0)
                                val cosY = cos(yawRad).toFloat()
                                val sinY = sin(yawRad).toFloat()
                                val cosP = cos(pitchRad).toFloat()
                                val sinP = sin(pitchRad).toFloat()
                                val cx = w * 0.5f
                                val cy = h * 0.53f
                                val camDist = 5.4f
                                val viewScale = min(w, h) * 0.34f * zoomScale

                                fun projectAxisX(nx: Float, ny: Float, nz: Float): Float {
                                    val x1 = nx * cosY + ny * sinY
                                    val z1 = -nx * sinY + ny * cosY
                                    val z2 = nz * sinP + z1 * cosP
                                    val k = viewScale * (camDist / (camDist - z2).coerceAtLeast(1.4f))
                                    return cx + x1 * k
                                }
                                fun projectAxisY(nx: Float, ny: Float, nz: Float): Float {
                                    val z1 = -nx * sinY + ny * cosY
                                    val y2 = nz * cosP - z1 * sinP
                                    val z2 = nz * sinP + z1 * cosP
                                    val k = viewScale * (camDist / (camDist - z2).coerceAtLeast(1.4f))
                                    return cy - y2 * k
                                }

                                // 3D coordinate axes with crisp X, Y, Z labels
                                val ox = projectAxisX(0f, 0f, 0f)
                                val oy = projectAxisY(0f, 0f, 0f)
                                val xx = projectAxisX(1.24f, 0f, 0f)
                                val xy = projectAxisY(1.24f, 0f, 0f)
                                val yx = projectAxisX(0f, 1.24f, 0f)
                                val yy = projectAxisY(0f, 1.24f, 0f)
                                val zx = projectAxisX(0f, 0f, 1.12f)
                                val zy = projectAxisY(0f, 0f, 1.12f)
                                val axisStrokeW = 1.4.dp.toPx()
                                drawLine(axisColor, Offset(ox, oy), Offset(xx, xy), axisStrokeW)
                                drawLine(axisColor, Offset(ox, oy), Offset(yx, yy), axisStrokeW)
                                drawLine(axisColor, Offset(ox, oy), Offset(zx, zy), axisStrokeW)
                                drawText(textMeasurer, "X", Offset(xx.coerceIn(4f, (w - 16f).coerceAtLeast(4f)), xy.coerceIn(4f, (h - 16f).coerceAtLeast(4f))), axisLabelStyle)
                                drawText(textMeasurer, "Y", Offset(yx.coerceIn(4f, (w - 16f).coerceAtLeast(4f)), yy.coerceIn(4f, (h - 16f).coerceAtLeast(4f))), axisLabelStyle)
                                drawText(textMeasurer, "Z", Offset(zx.coerceIn(4f, (w - 16f).coerceAtLeast(4f)), zy.coerceIn(4f, (h - 16f).coerceAtLeast(4f))), axisLabelStyle)

                                // Zero-allocation projection, Lambertian lighting & back-to-front depth sort (cached when only z-slice moves)
                                val projectionFresh = renderScratch.lastGridRef === grid &&
                                    renderScratch.lastYaw == yaw &&
                                    renderScratch.lastPitch == pitch &&
                                    renderScratch.lastZoom == zoomScale &&
                                    renderScratch.lastW == w &&
                                    renderScratch.lastH == h
                                val validQuads = if (projectionFresh) {
                                    renderScratch.cachedQuadCount
                                } else {
                                    Surface3DEngine.projectAndSort(
                                        grid = grid,
                                        yawDeg = yaw,
                                        pitchDeg = pitch,
                                        zoomScale = zoomScale,
                                        viewportW = w,
                                        viewportH = h,
                                        scratch = renderScratch
                                    )
                                }
                                val validTris = renderScratch.cachedTriCount

                                val n = grid.n
                                val pxArr = renderScratch.px
                                val pyArr = renderScratch.py
                                val normZArr = renderScratch.normZ
                                val quadPacked = renderScratch.quadPacked
                                val quadShade = renderScratch.quadShade
                                val quadOrder = renderScratch.quadOrder
                                val quadDepth = renderScratch.quadDepth

                                val triPx = renderScratch.triPx
                                val triPy = renderScratch.triPy
                                val triDepth = renderScratch.triDepth
                                val triShade = renderScratch.triShade
                                val triNormZ = renderScratch.triNormZ
                                val triOrder = renderScratch.triOrder

                                fun heatLitColor(t: Float, shade: Float): Color {
                                    val baseHeat = if (t < 0.5f) {
                                        lerp(lowColor, midColor, t * 2f)
                                    } else {
                                        lerp(midColor, highColor, (t - 0.5f) * 2f)
                                    }
                                    return Color(
                                        red = (baseHeat.red * shade).coerceIn(0f, 1f),
                                        green = (baseHeat.green * shade).coerceIn(0f, 1f),
                                        blue = (baseHeat.blue * shade).coerceIn(0f, 1f),
                                        alpha = if (isDark) 0.80f else 0.84f
                                    )
                                }

                                // Merge-walk sorted interior quads and smooth boundary rim triangles back-to-front
                                var qIdx = 0
                                var tIdx = 0
                                while (qIdx < validQuads || tIdx < validTris) {
                                    val drawQuad = when {
                                        tIdx >= validTris -> true
                                        qIdx >= validQuads -> false
                                        else -> quadDepth[quadOrder[qIdx]] <= triDepth[triOrder[tIdx]]
                                    }
                                    if (drawQuad) {
                                        val qi = quadOrder[qIdx++]
                                        val packed = quadPacked[qi]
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

                                        val tVal = (normZArr[i00] + normZArr[i10] + normZArr[i11] + normZArr[i01]) * 0.25f
                                        val litColor = heatLitColor(tVal, quadShade[qi])
                                        if (!wireframeOnly) {
                                            drawPath(scratchPath, color = litColor, style = Fill)
                                        }
                                        drawPath(
                                            scratchPath,
                                            color = if (wireframeOnly) litColor.copy(alpha = 0.95f) else meshLineColor,
                                            style = quadStroke
                                        )
                                    } else {
                                        val ti = triOrder[tIdx++]
                                        val pBase = ti * 3
                                        scratchPath.reset()
                                        scratchPath.moveTo(triPx[pBase], triPy[pBase])
                                        scratchPath.lineTo(triPx[pBase + 1], triPy[pBase + 1])
                                        scratchPath.lineTo(triPx[pBase + 2], triPy[pBase + 2])
                                        scratchPath.close()

                                        val litColor = heatLitColor(triNormZ[ti], triShade[ti])
                                        if (!wireframeOnly) {
                                            drawPath(scratchPath, color = litColor, style = Fill)
                                        }
                                        drawPath(
                                            scratchPath,
                                            color = if (wireframeOnly) litColor.copy(alpha = 0.95f) else meshLineColor,
                                            style = quadStroke
                                        )
                                    }
                                }

                                // Smooth Marching Squares contour line at z = zSlice
                                if (sliceEnabled) {
                                    val zSliceVal = grid.zMin + grid.zSpan * sliceFrac
                                    val segs = Surface3DEngine.extractContourSegments(grid, zSliceVal, renderScratch)
                                    val buf = renderScratch.contourBuf
                                    val contourWidth = 2.6.dp.toPx()
                                    for (s in 0 until segs) {
                                        val b = s * 6
                                        val sx0 = projectAxisX(buf[b], buf[b + 1], buf[b + 2])
                                        val sy0 = projectAxisY(buf[b], buf[b + 1], buf[b + 2])
                                        val sx1 = projectAxisX(buf[b + 3], buf[b + 4], buf[b + 5])
                                        val sy1 = projectAxisY(buf[b + 3], buf[b + 4], buf[b + 5])
                                        drawLine(
                                            color = contourColor,
                                            start = Offset(sx0, sy0),
                                            end = Offset(sx1, sy1),
                                            strokeWidth = contourWidth,
                                            cap = StrokeCap.Round
                                        )
                                    }
                                }

                                // Inspected point highlight on the 3D surface
                                if (inspectedVertexIdx in 0 until (n * n) && renderScratch.valid[inspectedVertexIdx]) {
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
                                stringResource(R.string.s3d_range_tap_hint, fmtVal(grid.zMin), fmtVal(grid.zMax))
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
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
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
