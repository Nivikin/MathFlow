package com.mathflow.app.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals

class CalculationRepositoryTest {
    @Test fun calculatorObservesOnlyDrawerRowsWhenTheyContainAnAnswer() = runBlocking {
        val dao = FakeCalculationDao()
        val repo = CalculationRepository(dao)
        repeat(30) { repo.save("$it+1", (it + 1).toString(), "DEG") }
        val preview = repo.observeCalculatorHistory().first()
        assertEquals(listOf(6), dao.limitRequests)
        assertEquals(listOf("30", "29", "28", "27", "26", "25"), preview.recent.map { it.result })
        assertEquals("30", preview.lastAnswer)
        assertEquals(30, repo.observeHistory().first().size)
    }

    @Test fun olderScalarSurvivesWindowFilledWithNonNumericResults() = runBlocking {
        val dao = FakeCalculationDao()
        val repo = CalculationRepository(dao)
        repo.save("1/3", "≈ 0.33", "DEG", scalarAnswer = "1/3")
        repeat(76) { repo.save("matrix$it", "[1,2]", "DEG") }
        val preview = repo.observeCalculatorHistory().first()
        assertEquals(6, preview.recent.size)
        assertEquals("1/3", preview.lastAnswer)
        assertEquals(listOf(6, 32, 32, 32), dao.limitRequests)
    }

    @Test fun recentAutomaticAndManualSaveForSameResultDoNotDuplicate() = runBlocking {
        val dao = FakeCalculationDao()
        val repository = CalculationRepository(dao)
        repository.save("15/25", "3/5", "DEG", "0,6", "NUMERIC")
        repository.save("15/25", "3/5", "DEG", "0,6", "NUMERIC")
        assertEquals(1, dao.items.size)
        assertEquals("0,6", dao.items.single().decimalResult)
    }

    @Test fun calculationTypesRemainSeparateHistoryEntries() = runBlocking {
        val dao = FakeCalculationDao()
        val repository = CalculationRepository(dao)
        repository.save("x=5", "x = 5", "DEG", calculationType = "ALGEBRA")
        repository.save("x=5", "x = 5", "DEG", calculationType = "EQUATION")
        assertEquals(listOf("ALGEBRA", "EQUATION"), dao.items.map { it.calculationType })
    }

    private class FakeCalculationDao : CalculationDao {
        val items = mutableListOf<CalculationEntity>()
        val limitRequests = mutableListOf<Int>()
        override suspend fun olderAnswers(time: Long, id: Long, limit: Int): List<AnswerCandidate> {
            limitRequests += limit
            return items.asReversed().asSequence()
                .filter { it.createdAt < time || it.createdAt == time && it.id < id }
                .take(limit)
                .map { AnswerCandidate(it.id, it.createdAt, it.result, it.decimalResult, it.calculationType, it.scalarAnswer) }
                .toList()
        }
        override fun observeAll(limit: Int): Flow<List<CalculationEntity>> {
            limitRequests += limit
            return flowOf(items.asReversed().take(if (limit < 0) items.size else limit))
        }
        override suspend fun insert(item: CalculationEntity) { items += item.copy(id = items.size.toLong() + 1) }
        override suspend fun getLatest(): CalculationEntity? = items.maxByOrNull { it.createdAt }
        override suspend fun updateTimestamp(id: Long, createdAt: Long) {
            val index = items.indexOfFirst { it.id == id }
            if (index >= 0) items[index] = items[index].copy(createdAt = createdAt)
        }
        override suspend fun delete(id: Long) { items.removeAll { it.id == id } }
        override suspend fun clear() { items.clear() }
        override suspend fun setFavorite(id: Long, favorite: Boolean) {
            val index = items.indexOfFirst { it.id == id }
            if (index >= 0) items[index] = items[index].copy(isFavorite = favorite)
        }
    }
}
