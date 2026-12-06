package com.mathflow.app.engine

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ComplexMathTest {
    @Test fun exactComplexArithmeticPowersAndConjugates() {
        val iSq = LocalMathEngine.evaluateImmediate(NumericRequest("i^2"))
        assertEquals("-1", (iSq as MathResult.ExactScalar).value)

        val onePlusIPow4 = LocalMathEngine.evaluateImmediate(NumericRequest("(1 + i)^4"))
        assertEquals("-4", (onePlusIPow4 as MathResult.ExactScalar).value)

        val div = LocalMathEngine.evaluateImmediate(NumericRequest("(3 + 4i)/(1 - 2i)", angleMode = AngleMode.DEG))
        val c = assertIs<MathResult.ComplexResult>(div)
        assertEquals("−1 + 2i", c.algebraic)
        assertEquals("√5", c.modulus)
        assertEquals("−1 − 2i", c.conjugate)
    }

    @Test fun modulusConjugateAndPolarFormsInDegAndRad() {
        val mod = LocalMathEngine.evaluateImmediate(NumericRequest("abs(3 + 4i)"))
        assertEquals("5", (mod as MathResult.ExactScalar).value)

        val resDeg = LocalMathEngine.evaluateImmediate(NumericRequest("3 + 4i", angleMode = AngleMode.DEG))
        val degComplex = assertIs<MathResult.ComplexResult>(resDeg)
        assertEquals("3 + 4i", degComplex.algebraic)
        assertEquals("5", degComplex.modulus)
        assertTrue(degComplex.polar.contains("53.13") || degComplex.polar.contains("53,13"), degComplex.polar)
        assertTrue(degComplex.polar.endsWith("°"), degComplex.polar)

        val resRad = LocalMathEngine.evaluateImmediate(NumericRequest("3 + 4i", angleMode = AngleMode.RAD))
        val radComplex = assertIs<MathResult.ComplexResult>(resRad)
        assertTrue(radComplex.polar.contains("0.9273 рад") || radComplex.polar.contains("0,9273 рад"), radComplex.polar)

        val conj = LocalMathEngine.evaluateImmediate(NumericRequest("conj(3 + 4i)"))
        assertEquals("3 − 4i", (conj as MathResult.ComplexResult).algebraic)

        val argDeg = LocalMathEngine.evaluateImmediate(NumericRequest("arg(1 + i)", angleMode = AngleMode.DEG))
        assertEquals(45.0, (argDeg as MathResult.ApproximateScalar).value, 1e-6)
    }

    @Test fun negativeSqrtInsideComplexContextWorksWithoutBreakingRealDomainError() {
        val withI = LocalMathEngine.evaluateImmediate(NumericRequest("sqrt(-4) + 0*i"))
        val res = assertIs<MathResult.ComplexResult>(withI)
        assertEquals("2i", res.algebraic)

        // Real-only sqrt(-1) remains DOMAIN_ERROR per existing validator contract
        assertEquals(ExpressionStatus.DOMAIN_ERROR, ExpressionValidator.validate("sqrt(-1)").status)
        assertTrue(abs(ComplexDouble(0.0, 2.0).absVal() - 2.0) < 1e-9)
    }
}
