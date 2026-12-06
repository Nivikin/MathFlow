package com.mathflow.app.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ExpressionEvaluatorTest {
    private fun eval(input: String) = ExpressionEvaluator.evaluate(input)

    @Test fun arithmeticPrecedence() {
        assertEquals(14.0, eval("2+3*4"), 1e-10)
        assertEquals(20.0, eval("(2+3)*4"), 1e-10)
    }

    @Test fun exponentiationIsRightAssociative() {
        assertEquals(512.0, eval("2^3^2"), 1e-10)
    }

    @Test fun unaryMinusBindsBelowExponentiation() {
        assertEquals(-4.0, eval("-2^2"), 1e-10)
    }

    @Test fun implicitMultiplicationWorks() {
        assertEquals(14.0, eval("2(3+4)"), 1e-10)
        assertEquals(2.0 * Math.PI, eval("2π"), 1e-10)
    }

    @Test fun functionsAndAngleModesWork() {
        assertEquals(0.5, ExpressionEvaluator.evaluate("sin(30)", AngleMode.DEG), 1e-10)
        assertEquals(1.0, ExpressionEvaluator.evaluate("cos(0)", AngleMode.RAD), 1e-10)
        assertEquals(3.0, eval("sqrt(9)"), 1e-10)
    }

    @Test fun postfixOperationsWork() {
        assertEquals(120.0, eval("5!"), 1e-10)
        assertEquals(0.25, eval("25%"), 1e-10)
    }

    @Test fun decimalCommaAndMultipleArgumentsWork() {
        assertEquals(4.0, eval("2,5+1,5"), 1e-10)
        assertEquals(2.0, eval("min(2;3)"), 1e-10)
    }

    @Test fun divisionByZeroFailsClearly() {
        assertFailsWith<IllegalArgumentException> { eval("1/0") }
    }
}
