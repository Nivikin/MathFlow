package com.mathflow.app.engine

import com.mathflow.app.ui.buildNetUnfoldSnapshot
import com.mathflow.app.ui.supportsNetUnfold
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class NumericStepGeneratorTest {

    @Test
    fun generatesPedagogicalStepsForSameDenominatorFractionSubtraction() {
        val res = NumericExpressionEngine.evaluate(NumericRequest("5/12 - 1/12"))
        val exact = assertIs<MathResult.ExactScalar>(res)
        assertEquals("1/3", exact.value)
        assertTrue(exact.steps.size >= 3, "Expected >=3 steps for 5/12 - 1/12, got ${exact.steps}")
        assertTrue(exact.steps.any { "12" in it.formula })
        assertTrue(exact.steps.any { "НОД" in it.title || "1/3" in it.formula })
    }

    @Test
    fun generatesCommonDenominatorStepsForDifferentDenominators() {
        val res = NumericExpressionEngine.evaluate(NumericRequest("3/5 + 5/8"))
        val exact = assertIs<MathResult.ExactScalar>(res)
        assertEquals("49/40", exact.value)
        assertTrue(exact.steps.size >= 3, "Expected >=3 steps for 3/5 + 5/8, got ${exact.steps}")
        assertTrue(exact.steps.any { "40" in it.formula && ("24" in it.formula || "3 * 8" in it.formula) })
        assertTrue(exact.steps.any { it.explanation?.contains("НОК") == true })
    }

    @Test
    fun generatesReciprocalMultiplicationStepsForFractionDivision() {
        val res = NumericExpressionEngine.evaluate(NumericRequest("(3/5) / (9/10)"))
        val exact = assertIs<MathResult.ExactScalar>(res)
        assertEquals("2/3", exact.value)
        assertTrue(exact.steps.size >= 2)
        assertTrue(exact.steps.any { "10/9" in it.formula })
    }

    @Test
    fun generatesOrderOfOperationsAndLogarithmSteps() {
        val logRes = NumericExpressionEngine.evaluate(NumericRequest("log(5; 15) * (2 - log(15; 45))"))
        val approx = assertIs<MathResult.ApproximateScalar>(logRes)
        assertEquals(1.0, approx.value, 1e-9)
        assertTrue(approx.steps.size >= 2, "Expected logarithm walkthrough steps, got ${approx.steps}")

        val arith = NumericExpressionEngine.evaluate(NumericRequest("2 + 3 * 4^2"))
        val arithExact = assertIs<MathResult.ExactScalar>(arith)
        assertEquals("50", arithExact.value)
        assertTrue(arithExact.steps.size >= 3, "Expected power -> multiply -> add steps, got ${arithExact.steps}")
        assertEquals("2 + 3 * 16", arithExact.steps[0].formula)
        assertEquals("2 + 48", arithExact.steps[1].formula)
    }

    @Test
    fun frustumSupports3DNetUnfoldingCleanlyIntoFlatPlane() {
        assertTrue(supportsNetUnfold(GeometryShape.FRUSTUM))
        val dims = GeometryModelDimensions(
            shape = GeometryShape.FRUSTUM,
            radius = 5.0,
            secondaryRadius = 3.0,
            height = 7.0,
            labelRadius = "R = 5",
            labelSecondaryRadius = "r = 3",
            labelHeight = "h = 7",
            labelSlant = "l = 7.28"
        )
        val closed = buildNetUnfoldSnapshot(dims, unfold = 0f)
        assertTrue(closed.yMax - closed.yMin > 0.4f, "Closed frustum must have positive 3D height")

        val flat = buildNetUnfoldSnapshot(dims, unfold = 1f)
        assertEquals(26, flat.faceCount) // 2 circular bases + 24 annular sector quads
        assertTrue(abs(flat.yMax - flat.yMin) < 1e-4f, "Unfolded frustum net must lie completely flat in 2D plane")
        assertTrue(flat.topLidHingeGap < 1e-3f, "Top base circle must remain tangent to inner frustum arc without gap")
    }
}
