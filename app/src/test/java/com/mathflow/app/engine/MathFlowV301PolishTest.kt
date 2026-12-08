package com.mathflow.app.engine

import com.mathflow.app.ui.parseIntervalNumberLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sqrt

class MathFlowV301PolishTest {

    @Test
    fun latexParserStripsTrailingEqualsFromScannedHomework() {
        val res = LatexMathParser.parse("""\frac { 5 } { 1 2 } - \frac { 1 } { 1 2 } = =""")
        assertNull("Expected valid expression without error, got ${res.error}", res.error)
        assertNotNull(res.ast)
        val eval = NumericExpressionEngine.evaluate(NumericRequest(res.mathFlow, AngleMode.RAD))
        assertTrue("Expected ExactScalar 1/3, got $eval", eval is MathResult.ExactScalar && eval.value == "1/3")
    }

    @Test
    fun comerPreprocessorSuppressesMoireBackgroundAndPreservesFormula() {
        val w = 320
        val h = 140
        // Simulate monitor moiré stripes (215..238) + crisp dark formula strokes (30)
        val pixels = IntArray(w * h) { idx ->
            val x = idx % w
            val y = idx / w
            if ((x + y) % 2 == 0) 218 else 238
        }
        // Horizontal fraction bar + numerator/denominator strokes
        for (x in 90..230) {
            for (dy in 0..3) pixels[(70 + dy) * w + x] = 28
        }
        for (y in 28..60) {
            for (dx in 0..3) pixels[y * w + (158 + dx)] = 28
        }
        for (y in 80..112) {
            for (dx in 0..3) pixels[y * w + (142 + dx)] = 28
            for (dx in 0..3) pixels[y * w + (174 + dx)] = 28
        }

        val input = ComerPreprocessor.prepare(GrayImage(w, h, pixels))
        assertNotNull(input)
        input!!
        val inkPixels = input.pixels.count { it > 0.45f }
        val totalActive = input.contentWidth * input.contentHeight
        assertTrue("Ink pixels ($inkPixels) should survive moiré suppression", inkPixels >= 120)
        assertTrue(
            "Background moiré should be suppressed (ink ratio ${inkPixels.toDouble() / totalActive})",
            inkPixels.toDouble() / totalActive < 0.35
        )
    }

    @Test
    fun inequalityNumberLineHandlesIrrationalBoundsAndAllReals() {
        val allReals = parseIntervalNumberLine("x ∈ ℝ")
        assertEquals(1, allReals.size)
        assertNull(allReals[0].left)
        assertNull(allReals[0].right)

        val radicals = parseIntervalNumberLine("x ∈ [−√2; √2]")
        assertEquals(1, radicals.size)
        assertEquals(-sqrt(2.0), radicals[0].left!!, 1e-6)
        assertEquals(sqrt(2.0), radicals[0].right!!, 1e-6)
        assertEquals("−√2", radicals[0].leftLabel)
        assertEquals("√2", radicals[0].rightLabel)

        val trig = parseIntervalNumberLine("x ∈ (−π/2; π/2)")
        assertEquals(1, trig.size)
        assertEquals(-PI / 2.0, trig[0].left!!, 1e-6)
        assertEquals(PI / 2.0, trig[0].right!!, 1e-6)
    }
}
