package com.mathflow.app.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RationalDisplayTest {
    @Test fun formatsFiniteDecimalFormsExactly() {
        assertEquals("0,6", RationalDisplay.decimalFor("3/5", ','))
        assertEquals("0,6", RationalDisplay.decimalFor("15/25", ','))
        assertEquals("0,5", RationalDisplay.decimalFor("1/2", ','))
        assertEquals("0,25", RationalDisplay.decimalFor("1/4", ','))
        assertEquals("1,75", RationalDisplay.decimalFor("7/4", ','))
        assertNull(RationalDisplay.decimalFor("15/5", '.'))
    }

    @Test fun formatsShortPeriodicDecimalsExactlyWithoutApproximationGlyph() {
        assertEquals("0,(3)", RationalDisplay.decimalFor("1/3", ','))
        assertEquals("0,(6)", RationalDisplay.decimalFor("2/3", ','))
        assertEquals("0,(142857)", RationalDisplay.decimalFor("1/7", ','))
        assertEquals("1,1(6)", RationalDisplay.decimalFor("7/6", ','))
    }

    @Test fun formatsLongPeriodicDecimalsWithApproximationAndNoEllipsis() {
        assertEquals("≈ 115,1754386", RationalDisplay.decimalFor("6565/57", ',', 8))
        assertEquals("≈ 115.175439", RationalDisplay.cleanDecimalFor("6565/57", '.', 6))
    }

    @Test fun omitsIntegerAndPreservesExactCopy() {
        assertNull(RationalDisplay.decimalFor("3/1"))
        assertEquals("3/5\n0,6", RationalDisplay.copyText("3/5", "0,6"))
        assertEquals("3", RationalDisplay.copyText("3", null))
    }
}
