package com.mathflow.app.engine

import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class VectorEngineTest {
    private fun eval(expr: String, angleMode: AngleMode = AngleMode.DEG): MathResult =
        NumericExpressionEngine.evaluate(NumericRequest(expr, angleMode))

    @Test
    fun vectorArithmeticNormDotCrossAndAnglesWork() {
        val sum = assertIs<MathResult.Vector>(eval("2 * vec(1; 2) + vec(3; -1)"))
        assertEquals(listOf("5", "3"), sum.components)

        val normExact = assertIs<MathResult.ExactScalar>(eval("norm(vec(1; 2; 3))"))
        assertEquals("√14", normExact.value)

        val normMat = assertIs<MathResult.ExactScalar>(eval("norm([[3; 4]])"))
        assertEquals("5", normMat.value)

        val dot = assertIs<MathResult.ExactScalar>(eval("dot(vec(1; 2; 3); vec(4; -5; 6))"))
        assertEquals("12", dot.value)

        val cross = assertIs<MathResult.Vector>(eval("cross(vec(1; 0; 0); vec(0; 1; 0))"))
        assertEquals(listOf("0", "0", "1"), cross.components)

        val deg90 = assertIs<MathResult.ExactScalar>(eval("angle(vec(1; 0); vec(0; 1))", AngleMode.DEG))
        assertEquals("90°", deg90.value)

        val rad90 = assertIs<MathResult.ExactScalar>(eval("angle(vec(1; 0); vec(0; 1))", AngleMode.RAD))
        assertEquals("π/2", rad90.value)

        val deg45 = assertIs<MathResult.ExactScalar>(eval("angle(vec(1; 1); vec(1; 0))", AngleMode.DEG))
        assertEquals("45°", deg45.value)

        val rad45 = assertIs<MathResult.ExactScalar>(eval("angle(vec(1; 1); vec(1; 0))", AngleMode.RAD))
        assertEquals("π/4", rad45.value)

        // General non-special angle checks DEG vs RAD ratio
        val degGeneral = assertIs<MathResult.ApproximateScalar>(eval("angle(vec(1; 3); vec(4; 1))", AngleMode.DEG))
        val radGeneral = assertIs<MathResult.ApproximateScalar>(eval("angle(vec(1; 3); vec(4; 1))", AngleMode.RAD))
        assertTrue(abs(degGeneral.value - radGeneral.value * 180.0 / kotlin.math.PI) < 1e-9)
    }

    @Test
    fun invalidVectorInputsReturnClearFailures() {
        val cross2d = assertIs<MathResult.Failure>(eval("cross(vec(1; 2); vec(3; 4))"))
        assertTrue(cross2d.message.contains("3D", ignoreCase = true))

        val zeroAngle = assertIs<MathResult.Failure>(eval("angle(vec(0; 0); vec(1; 2))"))
        assertTrue(zeroAngle.message.contains("нулевого", ignoreCase = true))

        val dimMismatch = assertIs<MathResult.Failure>(eval("dot(vec(1; 2); vec(1; 2; 3))"))
        assertTrue(dimMismatch.message.contains("Размерности", ignoreCase = true))
    }

    @Test
    fun propertyBasedCrossProductOrthogonalityAndAnticommutativity() {
        val rng = Random(20260902)
        repeat(50) {
            val u = "vec(${rng.nextInt(-9, 10)}; ${rng.nextInt(-9, 10)}; ${rng.nextInt(-9, 10)})"
            val v = "vec(${rng.nextInt(-9, 10)}; ${rng.nextInt(-9, 10)}; ${rng.nextInt(-9, 10)})"

            val dotU = assertIs<MathResult.ExactScalar>(eval("dot(cross($u; $v); $u)"))
            val dotV = assertIs<MathResult.ExactScalar>(eval("dot(cross($u; $v); $v)"))
            assertEquals("0", dotU.value)
            assertEquals("0", dotV.value)

            val sumAnti = assertIs<MathResult.Vector>(eval("cross($u; $v) + cross($v; $u)"))
            assertEquals(listOf("0", "0", "0"), sumAnti.components)
        }
    }
}
