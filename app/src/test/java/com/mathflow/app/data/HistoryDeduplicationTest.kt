package com.mathflow.app.data

import com.mathflow.app.ui.CalculatorViewModel
import com.mathflow.app.engine.NumericExpressionEngine
import com.mathflow.app.engine.NumericValue
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals

class HistoryDeduplicationTest {

    @Test
    fun repeatedEqualsOnSameExpressionUpdatesTimestampWithoutDuplicateRow() = runBlocking {
        val dao = InMemoryHistoryDao()
        val repository = CalculationRepository(dao)

        val vm = CalculatorViewModel()
        vm.updateEnvironment(AppSettings(repeatEqualsEnabled = false), null)
        vm.mutate { it.insertText("94630×7−4×−4−0") }

        vm.performCalculate { record ->
            runBlocking {
                repository.save(
                    record.expression,
                    record.result,
                    record.angleMode,
                    record.decimalResult,
                    record.calculationType,
                    record.encodedDocument
                )
            }
        }
        val firstTimestamp = dao.items.single().createdAt
        delay(15L)

        // Pressing '=' a second time on exact same expression updates timestamp without creating row #2
        vm.performCalculate { record ->
            runBlocking {
                repository.save(
                    record.expression,
                    record.result,
                    record.angleMode,
                    record.decimalResult,
                    record.calculationType,
                    record.encodedDocument
                )
            }
        }
        assertEquals(1, dao.items.size)
        assertEquals(true, dao.items.single().createdAt >= firstTimestamp)

        // Also verifies normalized spacing/operator variants deduplicate against latest row
        repository.save(
            "94630 * 7 - 4 * -4 - 0",
            dao.items.single().result,
            "DEG",
            calculationType = dao.items.single().calculationType
        )
        assertEquals(1, dao.items.size)
    }

    @Test
    fun repeatEqualsChainsLastBinaryOperation() = runBlocking {
        val vm = CalculatorViewModel()
        vm.updateEnvironment(AppSettings(repeatEqualsEnabled = true), null)
        vm.mutate { it.insertText("2+3") }
        vm.performCalculate {}
        assertEquals("5", vm.confirmedResult)

        vm.performCalculate {}
        assertEquals("8", vm.confirmedResult)

        vm.performCalculate {}
        assertEquals("11", vm.confirmedResult)
    }

    @Test
    fun repeatEqualsPersistsEachDistinctAnswer() = runBlocking {
        val dao = InMemoryHistoryDao()
        val repo = CalculationRepository(dao)
        val vm = CalculatorViewModel()
        vm.mutate { it.insertText("2+3") }
        repeat(3) {
            val saved = mutableListOf<CalculationRecord>()
            vm.performCalculate { saved += it }
            val r = saved.single()
            repo.save(r)
        }
        assertEquals(listOf("5", "8", "11"), dao.items.map { it.result })
        assertEquals("11", dao.items.asReversed().latestScalarAnswer())
    }

    @Test
    fun historyRestoresFullValueBehindScientificNotation() = runBlocking {
        val dao = InMemoryHistoryDao()
        val repo = CalculationRepository(dao)
        val vm = CalculatorViewModel()
        vm.mutate { it.insertText("10^43").moveRight().insertText("+1") }
        val records = mutableListOf<CalculationRecord>()
        vm.performCalculate { records += it }
        repo.save(records.single())
        assertEquals(java.math.BigInteger.TEN.pow(43).add(java.math.BigInteger.ONE).toString(), dao.items.single().scalarAnswer)
        val restored = CalculatorViewModel()
        restored.updateEnvironment(AppSettings(), dao.items.latestScalarAnswer())
        restored.mutate { it.insertText("Ans").insertText("-10^43") }
        restored.performCalculate {}
        assertEquals("1", restored.confirmedResult)
    }

    @Test
    fun approximateAnswersKeepDoublePrecisionAcrossFormats() = runBlocking {
        val vm = CalculatorViewModel()
        vm.updateEnvironment(AppSettings(numberFormatMode = "FIX", precision = 2), null)
        vm.mutate { it.insertText("sqrt(2)") }
        vm.performCalculate {}
        val parsed = NumericExpressionEngine.parseAnsValue(vm.effectiveLastAnswer)
        assertEquals(NumericValue.Approximate(kotlin.math.sqrt(2.0)), parsed)
    }

    @Test
    fun rapidConfirmsQueueWithoutApplyingToAnEditedField() = runBlocking {
        val vm = CalculatorViewModel()
        vm.mutate { it.insertText("2+3") }
        val records = mutableListOf<CalculationRecord>()
        val jobs = List(3) {
            launch(start = CoroutineStart.UNDISPATCHED) { vm.performCalculate { records += it } }
        }
        jobs.forEach { it.join() }
        assertEquals(listOf("5", "8", "11"), records.map { it.scalarAnswer })
    }

    @Test
    fun legacyHistoryPrefersExactSecondaryAndSkipsNonScalarRows() {
        val rows = listOf(
            CalculationEntity(expression = "m", result = "[1,2]"),
            CalculationEntity(expression = "x=3", result = "3", calculationType = "ALGEBRA"),
            CalculationEntity(expression = "10^20+1", result = "≈ 1 × 10²⁰", decimalResult = "100000000000000000001")
        )
        assertEquals("100000000000000000001", rows.latestScalarAnswer())
        assertEquals(null, rows.take(2).latestScalarAnswer())
    }

    @Test
    fun displayRoundingDoesNotChangeChainedArithmetic() = runBlocking {
        for (mode in listOf("FIX", "SCI", "ENG", "NORM")) {
            val vm = CalculatorViewModel()
            vm.updateEnvironment(AppSettings(numberFormatMode = mode, precision = 2), null)
            vm.mutate { it.insertText("1/3") }
            vm.performCalculate {}
            assertEquals("1/3", vm.effectiveLastAnswer, mode)
            vm.applyBinaryOperatorInput { it.insertText("*3") }
            vm.performCalculate {}
            assertEquals("1", vm.effectiveLastAnswer, mode)
        }
    }

    @Test
    fun clearedExpressionRejectsLateConfirmation() = runBlocking {
        val vm = CalculatorViewModel()
        vm.mutate { it.insertText("7+2") }
        val saved = mutableListOf<CalculationRecord>()
        val pending = launch(start = CoroutineStart.UNDISPATCHED) { vm.performCalculate { saved += it } }
        vm.clearAll()
        vm.mutate { it.insertText("6+6") }
        pending.join()
        assertEquals("", vm.confirmedResult)
        assertEquals(0, saved.size)
        vm.performCalculate { saved += it }
        assertEquals("12", vm.confirmedResult)
        assertEquals("6+6", saved.single().expression)
    }

    @Test
    fun changingAngleModeInvalidatesOldConfirmation() = runBlocking {
        val vm = CalculatorViewModel()
        vm.mutate { it.insertText("sin(30)") }
        vm.performCalculate {}
        assertEquals("1/2", vm.confirmedResult)
        vm.updateEnvironment(AppSettings(angleMode = "RAD"), null)
        assertEquals("", vm.confirmedResult)
        vm.performCalculate {}
        kotlin.test.assertTrue(vm.confirmedResult.contains("98803162"))
    }

    @Test
    fun scrubbingAndSingleLiteralNeverWriteToHistory() = runBlocking {
        val saved = mutableListOf<CalculationRecord>()
        val vm = CalculatorViewModel()

        val observer = launch {
            vm.observeAndAutoSave { saved += it }
        }
        vm.mutate { it.insertText("60+15") }
        delay(200L)

        vm.beginNumberScrub()
        val s1 = vm.updateNumberScrub(emptyList(), 0, 2, "65")
        delay(100L)
        if (s1 != null) {
            vm.updateNumberScrub(emptyList(), s1.first, s1.second, "75")
        }
        vm.endNumberScrub(commitUndo = true)
        delay(200L)
        assertEquals(0, saved.size, "Intermediate live evaluation & scrubbing must never auto-save history")

        // Single standalone literal without operations also never saves even on '='
        vm.clearAll()
        vm.mutate { it.insertText("70,3083") }
        vm.performCalculate { saved += it }
        assertEquals(0, saved.size)

        observer.cancel()
    }

    private class InMemoryHistoryDao : CalculationDao {
        val items = mutableListOf<CalculationEntity>()
        override suspend fun olderAnswers(time: Long, id: Long, limit: Int): List<AnswerCandidate> =
            error("Deduplication should never query older answers")
        override fun observeAll(limit: Int): Flow<List<CalculationEntity>> =
            flowOf(items.asReversed().take(if (limit < 0) items.size else limit))
        override suspend fun insert(item: CalculationEntity) {
            items += item.copy(id = items.size.toLong() + 1)
        }
        override suspend fun getLatest(): CalculationEntity? =
            items.maxWithOrNull(compareBy<CalculationEntity> { it.createdAt }.thenBy { it.id })
        override suspend fun updateTimestamp(id: Long, createdAt: Long) {
            val idx = items.indexOfFirst { it.id == id }
            if (idx >= 0) items[idx] = items[idx].copy(createdAt = createdAt)
        }
        override suspend fun delete(id: Long) { items.removeAll { it.id == id } }
        override suspend fun clear() { items.clear() }
        override suspend fun setFavorite(id: Long, favorite: Boolean) {
            val idx = items.indexOfFirst { it.id == id }
            if (idx >= 0) items[idx] = items[idx].copy(isFavorite = favorite)
        }
    }
}
