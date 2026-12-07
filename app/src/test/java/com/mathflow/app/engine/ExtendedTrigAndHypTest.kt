package com.mathflow.app.engine

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ExtendedTrigAndHypTest {
    private fun exactOrFormatted(result: MathResult): String = when (result) {
        is MathResult.ExactScalar -> result.value
        is MathResult.ApproximateScalar -> result.exactDisplay ?: result.formatted
        else -> error("Unexpected scalar result: $result")
    }

    @Test fun evaluatesReciprocalTrigInDegreesAndRadians() {
        val sec60 = LocalMathEngine.evaluateImmediate(NumericRequest("sec(60)", AngleMode.DEG))
        assertEquals("2", exactOrFormatted(sec60))

        val csc30 = LocalMathEngine.evaluateImmediate(NumericRequest("csc(30)", AngleMode.DEG))
        assertEquals("2", exactOrFormatted(csc30))

        val cot45 = LocalMathEngine.evaluateImmediate(NumericRequest("cot(45)", AngleMode.DEG))
        assertEquals("1", exactOrFormatted(cot45))

        val radSec = LocalMathEngine.evaluateImmediate(NumericRequest("sec(pi/3)", AngleMode.RAD))
        assertEquals("2", exactOrFormatted(radSec))
    }

    @Test fun evaluatesInverseTrigWithContinuousArccot() {
        val acotNeg1 = LocalMathEngine.evaluateImmediate(NumericRequest("acot(-1)", AngleMode.DEG))
        assertEquals("135", exactOrFormatted(acotNeg1))

        val acotNeg1Rad = LocalMathEngine.evaluateImmediate(NumericRequest("acot(-1)", AngleMode.RAD)) as MathResult.ApproximateScalar
        assertTrue(acotNeg1Rad.value in 2.35..2.36, "Expected 3*pi/4, got ${acotNeg1Rad.value}")

        val asec2 = LocalMathEngine.evaluateImmediate(NumericRequest("asec(2)", AngleMode.DEG))
        assertEquals("60", exactOrFormatted(asec2))

        val acsc2 = LocalMathEngine.evaluateImmediate(NumericRequest("acsc(2)", AngleMode.DEG))
        assertEquals("30", exactOrFormatted(acsc2))
    }

    @Test fun detectsTrigPolesAndDomainViolationsCleanly() {
        val secPole = LocalMathEngine.evaluateImmediate(NumericRequest("sec(90)", AngleMode.DEG)) as MathResult.Failure
        assertTrue(secPole.message.contains("Не определено"))

        val cscPole = LocalMathEngine.evaluateImmediate(NumericRequest("csc(0)", AngleMode.DEG)) as MathResult.Failure
        assertTrue(cscPole.message.contains("Не определено"))

        val badArcosh = LocalMathEngine.evaluateImmediate(NumericRequest("arcosh(0.5)", AngleMode.DEG)) as MathResult.Failure
        assertTrue(badArcosh.message.contains("arcosh"))

        val badAsech = LocalMathEngine.evaluateImmediate(NumericRequest("asech(2)", AngleMode.DEG)) as MathResult.Failure
        assertTrue(badAsech.message.contains("arsech"))
    }

    @Test fun evaluatesAllHyperbolicFunctionsIndependentOfAngleMode() {
        val funcs = listOf(
            "sinh(1)", "cosh(1)", "tanh(1)", "coth(2)", "sech(1)", "csch(1)",
            "arsinh(2)", "arcosh(2)", "artanh(0.5)", "arcoth(2)", "arsech(0.5)", "arcsch(1)"
        )
        for (expr in funcs) {
            val degRes = LocalMathEngine.evaluateImmediate(NumericRequest(expr, AngleMode.DEG))
            val radRes = LocalMathEngine.evaluateImmediate(NumericRequest(expr, AngleMode.RAD))
            assertTrue(degRes is MathResult.ExactScalar || degRes is MathResult.ApproximateScalar, "Failed $expr in DEG: $degRes")
            assertEquals(degRes.toString(), radRes.toString(), "Hyperbolic $expr should be identical in DEG and RAD")
        }

        // Large negative argument stability for arsinh (no catastrophic cancellation)
        val stableNeg = LocalMathEngine.evaluateImmediate(NumericRequest("arsinh(-100000000)", AngleMode.DEG)) as MathResult.ApproximateScalar
        assertTrue(stableNeg.value.isFinite() && stableNeg.value < -18.0)
        // Exact identities at zero/one
        assertEquals("0", exactOrFormatted(LocalMathEngine.evaluateImmediate(NumericRequest("arsinh(0)", AngleMode.DEG))))
        assertEquals("0", exactOrFormatted(LocalMathEngine.evaluateImmediate(NumericRequest("arcosh(1)", AngleMode.DEG))))
    }

    @Test fun differentiatesReciprocalAndHyperbolicFunctions() {
        val dSec = LocalMathEngine.evaluateImmediate(NumericRequest("diff(sec(x); x)", AngleMode.RAD))
        assertIs<MathResult.CalculusResult>(dSec)
        assertTrue(dSec.display.contains("sec") && dSec.display.contains("tan"))

        val dCot = LocalMathEngine.evaluateImmediate(NumericRequest("diff(cot(x); x)", AngleMode.RAD))
        assertIs<MathResult.CalculusResult>(dCot)
        assertTrue(dCot.display.contains("sin"))

        val dSinh = LocalMathEngine.evaluateImmediate(NumericRequest("diff(sinh(x); x)", AngleMode.RAD))
        assertIs<MathResult.CalculusResult>(dSinh)
        assertEquals("cosh(x)", dSinh.display)
    }
}
