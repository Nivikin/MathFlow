package com.mathflow.app.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.E
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sin

class AdvancedCalculusAndOdeTest {

    private fun evalAt(expr: String, values: Map<String, Double>): Double {
        val tree = NumericExpressionEngine.parse(expr, values.keys)
        val bound = values.mapValues { (_, v) -> NumericValue.Approximate(v) }
        val result = NumericExpressionEngine.evaluateTreeValue(
            tree = tree,
            angleMode = AngleMode.RAD,
            boundValues = bound
        )
        return when (result) {
            is NumericValue.Exact -> result.value.numerator.toDouble() / result.value.denominator.toDouble()
            is NumericValue.Approximate -> result.value
        }
    }

    @Test
    fun partialDerivativeDifferentiatesMultivariableFunctionAccurately() {
        val dx = CalculusEngine.partialDiff("x^2*y + sin(y*z)", "x")
        val dy = CalculusEngine.partialDiff("x^2*y + sin(y*z)", "y")

        val point = mapOf("x" to 2.0, "y" to 3.0, "z" to 0.5)
        assertEquals(2.0 * 2.0 * 3.0, evalAt(dx.derivative, point), 1e-6)
        assertEquals(2.0 * 2.0 + 0.5 * cos(3.0 * 0.5), evalAt(dy.derivative, point), 1e-6)
        assertTrue("Steps should be non-empty", dx.steps.size >= 2)
        assertTrue("Steps should mention held variables", dx.steps.first().explanation?.contains("y") == true)
    }

    @Test
    fun gradientAutoDetectsAndSupportsExplicitVariables() {
        val g2 = CalculusEngine.gradient("x^2 + 3*x*y + y^2")
        assertEquals(listOf("x", "y"), g2.variables)
        assertEquals(2, g2.components.size)
        val pt2 = mapOf("x" to 1.5, "y" to -2.0)
        assertEquals(2.0 * 1.5 + 3.0 * (-2.0), evalAt(g2.components[0].second, pt2), 1e-6)
        assertEquals(3.0 * 1.5 + 2.0 * (-2.0), evalAt(g2.components[1].second, pt2), 1e-6)

        val g3 = CalculusEngine.gradient("x*y*z", listOf("x", "y", "z"))
        assertEquals(3, g3.components.size)
        val pt3 = mapOf("x" to 2.0, "y" to 3.0, "z" to 5.0)
        assertEquals(15.0, evalAt(g3.components[0].second, pt3), 1e-6)
        assertEquals(10.0, evalAt(g3.components[1].second, pt3), 1e-6)
        assertEquals(6.0, evalAt(g3.components[2].second, pt3), 1e-6)
    }

    @Test
    fun calculatorRoutesPdiffAndGradCalls() {
        val pdiffRes = NumericExpressionEngine.evaluate(NumericRequest("pdiff(x^2*y; x)", AngleMode.RAD))
        assertTrue("Expected CalculusResult for pdiff, got $pdiffRes", pdiffRes is MathResult.CalculusResult)
        pdiffRes as MathResult.CalculusResult
        assertEquals("pdiff", pdiffRes.operation)
        assertEquals(12.0, evalAt(pdiffRes.display, mapOf("x" to 2.0, "y" to 3.0)), 1e-6)

        val gradRes = NumericExpressionEngine.evaluate(NumericRequest("grad(x^2 + y^2; x; y)", AngleMode.RAD))
        assertTrue("Expected CalculusResult for grad, got $gradRes", gradRes is MathResult.CalculusResult)
        gradRes as MathResult.CalculusResult
        assertEquals("grad", gradRes.operation)
        assertTrue("Gradient display should contain separator", gradRes.display.contains(";"))
    }

    @Test
    fun taylorSeriesMatchesMaclaurinAndShiftedExpansions() {
        val sinTaylor = CalculusEngine.taylorSeries("sin(x)", "x", 0.0, 5)
        assertEquals(sin(0.5), evalAt(sinTaylor.polynomial, mapOf("x" to 0.5)), 1e-4)
        assertTrue(sinTaylor.steps.size >= 4)

        val expTaylor = CalculusEngine.taylorSeries("exp(x)", "x", 0.0, 4)
        assertEquals(exp(0.4), evalAt(expTaylor.polynomial, mapOf("x" to 0.4)), 1e-3)

        val lnTaylor = CalculusEngine.taylorSeries("ln(x)", "x", 1.0, 4)
        assertEquals(ln(1.2), evalAt(lnTaylor.polynomial, mapOf("x" to 1.2)), 1e-3)
    }

    @Test(expected = DomainError::class)
    fun taylorSeriesThrowsAtSingularity() {
        CalculusEngine.taylorSeries("ln(x)", "x", 0.0, 3)
    }

    @Test
    fun odeSolverRk4MatchesAnalyticalExponentialAndOutperformsEuler() {
        val rk4 = OdeSolver.solveOdeRk4("y", y0 = 1.0, x0 = 0.0, x1 = 1.0, step = 0.1)
        val euler = OdeSolver.solveOdeEuler("y", y0 = 1.0, x0 = 0.0, x1 = 1.0, step = 0.1)

        val rk4Err = abs(rk4.finalY - E)
        val eulerErr = abs(euler.finalY - E)

        assertTrue("RK4 error $rk4Err should be < 1e-5", rk4Err < 1e-5)
        assertTrue("RK4 ($rk4Err) should be far more accurate than Euler ($eulerErr)", rk4Err * 100.0 < eulerErr)
        assertEquals(1.0, rk4.points.last().x, 1e-12)
        assertEquals(11, rk4.points.size)
        assertTrue(rk4.steps.size >= 3)
    }

    @Test
    fun odeSolverHandlesNonAutonomousAndBackwardIntegration() {
        // y' = -2*x*y, y(0) = 1 => y(x) = exp(-x^2)
        val gaussian = OdeSolver.solveOdeRk4("-2*x*y", y0 = 1.0, x0 = 0.0, x1 = 1.0, step = 0.05)
        assertEquals(exp(-1.0), gaussian.finalY, 1e-5)

        // Backward: y' = y, y(1) = e => y(0) = 1
        val backward = OdeSolver.solveOdeRk4("y", y0 = E, x0 = 1.0, x1 = 0.0, step = 0.1)
        assertEquals(1.0, backward.finalY, 1e-4)
        assertEquals(0.0, backward.points.last().x, 1e-12)
    }

    @Test(expected = DomainError::class)
    fun odeSolverRejectsZeroStep() {
        OdeSolver.solveOdeRk4("y", y0 = 1.0, x0 = 0.0, x1 = 1.0, step = 0.0)
    }

    @Test(expected = SyntaxError::class)
    fun odeSolverRejectsEmptyExpression() {
        OdeSolver.solveOdeRk4("   ", y0 = 1.0, x0 = 0.0, x1 = 1.0, step = 0.1)
    }

    @Test(expected = DomainError::class)
    fun odeSolverDetectsFiniteTimeBlowUp() {
        // y' = y^2, y(0) = 1 => y(x) = 1 / (1 - x), blows up at x = 1
        OdeSolver.solveOdeRk4("y^2", y0 = 1.0, x0 = 0.0, x1 = 2.0, step = 0.01)
    }
}
