package com.mathflow.app.ui

import androidx.activity.BackEventCompat
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

/**
 * Shared One UI horizontal slide + live Predictive Back host container for root overlays.
 * Uses graphicsLayer reads only so swipe progress animates at 120 FPS with 0 recompositions.
 */
@Composable
internal fun OverlayPredictiveBackContainer(
    overlayTransitionAnim: Animatable<Float, AnimationVector1D>,
    predictiveProgressAnim: Animatable<Float, AnimationVector1D>,
    predictiveEdge: Int,
    reduceMotion: Boolean,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                val enterT = overlayTransitionAnim.value.coerceIn(0f, 1f)
                val backProgress = if (reduceMotion) 0f else predictiveProgressAnim.value
                val swipeDir = if (predictiveEdge == BackEventCompat.EDGE_RIGHT) -1f else 1f
                val s = 1f - 0.10f * backProgress
                scaleX = s
                scaleY = s
                translationX = (1f - enterT) * size.width * 0.28f + swipeDir * size.width * 0.08f * backProgress
                alpha = (enterT * 1.15f).coerceIn(0f, 1f)
                if (backProgress > 0.005f) {
                    shape = RoundedCornerShape((24f * backProgress).dp)
                    clip = true
                } else {
                    clip = false
                }
            }
            .background(MaterialTheme.colorScheme.background)
            .imePadding(),
        content = content
    )
}