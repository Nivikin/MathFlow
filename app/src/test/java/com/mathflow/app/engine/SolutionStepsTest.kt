package com.mathflow.app.engine

import com.mathflow.app.ui.CalculatorKeyboardMode
import com.mathflow.app.ui.CalculatorViewModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SolutionStepsTest {
    @Test
    fun simpleArithmeticHasNoStepsAndNoStepsChip() {
        val result = NumericExpressionEngine.evaluate(NumericRequest("2 + 2")) as MathResult.ExactScalar
        assertEquals("4", result.value)
        assertTrue(result.solutionSteps().isEmpty())

        val chips = CalculatorViewModel.buildAlternativeChips(
            result = result,
            rawPrimary = "4",
            rawSecondary = "",
            serializedExpression = "2 + 2"
        )
        assertFalse(chips.any { it.opensSteps })
    }

    @Test
    fun quadraticAndLinearEquationsPopulateStepsAndChip() {
        val linear = LocalMathEngine.solveEquationImmediate("2x + 4 = 10") as MathResult.Equation
        assertEquals("x = 3", linear.summary)
        assertTrue(linear.steps.size >= 2)
        assertTrue(linear.steps.any { it.formula.contains("x = 3") })

        val quad = LocalMathEngine.solveEquationImmediate("x^2 - 5x + 6 = 0") as MathResult.Equation
        assertEquals("x₁ = 2, x₂ = 3", quad.summary)
        assertTrue(quad.steps.size >= 3)
        assertTrue(quad.steps.any { it.formula.contains("D =") })

        val chips = CalculatorViewModel.buildAlternativeChips(
            result = quad,
            rawPrimary = quad.summary,
            rawSecondary = "",
            serializedExpression = "x^2 - 5x + 6 = 0"
        )
        assertTrue(chips.any { it.opensSteps && it.label == "Шаги" })
    }

    @Test
    fun linearSystemAndInequalityPopulateSteps() {
        val sys = LocalMathEngine.solveSystemImmediate("2x + y = 5\nx - y = 1") as MathResult.LinearSystem
        assertEquals("x = 2, y = 1", sys.summary)
        assertTrue(sys.steps.size >= 3)
        assertTrue(sys.steps.any { "RREF" in it.title || "|" in it.formula })

        val ineq = LocalMathEngine.solveInequalityImmediate("x^2 - 5x + 6 >= 0") as MathResult.Inequality
        assertTrue(ineq.steps.size >= 3)
        assertTrue(ineq.steps.any { "+" in it.formula || "−" in it.formula })
    }

    @Test
    fun calculusOperationsPopulateStepsIncludingLHopital() {
        val deriv = NumericExpressionEngine.evaluate(NumericRequest("diff(x^3 + 2*x; x)")) as MathResult.CalculusResult
        assertTrue(deriv.display.contains("3") && deriv.display.contains("x ^ 2") && deriv.display.contains("2"))
        assertTrue(deriv.solutionSteps().size >= 3)

        val anti = NumericExpressionEngine.evaluate(NumericRequest("int(3*x^2; x)")) as MathResult.CalculusResult
        assertTrue(anti.display.contains("x ^ 3") && anti.display.endsWith("+ C"))
        assertTrue(anti.solutionSteps().size >= 2)

        val defint = NumericExpressionEngine.evaluate(NumericRequest("defint(x^2; x; 0; 3)")) as MathResult.ExactScalar
        assertEquals("9", defint.value)
        assertTrue(defint.solutionSteps().size >= 3)

        val lim = NumericExpressionEngine.evaluate(NumericRequest("limit((x^2 - 1)/(x - 1); x; 1)")) as MathResult.ExactScalar
        assertEquals("2", lim.value)
        assertTrue(lim.solutionSteps().size >= 3)
        assertTrue(lim.solutionSteps().any { "Лопиталя" in it.title })
    }

    @Test
    fun complexAndMatrixResultsPopulateSteps() {
        val complex = NumericExpressionEngine.evaluate(NumericRequest("3 + 4i", AngleMode.DEG)) as MathResult.ComplexResult
        assertEquals("5", complex.modulus)
        assertTrue(complex.steps.size >= 4)
        assertTrue(complex.steps.any { "|z|" in it.formula })

        val det = NumericExpressionEngine.evaluate(NumericRequest("det([[1;2];[3;4]])")) as MathResult.ExactScalar
        assertEquals("-2", det.value)
        assertTrue(det.solutionSteps().size >= 3)

        val inv = NumericExpressionEngine.evaluate(NumericRequest("inv([[1;2];[3;4]])")) as MathResult.Matrix
        assertTrue(inv.solutionSteps().size >= 3)
        assertTrue(inv.steps.any { "A⁻¹" in it.formula || "A⁻¹" in it.title })

        val preview = CalculatorViewModel.validateAndEvaluate(
            expression = "3 + 4i",
            angleMode = "DEG",
            mode = CalculatorKeyboardMode.BASIC,
            validationMode = ValidationMode.NUMERIC
        )
        assertTrue(preview.result!!.solutionSteps().size >= 4)
    }
}
