package com.mathflow.app.engine

import java.math.BigInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class RationalTest {
    @Test fun fractionsNormalizeAndKeepPositiveDenominators() {
        assertEquals(Rational.of(BigInteger.ONE, BigInteger.valueOf(2)), Rational.of(BigInteger.valueOf(2), BigInteger.valueOf(4)))
        assertEquals("-1/2", Rational.of(BigInteger.ONE, BigInteger.valueOf(-2)).toString())
        assertEquals(Rational.ZERO, Rational.of(BigInteger.ZERO, BigInteger.valueOf(-99)))
    }

    @Test fun arithmeticIsExact() {
        assertEquals("2/3", (Rational.of(1) / Rational.of(3) + Rational.of(1) / Rational.of(3)).toString())
        assertEquals("3/4", (Rational.fromDecimalLiteral("0.5") + Rational.fromDecimalLiteral("0.25")).toString())
        assertEquals("2", (Rational.of(BigInteger.valueOf(5), BigInteger.TWO) * Rational.of(BigInteger.valueOf(4), BigInteger.valueOf(5))).toString())
    }

    @Test fun decimalAndScientificLiteralsRemainExact() {
        assertEquals("1/2", Rational.fromDecimalLiteral("0.5").toString())
        assertEquals("3/8", Rational.fromDecimalLiteral("3.75e-1").toString())
        assertEquals("1200", Rational.fromDecimalLiteral("1.2e3").toString())
    }

    @Test fun integerPowersSupportNegativeExponents() {
        assertEquals("1024", Rational.of(2).pow(10).toString())
        assertEquals("1/8", Rational.of(2).pow(-3).toString())
        assertFailsWith<DivisionByZero> { Rational.ZERO.pow(-1) }
    }

    @Test fun comparisonAndRoundingAreExact() {
        assertTrue(Rational.of(BigInteger.ONE, BigInteger.valueOf(3)) < Rational.of(BigInteger.ONE, BigInteger.valueOf(2)))
        assertEquals(Rational.of(-2), Rational.of(BigInteger.valueOf(-3), BigInteger.valueOf(2)).floor())
        assertEquals(Rational.of(-1), Rational.of(BigInteger.valueOf(-3), BigInteger.valueOf(2)).ceil())
        assertEquals(Rational.of(2), Rational.fromDecimalLiteral("2.5").roundHalfEven())
        assertEquals(Rational.of(4), Rational.fromDecimalLiteral("3.5").roundHalfEven())
    }

    @Test fun divisionByZeroAndSizeLimitsAreTyped() {
        assertFailsWith<DivisionByZero> { Rational.ONE / Rational.ZERO }
        assertFailsWith<NumericOverflow> { Rational.of(BigInteger.ONE.shiftLeft(Rational.MAX_COMPONENT_BITS)) }
        assertFailsWith<ExpressionTooComplex> { Rational.ONE.pow(Rational.MAX_POWER + 1) }
        assertFailsWith<NumericOverflow> { Rational.fromDecimalLiteral("1e-1000").toDoubleChecked() }
    }

    @Test fun largeSignedFractionsRemainNormalizedAndComparable() {
        val huge = BigInteger.ONE.shiftLeft(1024)
        assertEquals("-1/3", Rational.of(huge.negate(), huge.multiply(BigInteger.valueOf(3))).toString())
        assertTrue(Rational.of(BigInteger.valueOf(-2), BigInteger.valueOf(3)) < Rational.ZERO)
        assertEquals("-1/4", (Rational.of(-1) / Rational.of(4)).toString())
    }

    @Test fun integerSquareRootIsPortableAndExact() {
        assertEquals(BigInteger.valueOf(9), Rational.integerSquareRoot(BigInteger.valueOf(81)))
        assertEquals(BigInteger.valueOf(9), Rational.integerSquareRoot(BigInteger.valueOf(90)))
    }
}
