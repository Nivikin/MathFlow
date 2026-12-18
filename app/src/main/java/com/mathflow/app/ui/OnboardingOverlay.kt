package com.mathflow.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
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
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mathflow.app.R
import com.mathflow.app.engine.EngineStrings
import com.mathflow.app.ui.components.LocalReduceMotion
import com.mathflow.app.ui.theme.currentLiquidPalette
import com.mathflow.app.ui.theme.liquidGlassSurfaceColor
import kotlinx.coroutines.launch
import kotlin.math.abs

enum class OnboardingStep(
    val stepNumber: Int,
    private val titleRu: String,
    private val titleEn: String,
    private val descRu: String,
    private val descEn: String,
    private val hintRu: String,
    private val hintEn: String
) {
    LIVE_SCRUB(
        stepNumber = 1,
        titleRu = "Живой пересчёт чисел",
        titleEn = "Live number scrubbing",
        descRu = "Удерживайте число в формуле полсекунды и потяните вправо или влево — ответ пересчитается на лету.",
        descEn = "Press and hold any number in the formula for half a second, then drag left or right to recalculate live.",
        hintRu = "Зажмите «15» в формуле и сдвиньте вправо",
        hintEn = "Hold “15” in the formula and drag right"
    ),
    PULL_HISTORY(
        stepNumber = 2,
        titleRu = "Быстрая история расчётов",
        titleEn = "Quick calculation history",
        descRu = "Потяните карточку формулы вниз за верхнюю полоску, чтобы быстро вставить недавний результат.",
        descEn = "Pull down the top handle of the display card to quickly insert a recent result.",
        hintRu = "Потяните верхнюю карточку вниз",
        hintEn = "Pull the top display card down"
    ),
    MODE_SLIDER(
        stepNumber = 3,
        titleRu = "Жидкий слайдер режимов",
        titleEn = "Liquid mode slider",
        descRu = "Коснитесь или проведите пальцем по капсуле режимов: Основные, Алгебра, Триг., Анализ.",
        descEn = "Tap or swipe the mode pill to switch between Basic, Algebra, Trig, and Analysis.",
        hintRu = "Переключите режим вверху клавиатуры",
        hintEn = "Switch the mode above the keypad"
    ),
    SOLVE_AND_CHIPS(
        stepNumber = 4,
        titleRu = "Точный ответ и шаги решения",
        titleEn = "Exact results & step-by-step",
        descRu = "Нажмите «=», чтобы увидеть точную дробь с радикалом, десятичный вид и пошаговый разбор.",
        descEn = "Tap “=” to view exact fractions with radicals, decimal approximations, and step-by-step solutions.",
        hintRu = "Нажмите «=» или «Готово»",
        hintEn = "Tap “=” or “Done”"
    );

    val title: String get() = EngineStrings.t(titleRu, titleEn)
    val description: String get() = EngineStrings.t(descRu, descEn)
    val hint: String get() = EngineStrings.t(hintRu, hintEn)

    fun next(): OnboardingStep? = entries.getOrNull(ordinal + 1)
}

@Immutable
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
    val liquid = currentLiquidPalette()
    val isDark = liquid.isDark
    val cardSurface = liquid.modalSurface
    val cardBorder = liquid.cardBorder
    val primaryColor = colorScheme.primary
    val reduceMotion = LocalReduceMotion.current
    val targetRect = anchors.rectFor(step)

    // Draw-phase spotlight animations (zero recompositions, zero GPU offscreen buffers via EvenOdd path)
    val spotLeft = remember { Animatable(0f) }
    val spotTop = remember { Animatable(0f) }
    val spotRight = remember { Animatable(0f) }
    val spotBottom = remember { Animatable(0f) }
    var spotInitialized by remember { mutableStateOf(false) }

    LaunchedEffect(targetRect, reduceMotion) {
        val r = targetRect ?: return@LaunchedEffect
        if (!spotInitialized || reduceMotion) {
            spotLeft.snapTo(r.left)
            spotTop.snapTo(r.top)
            spotRight.snapTo(r.right)
            spotBottom.snapTo(r.bottom)
            spotInitialized = true
        } else {
            val spec = spring<Float>(dampingRatio = 0.88f, stiffness = 420f)
            launch { spotLeft.animateTo(r.left, spec) }
            launch { spotTop.animateTo(r.top, spec) }
            launch { spotRight.animateTo(r.right, spec) }
            launch { spotBottom.animateTo(r.bottom, spec) }
        }
    }

    // Single shared draw-phase infinite pulse (0 recompositions per frame)
    val phaseState = if (reduceMotion) {
        remember { mutableFloatStateOf(0.55f) }
    } else {
        val transition = rememberInfiniteTransition(label = "onboarding_shared_phase")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1500, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "phase"
        )
    }

    val scrimPath = remember { Path().apply { fillType = PathFillType.EvenOdd } }
    val scrimColor = remember(isDark) { Color.Black.copy(alpha = if (isDark) 0.56f else 0.36f) }
    val spotlightStrokeColor = remember(primaryColor) { primaryColor.copy(alpha = 0.88f) }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val spotlightStroke = remember(density) { Stroke(width = with(density) { 2.dp.toPx() }) }

    Box(modifier = modifier.fillMaxSize()) {
        // Non-blocking translucent spotlight scrim using single EvenOdd Path.
        // Deliberately does NOT read infinite phaseState -> 0 full-screen redraws per second once spotlight settles!
        val spotlightDesc = stringResource(R.string.onb_spotlight_cd, step.stepNumber, step.title)
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .semantics { contentDescription = spotlightDesc }
        ) {
            scrimPath.reset()
            scrimPath.addRect(Rect(0f, 0f, size.width, size.height))
            if (spotInitialized && targetRect != null) {
                val padX = 8.dp.toPx()
                val padY = 6.dp.toPx()
                val left = (spotLeft.value - padX).coerceAtLeast(0f)
                val top = (spotTop.value - padY).coerceAtLeast(0f)
                val width = (spotRight.value - spotLeft.value + padX * 2f).coerceAtLeast(32.dp.toPx())
                val height = (spotBottom.value - spotTop.value + padY * 2f).coerceAtLeast(28.dp.toPx())
                val cr = 18.dp.toPx()
                scrimPath.addRoundRect(
                    RoundRect(
                        left = left,
                        top = top,
                        right = (left + width).coerceAtMost(size.width),
                        bottom = (top + height).coerceAtMost(size.height),
                        cornerRadius = CornerRadius(cr, cr)
                    )
                )
                drawPath(path = scrimPath, color = scrimColor)

                drawRoundRect(
                    color = spotlightStrokeColor,
                    topLeft = Offset(left, top),
                    size = Size(width.coerceAtMost(size.width - left), height.coerceAtMost(size.height - top)),
                    cornerRadius = CornerRadius(cr, cr),
                    style = spotlightStroke
                )
            } else {
                drawPath(path = scrimPath, color = scrimColor)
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
                    bottom = if (dockAtBottom) 20.dp else 0.dp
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
                AnimatedContent(
                    targetState = step,
                    transitionSpec = {
                        if (reduceMotion) {
                            fadeIn(tween(90)) togetherWith fadeOut(tween(70))
                        } else {
                            val dir = if (targetState.ordinal >= initialState.ordinal) 1 else -1
                            (fadeIn(tween(180, easing = FastOutSlowInEasing)) +
                                slideInHorizontally(spring(dampingRatio = 0.90f, stiffness = 480f)) { (it * 0.14f * dir).toInt() }) togetherWith
                                (fadeOut(tween(120)) +
                                    slideOutHorizontally(tween(140)) { (-it * 0.10f * dir).toInt() })
                        }
                    },
                    label = "onboarding_card_step"
                ) { activeStep ->
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            StepMicroAnimation(
                                step = activeStep,
                                phaseProvider = { phaseState.value },
                                accentColor = primaryColor,
                                trackColor = colorScheme.surfaceVariant
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = stringResource(R.string.onb_step_counter, activeStep.stepNumber, OnboardingStep.entries.size),
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                    color = primaryColor,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = activeStep.title,
                                    style = MaterialTheme.typography.titleSmall.copy(fontSize = 16.sp),
                                    color = colorScheme.onSurface,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        Text(
                            text = activeStep.description,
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
                                text = if (stepCompleted) stringResource(R.string.onb_step_done) else activeStep.hint,
                                style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp),
                                color = if (stepCompleted) Color(0xFF28B463) else primaryColor,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp)
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TextButton(onClick = onSkipAll) {
                        Text(stringResource(R.string.onb_skip), color = colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OnboardingStep.entries.forEach { dotStep ->
                            val isCurrent = dotStep == step
                            val dotWidth by animateDpAsState(
                                targetValue = if (isCurrent) 18.dp else 6.dp,
                                animationSpec = spring(dampingRatio = 0.85f, stiffness = 500f),
                                label = "onboarding_dot_w"
                            )
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = if (isCurrent) primaryColor else colorScheme.outline.copy(alpha = 0.35f),
                                modifier = Modifier
                                    .width(dotWidth)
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
                                text = if (isLast) stringResource(R.string.common_done) else stringResource(R.string.onb_next),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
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
    phaseProvider: () -> Float,
    accentColor: Color,
    trackColor: Color
) {
    val arrowPath = remember { Path() }
    val arrowStroke = remember { Stroke(width = 3f, cap = StrokeCap.Round, join = StrokeJoin.Round) }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = trackColor.copy(alpha = 0.65f),
        modifier = Modifier.size(width = 52.dp, height = 38.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(6.dp)) {
            val phase = phaseProvider()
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
                    arrowPath.reset()
                    arrowPath.moveTo(cx - 5f, botY - 4f)
                    arrowPath.lineTo(cx, botY + 2f)
                    arrowPath.lineTo(cx + 5f, botY - 4f)
                    drawPath(arrowPath, color = accentColor, style = arrowStroke)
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
