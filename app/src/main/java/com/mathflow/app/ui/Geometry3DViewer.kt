package com.mathflow.app.ui

import com.mathflow.app.ui.theme.currentLiquidPalette

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mathflow.app.R
import com.mathflow.app.engine.GeometryModelDimensions
import com.mathflow.app.engine.GeometryShape
import com.mathflow.app.ui.components.FullMotionDurationScale
import com.mathflow.app.ui.components.LocalHapticsEnabled
import com.mathflow.app.ui.components.LocalReduceMotion
import com.mathflow.app.ui.theme.liquidGlassBorderBrush
import com.mathflow.app.ui.theme.liquidGlassSurfaceColor
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

data class NetUnfoldPolygon(val vertices: List<FloatArray>, val normal: FloatArray)

data class NetUnfoldSnapshot(
    val shape: GeometryShape,
    val unfoldFraction: Float,
    val faceCount: Int,
    val yMin: Float,
    val yMax: Float,
    val maxHorizontalSpan: Float,
    val dimLabelCount: Int = 0,
    val topLidHingeGap: Float = 0f
)

fun supportsNetUnfold(shape: GeometryShape): Boolean = shape in setOf(
    GeometryShape.CUBE,
    GeometryShape.BOX,
    GeometryShape.TETRAHEDRON,
    GeometryShape.PYRAMID,
    GeometryShape.PRISM,
    GeometryShape.CYLINDER,
    GeometryShape.CONE,
    GeometryShape.FRUSTUM
)

private data class Vec3(val x: Float, val y: Float, val z: Float) {
    operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)
    operator fun unaryMinus() = Vec3(-x, -y, -z)
    operator fun times(s: Float) = Vec3(x * s, y * s, z * s)
    fun dot(o: Vec3): Float = x * o.x + y * o.y + z * o.z
    fun cross(o: Vec3): Vec3 = Vec3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
    fun length(): Float = sqrt(x * x + y * y + z * z)
    fun normalized(): Vec3 {
        val len = length()
        return if (len < 1e-6f) Vec3(0f, 0f, 1f) else Vec3(x / len, y / len, z / len)
    }
}

private data class PolyFace(val indices: IntArray, val edgeKeys: List<Long>)

private data class DimOverlaySpec(
    val p1: Vec3,
    val p2: Vec3,
    val label: String,
    val dashed: Boolean = false
)

private val RING_ANGLES_24: FloatArray = FloatArray(24) { i -> (2.0 * PI * i / 24.0).toFloat() }
private val RING_COS_24: FloatArray = FloatArray(24) { i -> cos(RING_ANGLES_24[i]) }
private val RING_SIN_24: FloatArray = FloatArray(24) { i -> sin(RING_ANGLES_24[i]) }
private val DASH_10_8: PathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
private val DASH_9_7: PathEffect = PathEffect.dashPathEffect(floatArrayOf(9f, 7f), 0f)
private val DASH_8_6: PathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)

private fun edgeKey(a: Int, b: Int): Long {
    val lo = minOf(a, b).toLong()
    val hi = maxOf(a, b).toLong()
    return (lo shl 32) or (hi and 0xffffffffL)
}

@Composable
fun Geometry3DViewer(
    dimensions: GeometryModelDimensions,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = currentLiquidPalette().isDark
    val isAmoled = colorScheme.background == Color.Black
    val cardSurface = remember(colorScheme, isDark, isAmoled) {
        liquidGlassSurfaceColor(colorScheme, isDark, isAmoled, alpha = if (isDark) 0.78f else 0.90f)
    }
    val cardBorder = remember(isDark) { liquidGlassBorderBrush(isDark) }

    val defaultYaw = -32f
    val defaultPitch = 22f
    val yawAnim = remember { Animatable(defaultYaw) }
    val pitchAnim = remember { Animatable(defaultPitch) }
    val unfoldAnim = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val hapticsEnabled = LocalHapticsEnabled.current
    val reduceMotion = LocalReduceMotion.current

    val canUnfold = supportsNetUnfold(dimensions.shape)
    LaunchedEffect(dimensions.shape) {
        unfoldAnim.snapTo(0f)
    }

    var showDimensions by remember { mutableStateOf(true) }
    var hasRotated by remember { mutableStateOf(false) }

    val textMeasurer = rememberTextMeasurer()
    val labelStyle = remember(colorScheme) {
        TextStyle(
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = colorScheme.onSurface
        )
    }

    fun resetView() {
        scope.launch(FullMotionDurationScale) {
            launch { yawAnim.animateTo(defaultYaw, tween(300)) }
            launch { pitchAnim.animateTo(defaultPitch, tween(300)) }
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = cardSurface,
            border = BorderStroke(1.dp, cardBorder),
            shadowElevation = 0.dp,
            modifier = Modifier
                .fillMaxWidth()
                .height(242.dp)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                val primaryColor = colorScheme.primary
                val accentColor = colorScheme.tertiary
                val strokeColor = colorScheme.onSurface.copy(alpha = if (isDark) 0.90f else 0.85f)
                val hiddenEdgeColor = colorScheme.onSurfaceVariant.copy(alpha = if (isDark) 0.42f else 0.36f)
                val labelBgColor = colorScheme.surface.copy(alpha = if (isDark) 0.88f else 0.94f)
                val labelBorderColor = colorScheme.primary.copy(alpha = 0.32f)
                val modelCd = stringResource(R.string.g3d_cd_model, dimensions.shape.title)

                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .semantics { contentDescription = modelCd }
                        .pointerInput(Unit) {
                            detectTapGestures(onDoubleTap = { resetView() })
                        }
                        .pointerInput(Unit) {
                            val tracker = VelocityTracker()
                            detectDragGestures(
                                onDragStart = {
                                    hasRotated = true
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
                                    val nextPitch = (pitchAnim.value + dragAmount.y * 0.48f).coerceIn(-82f, 82f)
                                    scope.launch {
                                        yawAnim.snapTo(nextYaw)
                                        pitchAnim.snapTo(nextPitch)
                                    }
                                },
                                onDragEnd = {
                                    val vel = tracker.calculateVelocity()
                                    val vYaw = (vel.x * 0.12f).coerceIn(-280f, 280f)
                                    val vPitch = (vel.y * 0.12f).coerceIn(-220f, 220f)
                                    scope.launch {
                                        launch {
                                            yawAnim.animateDecay(vYaw, exponentialDecay(frictionMultiplier = 3.2f))
                                        }
                                        launch {
                                            pitchAnim.animateDecay(vPitch, exponentialDecay(frictionMultiplier = 3.6f)) {
                                                if (value > 82f || value < -82f) {
                                                    val clamped = value.coerceIn(-82f, 82f)
                                                    scope.launch {
                                                        pitchAnim.stop()
                                                        pitchAnim.snapTo(clamped)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            )
                        }
                ) {
                    val unfold = if (canUnfold) unfoldAnim.value.coerceIn(0f, 1f) else 0f
                    val pitchBias = if (!hasRotated) unfold * 24f else 0f
                    val yaw = yawAnim.value
                    val pitch = (pitchAnim.value + pitchBias).coerceIn(-82f, 82f)
                    val yawRad = yaw * (PI.toFloat() / 180f)
                    val pitchRad = pitch * (PI.toFloat() / 180f)
                    val cosY = cos(yawRad)
                    val sinY = sin(yawRad)
                    val cosP = cos(pitchRad)
                    val sinP = sin(pitchRad)

                    fun rotate(v: Vec3): Vec3 {
                        val x1 = v.x * cosY + v.z * sinY
                        val z1 = -v.x * sinY + v.z * cosY
                        val y2 = v.y * cosP - z1 * sinP
                        val z2 = v.y * sinP + z1 * cosP
                        return Vec3(x1, y2, z2)
                    }

                    val netGeometry = if (canUnfold && unfold > 0.005f) {
                        buildUnfoldedNetGeometry(dimensions, unfold)
                    } else null

                    fun rotateCentered(v: Vec3): Vec3 {
                        val pivoted = if (netGeometry != null) v - netGeometry.center * unfold else v
                        return rotate(pivoted)
                    }

                    val camDist = 6.4f
                    val cx = size.width * 0.5f
                    val cy = size.height * 0.52f
                    val netSpan = netGeometry?.maxHorizontalSpan ?: 0f
                    val spanFit = if (netSpan > 2.2f) (2.45f / netSpan).coerceIn(0.36f, 1f) else 1f
                    val unfoldScale = (1f - 0.34f * unfold) * (1f - unfold + unfold * spanFit)
                    val viewScale = minOf(size.width, size.height) * 0.34f * unfoldScale

                    fun project(rotated: Vec3): Offset {
                        val denom = (camDist - rotated.z).coerceAtLeast(1.6f)
                        val k = viewScale * (camDist / denom)
                        return Offset(cx + rotated.x * k, cy - rotated.y * k)
                    }

                    val pendingLabels = mutableListOf<Pair<Offset, String>>()

                    if (netGeometry != null) {
                        drawUnfoldedNetPolygons(
                            polygons = netGeometry.faces,
                            rotateFn = ::rotateCentered,
                            projectFn = ::project,
                            primaryColor = primaryColor,
                            strokeColor = strokeColor,
                            isDark = isDark
                        )
                        if (showDimensions && netGeometry.dims.isNotEmpty()) {
                            drawAuxDimensions(
                                specs = netGeometry.dims,
                                rotateFn = ::rotateCentered,
                                projectFn = ::project,
                                accentColor = accentColor,
                                outLabels = pendingLabels
                            )
                        }
                    } else when (dimensions.shape) {
                    GeometryShape.CUBE,
                    GeometryShape.BOX,
                    GeometryShape.PYRAMID,
                    GeometryShape.PRISM,
                    GeometryShape.TETRAHEDRON -> {
                        val mesh = buildPolyhedronMesh(dimensions)
                        drawPolyhedron(
                            vertices = mesh.vertices,
                            faces = mesh.faces,
                            rotateFn = ::rotate,
                            projectFn = ::project,
                            primaryColor = primaryColor,
                            strokeColor = strokeColor,
                            hiddenEdgeColor = hiddenEdgeColor,
                            isDark = isDark
                        )
                        if (showDimensions) {
                            drawAuxDimensions(
                                specs = mesh.auxDims,
                                rotateFn = ::rotate,
                                projectFn = ::project,
                                accentColor = accentColor,
                                outLabels = pendingLabels
                            )
                        }
                    }

                    GeometryShape.SPHERE -> {
                        val aux = drawSphereModel(
                            dimensions = dimensions,
                            centerScreen = Offset(cx, cy),
                            scale = viewScale,
                            rotateFn = ::rotate,
                            projectFn = ::project,
                            primaryColor = primaryColor,
                            strokeColor = strokeColor,
                            hiddenEdgeColor = hiddenEdgeColor,
                            isDark = isDark
                        )
                        if (showDimensions) {
                            drawAuxDimensions(aux, ::rotate, ::project, accentColor, pendingLabels)
                        }
                    }

                    GeometryShape.CYLINDER -> {
                        val aux = drawFrustumOrCylinder(
                            rBottom = radiusNorm(dimensions.radius, dimensions.height),
                            rTop = radiusNorm(dimensions.radius, dimensions.height),
                            height = heightNorm(dimensions.radius, dimensions.height),
                            labelRadius = dimensions.labelRadius,
                            labelSecondary = "",
                            labelHeight = dimensions.labelHeight,
                            labelSlant = "",
                            rotateFn = ::rotate,
                            projectFn = ::project,
                            primaryColor = primaryColor,
                            strokeColor = strokeColor,
                            hiddenEdgeColor = hiddenEdgeColor,
                            isDark = isDark
                        )
                        if (showDimensions) {
                            drawAuxDimensions(aux, ::rotate, ::project, accentColor, pendingLabels)
                        }
                    }

                    GeometryShape.FRUSTUM -> {
                        val maxR = max(dimensions.radius, dimensions.secondaryRadius).coerceAtLeast(1e-6)
                        val rBotNorm = radiusNorm(maxR, dimensions.height) *
                            (dimensions.radius / maxR).toFloat().coerceIn(0.25f, 1f)
                        val rTopNorm = radiusNorm(maxR, dimensions.height) *
                            (dimensions.secondaryRadius / maxR).toFloat().coerceIn(0.25f, 1f)
                        val hNorm = heightNorm(maxR, dimensions.height)
                        val aux = drawFrustumOrCylinder(
                            rBottom = rBotNorm,
                            rTop = rTopNorm,
                            height = hNorm,
                            labelRadius = dimensions.labelRadius,
                            labelSecondary = dimensions.labelSecondaryRadius,
                            labelHeight = dimensions.labelHeight,
                            labelSlant = dimensions.labelSlant,
                            rotateFn = ::rotate,
                            projectFn = ::project,
                            primaryColor = primaryColor,
                            strokeColor = strokeColor,
                            hiddenEdgeColor = hiddenEdgeColor,
                            isDark = isDark
                        )
                        if (showDimensions) {
                            drawAuxDimensions(aux, ::rotate, ::project, accentColor, pendingLabels)
                        }
                    }

                    GeometryShape.CONE -> {
                        val aux = drawConeModel(
                            dimensions = dimensions,
                            rotateFn = ::rotate,
                            projectFn = ::project,
                            primaryColor = primaryColor,
                            strokeColor = strokeColor,
                            hiddenEdgeColor = hiddenEdgeColor,
                            isDark = isDark
                        )
                        if (showDimensions) {
                            drawAuxDimensions(aux, ::rotate, ::project, accentColor, pendingLabels)
                        }
                    }

                    GeometryShape.TORUS -> {
                        val aux = drawTorusModel(
                            dimensions = dimensions,
                            rotateFn = ::rotate,
                            projectFn = ::project,
                            primaryColor = primaryColor,
                            strokeColor = strokeColor,
                            hiddenEdgeColor = hiddenEdgeColor,
                            isDark = isDark
                        )
                        if (showDimensions) {
                            drawAuxDimensions(aux, ::rotate, ::project, accentColor, pendingLabels)
                        }
                    }
                }

                if (showDimensions && pendingLabels.isNotEmpty()) {
                    drawDeClutteredLabels(
                        labels = pendingLabels,
                        shapeCenter = Offset(cx, cy),
                        textMeasurer = textMeasurer,
                        textStyle = labelStyle,
                        bgColor = labelBgColor,
                        borderColor = labelBorderColor
                    )
                }
            }

            // Corner controls: Dimensions toggle & Reset view
            Surface(
                onClick = { showDimensions = !showDimensions },
                shape = RoundedCornerShape(999.dp),
                color = if (showDimensions) colorScheme.primaryContainer else colorScheme.surfaceVariant,
                contentColor = if (showDimensions) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.g3d_toggle_dimensions),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }

            Surface(
                onClick = { resetView() },
                shape = RoundedCornerShape(999.dp),
                color = colorScheme.surfaceVariant.copy(alpha = 0.85f),
                contentColor = colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.g3d_reset_view),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }

            androidx.compose.animation.AnimatedVisibility(
                visible = !hasRotated,
                enter = fadeIn(tween(180)),
                exit = fadeOut(tween(240)),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = colorScheme.surfaceVariant.copy(alpha = 0.72f),
                    contentColor = colorScheme.onSurfaceVariant
                ) {
                    Text(
                        text = stringResource(R.string.g3d_drag_hint),
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
        }
        }

        if (canUnfold) {
            val pct = (unfoldAnim.value * 100f).roundToInt().coerceIn(0, 100)
            val isUnfolded = pct >= 50
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = cardSurface,
                border = BorderStroke(1.dp, cardBorder),
                shadowElevation = 0.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        onClick = {
                            if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            val target = if (isUnfolded) 0f else 1f
                            scope.launch {
                                if (reduceMotion) {
                                    unfoldAnim.snapTo(target)
                                } else {
                                    withContext(FullMotionDurationScale) {
                                        unfoldAnim.animateTo(
                                            targetValue = target,
                                            animationSpec = spring(dampingRatio = 0.86f, stiffness = 240f)
                                        )
                                    }
                                }
                            }
                        },
                        shape = RoundedCornerShape(999.dp),
                        color = if (isUnfolded) colorScheme.primary else colorScheme.primaryContainer,
                        contentColor = if (isUnfolded) colorScheme.onPrimary else colorScheme.onPrimaryContainer
                    ) {
                        Text(
                            text = if (isUnfolded) stringResource(R.string.g3d_fold) else stringResource(R.string.g3d_unfold),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(30.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(colorScheme.surfaceVariant.copy(alpha = if (isDark) 0.72f else 0.88f))
                            .pointerInput(hapticsEnabled) {
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    down.consume()
                                    val w = size.width.toFloat().coerceAtLeast(1f)
                                    scope.launch {
                                        unfoldAnim.stop()
                                        unfoldAnim.snapTo((down.position.x / w).coerceIn(0f, 1f))
                                    }
                                    while (true) {
                                        val ev = awaitPointerEvent(PointerEventPass.Main)
                                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: ev.changes.firstOrNull()
                                        if (ch == null || !ch.pressed) {
                                            ch?.consume()
                                            break
                                        }
                                        ch.consume()
                                        val frac = (ch.position.x / w).coerceIn(0f, 1f)
                                        scope.launch { unfoldAnim.snapTo(frac) }
                                    }
                                    if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            },
                        contentAlignment = Alignment.CenterStart
                    ) {
                        val fillFraction = unfoldAnim.value.coerceIn(0f, 1f)
                        if (fillFraction > 0.005f) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(fillFraction)
                                    .fillMaxHeight()
                                    .background(
                                        color = colorScheme.primary.copy(alpha = 0.72f),
                                        shape = RoundedCornerShape(999.dp)
                                    )
                            )
                        }
                        Text(
                            text = stringResource(R.string.g3d_net_progress, pct),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 11.5.sp,
                                fontFeatureSettings = "tnum"
                            ),
                            color = colorScheme.onSurface,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }
                }
            }
        }
    }
}

fun buildNetUnfoldSnapshot(dimensions: GeometryModelDimensions, unfold: Float): NetUnfoldSnapshot {
    val t = unfold.coerceIn(0f, 1f)
    val net = buildUnfoldedNetGeometry(dimensions, t)
    return NetUnfoldSnapshot(
        shape = dimensions.shape,
        unfoldFraction = t,
        faceCount = net.faces.size,
        yMin = net.yMin,
        yMax = net.yMax,
        maxHorizontalSpan = net.maxHorizontalSpan,
        dimLabelCount = net.dims.count { it.label.isNotBlank() },
        topLidHingeGap = net.topLidHingeGap
    )
}

private data class UnfoldFace(val vertices: List<Vec3>)

private data class UnfoldNetGeometry(
    val faces: List<UnfoldFace>,
    val dims: List<DimOverlaySpec>,
    val yMin: Float,
    val yMax: Float,
    val maxHorizontalSpan: Float,
    val center: Vec3 = Vec3(0f, 0f, 0f),
    val topLidHingeGap: Float = 0f
)

private fun rotateAroundHinge(p: Vec3, origin: Vec3, axis: Vec3, angleRad: Float): Vec3 {
    if (abs(angleRad) < 1e-6f) return p
    val k = axis.normalized()
    val v = p - origin
    val cosT = cos(angleRad)
    val sinT = sin(angleRad)
    val cross = k.cross(v)
    val dot = k.dot(v)
    return origin + v * cosT + cross * sinT + k * (dot * (1f - cosT))
}

private fun foldTriangleOrQuadToPlaneY(
    faceVerts: List<Vec3>,
    hingeA: Vec3,
    hingeB: Vec3,
    targetY: Float,
    baseCenter: Vec3,
    t: Float
): List<Vec3> {
    if (t <= 1e-5f) return faceVerts
    val sample = faceVerts.firstOrNull { (it - hingeA).length() > 1e-4f && (it - hingeB).length() > 1e-4f }
        ?: return faceVerts
    val axis = (hingeB - hingeA).normalized()
    var bestAngle = 0f
    var bestScore = Float.NEGATIVE_INFINITY
    for (dir in listOf(-1f, 1f)) {
        val lo = 0.01f
        val hi = PI.toFloat()
        var bestLocal = 0f
        var bestErr = Float.POSITIVE_INFINITY
        for (i in 0..36) {
            val ang = lo + (hi - lo) * (i / 36f)
            val rot = rotateAroundHinge(sample, hingeA, axis, dir * ang)
            val err = abs(rot.y - targetY)
            if (err < bestErr) {
                bestErr = err
                bestLocal = dir * ang
            }
        }
        var a0 = bestLocal - dir * 0.1f
        var a1 = bestLocal + dir * 0.1f
        repeat(16) {
            val m1 = a0 + (a1 - a0) / 3f
            val m2 = a1 - (a1 - a0) / 3f
            val e1 = abs(rotateAroundHinge(sample, hingeA, axis, m1).y - targetY)
            val e2 = abs(rotateAroundHinge(sample, hingeA, axis, m2).y - targetY)
            if (e1 < e2) a1 = m2 else a0 = m1
        }
        val cand = 0.5f * (a0 + a1)
        val rotCand = rotateAroundHinge(sample, hingeA, axis, cand)
        val distOut = hypot((rotCand.x - baseCenter.x).toDouble(), (rotCand.z - baseCenter.z).toDouble()).toFloat()
        if (abs(rotCand.y - targetY) < 0.02f && distOut > bestScore) {
            bestScore = distOut
            bestAngle = cand
        }
    }
    return faceVerts.map { rotateAroundHinge(it, hingeA, axis, bestAngle * t) }
}

private fun verticalOutwardAxis(hingeA: Vec3, hingeB: Vec3, baseCenter: Vec3): Vec3 {
    val edge = (hingeB - hingeA).normalized()
    val perp = Vec3(-edge.z, 0f, edge.x)
    val mid = (hingeA + hingeB) * 0.5f
    val outward = if ((mid - baseCenter).dot(perp) >= 0f) perp else -perp
    return Vec3(0f, 1f, 0f).cross(outward).normalized()
}

private fun buildUnfoldedNetGeometry(dims: GeometryModelDimensions, t: Float): UnfoldNetGeometry {
    var topLidGap = 0f
    val dimsList = mutableListOf<DimOverlaySpec>()
    val faces: List<UnfoldFace> = when (dims.shape) {
        GeometryShape.CUBE, GeometryShape.BOX -> {
            val (hx, hz, hy) = clampedBoxScalars(dims.a, dims.b, dims.c)
            val b0 = Vec3(-hx, -hy, hz)
            val b1 = Vec3(hx, -hy, hz)
            val b2 = Vec3(hx, -hy, -hz)
            val b3 = Vec3(-hx, -hy, -hz)
            val t0 = Vec3(-hx, hy, hz)
            val t1 = Vec3(hx, hy, hz)
            val t2 = Vec3(hx, hy, -hz)
            val t3 = Vec3(-hx, hy, -hz)
            val baseCenter = Vec3(0f, -hy, 0f)
            val theta = (PI.toFloat() * 0.5f) * t

            fun unfoldWall(verts: List<Vec3>, hA: Vec3, hB: Vec3): List<Vec3> {
                val axis = verticalOutwardAxis(hA, hB, baseCenter)
                return verts.map { rotateAroundHinge(it, hA, axis, theta) }
            }

            val bottom = UnfoldFace(listOf(b3, b2, b1, b0))
            val frontVerts = unfoldWall(listOf(b0, b1, t1, t0), b0, b1)
            val rightVerts = unfoldWall(listOf(b1, b2, t2, t1), b1, b2)
            val leftVerts = unfoldWall(listOf(b3, b0, t0, t3), b3, b0)

            // Hierarchical hinge kinematics for Back + Top lid:
            // Stage 1: rotate Top lid in Back's closed local frame around (t3 -> t2) by +theta;
            // Stage 2: rotate both Back wall and Stage-1 Top lid together around Back's bottom hinge (b2 -> b3) by +theta.
            val backAxis = verticalOutwardAxis(b2, b3, baseCenter)
            val backVerts = listOf(b2, b3, t3, t2).map { rotateAroundHinge(it, b2, backAxis, theta) }
            val topStage1 = listOf(t3, t2, t1, t0).map { rotateAroundHinge(it, t3, backAxis, theta) }
            val topFinal = topStage1.map { rotateAroundHinge(it, b2, backAxis, theta) }
            topLidGap = max((topFinal[0] - backVerts[2]).length(), (topFinal[1] - backVerts[3]).length())

            if (dims.shape == GeometryShape.CUBE) {
                if (dims.labelA.isNotBlank()) {
                    dimsList += DimOverlaySpec(b0, b1, dims.labelA)
                    dimsList += DimOverlaySpec(frontVerts[1], frontVerts[2], dims.labelA)
                }
            } else {
                if (dims.labelA.isNotBlank()) dimsList += DimOverlaySpec(b0, b1, dims.labelA)
                if (dims.labelB.isNotBlank()) dimsList += DimOverlaySpec(b1, b2, dims.labelB)
                if (dims.labelC.isNotBlank()) dimsList += DimOverlaySpec(rightVerts[1], rightVerts[2], dims.labelC)
            }
            listOf(bottom, UnfoldFace(frontVerts), UnfoldFace(rightVerts), UnfoldFace(backVerts), UnfoldFace(leftVerts), UnfoldFace(topFinal))
        }

        GeometryShape.TETRAHEDRON -> {
            val scale = 1.05f
            val hWorld = sqrt(2.0 / 3.0).toFloat() * scale * 1.4f
            val yBot = -hWorld * 0.35f
            val yTop = hWorld * 0.65f
            val rBase = (scale * 1.4f / sqrt(3.0)).toFloat()
            val v0 = Vec3(rBase * cos(0.45f), yBot, rBase * sin(0.45f))
            val v1 = Vec3(rBase * cos(0.45f + (2f * PI.toFloat() / 3f)), yBot, rBase * sin(0.45f + (2f * PI.toFloat() / 3f)))
            val v2 = Vec3(rBase * cos(0.45f + (4f * PI.toFloat() / 3f)), yBot, rBase * sin(0.45f + (4f * PI.toFloat() / 3f)))
            val v3 = Vec3(0f, yTop, 0f)
            val baseCenter = Vec3(0f, yBot, 0f)
            if (dims.labelA.isNotBlank()) dimsList += DimOverlaySpec(v0, v1, dims.labelA)
            listOf(
                UnfoldFace(listOf(v0, v1, v2)),
                UnfoldFace(foldTriangleOrQuadToPlaneY(listOf(v0, v1, v3), v0, v1, yBot, baseCenter, t)),
                UnfoldFace(foldTriangleOrQuadToPlaneY(listOf(v1, v2, v3), v1, v2, yBot, baseCenter, t)),
                UnfoldFace(foldTriangleOrQuadToPlaneY(listOf(v2, v0, v3), v2, v0, yBot, baseCenter, t))
            )
        }

        GeometryShape.PYRAMID -> {
            val n = dims.sidesCount.coerceIn(3, 8)
            val rNorm = radiusNorm(dims.radius, dims.height)
            val hNorm = heightNorm(dims.radius, dims.height)
            val yBase = -hNorm * 0.44f
            val yApex = hNorm * 0.56f
            val base = List(n) { i ->
                val ang = (-PI / 2.0 + 2.0 * PI * i / n + PI / n).toFloat()
                Vec3(rNorm * cos(ang), yBase, rNorm * sin(ang))
            }
            val apex = Vec3(0f, yApex, 0f)
            val baseCenter = Vec3(0f, yBase, 0f)
            if (dims.labelA.isNotBlank()) dimsList += DimOverlaySpec(base[0], base[1], dims.labelA)
            buildList {
                add(UnfoldFace(base))
                for (i in 0 until n) {
                    val a = base[i]
                    val b = base[(i + 1) % n]
                    val tri = foldTriangleOrQuadToPlaneY(listOf(a, b, apex), a, b, yBase, baseCenter, t)
                    add(UnfoldFace(tri))
                    if (i == 0 && dims.labelSlant.isNotBlank()) {
                        dimsList += DimOverlaySpec((a + b) * 0.5f, tri[2], dims.labelSlant, dashed = true)
                    }
                }
            }
        }

        GeometryShape.PRISM -> {
            val n = dims.sidesCount.coerceIn(3, 8)
            val rNorm = radiusNorm(dims.radius, dims.height)
            val hNorm = heightNorm(dims.radius, dims.height)
            val yBot = -hNorm * 0.5f
            val yTop = hNorm * 0.5f
            val bot = List(n) { i ->
                val ang = (-PI / 2.0 + 2.0 * PI * i / n + PI / n).toFloat()
                Vec3(rNorm * cos(ang), yBot, rNorm * sin(ang))
            }
            val top = bot.map { it.copy(y = yTop) }
            val baseCenter = Vec3(0f, yBot, 0f)
            val theta = (PI.toFloat() * 0.5f) * t
            if (dims.labelA.isNotBlank()) dimsList += DimOverlaySpec(bot[0], bot[1], dims.labelA)
            buildList {
                add(UnfoldFace(bot))
                for (i in 0 until n) {
                    val next = (i + 1) % n
                    val axis = verticalOutwardAxis(bot[i], bot[next], baseCenter)
                    val sideVerts = listOf(bot[i], bot[next], top[next], top[i]).map {
                        rotateAroundHinge(it, bot[i], axis, theta)
                    }
                    add(UnfoldFace(sideVerts))
                    if (i == 0) {
                        val topStage1 = top.map { rotateAroundHinge(it, top[0], axis, theta) }
                        val topFinal = topStage1.map { rotateAroundHinge(it, bot[0], axis, theta) }
                        topLidGap = max((topFinal[0] - sideVerts[3]).length(), (topFinal[1] - sideVerts[2]).length())
                        add(UnfoldFace(topFinal))
                        if (dims.labelHeight.isNotBlank()) {
                            dimsList += DimOverlaySpec(sideVerts[1], sideVerts[2], dims.labelHeight)
                        }
                    }
                }
            }
        }

        GeometryShape.CYLINDER -> {
            val r = radiusNorm(dims.radius, dims.height)
            val h = heightNorm(dims.radius, dims.height)
            val yBot = -h * 0.5f
            val yTop = h * 0.5f
            val segs = 24
            val perim = (2.0 * PI * r).toFloat()
            val zTan = r
            val theta = (PI.toFloat() * 0.5f) * t
            val k = (1f - t).coerceIn(0f, 1f)
            val kappa = k / r
            val upH = h * cos(theta)
            val outH = h * sin(theta)

            fun mantlePoint(uNorm: Float, isTop: Boolean): Vec3 {
                val s = (uNorm - 0.5f) * perim
                val a = s * kappa
                val bx = if (kappa < 1e-4f) s else sin(a) / kappa
                val bz = if (kappa < 1e-4f) zTan else zTan - (1f - cos(a)) / kappa
                return if (!isTop) {
                    Vec3(bx, yBot, bz)
                } else {
                    Vec3(bx + sin(a) * outH, yBot + upH, bz + cos(a) * outH)
                }
            }

            // Bottom disc sits cleanly in y = yBot, tangent to mantle at (0, yBot, +r).
            val botPts = List(segs) { i ->
                val ang = (2.0 * PI * i / segs).toFloat()
                Vec3(r * sin(ang), yBot, r * cos(ang))
            }
            // Top disc uses strict 2-stage hinge rotation around tangent (0, yTop, +r) -> (0, yBot, +r), axis +X:
            val topPivot = Vec3(0f, yTop, zTan)
            val botPivot = Vec3(0f, yBot, zTan)
            val xAxis = Vec3(1f, 0f, 0f)
            val topPts = List(segs) { i ->
                val ang = (2.0 * PI * i / segs).toFloat()
                val pClosed = Vec3(r * sin(ang), yTop, r * cos(ang))
                val stage1 = rotateAroundHinge(pClosed, topPivot, xAxis, theta)
                rotateAroundHinge(stage1, botPivot, xAxis, theta)
            }
            if (dims.labelRadius.isNotBlank()) {
                dimsList += DimOverlaySpec(Vec3(0f, yBot, 0f), Vec3(r, yBot, 0f), dims.labelRadius)
            }
            if (dims.labelHeight.isNotBlank()) {
                dimsList += DimOverlaySpec(mantlePoint(1f, false), mantlePoint(1f, true), dims.labelHeight)
            }
            buildList {
                add(UnfoldFace(botPts))
                add(UnfoldFace(topPts))
                for (i in 0 until segs) {
                    val u0 = i / segs.toFloat()
                    val u1 = (i + 1) / segs.toFloat()
                    add(
                        UnfoldFace(
                            listOf(
                                mantlePoint(u0, false),
                                mantlePoint(u1, false),
                                mantlePoint(u1, true),
                                mantlePoint(u0, true)
                            )
                        )
                    )
                }
            }
        }

        GeometryShape.CONE -> {
            val r = radiusNorm(dims.radius, dims.height)
            val h = heightNorm(dims.radius, dims.height)
            val yBase = -h * 0.42f
            val yApex = h * 0.58f
            val slant = hypot(r.toDouble(), h.toDouble()).toFloat()
            val segs = 24
            val tangentPt = Vec3(0f, yBase, r)
            val apexClosed = Vec3(0f, yApex, 0f)
            val apexHingeRad = (PI - atan2(h.toDouble(), r.toDouble())).toFloat()
            val apex = rotateAroundHinge(apexClosed, tangentPt, Vec3(1f, 0f, 0f), apexHingeRad * t)

            val baseDisc = List(segs) { i ->
                val ang = (2.0 * PI * i / segs).toFloat()
                Vec3(r * sin(ang), yBase, r * cos(ang))
            }
            // Geodesic curvature interpolation along tangent (0, yBase, +r):
            // c(0) = -1/r (closed base), c(1) = +1/slant (flat circular sector with arc 2*pi*r / slant).
            val perim = (2.0 * PI * r).toFloat()
            val c = (1f - t) * (-1f / r) + t * (1f / slant.coerceAtLeast(1e-4f))
            fun sectorRimPoint(uNorm: Float): Vec3 {
                val s = (uNorm - 0.5f) * perim
                return if (abs(c) < 1e-4f) {
                    Vec3(s, yBase, r)
                } else {
                    val radiusC = 1f / c
                    val ang = s * c
                    Vec3(sin(ang) * radiusC, yBase, r + (1f - cos(ang)) * radiusC)
                }
            }
            if (dims.labelRadius.isNotBlank()) {
                dimsList += DimOverlaySpec(Vec3(0f, yBase, 0f), Vec3(r, yBase, 0f), dims.labelRadius)
            }
            if (dims.labelSlant.isNotBlank()) {
                dimsList += DimOverlaySpec(sectorRimPoint(1f), apex, dims.labelSlant)
            }
            buildList {
                add(UnfoldFace(baseDisc))
                for (i in 0 until segs) {
                    val p0 = sectorRimPoint(i / segs.toFloat())
                    val p1 = sectorRimPoint((i + 1) / segs.toFloat())
                    add(UnfoldFace(listOf(p0, p1, apex)))
                }
            }
        }

        GeometryShape.FRUSTUM -> {
            val maxR = max(dims.radius, dims.secondaryRadius).coerceAtLeast(1e-6)
            val rBot = radiusNorm(maxR, dims.height) * (dims.radius / maxR).toFloat().coerceIn(0.25f, 1f)
            val rTop = radiusNorm(maxR, dims.height) * (dims.secondaryRadius / maxR).toFloat().coerceIn(0.25f, 1f)
            val h = heightNorm(maxR, dims.height)
            val yBot = -h * 0.5f
            val slant = hypot((rBot - rTop).toDouble(), h.toDouble()).toFloat().coerceAtLeast(1e-4f)
            val segs = 24

            // Bottom circular base stays in y = yBot, tangent to the lateral annular strip at (0, yBot, +rBot)
            val botDisc = List(segs) { i ->
                val ang = (2.0 * PI * i / segs).toFloat()
                Vec3(rBot * sin(ang), yBot, rBot * cos(ang))
            }

            // Geodesic curvature interpolation along bottom arc of length 2*pi*rBot:
            // c(0) = -1/rBot (closed circle), c(1) = (rBot - rTop) / (rBot * slant) (flat annular sector)
            val perimBot = (2.0 * PI * rBot).toFloat()
            val cTarget = (rBot - rTop) / (rBot * slant)
            val c = (1f - t) * (-1f / rBot) + t * cTarget

            // Generator elevation angle above +Z: alpha0 = atan2(h, rTop - rBot) -> 0 as t -> 1
            val alpha0 = atan2(h.toDouble(), (rTop - rBot).toDouble()).toFloat()
            val alpha = alpha0 * (1f - t)
            val radialProj = slant * cos(alpha)
            val vertProj = slant * sin(alpha)

            fun frustumPoint(uNorm: Float, isTopEdge: Boolean): Vec3 {
                val s = (uNorm - 0.5f) * perimBot
                val ang = s * c
                val bx: Float
                val bz: Float
                if (abs(c) < 1e-4f) {
                    bx = s
                    bz = rBot
                } else {
                    val radC = 1f / c
                    bx = sin(ang) * radC
                    bz = rBot + (1f - cos(ang)) * radC
                }
                if (!isTopEdge) return Vec3(bx, yBot, bz)
                val nx = -sin(ang)
                val nz = cos(ang)
                return Vec3(bx + radialProj * nx, yBot + vertProj, bz + radialProj * nz)
            }

            // Top circular base hinged tangentially at frustumPoint(0.5f, isTopEdge = true)
            val topHinge = frustumPoint(0.5f, isTopEdge = true)
            val xAxis = Vec3(1f, 0f, 0f)
            val topFlipAngle = PI.toFloat() * t
            val topDisc = List(segs) { i ->
                val psi = (2.0 * PI * i / segs).toFloat()
                val localClosed = topHinge + Vec3(rTop * sin(psi), 0f, rTop * (cos(psi) - 1f))
                rotateAroundHinge(localClosed, topHinge, xAxis, topFlipAngle)
            }
            topLidGap = (topDisc[0] - topHinge).length()

            if (dims.labelRadius.isNotBlank()) {
                dimsList += DimOverlaySpec(Vec3(0f, yBot, 0f), Vec3(rBot, yBot, 0f), dims.labelRadius)
            }
            if (dims.labelSecondaryRadius.isNotBlank()) {
                val topCenter = rotateAroundHinge(topHinge + Vec3(0f, 0f, -rTop), topHinge, xAxis, topFlipAngle)
                dimsList += DimOverlaySpec(topCenter, topHinge, dims.labelSecondaryRadius)
            }
            if (dims.labelSlant.isNotBlank()) {
                dimsList += DimOverlaySpec(frustumPoint(1f, false), frustumPoint(1f, true), dims.labelSlant)
            }

            buildList {
                add(UnfoldFace(botDisc))
                add(UnfoldFace(topDisc))
                for (i in 0 until segs) {
                    val u0 = i / segs.toFloat()
                    val u1 = (i + 1) / segs.toFloat()
                    add(
                        UnfoldFace(
                            listOf(
                                frustumPoint(u0, false),
                                frustumPoint(u1, false),
                                frustumPoint(u1, true),
                                frustumPoint(u0, true)
                            )
                        )
                    )
                }
            }
        }

        else -> emptyList()
    }

    var yMin = Float.POSITIVE_INFINITY
    var yMax = Float.NEGATIVE_INFINITY
    var xMin = Float.POSITIVE_INFINITY
    var xMax = Float.NEGATIVE_INFINITY
    var zMin = Float.POSITIVE_INFINITY
    var zMax = Float.NEGATIVE_INFINITY
    faces.forEach { poly ->
        poly.vertices.forEach { v ->
            if (v.y < yMin) yMin = v.y
            if (v.y > yMax) yMax = v.y
            if (v.x < xMin) xMin = v.x
            if (v.x > xMax) xMax = v.x
            if (v.z < zMin) zMin = v.z
            if (v.z > zMax) zMax = v.z
        }
    }
    val centerVec = if (xMin.isFinite()) {
        Vec3((xMin + xMax) * 0.5f, (yMin + yMax) * 0.5f, (zMin + zMax) * 0.5f)
    } else Vec3(0f, 0f, 0f)
    return UnfoldNetGeometry(
        faces = faces,
        dims = dimsList,
        yMin = if (yMin.isFinite()) yMin else 0f,
        yMax = if (yMax.isFinite()) yMax else 0f,
        maxHorizontalSpan = if (xMin.isFinite()) max(xMax - xMin, zMax - zMin) else 0f,
        center = centerVec,
        topLidHingeGap = topLidGap
    )
}

private fun DrawScope.drawUnfoldedNetPolygons(
    polygons: List<UnfoldFace>,
    rotateFn: (Vec3) -> Vec3,
    projectFn: (Vec3) -> Offset,
    primaryColor: Color,
    strokeColor: Color,
    isDark: Boolean
) {
    if (polygons.isEmpty()) return
    val lightDir = Vec3(-0.35f, 0.65f, 0.72f).normalized()
    val sorted = polygons.map { poly ->
        val rot = poly.vertices.map(rotateFn)
        val avgZ = rot.map { it.z }.average().toFloat()
        val n = if (rot.size >= 3) (rot[1] - rot[0]).cross(rot[2] - rot[0]).normalized() else Vec3(0f, 1f, 0f)
        val dot = abs(n.dot(lightDir)).coerceIn(0.15f, 1f)
        Triple(rot.map(projectFn), avgZ, dot)
    }.sortedBy { it.second }

    val path = Path()
    val outlineStroke = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
    val edgeColor = strokeColor.copy(alpha = 0.82f)
    sorted.forEach { (pts, _, light) ->
        if (pts.size < 3) return@forEach
        path.reset()
        path.moveTo(pts[0].x, pts[0].y)
        for (i in 1 until pts.size) path.lineTo(pts[i].x, pts[i].y)
        path.close()
        val fillAlpha = (if (isDark) 0.22f else 0.14f) + light * 0.22f
        drawPath(path, color = primaryColor.copy(alpha = fillAlpha), style = Fill)
        drawPath(path, color = edgeColor, style = outlineStroke)
    }
}

private data class PolyhedronMesh(
    val vertices: List<Vec3>,
    val faces: List<PolyFace>,
    val auxDims: List<DimOverlaySpec>
)

private fun clampedBoxScalars(a: Double, b: Double, c: Double): Triple<Float, Float, Float> {
    val safeA = a.coerceAtLeast(1e-6)
    val safeB = b.coerceAtLeast(1e-6)
    val safeC = c.coerceAtLeast(1e-6)
    val maxVal = maxOf(safeA, safeB, safeC)
    val ra = (safeA / maxVal).toFloat().coerceIn(0.28f, 1f)
    val rb = (safeB / maxVal).toFloat().coerceIn(0.28f, 1f)
    val rc = (safeC / maxVal).toFloat().coerceIn(0.28f, 1f)
    val targetHalf = 1.0f
    return Triple(ra * targetHalf, rb * targetHalf, rc * targetHalf)
}

private fun radiusNorm(r: Double, h: Double): Float {
    val safeR = r.coerceAtLeast(1e-6)
    val safeH = h.coerceAtLeast(1e-6)
    val ratio = (safeR * 2.0 / safeH).coerceIn(0.28, 3.5)
    return (0.95f * (ratio / max(1.0, ratio))).toFloat().coerceIn(0.32f, 0.96f)
}

private fun heightNorm(r: Double, h: Double): Float {
    val safeR = r.coerceAtLeast(1e-6)
    val safeH = h.coerceAtLeast(1e-6)
    val ratio = (safeH / (2.0 * safeR)).coerceIn(0.28, 3.5)
    return (1.65f * (ratio / max(1.0, ratio))).toFloat().coerceIn(0.48f, 1.65f)
}

private fun buildPolyhedronMesh(dims: GeometryModelDimensions): PolyhedronMesh {
    fun buildFace(idx: IntArray): PolyFace {
        val keys = List(idx.size) { i -> edgeKey(idx[i], idx[(i + 1) % idx.size]) }
        return PolyFace(idx, keys)
    }

    return when (dims.shape) {
        GeometryShape.CUBE, GeometryShape.BOX -> {
            val (hx, hz, hy) = clampedBoxScalars(dims.a, dims.b, dims.c)
            // Bottom: 0..3 (-y), Top: 4..7 (+y)
            val verts = listOf(
                Vec3(-hx, -hy, hz),   // 0 front-left-bottom
                Vec3(hx, -hy, hz),    // 1 front-right-bottom
                Vec3(hx, -hy, -hz),   // 2 back-right-bottom
                Vec3(-hx, -hy, -hz),  // 3 back-left-bottom
                Vec3(-hx, hy, hz),    // 4 front-left-top
                Vec3(hx, hy, hz),     // 5 front-right-top
                Vec3(hx, hy, -hz),    // 6 back-right-top
                Vec3(-hx, hy, -hz)    // 7 back-left-top
            )
            // Outward CCW faces
            val faces = listOf(
                buildFace(intArrayOf(0, 1, 5, 4)), // front +z
                buildFace(intArrayOf(1, 2, 6, 5)), // right +x
                buildFace(intArrayOf(2, 3, 7, 6)), // back -z
                buildFace(intArrayOf(3, 0, 4, 7)), // left -x
                buildFace(intArrayOf(4, 5, 6, 7)), // top +y
                buildFace(intArrayOf(3, 2, 1, 0))  // bottom -y
            )
            val aux = if (dims.shape == GeometryShape.CUBE) {
                listOf(
                    DimOverlaySpec(verts[0], verts[1], dims.labelA),
                    DimOverlaySpec(verts[0], verts[6], dims.labelDiagonal, dashed = true)
                )
            } else {
                listOf(
                    DimOverlaySpec(verts[0], verts[1], dims.labelA),
                    DimOverlaySpec(verts[1], verts[2], dims.labelB),
                    DimOverlaySpec(verts[1], verts[5], dims.labelC),
                    DimOverlaySpec(verts[0], verts[6], dims.labelDiagonal, dashed = true)
                )
            }
            PolyhedronMesh(verts, faces, aux)
        }

        GeometryShape.PYRAMID -> {
            val n = dims.sidesCount.coerceIn(3, 8)
            val rNorm = radiusNorm(dims.radius, dims.height)
            val hNorm = heightNorm(dims.radius, dims.height)
            val yBase = -hNorm * 0.44f
            val yApex = hNorm * 0.56f
            val baseVerts = List(n) { i ->
                val ang = (-PI / 2.0 + 2.0 * PI * i / n + PI / n).toFloat()
                Vec3(rNorm * cos(ang), yBase, rNorm * sin(ang))
            }
            val apex = Vec3(0f, yApex, 0f)
            val verts = baseVerts + apex
            val apexIdx = n
            val faces = mutableListOf<PolyFace>()
            // Side triangles (ensure CCW outward: reverse if needed by testing dot with centroid)
            for (i in 0 until n) {
                val next = (i + 1) % n
                faces += orientOutwardFace(verts, intArrayOf(i, next, apexIdx)) { buildFace(it) }
            }
            // Base polygon (downward normal -Y)
            faces += orientOutwardFace(verts, IntArray(n) { i -> n - 1 - i }) { buildFace(it) }

            val baseMid01 = (verts[0] + verts[1]) * 0.5f
            val aux = listOf(
                DimOverlaySpec(Vec3(0f, yBase, 0f), apex, dims.labelHeight, dashed = true),
                DimOverlaySpec(verts[0], verts[1], dims.labelA),
                DimOverlaySpec(baseMid01, apex, dims.labelSlant, dashed = true)
            )
            PolyhedronMesh(verts, faces, aux)
        }

        GeometryShape.PRISM -> {
            val n = dims.sidesCount.coerceIn(3, 8)
            val rNorm = radiusNorm(dims.radius, dims.height)
            val hNorm = heightNorm(dims.radius, dims.height)
            val yBot = -hNorm * 0.5f
            val yTop = hNorm * 0.5f
            val bot = List(n) { i ->
                val ang = (-PI / 2.0 + 2.0 * PI * i / n + PI / n).toFloat()
                Vec3(rNorm * cos(ang), yBot, rNorm * sin(ang))
            }
            val top = bot.map { it.copy(y = yTop) }
            val verts = bot + top
            val faces = mutableListOf<PolyFace>()
            for (i in 0 until n) {
                val next = (i + 1) % n
                faces += orientOutwardFace(verts, intArrayOf(i, next, n + next, n + i)) { buildFace(it) }
            }
            faces += orientOutwardFace(verts, IntArray(n) { i -> n - 1 - i }) { buildFace(it) }
            faces += orientOutwardFace(verts, IntArray(n) { i -> n + i }) { buildFace(it) }

            val aux = listOf(
                DimOverlaySpec(verts[0], verts[1], dims.labelA),
                DimOverlaySpec(verts[1], verts[n + 1], dims.labelHeight)
            )
            PolyhedronMesh(verts, faces, aux)
        }

        GeometryShape.TETRAHEDRON -> {
            val scale = 1.05f
            val hWorld = sqrt(2.0 / 3.0).toFloat() * scale * 1.4f
            val yBot = -hWorld * 0.35f
            val yTop = hWorld * 0.65f
            val rBase = (scale * 1.4f / sqrt(3.0)).toFloat()
            val v0 = Vec3(rBase * cos(0.45f), yBot, rBase * sin(0.45f))
            val v1 = Vec3(rBase * cos(0.45f + (2f * PI.toFloat() / 3f)), yBot, rBase * sin(0.45f + (2f * PI.toFloat() / 3f)))
            val v2 = Vec3(rBase * cos(0.45f + (4f * PI.toFloat() / 3f)), yBot, rBase * sin(0.45f + (4f * PI.toFloat() / 3f)))
            val v3 = Vec3(0f, yTop, 0f)
            val verts = listOf(v0, v1, v2, v3)
            val faces = listOf(
                orientOutwardFace(verts, intArrayOf(0, 1, 2)) { buildFace(it) },
                orientOutwardFace(verts, intArrayOf(0, 1, 3)) { buildFace(it) },
                orientOutwardFace(verts, intArrayOf(1, 2, 3)) { buildFace(it) },
                orientOutwardFace(verts, intArrayOf(2, 0, 3)) { buildFace(it) }
            )
            val aux = listOf(
                DimOverlaySpec(v0, v1, dims.labelA),
                DimOverlaySpec(Vec3(0f, yBot, 0f), v3, dims.labelHeight, dashed = true)
            )
            PolyhedronMesh(verts, faces, aux)
        }

        else -> PolyhedronMesh(emptyList(), emptyList(), emptyList())
    }
}

private fun orientOutwardFace(
    verts: List<Vec3>,
    idx: IntArray,
    build: (IntArray) -> PolyFace
): PolyFace {
    val centroid = idx.fold(Vec3(0f, 0f, 0f)) { acc, i -> acc + verts[i] } * (1f / idx.size)
    val n = (verts[idx[1]] - verts[idx[0]]).cross(verts[idx[2]] - verts[idx[0]])
    val oriented = if (n.dot(centroid) >= 0f) idx else idx.reversedArray()
    return build(oriented)
}

private fun DrawScope.drawPolyhedron(
    vertices: List<Vec3>,
    faces: List<PolyFace>,
    rotateFn: (Vec3) -> Vec3,
    projectFn: (Vec3) -> Offset,
    primaryColor: Color,
    strokeColor: Color,
    hiddenEdgeColor: Color,
    isDark: Boolean
) {
    if (vertices.isEmpty()) return
    val rotVerts = vertices.map(rotateFn)
    val projVerts = rotVerts.map(projectFn)
    val lightDir = Vec3(-0.35f, 0.65f, 0.72f).normalized()

    data class FaceState(
        val face: PolyFace,
        val isFront: Boolean,
        val depthZ: Float,
        val intensity: Float
    )

    val faceStates = faces.map { face ->
        val p0 = rotVerts[face.indices[0]]
        val p1 = rotVerts[face.indices[1]]
        val p2 = rotVerts[face.indices[2]]
        val n = (p1 - p0).cross(p2 - p0).normalized()
        var avgZ = 0f
        for (idx in face.indices) avgZ += rotVerts[idx].z
        avgZ /= face.indices.size.toFloat()
        val isFront = n.z > 0f
        val lambert = ((n.dot(lightDir) + 0.35f) / 1.35f).coerceIn(0f, 1f)
        FaceState(face, isFront, avgZ, lambert)
    }

    // Track edge front-visibility (visible if at least one adjacent face points toward viewer)
    val edgeFrontMap = HashMap<Long, Pair<Int, Int>>()
    val edgeVisible = HashMap<Long, Boolean>()
    faceStates.forEach { state ->
        val count = state.face.indices.size
        for (i in 0 until count) {
            val a = state.face.indices[i]
            val b = state.face.indices[(i + 1) % count]
            val k = edgeKey(a, b)
            edgeFrontMap[k] = a to b
            if (state.isFront) edgeVisible[k] = true else edgeVisible.putIfAbsent(k, false)
        }
    }

    // Painter's fill back-to-front
    val path = Path()
    faceStates.sortedBy { it.depthZ }.forEach { state ->
        path.reset()
        val first = projVerts[state.face.indices[0]]
        path.moveTo(first.x, first.y)
        for (k in 1 until state.face.indices.size) {
            val pt = projVerts[state.face.indices[k]]
            path.lineTo(pt.x, pt.y)
        }
        path.close()
        val alpha = if (state.isFront) {
            val base = if (isDark) 0.14f else 0.10f
            base + 0.14f * state.intensity
        } else {
            if (isDark) 0.04f else 0.03f
        }
        drawPath(path = path, color = primaryColor.copy(alpha = alpha), style = Fill)
    }

    val dashEffect = DASH_10_8
    val hiddenWidth = 1.35.dp.toPx()
    val visibleWidth = 2.05.dp.toPx()

    // Draw hidden rear edges first
    edgeFrontMap.forEach { (key, pair) ->
        if (edgeVisible[key] != true) {
            drawLine(
                color = hiddenEdgeColor,
                start = projVerts[pair.first],
                end = projVerts[pair.second],
                strokeWidth = hiddenWidth,
                cap = StrokeCap.Round,
                pathEffect = dashEffect
            )
        }
    }
    // Draw visible front edges crisp on top
    edgeFrontMap.forEach { (key, pair) ->
        if (edgeVisible[key] == true) {
            drawLine(
                color = strokeColor,
                start = projVerts[pair.first],
                end = projVerts[pair.second],
                strokeWidth = visibleWidth,
                cap = StrokeCap.Round
            )
        }
    }
}

private fun DrawScope.drawSphereModel(
    dimensions: GeometryModelDimensions,
    centerScreen: Offset,
    scale: Float,
    rotateFn: (Vec3) -> Vec3,
    projectFn: (Vec3) -> Offset,
    primaryColor: Color,
    strokeColor: Color,
    hiddenEdgeColor: Color,
    isDark: Boolean
): List<DimOverlaySpec> {
    val rWorld = 0.92f
    val radiusScreen = max((projectFn(rotateFn(Vec3(rWorld, 0f, 0f))) - centerScreen).getDistance(), scale * rWorld * 1.01f)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color.White.copy(alpha = if (isDark) 0.22f else 0.55f),
                primaryColor.copy(alpha = if (isDark) 0.28f else 0.18f),
                primaryColor.copy(alpha = if (isDark) 0.10f else 0.06f)
            ),
            center = Offset(centerScreen.x - radiusScreen * 0.28f, centerScreen.y - radiusScreen * 0.28f),
            radius = radiusScreen * 1.3f
        ),
        radius = radiusScreen,
        center = centerScreen
    )

    val dash = DASH_9_7
    // Equator & two orthogonal meridian rings
    listOf<(Float, Float) -> Vec3>(
        { c, s -> Vec3(rWorld * c, 0f, rWorld * s) },
        { c, s -> Vec3(rWorld * c, rWorld * s, 0f) },
        { c, s -> Vec3(0f, rWorld * s, rWorld * c) }
    ).forEach { ringFn ->
        for (i in 0 until 24) {
            val next = (i + 1) % 24
            val p1 = rotateFn(ringFn(RING_COS_24[i], RING_SIN_24[i]))
            val p2 = rotateFn(ringFn(RING_COS_24[next], RING_SIN_24[next]))
            val isFront = (p1.z + p2.z) * 0.5f >= 0f
            drawLine(
                color = if (isFront) strokeColor.copy(alpha = 0.72f) else hiddenEdgeColor,
                start = projectFn(p1),
                end = projectFn(p2),
                strokeWidth = if (isFront) 1.5.dp.toPx() else 1.15.dp.toPx(),
                pathEffect = if (isFront) null else dash
            )
        }
    }

    drawCircle(
        color = strokeColor,
        radius = radiusScreen,
        center = centerScreen,
        style = Stroke(width = 2.0.dp.toPx())
    )

    return listOf(
        DimOverlaySpec(Vec3(0f, 0f, 0f), Vec3(rWorld, 0f, 0f), dimensions.labelRadius, dashed = false)
    )
}

private fun DrawScope.drawFrustumOrCylinder(
    rBottom: Float,
    rTop: Float,
    height: Float,
    labelRadius: String,
    labelSecondary: String,
    labelHeight: String,
    labelSlant: String,
    rotateFn: (Vec3) -> Vec3,
    projectFn: (Vec3) -> Offset,
    primaryColor: Color,
    strokeColor: Color,
    hiddenEdgeColor: Color,
    isDark: Boolean
): List<DimOverlaySpec> {
    val yBot = -height * 0.5f
    val yTop = height * 0.5f

    val botRot = Array(24) { i -> rotateFn(Vec3(rBottom * RING_COS_24[i], yBot, rBottom * RING_SIN_24[i])) }
    val topRot = Array(24) { i -> rotateFn(Vec3(rTop * RING_COS_24[i], yTop, rTop * RING_SIN_24[i])) }
    val botProj = Array(24) { i -> projectFn(botRot[i]) }
    val topProj = Array(24) { i -> projectFn(topRot[i]) }

    val topNormal = rotateFn(Vec3(0f, 1f, 0f))
    val botNormal = rotateFn(Vec3(0f, -1f, 0f))
    val topFaceFront = topNormal.z > 0f
    val botFaceFront = botNormal.z > 0f

    // Painter-sorted side panels
    val light = Vec3(-0.35f, 0.65f, 0.72f).normalized()
    data class Quad(val i: Int, val next: Int, val z: Float, val front: Boolean, val l: Float)
    val quads = List(24) { i ->
        val next = (i + 1) % 24
        val avgZ = (botRot[i].z + botRot[next].z + topRot[i].z + topRot[next].z) * 0.25f
        val midN = ((botRot[i] - rotateFn(Vec3(0f, yBot, 0f))) + (botRot[next] - rotateFn(Vec3(0f, yBot, 0f)))).normalized()
        val isFront = midN.z >= -0.05f
        val lambert = ((midN.dot(light) + 0.35f) / 1.35f).coerceIn(0f, 1f)
        Quad(i, next, avgZ, isFront, lambert)
    }.sortedBy { it.z }

    val qPath = Path()
    quads.forEach { q ->
        qPath.reset()
        qPath.moveTo(botProj[q.i].x, botProj[q.i].y)
        qPath.lineTo(botProj[q.next].x, botProj[q.next].y)
        qPath.lineTo(topProj[q.next].x, topProj[q.next].y)
        qPath.lineTo(topProj[q.i].x, topProj[q.i].y)
        qPath.close()
        val alpha = if (q.front) {
            (if (isDark) 0.11f else 0.08f) + 0.13f * q.l
        } else {
            if (isDark) 0.03f else 0.025f
        }
        drawPath(qPath, primaryColor.copy(alpha = alpha))
    }

    // Soft top/bottom ellipse fills
    val capPath = Path()
    fun fillCap(pts: Array<Offset>, front: Boolean) {
        capPath.reset()
        capPath.moveTo(pts[0].x, pts[0].y)
        for (i in 1 until 24) capPath.lineTo(pts[i].x, pts[i].y)
        capPath.close()
        drawPath(capPath, primaryColor.copy(alpha = if (front) (if (isDark) 0.22f else 0.16f) else 0.04f))
    }
    fillCap(topProj, topFaceFront)
    fillCap(botProj, botFaceFront)

    val dash = DASH_9_7
    val visW = 2.0.dp.toPx()
    val hidW = 1.35.dp.toPx()
    val botCenterZ = rotateFn(Vec3(0f, yBot, 0f)).z
    val topCenterZ = rotateFn(Vec3(0f, yTop, 0f)).z

    for (i in 0 until 24) {
        val next = (i + 1) % 24
        val topVis = topFaceFront || ((topRot[i].z + topRot[next].z) * 0.5f >= topCenterZ)
        val botVis = botFaceFront || ((botRot[i].z + botRot[next].z) * 0.5f >= botCenterZ)
        drawLine(
            color = if (topVis) strokeColor else hiddenEdgeColor,
            start = topProj[i],
            end = topProj[next],
            strokeWidth = if (topVis) visW else hidW,
            cap = StrokeCap.Round,
            pathEffect = if (topVis) null else dash
        )
        drawLine(
            color = if (botVis) strokeColor else hiddenEdgeColor,
            start = botProj[i],
            end = botProj[next],
            strokeWidth = if (botVis) visW else hidW,
            cap = StrokeCap.Round,
            pathEffect = if (botVis) null else dash
        )
    }

    // Silhouette extreme tangent lines in screen X
    var leftIdx = 0
    var rightIdx = 0
    for (i in 1 until 24) {
        if (botProj[i].x < botProj[leftIdx].x) leftIdx = i
        if (botProj[i].x > botProj[rightIdx].x) rightIdx = i
    }
    drawLine(strokeColor, botProj[leftIdx], topProj[leftIdx], strokeWidth = visW, cap = StrokeCap.Round)
    drawLine(strokeColor, botProj[rightIdx], topProj[rightIdx], strokeWidth = visW, cap = StrokeCap.Round)

    val aux = mutableListOf<DimOverlaySpec>()
    if (labelHeight.isNotBlank()) {
        aux += DimOverlaySpec(Vec3(0f, yBot, 0f), Vec3(0f, yTop, 0f), labelHeight, dashed = true)
    }
    if (labelRadius.isNotBlank()) {
        aux += DimOverlaySpec(Vec3(0f, yBot, 0f), Vec3(rBottom, yBot, 0f), labelRadius, dashed = false)
    }
    if (labelSecondary.isNotBlank()) {
        aux += DimOverlaySpec(Vec3(0f, yTop, 0f), Vec3(rTop, yTop, 0f), labelSecondary, dashed = false)
    }
    if (labelSlant.isNotBlank()) {
        aux += DimOverlaySpec(Vec3(-rBottom, yBot, 0f), Vec3(-rTop, yTop, 0f), labelSlant, dashed = false)
    }
    return aux
}

private fun DrawScope.drawConeModel(
    dimensions: GeometryModelDimensions,
    rotateFn: (Vec3) -> Vec3,
    projectFn: (Vec3) -> Offset,
    primaryColor: Color,
    strokeColor: Color,
    hiddenEdgeColor: Color,
    isDark: Boolean
): List<DimOverlaySpec> {
    val rNorm = radiusNorm(dimensions.radius, dimensions.height)
    val hNorm = heightNorm(dimensions.radius, dimensions.height)
    val yBot = -hNorm * 0.44f
    val yApex = hNorm * 0.56f

    val botRot = Array(24) { i -> rotateFn(Vec3(rNorm * RING_COS_24[i], yBot, rNorm * RING_SIN_24[i])) }
    val botProj = Array(24) { i -> projectFn(botRot[i]) }
    val apexRot = rotateFn(Vec3(0f, yApex, 0f))
    val apexProj = projectFn(apexRot)
    val botNormalZ = rotateFn(Vec3(0f, -1f, 0f)).z
    val botFaceFront = botNormalZ > 0f
    val light = Vec3(-0.35f, 0.65f, 0.72f).normalized()

    data class Tri(val i: Int, val next: Int, val z: Float, val front: Boolean, val l: Float)
    val tris = List(24) { i ->
        val next = (i + 1) % 24
        val avgZ = (botRot[i].z + botRot[next].z + apexRot.z) / 3f
        val n = (botRot[next] - botRot[i]).cross(apexRot - botRot[i]).normalized()
        val lambert = ((n.dot(light) + 0.35f) / 1.35f).coerceIn(0f, 1f)
        Tri(i, next, avgZ, n.z >= -0.05f, lambert)
    }.sortedBy { it.z }

    val tPath = Path()
    tris.forEach { t ->
        tPath.reset()
        tPath.moveTo(botProj[t.i].x, botProj[t.i].y)
        tPath.lineTo(botProj[t.next].x, botProj[t.next].y)
        tPath.lineTo(apexProj.x, apexProj.y)
        tPath.close()
        val alpha = if (t.front) (if (isDark) 0.11f else 0.08f) + 0.14f * t.l else 0.03f
        drawPath(tPath, primaryColor.copy(alpha = alpha))
    }

    val dash = DASH_9_7
    val visW = 2.0.dp.toPx()
    val hidW = 1.35.dp.toPx()
    val botCenterZ = rotateFn(Vec3(0f, yBot, 0f)).z

    for (i in 0 until 24) {
        val next = (i + 1) % 24
        val vis = botFaceFront || ((botRot[i].z + botRot[next].z) * 0.5f >= botCenterZ)
        drawLine(
            color = if (vis) strokeColor else hiddenEdgeColor,
            start = botProj[i],
            end = botProj[next],
            strokeWidth = if (vis) visW else hidW,
            cap = StrokeCap.Round,
            pathEffect = if (vis) null else dash
        )
    }

    // Exact tangent silhouette rays from apex to base ring (extremal angular directions wrt apex->base)
    var leftIdx = 0
    var rightIdx = 0
    var bestMinAngle = Float.MAX_VALUE
    var bestMaxAngle = -Float.MAX_VALUE
    for (i in 0 until 24) {
        val dir = botProj[i] - apexProj
        val ang = kotlin.math.atan2(dir.y, dir.x)
        if (ang < bestMinAngle) { bestMinAngle = ang; leftIdx = i }
        if (ang > bestMaxAngle) { bestMaxAngle = ang; rightIdx = i }
    }
    drawLine(strokeColor, apexProj, botProj[leftIdx], strokeWidth = visW, cap = StrokeCap.Round)
    drawLine(strokeColor, apexProj, botProj[rightIdx], strokeWidth = visW, cap = StrokeCap.Round)

    return listOf(
        DimOverlaySpec(Vec3(0f, yBot, 0f), Vec3(0f, yApex, 0f), dimensions.labelHeight, dashed = true),
        DimOverlaySpec(Vec3(0f, yBot, 0f), Vec3(rNorm, yBot, 0f), dimensions.labelRadius, dashed = false),
        DimOverlaySpec(Vec3(-rNorm, yBot, 0f), Vec3(0f, yApex, 0f), dimensions.labelSlant, dashed = false)
    )
}

private fun DrawScope.drawTorusModel(
    dimensions: GeometryModelDimensions,
    rotateFn: (Vec3) -> Vec3,
    projectFn: (Vec3) -> Offset,
    primaryColor: Color,
    strokeColor: Color,
    hiddenEdgeColor: Color,
    isDark: Boolean
): List<DimOverlaySpec> {
    val bigR = 0.84f
    val ratio = (dimensions.secondaryRadius / dimensions.radius.coerceAtLeast(1e-6)).toFloat()
    val smallR = (bigR * ratio).coerceIn(0.16f, 0.42f)

    val majN = 20
    val minN = 12
    val ptsRot = Array(majN) { i ->
        val theta = (2.0 * PI * i / majN).toFloat()
        val ct = cos(theta)
        val st = sin(theta)
        Array(minN) { j ->
            val phi = (2.0 * PI * j / minN).toFloat()
            val cp = cos(phi)
            val sp = sin(phi)
            val r = bigR + smallR * cp
            rotateFn(Vec3(r * ct, smallR * sp, r * st))
        }
    }
    val ptsProj = Array(majN) { i -> Array(minN) { j -> projectFn(ptsRot[i][j]) } }
    val light = Vec3(-0.35f, 0.65f, 0.72f).normalized()

    data class TorusQuad(val i: Int, val j: Int, val z: Float, val front: Boolean, val l: Float)
    val quads = ArrayList<TorusQuad>(majN * minN)
    for (i in 0 until majN) {
        val ni = (i + 1) % majN
        for (j in 0 until minN) {
            val nj = (j + 1) % minN
            val p0 = ptsRot[i][j]
            val p1 = ptsRot[ni][j]
            val p2 = ptsRot[ni][nj]
            val p3 = ptsRot[i][nj]
            val z = (p0.z + p1.z + p2.z + p3.z) * 0.25f
            val n = (p1 - p0).cross(p3 - p0).normalized()
            val lambert = ((n.dot(light) + 0.35f) / 1.35f).coerceIn(0f, 1f)
            quads += TorusQuad(i, j, z, n.z >= 0f, lambert)
        }
    }
    quads.sortBy { it.z }

    val qPath = Path()
    val strokeW = 1.15.dp.toPx()
    quads.forEach { q ->
        val ni = (q.i + 1) % majN
        val nj = (q.j + 1) % minN
        qPath.reset()
        qPath.moveTo(ptsProj[q.i][q.j].x, ptsProj[q.i][q.j].y)
        qPath.lineTo(ptsProj[ni][q.j].x, ptsProj[ni][q.j].y)
        qPath.lineTo(ptsProj[ni][nj].x, ptsProj[ni][nj].y)
        qPath.lineTo(ptsProj[q.i][nj].x, ptsProj[q.i][nj].y)
        qPath.close()
        val alpha = if (q.front) (if (isDark) 0.14f else 0.10f) + 0.15f * q.l else 0.03f
        drawPath(qPath, primaryColor.copy(alpha = alpha))
        if (q.front) {
            drawLine(strokeColor.copy(alpha = 0.55f), ptsProj[q.i][q.j], ptsProj[ni][q.j], strokeWidth = strokeW)
            drawLine(strokeColor.copy(alpha = 0.35f), ptsProj[q.i][q.j], ptsProj[q.i][nj], strokeWidth = strokeW * 0.85f)
        } else {
            drawLine(hiddenEdgeColor.copy(alpha = 0.22f), ptsProj[q.i][q.j], ptsProj[ni][q.j], strokeWidth = strokeW * 0.7f)
        }
    }

    return listOf(
        DimOverlaySpec(Vec3(0f, 0f, 0f), Vec3(bigR, 0f, 0f), dimensions.labelRadius, dashed = false),
        DimOverlaySpec(Vec3(bigR, 0f, 0f), Vec3(bigR, smallR, 0f), dimensions.labelSecondaryRadius, dashed = false)
    )
}

private fun DrawScope.drawAuxDimensions(
    specs: List<DimOverlaySpec>,
    rotateFn: (Vec3) -> Vec3,
    projectFn: (Vec3) -> Offset,
    accentColor: Color,
    outLabels: MutableList<Pair<Offset, String>>
) {
    val dash = DASH_8_6
    val lineWidth = 2.0.dp.toPx()
    specs.forEach { spec ->
        if (spec.label.isBlank()) return@forEach
        val p1 = projectFn(rotateFn(spec.p1))
        val p2 = projectFn(rotateFn(spec.p2))
        drawLine(
            color = accentColor,
            start = p1,
            end = p2,
            strokeWidth = lineWidth,
            cap = StrokeCap.Round,
            pathEffect = if (spec.dashed) dash else null
        )
        drawCircle(color = accentColor, radius = 2.8.dp.toPx(), center = p1)
        drawCircle(color = accentColor, radius = 2.8.dp.toPx(), center = p2)
        outLabels += Offset((p1.x + p2.x) * 0.5f, (p1.y + p2.y) * 0.5f) to spec.label
    }
}

private fun DrawScope.drawDeClutteredLabels(
    labels: List<Pair<Offset, String>>,
    shapeCenter: Offset,
    textMeasurer: androidx.compose.ui.text.TextMeasurer,
    textStyle: TextStyle,
    bgColor: Color,
    borderColor: Color
) {
    val hPad = 6.dp.toPx()
    val vPad = 2.5.dp.toPx()
    val corner = 8.dp.toPx()
    val pushPx = 16.dp.toPx()
    val marginX = 8.dp.toPx()
    val marginY = 36.dp.toPx() // Keep clear of corner chips
    val placedRects = ArrayList<Rect>(labels.size)

    labels.forEach { (rawMid, text) ->
        val measured: TextLayoutResult = textMeasurer.measure(text = text, style = textStyle)
        val boxW = measured.size.width + hPad * 2f
        val boxH = measured.size.height + vPad * 2f

        val delta = rawMid - shapeCenter
        val dist = delta.getDistance()
        val nudge = if (dist > 4f) Offset(delta.x / dist * pushPx, delta.y / dist * pushPx) else Offset(pushPx, -pushPx * 0.5f)
        var center = rawMid + nudge

        fun makeRect(c: Offset): Rect {
            val left = (c.x - boxW * 0.5f).coerceIn(marginX, (size.width - marginX - boxW).coerceAtLeast(marginX))
            val top = (c.y - boxH * 0.5f).coerceIn(marginY, (size.height - 12.dp.toPx() - boxH).coerceAtLeast(marginY))
            return Rect(left, top, left + boxW, top + boxH)
        }

        var rect = makeRect(center)
        var attempts = 0
        while (attempts < 6 && placedRects.any { it.overlaps(rect) }) {
            val shiftY = if (attempts % 2 == 0) (attempts / 2 + 1) * (boxH + 4.dp.toPx()) else -((attempts / 2 + 1) * (boxH + 4.dp.toPx()))
            rect = makeRect(Offset(center.x, center.y + shiftY))
            attempts++
        }
        placedRects += rect

        drawRoundRect(
            color = bgColor,
            topLeft = Offset(rect.left, rect.top),
            size = Size(rect.width, rect.height),
            cornerRadius = CornerRadius(corner, corner)
        )
        drawRoundRect(
            color = borderColor,
            topLeft = Offset(rect.left, rect.top),
            size = Size(rect.width, rect.height),
            cornerRadius = CornerRadius(corner, corner),
            style = Stroke(width = 1.dp.toPx(), join = StrokeJoin.Round)
        )
        drawText(
            textLayoutResult = measured,
            topLeft = Offset(rect.left + hPad, rect.top + vPad)
        )
    }
}
