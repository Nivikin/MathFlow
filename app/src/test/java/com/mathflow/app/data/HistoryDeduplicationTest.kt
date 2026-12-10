package com.mathflow.app.data

import com.mathflow.app.ui.CalculatorViewModel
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
        override fun observeAll(): Flow<List<CalculationEntity>> = flowOf(items.toList())
        override suspend fun insert(item: CalculationEntity) {
            items += item.copy(id = items.size.toLong() + 1)
        }
        override suspend fun getLatest(): CalculationEntity? = items.maxByOrNull { it.createdAt }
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
