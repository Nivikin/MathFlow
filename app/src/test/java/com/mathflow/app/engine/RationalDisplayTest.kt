package com.mathflow.app.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RationalDisplayTest {
    @Test fun formatsFiniteDecimalFormsExactly() {
        assertEquals("0,6", RationalDisplay.decimalFor("3/5", ','))
        assertEquals("0,5", RationalDisplay.decimalFor("1/2", ','))
        assertEquals("0,25", RationalDisplay.decimalFor("1/4", ','))
        assertNull(RationalDisplay.decimalFor("15/5", '.'))
    }

    @Test fun formatsRecurringDecimalsAsApproximate() {
        assertEquals("≈ 0,333333…", RationalDisplay.decimalFor("1/3", ','))
        assertEquals("≈ 0,666667…", RationalDisplay.decimalFor("2/3", ','))
    }

    @Test fun omitsIntegerAndPreservesExactCopy() {
        assertNull(RationalDisplay.decimalFor("3/1"))
        assertEquals("3/5\n0,6", RationalDisplay.copyText("3/5", "0,6"))
        assertEquals("3", RationalDisplay.copyText("3", null))
    }
}
