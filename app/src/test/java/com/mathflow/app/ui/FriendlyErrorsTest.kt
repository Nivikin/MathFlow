package com.mathflow.app.ui

import com.mathflow.app.engine.AngleMode
import com.mathflow.app.engine.ExpressionStatus
import com.mathflow.app.engine.ExpressionValidator
import com.mathflow.app.engine.LocalMathEngine
import com.mathflow.app.engine.MathResult
import com.mathflow.app.engine.NumericRequest
import com.mathflow.app.engine.ValidationMode
import com.mathflow.app.input.MathFieldDocument
import com.mathflow.app.input.MathFieldSerializer
import com.mathflow.app.input.MathNumber
import com.mathflow.app.input.MathOperator
import com.mathflow.app.input.MathSequence
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class FriendlyErrorsTest {
    @Test fun emitsHumanFriendlyErrorMessagesForDivisionTrigAndLogs() {
        val div0 = LocalMathEngine.evaluateImmediate(NumericRequest("1/0", AngleMode.DEG)) as MathResult.Failure
        assertEquals("На ноль делить нельзя", div0.message)

        val tan90 = LocalMathEngine.evaluateImmediate(NumericRequest("tan(90)", AngleMode.DEG)) as MathResult.Failure
        assertEquals("Не определено: tan 90° не существует (cos 90° = 0)", tan90.message)

        val lnNeg = LocalMathEngine.evaluateImmediate(NumericRequest("ln(-2)", AngleMode.DEG)) as MathResult.Failure
        assertEquals("Логарифм определён только для чисел больше 0", lnNeg.message)

        val sqrtNeg = LocalMathEngine.evaluateImmediate(NumericRequest("sqrt(-9)", AngleMode.DEG)) as MathResult.Failure
        assertEquals("Нет вещественного корня", sqrtNeg.message)
    }

    @Test fun offersOneTapComplexChipForNegativeRealRootAndComputes3i() {
        val preview = CalculatorViewModel.validateAndEvaluate(
            expression = "sqrt(-9)",
            angleMode = "DEG",
            mode = CalculatorKeyboardMode.BASIC,
            validationMode = ValidationMode.NUMERIC
        )
        assertEquals(ExpressionStatus.DOMAIN_ERROR, preview.validation.status)
        assertEquals("Нет вещественного корня", preview.validation.message)

        val errChips = CalculatorViewModel.buildErrorAlternativeChips(
            serializedExpression = "sqrt(-9)",
            validation = preview.validation,
            angleMode = "DEG",
            precision = 8,
            decimalSeparator = ','
        )
        assertTrue(errChips.any { it.evaluateComplexRealRoot && it.label.contains("3i") })

        val vm = CalculatorViewModel()
        vm.mutate { it.insertRootAtCursor().insertText("−9") }
        vm.applyComplexRealRoot()
        assertEquals("3i", vm.confirmedResult)
    }

    @Test fun autoClosesMissingTrailingParenthesesOnEquals() = runBlocking {
        assertEquals("sin(30)", ExpressionValidator.autoCloseParentheses("sin(30"))
        assertEquals("2*(3+4)", ExpressionValidator.autoCloseParentheses("2*(3+4"))

        val unbalancedDoc = MathFieldDocument(
            root = MathSequence(
                listOf(
                    MathNumber("2"),
                    MathOperator("*"),
                    MathOperator("("),
                    MathNumber("3"),
                    MathOperator("+"),
                    MathNumber("4")
                )
            )
        )
        val closed = unbalancedDoc.closeUnclosedParentheses()
        assertEquals("2*(3+4)", MathFieldSerializer.serialize(closed))

        val vm = CalculatorViewModel()
        vm.mutate { unbalancedDoc }
        vm.performCalculate { }
        assertEquals("14", vm.confirmedResult)
    }
}
