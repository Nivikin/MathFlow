package com.mathflow.app.ui

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mathflow.app.R
import com.mathflow.app.ui.theme.liquidGlassSurfaceColor
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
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

@Composable
fun LiquidGlassNavBar(
    pagerProgressProvider: () -> Float,
    isDark: Boolean,
    isAmoled: Boolean,
    onSelectTab: (Int) -> Unit,
    onScrubToFraction: suspend (Float) -> Unit,
    onSettleToTab: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val tabCount = 3
    val maxFraction = (tabCount - 1).toFloat()
    val colorScheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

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
    val stretchAnim = remember { Animatable(0f) }
    val scrubChannel = remember { Channel<Float>(Channel.CONFLATED) }

    LaunchedEffect(onScrubToFraction) {
        for (frac in scrubChannel) {
            onScrubToFraction(frac)
        }
    }

    val stretchProvider: () -> Float = remember { { stretchAnim.value } }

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
                .pointerInput(Unit) {
                    var startTab = 0
                    var startFrac = 0f
                    var cumulativeDx = 0f
                    val velocityTracker = VelocityTracker()
                    detectHorizontalDragGestures(
                        onDragStart = {
                            velocityTracker.resetTracking()
                            startFrac = pagerProgressProvider().coerceIn(0f, maxFraction)
                            startTab = startFrac.roundToInt().coerceIn(0, tabCount - 1)
                            cumulativeDx = 0f
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            velocityTracker.addPosition(change.uptimeMillis, change.position)
                            val tabSpan = (pillWidthPx / tabCount.toFloat()).coerceAtLeast(1f)
                            cumulativeDx += dragAmount
                            val targetFraction = (startFrac + cumulativeDx / tabSpan).coerceIn(0f, maxFraction)
                            val targetStretch = (abs(dragAmount) / 36f).coerceIn(0f, 0.7f)
                            scrubChannel.trySend(targetFraction)
                            scope.launch {
                                stretchAnim.snapTo(stretchAnim.value * 0.5f + targetStretch * 0.5f)
                            }
                        },
                        onDragEnd = {
                            val currentFrac = pagerProgressProvider().coerceIn(0f, maxFraction)
                            val velX = velocityTracker.calculateVelocity().x
                            val targetTab = resolveLiquidLensTargetTab(currentFrac, velX, startTab, tabCount)
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSettleToTab(targetTab)
                            scope.launch {
                                stretchAnim.animateTo(
                                    targetValue = 0f,
                                    animationSpec = spring(dampingRatio = 0.92f, stiffness = 480f)
                                )
                            }
                        },
                        onDragCancel = {
                            val fallbackTab = pagerProgressProvider().roundToInt().coerceIn(0, tabCount - 1)
                            onSettleToTab(fallbackTab)
                            scope.launch {
                                stretchAnim.animateTo(
                                    targetValue = 0f,
                                    animationSpec = spring(dampingRatio = 0.92f, stiffness = 480f)
                                )
                            }
                        }
                    )
                }
                .liquidGlassLensBackground(
                    tabCount = tabCount,
                    fractionProvider = pagerProgressProvider,
                    stretchProvider = stretchProvider,
                    lensTint = lensTintColor,
                    accentColor = colorScheme.primary,
                    isDark = isDark
                )
        ) {
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val activeTint = if (isDark) colorScheme.onPrimaryContainer else colorScheme.primary
                val idleTint = colorScheme.onSurfaceVariant
                LiquidNavTab(
                    label = "Калькулятор",
                    iconRes = R.drawable.ic_calculate,
                    index = 0,
                    selectedTint = activeTint,
                    unselectedTint = idleTint,
                    fractionProvider = pagerProgressProvider,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelectTab(0)
                    },
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
                LiquidNavTab(
                    label = "Инструменты",
                    iconRes = R.drawable.ic_tools,
                    index = 1,
                    selectedTint = activeTint,
                    unselectedTint = idleTint,
                    fractionProvider = pagerProgressProvider,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelectTab(1)
                    },
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
                LiquidNavTab(
                    label = "История",
                    iconRes = R.drawable.ic_history,
                    index = 2,
                    selectedTint = activeTint,
                    unselectedTint = idleTint,
                    fractionProvider = pagerProgressProvider,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelectTab(2)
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
    isDark: Boolean
): Modifier = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
    liquidGlassLensApi33(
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
    tabCount: Int,
    fractionProvider: () -> Float,
    stretchProvider: () -> Float,
    lensTint: Color,
    accentColor: Color,
    isDark: Boolean
): Modifier = drawWithCache {
    val shader = RuntimeShader(LIQUID_GLASS_LENS_AGSL)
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
            brush = Brush.verticalGradient(
                colors = listOf(fillTop, fillBottom),
                startY = top,
                endY = top + lensH
            ),
            topLeft = Offset(left, top),
            size = Size(lensW, lensH),
            cornerRadius = cr
        )

        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(edgeTop, edgeBottom),
                startY = top,
                endY = top + lensH
            ),
            topLeft = Offset(left, top),
            size = Size(lensW, lensH),
            cornerRadius = cr,
            style = Stroke(width = strokePx)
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
                val closeness = (1f - abs(fractionProvider() - index)).coerceIn(0f, 1f)
                val s = 1f + 0.04f * closeness
                scaleX = s
                scaleY = s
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
