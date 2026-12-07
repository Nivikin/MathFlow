package com.mathflow.app.engine

import com.mathflow.app.ui.CalculatorKeyboardMode
import com.mathflow.app.ui.CalculatorViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

class ExactTrigMathTest {

    @Test
    fun degreeMultiplesOfFifteenProduceExactFractionsAndRadicals() {
        assertEquals("1/2", ExactTrigMath.evaluateExactOrNull("sin(30)", AngleMode.DEG)?.display)
        assertEquals("√3/2", ExactTrigMath.evaluateExactOrNull("sin(60)", AngleMode.DEG)?.display)
        assertEquals("√2/2", ExactTrigMath.evaluateExactOrNull("sin(45)", AngleMode.DEG)?.display)
        assertEquals("(√6 − √2)/4", ExactTrigMath.evaluateExactOrNull("sin(15)", AngleMode.DEG)?.display)
        assertEquals("(√6 + √2)/4", ExactTrigMath.evaluateExactOrNull("cos(15)", AngleMode.DEG)?.display)
        assertEquals("2 − √3", ExactTrigMath.evaluateExactOrNull("tan(15)", AngleMode.DEG)?.display)
        assertEquals("2 + √3", ExactTrigMath.evaluateExactOrNull("tan(75)", AngleMode.DEG)?.display)
        assertEquals("1", ExactTrigMath.evaluateExactOrNull("tan(45)", AngleMode.DEG)?.display)
        assertEquals("√3/3", ExactTrigMath.evaluateExactOrNull("tan(30)", AngleMode.DEG)?.display)
        assertEquals("√3", ExactTrigMath.evaluateExactOrNull("tan(60)", AngleMode.DEG)?.display)
        assertEquals("0", ExactTrigMath.evaluateExactOrNull("sin(0)", AngleMode.DEG)?.display)
        assertEquals("1", ExactTrigMath.evaluateExactOrNull("sin(90)", AngleMode.DEG)?.display)
        assertEquals("0", ExactTrigMath.evaluateExactOrNull("cos(90)", AngleMode.DEG)?.display)
    }

    @Test
    fun quadrantSymmetriesNegativeAndLargeCoterminalAnglesWork() {
        assertEquals("−1/2", ExactTrigMath.evaluateExactOrNull("cos(120)", AngleMode.DEG)?.display)
        assertEquals("√2/2", ExactTrigMath.evaluateExactOrNull("sin(135)", AngleMode.DEG)?.display)
        assertEquals("1/2", ExactTrigMath.evaluateExactOrNull("sin(150)", AngleMode.DEG)?.display)
        assertEquals("−1/2", ExactTrigMath.evaluateExactOrNull("sin(210)", AngleMode.DEG)?.display)
        assertEquals("1/2", ExactTrigMath.evaluateExactOrNull("sin(390)", AngleMode.DEG)?.display)
        assertEquals("−1/2", ExactTrigMath.evaluateExactOrNull("sin(-30)", AngleMode.DEG)?.display)
        assertEquals("√3/2", ExactTrigMath.evaluateExactOrNull("cos(-30)", AngleMode.DEG)?.display)
        assertEquals("−√3", ExactTrigMath.evaluateExactOrNull("tan(120)", AngleMode.DEG)?.display)
        assertEquals("√3", ExactTrigMath.evaluateExactOrNull("cot(30)", AngleMode.DEG)?.display)
        assertEquals("1", ExactTrigMath.evaluateExactOrNull("cot(45)", AngleMode.DEG)?.display)
    }

    @Test
    fun radianMultiplesOfPiOverTwelveWorkAccurately() {
        assertEquals("1/2", ExactTrigMath.evaluateExactOrNull("sin(π/6)", AngleMode.RAD)?.display)
        assertEquals("√2/2", ExactTrigMath.evaluateExactOrNull("sin(π/4)", AngleMode.RAD)?.display)
        assertEquals("√3/2", ExactTrigMath.evaluateExactOrNull("sin(π/3)", AngleMode.RAD)?.display)
        assertEquals("(√6 − √2)/4", ExactTrigMath.evaluateExactOrNull("sin(π/12)", AngleMode.RAD)?.display)
        assertEquals("(√6 + √2)/4", ExactTrigMath.evaluateExactOrNull("sin(5π/12)", AngleMode.RAD)?.display)
        assertEquals("−1/2", ExactTrigMath.evaluateExactOrNull("cos(2π/3)", AngleMode.RAD)?.display)
        assertEquals("−√3/2", ExactTrigMath.evaluateExactOrNull("sin(-π/3)", AngleMode.RAD)?.display)
        assertEquals("√3", ExactTrigMath.evaluateExactOrNull("tan(π/3)", AngleMode.RAD)?.display)
    }

    @Test
    fun singularitiesThrowUndefinedDivisionByZeroError() {
        val tan90 = LocalMathEngine.evaluateImmediate(NumericRequest("tan(90)", AngleMode.DEG))
        assertIs<MathResult.Failure>(tan90)
        assertTrue(tan90.message.contains("Не определено"))

        assertFailsWith<DomainError> {
            ExactTrigMath.evaluateExactOrNull("tan(π/2)", AngleMode.RAD)
        }
        assertFailsWith<DomainError> {
            ExactTrigMath.evaluateExactOrNull("cot(0)", AngleMode.DEG)
        }
        assertFailsWith<DomainError> {
            ExactTrigMath.evaluateExactOrNull("cot(π)", AngleMode.RAD)
        }
    }

    @Test
    fun arithmeticCompositionsOverTrigValuesSimplifyExactly() {
        assertEquals("1", ExactTrigMath.evaluateExactOrNull("sin(30)+cos(60)", AngleMode.DEG)?.display)
        assertEquals("√3", ExactTrigMath.evaluateExactOrNull("2*sin(60)", AngleMode.DEG)?.display)
        assertEquals("1", ExactTrigMath.evaluateExactOrNull("sin(30)^2+cos(30)^2", AngleMode.DEG)?.display)
        assertEquals("2√2", ExactTrigMath.evaluateExactOrNull("4*sin(45)", AngleMode.DEG)?.display)
        assertEquals("1", ExactTrigMath.evaluateExactOrNull("tan(15)*tan(75)", AngleMode.DEG)?.display)
        assertEquals("√3/3", ExactTrigMath.evaluateExactOrNull("sin(30)/cos(30)", AngleMode.DEG)?.display)
    }

    @Test
    fun inverseTrigReturnsExactAnglesInDegAndPiFractionsInRad() {
        assertEquals("30", ExactTrigMath.evaluateExactOrNull("asin(1/2)", AngleMode.DEG)?.display)
        assertEquals("60", ExactTrigMath.evaluateExactOrNull("acos(1/2)", AngleMode.DEG)?.display)
        assertEquals("45", ExactTrigMath.evaluateExactOrNull("atan(1)", AngleMode.DEG)?.display)
        assertEquals("60", ExactTrigMath.evaluateExactOrNull("atan(√3)", AngleMode.DEG)?.display)
        assertEquals("30", ExactTrigMath.evaluateExactOrNull("atan(√3/3)", AngleMode.DEG)?.display)

        assertEquals("π/6", ExactTrigMath.evaluateExactOrNull("asin(1/2)", AngleMode.RAD)?.display)
        assertEquals("π/4", ExactTrigMath.evaluateExactOrNull("acos(√2/2)", AngleMode.RAD)?.display)
        assertEquals("π/3", ExactTrigMath.evaluateExactOrNull("atan(√3)", AngleMode.RAD)?.display)
        assertEquals("−π/6", ExactTrigMath.evaluateExactOrNull("asin(-1/2)", AngleMode.RAD)?.display)
    }

    @Test
    fun nonTabularAnglesFallBackCleanlyWithoutBreakingNumericEvaluation() {
        assertNull(ExactTrigMath.evaluateExactOrNull("sin(25)", AngleMode.DEG))
        val nonExact = LocalMathEngine.evaluateImmediate(NumericRequest("sin(25)", AngleMode.DEG))
        assertIs<MathResult.ApproximateScalar>(nonExact)
        assertNull(nonExact.exactDisplay)
    }

    @Test
    fun calculatorViewModelPrioritizesExactFractionRadicalAndDecimalChip() {
        val sin30 = CalculatorViewModel.validateAndEvaluate(
            expression = "sin(30)",
            angleMode = "DEG",
            precision = 8,
            decimalSeparator = ',',
            mode = CalculatorKeyboardMode.BASIC,
            validationMode = ValidationMode.NUMERIC
        )
        assertEquals("1/2", sin30.primary)
        assertEquals("0,5", sin30.secondary)
        val sin30Chips = CalculatorViewModel.buildAlternativeChips(
            result = sin30.result,
            rawPrimary = sin30.primary,
            rawSecondary = sin30.secondary,
            serializedExpression = "sin(30)",
            decimalSeparator = ','
        )
        assertNotNull(sin30Chips.firstOrNull())
        assertEquals("0,5", sin30Chips.first().label)
        assertTrue(sin30Chips.first().togglesFormat && sin30Chips.first().preferDecimal)

        val sin60 = CalculatorViewModel.validateAndEvaluate(
            expression = "sin(60)",
            angleMode = "DEG",
            precision = 7,
            decimalSeparator = ',',
            mode = CalculatorKeyboardMode.BASIC,
            validationMode = ValidationMode.NUMERIC
        )
        assertEquals("√3/2", sin60.primary)
        assertEquals("≈ 0,8660254", sin60.secondary)
        val sin60Chips = CalculatorViewModel.buildAlternativeChips(
            result = sin60.result,
            rawPrimary = sin60.primary,
            rawSecondary = sin60.secondary,
            serializedExpression = "sin(60)",
            decimalSeparator = ','
        )
        assertEquals("≈ 0,8660254", sin60Chips.first().label)

        // Ensure CalculatorViewModel keeps sin(pi / 6) exact-first even with ÷ key
        val vm = CalculatorViewModel()
        vm.updateEnvironment(com.mathflow.app.data.AppSettings(angleMode = "RAD"), null)
        vm.mutate { it.insertText("sin(π÷6)") }
        assertEquals(false, vm.showDecimalPrimary)

        // Ensure ordinary ÷ still defaults to decimal primary
        vm.clearAll()
        vm.mutate { it.insertText("6565÷57") }
        assertTrue(vm.showDecimalPrimary)
    }
}
