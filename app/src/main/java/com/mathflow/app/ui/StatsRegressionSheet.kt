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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.mathflow.app.R
import com.mathflow.app.engine.MathDisplayFormatter
import com.mathflow.app.engine.NumericExpressionEngine
import com.mathflow.app.engine.RegressionModel
import com.mathflow.app.engine.RegressionResult
import com.mathflow.app.engine.StatsRegressionEngine

@Composable
fun StatsRegressionScreen(
    precision: Int,
    decimalSeparator: Char,
    onClose: () -> Unit,
    onOpenRegressionGraph: (RegressionResult) -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Статистика, 1 = Регрессия
    var sampleInput by remember { mutableStateOf("2, 4, 4, 4, 5, 5, 7, 9") }

    val pointXs = remember { mutableStateListOf("1", "2", "3", "4", "5") }
    val pointYs = remember { mutableStateListOf("2,1", "3,9", "6,2", "7,8", "10,1") }
    var regressionModel by remember { mutableStateOf(RegressionModel.LINEAR) }

    val fmt: (Double) -> String = { v ->
        MathDisplayFormatter.format(NumericExpressionEngine.formatApproximation(v, precision.coerceAtMost(6)), decimalSeparator)
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top Bar
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClose, modifier = Modifier.size(44.dp)) {
                    Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Назад")
                }
                Text(
                    "Статистика и регрессия",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
            }

            // Tab pills
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("Статистика", "Регрессия").forEachIndexed { idx, label ->
                    val selected = selectedTab == idx
                    Surface(
                        onClick = { selectedTab = idx },
                        shape = RoundedCornerShape(999.dp),
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    ) {
                        Row(
                            modifier = Modifier.padding(vertical = 10.dp),
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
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
                                    "Выборка X",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = { sampleInput = "" }) {
                                    Text("Очистить")
                                }
                            }
                            OutlinedTextField(
                                value = sampleInput,
                                onValueChange = { sampleInput = it },
                                modifier = Modifier.fillMaxWidth().semantics {
                                    contentDescription = "Список чисел выборки"
                                },
                                placeholder = { Text("Например: 2, 4, 5, 7, 9") },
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
                                "Количество (n)" to s.n.toString(),
                                "Сумма (Σx)" to fmt(s.sum),
                                "Среднее (x̄)" to fmt(s.mean),
                                "Медиана" to fmt(s.median),
                                "Мода" to modeStr,
                                "Min / Max" to "${fmt(s.min)} / ${fmt(s.max)}",
                                "Дисперсия выб. (s²)" to (s.sampleVariance?.let(fmt) ?: "—"),
                                "Дисперсия ген. (σ²)" to fmt(s.populationVariance),
                                "Откл. выб. (s)" to (s.sampleStdDev?.let(fmt) ?: "—"),
                                "Откл. ген. (σ)" to fmt(s.populationStdDev)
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
                                err.message ?: "Введите числа через пробел или запятую",
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                        }
                    )
                } else {
                    // Model selector (horizontally scrollable so full Russian labels never truncate)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        RegressionModel.entries.forEach { model ->
                            val active = regressionModel == model
                            Surface(
                                onClick = { regressionModel = model },
                                shape = RoundedCornerShape(14.dp),
                                color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                                contentColor = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                            ) {
                                Text(
                                    model.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    modifier = Modifier.padding(vertical = 8.dp, horizontal = 14.dp)
                                )
                            }
                        }
                    }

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
                                        Text("Открыть график")
                                    }
                                }
                            }
                        },
                        onFailure = { err ->
                            Text(
                                err.message ?: "Проверьте таблицу точек",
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
                                Text("+ Добавить точку")
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}
