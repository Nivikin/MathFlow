package com.mathflow.app.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MathFlowV3StudioTest {

    private fun evalDouble(expr: String): Double = when (val v = NumericExpressionEngine.evaluateValue(expr, AngleMode.RAD)) {
        is NumericValue.Exact -> v.value.numerator.toDouble() / v.value.denominator.toDouble()
        is NumericValue.Approximate -> v.value
    }

    @Test
    fun bitwiseFunctionsEvaluateExactly() {
        assertEquals(15.0, evalDouble("bitand(255; 15)"), 1e-9)
        assertEquals(15.0, evalDouble("bitor(10; 5)"), 1e-9)
        assertEquals(6.0, evalDouble("bitxor(12; 10)"), 1e-9)
        assertEquals(-1.0, evalDouble("bitnot(0)"), 1e-9)
        assertEquals(1024.0, evalDouble("shl(1; 10)"), 1e-9)
        assertEquals(128.0, evalDouble("shr(1024; 3)"), 1e-9)
    }

    @Test
    fun liveSheetEnginePropagatesVariableDependenciesAcrossRows() {
        val rows = LiveSheetEngine.evaluateSheet(
            lines = listOf(
                LiveSheetLineInput(1L, "a = 12"),
                LiveSheetLineInput(2L, "b = 5"),
                LiveSheetLineInput(3L, "c = hypot(a; b)"),
                LiveSheetLineInput(4L, "S = a * b / 2"),
                LiveSheetLineInput(5L, "c + S")
            ),
            decimalSeparator = '.'
        )
        assertEquals(5, rows.size)
        assertFalse(rows.any { it.isError })
        assertEquals(13.0, rows[2].numericValue!!, 1e-6)
        assertEquals(30.0, rows[3].numericValue!!, 1e-6)
        assertEquals(43.0, rows[4].numericValue!!, 1e-6)

        val exported = LiveSheetEngine.exportPlainText(rows)
        assertTrue(exported.contains("c = hypot(a; b)"))
        assertTrue(exported.contains("43"))
    }

    @Test
    fun planarGeometryEngineSolvesTrianglesAndMatricesAccurately() {
        val right = PlanarGeometryEngine.solveTriangleSSS(3.0, 4.0, 5.0)
        assertEquals(6.0, right.area, 1e-6)
        assertEquals(12.0, right.perimeter, 1e-6)
        assertEquals(1.0, right.inradius, 1e-6)
        assertEquals(2.5, right.circumradius, 1e-6)
        assertEquals(90.0, right.gammaDeg, 1e-6)
        assertTrue(right.steps.size >= 3)

        val sas = PlanarGeometryEngine.solveTriangleSAS(6.0, 8.0, 90.0)
        assertEquals(10.0, sas.c, 1e-6)
        assertEquals(24.0, sas.area, 1e-6)

        val asa = PlanarGeometryEngine.solveTriangleASA(10.0, 45.0, 45.0)
        assertEquals(90.0, asa.gammaDeg, 1e-6)
        assertEquals(25.0, asa.area, 1e-5)

        val mat = PlanarGeometryEngine.analyzeMatrix2x2(2.0, 0.0, 0.0, 3.0)
        assertEquals(6.0, mat.determinant, 1e-9)
        assertEquals(5.0, mat.trace, 1e-9)
        assertTrue(mat.eigenvaluesDisplay.contains("3"))
        assertTrue(mat.eigenvaluesDisplay.contains("2"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun planarGeometryRejectsImpossibleTriangle() {
        PlanarGeometryEngine.solveTriangleSSS(1.0, 2.0, 10.0)
    }

    @Test
    fun smartPasteNormalizerCleansHumanCopiedExpressions() {
        val pctRu = SmartPasteNormalizer.normalize("25% от 4800")
        assertEquals(1200.0, evalDouble(pctRu), 1e-6)

        val pctEn = SmartPasteNormalizer.normalize("15% of 200")
        assertEquals(30.0, evalDouble(pctEn), 1e-6)

        val unicode = SmartPasteNormalizer.normalize("½ + 3×4 − 2²")
        assertEquals(8.5, evalDouble(unicode), 1e-6)

        val money = SmartPasteNormalizer.normalize("1 000 000 ₽ + 500 =")
        assertEquals(1_000_500.0, evalDouble(money), 1e-6)
    }
}
