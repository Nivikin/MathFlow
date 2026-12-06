package com.mathflow.app.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

class NumericExpressionEngineTest {
    private fun exact(expression: String, angleMode: AngleMode = AngleMode.DEG): Rational =
        (NumericExpressionEngine.evaluateValue(expression, angleMode) as NumericValue.Exact).value

    private fun approx(expression: String, angleMode: AngleMode = AngleMode.DEG): Double =
        (NumericExpressionEngine.evaluateValue(expression, angleMode) as NumericValue.Approximate).value

    @Test fun exactArithmeticDoesNotPassThroughDouble() {
        assertEquals("2/3", exact("1/3+1/3").toString())
        assertEquals("3/4", exact("1/2+1/4").toString())
        assertEquals("3/4", exact("0.5+0.25").toString())
        assertEquals("1/2", exact("2/4").toString())
        assertEquals("2", exact("5/2*4/5").toString())
        assertEquals("1/8", exact("2^(-3)").toString())
    }

    @Test fun fractionControlExamplesRemainExactAcrossCompoundOperations() {
        assertEquals("3/5", exact("15/25").toString())
        assertEquals("3/4", exact("1/2+1/4").toString())
        assertEquals("5/6", exact("2/3+1/6").toString())
        assertEquals("2/3", exact("3/4*8/9").toString())
        assertEquals("1/4", exact("5/6/(10/3)").toString())
        assertEquals("1", exact("1/2+1/3+1/6").toString())
    }

    @Test fun documentedPercentSemanticsAreConsistent() {
        assertEquals("1/4", exact("25%").toString())
        assertEquals("20", exact("200*10%").toString())
        assertEquals("2000", exact("200/10%").toString())
        assertEquals("220", exact("200+10%").toString())
        assertEquals("180", exact("200-10%").toString())
        assertEquals("440", exact("(200+10%)*2").toString())
        assertEquals("440", exact("2*(200+10%)").toString())
        assertEquals("180", exact("200+(-10%)").toString())
    }

    @Test fun legacyNumericRegressionsRemainAvailable() {
        assertEquals(4.0, ExpressionEvaluator.evaluate("2+2"), 1e-10)
        assertEquals(14.0, ExpressionEvaluator.evaluate("2+3×4"), 1e-10)
        assertEquals(20.0, ExpressionEvaluator.evaluate("(2+3)×4"), 1e-10)
        assertEquals(512.0, ExpressionEvaluator.evaluate("2^3^2"), 1e-10)
        assertEquals(-4.0, ExpressionEvaluator.evaluate("-2^2"), 1e-10)
        assertEquals(14.0, ExpressionEvaluator.evaluate("2(3+4)"), 1e-10)
        assertEquals(120.0, ExpressionEvaluator.evaluate("5!"), 1e-10)
        assertEquals(0.25, ExpressionEvaluator.evaluate("25%"), 1e-10)
        assertEquals(4.0, ExpressionEvaluator.evaluate("2,5+1,5"), 1e-10)
        assertEquals(2.0, ExpressionEvaluator.evaluate("min(2;3)"), 1e-10)
        assertEquals(2 * Math.PI, ExpressionEvaluator.evaluate("2π"), 1e-10)
    }

    @Test fun scientificFunctionsReturnApproximateResultsAndPreserveModes() {
        assertEquals(0.5, approx("sin(30)"), 1e-10)
        assertEquals(0.5, approx("sin(π/6)", AngleMode.RAD), 1e-10)
        assertEquals(1.0, approx("cos(0)", AngleMode.RAD), 1e-10)
        assertEquals("0.5", (LocalMathEngine.evaluateImmediate(NumericRequest("sin(30)")) as MathResult.ApproximateScalar).formatted)
        assertEquals(2.0, approx("log10(100)"), 1e-10)
        assertEquals("9", (LocalMathEngine.evaluateImmediate(NumericRequest("sqrt(81)")) as MathResult.ExactScalar).value)
        assertEquals("3/2", (LocalMathEngine.evaluateImmediate(NumericRequest("cbrt(27/8)")) as MathResult.ExactScalar).value)
        assertEquals("-2", (LocalMathEngine.evaluateImmediate(NumericRequest("cbrt(-8)")) as MathResult.ExactScalar).value)
        assertEquals("3", (LocalMathEngine.evaluateImmediate(NumericRequest("Ans*5", lastAnswer = "3/5")) as MathResult.ExactScalar).value)
        assertIs<MathResult.Failure>(LocalMathEngine.evaluateImmediate(NumericRequest("Ans*5", lastAnswer = null)))
    }

    @Test fun exactSquareRootsAndIntegerFunctionsStayExact() {
        assertEquals("3/2", exact("sqrt(9/4)").toString())
        assertEquals("-2", exact("floor(-3/2)").toString())
        assertEquals("-1", exact("ceil(-3/2)").toString())
        assertEquals("2", exact("round(5/2)").toString())
    }

    @Test fun errorsAreTypedAndCarryPositions() {
        assertEquals(SourceRange(0, 3), assertFailsWith<DivisionByZero> { NumericExpressionEngine.evaluateValue("1/0") }.sourceRange)
        assertTrue(assertFailsWith<DomainError> { NumericExpressionEngine.evaluateValue("sqrt(-1)") }.sourceRange.endExclusive > 0)
        assertFailsWith<DomainError> { NumericExpressionEngine.evaluateValue("asin(2)") }
        assertFailsWith<UnsupportedOperation> { NumericExpressionEngine.evaluateValue("x+1") }
        assertIs<MathResult.Failure>(LocalMathEngine.evaluateImmediate(NumericRequest("2+*3")))
    }

    @Test fun overflowAndUnsupportedComplexityNeverBecomeInfinity() {
        assertFailsWith<NumericOverflow> { NumericExpressionEngine.evaluateValue("exp(1000)") }
        assertFailsWith<NumericOverflow> { NumericExpressionEngine.evaluateValue("99999999999999999999999999999999999999999999999999^1000") }
        val tooDeep = "(".repeat(70) + "1" + ")".repeat(70)
        assertFailsWith<ExpressionTooComplex> { NumericExpressionEngine.evaluateValue(tooDeep) }
    }

    @Test fun roundingIsOnlyAppliedWhenFormattingTheApproximation() {
        val value = approx("sin(1)", AngleMode.RAD)
        val result = LocalMathEngine.evaluateImmediate(NumericRequest("sin(1)", AngleMode.RAD, precision = 3)) as MathResult.ApproximateScalar
        assertEquals(value, result.value, 0.0)
        assertEquals("0.841", result.formatted)
    }
}
