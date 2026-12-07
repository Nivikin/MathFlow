package com.mathflow.app.input

import com.mathflow.app.ui.CalculatorViewModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class LiveNumberScrubTest {
    @Test fun adjustsIntegersAndDecimalsWithoutPrecisionDriftAcrossSeparators() {
        // Integers always stay integers (no accidental 70.3083 vertical-shift decimals)
        assertEquals("61", scrubNumericToken("60", 1, multiplier = 1, decimalSeparator = ','))
        assertEquals("57", scrubNumericToken("60", -3, multiplier = 1, decimalSeparator = ','))
        assertEquals("75", scrubNumericToken("60", 3, multiplier = 5, decimalSeparator = ','))
        assertEquals("160", scrubNumericToken("60", 10, multiplier = 10, decimalSeparator = '.'))

        // Decimals preserve fixed fractional digit count & chosen user separator
        assertEquals("12,6", scrubNumericToken("12,5", 1, multiplier = 1, decimalSeparator = ','))
        assertEquals("12.6", scrubNumericToken("12,5", 1, multiplier = 1, decimalSeparator = '.'))
        assertEquals("12,34", scrubNumericToken("12,35", -1, multiplier = 1, decimalSeparator = ','))
        assertEquals("12,85", scrubNumericToken("12,35", 5, multiplier = 10, decimalSeparator = ','))
        assertEquals("0.9", scrubNumericToken("1.0", -1, multiplier = 1, decimalSeparator = '.'))

        // Acceleration factor scales 1 -> 2 -> 5 -> 10 naturally with speed or sweep distance
        assertEquals(1, computeScrubAcceleration(absVelocityDpPerSec = 40f, absTotalDisplacementDp = 12f))
        assertEquals(2, computeScrubAcceleration(absVelocityDpPerSec = 260f, absTotalDisplacementDp = 30f))
        assertEquals(5, computeScrubAcceleration(absVelocityDpPerSec = 520f, absTotalDisplacementDp = 90f))
        assertEquals(10, computeScrubAcceleration(absVelocityDpPerSec = 950f, absTotalDisplacementDp = 150f))
    }

    @Test fun replacesNumberSpanAcrossZeroAndBatchesUndoIntoSingleStep() {
        val vm = CalculatorViewModel()
        vm.mutate { it.insertText("2*5") }
        assertEquals("2*5", vm.serializedExpression)

        vm.beginNumberScrub()
        val s1 = vm.updateNumberScrub(emptyList(), spanStart = 2, spanEndExclusive = 3, newRaw = "6")
        assertNotNull(s1)
        assertEquals("2*6", vm.serializedExpression)

        val s2 = vm.updateNumberScrub(emptyList(), spanStart = s1.first, spanEndExclusive = s1.second, newRaw = "−3")
        assertNotNull(s2)
        assertEquals("2*−3", vm.serializedExpression)

        val s3 = vm.updateNumberScrub(emptyList(), spanStart = s2.first, spanEndExclusive = s2.second, newRaw = "10")
        assertNotNull(s3)
        assertEquals("2*10", vm.serializedExpression)

        vm.endNumberScrub(commitUndo = true)
        assertTrue(vm.canUndo)
        // Single Undo restores back to "2*5", skipping all intermediate drag steps
        vm.undo()
        assertEquals("2*5", vm.serializedExpression)
    }
}
