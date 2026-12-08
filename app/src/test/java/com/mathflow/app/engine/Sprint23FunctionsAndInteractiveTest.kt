package com.mathflow.app.engine

import com.mathflow.app.ui.CalculatorViewModel
import com.mathflow.app.ui.parseIntervalNumberLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI

class Sprint23FunctionsAndInteractiveTest {

    private fun evalDouble(expr: String): Double = when (val v = NumericExpressionEngine.evaluateValue(expr, AngleMode.RAD)) {
        is NumericValue.Exact -> v.value.numerator.toDouble() / v.value.denominator.toDouble()
        is NumericValue.Approximate -> v.value
    }

    @Test
    fun combinatoricsAndNumberTheoryFunctionsEvaluateAccurately() {
        assertEquals(120.0, evalDouble("nCr(10; 3)"), 1e-9)
        assertEquals(336.0, evalDouble("nPr(8; 3)"), 1e-9)
        assertEquals(6.0, evalDouble("gcd(48; 18)"), 1e-9)
        assertEquals(6.0, evalDouble("gcd(48; 18; 30)"), 1e-9)
        assertEquals(36.0, evalDouble("lcm(12; 18)"), 1e-9)
        assertEquals(60.0, evalDouble("lcm(4; 6; 15)"), 1e-9)
        assertEquals(2.0, evalDouble("mod(17; 5)"), 1e-9)
        assertEquals(2.0, evalDouble("mod(-3; 5)"), 1e-9)
        assertEquals(1.5, evalDouble("mod(5.5; 2)"), 1e-9)
        assertEquals(720.0, evalDouble("fact(6)"), 1e-9)
    }

    @Test
    fun engineeringAndUtilityFunctionsWorkInCalculatorAndGraphs() {
        assertEquals(10.0, evalDouble("log2(1024)"), 1e-9)
        assertEquals(-1.0, evalDouble("sign(-7)"), 1e-9)
        assertEquals(0.0, evalDouble("sign(0)"), 1e-9)
        assertEquals(1.0, evalDouble("sgn(42)"), 1e-9)
        assertEquals(5.0, evalDouble("hypot(3; 4)"), 1e-9)
        assertEquals(90.0, evalDouble("deg(π/2)"), 1e-9)
        assertEquals(PI, evalDouble("rad(180)"), 1e-9)
        assertEquals(10.0, evalDouble("clamp(15; 0; 10)"), 1e-9)
        assertEquals(0.0, evalDouble("clamp(-3; 0; 10)"), 1e-9)
        assertEquals(12.5, evalDouble("lerp(10; 20; 0.25)"), 1e-9)

        // Verify graph fast evaluator supports new utility functions too
        val clampSpec = GraphEngine.compile("clamp(x; -2; 2)")
        assertNotNull(clampSpec)
        assertEquals(2.0, GraphEngine.evalSpecY(clampSpec!!, 5.0, AngleMode.RAD), 1e-9)
        assertEquals(-2.0, GraphEngine.evalSpecY(clampSpec, -9.0, AngleMode.RAD), 1e-9)

        val log2Spec = GraphEngine.compile("log2(x)")
        assertNotNull(log2Spec)
        assertEquals(3.0, GraphEngine.evalSpecY(log2Spec!!, 8.0, AngleMode.RAD), 1e-9)
    }

    @Test
    fun numberTheoryHelperFormatsFactorsAndBases() {
        assertEquals("2³·3²·5", NumberTheoryHelper.primeFactorizationDisplay(360L))
        assertNull(NumberTheoryHelper.primeFactorizationDisplay(17L))
        assertTrue(NumberTheoryHelper.isPrime(17L))
        assertFalse(NumberTheoryHelper.isPrime(360L))
        assertEquals("0xFF", NumberTheoryHelper.formatBase(255L, 16))
        assertEquals("0b1010", NumberTheoryHelper.formatBase(10L, 2))
    }

    @Test
    fun smartIntegerChipsExposePrimeFactorsHexAndBin() {
        val res = NumericExpressionEngine.evaluate(NumericRequest("360", AngleMode.RAD))
        val chips = CalculatorViewModel.buildAlternativeChips(
            result = res,
            rawPrimary = "360",
            rawSecondary = "",
            serializedExpression = "180*2",
            precision = 8,
            decimalSeparator = ',',
            activePrimaryDisplay = "360"
        )
        assertTrue("Expected prime factorization chip in $chips", chips.any { it.label == "Множ.: 2³·3²·5" })
        assertTrue("Expected HEX chip in $chips", chips.any { it.label == "HEX 0x168" })
        assertTrue("Expected BIN chip in $chips", chips.any { it.label == "BIN 0b101101000" })
    }

    @Test
    fun comerFromStrokesRasterizesCleanCrohmeInput() {
        val strokes = listOf(
            listOf(40f to 60f, 180f to 60f),          // horizontal bar
            listOf(110f to 20f, 110f to 50f),         // numerator "1"
            listOf(100f to 75f, 120f to 75f, 100f to 105f, 120f to 105f) // denominator "2"
        )
        val input = ComerPreprocessor.fromStrokes(strokes)
        assertNotNull(input)
        input!!
        assertEquals(ComerPreprocessor.MODEL_HEIGHT, input.height)
        assertEquals(0, input.width % ComerPreprocessor.WIDTH_ALIGN)
        assertTrue("Expected crisp white ink pixels", input.pixels.count { it > 0.7f } >= 60)
        assertFalse("Inside content mask should be false", input.mask[0])
        assertTrue("Bottom padded region mask should be true", input.mask[(input.height - 1) * input.width])
    }

    @Test
    fun inequalityIntervalParserParsesOpenClosedAndUnionIntervals() {
        val union = parseIntervalNumberLine("x ∈ (−∞; 2) ∪ (3; +∞)")
        assertEquals(2, union.size)
        assertNull(union[0].left)
        assertEquals(2.0, union[0].right!!, 1e-9)
        assertFalse(union[0].rightClosed)
        assertEquals(3.0, union[1].left!!, 1e-9)
        assertNull(union[1].right)

        val closed = parseIntervalNumberLine("x ∈ [−1; 4]")
        assertEquals(1, closed.size)
        assertEquals(-1.0, closed[0].left!!, 1e-9)
        assertEquals(4.0, closed[0].right!!, 1e-9)
        assertTrue(closed[0].leftClosed)
        assertTrue(closed[0].rightClosed)
    }
}
