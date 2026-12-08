package com.mathflow.app.ui.components

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected as semanticSelected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mathflow.app.ui.theme.horizontalFadingEdge
import com.mathflow.app.ui.theme.liquidGlassSurfaceColor
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Forces smooth 60-120 FPS animations inside MathFlow even when Android Battery Saver
 * or Samsung One UI sets global ANIMATOR_DURATION_SCALE to 0f.
 */
object FullMotionDurationScale : MotionDurationScale {
    override val scaleFactor: Float get() = 1f
}

/** Provides global user haptics setting to all Liquid sliders without prop-drilling. */
val LocalHapticsEnabled = compositionLocalOf { true }

/** Provides cached Reduce Motion state once per app root. */
val LocalReduceMotion = compositionLocalOf { false }

@Suppress("UNUSED_PARAMETER")
internal fun isReduceMotionEnabled(context: Context): Boolean = false

/**
 * Directional horizontal cross-slide + fade + subtle scale container powered by [FullMotionDurationScale].
 * Animates strictly via [graphicsLayer] (0 layout passes during transition) and works even when
 * system ANIMATOR_DURATION_SCALE is 0.
 */
@Composable
fun <T> DirectionalSlideSwitch(
    targetState: T,
    ordinalOf: (T) -> Int,
    modifier: Modifier = Modifier,
    slideFraction: Float = 0.14f,
    content: @Composable (T) -> Unit
) {
    val reduceMotion = LocalReduceMotion.current
    var currentState by remember { mutableStateOf(targetState) }
    var outgoingState by remember { mutableStateOf<T?>(null) }
    var slideForward by remember { mutableStateOf(true) }
    val progressAnim = remember { Animatable(1f) }

    LaunchedEffect(targetState) {
        if (targetState != currentState) {
            val prev = currentState
            slideForward = ordinalOf(targetState) >= ordinalOf(prev)
            currentState = targetState
            if (reduceMotion) {
                outgoingState = null
                progressAnim.snapTo(1f)
            } else {
                outgoingState = prev
                withContext(FullMotionDurationScale) {
                    progressAnim.snapTo(0f)
                    progressAnim.animateTo(
                        targetValue = 1f,
                        animationSpec = spring(dampingRatio = 0.86f, stiffness = 460f)
                    )
                }
                outgoingState = null
            }
        }
    }

    Box(modifier = modifier) {
        val out = outgoingState
        if (out != null && out != currentState) {
            val dir = if (slideForward) -1f else 1f
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        val p = progressAnim.value.coerceIn(0f, 1f)
                        translationX = dir * size.width * slideFraction * p
                        alpha = (1f - p * 1.25f).coerceIn(0f, 1f)
                        val s = 1f - 0.035f * p
                        scaleX = s
                        scaleY = s
                    }
            ) {
                androidx.compose.runtime.key(out) {
                    content(out)
                }
            }
        }
        val inDir = if (slideForward) 1f else -1f
        val isAnimating = out != null && out != currentState
        Box(
            modifier = Modifier.graphicsLayer {
                if (isAnimating) {
                    val p = progressAnim.value.coerceIn(0f, 1f)
                    val rem = 1f - p
                    translationX = inDir * size.width * slideFraction * rem
                    alpha = (p * 1.15f).coerceIn(0f, 1f)
                    val s = 0.965f + 0.035f * p
                    scaleX = s
                    scaleY = s
                }
            }
        ) {
            androidx.compose.runtime.key(currentState) {
                content(currentState)
            }
        }
    }
}

/**
 * Pure spring-snap target calculation for segmented sliders.
 * Always returns a valid integer index in [0, count - 1].
 */
fun resolveSliderTargetIndex(
    positionFraction: Float,
    velocityPxPerSec: Float,
    segmentWidthPx: Float,
    count: Int
): Int {
    if (count <= 1) return 0
    val maxIdx = count - 1
    val clamped = positionFraction.coerceIn(0f, maxIdx.toFloat())
    val segVel = if (segmentWidthPx > 1f) velocityPxPerSec / segmentWidthPx else 0f
    return when {
        velocityPxPerSec > 420f && segVel > 1.8f -> {
            if (clamped - floor(clamped) > 0.08f || segVel > 3.0f) {
                ceil(clamped).toInt().coerceIn(0, maxIdx)
            } else {
                clamped.roundToInt().coerceIn(0, maxIdx)
            }
        }
        velocityPxPerSec < -420f && segVel < -1.8f -> {
            if (ceil(clamped) - clamped > 0.08f || segVel < -3.0f) {
                floor(clamped).toInt().coerceIn(0, maxIdx)
            } else {
                clamped.roundToInt().coerceIn(0, maxIdx)
            }
        }
        else -> clamped.roundToInt().coerceIn(0, maxIdx)
    }
}

/**
 * Pure tap resolution for segmented controls:
 * - For 2-position toggles (count == 2), tapping ANYWHERE immediately flips 0 <-> 1.
 * - For 3+ options, tapping selects the exact tapped segment.
 */
fun resolveTapTargetIndex(
    tappedIndex: Int,
    currentSelectedIndex: Int,
    count: Int
): Int {
    if (count <= 1) return 0
    val clamped = tappedIndex.coerceIn(0, count - 1)
    return if (count == 2) {
        1 - currentSelectedIndex.coerceIn(0, 1)
    } else {
        clamped
    }
}

/**
 * Global Liquid Glass Segmented Slider with tap-to-spring and drag-to-slide physics.
 * Zero per-frame recompositions: reads animation progress strictly in Draw & graphicsLayer phases.
 */
@Composable
fun <T> LiquidSegmentedSlider(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 36.dp,
    cornerRadius: Dp = 14.dp,
    fontSize: TextUnit = 11.5.sp,
    horizontalItemPadding: Dp = 4.dp,
    enabled: Boolean = true,
    hapticsEnabled: Boolean = LocalHapticsEnabled.current,
    onGestureActiveChange: ((Boolean) -> Unit)? = null
) {
    if (options.isEmpty()) return
    val count = options.size
    val maxFraction = (count - 1).coerceAtLeast(0).toFloat()
    val selectedIndex = options.indexOf(selected).let { if (it >= 0) it else 0 }

    val colorScheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val reduceMotion = LocalReduceMotion.current

    val isDark = colorScheme.background.red < 0.5f && colorScheme.background.green < 0.5f
    val isAmoled = colorScheme.background == Color.Black

    val trackColor = remember(colorScheme, isDark, isAmoled) {
        liquidGlassSurfaceColor(colorScheme, isDark, isAmoled, alpha = if (isDark) 0.72f else 0.88f)
    }
    val trackBorderColor = remember(isDark) {
        if (isDark) Color.White.copy(alpha = 0.13f) else Color.Black.copy(alpha = 0.08f)
    }
    val capsuleTintTop = remember(colorScheme, isDark) {
        if (isDark) colorScheme.primary.copy(alpha = 0.92f)
        else colorScheme.primary
    }
    val capsuleTintBottom = remember(colorScheme, isDark) {
        if (isDark) colorScheme.primary.copy(alpha = 0.78f)
        else colorScheme.primary.copy(alpha = 0.88f)
    }
    val fresnelRimColor = remember(isDark) {
        Color.White.copy(alpha = if (isDark) 0.28f else 0.48f)
    }
    val selectedTextColor = colorScheme.onPrimary
    val unselectedTextColor = colorScheme.onSurfaceVariant

    val fractionAnim = remember { Animatable(selectedIndex.toFloat()) }
    val stretchAnim = remember { Animatable(0f) }
    var isDragging by remember { mutableStateOf(false) }
    var liveDragFraction by remember { mutableFloatStateOf(selectedIndex.toFloat()) }
    var liveStretch by remember { mutableFloatStateOf(0f) }
    var trackWidthPx by remember { mutableFloatStateOf(1f) }
    var settleJob by remember { mutableStateOf<Job?>(null) }

    val latestSelectedIdx by rememberUpdatedState(selectedIndex)
    val latestOptions by rememberUpdatedState(options)
    val latestOnSelect by rememberUpdatedState(onSelect)
    val latestHaptics by rememberUpdatedState(hapticsEnabled)
    val latestReduceMotion by rememberUpdatedState(reduceMotion)
    val latestGestureCb by rememberUpdatedState(onGestureActiveChange)

    LaunchedEffect(selectedIndex, count) {
        if (!isDragging) {
            val target = selectedIndex.toFloat().coerceIn(0f, maxFraction)
            settleJob?.cancel()
            if (reduceMotion) {
                fractionAnim.snapTo(target)
                stretchAnim.snapTo(0f)
            } else {
                val dist = abs(target - fractionAnim.value)
                withContext(FullMotionDurationScale) {
                    if (dist > 0.05f) {
                        launch {
                            stretchAnim.animateTo(
                                targetValue = (0.42f * dist.coerceAtMost(1.6f)).coerceIn(0.22f, 0.72f),
                                animationSpec = spring(dampingRatio = 0.9f, stiffness = 900f)
                            )
                            stretchAnim.animateTo(
                                targetValue = 0f,
                                animationSpec = spring(dampingRatio = 0.78f, stiffness = 460f)
                            )
                        }
                    }
                    fractionAnim.animateTo(
                        targetValue = target,
                        animationSpec = spring(dampingRatio = 0.84f, stiffness = 440f)
                    )
                }
            }
        }
    }

    fun settleAfterDrag(index: Int, startFromFraction: Float) {
        val clamped = index.coerceIn(0, (count - 1).coerceAtLeast(0))
        val targetFrac = clamped.toFloat()
        settleJob?.cancel()
        settleJob = scope.launch(FullMotionDurationScale) {
            fractionAnim.snapTo(startFromFraction)
            if (latestReduceMotion) {
                fractionAnim.snapTo(targetFrac)
                stretchAnim.snapTo(0f)
            } else {
                launch {
                    stretchAnim.animateTo(0f, spring(dampingRatio = 0.85f, stiffness = 560f))
                }
                fractionAnim.animateTo(
                    targetValue = targetFrac,
                    animationSpec = spring(dampingRatio = 0.84f, stiffness = 460f)
                )
            }
        }
    }

    val currentFractionProvider: () -> Float = remember {
        { if (isDragging) liveDragFraction else fractionAnim.value }
    }

    val shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
    val innerCornerRadiusDp = remember(cornerRadius) { (cornerRadius - 3.dp).coerceAtLeast(6.dp) }

    val dragModifier = if (count <= 1 || !enabled) {
        Modifier
    } else {
        Modifier.pointerInput(count) {
            val velocityTracker = VelocityTracker()
            var startFrac = 0f
            var cumulativeDx = 0f
            var lastHapticSegment = -1

            fun commitFinish(velocityX: Float) {
                val padPx = 3.dp.toPx()
                val segWidth = ((trackWidthPx - padPx * 2f) / count).coerceAtLeast(1f)
                val target = resolveSliderTargetIndex(
                    positionFraction = liveDragFraction,
                    velocityPxPerSec = velocityX,
                    segmentWidthPx = segWidth,
                    count = count
                )
                val releaseFrac = liveDragFraction
                isDragging = false
                liveStretch = 0f
                latestGestureCb?.invoke(false)
                settleAfterDrag(target, releaseFrac)
                if (target != latestSelectedIdx) {
                    if (latestHaptics && !latestReduceMotion) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    latestOptions.getOrNull(target)?.let { latestOnSelect(it) }
                }
            }

            try {
                detectHorizontalDragGestures(
                    onDragStart = { startOffset ->
                        settleJob?.cancel()
                        velocityTracker.resetTracking()
                        val padPx = 3.dp.toPx()
                        val segWidth = ((trackWidthPx - padPx * 2f) / count).coerceAtLeast(1f)
                        val capFrac = fractionAnim.value.coerceIn(0f, maxFraction)
                        val pointerFrac = ((startOffset.x - padPx) / segWidth - 0.5f).coerceIn(0f, maxFraction)
                        startFrac = if (abs(pointerFrac - capFrac) <= 0.65f) capFrac else pointerFrac
                        cumulativeDx = 0f
                        liveDragFraction = startFrac
                        liveStretch = 0f
                        lastHapticSegment = startFrac.roundToInt()
                        isDragging = true
                        latestGestureCb?.invoke(true)
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                        val padPx = 3.dp.toPx()
                        val segWidth = ((trackWidthPx - padPx * 2f) / count).coerceAtLeast(1f)
                        cumulativeDx += dragAmount
                        val nextFrac = (startFrac + cumulativeDx / segWidth).coerceIn(0f, maxFraction)
                        liveDragFraction = nextFrac
                        liveStretch = if (latestReduceMotion) {
                            0f
                        } else {
                            (abs(dragAmount) / 26f).coerceIn(0f, 1f)
                        }
                        val crossed = nextFrac.roundToInt().coerceIn(0, count - 1)
                        if (crossed != lastHapticSegment) {
                            lastHapticSegment = crossed
                            if (latestHaptics && !latestReduceMotion) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        }
                    },
                    onDragEnd = {
                        val velX = runCatching { velocityTracker.calculateVelocity().x }.getOrDefault(0f)
                        commitFinish(velX)
                    },
                    onDragCancel = {
                        commitFinish(0f)
                    }
                )
            } finally {
                if (isDragging) {
                    commitFinish(0f)
                }
            }
        }
    }

    val fontScale = LocalDensity.current.fontScale.coerceIn(1f, 1.35f)
    val effectiveHeight = if (fontScale > 1.05f) height * (1f + (fontScale - 1f) * 0.65f) else height

    Box(
        modifier = modifier
            .height(effectiveHeight)
            .graphicsLayer { alpha = if (enabled) 1f else 0.55f }
            .onSizeChanged { trackWidthPx = it.width.toFloat().coerceAtLeast(1f) }
            .clip(shape)
            .then(dragModifier)
            .drawWithCache {
                val trackCornerPx = cornerRadius.toPx()
                val padPx = 3.dp.toPx()
                val innerCornerPx = innerCornerRadiusDp.toPx()
                val borderStroke = Stroke(width = 1.dp.toPx())
                val rimStroke = Stroke(width = 1.1.dp.toPx())
                val trackCr = CornerRadius(trackCornerPx, trackCornerPx)
                val capsuleCr = CornerRadius(innerCornerPx, innerCornerPx)
                val fillBrush = Brush.verticalGradient(
                    colors = listOf(capsuleTintTop, capsuleTintBottom)
                )
                val rimBrush = Brush.verticalGradient(
                    colors = listOf(fresnelRimColor, Color.Transparent)
                )

                onDrawWithContent {
                    // Track glass fill + border
                    drawRoundRect(
                        color = trackColor,
                        cornerRadius = trackCr
                    )
                    drawRoundRect(
                        color = trackBorderColor,
                        cornerRadius = trackCr,
                        style = borderStroke
                    )

                    // Sliding Liquid Capsule
                    val usableWidth = (size.width - padPx * 2f).coerceAtLeast(1f)
                    val usableHeight = (size.height - padPx * 2f).coerceAtLeast(1f)
                    val segWidth = usableWidth / count
                    val rawFrac = currentFractionProvider().coerceIn(0f, maxFraction)
                    val stretch = if (reduceMotion) 0f else {
                        (if (isDragging) liveStretch else stretchAnim.value).coerceIn(0f, 1f)
                    }
                    val capW = segWidth * (1f + 0.09f * stretch)
                    val capH = usableHeight * (1f - 0.05f * stretch)
                    val centerX = (padPx + (rawFrac + 0.5f) * segWidth)
                        .coerceIn(padPx + capW * 0.5f, size.width - padPx - capW * 0.5f)
                    val capLeft = centerX - capW * 0.5f
                    val capTop = (size.height - capH) * 0.5f

                    drawRoundRect(
                        brush = fillBrush,
                        topLeft = Offset(capLeft, capTop),
                        size = Size(capW, capH),
                        cornerRadius = capsuleCr
                    )
                    drawRoundRect(
                        brush = rimBrush,
                        topLeft = Offset(capLeft + 0.6f, capTop + 0.6f),
                        size = Size((capW - 1.2f).coerceAtLeast(1f), (capH - 1.2f).coerceAtLeast(1f)),
                        cornerRadius = capsuleCr,
                        style = rimStroke
                    )

                    drawContent()
                }
            }
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            options.forEachIndexed { index, item ->
                val interactionSource = remember { MutableInteractionSource() }
                val text = label(item)
                val isSelectedItem = index == selectedIndex
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(innerCornerRadiusDp))
                        .clickable(
                            enabled = enabled,
                            interactionSource = interactionSource,
                            indication = null,
                            role = Role.Tab
                        ) {
                            val targetIndex = resolveTapTargetIndex(index, selectedIndex, count)
                            if (targetIndex != selectedIndex) {
                                if (hapticsEnabled && !reduceMotion) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                onSelect(options[targetIndex])
                            }
                        }
                        .semantics { this.semanticSelected = isSelectedItem }
                        .padding(horizontal = horizontalItemPadding),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = text,
                        color = unselectedTextColor,
                        fontSize = fontSize,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.graphicsLayer {
                            val closeness = (1f - abs(currentFractionProvider() - index)).coerceIn(0f, 1f)
                            alpha = 1f - closeness
                        }
                    )
                    Text(
                        text = text,
                        color = selectedTextColor,
                        fontSize = fontSize,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.graphicsLayer {
                            val closeness = (1f - abs(currentFractionProvider() - index)).coerceIn(0f, 1f)
                            alpha = closeness
                        }
                    )
                }
            }
        }
    }
}

/**
 * Compact pill-shaped 2-position Liquid slider for headers and inline controls (e.g. DEG | RAD, ₽ | %).
 */
@Composable
fun <T> LiquidTogglePill(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 32.dp,
    fontSize: TextUnit = 11.5.sp,
    horizontalItemPadding: Dp = 10.dp,
    enabled: Boolean = true,
    hapticsEnabled: Boolean = LocalHapticsEnabled.current
) {
    LiquidSegmentedSlider(
        options = options,
        selected = selected,
        label = label,
        onSelect = onSelect,
        modifier = modifier.widthIn(min = 90.dp),
        height = height,
        cornerRadius = 999.dp,
        fontSize = fontSize,
        horizontalItemPadding = horizontalItemPadding,
        enabled = enabled,
        hapticsEnabled = hapticsEnabled
    )
}

/**
 * Horizontally scrollable Liquid Glass tab ribbon whose sliding capsule smoothly animates its
 * position and width under the active tab (for large option lists such as Converter or 3D shapes).
 */
@Composable
fun <T> LiquidScrollableTabRibbon(
    options: List<T>,
    selected: T?,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    horizontalPadding: Dp = 14.dp,
    itemSpacing: Dp = 4.dp,
    height: Dp = 36.dp,
    fontSize: TextUnit = 12.sp,
    hapticsEnabled: Boolean = LocalHapticsEnabled.current,
    allowReselect: Boolean = false
) {
    if (options.isEmpty()) return
    val colorScheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val reduceMotion = LocalReduceMotion.current

    val isDark = colorScheme.background.red < 0.5f && colorScheme.background.green < 0.5f
    val isAmoled = colorScheme.background == Color.Black

    val trackColor = remember(colorScheme, isDark, isAmoled) {
        liquidGlassSurfaceColor(colorScheme, isDark, isAmoled, alpha = if (isDark) 0.72f else 0.88f)
    }
    val trackBorderColor = remember(isDark) {
        if (isDark) Color.White.copy(alpha = 0.13f) else Color.Black.copy(alpha = 0.08f)
    }
    val capsuleTintTop = remember(colorScheme, isDark) {
        if (isDark) colorScheme.primary.copy(alpha = 0.92f) else colorScheme.primary
    }
    val capsuleTintBottom = remember(colorScheme, isDark) {
        if (isDark) colorScheme.primary.copy(alpha = 0.78f) else colorScheme.primary.copy(alpha = 0.88f)
    }
    val fresnelRimColor = remember(isDark) {
        Color.White.copy(alpha = if (isDark) 0.28f else 0.48f)
    }

    val scrollState = rememberScrollState()
    var viewportWidthPx by remember { mutableIntStateOf(0) }
    val itemBounds = remember { mutableStateMapOf<Int, Pair<Float, Float>>() }
    val capsuleLeftAnim = remember { Animatable(0f) }
    val capsuleWidthAnim = remember { Animatable(0f) }
    var hasInitializedCapsule by remember { mutableStateOf(false) }

    val selectedIndex = if (selected == null) -1 else options.indexOf(selected)

    LaunchedEffect(options) {
        itemBounds.keys.retainAll(options.indices.toSet())
    }

    LaunchedEffect(selectedIndex, options.size, itemBounds[selectedIndex], viewportWidthPx) {
        if (selectedIndex < 0) {
            if (reduceMotion) {
                capsuleWidthAnim.snapTo(0f)
            } else {
                withContext(FullMotionDurationScale) {
                    capsuleWidthAnim.animateTo(0f, spring(dampingRatio = 0.90f, stiffness = 460f))
                }
            }
            return@LaunchedEffect
        }
        val bounds = itemBounds[selectedIndex] ?: return@LaunchedEffect
        val (targetLeft, targetWidth) = bounds
        if (!hasInitializedCapsule || capsuleWidthAnim.value <= 2f || reduceMotion) {
            capsuleLeftAnim.snapTo(targetLeft)
            capsuleWidthAnim.snapTo(targetWidth)
            hasInitializedCapsule = true
        } else {
            val animSpec = spring<Float>(dampingRatio = 0.84f, stiffness = 440f)
            withContext(FullMotionDurationScale) {
                launch { capsuleLeftAnim.animateTo(targetLeft, animSpec) }
                launch { capsuleWidthAnim.animateTo(targetWidth, animSpec) }
            }
        }
        if (viewportWidthPx > 0 && targetWidth > 0f) {
            val padPx = with(density) { horizontalPadding.toPx() }
            val desiredScroll = (targetLeft + padPx + targetWidth * 0.5f - viewportWidthPx * 0.5f)
                .roundToInt()
                .coerceIn(0, scrollState.maxValue)
            if (abs(scrollState.value - desiredScroll) > 6) {
                if (reduceMotion) {
                    scrollState.scrollTo(desiredScroll)
                } else {
                    withContext(FullMotionDurationScale) {
                        scrollState.animateScrollTo(desiredScroll, spring(dampingRatio = 0.90f, stiffness = 380f))
                    }
                }
            }
        }
    }

    val effectiveRibbonHeight = if (density.fontScale > 1.05f) {
        height * (1f + (density.fontScale.coerceAtMost(1.35f) - 1f) * 0.65f)
    } else {
        height
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .onSizeChanged { viewportWidthPx = it.width }
            .horizontalFadingEdge(scrollState, fadeWidth = 18.dp, fadeColor = colorScheme.background)
            .horizontalScroll(scrollState)
            .padding(horizontal = horizontalPadding, vertical = 4.dp)
    ) {
        Box(
            modifier = Modifier
                .height(effectiveRibbonHeight)
                .clip(RoundedCornerShape(999.dp))
                .drawWithCache {
                    val trackCr = CornerRadius(size.height * 0.5f, size.height * 0.5f)
                    val borderStroke = Stroke(width = 1.dp.toPx())
                    val rimStroke = Stroke(width = 1.1.dp.toPx())
                    val fillBrush = Brush.verticalGradient(listOf(capsuleTintTop, capsuleTintBottom))
                    val rimBrush = Brush.verticalGradient(listOf(fresnelRimColor, Color.Transparent))
                    val padPx = 3.dp.toPx()

                    onDrawWithContent {
                        drawRoundRect(color = trackColor, cornerRadius = trackCr)
                        drawRoundRect(color = trackBorderColor, cornerRadius = trackCr, style = borderStroke)

                        val capW = capsuleWidthAnim.value
                        if (capW > 2f) {
                            val capH = (size.height - padPx * 2f).coerceAtLeast(1f)
                            val capCr = CornerRadius(capH * 0.5f, capH * 0.5f)
                            val capLeft = padPx + capsuleLeftAnim.value
                            drawRoundRect(
                                brush = fillBrush,
                                topLeft = Offset(capLeft, padPx),
                                size = Size(capW, capH),
                                cornerRadius = capCr
                            )
                            drawRoundRect(
                                brush = rimBrush,
                                topLeft = Offset(capLeft + 0.6f, padPx + 0.6f),
                                size = Size((capW - 1.2f).coerceAtLeast(1f), (capH - 1.2f).coerceAtLeast(1f)),
                                cornerRadius = capCr,
                                style = rimStroke
                            )
                        }
                        drawContent()
                    }
                }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxHeight()
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(itemSpacing),
                verticalAlignment = Alignment.CenterVertically
            ) {
                options.forEachIndexed { idx, item ->
                    val isSelected = idx == selectedIndex
                    val textColor by animateColorAsState(
                        targetValue = if (isSelected) colorScheme.onPrimary else colorScheme.onSurfaceVariant,
                        label = "ribbonTabTextColor"
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(999.dp))
                            .onGloballyPositioned { coords ->
                                itemBounds[idx] = coords.positionInParent().x to coords.size.width.toFloat()
                            }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Tab
                            ) {
                                if (idx != selectedIndex || allowReselect) {
                                    if (hapticsEnabled && !reduceMotion) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    onSelect(item)
                                }
                            }
                            .semantics { this.semanticSelected = isSelected }
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label(item),
                            color = textColor,
                            fontSize = fontSize,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
