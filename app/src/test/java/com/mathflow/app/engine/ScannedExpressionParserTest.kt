package com.mathflow.app.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ScannedExpressionParserTest {

    @Test
    fun normalizesCyrillicHomoglyphsAndTextbookNumbering() {
        val parsed = ScannedExpressionParser.parseAndValidate("1) х² − 5х + 6 = 0.")
        assertTrue(parsed.isValid, "Expected valid equation, got error: ${parsed.errorMessage}")
        assertEquals(ScannedMathKind.EQUATION, parsed.kind)
        assertEquals("x^2 - 5x + 6 = 0", parsed.cleanedExpression)
        assertTrue(parsed.isGraphable)
    }

    @Test
    fun fixesOcrDigitConfusionsAndOperators() {
        val normalized = ScannedExpressionParser.normalizeOcrText("2O × 3,5 + l5 ÷ 3 = ?")
        assertEquals("20 * 3.5 + 15 / 3", normalized)
        val parsed = ScannedExpressionParser.parseAndValidate("2O × 3,5 + l5 ÷ 3 = ?")
        assertTrue(parsed.isValid)
        assertEquals(ScannedMathKind.EXPRESSION, parsed.kind)
    }

    @Test
    fun normalizesTrigAndLogFunctionsWithSpacesAndPowers() {
        val parsed = ScannedExpressionParser.parseAndValidate("Sin^2(x) + cos x")
        assertTrue(parsed.isValid, "got: ${parsed.cleanedExpression}, err=${parsed.errorMessage}")
        assertEquals("sin(x)^2 + cos(x)", parsed.cleanedExpression)
        assertTrue(parsed.isGraphable)
    }

    @Test
    fun normalizesRussianTrigAliases() {
        val parsed = ScannedExpressionParser.parseAndValidate("Решите: tg x + ctg(x) = 2")
        assertTrue(parsed.isValid)
        assertEquals(ScannedMathKind.EQUATION, parsed.kind)
        assertTrue("tan(x)" in parsed.cleanedExpression && "cot(x)" in parsed.cleanedExpression)
    }

    @Test
    fun recognizesMultiLineLinearSystem() {
        val parsed = ScannedExpressionParser.parseAndValidate("{ 2х + у = 7\nх − у = 2")
        assertTrue(parsed.isValid)
        assertEquals(ScannedMathKind.LINEAR_SYSTEM, parsed.kind)
        assertEquals(2, parsed.cleanedExpression.split('\n').size)
    }

    @Test
    fun rejectsPlainNonMathProse() {
        val parsed = ScannedExpressionParser.parseAndValidate("Привет мир сегодня отличная погода")
        assertFalse(parsed.isValid)
        assertEquals(ScannedMathKind.INVALID, parsed.kind)
    }

    @Test
    fun rejectsBrokenSpaceSeparatedNumbersInsteadOfImplicitMultiply() {
        val broken = ScannedExpressionParser.parseAndValidate("5 12 12")
        assertFalse(broken.isValid, "Space-separated bare numbers '5 12 12' must never silently turn into 5*12*12=720")
        assertEquals(ScannedMathKind.INVALID, broken.kind)
    }

    @Test
    fun normalizesUnicodeSubscriptLogarithmExpression() {
        val parsed = ScannedExpressionParser.parseAndValidate("log₅ 15 · (2 − log₁₅ 45) =")
        assertTrue(parsed.isValid, "Expected valid log expression, got ${parsed.cleanedExpression} (${parsed.errorMessage})")
        assertEquals("log(5; 15) * (2 - log(15; 45))", parsed.cleanedExpression)
    }

    @Test
    fun endToEndBoxesPipelineProducesValidFractionEquation() {
        val boxes = listOf(
            OcrTokenBox("x", left = 20f, top = 10f, right = 36f, bottom = 36f),
            OcrTokenBox("+", left = 42f, top = 14f, right = 54f, bottom = 32f),
            OcrTokenBox("2", left = 60f, top = 10f, right = 76f, bottom = 36f),
            OcrTokenBox("—", left = 14f, top = 42f, right = 82f, bottom = 48f),
            OcrTokenBox("3", left = 40f, top = 56f, right = 56f, bottom = 82f)
        )
        val parsed = ScannedExpressionParser.parseAndValidateBoxes(boxes)
        assertTrue(parsed.isValid)
        assertEquals("(x + 2)/3", parsed.cleanedExpression)
        assertTrue(parsed.isGraphable)
    }

    @Test
    fun noOcrEngineReturnsNullGracefully() {
        val img = GrayImage(4, 4, IntArray(16) { 255 })
        val result = kotlinx.coroutines.runBlocking { NoOcrEngine.recognize(img) }
        assertNull(result)
    }
}
