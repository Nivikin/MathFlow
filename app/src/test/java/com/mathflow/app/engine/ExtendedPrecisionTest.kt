package com.mathflow.app.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ExtendedPrecisionTest {
    @Test
    fun rationalPrecisionAboveTen() {
        assertEquals("0,00048828125", RationalDisplay.decimalFor("1/2048", ',', 12))
        assertEquals("0.00048828125", RationalDisplay.decimalFor("1/2048", '.', 15))
        assertEquals("≈ 0,058823529411765", RationalDisplay.decimalFor("1/17", ',', 15))
    }

    @Test
    fun geometryAndConversionKeepRequestedPrecision() {
        assertEquals("1.234567890123", Geometry3DEngine.formatDecimal(1.234567890123, '.', 12))
        assertTrue(Geometry3DEngine.formatDecimal(1.234567890123e-15, '.', 15).startsWith("1.234567890123"))
        assertTrue(UnitConverter.formatValue(1.234567890123e-8, 15, '.').startsWith("1.234567890123"))
    }
}
