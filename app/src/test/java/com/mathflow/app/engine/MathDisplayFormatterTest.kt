package com.mathflow.app.engine

import kotlin.test.Test
import kotlin.test.assertEquals

class MathDisplayFormatterTest {
    @Test fun formatsAlgebraicAndEquationOutputWithoutProgrammerArtifacts() {
        assertEquals("2x − 10 = 0", MathDisplayFormatter.format("2*x - 10 = 0"))
        assertEquals("2(x − 5)", MathDisplayFormatter.format("2*(x - 5)"))
        assertEquals("(x − 3)(x + 3)", MathDisplayFormatter.format("(x - 3)*(x + 3)"))
        assertEquals("2x(x + 2)", MathDisplayFormatter.format("2*x*(x + 2)"))
        assertEquals("2×3", MathDisplayFormatter.format("2*3"))
        assertEquals("−6", MathDisplayFormatter.format("-6"))
        assertEquals("0,841", MathDisplayFormatter.format("0.841"))
    }

    @Test fun formatsExactAndApproximatePercentages() {
        assertEquals("60%", MathDisplayFormatter.formatPercentage("3/5"))
        assertEquals("25%", MathDisplayFormatter.formatPercentage("1/4"))
        assertEquals("≈ 33,33%", MathDisplayFormatter.formatPercentage("1/3"))
        assertEquals("≈ 314,16%", MathDisplayFormatter.formatPercentage("3.14159265359"))
        assertEquals("≈ 12,35%", MathDisplayFormatter.formatPercentage("0.123456789"))
    }

    @Test fun formatsNormalFormAndGraphPowersWithTypographyMinusAndSuperscripts() {
        assertEquals("−x² + y = 0", MathDisplayFormatter.format("-x^2 + y = 0"))
        assertEquals("y = x²", MathDisplayFormatter.format("y = x^(2)"))
        assertEquals("x² + y² − 9 = 0", MathDisplayFormatter.format("x^2 + y^2 - 9 = 0"))
    }
}
