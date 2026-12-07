package com.mathflow.app.engine

import com.mathflow.app.ui.CalculatorKeyboardMode
import com.mathflow.app.ui.CalculatorViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AdversarialAndLocaleTest {

    @Test
    fun adversarialExpressionsCompleteUnder600MsWithoutOomOrHanging() = runBlocking {
        val cases = listOf(
            "9^9^9",
            "200!",
            "2000!",
            "2^50000",
            "defint(1/sqrt(x);x;0;1)"
        )
        for (expr in cases) {
            val startNs = System.nanoTime()
            val preview = AsyncCalculationExecutor.run(timeoutMs = 550L, dispatcher = Dispatchers.Default) {
                CalculatorViewModel.validateAndEvaluate(
                    expression = expr,
                    angleMode = "RAD",
                    precision = 8,
                    decimalSeparator = ',',
                    mode = CalculatorKeyboardMode.BASIC,
                    validationMode = ValidationMode.NUMERIC
                )
            }
            val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
            assertTrue(elapsedMs < 600L, "Expression '$expr' took ${elapsedMs}ms (>= 600ms)")
            assertTrue(
                preview.result != null || !preview.validation.canEvaluate,
                "Expression '$expr' neither returned result nor structured failure"
            )
        }

        // Specific mathematical sanity on key evil cases
        val intRes = LocalMathEngine.evaluateImmediate(NumericRequest("defint(1/sqrt(x);x;0;1)"))
        assertTrue(intRes is MathResult.ExactScalar && intRes.value == "2", "Expected 2, got $intRes")

        val fact200 = LocalMathEngine.evaluateImmediate(NumericRequest("200!"))
        assertTrue(fact200 is MathResult.ExactScalar && fact200.value.startsWith("788657867364"), "Expected 200!, got $fact200")
    }

    @Test
    fun cooperativeCalculationBudgetInterruptsCpuBoundLoopCleanly() = runBlocking {
        val loopRunning = AtomicBoolean(true)
        val ticksAtReturn = AtomicInteger(0)

        val preview = AsyncCalculationExecutor.run(timeoutMs = 60L, dispatcher = Dispatchers.Default) {
            val budget = CalculationBudgetScope.current()
            var count = 0
            try {
                while (true) {
                    budget.check()
                    count++
                }
            } finally {
                ticksAtReturn.set(count)
                loopRunning.set(false)
            }
            @Suppress("UNREACHABLE_CODE")
            EvaluatedPreview(ExpressionValidation(ExpressionStatus.EMPTY), null, "", "", null)
        }

        assertEquals(ExpressionStatus.UNSUPPORTED, preview.validation.status)
        assertEquals("Слишком сложное выражение", preview.validation.message)
        assertFalse(loopRunning.get(), "Worker thread must exit cooperatively upon budget cancellation")
        assertTrue(ticksAtReturn.get() > 0)
    }

    @Test
    fun formattingAndParsingAlwaysProduceAsciiDigitsAcrossLocales() {
        val locales = listOf(
            Locale.forLanguageTag("ar"),
            Locale.forLanguageTag("fa"),
            Locale.GERMANY,
            Locale.forLanguageTag("tr-TR")
        )
        val previous = Locale.getDefault()
        try {
            for (loc in locales) {
                Locale.setDefault(loc)

                val divPreview = CalculatorViewModel.validateAndEvaluate(
                    expression = "6565÷57",
                    angleMode = "DEG",
                    precision = 8,
                    decimalSeparator = ',',
                    mode = CalculatorKeyboardMode.BASIC,
                    validationMode = ValidationMode.NUMERIC
                )
                assertEquals("6565/57", divPreview.primary, "Failed in locale $loc")
                assertEquals("≈ 115,1754386", divPreview.secondary, "Failed in locale $loc")
                assertOnlyAsciiDigits(divPreview.secondary)

                val period = RationalDisplay.decimalFor("1/3", ',', 8)
                assertEquals("0,(3)", period, "Failed in locale $loc")

                val unitVal = UnitConverter.formatValue(1e15, precision = 4, decimalSeparator = ',')
                assertOnlyAsciiDigits(unitVal)

                val approxVal = NumericExpressionEngine.formatApproximation(123.4567, 4)
                assertEquals("123.4567", approxVal)
                assertOnlyAsciiDigits(approxVal)
            }
        } finally {
            Locale.setDefault(previous)
        }
    }

    private fun assertOnlyAsciiDigits(text: String) {
        val nonAsciiDigit = text.firstOrNull { ch ->
            ch.isDigit() && ch !in '0'..'9'
        }
        assertTrue(nonAsciiDigit == null, "Expected ASCII digits only, found '$nonAsciiDigit' in '$text'")
    }
}
