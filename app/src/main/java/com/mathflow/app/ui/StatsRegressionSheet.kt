package com.mathflow.app.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mathflow.app.R
import com.mathflow.app.engine.MathDisplayFormatter
import com.mathflow.app.engine.NumericExpressionEngine
import com.mathflow.app.engine.RegressionModel
import com.mathflow.app.engine.RegressionResult
import com.mathflow.app.engine.StatsRegressionEngine
import com.mathflow.app.ui.components.LiquidSegmentedSlider
import com.mathflow.app.ui.components.LiquidTogglePill
import com.mathflow.app.ui.components.MathFlowChromeTokens
import com.mathflow.app.ui.components.MathFlowTopBar

@Composable
fun StatsRegressionScreen(
    precision: Int,
    decimalSeparator: Char,
    onClose: () -> Unit,
    onOpenRegressionGraph: (RegressionResult) -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Статистика, 1 = Регрессия, 2 = Гипотезы
    var sampleInput by remember { mutableStateOf("2, 4, 4, 4, 5, 5, 7, 9") }

    val pointXs = remember { mutableStateListOf("1", "2", "3", "4", "5") }
    val pointYs = remember { mutableStateListOf("2,1", "3,9", "6,2", "7,8", "10,1") }
    var regressionModel by remember { mutableStateOf(RegressionModel.LINEAR) }

    val fmt: (Double) -> String = { v ->
        MathDisplayFormatter.format(NumericExpressionEngine.formatApproximation(v, precision.coerceAtMost(6)), decimalSeparator)
    }

    val tabDescriptive = stringResource(R.string.stats_tab_descriptive)
    val tabRegression = stringResource(R.string.stats_tab_regression)
    val tabHypotheses = stringResource(R.string.stats_tab_hypotheses)
    val sampleInputCd = stringResource(R.string.stats_sample_cd)

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize()) {
            MathFlowTopBar(
                title = stringResource(R.string.stats_title),
                onBack = onClose
            )

            // Unified Liquid Glass segmented slider (Stats | Regression | Hypotheses)
            LiquidSegmentedSlider(
                options = listOf(0, 1, 2),
                selected = selectedTab,
                label = {
                    when (it) {
                        0 -> tabDescriptive
                        1 -> tabRegression
                        else -> tabHypotheses
                    }
                },
                onSelect = { selectedTab = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp),
                height = MathFlowChromeTokens.SegmentedHeight,
                cornerRadius = MathFlowChromeTokens.SegmentedCornerRadius,
                fontSize = 12.sp
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (selectedTab == 0) {
                    Card(
                        shape = RoundedCornerShape(22.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    stringResource(R.string.stats_sample_x),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = { sampleInput = "" }) {
                                    Text(stringResource(R.string.stats_clear), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            OutlinedTextField(
                                value = sampleInput,
                                onValueChange = { sampleInput = it },
                                modifier = Modifier.fillMaxWidth().semantics {
                                    contentDescription = sampleInputCd
                                },
                                placeholder = { Text(stringResource(R.string.stats_sample_placeholder)) },
                                singleLine = false,
                                maxLines = 4
                            )
                        }
                    }

                    val statsOutcome = remember(sampleInput) {
                        runCatching {
                            val nums = StatsRegressionEngine.parseSampleNumbers(sampleInput)
                            StatsRegressionEngine.computeStats(nums)
                        }
                    }
                    statsOutcome.fold(
                        onSuccess = { s ->
                            val modeStr = if (s.modes.isEmpty()) "—" else s.modes.joinToString("; ", transform = fmt)
                            val rows = listOf(
                                stringResource(R.string.stats_metric_count) to s.n.toString(),
                                stringResource(R.string.stats_metric_sum) to fmt(s.sum),
                                stringResource(R.string.stats_metric_mean) to fmt(s.mean),
                                stringResource(R.string.stats_metric_median) to fmt(s.median),
                                stringResource(R.string.stats_metric_mode) to modeStr,
                                stringResource(R.string.stats_metric_min_max) to "${fmt(s.min)} / ${fmt(s.max)}",
                                stringResource(R.string.stats_metric_sample_var) to (s.sampleVariance?.let(fmt) ?: "—"),
                                stringResource(R.string.stats_metric_pop_var) to fmt(s.populationVariance),
                                stringResource(R.string.stats_metric_sample_sd) to (s.sampleStdDev?.let(fmt) ?: "—"),
                                stringResource(R.string.stats_metric_pop_sd) to fmt(s.populationStdDev)
                            )
                            Card(
                                shape = RoundedCornerShape(22.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    rows.chunked(2).forEach { pair ->
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                            pair.forEach { (k, v) ->
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(k, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                    Text(v, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                                                }
                                            }
                                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        },
                        onFailure = { err ->
                            Text(
                                err.message ?: stringResource(R.string.stats_enter_numbers_hint),
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                        }
                    )
                } else if (selectedTab == 1) {
                    // Regression model selector using full LiquidSegmentedSlider
                    LiquidSegmentedSlider(
                        options = RegressionModel.entries,
                        selected = regressionModel,
                        label = { it.label },
                        onSelect = { regressionModel = it },
                        modifier = Modifier.fillMaxWidth(),
                        height = 36.dp,
                        cornerRadius = 15.dp,
                        fontSize = 10.5.sp,
                        horizontalItemPadding = 2.dp
                    )

                    val regOutcome = remember(pointXs.toList(), pointYs.toList(), regressionModel, precision) {
                        runCatching {
                            val pairs = pointXs.indices.mapNotNull { idx ->
                                val x = StatsRegressionEngine.parseNumber(pointXs[idx])
                                val y = StatsRegressionEngine.parseNumber(pointYs[idx])
                                if (x != null && y != null) x to y else null
                            }
                            StatsRegressionEngine.computeRegression(pairs, regressionModel, precision.coerceAtMost(6))
                        }
                    }

                    regOutcome.fold(
                        onSuccess = { reg ->
                            val formattedEq = MathDisplayFormatter.format(reg.equationText, decimalSeparator)
                            val r2Text = fmt(reg.rSquared)
                            Card(
                                shape = RoundedCornerShape(22.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            formattedEq,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            "R² = $r2Text",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    Button(
                                        onClick = { onOpenRegressionGraph(reg) },
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(14.dp)
                                    ) {
                                        Text(stringResource(R.string.stats_open_graph), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        },
                        onFailure = { err ->
                            Text(
                                err.message ?: stringResource(R.string.stats_check_points_hint),
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                        }
                    )

                    // Table of X, Y pairs
                    Card(
                        shape = RoundedCornerShape(22.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text("X", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                                Spacer(Modifier.width(8.dp))
                                Text("Y", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                                Spacer(Modifier.width(40.dp))
                            }
                            for (i in pointXs.indices) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    OutlinedTextField(
                                        value = pointXs[i],
                                        onValueChange = { pointXs[i] = it },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    OutlinedTextField(
                                        value = pointYs[i],
                                        onValueChange = { pointYs[i] = it },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = {
                                            if (pointXs.size > 2) {
                                                pointXs.removeAt(i)
                                                pointYs.removeAt(i)
                                            }
                                        },
                                        enabled = pointXs.size > 2,
                                        modifier = Modifier.size(40.dp)
                                    ) {
                                        Text("✕", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                            OutlinedButton(
                                onClick = {
                                    val nextX = (pointXs.size + 1).toString()
                                    pointXs.add(nextX)
                                    pointYs.add("0")
                                },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Text(stringResource(R.string.stats_add_point), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                } else {
                    StatisticalInferencePanel(
                        precision = precision,
                        decimalSeparator = decimalSeparator
                    )
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}
