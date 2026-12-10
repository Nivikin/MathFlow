package com.mathflow.app.engine

import kotlin.math.abs
import kotlin.math.exp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StatsRegressionEngineTest {
    @Test
    fun descriptiveStatsComputeExactSampleAndPopulationMetrics() {
        val parsed = StatsRegressionEngine.parseSampleNumbers("2, 4, 4, 4, 5, 5, 7, 9")
        val stats = StatsRegressionEngine.computeStats(parsed)
        assertEquals(8, stats.n)
        assertEquals(40.0, stats.sum, 1e-12)
        assertEquals(5.0, stats.mean, 1e-12)
        assertEquals(4.5, stats.median, 1e-12)
        assertEquals(listOf(4.0), stats.modes)
        assertEquals(2.0, stats.min, 1e-12)
        assertEquals(9.0, stats.max, 1e-12)
        assertEquals(4.0, stats.populationVariance, 1e-12)
        assertEquals(2.0, stats.populationStdDev, 1e-12)
        assertEquals(32.0 / 7.0, stats.sampleVariance!!, 1e-12)

        // Single observation: sample variance undefined
        val single = StatsRegressionEngine.computeStats(listOf(3.5))
        assertNull(single.sampleVariance)
        assertEquals(0.0, single.populationVariance, 1e-12)
    }

    @Test
    fun sampleParserHandlesCommasSemicolonsSpacesAndDecimals() {
        assertEquals(listOf(1.5, 2.5, 3.0), StatsRegressionEngine.parseSampleNumbers("1,5 2,5 3"))
        assertEquals(listOf(1.0, 2.0, 3.0, 4.0), StatsRegressionEngine.parseSampleNumbers("1; 2; 3, 4"))
        assertEquals(listOf(1.0, 2.0, 3.0), StatsRegressionEngine.parseSampleNumbers("1,2,3"))
    }

    @Test
    fun regressionRecoversExactLinearQuadraticAndExponentialModels() {
        // y = 2.5x - 1
        val linPts = (-2..3).map { x -> x.toDouble() to (2.5 * x - 1.0) }
        val lin = StatsRegressionEngine.computeRegression(linPts, RegressionModel.LINEAR)
        assertTrue(abs(lin.coefficients[0] - 2.5) < 1e-9)
        assertTrue(abs(lin.coefficients[1] - (-1.0)) < 1e-9)
        assertEquals(1.0, lin.rSquared, 1e-9)

        // y = 1.5x^2 - 2x + 3
        val quadPts = (-2..3).map { x -> val xd = x.toDouble(); xd to (1.5 * xd * xd - 2.0 * xd + 3.0) }
        val quad = StatsRegressionEngine.computeRegression(quadPts, RegressionModel.QUADRATIC)
        assertTrue(abs(quad.coefficients[0] - 1.5) < 1e-8)
        assertTrue(abs(quad.coefficients[1] - (-2.0)) < 1e-8)
        assertTrue(abs(quad.coefficients[2] - 3.0) < 1e-8)
        assertEquals(1.0, quad.rSquared, 1e-9)

        // y = 3 * e^(0.5x)
        val expPts = (0..4).map { x -> val xd = x.toDouble(); xd to (3.0 * exp(0.5 * xd)) }
        val expo = StatsRegressionEngine.computeRegression(expPts, RegressionModel.EXPONENTIAL)
        assertTrue(abs(expo.coefficients[0] - 3.0) < 1e-6)
        assertTrue(abs(expo.coefficients[1] - 0.5) < 1e-6)
        assertEquals(1.0, expo.rSquared, 1e-9)

        // Verify fitted curve parses cleanly for GraphScreen
        val parsed = ExpressionParser(quad.expressionForGraph).parse()
        assertEquals(1.5 * 4.0 - 4.0 + 3.0, GraphEngine.evalFast(parsed, 2.0, AngleMode.RAD), 1e-6)
    }

    @Test
    fun physicalConstantsEvaluateInNumericAndDoNotBreakAlgebraVariables() {
        val cRes = assertIs<MathResult.ExactScalar>(NumericExpressionEngine.evaluate(NumericRequest("c")))
        assertEquals("299792458", cRes.value)

        val gSmall = assertIs<MathResult.ExactScalar>(NumericExpressionEngine.evaluate(NumericRequest("g")))
        assertEquals("196133/20000", gSmall.value)

        val gBig = assertIs<MathResult.ExactScalar>(NumericExpressionEngine.evaluate(NumericRequest("G")))
        assertEquals("66743/1000000000000000", gBig.value)

        val kB = assertIs<MathResult.ExactScalar>(NumericExpressionEngine.evaluate(NumericRequest("k_B")))
        assertTrue(kB.value.contains('/'))

        val eps = assertIs<MathResult.ApproximateScalar>(NumericExpressionEngine.evaluate(NumericRequest("ε₀")))
        assertEquals(8.8541878188e-12, eps.value, 1e-20)

        // Algebra mode still treats c, g as equation unknowns
        val eqRes = EquationSolver.solve("c + 2 = 5")
        assertEquals("c = 3", eqRes.summary)
    }
}
