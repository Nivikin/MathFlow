package com.mathflow.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.mathflow.app.ui.theme.currentLiquidPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mathflow.app.R
import com.mathflow.app.engine.ConfidenceInterval
import com.mathflow.app.engine.EngineStrings
import com.mathflow.app.engine.HypothesisTestResult
import com.mathflow.app.engine.MathDisplayFormatter
import com.mathflow.app.engine.StatisticalInferenceEngine
import com.mathflow.app.engine.StatsRegressionEngine
import com.mathflow.app.ui.components.LiquidSegmentedSlider
import com.mathflow.app.ui.components.LiquidTogglePill
import com.mathflow.app.ui.theme.liquidGlassBorderBrush
import com.mathflow.app.ui.theme.liquidGlassSurfaceColor
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

private enum class InferenceTestType {
    ONE_SAMPLE,
    WELCH,
    PAIRED,
    CHI_SQUARE;

    val label: String
        get() = when (this) {
            ONE_SAMPLE -> EngineStrings.t("Одновыборочный t", "One-sample t")
            WELCH -> EngineStrings.t("Две выборки (Уэлч)", "Two-sample (Welch)")
            PAIRED -> EngineStrings.t("Парный t", "Paired t")
            CHI_SQUARE -> EngineStrings.t("χ² согласие", "χ² goodness of fit")
        }

    val shortLabel: String
        get() = when (this) {
            ONE_SAMPLE -> "t-1"
            WELCH -> EngineStrings.t("Уэлч", "Welch")
            PAIRED -> EngineStrings.t("Парн.", "Paired")
            CHI_SQUARE -> "χ²"
        }
}

private data class InferencePlot(
    val xMin: Double,
    val xMax: Double,
    val pdf: (Double) -> Double,
    val leftTail: Double?,
    val rightTail: Double?
)

private data class InferenceOutcome(
    val result: HypothesisTestResult,
    val interval: ConfidenceInterval?,
    val intervalLabel: String?,
    val plot: InferencePlot,
    val isChiSquare: Boolean = false
)

@Composable
fun StatisticalInferencePanel(
    precision: Int,
    decimalSeparator: Char
) {
    val colorScheme = MaterialTheme.colorScheme
    val liquid = currentLiquidPalette()
    val isDark = liquid.isDark
    val glassSurface = liquid.cardSurface
    val glassBorder = liquid.cardBorder

    var testType by remember { mutableStateOf(InferenceTestType.ONE_SAMPLE) }
    var alpha by remember { mutableDoubleStateOf(0.05) }
    var sample1Input by remember { mutableStateOf("5.2 5.8 6.1 5.5 5.9 6.2 5.7 5.4") }
    var sample2Input by remember { mutableStateOf("4.9 5.1 5.3 5.0 5.2 4.8 5.1 4.9") }
    var mu0Input by remember { mutableStateOf("5.0") }
    var observedInput by remember { mutableStateOf("18 22 20 20") }
    var expectedInput by remember { mutableStateOf("20 20 20 20") }

    val format: (Double) -> String = { value ->
        val text = when {
            value != 0.0 && (abs(value) < 1e-4 || abs(value) >= 1e7) ->
                String.format(Locale.ROOT, "%.3e", value)
            else -> String.format(Locale.ROOT, "%.5f", value)
                .trimEnd('0')
                .trimEnd('.')
        }
        MathDisplayFormatter.format(text, decimalSeparator)
    }

    val enterMu0Err = stringResource(R.string.stats_err_enter_mu0)

    val outcome by produceState<Result<InferenceOutcome>?>(
        initialValue = null,
        testType, alpha, sample1Input, sample2Input, mu0Input, observedInput, expectedInput, enterMu0Err
    ) {
        value = withContext(Dispatchers.Default) {
            runCatching {
                when (testType) {
                    InferenceTestType.ONE_SAMPLE -> {
                        val sample = StatsRegressionEngine.parseSampleNumbers(sample1Input).toDoubleArray()
                        val mu0 = StatsRegressionEngine.parseNumber(mu0Input)
                            ?: throw IllegalArgumentException(enterMu0Err)
                        val result = StatisticalInferenceEngine.oneSampleTTest(sample, mu0, alpha)
                        val ci = StatisticalInferenceEngine.confidenceIntervalMean(sample, 1.0 - alpha)
                        InferenceOutcome(
                            result,
                            ci,
                            "μ",
                            InferencePlot(
                                xMin = -max(4.0, abs(result.statistic) + 1.0),
                                xMax = max(4.0, abs(result.statistic) + 1.0),
                                pdf = { StatisticalInferenceEngine.studentTPdf(it, result.degreesOfFreedom) },
                                leftTail = -abs(result.statistic),
                                rightTail = abs(result.statistic)
                            )
                        )
                    }
                    InferenceTestType.WELCH -> {
                        val sample1 = StatsRegressionEngine.parseSampleNumbers(sample1Input).toDoubleArray()
                        val sample2 = StatsRegressionEngine.parseSampleNumbers(sample2Input).toDoubleArray()
                        val result = StatisticalInferenceEngine.welchTTest(sample1, sample2, alpha)
                        val ci = StatisticalInferenceEngine.confidenceIntervalDifference(
                            sample1, sample2, 1.0 - alpha
                        )
                        InferenceOutcome(
                            result,
                            ci,
                            "μ₁ − μ₂",
                            InferencePlot(
                                xMin = -max(4.0, abs(result.statistic) + 1.0),
                                xMax = max(4.0, abs(result.statistic) + 1.0),
                                pdf = { StatisticalInferenceEngine.studentTPdf(it, result.degreesOfFreedom) },
                                leftTail = -abs(result.statistic),
                                rightTail = abs(result.statistic)
                            )
                        )
                    }
                    InferenceTestType.PAIRED -> {
                        val sample1 = StatsRegressionEngine.parseSampleNumbers(sample1Input).toDoubleArray()
                        val sample2 = StatsRegressionEngine.parseSampleNumbers(sample2Input).toDoubleArray()
                        val result = StatisticalInferenceEngine.pairedTTest(sample1, sample2, alpha)
                        InferenceOutcome(
                            result,
                            null,
                            null,
                            InferencePlot(
                                xMin = -max(4.0, abs(result.statistic) + 1.0),
                                xMax = max(4.0, abs(result.statistic) + 1.0),
                                pdf = { StatisticalInferenceEngine.studentTPdf(it, result.degreesOfFreedom) },
                                leftTail = -abs(result.statistic),
                                rightTail = abs(result.statistic)
                            )
                        )
                    }
                    InferenceTestType.CHI_SQUARE -> {
                        val observed = StatsRegressionEngine.parseSampleNumbers(observedInput).toDoubleArray()
                        val expected = StatsRegressionEngine.parseSampleNumbers(expectedInput).toDoubleArray()
                        val result = StatisticalInferenceEngine.chiSquaredTest(observed, expected, alpha)
                        val df = result.degreesOfFreedom
                        InferenceOutcome(
                            result,
                            null,
                            null,
                            InferencePlot(
                                xMin = 0.0,
                                xMax = max(result.statistic * 1.35, df + 4.0 * sqrt(2.0 * df) + 1.0),
                                pdf = { StatisticalInferenceEngine.chiSquaredPdf(it, df) },
                                leftTail = null,
                                rightTail = result.statistic
                            ),
                            isChiSquare = true
                        )
                    }
                }
            }
        }
    }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = glassSurface,
        border = BorderStroke(1.dp, glassBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val selectTestCd = stringResource(R.string.stats_select_test_cd, testType.label)

            Text(
                stringResource(R.string.stats_hypothesis_testing),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                stringResource(R.string.stats_inference_subtitle, testType.label),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            LiquidSegmentedSlider(
                options = InferenceTestType.entries,
                selected = testType,
                label = { it.shortLabel },
                onSelect = { testType = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = selectTestCd },
                height = 36.dp,
                cornerRadius = 16.dp,
                fontSize = 11.5.sp
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "α",
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.weight(1f)
                )
                LiquidTogglePill(
                    options = listOf(0.01, 0.05, 0.10),
                    selected = alpha,
                    label = { format(it) },
                    onSelect = { alpha = it },
                    modifier = Modifier.weight(2f),
                    height = 34.dp,
                    fontSize = 11.sp
                )
            }

            SampleField(
                label = stringResource(if (testType == InferenceTestType.CHI_SQUARE) R.string.stats_observed_freq else R.string.stats_sample_1),
                value = if (testType == InferenceTestType.CHI_SQUARE) observedInput else sample1Input,
                onValueChange = {
                    if (testType == InferenceTestType.CHI_SQUARE) observedInput = it else sample1Input = it
                },
                contentDescription = stringResource(R.string.stats_sample_1_cd)
            )

            when (testType) {
                InferenceTestType.ONE_SAMPLE -> {
                    OutlinedTextField(
                        value = mu0Input,
                        onValueChange = { mu0Input = it },
                        label = { Text(stringResource(R.string.stats_null_mean)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                InferenceTestType.WELCH,
                InferenceTestType.PAIRED -> {
                    SampleField(
                        label = stringResource(R.string.stats_sample_2),
                        value = sample2Input,
                        onValueChange = { sample2Input = it },
                        contentDescription = stringResource(R.string.stats_sample_2_cd)
                    )
                }
                InferenceTestType.CHI_SQUARE -> {
                    SampleField(
                        label = stringResource(R.string.stats_expected_freq),
                        value = expectedInput,
                        onValueChange = { expectedInput = it },
                        contentDescription = stringResource(R.string.stats_expected_freq)
                    )
                }
            }

            val currentOutcome = outcome
            if (currentOutcome == null) {
                Text(
                    stringResource(R.string.stats_computing),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium
                )
            } else {
                currentOutcome.fold(
                    onSuccess = { data ->
                        ResultCard(data, alpha, format)
                    },
                    onFailure = { error ->
                        Text(
                            error.message ?: stringResource(R.string.stats_check_input),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                )
            }
        }
    }
}

@Composable
private fun SampleField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    contentDescription: String
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        placeholder = { Text(stringResource(R.string.stats_numbers_placeholder)) },
        singleLine = false,
        maxLines = 4,
        modifier = Modifier
            .fillMaxWidth()
            .semantics { this.contentDescription = contentDescription }
    )
}

@Composable
private fun ResultCard(
    outcome: InferenceOutcome,
    alpha: Double,
    format: (Double) -> String
) {
    val result = outcome.result
    val decisionColor = if (result.rejectNull) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.primary
    }
    val statisticLabel = if (outcome.isChiSquare) "χ²" else "t"

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            result.testName,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            result.nullHypothesis + " · " + result.alternative,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Metric(stringResource(R.string.stats_statistic_label, statisticLabel), format(result.statistic))
            Metric("p-value", formatP(result.pValue, format))
            Metric("df", format(result.degreesOfFreedom))
        }
        Text(
            stringResource(if (result.rejectNull) R.string.stats_reject_h0 else R.string.stats_fail_reject_h0),
            color = decisionColor,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            result.interpretation,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        outcome.interval?.let { ci ->
            Text(
                formatInterval(ci, outcome.intervalLabel ?: "μ", format),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            stringResource(R.string.stats_shaded_pvalue),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        DistributionPlotCanvas(
            plot = outcome.plot,
            accessibilitySummary = stringResource(R.string.stats_dist_plot_cd, result.testName, formatP(result.pValue, format))
        )
    }
}

@Composable
private fun Metric(label: String, value: String) {
    Column {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            value,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun DistributionPlotCanvas(
    plot: InferencePlot,
    accessibilitySummary: String
) {
    val curveColor = MaterialTheme.colorScheme.primary
    val shadeColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
    val axisColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
    val density = LocalDensity.current
    val curveStroke = remember(density) {
        Stroke(width = with(density) { 2.2.dp.toPx() }, cap = StrokeCap.Round, join = StrokeJoin.Round)
    }
    val shadePath = remember { Path() }
    val linePath = remember { Path() }
    val samples = 220
    val sampled = remember(plot) {
        val values = DoubleArray(samples + 1) { index ->
            val x = plot.xMin + (plot.xMax - plot.xMin) * index / samples
            plot.pdf(x).takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
        }
        val maxVal = values.maxOrNull()?.takeIf { it > 0.0 } ?: 1.0
        values to maxVal
    }

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(132.dp)
            .semantics { contentDescription = accessibilitySummary }
    ) {
        if (plot.xMax <= plot.xMin) return@Canvas
        val (values, maxValue) = sampled
        val topPadding = 8.dp.toPx()
        val baseline = size.height - 10.dp.toPx()
        val usableHeight = (baseline - topPadding).coerceAtLeast(1f)

        fun xToPx(x: Double): Float =
            ((x - plot.xMin) / (plot.xMax - plot.xMin)).toFloat() * size.width

        fun yToPx(y: Double): Float =
            baseline - (y / maxValue).toFloat() * usableHeight

        fun shade(from: Double, to: Double) {
            if (to <= from) return
            shadePath.reset()
            shadePath.moveTo(xToPx(from), baseline)
            var index = 0
            while (index <= samples) {
                val x = plot.xMin + (plot.xMax - plot.xMin) * index / samples
                if (x in from..to) shadePath.lineTo(xToPx(x), yToPx(values[index]))
                index++
            }
            shadePath.lineTo(xToPx(to), baseline)
            shadePath.close()
            drawPath(shadePath, shadeColor)
        }

        plot.leftTail?.let { shade(plot.xMin, it.coerceAtLeast(plot.xMin)) }
        plot.rightTail?.let { shade(it.coerceAtMost(plot.xMax), plot.xMax) }

        linePath.reset()
        values.forEachIndexed { index, value ->
            val x = plot.xMin + (plot.xMax - plot.xMin) * index / samples
            val point = Offset(xToPx(x), yToPx(value))
            if (index == 0) linePath.moveTo(point.x, point.y) else linePath.lineTo(point.x, point.y)
        }
        drawPath(linePath, curveColor, style = curveStroke)
        drawLine(axisColor, Offset(0f, baseline), Offset(size.width, baseline), 1.dp.toPx())
    }
}

private fun formatP(value: Double, format: (Double) -> String): String {
    return when {
        value == 0.0 -> "0"
        value < 0.0001 -> format(value)
        else -> format(value)
    }
}

@Composable
private fun formatInterval(
    ci: ConfidenceInterval,
    parameter: String,
    format: (Double) -> String
): String {
    val level = (ci.confidenceLevel * 100.0).let {
        if (abs(it - it.toInt()) < 1e-9) it.toInt().toString() else String.format(Locale.ROOT, "%.1f", it)
    }
    return stringResource(R.string.stats_confidence_interval, level, parameter, format(ci.lower), format(ci.upper))
}
