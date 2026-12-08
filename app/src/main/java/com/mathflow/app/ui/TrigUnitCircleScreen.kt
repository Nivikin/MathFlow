package com.mathflow.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mathflow.app.R
import com.mathflow.app.engine.NumericExpressionEngine
import com.mathflow.app.ui.components.LiquidSegmentedSlider
import com.mathflow.app.ui.theme.liquidGlassBorderBrush
import com.mathflow.app.ui.theme.liquidGlassSurfaceColor
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan
import kotlinx.coroutines.delay

private val CIRCLE_DASH = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)

private data class StandardTrigAngle(
    val deg: Int,
    val radLabel: String,
    val sinExact: String,
    val cosExact: String,
    val tanExact: String,
    val cotExact: String
)

private val STANDARD_ANGLES = listOf(
    StandardTrigAngle(0, "0", "0", "1", "0", "не опр."),
    StandardTrigAngle(30, "π/6", "1/2", "√3/2", "√3/3", "√3"),
    StandardTrigAngle(45, "π/4", "√2/2", "√2/2", "1", "1"),
    StandardTrigAngle(60, "π/3", "√3/2", "1/2", "√3", "√3/3"),
    StandardTrigAngle(90, "π/2", "1", "0", "не опр.", "0"),
    StandardTrigAngle(120, "2π/3", "√3/2", "−1/2", "−√3", "−√3/3"),
    StandardTrigAngle(135, "3π/4", "√2/2", "−√2/2", "−1", "−1"),
    StandardTrigAngle(150, "5π/6", "1/2", "−√3/2", "−√3/3", "−√3"),
    StandardTrigAngle(180, "π", "0", "−1", "0", "не опр."),
    StandardTrigAngle(210, "7π/6", "−1/2", "−√3/2", "√3/3", "√3"),
    StandardTrigAngle(225, "5π/4", "−√2/2", "−√2/2", "1", "1"),
    StandardTrigAngle(240, "4π/3", "−√3/2", "−1/2", "√3", "√3/3"),
    StandardTrigAngle(270, "3π/2", "−1", "0", "не опр.", "0"),
    StandardTrigAngle(300, "5π/3", "−√3/2", "1/2", "−√3", "−√3/3"),
    StandardTrigAngle(315, "7π/4", "−√2/2", "√2/2", "−1", "−1"),
    StandardTrigAngle(330, "11π/6", "−1/2", "√3/2", "−√3/3", "−√3")
)

private enum class TrigCircleRange(val label: String, val minDeg: Int, val maxDeg: Int) {
    ZERO_TO_2PI("[0; 2π]", 0, 360),
    MINUS_PI_TO_PI("[−π; π]", -180, 180)
}

@Composable
fun TrigUnitCircleScreen(
    angleMode: String,
    decimalSeparator: Char,
    onInsertResult: (String) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.background.red < 0.5f && colorScheme.background.green < 0.5f
    val isAmoled = colorScheme.background == Color.Black
    val glassSurface = remember(colorScheme, isDark, isAmoled) {
        liquidGlassSurfaceColor(colorScheme, isDark, isAmoled, alpha = if (isDark) 0.78f else 0.90f)
    }
    val glassBorder = remember(isDark) { liquidGlassBorderBrush(isDark) }

    var angleDeg by remember { mutableFloatStateOf(30f) }
    var lastSnappedDeg by remember { mutableIntStateOf(30) }
    var rangeMode by remember { mutableStateOf(TrigCircleRange.ZERO_TO_2PI) }
    var copiedNonce by remember { mutableIntStateOf(0) }

    LaunchedEffect(copiedNonce) {
        if (copiedNonce > 0) {
            delay(1200L)
            copiedNonce = 0
        }
    }

    fun copyQuietly(value: String) {
        val clean = value.trim()
        if (clean.isEmpty() || clean == "не опр.") return
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("MathFlow", clean))
        copiedNonce += 1
    }

    val normalizedDeg = ((angleDeg % 360f) + 360f) % 360f
    val matchedStandard = remember(normalizedDeg) {
        STANDARD_ANGLES.firstOrNull {
            val d = abs(it.deg - normalizedDeg)
            d < 0.6f || abs(360f - d) < 0.6f
        }
    }
    val rad = normalizedDeg * PI / 180.0
    val sinVal = sin(rad)
    val cosVal = cos(rad)
    val tanUndefined = abs(cosVal) < 1e-6
    val cotUndefined = abs(sinVal) < 1e-6
    val tanVal = if (tanUndefined) Double.NaN else tan(rad)
    val cotVal = if (cotUndefined) Double.NaN else cosVal / sinVal

    fun fmt(v: Double): String {
        val clean = if (abs(v) < 1e-10) 0.0 else v
        return NumericExpressionEngine.formatApproximation(clean, 5)
            .replace('.', decimalSeparator)
            .replace('-', '−')
    }

    fun updateAngleFromPointer(center: Offset, pos: Offset) {
        val dx = pos.x - center.x
        val dy = center.y - pos.y // screen Y inverted
        if (dx * dx + dy * dy < 16f) return
        var deg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
        if (deg < 0f) deg += 360f
        // Magnetic snap within 4.5° of any standard table angle
        val snap = STANDARD_ANGLES.firstOrNull {
            val d = abs(it.deg - deg)
            d <= 4.5f || abs(360f - d) <= 4.5f
        }
        if (snap != null) {
            if (lastSnappedDeg != snap.deg) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                lastSnappedDeg = snap.deg
            }
            angleDeg = snap.deg.toFloat()
        } else {
            lastSnappedDeg = -1
            angleDeg = (deg * 2f).roundToInt() / 2f
        }
    }

    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val circleStroke = remember(density) { Stroke(width = with(density) { 2.dp.toPx() }) }
    val arcStroke = remember(density) { Stroke(width = with(density) { 2.5.dp.toPx() }, cap = StrokeCap.Round) }
    val labelStyle = remember(colorScheme) {
        TextStyle(color = colorScheme.onSurfaceVariant, fontSize = 11.sp, fontWeight = FontWeight.Medium)
    }

    val displayDegInRange = if (rangeMode == TrigCircleRange.MINUS_PI_TO_PI && normalizedDeg > 180f) {
        normalizedDeg - 360f
    } else {
        normalizedDeg
    }
    val degText = String.format(Locale.ROOT, if (displayDegInRange % 1f == 0f) "%.0f°" else "%.1f°", displayDegInRange)
        .replace('.', decimalSeparator)
        .replace('-', '−')
    val radText = matchedStandard?.let { std ->
        if (rangeMode == TrigCircleRange.MINUS_PI_TO_PI && std.deg > 180) {
            when (std.deg) {
                210 -> "−5π/6"
                225 -> "−3π/4"
                240 -> "−2π/3"
                270 -> "−π/2"
                300 -> "−π/3"
                315 -> "−π/4"
                330 -> "−π/6"
                else -> std.radLabel
            }
        } else {
            std.radLabel
        }
    } ?: "${fmt(displayDegInRange * PI / 180.0)} рад"

    Surface(modifier = Modifier.fillMaxSize(), color = colorScheme.background) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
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
                            text = "Тригонометрическая окружность",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Вращайте точку · магнит к табличным углам",
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                }

                LiquidSegmentedSlider(
                    options = TrigCircleRange.entries,
                    selected = rangeMode,
                    label = { it.label },
                    onSelect = { rangeMode = it },
                    height = 34.dp,
                    cornerRadius = 15.dp,
                    fontSize = 11.5.sp
                )

                // Interactive Unit Circle Canvas
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = glassSurface,
                    border = BorderStroke(1.dp, glassBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val primary = colorScheme.primary
                    val tertiary = colorScheme.tertiary
                    val secondary = colorScheme.secondary
                    val axisColor = colorScheme.outline.copy(alpha = 0.45f)
                    val tickColor = colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                    val surfaceColor = colorScheme.surface

                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(276.dp)
                            .semantics {
                                contentDescription = "Интерактивная единичная окружность, угол $degText ($radText), sin = ${matchedStandard?.sinExact ?: fmt(sinVal)}, cos = ${matchedStandard?.cosExact ?: fmt(cosVal)}"
                            }
                            .pointerInput(Unit) {
                                detectTapGestures { offset ->
                                    updateAngleFromPointer(Offset(size.width * 0.5f, size.height * 0.5f), offset)
                                }
                            }
                            .pointerInput(Unit) {
                                detectDragGestures { change, _ ->
                                    change.consume()
                                    updateAngleFromPointer(Offset(size.width * 0.5f, size.height * 0.5f), change.position)
                                }
                            }
                    ) {
                        val cx = size.width * 0.5f
                        val cy = size.height * 0.5f
                        val r = minOf(size.width, size.height) * 0.38f

                        // Axes
                        drawLine(axisColor, Offset(cx - r * 1.24f, cy), Offset(cx + r * 1.24f, cy), 1.2.dp.toPx())
                        drawLine(axisColor, Offset(cx, cy - r * 1.24f), Offset(cx, cy + r * 1.24f), 1.2.dp.toPx())

                        // Unit circle
                        drawCircle(color = axisColor, radius = r, center = Offset(cx, cy), style = circleStroke)

                        // Standard angle notches
                        for (std in STANDARD_ANGLES) {
                            val a = std.deg * PI / 180.0
                            val px = cx + (r * cos(a)).toFloat()
                            val py = cy - (r * sin(a)).toFloat()
                            drawCircle(tickColor, radius = 2.6.dp.toPx(), center = Offset(px, py))
                        }

                        // Axis labels (0, π/2, π, 3π/2)
                        drawText(textMeasurer, "0", Offset(cx + r + 8.dp.toPx(), cy - 7.dp.toPx()), labelStyle)
                        drawText(textMeasurer, "π/2", Offset(cx - 10.dp.toPx(), cy - r - 18.dp.toPx()), labelStyle)
                        drawText(textMeasurer, "π", Offset(cx - r - 16.dp.toPx(), cy - 7.dp.toPx()), labelStyle)
                        drawText(textMeasurer, "3π/2", Offset(cx - 14.dp.toPx(), cy + r + 4.dp.toPx()), labelStyle)

                        val px = cx + (r * cosVal).toFloat()
                        val py = cy - (r * sinVal).toFloat()

                        // Angle arc
                        val arcR = r * 0.28f
                        drawArc(
                            color = primary.copy(alpha = 0.75f),
                            startAngle = 0f,
                            sweepAngle = -normalizedDeg,
                            useCenter = false,
                            topLeft = Offset(cx - arcR, cy - arcR),
                            size = Size(arcR * 2f, arcR * 2f),
                            style = arcStroke
                        )

                        // Projection dashed guides
                        drawLine(tertiary.copy(alpha = 0.45f), Offset(px, py), Offset(cx, py), 1.2.dp.toPx(), pathEffect = CIRCLE_DASH)
                        drawLine(primary.copy(alpha = 0.45f), Offset(px, py), Offset(px, cy), 1.2.dp.toPx(), pathEffect = CIRCLE_DASH)

                        // cos(θ) on X-axis (primary) & sin(θ) on Y-axis (tertiary)
                        drawLine(primary, Offset(cx, cy), Offset(px, cy), 3.2.dp.toPx(), StrokeCap.Round)
                        drawLine(tertiary, Offset(cx, cy), Offset(cx, py), 3.2.dp.toPx(), StrokeCap.Round)

                        // Radius vector
                        drawLine(secondary, Offset(cx, cy), Offset(px, py), 2.4.dp.toPx(), StrokeCap.Round)

                        // Draggable angle handle
                        drawCircle(primary.copy(alpha = 0.24f), radius = 15.dp.toPx(), center = Offset(px, py))
                        drawCircle(surfaceColor, radius = 8.dp.toPx(), center = Offset(px, py))
                        drawCircle(primary, radius = 6.dp.toPx(), center = Offset(px, py))
                    }
                }

                // Quick standard angle pills
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(0, 30, 45, 60, 90, 120, 135, 150, 180, 270).forEach { targetDeg ->
                        val std = STANDARD_ANGLES.first { it.deg == targetDeg }
                        val selected = matchedStandard?.deg == targetDeg
                        Surface(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                angleDeg = targetDeg.toFloat()
                                lastSnappedDeg = targetDeg
                            },
                            shape = RoundedCornerShape(999.dp),
                            color = if (selected) colorScheme.primary else colorScheme.surfaceVariant,
                            contentColor = if (selected) colorScheme.onPrimary else colorScheme.onSurfaceVariant
                        ) {
                            Text(
                                text = "${std.deg}° (${std.radLabel})",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                // Exact & numeric values card
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = glassSurface,
                    border = BorderStroke(1.dp, glassBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "θ = $degText  ·  $radText",
                                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.primary
                            )
                            Text(
                                text = "Тап — копировать",
                                style = MaterialTheme.typography.labelSmall,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TrigValueTile(
                                title = "sin θ",
                                exact = matchedStandard?.sinExact,
                                numeric = fmt(sinVal),
                                accent = colorScheme.tertiary,
                                onClick = { copyQuietly(matchedStandard?.sinExact ?: fmt(sinVal)) },
                                modifier = Modifier.weight(1f)
                            )
                            TrigValueTile(
                                title = "cos θ",
                                exact = matchedStandard?.cosExact,
                                numeric = fmt(cosVal),
                                accent = colorScheme.primary,
                                onClick = { copyQuietly(matchedStandard?.cosExact ?: fmt(cosVal)) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TrigValueTile(
                                title = "tan θ",
                                exact = matchedStandard?.tanExact,
                                numeric = if (tanUndefined) "не опр." else fmt(tanVal),
                                accent = colorScheme.secondary,
                                onClick = { copyQuietly(matchedStandard?.tanExact ?: if (tanUndefined) "" else fmt(tanVal)) },
                                modifier = Modifier.weight(1f)
                            )
                            TrigValueTile(
                                title = "cot θ",
                                exact = matchedStandard?.cotExact,
                                numeric = if (cotUndefined) "не опр." else fmt(cotVal),
                                accent = colorScheme.onSurface,
                                onClick = { copyQuietly(matchedStandard?.cotExact ?: if (cotUndefined) "" else fmt(cotVal)) },
                                modifier = Modifier.weight(1f)
                            )
                        }

                        // Matching roots on selected interval for sin(x) = sin(θ)
                        val sinCompanionDeg = ((180f - normalizedDeg) + 360f) % 360f
                        val sinRootsStr = listOf(normalizedDeg, sinCompanionDeg)
                            .map { d -> if (rangeMode == TrigCircleRange.MINUS_PI_TO_PI && d > 180f) d - 360f else d }
                            .distinctBy { (it * 10f).roundToInt() }
                            .sorted()
                            .joinToString("; ") { d ->
                                String.format(Locale.ROOT, if (d % 1f == 0f) "%.0f°" else "%.1f°", d)
                                    .replace('.', decimalSeparator)
                                    .replace('-', '−')
                            }
                        Text(
                            text = "Корни sin(x) = ${matchedStandard?.sinExact ?: fmt(sinVal)} на ${rangeMode.label}: $sinRootsStr",
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onSurfaceVariant
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    val insertVal = if (angleMode == "RAD") {
                                        matchedStandard?.radLabel?.replace('−', '-') ?: NumericExpressionEngine.formatApproximation(rad, 5)
                                    } else {
                                        NumericExpressionEngine.formatApproximation(displayDegInRange.toDouble(), 2)
                                    }
                                    onInsertResult(insertVal)
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Вставить угол")
                            }
                            OutlinedButton(
                                onClick = {
                                    val expr = if (angleMode == "RAD") {
                                        "sin(${matchedStandard?.radLabel ?: NumericExpressionEngine.formatApproximation(rad, 4)})"
                                    } else {
                                        "sin(${NumericExpressionEngine.formatApproximation(displayDegInRange.toDouble(), 2)})"
                                    }
                                    onInsertResult(expr)
                                },
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Text("sin(θ)")
                            }
                        }
                    }
                }
            }

            if (copiedNonce > 0) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = colorScheme.inverseSurface,
                    contentColor = colorScheme.inverseOnSurface,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp)
                ) {
                    Text(
                        text = "Скопировано",
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun TrigValueTile(
    title: String,
    exact: String?,
    numeric: String,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = colorScheme.surfaceVariant.copy(alpha = 0.55f),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(title, style = MaterialTheme.typography.labelSmall, color = colorScheme.onSurfaceVariant)
            Text(
                text = exact ?: numeric,
                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Bold,
                color = accent
            )
            if (exact != null && exact != numeric && numeric != "не опр.") {
                Text(
                    text = "≈ $numeric",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
