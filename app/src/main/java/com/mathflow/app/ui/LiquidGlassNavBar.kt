package com.mathflow.app.ui

import android.content.Context
import android.graphics.RuntimeShader
import android.os.Build
import android.provider.Settings
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mathflow.app.R
import com.mathflow.app.ui.components.FullMotionDurationScale
import com.mathflow.app.ui.components.LocalReduceMotion
import com.mathflow.app.ui.theme.liquidGlassSurfaceColor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Computes destination tab index from continuous progress [0f..tabCount-1] and horizontal velocity.
 */
internal fun resolveLiquidLensTargetTab(
    fraction: Float,
    velocityX: Float,
    startTab: Int,
    tabCount: Int = 3
): Int {
    val maxIdx = (tabCount - 1).coerceAtLeast(0)
    val nearest = fraction.roundToInt().coerceIn(0, maxIdx)
    return when {
        velocityX > 420f -> maxOf((startTab + 1).coerceAtMost(maxIdx), nearest)
        velocityX < -420f -> minOf((startTab - 1).coerceAtLeast(0), nearest)
        else -> nearest
    }
}

@Stable
class LiquidPagerNavigator(
    val pagerState: PagerState,
    private val scope: CoroutineScope,
    var reduceMotion: Boolean = false,
    private val onBeforeNavigate: (Int) -> Unit = {}
) {
    private var activeJob: Job? = null
    private var generation: Long = 0L

    fun progressFraction(): Float {
        val maxFrac = (pagerState.pageCount - 1).coerceAtLeast(0).toFloat()
        return (pagerState.currentPage + pagerState.currentPageOffsetFraction).coerceIn(0f, maxFrac)
    }

    fun animateToTab(targetIndex: Int) {
        val maxIdx = (pagerState.pageCount - 1).coerceAtLeast(0)
        val clamped = targetIndex.coerceIn(0, maxIdx)
        onBeforeNavigate(clamped)
        val myGen = ++generation
        activeJob?.cancel()
        activeJob = scope.launch(FullMotionDurationScale) {
            if (reduceMotion) {
                pagerState.scrollToPage(clamped)
            } else {
                try {
                    pagerState.animateScrollToPage(
                        page = clamped,
                        animationSpec = spring(dampingRatio = 0.88f, stiffness = 440f)
                    )
                } finally {
                    if (generation == myGen && abs(pagerState.currentPageOffsetFraction) > 0.001f) {
                        withContext(NonCancellable) {
                            if (generation == myGen) {
                                pagerState.scrollToPage(clamped)
                            }
                        }
                    }
                }
            }
        }
    }

    /**
     * Runs the entire drag + spring settle in ONE sequential coroutine so scroll and settle never
     * race over PagerState's MutatorMutex.
     */
    fun startDragSession(startTab: Int): DragSession {
        val maxIdx = (pagerState.pageCount - 1).coerceAtLeast(0)
        val maxFrac = maxIdx.toFloat()
        val myGen = ++generation
        activeJob?.cancel()
        val session = DragSession(startTab = startTab.coerceIn(0, maxIdx))
        activeJob = scope.launch(FullMotionDurationScale) {
            var lastKnownTab = session.startTab
            try {
                pagerState.scroll(MutatePriority.UserInput) {
                    val pageSpanPx = (pagerState.layoutInfo.pageSize + pagerState.layoutInfo.pageSpacing)
                        .toFloat()
                    if (pageSpanPx > 1f) {
                        while (session.settledTab == null) {
                            val desiredFrac = session.pendingFraction
                            if (!desiredFrac.isNaN()) {
                                session.pendingFraction = Float.NaN
                                val clamped = desiredFrac.coerceIn(0f, maxFrac)
                                val currentFrac = (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                                    .coerceIn(0f, maxFrac)
                                val deltaPx = (clamped - currentFrac) * pageSpanPx
                                if (abs(deltaPx) > 0.2f) {
                                    scrollBy(deltaPx)
                                }
                                lastKnownTab = clamped.roundToInt().coerceIn(0, maxIdx)
                            }
                            withFrameNanos { }
                        }
                    } else {
                        while (session.settledTab == null) {
                            withFrameNanos { }
                        }
                    }
                }
            } finally {
                val targetPage = (session.settledTab
                    ?: (session.lastFraction.takeUnless { it.isNaN() }?.roundToInt() ?: lastKnownTab))
                    .coerceIn(0, maxIdx)
                onBeforeNavigate(targetPage)
                if (generation == myGen) {
                    if (reduceMotion) {
                        withContext(NonCancellable) {
                            if (generation == myGen) pagerState.scrollToPage(targetPage)
                        }
                    } else {
                        try {
                            pagerState.animateScrollToPage(
                                page = targetPage,
                                animationSpec = spring(dampingRatio = 0.92f, stiffness = 480f)
                            )
                        } finally {
                            if (generation == myGen && abs(pagerState.currentPageOffsetFraction) > 0.001f) {
                                withContext(NonCancellable) {
                                    if (generation == myGen) pagerState.scrollToPage(targetPage)
                                }
                            }
                        }
                    }
                }
            }
        }
        return session
    }

    class DragSession(val startTab: Int) {
        @Volatile var pendingFraction: Float = Float.NaN
        @Volatile var lastFraction: Float = Float.NaN
        @Volatile var settledTab: Int? = null
    }
}

internal fun isSystemReduceMotionEnabled(context: Context): Boolean = try {
    Settings.Global.getFloat(
        context.contentResolver,
        Settings.Global.ANIMATOR_DURATION_SCALE,
        1f
    ) == 0f
} catch (_: Exception) {
    false
}

@Composable
fun LiquidGlassNavBar(
    navigator: LiquidPagerNavigator,
    isDark: Boolean,
    isAmoled: Boolean,
    modifier: Modifier = Modifier
) {
    val tabCount = navigator.pagerState.pageCount.coerceAtLeast(3)
    val maxFraction = (tabCount - 1).toFloat()
    val colorScheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val reduceMotion = LocalReduceMotion.current
    navigator.reduceMotion = reduceMotion

    val surfaceColor = remember(colorScheme, isDark, isAmoled) {
        liquidGlassSurfaceColor(colorScheme, isDark, isAmoled, alpha = if (isDark) 0.84f else 0.92f)
    }
    val outerBorderColor = remember(isDark) {
        if (isDark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.08f)
    }
    val lensTintColor = remember(colorScheme, isDark) {
        if (isDark) colorScheme.primaryContainer.copy(alpha = 0.82f)
        else colorScheme.primary.copy(alpha = 0.14f)
    }

    var pillWidthPx by remember { mutableFloatStateOf(1f) }
    var liveStretch by remember { mutableFloatStateOf(0f) }
    val stretchAnim = remember { Animatable(0f) }
    var stretchSettleJob by remember { mutableStateOf<Job?>(null) }

    // Ensure pager never remains stranded on a fractional page after any indirect gesture/scroll.
    LaunchedEffect(navigator.pagerState.isScrollInProgress) {
        if (!navigator.pagerState.isScrollInProgress && abs(navigator.pagerState.currentPageOffsetFraction) > 0.01f) {
            val nearest = navigator.progressFraction().roundToInt().coerceIn(0, tabCount - 1)
            navigator.animateToTab(nearest)
        }
    }

    // Keep the existing gradient fallback while AGSL compiles off the UI thread.
    var api33Shader by remember { mutableStateOf<Any?>(null) }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !reduceMotion) {
        LaunchedEffect(Unit) {
            withFrameNanos { }
            api33Shader = withContext(Dispatchers.Default) {
                try {
                    RuntimeShader(LIQUID_GLASS_LENS_AGSL)
                } catch (_: IllegalArgumentException) {
                    null
                }
            }
        }
    }

    val fractionProvider: () -> Float = remember(navigator) { { navigator.progressFraction() } }
    val stretchProvider: () -> Float = remember(reduceMotion) {
        { if (reduceMotion) 0f else if (liveStretch > 0f) liveStretch else stretchAnim.value }
    }

    val dragModifier = if (reduceMotion) {
        Modifier
    } else {
        Modifier.pointerInput(navigator, tabCount) {
            var startTab = 0
            var startFrac = 0f
            var cumulativeDx = 0f
            var activeSession: LiquidPagerNavigator.DragSession? = null
            val velocityTracker = VelocityTracker()
            detectHorizontalDragGestures(
                onDragStart = {
                    stretchSettleJob?.cancel()
                    liveStretch = 0f
                    velocityTracker.resetTracking()
                    startFrac = navigator.progressFraction()
                    startTab = startFrac.roundToInt().coerceIn(0, tabCount - 1)
                    cumulativeDx = 0f
                    activeSession = navigator.startDragSession(startTab)
                },
                onHorizontalDrag = { change, dragAmount ->
                    change.consume()
                    velocityTracker.addPosition(change.uptimeMillis, change.position)
                    val tabSpan = (pillWidthPx / tabCount.toFloat()).coerceAtLeast(1f)
                    cumulativeDx += dragAmount
                    val targetFraction = (startFrac + cumulativeDx / tabSpan).coerceIn(0f, maxFraction)
                    val targetStretch = (abs(dragAmount) / 36f).coerceIn(0f, 0.7f)
                    liveStretch = liveStretch * 0.5f + targetStretch * 0.5f
                    activeSession?.let { s ->
                        s.lastFraction = targetFraction
                        s.pendingFraction = targetFraction
                    }
                },
                onDragEnd = {
                    val session = activeSession
                    activeSession = null
                    val currentFrac = (session?.lastFraction?.takeUnless { it.isNaN() }
                        ?: navigator.progressFraction()).coerceIn(0f, maxFraction)
                    val velX = velocityTracker.calculateVelocity().x
                    val targetTab = resolveLiquidLensTargetTab(currentFrac, velX, startTab, tabCount)
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    session?.settledTab = targetTab
                    val startStretch = liveStretch
                    liveStretch = 0f
                    stretchSettleJob?.cancel()
                    stretchSettleJob = scope.launch {
                        stretchAnim.snapTo(startStretch)
                        stretchAnim.animateTo(
                            targetValue = 0f,
                            animationSpec = spring(dampingRatio = 0.92f, stiffness = 480f)
                        )
                    }
                },
                onDragCancel = {
                    val session = activeSession
                    activeSession = null
                    val currentFrac = (session?.lastFraction?.takeUnless { it.isNaN() }
                        ?: navigator.progressFraction()).coerceIn(0f, maxFraction)
                    val fallbackTab = currentFrac.roundToInt().coerceIn(0, tabCount - 1)
                    session?.settledTab = fallbackTab
                    val startStretch = liveStretch
                    liveStretch = 0f
                    stretchSettleJob?.cancel()
                    stretchSettleJob = scope.launch {
                        stretchAnim.snapTo(startStretch)
                        stretchAnim.animateTo(
                            targetValue = 0f,
                            animationSpec = spring(dampingRatio = 0.92f, stiffness = 480f)
                        )
                    }
                }
            )
        }
    }

    Surface(
        modifier = modifier
            .widthIn(max = 360.dp)
            .fillMaxWidth()
            .height(56.dp)
            .border(width = 1.dp, color = outerBorderColor, shape = CircleShape),
        shape = CircleShape,
        color = surfaceColor,
        tonalElevation = 0.dp,
        shadowElevation = if (isDark) 0.dp else 4.dp
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(4.dp)
                .onSizeChanged { sz ->
                    pillWidthPx = sz.width.toFloat().coerceAtLeast(1f)
                }
                .then(dragModifier)
                .liquidGlassLensBackground(
                    tabCount = tabCount,
                    fractionProvider = fractionProvider,
                    stretchProvider = stretchProvider,
                    lensTint = lensTintColor,
                    accentColor = colorScheme.primary,
                    isDark = isDark,
                    reduceMotion = reduceMotion,
                    precompiledShader = api33Shader
                )
        ) {
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val activeTint = if (isDark) colorScheme.onPrimaryContainer else colorScheme.primary
                val idleTint = colorScheme.onSurfaceVariant
                LiquidNavTab(
                    label = stringResource(R.string.nav_calculator),
                    iconRes = R.drawable.ic_calculate,
                    index = 0,
                    selectedTint = activeTint,
                    unselectedTint = idleTint,
                    fractionProvider = fractionProvider,
                    reduceMotion = reduceMotion,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        navigator.animateToTab(0)
                    },
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
                LiquidNavTab(
                    label = stringResource(R.string.nav_tools),
                    iconRes = R.drawable.ic_tools,
                    index = 1,
                    selectedTint = activeTint,
                    unselectedTint = idleTint,
                    fractionProvider = fractionProvider,
                    reduceMotion = reduceMotion,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        navigator.animateToTab(1)
                    },
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
                LiquidNavTab(
                    label = stringResource(R.string.nav_history),
                    iconRes = R.drawable.ic_history,
                    index = 2,
                    selectedTint = activeTint,
                    unselectedTint = idleTint,
                    fractionProvider = fractionProvider,
                    reduceMotion = reduceMotion,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        navigator.animateToTab(2)
                    },
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
            }
        }
    }
}

private fun Modifier.liquidGlassLensBackground(
    tabCount: Int,
    fractionProvider: () -> Float,
    stretchProvider: () -> Float,
    lensTint: Color,
    accentColor: Color,
    isDark: Boolean,
    reduceMotion: Boolean,
    precompiledShader: Any?
): Modifier = if (reduceMotion) {
    liquidGlassLensFlat(
        tabCount = tabCount,
        fractionProvider = fractionProvider,
        lensTint = lensTint
    )
} else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && precompiledShader is RuntimeShader) {
    liquidGlassLensApi33(
        shader = precompiledShader,
        tabCount = tabCount,
        fractionProvider = fractionProvider,
        stretchProvider = stretchProvider,
        lensTint = lensTint,
        accentColor = accentColor,
        isDark = isDark
    )
} else {
    liquidGlassLensFallback(
        tabCount = tabCount,
        fractionProvider = fractionProvider,
        stretchProvider = stretchProvider,
        lensTint = lensTint,
        isDark = isDark
    )
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun Modifier.liquidGlassLensApi33(
    shader: RuntimeShader,
    tabCount: Int,
    fractionProvider: () -> Float,
    stretchProvider: () -> Float,
    lensTint: Color,
    accentColor: Color,
    isDark: Boolean
): Modifier = drawWithCache {
    val shaderBrush = ShaderBrush(shader)
    val darkFlag = if (isDark) 1f else 0f
    val maxFrac = (tabCount - 1).toFloat()

    onDrawBehind {
        val fraction = fractionProvider().coerceIn(0f, maxFrac)
        val stretch = stretchProvider()
        val tabW = size.width / tabCount.toFloat()
        val centerX = tabW * (0.5f + fraction)
        val centerY = size.height * 0.5f
        val halfW = (tabW * 0.5f - 1.dp.toPx()) * (1f + 0.08f * stretch)
        val halfH = (size.height * 0.5f) * (1f - 0.05f * stretch)

        shader.setFloatUniform("uCenter", centerX, centerY)
        shader.setFloatUniform("uHalfSize", halfW.coerceAtLeast(12f), halfH.coerceAtLeast(8f))
        shader.setFloatUniform("uRadius", halfH.coerceAtLeast(8f))
        shader.setFloatUniform("uTintColor", lensTint.red, lensTint.green, lensTint.blue, lensTint.alpha)
        shader.setFloatUniform("uAccentColor", accentColor.red, accentColor.green, accentColor.blue)
        shader.setFloatUniform("uIsDark", darkFlag)

        drawRect(brush = shaderBrush)
    }
}

private fun Modifier.liquidGlassLensFlat(
    tabCount: Int,
    fractionProvider: () -> Float,
    lensTint: Color
): Modifier = drawWithCache {
    val maxFrac = (tabCount - 1).toFloat()
    onDrawBehind {
        val fraction = fractionProvider().coerceIn(0f, maxFrac)
        val tabW = size.width / tabCount.toFloat()
        val centerX = tabW * (0.5f + fraction)
        val halfW = (tabW * 0.5f - 1.dp.toPx()).coerceAtLeast(1f)
        val halfH = (size.height * 0.5f).coerceAtLeast(1f)
        drawRoundRect(
            color = lensTint,
            topLeft = Offset((centerX - halfW).coerceAtLeast(0f), 0f),
            size = Size((halfW * 2f).coerceAtMost(size.width), size.height),
            cornerRadius = CornerRadius(halfH, halfH)
        )
    }
}

private fun Modifier.liquidGlassLensFallback(
    tabCount: Int,
    fractionProvider: () -> Float,
    stretchProvider: () -> Float,
    lensTint: Color,
    isDark: Boolean
): Modifier = drawWithCache {
    val edgeTop = Color.White.copy(alpha = if (isDark) 0.14f else 0.55f)
    val edgeBottom = if (isDark) Color.White.copy(alpha = 0.04f) else Color.Black.copy(alpha = 0.06f)
    val strokePx = 1.dp.toPx()
    val fillTop = lensTint
    val fillBottom = lensTint.copy(alpha = (lensTint.alpha * 0.84f).coerceIn(0f, 1f))
    val fillBrush = Brush.verticalGradient(listOf(fillTop, fillBottom))
    val edgeBrush = Brush.verticalGradient(listOf(edgeTop, edgeBottom))
    val edgeStroke = Stroke(width = strokePx)
    val maxFrac = (tabCount - 1).toFloat()

    onDrawBehind {
        val fraction = fractionProvider().coerceIn(0f, maxFrac)
        val stretch = stretchProvider()
        val tabW = size.width / tabCount.toFloat()
        val centerX = tabW * (0.5f + fraction)
        val centerY = size.height * 0.5f
        val halfW = (tabW * 0.5f - 1.dp.toPx()) * (1f + 0.08f * stretch)
        val halfH = (size.height * 0.5f) * (1f - 0.05f * stretch)
        val left = (centerX - halfW).coerceAtLeast(0f)
        val right = (centerX + halfW).coerceAtMost(size.width)
        val top = centerY - halfH
        val lensW = (right - left).coerceAtLeast(1f)
        val lensH = (halfH * 2f).coerceAtLeast(1f)
        val cr = CornerRadius(halfH, halfH)

        drawRoundRect(
            brush = fillBrush,
            topLeft = Offset(left, top),
            size = Size(lensW, lensH),
            cornerRadius = cr
        )

        drawRoundRect(
            brush = edgeBrush,
            topLeft = Offset(left, top),
            size = Size(lensW, lensH),
            cornerRadius = cr,
            style = edgeStroke
        )
    }
}

@Composable
private fun LiquidNavTab(
    label: String,
    iconRes: Int,
    index: Int,
    selectedTint: Color,
    unselectedTint: Color,
    fractionProvider: () -> Float,
    reduceMotion: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .graphicsLayer {
                if (!reduceMotion) {
                    val closeness = (1f - abs(fractionProvider() - index)).coerceIn(0f, 1f)
                    val s = 1f + 0.04f * closeness
                    scaleX = s
                    scaleY = s
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.graphicsLayer {
                val closeness = (1f - abs(fractionProvider() - index)).coerceIn(0f, 1f)
                alpha = 1f - closeness
            },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = label,
                tint = unselectedTint,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = label,
                color = unselectedTint,
                fontSize = 10.5.sp,
                lineHeight = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip
            )
        }
        Column(
            modifier = Modifier.graphicsLayer {
                val closeness = (1f - abs(fractionProvider() - index)).coerceIn(0f, 1f)
                alpha = closeness
            },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = selectedTint,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = label,
                color = selectedTint,
                fontSize = 10.5.sp,
                lineHeight = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip
            )
        }
    }
}

private const val LIQUID_GLASS_LENS_AGSL = """
uniform float2 uCenter;
uniform float2 uHalfSize;
uniform float uRadius;
uniform float4 uTintColor;
uniform float3 uAccentColor;
uniform float uIsDark;

float sdRoundRect(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + float2(r);
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
}

half4 main(float2 fragCoord) {
    float2 p = fragCoord - uCenter;
    float d = sdRoundRect(p, uHalfSize, uRadius);
    if (d > 1.2) {
        return half4(0.0);
    }

    float aa = 1.0 - smoothstep(-0.75, 1.0, d);
    float edgeBand = smoothstep(8.0, 0.0, -d);
    float topRim = smoothstep(0.0, -uHalfSize.y, p.y) * smoothstep(2.0, 0.0, abs(d));

    float3 baseCol = uTintColor.rgb;
    float3 refractedCol = mix(baseCol, uAccentColor, edgeBand * 0.16);
    float rimIntensity = topRim * (uIsDark > 0.5 ? 0.14 : 0.45);
    float3 col = refractedCol + float3(rimIntensity);

    float outAlpha = clamp(uTintColor.a * 0.90 + rimIntensity * 0.18, 0.0, 0.94) * aa;
    return half4(col * outAlpha, outAlpha);
}
"""
