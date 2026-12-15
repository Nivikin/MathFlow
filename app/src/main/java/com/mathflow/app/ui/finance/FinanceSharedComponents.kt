package com.mathflow.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mathflow.app.R
import com.mathflow.app.engine.DepositPeriodRow
import com.mathflow.app.engine.EngineStrings
import com.mathflow.app.engine.FinanceEngine
import com.mathflow.app.engine.LoanScheduleRow
import com.mathflow.app.ui.components.LiquidPanelCard
import com.mathflow.app.ui.components.LiquidSegmentedSlider
import com.mathflow.app.ui.components.LiquidTogglePill
import com.mathflow.app.ui.components.MathFlowChromeTokens

@Composable
internal fun ProportionBar(
    firstLabel: String,
    firstRatio: Float,
    secondLabel: String
) {
    val clampedFirst = firstRatio.coerceIn(0f, 1f)
    val clampedSecond = (1f - clampedFirst).coerceIn(0f, 1f)
    val pctFirst = kotlin.math.round(clampedFirst * 100f).toInt()
    val pctSecond = 100 - pctFirst
    val firstColor = MaterialTheme.colorScheme.primary
    val secondColor = MaterialTheme.colorScheme.tertiary

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            if (clampedFirst > 0f) {
                Box(
                    modifier = Modifier
                        .weight(clampedFirst.coerceAtLeast(0.01f))
                        .fillMaxHeight()
                        .background(firstColor)
                )
            }
            if (clampedSecond > 0f) {
                Box(
                    modifier = Modifier
                        .weight(clampedSecond.coerceAtLeast(0.01f))
                        .fillMaxHeight()
                        .background(secondColor)
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            LegendDotItem(
                color = firstColor,
                label = "$firstLabel · $pctFirst%",
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            LegendDotItem(
                color = secondColor,
                label = "$secondLabel · $pctSecond%",
                modifier = Modifier.weight(1f),
                alignEnd = true
            )
        }
    }
}

@Composable
internal fun LegendDotItem(
    color: Color,
    label: String,
    modifier: Modifier = Modifier,
    alignEnd: Boolean = false
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (alignEnd) Arrangement.End else Arrangement.Start
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun ScheduleToggleHeader(
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    granularity: ScheduleGranularity,
    onGranularityChange: (ScheduleGranularity) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(
            onClick = onToggle,
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = stringResource(if (expanded) R.string.fin_hide else R.string.fin_show),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (expanded) {
            FinanceSegmentedToggle(
                options = ScheduleGranularity.entries,
                selected = granularity,
                label = { it.label },
                onSelect = onGranularityChange
            )
        }
    }
}

@Composable
internal fun LoanScheduleRowCard(
    row: LoanScheduleRow,
    isYearly: Boolean,
    decimalSeparator: Char
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (isYearly) {
                        stringResource(R.string.fin_schedule_year, row.periodIndex)
                    } else {
                        stringResource(R.string.fin_schedule_month, row.periodIndex)
                    },
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = FinanceEngine.formatMoney(row.payment, decimalSeparator),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            val breakdownBase = stringResource(
                R.string.fin_schedule_loan_breakdown,
                FinanceEngine.formatMoney(row.principal, decimalSeparator),
                FinanceEngine.formatMoney(row.interest, decimalSeparator)
            )
            val extraPart = if (row.extra > 0.0) {
                stringResource(R.string.fin_schedule_loan_extra, FinanceEngine.formatMoney(row.extra, decimalSeparator))
            } else ""
            Text(
                text = breakdownBase + extraPart,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = stringResource(
                    R.string.fin_schedule_remaining_balance,
                    FinanceEngine.formatMoney(row.remainingBalance, decimalSeparator)
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
internal fun DepositScheduleRowCard(
    row: DepositPeriodRow,
    isYearly: Boolean,
    decimalSeparator: Char
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (isYearly) {
                        stringResource(R.string.fin_schedule_year, row.periodIndex)
                    } else {
                        stringResource(R.string.fin_schedule_month, row.periodIndex)
                    },
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = FinanceEngine.formatMoney(row.balance, decimalSeparator),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Text(
                text = stringResource(
                    R.string.fin_schedule_deposit_breakdown,
                    FinanceEngine.formatMoney(row.contributions, decimalSeparator),
                    FinanceEngine.formatMoney(row.interestEarned, decimalSeparator)
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
internal fun SummaryMetricRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.End
        )
    }
}

@Composable
internal fun SummaryActionsRow(
    onCopy: () -> Unit,
    onInsert: () -> Unit,
    insertLabel: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OutlinedButton(
            onClick = onCopy,
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(16.dp),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
        ) {
            Text(stringResource(R.string.fin_copy), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Button(
            onClick = onInsert,
            modifier = Modifier.weight(1.25f),
            shape = RoundedCornerShape(16.dp),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
        ) {
            Text(insertLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun InvalidInputHintCard(message: String) {
    Card(
        shape = RoundedCornerShape(MathFlowChromeTokens.CardRadius),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(16.dp)
        )
    }
}

@Composable
internal fun FinanceCard(content: @Composable () -> Unit) {
    LiquidPanelCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            content()
        }
    }
}

@Composable
internal fun FinanceNumberField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    supportingText: String = ""
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingText = if (supportingText.isNotBlank()) {
            { Text(supportingText, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        } else null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        singleLine = true,
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.fillMaxWidth()
    )
}

@Composable
internal fun FinancePillChip(
    label: String,
    selected: Boolean,
    compact: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
    ) {
        Text(
            text = label,
            style = if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge,
            fontWeight = if (compact) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(
                horizontal = if (compact) 10.dp else 14.dp,
                vertical = if (compact) 7.dp else 8.dp
            )
        )
    }
}

@Composable
internal fun FinanceSmallChip(
    text: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}

@Composable
internal fun <T> FinanceSegmentedToggle(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit
) {
    LiquidSegmentedSlider(
        options = options,
        selected = selected,
        label = label,
        onSelect = onSelect,
        modifier = Modifier.fillMaxWidth(),
        height = MathFlowChromeTokens.SegmentedHeight,
        cornerRadius = MathFlowChromeTokens.SegmentedCornerRadius,
        fontSize = 12.sp
    )
}

@Composable
internal fun <T> CompactTogglePill(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit
) {
    val minWidth = if (options.any { label(it).length > 3 }) 118.dp else 94.dp
    LiquidTogglePill(
        options = options,
        selected = selected,
        label = label,
        onSelect = onSelect,
        modifier = Modifier.width(minWidth),
        height = MathFlowChromeTokens.HeaderActionHeight,
        fontSize = 11.5.sp,
        horizontalItemPadding = 6.dp
    )
}

internal fun termOverflowHint(raw: String, unit: TermUnit): String {
    val parsed = FinanceEngine.parsePositiveOrZero(raw) ?: return ""
    val rawMonths = if (unit == TermUnit.YEARS) parsed * 12.0 else parsed
    return if (rawMonths > 600.0) EngineStrings.t("Макс. 50 лет (600 мес.)", "Max 50 yr (600 mo)") else ""
}

internal fun parseTermMonths(raw: String, unit: TermUnit): Int {
    val parsed = FinanceEngine.parsePositiveOrZero(raw) ?: return 0
    val months = if (unit == TermUnit.YEARS) kotlin.math.round(parsed * 12.0).toInt() else parsed.toInt()
    return months.coerceIn(0, 600)
}

internal fun convertTermText(raw: String, from: TermUnit, to: TermUnit): String {
    val value = FinanceEngine.parsePositiveOrZero(raw) ?: return raw
    return if (from == TermUnit.YEARS && to == TermUnit.MONTHS) {
        kotlin.math.round(value * 12.0).toInt().coerceAtLeast(1).toString()
    } else if (from == TermUnit.MONTHS && to == TermUnit.YEARS) {
        kotlin.math.max(1, kotlin.math.round(value / 12.0).toInt()).toString()
    } else {
        raw
    }
}

internal fun formatTermMonthsHuman(totalMonths: Int): String {
    if (totalMonths <= 0) return EngineStrings.t("0 мес.", "0 mo")
    val years = totalMonths / 12
    val months = totalMonths % 12
    val yearsPart = when {
        years == 0 -> ""
        else -> "$years ${localizedYearWord(years)}"
    }
    val monthsPart = if (months > 0) EngineStrings.t("$months мес.", "$months mo") else ""
    return listOf(yearsPart, monthsPart).filter { it.isNotEmpty() }.joinToString(" ")
}

private fun localizedYearWord(years: Int): String {
    val mod100 = years % 100
    val mod10 = years % 10
    val en = if (years == 1) "yr" else "yrs"
    return when {
        mod100 in 11..14 -> EngineStrings.t("лет", en)
        mod10 == 1 -> EngineStrings.t("год", en)
        mod10 in 2..4 -> EngineStrings.t("года", en)
        else -> EngineStrings.t("лет", en)
    }
}
