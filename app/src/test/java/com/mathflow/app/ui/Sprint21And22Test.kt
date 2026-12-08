package com.mathflow.app.ui

import androidx.compose.ui.graphics.Color
import com.mathflow.app.engine.AngleMode
import com.mathflow.app.engine.ComerPreprocessor
import com.mathflow.app.engine.GrayImage
import com.mathflow.app.engine.MathResult
import com.mathflow.app.engine.NumericExpressionEngine
import com.mathflow.app.engine.NumericRequest
import com.mathflow.app.engine.NumericValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.E
import kotlin.math.PI

class Sprint21And22Test {

    private fun evalNumeric(expr: String): Double {
        return when (val v = NumericExpressionEngine.evaluateValue(expr, AngleMode.RAD)) {
            is NumericValue.Exact -> v.value.numerator.toDouble() / v.value.denominator.toDouble()
            is NumericValue.Approximate -> v.value
        }
    }

    @Test
    fun eulerConstantEWorksInAllStandardExpressions() {
        assertEquals(E, evalNumeric("e"), 1e-9)
        assertEquals(E * E, evalNumeric("e^2"), 1e-9)
        assertEquals(1.0, evalNumeric("ln(e)"), 1e-9)
        assertEquals(2.0 * E + PI, evalNumeric("2e + π"), 1e-9)
        assertEquals(1.0, evalNumeric("e^0"), 1e-9)

        val res = NumericExpressionEngine.evaluate(NumericRequest("e", AngleMode.RAD))
        assertTrue("Expected numeric result for e, got $res", res is MathResult.ApproximateScalar)
    }

    @Test
    fun stepDiffHighlighterEmphasizesChangedSpanAndConsequence() {
        val accent = Color(0xFF1A73E8)
        val bg = Color(0x331A73E8)

        val diff = buildHighlightedStepFormula("2·3 + 4", "6 + 4", accent, bg)
        assertEquals("6 + 4", diff.text)
        assertEquals(1, diff.spanStyles.size)
        assertEquals("6", diff.text.substring(diff.spanStyles[0].start, diff.spanStyles[0].end))

        val arrow = buildHighlightedStepFormula("x - 2 = 0", "x - 2 = 0 ⇒ x = 2", accent, bg)
        assertEquals(1, arrow.spanStyles.size)
        assertEquals("x = 2", arrow.text.substring(arrow.spanStyles[0].start, arrow.spanStyles[0].end))

        val rhs = buildHighlightedStepFormula(null, "∂f/∂x = 2·x·y", accent, bg)
        assertEquals(1, rhs.spanStyles.size)
        assertEquals("2·x·y", rhs.text.substring(rhs.spanStyles[0].start, rhs.spanStyles[0].end))
    }

    @Test
    fun comerPreprocessorPreservesThinFractionStrokeOnDownscale() {
        val w = 640
        val h = 320
        val pixels = IntArray(w * h) { 245 }
        // Draw a thin 2-px horizontal fraction bar and vertical strokes above/below
        for (x in 160..480) {
            pixels[160 * w + x] = 20
            pixels[161 * w + x] = 20
        }
        for (y in 80..140) {
            pixels[y * w + 320] = 20
            pixels[y * w + 321] = 20
        }
        for (y in 180..240) {
            pixels[y * w + 300] = 20
            pixels[y * w + 301] = 20
            pixels[y * w + 340] = 20
            pixels[y * w + 341] = 20
        }
        val prepared = ComerPreprocessor.prepare(GrayImage(w, h, pixels))
        assertNotNull("Expected non-null ComerInput", prepared)
        val strongInkPixels = prepared!!.pixels.count { it >= 0.55f }
        assertTrue("Expected thin strokes to survive downscaling, got $strongInkPixels strong ink pixels", strongInkPixels >= 80)
    }
}
