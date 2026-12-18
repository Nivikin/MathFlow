package com.mathflow.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface CalculationDao {
    @Query("SELECT * FROM calculations ORDER BY createdAt DESC, id DESC LIMIT :limit")
    fun observeAll(limit: Int = -1): Flow<List<CalculationEntity>>

    @Query("""
        SELECT id, createdAt, result, decimalResult, calculationType, scalarAnswer
        FROM calculations
        WHERE createdAt <= :time AND (createdAt < :time OR id < :id)
          AND (scalarAnswer IS NOT NULL OR calculationType <> 'ALGEBRA')
        ORDER BY createdAt DESC, id DESC LIMIT :limit
    """)
    suspend fun olderAnswers(time: Long, id: Long, limit: Int): List<AnswerCandidate>

    @Insert
    suspend fun insert(item: CalculationEntity)

    @Query("SELECT * FROM calculations ORDER BY createdAt DESC, id DESC LIMIT 1")
    suspend fun getLatest(): CalculationEntity?

    @Query("UPDATE calculations SET createdAt = :createdAt WHERE id = :id")
    suspend fun updateTimestamp(id: Long, createdAt: Long)

    @Query("DELETE FROM calculations WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM calculations")
    suspend fun clear()

    @Query("UPDATE calculations SET isFavorite = :favorite WHERE id = :id")
    suspend fun setFavorite(id: Long, favorite: Boolean)
}
