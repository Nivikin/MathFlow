package com.mathflow.app.engine

import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale
import kotlin.math.pow

enum class LoanPaymentType(private val labelRu: String, private val labelEn: String) {
    ANNUITY("Аннуитетный", "Annuity"),
    DIFFERENTIATED("Дифф. платёж", "Differentiated");

    val label: String get() = EngineStrings.t(labelRu, labelEn)
}

enum class EarlyRepaymentStrategy(private val labelRu: String, private val labelEn: String) {
    REDUCE_TERM("Уменьшить срок", "Reduce term"),
    REDUCE_PAYMENT("Уменьшить платёж", "Reduce payment");

    val label: String get() = EngineStrings.t(labelRu, labelEn)
}

enum class DepositCapitalization(
    private val labelRu: String,
    private val labelEn: String,
    val monthsInterval: Int
) {
    MONTHLY("Ежемесячно", "Monthly", 1),
    QUARTERLY("Ежеквартально", "Quarterly", 3),
    YEARLY("Раз в год", "Yearly", 12),
    AT_END("В конце срока", "At maturity", 0);

    val label: String get() = EngineStrings.t(labelRu, labelEn)
}

enum class VatMode(private val labelRu: String, private val labelEn: String) {
    ADD("Начислить НДС", "Add VAT"),
    EXTRACT("Выделить НДС", "Extract VAT");

    val label: String get() = EngineStrings.t(labelRu, labelEn)
}

data class LoanScheduleRow(
    val periodIndex: Int,
    val payment: Double,
    val principal: Double,
    val interest: Double,
    val extra: Double,
    val remainingBalance: Double
)

data class LoanCalculationResult(
    val principal: Double,
    val firstMonthPayment: Double,
    val lastMonthPayment: Double,
    val baselineTotalInterest: Double,
    val totalPayment: Double,
    val totalInterest: Double,
    val overpaymentPercent: Double,
    val actualMonths: Int,
    val baselineMonths: Int,
    val interestSaved: Double,
    val monthsSaved: Int,
    val hasEarlyRepayment: Boolean,
    val monthlySchedule: List<LoanScheduleRow>,
    val yearlySchedule: List<LoanScheduleRow>
)

data class DepositPeriodRow(
    val periodIndex: Int,
    val contributions: Double,
    val interestEarned: Double,
    val balance: Double
)

data class DepositCalculationResult(
    val initialAmount: Double,
    val totalContributions: Double,
    val totalInterest: Double,
    val finalBalance: Double,
    val effectiveYieldPercent: Double,
    val monthlySchedule: List<DepositPeriodRow>,
    val yearlySchedule: List<DepositPeriodRow>
)

data class DiscountCalculationResult(
    val originalPrice: Double,
    val finalPrice: Double,
    val savedAmount: Double,
    val effectiveDiscountPercent: Double
)

data class VatCalculationResult(
    val amountWithoutVat: Double,
    val vatAmount: Double,
    val amountWithVat: Double,
    val vatRatePercent: Double
)

object FinanceEngine {
    private const val MAX_TERM_MONTHS = 600

    fun parsePositiveOrZero(text: String): Double? {
        val cleaned = text.replace(" ", "")
            .replace("\u00A0", "")
            .replace("\u202F", "")
        val parsed = StatsRegressionEngine.parseNumber(cleaned) ?: return null
        if (!parsed.isFinite() || parsed < 0.0) return null
        return parsed
    }

    fun roundMoney(value: Double): Double {
        if (!value.isFinite()) return 0.0
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).toDouble()
    }

    fun formatMoney(value: Double, decimalSeparator: Char = ','): String {
        if (!value.isFinite()) return "—"
        val scaled = BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP)
        val negative = scaled.signum() < 0
        val plain = scaled.abs().toPlainString()
        val parts = plain.split('.')
        val intPart = parts[0]
        val fracPart = parts.getOrElse(1) { "00" }
        val groupedInt = buildString {
            val firstGroup = intPart.length % 3
            var idx = 0
            if (firstGroup > 0) {
                append(intPart, 0, firstGroup)
                idx = firstGroup
            }
            while (idx < intPart.length) {
                if (isNotEmpty()) append(' ')
                append(intPart, idx, idx + 3)
                idx += 3
            }
        }
        val sign = if (negative) "−" else ""
        return "$sign$groupedInt$decimalSeparator$fracPart"
    }

    fun formatPercent(value: Double, decimalSeparator: Char = ','): String {
        if (!value.isFinite()) return "0%"
        val scaled = BigDecimal.valueOf(value)
            .setScale(2, RoundingMode.HALF_UP)
            .stripTrailingZeros()
            .toPlainString()
        val localized = if (decimalSeparator == '.') scaled else scaled.replace('.', decimalSeparator)
        return "${localized.replace('-', '−')}%"
    }

    fun formatPlainNumber(value: Double, decimalSeparator: Char = ','): String {
        if (!value.isFinite()) return "0"
        val scaled = BigDecimal.valueOf(value)
            .setScale(2, RoundingMode.HALF_UP)
            .stripTrailingZeros()
            .toPlainString()
        return if (decimalSeparator == '.') scaled else scaled.replace('.', decimalSeparator)
    }

    fun calculateLoan(
        principal: Double,
        termMonths: Int,
        annualRatePercent: Double,
        paymentType: LoanPaymentType,
        extraMonthlyPayment: Double = 0.0,
        oneTimeExtraAmount: Double = 0.0,
        oneTimeExtraMonth: Int = 1,
        earlyStrategy: EarlyRepaymentStrategy = EarlyRepaymentStrategy.REDUCE_TERM
    ): LoanCalculationResult? {
        if (!principal.isFinite() || principal <= 0.0) return null
        if (!annualRatePercent.isFinite() || annualRatePercent < 0.0) return null
        val months = termMonths.coerceIn(1, MAX_TERM_MONTHS)
        val cleanPrincipal = roundMoney(principal)
        if (cleanPrincipal <= 0.0) return null
        val monthlyRate = annualRatePercent.coerceAtMost(200.0) / 12.0 / 100.0
        val cleanExtraMonthly = extraMonthlyPayment.coerceAtLeast(0.0).takeIf { it.isFinite() } ?: 0.0
        val cleanOneTime = oneTimeExtraAmount.coerceAtLeast(0.0).takeIf { it.isFinite() } ?: 0.0
        val cleanOneTimeMonth = oneTimeExtraMonth.coerceIn(1, months)

        val baseline = simulateLoan(
            principal = cleanPrincipal,
            termMonths = months,
            monthlyRate = monthlyRate,
            paymentType = paymentType,
            extraMonthly = 0.0,
            oneTimeExtra = 0.0,
            oneTimeMonth = 1,
            strategy = EarlyRepaymentStrategy.REDUCE_TERM
        ) ?: return null
        val actual = if (cleanExtraMonthly > 0.0 || cleanOneTime > 0.0) {
            simulateLoan(
                principal = cleanPrincipal,
                termMonths = months,
                monthlyRate = monthlyRate,
                paymentType = paymentType,
                extraMonthly = cleanExtraMonthly,
                oneTimeExtra = cleanOneTime,
                oneTimeMonth = cleanOneTimeMonth,
                strategy = earlyStrategy
            ) ?: return null
        } else {
            baseline
        }

        if (!actual.totalPayment.isFinite() || !actual.totalInterest.isFinite()) return null
        val totalPay = roundMoney(actual.totalPayment)
        val totalInt = roundMoney(actual.totalInterest)
        val baselineInt = roundMoney(baseline.totalInterest)
        if (!totalPay.isFinite() || !totalInt.isFinite()) return null
        val overpayPct = if (cleanPrincipal > 0.0) (totalInt / cleanPrincipal) * 100.0 else 0.0
        val interestSaved = roundMoney((baselineInt - totalInt).coerceAtLeast(0.0))
        val monthsSaved = (baseline.schedule.size - actual.schedule.size).coerceAtLeast(0)
        val yearly = aggregateLoanByYear(actual.schedule)

        return LoanCalculationResult(
            principal = cleanPrincipal,
            firstMonthPayment = actual.schedule.firstOrNull()?.payment ?: 0.0,
            lastMonthPayment = actual.schedule.lastOrNull()?.payment ?: 0.0,
            baselineTotalInterest = baselineInt,
            totalPayment = totalPay,
            totalInterest = totalInt,
            overpaymentPercent = overpayPct,
            actualMonths = actual.schedule.size,
            baselineMonths = baseline.schedule.size,
            interestSaved = interestSaved,
            monthsSaved = monthsSaved,
            hasEarlyRepayment = cleanExtraMonthly > 0.0 || cleanOneTime > 0.0,
            monthlySchedule = actual.schedule,
            yearlySchedule = yearly
        )
    }

    private data class SimLoanOut(
        val schedule: List<LoanScheduleRow>,
        val totalPayment: Double,
        val totalInterest: Double
    )

    private fun annuityPaymentAmount(balance: Double, monthlyRate: Double, monthsLeft: Int): Double {
        if (monthsLeft <= 0 || balance <= 0.0) return 0.0
        if (monthlyRate <= 1e-12) return balance / monthsLeft.toDouble()
        val invFactor = (1.0 + monthlyRate).pow(-monthsLeft)
        val denom = 1.0 - invFactor
        if (denom <= 1e-12 || !denom.isFinite()) return balance / monthsLeft.toDouble()
        return balance * (monthlyRate / denom)
    }

    private fun simulateLoan(
        principal: Double,
        termMonths: Int,
        monthlyRate: Double,
        paymentType: LoanPaymentType,
        extraMonthly: Double,
        oneTimeExtra: Double,
        oneTimeMonth: Int,
        strategy: EarlyRepaymentStrategy
    ): SimLoanOut? {
        var remaining = principal
        var currentAnnuity = annuityPaymentAmount(principal, monthlyRate, termMonths)
        if (!currentAnnuity.isFinite()) return null
        var currentPrincipalSlice = principal / termMonths.toDouble()
        val rows = ArrayList<LoanScheduleRow>(termMonths)
        var totalPaid = 0.0
        var totalInterest = 0.0

        for (month in 1..termMonths) {
            if (remaining <= 0.004) break
            val rawInterest = remaining * monthlyRate
            if (!rawInterest.isFinite()) return null
            val interest = roundMoney(rawInterest)
            val isLastScheduledMonth = month == termMonths
            val basePrincipal = when (paymentType) {
                LoanPaymentType.ANNUITY -> {
                    if (isLastScheduledMonth) {
                        remaining
                    } else {
                        val candidate = (currentAnnuity - interest).coerceAtLeast(0.0)
                        candidate.coerceAtMost(remaining)
                    }
                }
                LoanPaymentType.DIFFERENTIATED -> {
                    if (isLastScheduledMonth) remaining
                    else currentPrincipalSlice.coerceAtMost(remaining)
                }
            }
            val requestedExtra = extraMonthly + if (oneTimeExtra > 0.0 && month == oneTimeMonth) oneTimeExtra else 0.0
            val headroomAfterRegular = (remaining - basePrincipal).coerceAtLeast(0.0)
            val actualExtra = roundMoney(requestedExtra.coerceAtMost(headroomAfterRegular))
            val totalPrincipal = if (remaining - (basePrincipal + actualExtra) < 0.01) {
                roundMoney(remaining)
            } else {
                roundMoney((basePrincipal + actualExtra).coerceAtMost(remaining))
            }
            val adjustedExtra = roundMoney((actualExtra).coerceAtMost(totalPrincipal))
            val rawPayment = totalPrincipal + interest
            if (!rawPayment.isFinite()) return null
            val payment = roundMoney(rawPayment)
            remaining = roundMoney((remaining - totalPrincipal).coerceAtLeast(0.0))

            totalPaid += payment
            totalInterest += interest
            if (!totalPaid.isFinite() || !totalInterest.isFinite()) return null
            rows += LoanScheduleRow(
                periodIndex = month,
                payment = payment,
                principal = totalPrincipal,
                interest = interest,
                extra = adjustedExtra,
                remainingBalance = remaining
            )

            if (strategy == EarlyRepaymentStrategy.REDUCE_PAYMENT && adjustedExtra > 0.0 && remaining > 0.004) {
                val monthsLeft = termMonths - month
                if (monthsLeft > 0) {
                    if (paymentType == LoanPaymentType.ANNUITY) {
                        currentAnnuity = annuityPaymentAmount(remaining, monthlyRate, monthsLeft)
                        if (!currentAnnuity.isFinite()) return null
                    } else {
                        currentPrincipalSlice = remaining / monthsLeft.toDouble()
                    }
                }
            }
        }
        return SimLoanOut(rows, totalPaid, totalInterest)
    }

    private fun aggregateLoanByYear(monthly: List<LoanScheduleRow>): List<LoanScheduleRow> =
        monthly.chunked(12).mapIndexed { yearIdx, chunk ->
            LoanScheduleRow(
                periodIndex = yearIdx + 1,
                payment = roundMoney(chunk.sumOf { it.payment }),
                principal = roundMoney(chunk.sumOf { it.principal }),
                interest = roundMoney(chunk.sumOf { it.interest }),
                extra = roundMoney(chunk.sumOf { it.extra }),
                remainingBalance = chunk.last().remainingBalance
            )
        }

    fun calculateDeposit(
        initialAmount: Double,
        monthlyTopUp: Double,
        annualRatePercent: Double,
        termMonths: Int,
        capitalization: DepositCapitalization
    ): DepositCalculationResult? {
        if (!initialAmount.isFinite() || initialAmount < 0.0) return null
        if (!monthlyTopUp.isFinite() || monthlyTopUp < 0.0) return null
        if (!annualRatePercent.isFinite() || annualRatePercent < 0.0) return null
        val months = termMonths.coerceIn(1, MAX_TERM_MONTHS)
        val cleanInitial = roundMoney(initialAmount)
        val cleanTopUp = roundMoney(monthlyTopUp)
        if (cleanInitial <= 0.0 && cleanTopUp <= 0.0) return null

        val monthlyRate = annualRatePercent.coerceAtMost(200.0) / 12.0 / 100.0
        var activePrincipal = cleanInitial
        var uncapitalizedInterest = 0.0
        var totalContributions = cleanInitial
        var totalInterest = 0.0
        val rows = ArrayList<DepositPeriodRow>(months)

        for (month in 1..months) {
            if (month > 1 && cleanTopUp > 0.0) {
                val sumPrincipal = activePrincipal + cleanTopUp
                val sumContrib = totalContributions + cleanTopUp
                if (!sumPrincipal.isFinite() || !sumContrib.isFinite()) return null
                activePrincipal = roundMoney(sumPrincipal)
                totalContributions = roundMoney(sumContrib)
            }
            val rawMonthInt = activePrincipal * monthlyRate
            if (!rawMonthInt.isFinite()) return null
            val monthInterest = roundMoney(rawMonthInt)
            val sumUncap = uncapitalizedInterest + monthInterest
            val sumTotalInt = totalInterest + monthInterest
            if (!sumUncap.isFinite() || !sumTotalInt.isFinite()) return null
            uncapitalizedInterest = roundMoney(sumUncap)
            totalInterest = roundMoney(sumTotalInt)

            val shouldCapitalize = when (capitalization) {
                DepositCapitalization.AT_END -> month == months
                else -> (month % capitalization.monthsInterval == 0) || month == months
            }
            if (shouldCapitalize && uncapitalizedInterest > 0.0) {
                val sumCap = activePrincipal + uncapitalizedInterest
                if (!sumCap.isFinite()) return null
                activePrincipal = roundMoney(sumCap)
                uncapitalizedInterest = 0.0
            }

            val rowBal = activePrincipal + uncapitalizedInterest
            if (!rowBal.isFinite()) return null
            rows += DepositPeriodRow(
                periodIndex = month,
                contributions = totalContributions,
                interestEarned = totalInterest,
                balance = roundMoney(rowBal)
            )
        }

        val finalBal = rows.lastOrNull()?.balance ?: cleanInitial
        val effectiveYield = if (totalContributions > 0.0) (totalInterest / totalContributions) * 100.0 else 0.0
        val yearly = rows.chunked(12).mapIndexed { idx, chunk ->
            val last = chunk.last()
            DepositPeriodRow(
                periodIndex = idx + 1,
                contributions = last.contributions,
                interestEarned = last.interestEarned,
                balance = last.balance
            )
        }

        return DepositCalculationResult(
            initialAmount = cleanInitial,
            totalContributions = totalContributions,
            totalInterest = totalInterest,
            finalBalance = finalBal,
            effectiveYieldPercent = effectiveYield,
            monthlySchedule = rows,
            yearlySchedule = yearly
        )
    }

    fun calculateDiscount(
        originalPrice: Double,
        discountPercent: Double,
        extraDiscountPercent: Double = 0.0
    ): DiscountCalculationResult? {
        if (!originalPrice.isFinite() || originalPrice < 0.0) return null
        if (!discountPercent.isFinite() || discountPercent !in 0.0..100.0) return null
        if (!extraDiscountPercent.isFinite() || extraDiscountPercent !in 0.0..100.0) return null
        val cleanOrig = roundMoney(originalPrice)
        val afterFirst = cleanOrig * (1.0 - discountPercent / 100.0)
        val rawFinal = afterFirst * (1.0 - extraDiscountPercent / 100.0)
        if (!rawFinal.isFinite()) return null
        val finalPrice = roundMoney(rawFinal)
        val saved = roundMoney((cleanOrig - finalPrice).coerceAtLeast(0.0))
        val effPct = if (cleanOrig > 0.0) (saved / cleanOrig) * 100.0 else 0.0
        return DiscountCalculationResult(
            originalPrice = cleanOrig,
            finalPrice = finalPrice,
            savedAmount = saved,
            effectiveDiscountPercent = effPct
        )
    }

    fun calculateVat(
        amount: Double,
        vatRatePercent: Double,
        mode: VatMode
    ): VatCalculationResult? {
        if (!amount.isFinite() || amount < 0.0) return null
        if (!vatRatePercent.isFinite() || vatRatePercent < 0.0) return null
        val cleanAmount = roundMoney(amount)
        val cleanRate = vatRatePercent.coerceAtMost(200.0)
        return when (mode) {
            VatMode.ADD -> {
                val rawVat = cleanAmount * (cleanRate / 100.0)
                if (!rawVat.isFinite()) return null
                val vat = roundMoney(rawVat)
                val rawWithVat = cleanAmount + vat
                if (!rawWithVat.isFinite()) return null
                val withVat = roundMoney(rawWithVat)
                VatCalculationResult(
                    amountWithoutVat = cleanAmount,
                    vatAmount = vat,
                    amountWithVat = withVat,
                    vatRatePercent = cleanRate
                )
            }
            VatMode.EXTRACT -> {
                val withoutVat = roundMoney(cleanAmount / (1.0 + cleanRate / 100.0))
                val vat = roundMoney((cleanAmount - withoutVat).coerceAtLeast(0.0))
                VatCalculationResult(
                    amountWithoutVat = withoutVat,
                    vatAmount = vat,
                    amountWithVat = cleanAmount,
                    vatRatePercent = cleanRate
                )
            }
        }
    }
}
