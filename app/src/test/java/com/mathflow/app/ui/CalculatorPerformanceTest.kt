package com.mathflow.app.ui

import com.mathflow.app.data.AppSettings
import com.mathflow.app.data.CalculationRecord
import com.mathflow.app.input.MathFieldDocumentCodec
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame

class CalculatorPerformanceTest {
    @Test
    fun confirmationReusesPreviewWithLatestCursorAndSavesOnce() = runBlocking {
        val vm = CalculatorViewModel()
        vm.mutate { it.insertText("12+34") }
        val saved = mutableListOf<CalculationRecord>()
        val observer = launch { vm.observeAndAutoSave { saved += it } }
        try {
            withTimeout(5_000) {
                while (vm.evaluated.record == null) kotlinx.coroutines.delay(10)
            }
            val result = assertNotNull(vm.evaluated.result)
            vm.moveLeft()
            vm.performCalculate { saved += it }
            assertSame(result, vm.evaluated.result)
            assertEquals("46", saved.single().result)
            assertEquals(vm.document, MathFieldDocumentCodec.decode(assertNotNull(saved.single().encodedDocument)))
        } finally {
            observer.cancelAndJoin()
        }
    }

    @Test
    fun changedInputCannotReusePreviousAnswerOrChips() = runBlocking {
        val vm = CalculatorViewModel()
        vm.mutate { it.insertText("2+3") }
        vm.performCalculate {}
        vm.mutate { it.insertText("0") }
        assertNull(vm.evaluated.result)
        assertEquals(emptyList(), vm.alternativeChips)
        vm.performCalculate {}
        assertEquals("32", vm.confirmedResult)
    }

    @Test
    fun changedPrecisionRecomputesUsingOriginalAns() = runBlocking {
        val vm = CalculatorViewModel()
        val settings = AppSettings(numberFormatMode = "FIX", precision = 2, repeatEqualsEnabled = false)
        vm.updateEnvironment(settings, "1/3")
        vm.mutate { it.insertText("Ans").insertText("+1") }
        vm.performCalculate {}
        assertEquals("4/3", vm.effectiveLastAnswer)
        vm.updateEnvironment(settings.copy(precision = 6), "4/3")
        vm.performCalculate {}
        assertEquals("4/3", vm.effectiveLastAnswer)
        kotlin.test.assertTrue(vm.confirmedResult.contains("333333"))
    }

    @Test
    fun snapshotBeforeDebounceRoundTripsTheLatestEditorState() {
        val vm = CalculatorViewModel()
        vm.mutate { it.insertText("10^43").moveRight().insertText("+1") }
        vm.moveLeft()
        val snapshot = vm.snapshotDocument()
        assertSame(snapshot, vm.snapshotDocument())
        val restored = CalculatorViewModel(snapshot)
        assertEquals(vm.document, restored.document)
        assertEquals(vm.serializedExpression, restored.serializedExpression)
    }
}
