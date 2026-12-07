package com.mathflow.app.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class CalculationRepository(private val dao: CalculationDao) {
    private val saveMutex = Mutex()
    fun observeHistory(): Flow<List<CalculationEntity>> = dao.observeAll()
    suspend fun save(
        expression: String,
        result: String,
        angleMode: String,
        decimalResult: String? = null,
        calculationType: String = "NUMERIC",
        encodedDocument: String? = null
    ) = saveMutex.withLock {
        val now = System.currentTimeMillis()
        val latest = dao.getLatest()
        val normalizedIncoming = normalizeExpressionForHistory(expression)
        val sameAsLatest = latest != null &&
            latest.calculationType == calculationType &&
            latest.angleMode == angleMode &&
            normalizeExpressionForHistory(latest.expression) == normalizedIncoming
        if (sameAsLatest) {
            dao.updateTimestamp(latest!!.id, now)
        } else {
            dao.insert(
                CalculationEntity(
                    expression = expression,
                    result = result,
                    decimalResult = decimalResult,
                    angleMode = angleMode,
                    calculationType = calculationType,
                    createdAt = now,
                    encodedDocument = encodedDocument
                )
            )
        }
    }
    suspend fun delete(id: Long) = dao.delete(id)
    suspend fun clear() = dao.clear()
    suspend fun setFavorite(id: Long, favorite: Boolean) = dao.setFavorite(id, favorite)

    companion object {
        private val WHITESPACE_REGEX = Regex("\\s+")

        internal fun normalizeExpressionForHistory(expression: String): String =
            expression.trim()
                .replace(WHITESPACE_REGEX, "")
                .replace(',', '.')
                .replace('*', '×')
                .replace('−', '-')
                .replace('/', '÷')
    }
}
