package com.mathflow.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface CalculationDao {
    @Query("SELECT * FROM calculations ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<CalculationEntity>>

    @Insert
    suspend fun insert(item: CalculationEntity)

    @Query("SELECT * FROM calculations WHERE expression = :expression AND result = :result AND calculationType = :calculationType AND createdAt >= :since ORDER BY createdAt DESC LIMIT 1")
    suspend fun findRecent(expression: String, result: String, calculationType: String, since: Long): CalculationEntity?

    @Query("DELETE FROM calculations WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM calculations")
    suspend fun clear()

    @Query("UPDATE calculations SET isFavorite = :favorite WHERE id = :id")
    suspend fun setFavorite(id: Long, favorite: Boolean)
}
