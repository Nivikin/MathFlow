package com.mathflow.app.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class CalculusEngineTest {
    @Test fun propertyBasedDerivativesMatchCentralDifferenceAt5Points() {
        val expressions = listOf(
            "x^3 + sin(x)",
            "2*x^2 - 5*x + 7",
            "x * exp(x)",
            "sin(2*x + 1) + cos(x^2)",
            "ln(x + 3) / (x + 1)",
            "sqrt(x^2 + 4)",
            "tan(x)",
            "atan(x)"
        )
        val samplePoints = listOf(0.3, 0.7, 1.1, 1.4, 2.2)
        val h = 1e-6

        expressions.forEach { exprText ->
            val exprAst = ExpressionParser(exprText).parse()
            val derivAst = CalculusEngine.diffAst(exprAst, "x")
            samplePoints.forEach { x ->
                val fPlus = GraphEngine.evalFast(exprAst, x + h, AngleMode.RAD)
                val fMinus = GraphEngine.evalFast(exprAst, x - h, AngleMode.RAD)
                val numericalDeriv = (fPlus - fMinus) / (2.0 * h)
                val symbolicAtX = GraphEngine.evalFast(derivAst, x, AngleMode.RAD)
                assertTrue(
                    abs(numericalDeriv - symbolicAtX) < 1e-5,
                    "Derivative mismatch for '$exprText' at x=$x: num=$numericalDeriv sym=$symbolicAtX"
                )
            }
        }
    }

    @Test fun symbolicDerivativeSimplifiesAndSupportsPointEvaluationAndGraph() {
        val res = LocalMathEngine.evaluateImmediate(NumericRequest("diff(x^3 + sin(x); x)"))
        val calc = assertIs<MathResult.CalculusResult>(res)
        assertTrue(calc.display.contains("3") && calc.display.contains("cos(x)"), "Got ${calc.display}")

        val atPoint = LocalMathEngine.evaluateImmediate(NumericRequest("diff(x^2 + 3*x; x; 2)"))
        val atCalc = assertIs<MathResult.CalculusResult>(atPoint)
        assertEquals("7", atCalc.display)

        val graph = GraphEngine.compile("diff(x^3 + sin(x); x)")
        assertIs<CompiledGraphSpec.DerivativeComparison>(graph)
    }

    @Test fun propertyBasedIndefiniteIntegralsDifferentiateBackToOriginal() {
        val cases = listOf(
            "x^2 + 3*x - 1",
            "1/x",
            "sin(2*x + 1)",
            "cos(3*x)",
            "exp(2*x)",
            "1/(x^2 + 4)",
            "sqrt(2*x + 3)"
        )
        val points = listOf(0.4, 0.8, 1.3, 1.9, 2.5)
        val h = 1e-6

        cases.forEach { exprText ->
            val fAst = ExpressionParser(exprText).parse()
            val antiRes = LocalMathEngine.evaluateImmediate(NumericRequest("int($exprText; x)"))
            val calc = assertIs<MathResult.CalculusResult>(antiRes)
            assertTrue(calc.display.endsWith("+ C"), "Missing + C in ${calc.display}")

            val antiBody = calc.display.removeSuffix("+ C").trim()
            val antiAst = ExpressionParser(antiBody).parse()
            points.forEach { x ->
                val fVal = GraphEngine.evalFast(fAst, x, AngleMode.RAD)
                val antiPrime = (GraphEngine.evalFast(antiAst, x + h, AngleMode.RAD) - GraphEngine.evalFast(antiAst, x - h, AngleMode.RAD)) / (2.0 * h)
                assertTrue(
                    abs(fVal - antiPrime) < 1e-4,
                    "Antiderivative check failed for '$exprText' at x=$x: f=$fVal F'=$antiPrime"
                )
            }
        }

        // Unsupported non-elementary integral returns clean UNSUPPORTED status
        val unsupported = LocalMathEngine.evaluateImmediate(NumericRequest("int(sin(x^2); x)"))
        assertIs<MathResult.Unsupported>(unsupported)
    }

    @Test fun definiteIntegralsCoverExactRationalsTrigAndAsymptoteGuard() {
        val exact = LocalMathEngine.evaluateImmediate(NumericRequest("defint(x^2; x; 0; 1)"))
        assertEquals("1/3", (exact as MathResult.ExactScalar).value)

        val sinPi = LocalMathEngine.evaluateImmediate(NumericRequest("defint(sin(x); x; 0; π)"))
        assertEquals("2", (sinPi as MathResult.ExactScalar).value)

        val approxPi = LocalMathEngine.evaluateImmediate(NumericRequest("defint(1/(1+x^2); x; 0; 1)"))
        assertIs<MathResult.CalculusResult>(approxPi)
        assertTrue(approxPi.display.contains("π") || abs(approxPi.approximateValue!!.toDouble() - PI / 4.0) < 1e-6)
    }

    @Test fun limitsHandleLHopitalInfinityAndDiscontinuities() {
        val sinXoverX = LocalMathEngine.evaluateImmediate(NumericRequest("limit(sin(x)/x; x; 0)"))
        assertEquals("1", (sinXoverX as MathResult.ExactScalar).value)

        val removable = LocalMathEngine.evaluateImmediate(NumericRequest("limit((x^2 - 1)/(x - 1); x; 1)"))
        assertEquals("2", (removable as MathResult.ExactScalar).value)

        val atInf = LocalMathEngine.evaluateImmediate(NumericRequest("limit((2*x^2 + 1)/(x^2 - 3); x; ∞)"))
        assertEquals("2", (atInf as MathResult.ExactScalar).value)

        val dne = LocalMathEngine.evaluateImmediate(NumericRequest("limit(1/x; x; 0)"))
        assertIs<MathResult.Undefined>(dne)
        assertTrue(dne.reason.contains("не существует", ignoreCase = true))
    }
}
