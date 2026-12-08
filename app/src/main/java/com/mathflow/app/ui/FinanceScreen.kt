package com.mathflow.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mathflow.app.R
import com.mathflow.app.engine.DepositCalculationResult
import com.mathflow.app.engine.DepositCapitalization
import com.mathflow.app.engine.DiscountCalculationResult
import com.mathflow.app.engine.EarlyRepaymentStrategy
import com.mathflow.app.engine.FinanceEngine
import com.mathflow.app.engine.LoanCalculationResult
import com.mathflow.app.engine.LoanPaymentType
import com.mathflow.app.engine.LoanScheduleRow
import com.mathflow.app.engine.VatCalculationResult
import com.mathflow.app.engine.VatMode
import com.mathflow.app.ui.components.DirectionalSlideSwitch
import com.mathflow.app.ui.components.LiquidScrollableTabRibbon
import com.mathflow.app.ui.components.LiquidSegmentedSlider
import com.mathflow.app.ui.components.LiquidTogglePill
import kotlinx.coroutines.delay

private enum class FinanceTab(val title: String) {
    MORTGAGE("Ипотека"),
    CREDIT("Кредит"),
    DEPOSIT("Вклад"),
    DISCOUNT_VAT("НДС / %")
}

private enum class TermUnit(val label: String) {
    YEARS("лет"),
    MONTHS("мес")
}

private enum class DownPaymentMode(val label: String) {
    PERCENT("%"),
    AMOUNT("сумма")
}

private enum class DiscountVatMode(val label: String) {
    DISCOUNT("Скидка"),
    VAT("НДС")
}

private enum class ScheduleGranularity(val label: String) {
    YEARLY("По годам"),
    MONTHLY("По месяцам")
}

@Composable
fun FinanceScreen(
    decimalSeparator: Char,
    onClose: () -> Unit,
    onInsertResult: (String) -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current

    var selectedTab by remember { mutableStateOf(FinanceTab.MORTGAGE) }
    var copiedBannerNonce by remember { mutableIntStateOf(0) }

    LaunchedEffect(copiedBannerNonce) {
        if (copiedBannerNonce > 0) {
            delay(1800)
            copiedBannerNonce = 0
        }
    }

    fun copyToClipboard(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("MathFlow Финансы", trimmed))
        copiedBannerNonce += 1
    }

    // --- Mortgage state ---
    var mortgagePrice by remember { mutableStateOf("8000000") }
    var mortgageDownValue by remember { mutableStateOf("20") }
    var mortgageDownMode by remember { mutableStateOf(DownPaymentMode.PERCENT) }
    var mortgageTerm by remember { mutableStateOf("20") }
    var mortgageTermUnit by remember { mutableStateOf(TermUnit.YEARS) }
    var mortgageRate by remember(decimalSeparator) { mutableStateOf("18${decimalSeparator}5") }
    var mortgagePaymentType by remember { mutableStateOf(LoanPaymentType.ANNUITY) }
    var mortgageEarlyExpanded by remember { mutableStateOf(false) }
    var mortgageExtraMonthly by remember { mutableStateOf("") }
    var mortgageOneTimeAmount by remember { mutableStateOf("") }
    var mortgageOneTimeMonth by remember { mutableStateOf("12") }
    var mortgageEarlyStrategy by remember { mutableStateOf(EarlyRepaymentStrategy.REDUCE_TERM) }
    var mortgageScheduleExpanded by remember { mutableStateOf(false) }
    var mortgageScheduleGranularity by remember { mutableStateOf(ScheduleGranularity.YEARLY) }

    // --- Credit state ---
    var creditAmount by remember { mutableStateOf("500000") }
    var creditTerm by remember { mutableStateOf("36") }
    var creditTermUnit by remember { mutableStateOf(TermUnit.MONTHS) }
    var creditRate by remember(decimalSeparator) { mutableStateOf("19${decimalSeparator}9") }
    var creditPaymentType by remember { mutableStateOf(LoanPaymentType.ANNUITY) }
    var creditEarlyExpanded by remember { mutableStateOf(false) }
    var creditExtraMonthly by remember { mutableStateOf("") }
    var creditOneTimeAmount by remember { mutableStateOf("") }
    var creditOneTimeMonth by remember { mutableStateOf("6") }
    var creditEarlyStrategy by remember { mutableStateOf(EarlyRepaymentStrategy.REDUCE_TERM) }
    var creditScheduleExpanded by remember { mutableStateOf(false) }
    var creditScheduleGranularity by remember { mutableStateOf(ScheduleGranularity.YEARLY) }

    // --- Deposit state ---
    var depositInitial by remember { mutableStateOf("500000") }
    var depositMonthlyTopUp by remember { mutableStateOf("10000") }
    var depositRate by remember { mutableStateOf("18") }
    var depositTerm by remember { mutableStateOf("12") }
    var depositTermUnit by remember { mutableStateOf(TermUnit.MONTHS) }
    var depositCapitalization by remember { mutableStateOf(DepositCapitalization.MONTHLY) }
    var depositScheduleExpanded by remember { mutableStateOf(false) }
    var depositScheduleGranularity by remember { mutableStateOf(ScheduleGranularity.MONTHLY) }

    // --- Discount & VAT state ---
    var discountVatMode by remember { mutableStateOf(DiscountVatMode.DISCOUNT) }
    var discountPrice by remember { mutableStateOf("4990") }
    var discountPercent by remember { mutableStateOf("20") }
    var discountExtraPercent by remember { mutableStateOf("0") }
    var vatAmountInput by remember { mutableStateOf("10000") }
    var vatRateInput by remember { mutableStateOf("20") }
    var vatMode by remember { mutableStateOf(VatMode.ADD) }

    // Computed Mortgage
    val mortgagePropertyVal = FinanceEngine.parsePositiveOrZero(mortgagePrice)
    val mortgageDownParsed = FinanceEngine.parsePositiveOrZero(mortgageDownValue) ?: 0.0
    val mortgageDownAmount = when {
        mortgagePropertyVal == null -> 0.0
        mortgageDownMode == DownPaymentMode.PERCENT ->
            mortgagePropertyVal * mortgageDownParsed.coerceAtLeast(0.0) / 100.0
        else -> mortgageDownParsed.coerceAtLeast(0.0)
    }
    val mortgageDownAltHint = when {
        mortgagePropertyVal == null || mortgagePropertyVal <= 0.0 -> ""
        mortgageDownMode == DownPaymentMode.PERCENT ->
            "= ${FinanceEngine.formatMoney(mortgageDownAmount, decimalSeparator)}"
        else -> {
            val pct = (mortgageDownAmount / mortgagePropertyVal * 100.0).coerceIn(0.0, 100.0)
            "= ${FinanceEngine.formatPercent(pct, decimalSeparator)}"
        }
    }
    val mortgagePrincipal = ((mortgagePropertyVal ?: 0.0) - mortgageDownAmount).coerceAtLeast(0.0)
    val mortgageMonths = parseTermMonths(mortgageTerm, mortgageTermUnit)
    val mortgageRateVal = FinanceEngine.parsePositiveOrZero(mortgageRate)
    val mortgageResult = remember(
        mortgagePrincipal,
        mortgageMonths,
        mortgageRateVal,
        mortgagePaymentType,
        mortgageExtraMonthly,
        mortgageOneTimeAmount,
        mortgageOneTimeMonth,
        mortgageEarlyStrategy
    ) {
        if (mortgagePrincipal <= 0.0 || mortgageMonths <= 0 || mortgageRateVal == null) {
            null
        } else {
            FinanceEngine.calculateLoan(
                principal = mortgagePrincipal,
                termMonths = mortgageMonths,
                annualRatePercent = mortgageRateVal,
                paymentType = mortgagePaymentType,
                extraMonthlyPayment = FinanceEngine.parsePositiveOrZero(mortgageExtraMonthly) ?: 0.0,
                oneTimeExtraAmount = FinanceEngine.parsePositiveOrZero(mortgageOneTimeAmount) ?: 0.0,
                oneTimeExtraMonth = (FinanceEngine.parsePositiveOrZero(mortgageOneTimeMonth)?.toInt() ?: 1).coerceAtLeast(1),
                earlyStrategy = mortgageEarlyStrategy
            )
        }
    }

    // Computed Credit
    val creditPrincipal = FinanceEngine.parsePositiveOrZero(creditAmount) ?: 0.0
    val creditMonths = parseTermMonths(creditTerm, creditTermUnit)
    val creditRateVal = FinanceEngine.parsePositiveOrZero(creditRate)
    val creditResult = remember(
        creditPrincipal,
        creditMonths,
        creditRateVal,
        creditPaymentType,
        creditExtraMonthly,
        creditOneTimeAmount,
        creditOneTimeMonth,
        creditEarlyStrategy
    ) {
        if (creditPrincipal <= 0.0 || creditMonths <= 0 || creditRateVal == null) {
            null
        } else {
            FinanceEngine.calculateLoan(
                principal = creditPrincipal,
                termMonths = creditMonths,
                annualRatePercent = creditRateVal,
                paymentType = creditPaymentType,
                extraMonthlyPayment = FinanceEngine.parsePositiveOrZero(creditExtraMonthly) ?: 0.0,
                oneTimeExtraAmount = FinanceEngine.parsePositiveOrZero(creditOneTimeAmount) ?: 0.0,
                oneTimeExtraMonth = (FinanceEngine.parsePositiveOrZero(creditOneTimeMonth)?.toInt() ?: 1).coerceAtLeast(1),
                earlyStrategy = creditEarlyStrategy
            )
        }
    }

    // Computed Deposit
    val depositInitVal = FinanceEngine.parsePositiveOrZero(depositInitial) ?: 0.0
    val depositTopUpVal = FinanceEngine.parsePositiveOrZero(depositMonthlyTopUp) ?: 0.0
    val depositRateVal = FinanceEngine.parsePositiveOrZero(depositRate)
    val depositMonths = parseTermMonths(depositTerm, depositTermUnit)
    val depositResult = remember(
        depositInitVal,
        depositTopUpVal,
        depositRateVal,
        depositMonths,
        depositCapitalization
    ) {
        if ((depositInitVal <= 0.0 && depositTopUpVal <= 0.0) || depositRateVal == null || depositMonths <= 0) {
            null
        } else {
            FinanceEngine.calculateDeposit(
                initialAmount = depositInitVal,
                monthlyTopUp = depositTopUpVal,
                annualRatePercent = depositRateVal,
                termMonths = depositMonths,
                capitalization = depositCapitalization
            )
        }
    }

    // Computed Discount / VAT
    val discountPriceVal = FinanceEngine.parsePositiveOrZero(discountPrice)
    val discountPctVal = FinanceEngine.parsePositiveOrZero(discountPercent)
    val discountExtraPctVal = FinanceEngine.parsePositiveOrZero(discountExtraPercent) ?: 0.0
    val discountResult = remember(discountPriceVal, discountPctVal, discountExtraPctVal) {
        if (discountPriceVal == null || discountPctVal == null || discountPctVal > 100.0 || discountExtraPctVal > 100.0) {
            null
        } else {
            FinanceEngine.calculateDiscount(discountPriceVal, discountPctVal, discountExtraPctVal)
        }
    }

    val vatAmountVal = FinanceEngine.parsePositiveOrZero(vatAmountInput)
    val vatRateVal = FinanceEngine.parsePositiveOrZero(vatRateInput)
    val vatResult = remember(vatAmountVal, vatRateVal, vatMode) {
        if (vatAmountVal == null || vatRateVal == null) {
            null
        } else {
            FinanceEngine.calculateVat(vatAmountVal, vatRateVal, vatMode)
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onClose, modifier = Modifier.size(44.dp)) {
                        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Назад")
                    }
                    Text(
                        text = "Финансы и кредиты",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                }

                // Liquid Glass 4-tab slider sized to fit all 4 modes cleanly on 360dp+
                LiquidSegmentedSlider(
                    options = FinanceTab.entries,
                    selected = selectedTab,
                    label = { it.title },
                    onSelect = { selectedTab = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    height = 36.dp,
                    cornerRadius = 16.dp,
                    fontSize = 11.sp,
                    horizontalItemPadding = 2.dp
                )

                DirectionalSlideSwitch(
                    targetState = selectedTab,
                    ordinalOf = { it.ordinal },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) { activeTab ->
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        when (activeTab) {
                        FinanceTab.MORTGAGE -> {
                            item(key = "mortgage_inputs") {
                                FinanceCard {
                                    FinanceNumberField(
                                        value = mortgagePrice,
                                        onValueChange = { mortgagePrice = it },
                                        label = "Стоимость недвижимости"
                                    )

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        FinanceNumberField(
                                            value = mortgageDownValue,
                                            onValueChange = { mortgageDownValue = it },
                                            label = "Первоначальный взнос",
                                            supportingText = mortgageDownAltHint,
                                            modifier = Modifier.weight(1f)
                                        )
                                        CompactTogglePill(
                                            options = DownPaymentMode.entries,
                                            selected = mortgageDownMode,
                                            label = { it.label },
                                            onSelect = { targetMode ->
                                                if (targetMode != mortgageDownMode) {
                                                    val price = mortgagePropertyVal ?: 0.0
                                                    if (price > 0.0) {
                                                        val currentVal = FinanceEngine.parsePositiveOrZero(mortgageDownValue) ?: 0.0
                                                        mortgageDownValue = if (targetMode == DownPaymentMode.AMOUNT) {
                                                            FinanceEngine.formatPlainNumber(
                                                                FinanceEngine.roundMoney(price * currentVal.coerceIn(0.0, 99.9) / 100.0),
                                                                decimalSeparator
                                                            )
                                                        } else {
                                                            FinanceEngine.formatPlainNumber(
                                                                (currentVal / price * 100.0).coerceAtLeast(0.0),
                                                                decimalSeparator
                                                            )
                                                        }
                                                    }
                                                    mortgageDownMode = targetMode
                                                }
                                            }
                                        )
                                    }

                                    // Down payment quick chips
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        listOf(10, 15, 20, 30).forEach { pct ->
                                            FinanceSmallChip(
                                                text = "$pct%",
                                                onClick = {
                                                    mortgageDownValue = if (mortgageDownMode == DownPaymentMode.PERCENT) {
                                                        pct.toString()
                                                    } else {
                                                        val price = mortgagePropertyVal ?: 0.0
                                                        FinanceEngine.formatPlainNumber(
                                                            FinanceEngine.roundMoney(price * pct / 100.0),
                                                            decimalSeparator
                                                        )
                                                    }
                                                }
                                            )
                                        }
                                    }

                                    TermAndRateInputs(
                                        termText = mortgageTerm,
                                        onTermChange = { mortgageTerm = it },
                                        termUnit = mortgageTermUnit,
                                        onTermUnitChange = { newUnit ->
                                            if (newUnit != mortgageTermUnit) {
                                                mortgageTerm = convertTermText(mortgageTerm, mortgageTermUnit, newUnit)
                                                mortgageTermUnit = newUnit
                                            }
                                        },
                                        quickYearPresets = listOf(5, 10, 15, 20, 30),
                                        onQuickYearPreset = { years ->
                                            mortgageTerm = if (mortgageTermUnit == TermUnit.YEARS) {
                                                years.toString()
                                            } else {
                                                (years * 12).toString()
                                            }
                                        },
                                        quickPresetSuffix = "л",
                                        rateText = mortgageRate,
                                        onRateChange = { mortgageRate = it },
                                        paymentType = mortgagePaymentType,
                                        onPaymentTypeChange = { mortgagePaymentType = it }
                                    )
                                }
                            }

                            loanSummaryAndScheduleItems(
                                tabKey = "mortgage",
                                result = mortgageResult,
                                emptyHint = if ((mortgagePropertyVal ?: 0.0) > 0.0 && mortgageDownAmount >= (mortgagePropertyVal ?: 0.0)) {
                                    "Первоначальный взнос >= стоимости — кредит не требуется"
                                } else {
                                    "Введите корректную сумму (> 0), срок и процентную ставку"
                                },
                                paymentType = mortgagePaymentType,
                                showLoanPrincipalLine = true,
                                principalLabel = "Сумма кредита",
                                decimalSeparator = decimalSeparator,
                                scheduleExpanded = mortgageScheduleExpanded,
                                onToggleSchedule = { mortgageScheduleExpanded = !mortgageScheduleExpanded },
                                granularity = mortgageScheduleGranularity,
                                onGranularityChange = { mortgageScheduleGranularity = it },
                                onCopySummary = ::copyToClipboard,
                                onInsertMonthly = { value ->
                                    onInsertResult(FinanceEngine.formatPlainNumber(value, decimalSeparator))
                                },
                                earlyContent = {
                                    EarlyRepaymentSection(
                                        expanded = mortgageEarlyExpanded,
                                        onToggle = { mortgageEarlyExpanded = !mortgageEarlyExpanded },
                                        extraMonthly = mortgageExtraMonthly,
                                        onExtraMonthlyChange = { mortgageExtraMonthly = it },
                                        oneTimeAmount = mortgageOneTimeAmount,
                                        onOneTimeAmountChange = { mortgageOneTimeAmount = it },
                                        oneTimeMonth = mortgageOneTimeMonth,
                                        onOneTimeMonthChange = { mortgageOneTimeMonth = it },
                                        strategy = mortgageEarlyStrategy,
                                        onStrategyChange = { mortgageEarlyStrategy = it },
                                        result = mortgageResult,
                                        decimalSeparator = decimalSeparator
                                    )
                                }
                            )
                        }

                        FinanceTab.CREDIT -> {
                            item(key = "credit_inputs") {
                                FinanceCard {
                                    FinanceNumberField(
                                        value = creditAmount,
                                        onValueChange = { creditAmount = it },
                                        label = "Сумма кредита"
                                    )

                                    TermAndRateInputs(
                                        termText = creditTerm,
                                        onTermChange = { creditTerm = it },
                                        termUnit = creditTermUnit,
                                        onTermUnitChange = { newUnit ->
                                            if (newUnit != creditTermUnit) {
                                                creditTerm = convertTermText(creditTerm, creditTermUnit, newUnit)
                                                creditTermUnit = newUnit
                                            }
                                        },
                                        quickYearPresets = listOf(6, 12, 24, 36, 60),
                                        onQuickYearPreset = { months ->
                                            creditTermUnit = TermUnit.MONTHS
                                            creditTerm = months.toString()
                                        },
                                        quickPresetSuffix = "мес",
                                        rateText = creditRate,
                                        onRateChange = { creditRate = it },
                                        paymentType = creditPaymentType,
                                        onPaymentTypeChange = { creditPaymentType = it }
                                    )
                                }
                            }

                            loanSummaryAndScheduleItems(
                                tabKey = "credit",
                                result = creditResult,
                                paymentType = creditPaymentType,
                                showLoanPrincipalLine = false,
                                principalLabel = "Сумма кредита",
                                decimalSeparator = decimalSeparator,
                                scheduleExpanded = creditScheduleExpanded,
                                onToggleSchedule = { creditScheduleExpanded = !creditScheduleExpanded },
                                granularity = creditScheduleGranularity,
                                onGranularityChange = { creditScheduleGranularity = it },
                                onCopySummary = ::copyToClipboard,
                                onInsertMonthly = { value ->
                                    onInsertResult(FinanceEngine.formatPlainNumber(value, decimalSeparator))
                                },
                                earlyContent = {
                                    EarlyRepaymentSection(
                                        expanded = creditEarlyExpanded,
                                        onToggle = { creditEarlyExpanded = !creditEarlyExpanded },
                                        extraMonthly = creditExtraMonthly,
                                        onExtraMonthlyChange = { creditExtraMonthly = it },
                                        oneTimeAmount = creditOneTimeAmount,
                                        onOneTimeAmountChange = { creditOneTimeAmount = it },
                                        oneTimeMonth = creditOneTimeMonth,
                                        onOneTimeMonthChange = { creditOneTimeMonth = it },
                                        strategy = creditEarlyStrategy,
                                        onStrategyChange = { creditEarlyStrategy = it },
                                        result = creditResult,
                                        decimalSeparator = decimalSeparator
                                    )
                                }
                            )
                        }

                        FinanceTab.DEPOSIT -> {
                            item(key = "deposit_inputs") {
                                FinanceCard {
                                    FinanceNumberField(
                                        value = depositInitial,
                                        onValueChange = { depositInitial = it },
                                        label = "Начальная сумма"
                                    )
                                    FinanceNumberField(
                                        value = depositMonthlyTopUp,
                                        onValueChange = { depositMonthlyTopUp = it },
                                        label = "Ежемесячное пополнение"
                                    )

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        FinanceNumberField(
                                            value = depositTerm,
                                            onValueChange = { depositTerm = it },
                                            label = "Срок",
                                            supportingText = termOverflowHint(depositTerm, depositTermUnit),
                                            modifier = Modifier.weight(1f)
                                        )
                                        CompactTogglePill(
                                            options = TermUnit.entries,
                                            selected = depositTermUnit,
                                            label = { it.label },
                                            onSelect = { newUnit ->
                                                if (newUnit != depositTermUnit) {
                                                    depositTerm = convertTermText(depositTerm, depositTermUnit, newUnit)
                                                    depositTermUnit = newUnit
                                                }
                                            }
                                        )
                                        FinanceNumberField(
                                            value = depositRate,
                                            onValueChange = { depositRate = it },
                                            label = "Ставка, %",
                                            modifier = Modifier.weight(0.95f)
                                        )
                                    }

                                    Text(
                                        text = "Капитализация процентов",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    LiquidScrollableTabRibbon(
                                        options = DepositCapitalization.entries,
                                        selected = depositCapitalization,
                                        label = { it.label },
                                        onSelect = { depositCapitalization = it },
                                        horizontalPadding = 0.dp,
                                        height = 34.dp,
                                        fontSize = 11.5.sp
                                    )
                                }
                            }

                            item(key = "deposit_summary") {
                                DepositSummaryCard(
                                    result = depositResult,
                                    decimalSeparator = decimalSeparator,
                                    onCopySummary = ::copyToClipboard,
                                    onInsertFinal = { value ->
                                        onInsertResult(FinanceEngine.formatPlainNumber(value, decimalSeparator))
                                    }
                                )
                            }

                            if (depositResult != null && depositResult.monthlySchedule.isNotEmpty()) {
                                item(key = "deposit_schedule_header") {
                                    ScheduleToggleHeader(
                                        title = "Таблица доходности",
                                        expanded = depositScheduleExpanded,
                                        onToggle = { depositScheduleExpanded = !depositScheduleExpanded },
                                        granularity = depositScheduleGranularity,
                                        onGranularityChange = { depositScheduleGranularity = it }
                                    )
                                }
                                if (depositScheduleExpanded) {
                                    val rows = if (depositScheduleGranularity == ScheduleGranularity.YEARLY) {
                                        depositResult.yearlySchedule
                                    } else {
                                        depositResult.monthlySchedule
                                    }
                                    items(
                                        items = rows,
                                        key = { "dep_${depositScheduleGranularity}_${it.periodIndex}" }
                                    ) { row ->
                                        DepositScheduleRowCard(
                                            row = row,
                                            isYearly = depositScheduleGranularity == ScheduleGranularity.YEARLY,
                                            decimalSeparator = decimalSeparator
                                        )
                                    }
                                }
                            }
                        }

                        FinanceTab.DISCOUNT_VAT -> {
                            item(key = "discount_vat_mode") {
                                FinanceSegmentedToggle(
                                    options = DiscountVatMode.entries,
                                    selected = discountVatMode,
                                    label = { it.label },
                                    onSelect = { discountVatMode = it }
                                )
                            }

                            if (discountVatMode == DiscountVatMode.DISCOUNT) {
                                item(key = "discount_inputs") {
                                    FinanceCard {
                                        FinanceNumberField(
                                            value = discountPrice,
                                            onValueChange = { discountPrice = it },
                                            label = "Исходная цена"
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            FinanceNumberField(
                                                value = discountPercent,
                                                onValueChange = { discountPercent = it },
                                                label = "Скидка, %",
                                                modifier = Modifier.weight(1f)
                                            )
                                            FinanceNumberField(
                                                value = discountExtraPercent,
                                                onValueChange = { discountExtraPercent = it },
                                                label = "Доп. скидка, %",
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            listOf(10, 15, 20, 30, 50).forEach { pct ->
                                                FinanceSmallChip(
                                                    text = "$pct%",
                                                    onClick = { discountPercent = pct.toString() }
                                                )
                                            }
                                        }
                                    }
                                }
                                item(key = "discount_summary") {
                                    DiscountSummaryCard(
                                        result = discountResult,
                                        decimalSeparator = decimalSeparator,
                                        onCopySummary = ::copyToClipboard,
                                        onInsertFinal = { value ->
                                            onInsertResult(FinanceEngine.formatPlainNumber(value, decimalSeparator))
                                        }
                                    )
                                }
                            } else {
                                item(key = "vat_inputs") {
                                    FinanceCard {
                                        FinanceSegmentedToggle(
                                            options = VatMode.entries,
                                            selected = vatMode,
                                            label = { it.label },
                                            onSelect = { vatMode = it }
                                        )
                                        FinanceNumberField(
                                            value = vatAmountInput,
                                            onValueChange = { vatAmountInput = it },
                                            label = if (vatMode == VatMode.ADD) "Сумма без НДС" else "Сумма с НДС"
                                        )
                                        FinanceNumberField(
                                            value = vatRateInput,
                                            onValueChange = { vatRateInput = it },
                                            label = "Ставка НДС, %"
                                        )
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            listOf(5, 7, 10, 20, 22).forEach { rate ->
                                                FinanceSmallChip(
                                                    text = "$rate%",
                                                    onClick = { vatRateInput = rate.toString() }
                                                )
                                            }
                                        }
                                    }
                                }
                                item(key = "vat_summary") {
                                    VatSummaryCard(
                                        result = vatResult,
                                        mode = vatMode,
                                        decimalSeparator = decimalSeparator,
                                        onCopySummary = ::copyToClipboard,
                                        onInsertResult = { value ->
                                            onInsertResult(FinanceEngine.formatPlainNumber(value, decimalSeparator))
                                        }
                                    )
                                }
                            }
                        }
                    }

                    item(key = "bottom_spacer") {
                        Spacer(Modifier.height(24.dp))
                    }
                    }
                }
            }

            // Floating copy toast inside Finance overlay
            if (copiedBannerNonce > 0) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.inverseSurface,
                    contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                    shadowElevation = 4.dp,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 18.dp)
                ) {
                    Text(
                        text = "Расчёт скопирован",
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp)
                    )
                }
            }
        }
    }
}

private fun LazyListScope.loanSummaryAndScheduleItems(
    tabKey: String,
    result: LoanCalculationResult?,
    emptyHint: String = "Введите корректную сумму (> 0), срок и процентную ставку",
    paymentType: LoanPaymentType,
    showLoanPrincipalLine: Boolean,
    principalLabel: String,
    decimalSeparator: Char,
    scheduleExpanded: Boolean,
    onToggleSchedule: () -> Unit,
    granularity: ScheduleGranularity,
    onGranularityChange: (ScheduleGranularity) -> Unit,
    onCopySummary: (String) -> Unit,
    onInsertMonthly: (Double) -> Unit,
    earlyContent: @Composable () -> Unit = {}
) {
    item(key = "${tabKey}_summary") {
        LoanSummaryCard(
            result = result,
            emptyHint = emptyHint,
            paymentType = paymentType,
            showLoanPrincipalLine = showLoanPrincipalLine,
            principalLabel = principalLabel,
            decimalSeparator = decimalSeparator,
            onCopySummary = onCopySummary,
            onInsertMonthly = onInsertMonthly
        )
    }

    item(key = "${tabKey}_early") {
        earlyContent()
    }

    if (result != null && result.monthlySchedule.isNotEmpty()) {
        item(key = "${tabKey}_schedule_header") {
            ScheduleToggleHeader(
                title = "График платежей",
                expanded = scheduleExpanded,
                onToggle = onToggleSchedule,
                granularity = granularity,
                onGranularityChange = onGranularityChange
            )
        }
        if (scheduleExpanded) {
            val rows = if (granularity == ScheduleGranularity.YEARLY) {
                result.yearlySchedule
            } else {
                result.monthlySchedule
            }
            items(
                items = rows,
                key = { "${tabKey}_row_${granularity}_${it.periodIndex}" }
            ) { row ->
                LoanScheduleRowCard(
                    row = row,
                    isYearly = granularity == ScheduleGranularity.YEARLY,
                    decimalSeparator = decimalSeparator
                )
            }
        }
    }
}

@Composable
private fun TermAndRateInputs(
    termText: String,
    onTermChange: (String) -> Unit,
    termUnit: TermUnit,
    onTermUnitChange: (TermUnit) -> Unit,
    quickYearPresets: List<Int>,
    onQuickYearPreset: (Int) -> Unit,
    quickPresetSuffix: String,
    rateText: String,
    onRateChange: (String) -> Unit,
    paymentType: LoanPaymentType,
    onPaymentTypeChange: (LoanPaymentType) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FinanceNumberField(
            value = termText,
            onValueChange = onTermChange,
            label = "Срок",
            supportingText = termOverflowHint(termText, termUnit),
            modifier = Modifier.weight(1f)
        )
        CompactTogglePill(
            options = TermUnit.entries,
            selected = termUnit,
            label = { it.label },
            onSelect = onTermUnitChange
        )
        FinanceNumberField(
            value = rateText,
            onValueChange = onRateChange,
            label = "Ставка, %",
            modifier = Modifier.weight(0.95f)
        )
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        quickYearPresets.forEach { preset ->
            FinanceSmallChip(
                text = "$preset $quickPresetSuffix",
                onClick = { onQuickYearPreset(preset) }
            )
        }
    }

    FinanceSegmentedToggle(
        options = LoanPaymentType.entries,
        selected = paymentType,
        label = { it.label },
        onSelect = onPaymentTypeChange
    )
}

@Composable
private fun EarlyRepaymentSection(
    expanded: Boolean,
    onToggle: () -> Unit,
    extraMonthly: String,
    onExtraMonthlyChange: (String) -> Unit,
    oneTimeAmount: String,
    onOneTimeAmountChange: (String) -> Unit,
    oneTimeMonth: String,
    onOneTimeMonthChange: (String) -> Unit,
    strategy: EarlyRepaymentStrategy,
    onStrategyChange: (EarlyRepaymentStrategy) -> Unit,
    result: LoanCalculationResult?,
    decimalSeparator: Char
) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Surface(
                onClick = onToggle,
                color = Color.Transparent,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Досрочное погашение",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (result != null && result.hasEarlyRepayment) {
                            Text(
                                text = "Экономия ${FinanceEngine.formatMoney(result.interestSaved, decimalSeparator)} · −${result.monthsSaved} мес.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Medium
                            )
                        } else {
                            Text(
                                text = "Разовый или ежемесячный доп. платёж",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Text(
                        text = if (expanded) "Свернуть" else "Настроить",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    FinanceNumberField(
                        value = extraMonthly,
                        onValueChange = onExtraMonthlyChange,
                        label = "Ежемесячно сверх платежа"
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FinanceNumberField(
                            value = oneTimeAmount,
                            onValueChange = onOneTimeAmountChange,
                            label = "Разовый взнос",
                            modifier = Modifier.weight(1.4f)
                        )
                        FinanceNumberField(
                            value = oneTimeMonth,
                            onValueChange = onOneTimeMonthChange,
                            label = "В месяце №",
                            modifier = Modifier.weight(0.9f)
                        )
                    }
                    FinanceSegmentedToggle(
                        options = EarlyRepaymentStrategy.entries,
                        selected = strategy,
                        label = { it.label },
                        onSelect = onStrategyChange
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LoanSummaryCard(
    result: LoanCalculationResult?,
    emptyHint: String,
    paymentType: LoanPaymentType,
    showLoanPrincipalLine: Boolean,
    principalLabel: String,
    decimalSeparator: Char,
    onCopySummary: (String) -> Unit,
    onInsertMonthly: (Double) -> Unit
) {
    if (result == null) {
        InvalidInputHintCard(emptyHint)
        return
    }

    val isVarying = paymentType == LoanPaymentType.DIFFERENTIATED ||
        (result.hasEarlyRepayment && kotlin.math.abs(result.firstMonthPayment - result.lastMonthPayment) > 1.0)
    val mainPaymentText = if (!isVarying) {
        FinanceEngine.formatMoney(result.firstMonthPayment, decimalSeparator)
    } else {
        "${FinanceEngine.formatMoney(result.firstMonthPayment, decimalSeparator)} … ${FinanceEngine.formatMoney(result.lastMonthPayment, decimalSeparator)}"
    }

    val copyPayload = buildString {
        appendLine("Ежемесячный платёж: $mainPaymentText")
        if (showLoanPrincipalLine) {
            appendLine("$principalLabel: ${FinanceEngine.formatMoney(result.principal, decimalSeparator)}")
        }
        appendLine("Переплата: ${FinanceEngine.formatMoney(result.totalInterest, decimalSeparator)} (${FinanceEngine.formatPercent(result.overpaymentPercent, decimalSeparator)})")
        appendLine("Общая выплата: ${FinanceEngine.formatMoney(result.totalPayment, decimalSeparator)}")
        append("Срок: ${formatTermMonthsHuman(result.actualMonths)}")
        if (result.hasEarlyRepayment) {
            appendLine()
            append("Экономия при досрочном погашении: ${FinanceEngine.formatMoney(result.interestSaved, decimalSeparator)}")
        }
    }

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .combinedClickable(
                onClickLabel = "Скопировать расчёт",
                onClick = { onCopySummary(copyPayload) },
                onLongClickLabel = "Скопировать расчёт",
                onLongClick = { onCopySummary(copyPayload) }
            )
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = if (isVarying) "Ежемесячный платёж (1-й … последний)" else "Ежемесячный платёж",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = mainPaymentText,
                style = if (isVarying) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )

            if (result.hasEarlyRepayment) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = "Выгода: ${FinanceEngine.formatMoney(result.interestSaved, decimalSeparator)} · срок ${formatTermMonthsHuman(result.actualMonths)} (−${result.monthsSaved} мес.)",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

            if (showLoanPrincipalLine) {
                SummaryMetricRow(principalLabel, FinanceEngine.formatMoney(result.principal, decimalSeparator))
            }
            SummaryMetricRow(
                label = "Переплата",
                value = "${FinanceEngine.formatMoney(result.totalInterest, decimalSeparator)} (${FinanceEngine.formatPercent(result.overpaymentPercent, decimalSeparator)})"
            )
            SummaryMetricRow("Общая выплата", FinanceEngine.formatMoney(result.totalPayment, decimalSeparator))
            SummaryMetricRow("Фактический срок", formatTermMonthsHuman(result.actualMonths))

            val total = result.totalPayment.coerceAtLeast(0.01)
            ProportionBar(
                firstLabel = "Тело долга",
                firstRatio = (result.principal / total).toFloat(),
                secondLabel = "Проценты"
            )

            SummaryActionsRow(
                onCopy = { onCopySummary(copyPayload) },
                onInsert = { onInsertMonthly(result.firstMonthPayment) },
                insertLabel = "В калькулятор"
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DepositSummaryCard(
    result: DepositCalculationResult?,
    decimalSeparator: Char,
    onCopySummary: (String) -> Unit,
    onInsertFinal: (Double) -> Unit
) {
    if (result == null) {
        InvalidInputHintCard("Введите начальную сумму или пополнение, срок и ставку")
        return
    }

    val copyPayload = buildString {
        appendLine("Итоговая сумма: ${FinanceEngine.formatMoney(result.finalBalance, decimalSeparator)}")
        appendLine("Начислено процентов: +${FinanceEngine.formatMoney(result.totalInterest, decimalSeparator)}")
        appendLine("Внесено всего: ${FinanceEngine.formatMoney(result.totalContributions, decimalSeparator)}")
        append("Эффективная доходность: ${FinanceEngine.formatPercent(result.effectiveYieldPercent, decimalSeparator)}")
    }

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .combinedClickable(
                onClickLabel = "Скопировать расчёт",
                onClick = { onCopySummary(copyPayload) },
                onLongClickLabel = "Скопировать расчёт",
                onLongClick = { onCopySummary(copyPayload) }
            )
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "Итоговая сумма к концу срока",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = FinanceEngine.formatMoney(result.finalBalance, decimalSeparator),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

            SummaryMetricRow(
                "Доход по процентам",
                "+${FinanceEngine.formatMoney(result.totalInterest, decimalSeparator)}"
            )
            SummaryMetricRow(
                "Внесено средств",
                FinanceEngine.formatMoney(result.totalContributions, decimalSeparator)
            )
            SummaryMetricRow(
                "Эффективная доходность",
                FinanceEngine.formatPercent(result.effectiveYieldPercent, decimalSeparator)
            )

            val total = result.finalBalance.coerceAtLeast(0.01)
            ProportionBar(
                firstLabel = "Ваши взносы",
                firstRatio = (result.totalContributions / total).toFloat(),
                secondLabel = "Проценты"
            )

            SummaryActionsRow(
                onCopy = { onCopySummary(copyPayload) },
                onInsert = { onInsertFinal(result.finalBalance) },
                insertLabel = "В калькулятор"
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DiscountSummaryCard(
    result: DiscountCalculationResult?,
    decimalSeparator: Char,
    onCopySummary: (String) -> Unit,
    onInsertFinal: (Double) -> Unit
) {
    if (result == null) {
        InvalidInputHintCard("Укажите цену и корректную скидку от 0% до 100%")
        return
    }

    val copyPayload = buildString {
        appendLine("Итоговая цена: ${FinanceEngine.formatMoney(result.finalPrice, decimalSeparator)}")
        appendLine("Вы экономите: ${FinanceEngine.formatMoney(result.savedAmount, decimalSeparator)}")
        append("Итоговая скидка: ${FinanceEngine.formatPercent(result.effectiveDiscountPercent, decimalSeparator)}")
    }

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .combinedClickable(
                onClickLabel = "Скопировать расчёт",
                onClick = { onCopySummary(copyPayload) },
                onLongClickLabel = "Скопировать расчёт",
                onLongClick = { onCopySummary(copyPayload) }
            )
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "Цена со скидкой",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = FinanceEngine.formatMoney(result.finalPrice, decimalSeparator),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

            SummaryMetricRow("Вы экономите", FinanceEngine.formatMoney(result.savedAmount, decimalSeparator))
            SummaryMetricRow("Общая скидка", FinanceEngine.formatPercent(result.effectiveDiscountPercent, decimalSeparator))

            val total = result.originalPrice.coerceAtLeast(0.01)
            ProportionBar(
                firstLabel = "К оплате",
                firstRatio = (result.finalPrice / total).toFloat(),
                secondLabel = "Экономия"
            )

            SummaryActionsRow(
                onCopy = { onCopySummary(copyPayload) },
                onInsert = { onInsertFinal(result.finalPrice) },
                insertLabel = "В калькулятор"
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VatSummaryCard(
    result: VatCalculationResult?,
    mode: VatMode,
    decimalSeparator: Char,
    onCopySummary: (String) -> Unit,
    onInsertResult: (Double) -> Unit
) {
    if (result == null) {
        InvalidInputHintCard("Введите корректную сумму и ставку НДС")
        return
    }

    val headlineValue = if (mode == VatMode.ADD) result.amountWithVat else result.amountWithoutVat
    val headlineTitle = if (mode == VatMode.ADD) "Сумма с НДС" else "Сумма без НДС"

    val copyPayload = buildString {
        appendLine("Сумма без НДС: ${FinanceEngine.formatMoney(result.amountWithoutVat, decimalSeparator)}")
        appendLine("НДС (${FinanceEngine.formatPercent(result.vatRatePercent, decimalSeparator)}): ${FinanceEngine.formatMoney(result.vatAmount, decimalSeparator)}")
        append("Сумма с НДС: ${FinanceEngine.formatMoney(result.amountWithVat, decimalSeparator)}")
    }

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .combinedClickable(
                onClickLabel = "Скопировать расчёт",
                onClick = { onCopySummary(copyPayload) },
                onLongClickLabel = "Скопировать расчёт",
                onLongClick = { onCopySummary(copyPayload) }
            )
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = headlineTitle,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = FinanceEngine.formatMoney(headlineValue, decimalSeparator),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

            SummaryMetricRow("Сумма без НДС", FinanceEngine.formatMoney(result.amountWithoutVat, decimalSeparator))
            SummaryMetricRow(
                "Сумма НДС (${FinanceEngine.formatPercent(result.vatRatePercent, decimalSeparator)})",
                FinanceEngine.formatMoney(result.vatAmount, decimalSeparator)
            )
            SummaryMetricRow("Сумма с НДС", FinanceEngine.formatMoney(result.amountWithVat, decimalSeparator))

            SummaryActionsRow(
                onCopy = { onCopySummary(copyPayload) },
                onInsert = { onInsertResult(headlineValue) },
                insertLabel = "В калькулятор"
            )
        }
    }
}

@Composable
private fun ProportionBar(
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
private fun LegendDotItem(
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
private fun ScheduleToggleHeader(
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
                    text = if (expanded) "Скрыть" else "Показать",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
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
private fun LoanScheduleRowCard(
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
                    text = if (isYearly) "${row.periodIndex}-й год" else "Месяц ${row.periodIndex}",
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
            Text(
                text = "Долг: ${FinanceEngine.formatMoney(row.principal, decimalSeparator)} · Проц.: ${FinanceEngine.formatMoney(row.interest, decimalSeparator)}" +
                    if (row.extra > 0.0) " · Досрочно: ${FinanceEngine.formatMoney(row.extra, decimalSeparator)}" else "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "Остаток долга: ${FinanceEngine.formatMoney(row.remainingBalance, decimalSeparator)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun DepositScheduleRowCard(
    row: com.mathflow.app.engine.DepositPeriodRow,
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
                    text = if (isYearly) "${row.periodIndex}-й год" else "Месяц ${row.periodIndex}",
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
                text = "Накоплено взносов: ${FinanceEngine.formatMoney(row.contributions, decimalSeparator)} · +Проц.: ${FinanceEngine.formatMoney(row.interestEarned, decimalSeparator)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SummaryMetricRow(label: String, value: String) {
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
private fun SummaryActionsRow(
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
            Text("Копировать", maxLines = 1, overflow = TextOverflow.Ellipsis)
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
private fun InvalidInputHintCard(message: String) {
    Card(
        shape = RoundedCornerShape(22.dp),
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
private fun FinanceCard(content: @Composable () -> Unit) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            content()
        }
    }
}

@Composable
private fun FinanceNumberField(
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
private fun FinancePillChip(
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
            modifier = Modifier.padding(
                horizontal = if (compact) 10.dp else 14.dp,
                vertical = if (compact) 7.dp else 8.dp
            )
        )
    }
}

@Composable
private fun FinanceSmallChip(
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
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun <T> FinanceSegmentedToggle(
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
        height = 36.dp,
        cornerRadius = 15.dp,
        fontSize = 11.5.sp
    )
}

@Composable
private fun <T> CompactTogglePill(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit
) {
    val minWidth = if (options.any { label(it).length > 3 }) 112.dp else 88.dp
    LiquidTogglePill(
        options = options,
        selected = selected,
        label = label,
        onSelect = onSelect,
        modifier = Modifier.width(minWidth),
        height = 34.dp,
        fontSize = 11.5.sp,
        horizontalItemPadding = 6.dp
    )
}

private fun termOverflowHint(raw: String, unit: TermUnit): String {
    val parsed = FinanceEngine.parsePositiveOrZero(raw) ?: return ""
    val rawMonths = if (unit == TermUnit.YEARS) parsed * 12.0 else parsed
    return if (rawMonths > 600.0) "Макс. 50 лет (600 мес.)" else ""
}

private fun parseTermMonths(raw: String, unit: TermUnit): Int {
    val parsed = FinanceEngine.parsePositiveOrZero(raw) ?: return 0
    val months = if (unit == TermUnit.YEARS) kotlin.math.round(parsed * 12.0).toInt() else parsed.toInt()
    return months.coerceIn(0, 600)
}

private fun convertTermText(raw: String, from: TermUnit, to: TermUnit): String {
    val value = FinanceEngine.parsePositiveOrZero(raw) ?: return raw
    return if (from == TermUnit.YEARS && to == TermUnit.MONTHS) {
        kotlin.math.round(value * 12.0).toInt().coerceAtLeast(1).toString()
    } else if (from == TermUnit.MONTHS && to == TermUnit.YEARS) {
        kotlin.math.max(1, kotlin.math.round(value / 12.0).toInt()).toString()
    } else {
        raw
    }
}

private fun formatTermMonthsHuman(totalMonths: Int): String {
    if (totalMonths <= 0) return "0 мес."
    val years = totalMonths / 12
    val months = totalMonths % 12
    val yearsPart = when {
        years == 0 -> ""
        else -> "$years ${russianYearWord(years)}"
    }
    val monthsPart = if (months > 0) "$months мес." else ""
    return listOf(yearsPart, monthsPart).filter { it.isNotEmpty() }.joinToString(" ")
}

private fun russianYearWord(years: Int): String {
    val mod100 = years % 100
    val mod10 = years % 10
    return when {
        mod100 in 11..14 -> "лет"
        mod10 == 1 -> "год"
        mod10 in 2..4 -> "года"
        else -> "лет"
    }
}
