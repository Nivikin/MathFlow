package com.mathflow.app.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import com.mathflow.app.engine.EngineStrings
import com.mathflow.app.engine.LiveSheetEngine
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "live_sheets")
data class LiveSheetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val linesSerialized: String,
    val isTemplate: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis()
) {
    fun decodeLines(): List<String> = LiveSheetRepository.deserializeLines(linesSerialized)
}

@Dao
interface LiveSheetDao {
    @Query("SELECT * FROM live_sheets WHERE isTemplate = 0 ORDER BY updatedAt DESC, id DESC")
    fun observeSheets(): Flow<List<LiveSheetEntity>>

    @Query("SELECT * FROM live_sheets WHERE isTemplate = 1 ORDER BY updatedAt DESC, id DESC")
    fun observeTemplates(): Flow<List<LiveSheetEntity>>

    @Query("SELECT * FROM live_sheets ORDER BY updatedAt DESC, id DESC")
    fun observeAll(): Flow<List<LiveSheetEntity>>

    @Query("SELECT * FROM live_sheets WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): LiveSheetEntity?

    @Query("SELECT COUNT(*) FROM live_sheets WHERE isTemplate = 0")
    suspend fun countSheets(): Int

    @Insert
    suspend fun insert(sheet: LiveSheetEntity): Long

    @Update
    suspend fun update(sheet: LiveSheetEntity)

    @Query("DELETE FROM live_sheets WHERE id = :id")
    suspend fun deleteById(id: Long)
}

class LiveSheetRepository(private val dao: LiveSheetDao) {
    val sheets: Flow<List<LiveSheetEntity>> = dao.observeSheets()
    val templates: Flow<List<LiveSheetEntity>> = dao.observeTemplates()

    /** Lossless one-time migration from legacy DataStore single-sheet key into Room. */
    suspend fun ensureInitializedFromLegacy(legacyLines: List<String>?): Long? {
        if (dao.countSheets() > 0) return null
        val seedLines = legacyLines?.takeIf { it.any { line -> line.isNotBlank() } }
            ?: LiveSheetEngine.BUILT_IN_PRESETS.first().lines
        val title = LiveSheetEngine.BUILT_IN_PRESETS.firstOrNull { it.lines == seedLines }?.title
            ?: EngineStrings.t("Основной лист", "Main sheet")
        return dao.insert(
            LiveSheetEntity(
                title = title,
                linesSerialized = serializeLines(seedLines),
                isTemplate = false,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun createSheet(title: String, lines: List<String>): Long = dao.insert(
        LiveSheetEntity(
            title = title.trim().ifEmpty { EngineStrings.t("Новый лист", "New sheet") },
            linesSerialized = serializeLines(lines),
            isTemplate = false,
            updatedAt = System.currentTimeMillis()
        )
    )

    suspend fun saveAsTemplate(title: String, lines: List<String>): Long = dao.insert(
        LiveSheetEntity(
            title = title.trim().ifEmpty { EngineStrings.t("Мой шаблон", "My template") },
            linesSerialized = serializeLines(lines),
            isTemplate = true,
            updatedAt = System.currentTimeMillis()
        )
    )

    suspend fun updateLines(sheetId: Long, lines: List<String>) {
        val current = dao.getById(sheetId) ?: return
        val nextSerialized = serializeLines(lines)
        if (current.linesSerialized == nextSerialized) return
        dao.update(
            current.copy(
                linesSerialized = nextSerialized,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun renameSheet(sheetId: Long, newTitle: String) {
        val current = dao.getById(sheetId) ?: return
        val clean = newTitle.trim().take(48)
        if (clean.isEmpty() || clean == current.title) return
        dao.update(current.copy(title = clean, updatedAt = System.currentTimeMillis()))
    }

    suspend fun deleteSheet(sheetId: Long) {
        dao.deleteById(sheetId)
    }

    companion object {
        const val LINE_SEPARATOR = "\u001E"

        fun serializeLines(lines: List<String>): String =
            lines.take(80).joinToString(LINE_SEPARATOR)

        fun deserializeLines(raw: String): List<String> =
            if (raw.isEmpty()) listOf("") else raw.split(LINE_SEPARATOR)
    }
}
