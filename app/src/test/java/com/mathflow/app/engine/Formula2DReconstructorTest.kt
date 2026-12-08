package com.mathflow.app.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class Formula2DReconstructorTest {

    @Test
    fun reconstructsSimpleSuperscriptExponent() {
        val boxes = listOf(
            OcrTokenBox("x", left = 10f, top = 40f, right = 34f, bottom = 80f),
            OcrTokenBox("2", left = 36f, top = 26f, right = 50f, bottom = 52f),
            OcrTokenBox("-", left = 60f, top = 56f, right = 76f, bottom = 64f),
            OcrTokenBox("4", left = 84f, top = 40f, right = 106f, bottom = 80f)
        )
        val result = Formula2DReconstructor.reconstruct(boxes)
        assertEquals("x^2 - 4", result)
    }

    @Test
    fun reconstructsMultiTokenSuperscriptGroupedInParentheses() {
        val boxes = listOf(
            OcrTokenBox("e", left = 10f, top = 40f, right = 34f, bottom = 82f),
            OcrTokenBox("2x", left = 36f, top = 24f, right = 58f, bottom = 50f),
            OcrTokenBox("+", left = 60f, top = 28f, right = 72f, bottom = 46f),
            OcrTokenBox("1", left = 74f, top = 24f, right = 84f, bottom = 50f)
        )
        val result = Formula2DReconstructor.reconstruct(boxes)
        assertEquals("e^(2x+1)", result)
    }

    @Test
    fun reconstructsVerticalFractionWithExplicitBar() {
        val boxes = listOf(
            OcrTokenBox("x", left = 24f, top = 10f, right = 44f, bottom = 38f),
            OcrTokenBox("+", left = 50f, top = 14f, right = 66f, bottom = 34f),
            OcrTokenBox("1", left = 72f, top = 10f, right = 88f, bottom = 38f),
            OcrTokenBox("—", left = 18f, top = 44f, right = 96f, bottom = 50f),
            OcrTokenBox("x", left = 24f, top = 58f, right = 44f, bottom = 86f),
            OcrTokenBox("-", left = 50f, top = 66f, right = 66f, bottom = 74f),
            OcrTokenBox("2", left = 72f, top = 58f, right = 88f, bottom = 86f)
        )
        val result = Formula2DReconstructor.reconstruct(boxes)
        assertEquals("(x + 1)/(x - 2)", result)
    }

    @Test
    fun reconstructsStackedFractionWithoutDetectedBar() {
        val boxes = listOf(
            OcrTokenBox("x+1", left = 30f, top = 10f, right = 110f, bottom = 40f),
            OcrTokenBox("2x-3", left = 26f, top = 56f, right = 116f, bottom = 86f)
        )
        val result = Formula2DReconstructor.reconstruct(boxes)
        assertEquals("(x+1)/(2x-3)", result)
    }

    @Test
    fun reconstructsLinearSystemOnSeparateLines() {
        val boxes = listOf(
            OcrTokenBox("x", left = 20f, top = 10f, right = 36f, bottom = 40f),
            OcrTokenBox("+", left = 42f, top = 14f, right = 56f, bottom = 36f),
            OcrTokenBox("y", left = 62f, top = 10f, right = 78f, bottom = 40f),
            OcrTokenBox("=", left = 84f, top = 18f, right = 98f, bottom = 32f),
            OcrTokenBox("5", left = 106f, top = 10f, right = 122f, bottom = 40f),
            OcrTokenBox("x", left = 20f, top = 62f, right = 36f, bottom = 92f),
            OcrTokenBox("-", left = 42f, top = 74f, right = 56f, bottom = 80f),
            OcrTokenBox("y", left = 62f, top = 62f, right = 78f, bottom = 92f),
            OcrTokenBox("=", left = 84f, top = 70f, right = 98f, bottom = 84f),
            OcrTokenBox("1", left = 106f, top = 62f, right = 122f, bottom = 92f)
        )
        val result = Formula2DReconstructor.reconstruct(boxes)
        val lines = result.split('\n')
        assertEquals(2, lines.size)
        assertTrue('=' in lines[0] && '=' in lines[1])
    }

    @Test
    fun reconstructsSquareRootWrappingRadicand() {
        val boxes = listOf(
            OcrTokenBox("√", left = 10f, top = 20f, right = 32f, bottom = 60f),
            OcrTokenBox("x", left = 36f, top = 26f, right = 54f, bottom = 58f),
            OcrTokenBox("+", left = 58f, top = 30f, right = 70f, bottom = 54f),
            OcrTokenBox("1", left = 74f, top = 26f, right = 88f, bottom = 58f)
        )
        val result = Formula2DReconstructor.reconstruct(boxes)
        assertEquals("√(x + 1)", result)
    }

    @Test
    fun reconstructsLogarithmsWithSubscriptBases() {
        // log₅ 15 · (2 - log₁₅ 45) (как на скриншоте 2 пользователя!)
        val boxes = listOf(
            OcrTokenBox("log", left = 10f, top = 20f, right = 54f, bottom = 60f),
            OcrTokenBox("5", left = 56f, top = 42f, right = 72f, bottom = 70f),
            OcrTokenBox("15", left = 78f, top = 22f, right = 110f, bottom = 58f),
            OcrTokenBox("·", left = 120f, top = 36f, right = 130f, bottom = 46f),
            OcrTokenBox("(2", left = 140f, top = 20f, right = 168f, bottom = 60f),
            OcrTokenBox("-", left = 176f, top = 36f, right = 192f, bottom = 44f),
            OcrTokenBox("loq", left = 200f, top = 20f, right = 244f, bottom = 60f),
            OcrTokenBox("15", left = 246f, top = 42f, right = 274f, bottom = 70f),
            OcrTokenBox("45)", left = 280f, top = 20f, right = 324f, bottom = 60f)
        )
        val reconstructed = Formula2DReconstructor.reconstruct(boxes)
        val parsed = ScannedExpressionParser.parseAndValidate(reconstructed)
        assertTrue(parsed.isValid, "Expected valid log expression, got: ${parsed.cleanedExpression} (${parsed.errorMessage})")
        val evaluated = NumericExpressionEngine.evaluate(NumericRequest(parsed.cleanedExpression))
        val approx = kotlin.test.assertIs<MathResult.ApproximateScalar>(evaluated)
        assertEquals(1.0, approx.value, 1e-9)
    }
}
