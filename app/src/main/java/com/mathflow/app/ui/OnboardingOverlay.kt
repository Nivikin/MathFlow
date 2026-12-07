package com.mathflow.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mathflow.app.ui.components.isReduceMotionEnabled
import com.mathflow.app.ui.theme.liquidGlassBorderBrush
import com.mathflow.app.ui.theme.liquidGlassSurfaceColor
import kotlin.math.abs

enum class OnboardingStep(
    val stepNumber: Int,
    val title: String,
    val description: String,
    val hint: String
) {
    LIVE_SCRUB(
        stepNumber = 1,
        title = "Живой пересчёт чисел",
        description = "Зажмите любое число в формуле и потяните палец влево или вправо — ответ обновится на лету.",
        hint = "Удерживайте «15» в примере и сдвиньте вправо"
    ),
    PULL_HISTORY(
        stepNumber = 2,
        title = "Быстрая история расчётов",
        description = "Потяните карточку формулы вниз за верхнюю полоску, чтобы быстро вставить недавний результат.",
        hint = "Потяните верхнюю карточку вниз"
    ),
    MODE_SLIDER(
        stepNumber = 3,
        title = "Жидкий слайдер режимов",
        description = "Коснитесь или проведите пальцем по капсуле режимов: Основные, Алгебра, Триг., Анализ.",
        hint = "Переключите режим вверху клавиатуры"
    ),
    SOLVE_AND_CHIPS(
        stepNumber = 4,
        title = "Точный ответ и шаги решения",
        description = "Нажмите «=», чтобы увидеть точную дробь с радикалом, десятичный вид и пошаговый разбор.",
        hint = "Нажмите «=» или «Готово»"
    );

    fun next(): OnboardingStep? = entries.getOrNull(ordinal + 1)
}

data class OnboardingAnchorBounds(
    val displayCardRect: Rect? = null,
    val formulaNumberRect: Rect? = null,
    val topHandleRect: Rect? = null,
    val modeSliderRect: Rect? = null,
    val equalsAreaRect: Rect? = null
) {
    fun rectFor(step: OnboardingStep): Rect? = when (step) {
        OnboardingStep.LIVE_SCRUB -> formulaNumberRect ?: displayCardRect
        OnboardingStep.PULL_HISTORY -> topHandleRect ?: displayCardRect
        OnboardingStep.MODE_SLIDER -> modeSliderRect
        OnboardingStep.SOLVE_AND_CHIPS -> equalsAreaRect ?: displayCardRect
    }
}

object OnboardingDemo {
    const val DEMO_EXPRESSION = "2*15+sin(60)"

    fun advanceStep(current: OnboardingStep): OnboardingStep? = current.next()

    fun isSpotlightOnTopHalf(step: OnboardingStep): Boolean = when (step) {
        OnboardingStep.LIVE_SCRUB, OnboardingStep.PULL_HISTORY -> true
        OnboardingStep.MODE_SLIDER -> false
        OnboardingStep.SOLVE_AND_CHIPS -> false
    }
}

/**
 * Interactive non-blocking spotlight coach for first-launch discovery.
 * Target regions stay 100% interactive while [visible] is true; when [visible] is false
 * it mounts zero composables and zero infinite animations (0% idle overhead).
 */
@Composable
fun OnboardingOverlay(
    visible: Boolean,
    step: OnboardingStep,
    stepCompleted: Boolean,
    anchors: OnboardingAnchorBounds,
    onNextOrFinish: () -> Unit,
    onSkipAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (!visible) return

    BackHandler(enabled = true) {
        onSkipAll()
    }

    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.background.red < 0.5f && colorScheme.background.green < 0.5f
    val isAmoled = colorScheme.background == Color.Black
    val cardSurface = remember(colorScheme, isDark, isAmoled) {
        liquidGlassSurfaceColor(colorScheme, isDark, isAmoled, alpha = if (isDark) 0.90f else 0.96f)
    }
    val cardBorder = remember(isDark) { liquidGlassBorderBrush(isDark) }
    val primaryColor = colorScheme.primary
    val context = LocalContext.current
    val reduceMotion = remember(context) { isReduceMotionEnabled(context) }

    val targetRect = anchors.rectFor(step)

    Box(modifier = modifier.fillMaxSize()) {
        // Non-blocking translucent spotlight scrim: passes 100% of touches straight to target controls.
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
        ) {
            drawRect(color = Color.Black.copy(alpha = if (isDark) 0.54f else 0.36f))
            targetRect?.let { rect ->
                val padX = 8.dp.toPx()
                val padY = 6.dp.toPx()
                val holeTopLeft = Offset((rect.left - padX).coerceAtLeast(0f), (rect.top - padY).coerceAtLeast(0f))
                val holeSize = Size(
                    (rect.width + padX * 2f).coerceAtLeast(32.dp.toPx()),
                    (rect.height + padY * 2f).coerceAtLeast(28.dp.toPx())
                )
                drawRoundRect(
                    color = Color.Transparent,
                    topLeft = holeTopLeft,
                    size = holeSize,
                    cornerRadius = CornerRadius(18.dp.toPx(), 18.dp.toPx()),
                    blendMode = BlendMode.Clear
                )
                drawRoundRect(
                    color = primaryColor.copy(alpha = 0.85f),
                    topLeft = holeTopLeft,
                    size = holeSize,
                    cornerRadius = CornerRadius(18.dp.toPx(), 18.dp.toPx()),
                    style = Stroke(width = 2.dp.toPx())
                )
            }
        }

        val dockAtBottom = OnboardingDemo.isSpotlightOnTopHalf(step)
        Surface(
            modifier = Modifier
                .align(if (dockAtBottom) Alignment.BottomCenter else Alignment.TopCenter)
                .fillMaxWidth()
                .padding(
                    start = 16.dp,
                    end = 16.dp,
                    top = if (dockAtBottom) 0.dp else 54.dp,
                    bottom = if (dockAtBottom) 24.dp else 0.dp
                ),
            shape = RoundedCornerShape(24.dp),
            color = cardSurface,
            border = BorderStroke(1.dp, cardBorder),
            tonalElevation = 0.dp,
            shadowElevation = 0.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    StepMicroAnimation(
                        step = step,
                        reduceMotion = reduceMotion,
                        accentColor = primaryColor,
                        trackColor = colorScheme.surfaceVariant
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Шаг ${step.stepNumber} из ${OnboardingStep.entries.size}",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                            color = primaryColor,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = step.title,
                            style = MaterialTheme.typography.titleSmall.copy(fontSize = 16.sp),
                            color = colorScheme.onSurface,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                Text(
                    text = step.description,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 18.sp),
                    color = colorScheme.onSurfaceVariant
                )

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (stepCompleted) {
                        Color(0xFF1B8E4A).copy(alpha = if (isDark) 0.28f else 0.14f)
                    } else {
                        primaryColor.copy(alpha = 0.11f)
                    },
                    border = BorderStroke(
                        0.8.dp,
                        if (stepCompleted) Color(0xFF28B463).copy(alpha = 0.6f) else primaryColor.copy(alpha = 0.25f)
                    )
                ) {
                    Text(
                        text = if (stepCompleted) "Отлично! Переходим дальше…" else step.hint,
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp),
                        color = if (stepCompleted) Color(0xFF28B463) else primaryColor,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TextButton(onClick = onSkipAll) {
                        Text("Пропустить всё", color = colorScheme.onSurfaceVariant)
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OnboardingStep.entries.forEach { dotStep ->
                            val isCurrent = dotStep == step
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = if (isCurrent) primaryColor else colorScheme.outline.copy(alpha = 0.35f),
                                modifier = Modifier
                                    .width(if (isCurrent) 16.dp else 6.dp)
                                    .height(6.dp)
                            ) {}
                        }
                        Spacer(Modifier.width(4.dp))
                        val isLast = step.next() == null
                        Button(
                            onClick = onNextOrFinish,
                            shape = RoundedCornerShape(999.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = primaryColor,
                                contentColor = colorScheme.onPrimary
                            )
                        ) {
                            Text(
                                text = if (isLast) "Готово" else "Далее",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StepMicroAnimation(
    step: OnboardingStep,
    reduceMotion: Boolean,
    accentColor: Color,
    trackColor: Color
) {
    val phase = if (reduceMotion) {
        0.65f
    } else {
        val transition = rememberInfiniteTransition(label = "onboarding_micro_${step.name}")
        val animated by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1500, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "phase"
        )
        animated
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = trackColor.copy(alpha = 0.65f),
        modifier = Modifier.size(width = 52.dp, height = 38.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(6.dp)) {
            val w = size.width
            val h = size.height
            when (step) {
                OnboardingStep.LIVE_SCRUB -> {
                    val y = h * 0.52f
                    drawLine(accentColor.copy(alpha = 0.35f), Offset(2f, y), Offset(w - 2f, y), strokeWidth = 3f, cap = StrokeCap.Round)
                    val cx = 6f + (w - 12f) * phase
                    drawCircle(accentColor, radius = 5.5f, center = Offset(cx, y))
                }
                OnboardingStep.PULL_HISTORY -> {
                    val cx = w * 0.5f
                    val topY = 4f
                    val botY = topY + (h - 10f) * phase
                    drawLine(accentColor.copy(alpha = 0.45f), Offset(cx, topY), Offset(cx, botY), strokeWidth = 3f, cap = StrokeCap.Round)
                    val arrow = Path().apply {
                        moveTo(cx - 5f, botY - 4f)
                        lineTo(cx, botY + 2f)
                        lineTo(cx + 5f, botY - 4f)
                    }
                    drawPath(arrow, color = accentColor, style = Stroke(width = 3f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
                OnboardingStep.MODE_SLIDER -> {
                    drawRoundRect(
                        color = accentColor.copy(alpha = 0.25f),
                        topLeft = Offset(0f, h * 0.25f),
                        size = Size(w, h * 0.5f),
                        cornerRadius = CornerRadius(h * 0.25f, h * 0.25f)
                    )
                    val pillW = w * 0.42f
                    val pillX = (w - pillW) * phase
                    drawRoundRect(
                        color = accentColor,
                        topLeft = Offset(pillX, h * 0.25f),
                        size = Size(pillW, h * 0.5f),
                        cornerRadius = CornerRadius(h * 0.25f, h * 0.25f)
                    )
                }
                OnboardingStep.SOLVE_AND_CHIPS -> {
                    val cx = w * 0.5f
                    val cy = h * 0.5f
                    val r = minOf(w, h) * 0.36f * (0.85f + 0.15f * abs(phase - 0.5f) * 2f)
                    drawCircle(accentColor.copy(alpha = 0.22f), radius = r + 3f, center = Offset(cx, cy))
                    drawCircle(accentColor, radius = r, center = Offset(cx, cy))
                    drawLine(Color.White, Offset(cx - 5f, cy - 2f), Offset(cx + 5f, cy - 2f), strokeWidth = 2.4f, cap = StrokeCap.Round)
                    drawLine(Color.White, Offset(cx - 5f, cy + 2f), Offset(cx + 5f, cy + 2f), strokeWidth = 2.4f, cap = StrokeCap.Round)
                }
            }
        }
    }
}
