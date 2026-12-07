package com.mathflow.app.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PolarAndEngTest {
    @Test fun evaluatesPolarPhasorNotationWithCorrectPrecedenceAndUnaryAngles() {
        val mag90 = LocalMathEngine.evaluateImmediate(NumericRequest("10∠90", AngleMode.DEG)) as MathResult.ComplexResult
        assertEquals("10i", mag90.algebraic)

        val negAngle = LocalMathEngine.evaluateImmediate(NumericRequest("10∠−90", AngleMode.DEG)) as MathResult.ComplexResult
        assertEquals("−10i", negAngle.algebraic)

        // Higher precedence than multiplication: 10 ∠ 90 × 2 == (10 ∠ 90) × 2 == 20i
        val mulPrecedence = LocalMathEngine.evaluateImmediate(NumericRequest("10∠90×2", AngleMode.DEG)) as MathResult.ComplexResult
        assertEquals("20i", mulPrecedence.algebraic)

        // 3 ∠ 0 + 4 ∠ 90 == 3 + 4i, |z| = 5
        val sumPhasors = LocalMathEngine.evaluateImmediate(NumericRequest("3∠0+4∠90", AngleMode.DEG)) as MathResult.ComplexResult
        assertEquals("3 + 4i", sumPhasors.algebraic)
        assertEquals("5", sumPhasors.modulus)

        // Radians angle mode
        val radPolar = LocalMathEngine.evaluateImmediate(NumericRequest("2∠(pi/2)", AngleMode.RAD)) as MathResult.ComplexResult
        assertEquals("2i", radPolar.algebraic)
    }

    @Test fun formatsEngineeringSiPrefixesOnlyOutsideThreshold() {
        assertNull(MathDisplayFormatter.formatEngineeringSi(0.0))
        assertNull(MathDisplayFormatter.formatEngineeringSi(500.0))
        assertNull(MathDisplayFormatter.formatEngineeringSi(0.015))
        assertNull(MathDisplayFormatter.formatEngineeringSi(999.9))

        assertEquals("1 к", MathDisplayFormatter.formatEngineeringSi(1000.0, ','))
        assertEquals("4,7 м", MathDisplayFormatter.formatEngineeringSi(0.0047, ','))
        assertEquals("25 мк", MathDisplayFormatter.formatEngineeringSi(0.000025, ','))
        assertEquals("1.5 Г", MathDisplayFormatter.formatEngineeringSi(1_500_000_000.0, '.'))
        assertEquals("−12 н", MathDisplayFormatter.formatEngineeringSi(-1.2e-8, ','))
        assertEquals("2,5 п", MathDisplayFormatter.formatEngineeringSi(2.5e-12, ','))
        assertEquals("1 Т", MathDisplayFormatter.formatEngineeringSi(1e12, ','))

        val formatted = MathDisplayFormatter.formatEngineeringSi(2500.0, ',')
        assertTrue(formatted != null && formatted.endsWith("к"))
    }
}
