package com.mathflow.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.mathflow.app.engine.ConversionUnit
import com.mathflow.app.engine.StatsRegressionEngine
import com.mathflow.app.engine.UnitCategory
import com.mathflow.app.engine.UnitConverter

@Composable
fun ConverterScreen(
    precision: Int,
    decimalSeparator: Char,
    onClose: () -> Unit,
    onInsertResult: (String) -> Unit
) {
    var category by remember { mutableStateOf(UnitCategory.LENGTH) }
    val units = remember(category) { UnitConverter.unitsFor(category) }
    var fromUnit by remember(category) { mutableStateOf(units.getOrElse(3) { units.first() }) }
    var toUnit by remember(category) { mutableStateOf(units.getOrElse(4) { units.last() }) }
    var fromText by remember(category) { mutableStateOf("1") }
    var toText by remember(category) {
        val initVal = UnitConverter.convertClean(category, 1.0, units.getOrElse(3) { units.first() }, units.getOrElse(4) { units.last() })
        mutableStateOf(UnitConverter.formatValue(initVal, precision, decimalSeparator))
    }

    fun updateFromTop(next: String) {
        fromText = next
        val parsed = StatsRegressionEngine.parseNumber(next)
        toText = if (parsed != null) {
            UnitConverter.formatValue(
                UnitConverter.convertClean(category, parsed, fromUnit, toUnit),
                precision,
                decimalSeparator
            )
        } else ""
    }

    fun updateFromBottom(next: String) {
        toText = next
        val parsed = StatsRegressionEngine.parseNumber(next)
        fromText = if (parsed != null) {
            UnitConverter.formatValue(
                UnitConverter.convertClean(category, parsed, toUnit, fromUnit),
                precision,
                decimalSeparator
            )
        } else ""
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClose, modifier = Modifier.size(44.dp)) {
                    Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Назад")
                }
                Text(
                    "Конвертер единиц",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
            }

            // Category chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                UnitCategory.entries.forEach { cat ->
                    val selected = cat == category
                    Surface(
                        onClick = { category = cat },
                        shape = RoundedCornerShape(999.dp),
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                    ) {
                        Text(
                            text = cat.title,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ConverterUnitCard(
                    title = "Из",
                    units = units,
                    selected = fromUnit,
                    valueText = fromText,
                    contentDesc = "Исходное значение",
                    onSelectUnit = { u ->
                        fromUnit = u
                        updateFromTop(fromText)
                    },
                    onValueChange = ::updateFromTop
                )

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    OutlinedButton(
                        onClick = {
                            val oldFrom = fromUnit
                            fromUnit = toUnit
                            toUnit = oldFrom
                            updateFromTop(fromText)
                        },
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Text("⇅ Поменять местами")
                    }
                }

                ConverterUnitCard(
                    title = "В",
                    units = units,
                    selected = toUnit,
                    valueText = toText,
                    contentDesc = "Результат конвертации",
                    onSelectUnit = { u ->
                        toUnit = u
                        updateFromTop(fromText)
                    },
                    onValueChange = ::updateFromBottom
                )

                Button(
                    onClick = {
                        val cleaned = toText.trim()
                        if (cleaned.isNotEmpty() && cleaned != "—") {
                            onInsertResult(cleaned)
                        }
                    },
                    enabled = toText.isNotBlank() && toText != "—",
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Text("Вставить в калькулятор")
                }

                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun ConverterUnitCard(
    title: String,
    units: List<ConversionUnit>,
    selected: ConversionUnit,
    valueText: String,
    contentDesc: String,
    onSelectUnit: (ConversionUnit) -> Unit,
    onValueChange: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                Box {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.clickable { expanded = true }
                    ) {
                        Text(
                            "${selected.label} ▾",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        units.forEach { u ->
                            DropdownMenuItem(
                                text = { Text(u.label) },
                                onClick = {
                                    expanded = false
                                    onSelectUnit(u)
                                }
                            )
                        }
                    }
                }
            }
            OutlinedTextField(
                value = valueText,
                onValueChange = onValueChange,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = contentDesc }
            )
        }
    }
}
