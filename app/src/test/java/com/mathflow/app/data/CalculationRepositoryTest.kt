package com.mathflow.app.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals

class CalculationRepositoryTest {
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
        override fun observeAll(): Flow<List<CalculationEntity>> = flowOf(items.toList())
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
