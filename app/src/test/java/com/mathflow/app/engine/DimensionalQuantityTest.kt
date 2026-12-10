package com.mathflow.app.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DimensionalQuantityTest {

    @Test
    fun ohmsLawAndElectricalPowerPropagateDerivedSiUnits() {
        val rows = LiveSheetEngine.evaluateSheet(
            listOf(
                LiveSheetLineInput(1L, "U = 220 V"),
                LiveSheetLineInput(2L, "R = 44 ohm"),
                LiveSheetLineInput(3L, "I1 = U / R"),
                LiveSheetLineInput(4L, "P = U * I1")
            ),
            AngleMode.DEG,
            precision = 4,
            decimalSeparator = ','
        )
        rows.forEach { assertFalse("Error on ${it.text}: ${it.displayResult}", it.isError) }
        assertEquals("220 В", rows[0].displayResult)
        assertEquals("44 Ом", rows[1].displayResult)
        assertEquals("5 А", rows[2].displayResult)
        assertEquals("1,1 кВт", rows[3].displayResult)
        assertEquals(1100.0, rows[3].numericValue!!, 1e-6)
    }

    @Test
    fun speedLengthAndCurrencyFormatCleanly() {
        val rows = LiveSheetEngine.evaluateSheet(
            listOf(
                LiveSheetLineInput(1L, "S = 120 km"),
                LiveSheetLineInput(2L, "t = 1.5 h"),
                LiveSheetLineInput(3L, "v = S / t"),
                LiveSheetLineInput(4L, "30 cm + 0.5 m"),
                LiveSheetLineInput(5L, "500 ₽ + 20%")
            ),
            AngleMode.DEG,
            precision = 4,
            decimalSeparator = ','
        )
        rows.forEach { assertFalse("Error on ${it.text}: ${it.displayResult}", it.isError) }
        assertEquals("80 км/ч", rows[2].displayResult)
        assertEquals("0,8 м", rows[3].displayResult)
        assertEquals("600 ₽", rows[4].displayResult)
    }

    @Test
    fun incompatibleUnitsProduceClearRussianError() {
        val rows = LiveSheetEngine.evaluateSheet(
            listOf(LiveSheetLineInput(1L, "10 m + 5 s"))
        )
        assertTrue(rows[0].isError)
        assertTrue(
            "Expected Russian mismatch error, got: ${rows[0].displayResult}",
            rows[0].displayResult.contains("Несовместимые единицы")
        )
    }

    @Test
    fun pureDimensionlessExpressionDefersToExactEngine() {
        assertEquals(DimensionalEvalResult.NotApplicable, DimensionalEngine.evaluate("a * b + 12", emptyMap()))
    }
}
