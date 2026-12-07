package com.mathflow.app.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class FinanceEngineTest {

    @Test
    fun annuityLoanComputesExactMonthlyPaymentAndZeroEndingBalance() {
        val result = FinanceEngine.calculateLoan(
            principal = 1_000_000.0,
            termMonths = 12,
            annualRatePercent = 12.0,
            paymentType = LoanPaymentType.ANNUITY
        )
        assertNotNull(result)
        val r = result!!
        assertEquals(88_848.79, r.firstMonthPayment, 0.05)
        assertEquals(r.firstMonthPayment, r.lastMonthPayment, 0.05)
        assertEquals(12, r.actualMonths)
        assertEquals(1, r.yearlySchedule.size)
        assertEquals(0.0, r.monthlySchedule.last().remainingBalance, 0.01)
        assertEquals(r.principal + r.totalInterest, r.totalPayment, 0.25)
    }

    @Test
    fun differentiatedLoanHasDescendingPaymentsAndZeroEndingBalance() {
        val result = FinanceEngine.calculateLoan(
            principal = 600_000.0,
            termMonths = 12,
            annualRatePercent = 12.0,
            paymentType = LoanPaymentType.DIFFERENTIATED
        )!!
        assertTrue(result.firstMonthPayment > result.lastMonthPayment)
        assertEquals(56_000.0, result.firstMonthPayment, 0.05)
        assertEquals(50_500.0, result.lastMonthPayment, 0.05)
        assertEquals(0.0, result.monthlySchedule.last().remainingBalance, 0.01)
    }

    @Test
    fun zeroRateLoanHasZeroInterest() {
        val annuity = FinanceEngine.calculateLoan(
            principal = 120_000.0,
            termMonths = 12,
            annualRatePercent = 0.0,
            paymentType = LoanPaymentType.ANNUITY
        )!!
        assertEquals(10_000.0, annuity.firstMonthPayment, 0.01)
        assertEquals(0.0, annuity.totalInterest, 0.01)
        assertEquals(0.0, annuity.overpaymentPercent, 0.01)
    }

    @Test
    fun earlyRepaymentReducesTermOrReducesPaymentAndSavesInterest() {
        val reduceTerm = FinanceEngine.calculateLoan(
            principal = 2_000_000.0,
            termMonths = 60,
            annualRatePercent = 15.0,
            paymentType = LoanPaymentType.ANNUITY,
            extraMonthlyPayment = 15_000.0,
            earlyStrategy = EarlyRepaymentStrategy.REDUCE_TERM
        )!!
        assertTrue(reduceTerm.hasEarlyRepayment)
        assertTrue(reduceTerm.actualMonths < reduceTerm.baselineMonths)
        assertTrue(reduceTerm.monthsSaved > 0)
        assertTrue(reduceTerm.interestSaved > 0.0)
        assertEquals(0.0, reduceTerm.monthlySchedule.last().remainingBalance, 0.01)

        val reducePayment = FinanceEngine.calculateLoan(
            principal = 1_000_000.0,
            termMonths = 36,
            annualRatePercent = 18.0,
            paymentType = LoanPaymentType.ANNUITY,
            oneTimeExtraAmount = 300_000.0,
            oneTimeExtraMonth = 6,
            earlyStrategy = EarlyRepaymentStrategy.REDUCE_PAYMENT
        )!!
        assertTrue(reducePayment.hasEarlyRepayment)
        assertTrue(reducePayment.interestSaved > 0.0)
        assertTrue(reducePayment.lastMonthPayment < reducePayment.firstMonthPayment)
        assertEquals(0.0, reducePayment.monthlySchedule.last().remainingBalance, 0.01)
    }

    @Test
    fun depositCapitalizationOrderingAndTopUpsAreAccurate() {
        val monthly = FinanceEngine.calculateDeposit(
            initialAmount = 100_000.0,
            monthlyTopUp = 0.0,
            annualRatePercent = 12.0,
            termMonths = 12,
            capitalization = DepositCapitalization.MONTHLY
        )!!
        val quarterly = FinanceEngine.calculateDeposit(
            initialAmount = 100_000.0,
            monthlyTopUp = 0.0,
            annualRatePercent = 12.0,
            termMonths = 12,
            capitalization = DepositCapitalization.QUARTERLY
        )!!
        val atEnd = FinanceEngine.calculateDeposit(
            initialAmount = 100_000.0,
            monthlyTopUp = 0.0,
            annualRatePercent = 12.0,
            termMonths = 12,
            capitalization = DepositCapitalization.AT_END
        )!!

        assertEquals(112_000.0, atEnd.finalBalance, 0.05)
        assertTrue(monthly.finalBalance > quarterly.finalBalance)
        assertTrue(quarterly.finalBalance > atEnd.finalBalance)
        assertEquals(112_682.50, monthly.finalBalance, 0.1)

        val withTopUps = FinanceEngine.calculateDeposit(
            initialAmount = 100_000.0,
            monthlyTopUp = 10_000.0,
            annualRatePercent = 12.0,
            termMonths = 12,
            capitalization = DepositCapitalization.MONTHLY
        )!!
        // Initial + 11 monthly top-ups (month 2..12) = 210_000 contributions
        assertEquals(210_000.0, withTopUps.totalContributions, 0.01)
        assertTrue(withTopUps.finalBalance > withTopUps.totalContributions)
    }

    @Test
    fun discountAndVatCalculateAndReconcileCorrectly() {
        val discount = FinanceEngine.calculateDiscount(
            originalPrice = 1000.0,
            discountPercent = 20.0,
            extraDiscountPercent = 10.0
        )!!
        assertEquals(720.0, discount.finalPrice, 0.01)
        assertEquals(280.0, discount.savedAmount, 0.01)
        assertEquals(28.0, discount.effectiveDiscountPercent, 0.01)

        assertNull(FinanceEngine.calculateDiscount(1000.0, 120.0))

        val vatAdd = FinanceEngine.calculateVat(1000.0, 20.0, VatMode.ADD)!!
        assertEquals(1000.0, vatAdd.amountWithoutVat, 0.01)
        assertEquals(200.0, vatAdd.vatAmount, 0.01)
        assertEquals(1200.0, vatAdd.amountWithVat, 0.01)

        val vatExtract = FinanceEngine.calculateVat(1000.0, 20.0, VatMode.EXTRACT)!!
        assertEquals(833.33, vatExtract.amountWithoutVat, 0.01)
        assertEquals(166.67, vatExtract.vatAmount, 0.01)
        assertEquals(1000.0, vatExtract.amountWithoutVat + vatExtract.vatAmount, 0.001)
    }

    @Test
    fun formattingUsesLocaleRootAsciiDigitsAndRespectsSeparator() {
        val prev = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("ar-EG"))
            assertEquals("125 430,50", FinanceEngine.formatMoney(125430.5, ','))
            assertEquals("125 430.50", FinanceEngine.formatMoney(125430.5, '.'))
            assertEquals("12,5%", FinanceEngine.formatPercent(12.5, ','))
            assertEquals("12.5%", FinanceEngine.formatPercent(12.5, '.'))
        } finally {
            Locale.setDefault(prev)
        }
    }

    @Test
    fun edgeCasesMassiveTermsExtraGreaterThanBalanceOverflowAndParsingWorkSafely() {
        // Early repayment exceeding remaining balance finishes in 1 month with zero remaining
        val oversizedExtra = FinanceEngine.calculateLoan(
            principal = 500_000.0,
            termMonths = 36,
            annualRatePercent = 18.0,
            paymentType = LoanPaymentType.ANNUITY,
            extraMonthlyPayment = 10_000_000.0,
            oneTimeExtraAmount = 5_000_000.0
        )!!
        assertEquals(1, oversizedExtra.actualMonths)
        assertEquals(0.0, oversizedExtra.monthlySchedule.last().remainingBalance, 0.001)
        assertEquals(500_000.0, oversizedExtra.monthlySchedule.first().principal, 0.01)

        // Massive 1000-year term caps cleanly at 600 months without hanging
        val thousandYears = FinanceEngine.calculateLoan(
            principal = 1_000_000.0,
            termMonths = 12_000,
            annualRatePercent = 12.0,
            paymentType = LoanPaymentType.ANNUITY
        )!!
        assertEquals(600, thousandYears.actualMonths)
        assertEquals(0.0, thousandYears.monthlySchedule.last().remainingBalance, 0.05)

        // Astronomical inputs overflowing Double intermediate sums fail safely with null instead of 0.0
        assertNull(
            FinanceEngine.calculateLoan(
                principal = 1e307,
                termMonths = 600,
                annualRatePercent = 200.0,
                paymentType = LoanPaymentType.ANNUITY
            )
        )
        assertNull(
            FinanceEngine.calculateDeposit(
                initialAmount = 1e307,
                monthlyTopUp = 1e306,
                annualRatePercent = 200.0,
                termMonths = 120,
                capitalization = DepositCapitalization.MONTHLY
            )
        )

        // Number parsing supports comma, dot, ASCII space, NBSP, rejects negatives and Infinity
        assertEquals(125430.5, FinanceEngine.parsePositiveOrZero("125\u00A0430,50")!!, 1e-6)
        assertEquals(18.5, FinanceEngine.parsePositiveOrZero(" 18.5 ")!!, 1e-6)
        assertNull(FinanceEngine.parsePositiveOrZero("-500"))
        assertNull(FinanceEngine.parsePositiveOrZero("Infinity"))
        assertNull(FinanceEngine.parsePositiveOrZero(""))
    }
}
