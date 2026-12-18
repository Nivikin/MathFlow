package com.mathflow.app.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class CalculationRepository(private val dao: CalculationDao) {
    private val saveMutex = Mutex()
    fun observeHistory(): Flow<List<CalculationEntity>> = dao.observeAll()
    // The drawer only needs six rows. Read older records only if Ans is outside that window.
    fun observeCalculatorHistory(): Flow<CalculatorHistory> = dao.observeAll(RECENT_LIMIT).map { recent ->
        val answer = recent.latestScalarAnswer() ?: if (recent.size == RECENT_LIMIT) {
            olderScalar(recent.last())
        } else null
        CalculatorHistory(recent, answer)
    }

    // Continue after the last visible row, including when a burst of saves shares a timestamp.
    // Exclude the serialized MathField documents from the query.
    private suspend fun olderScalar(last: CalculationEntity): String? {
        var time = last.createdAt
        var id = last.id
        while (true) {
            val rows = dao.olderAnswers(time, id, ANSWER_BATCH)
            rows.firstNotNullOfOrNull { it.answer() }?.let { return it }
            if (rows.size < ANSWER_BATCH) return null
            time = rows.last().createdAt
            id = rows.last().id
        }
    }

    suspend fun save(record: CalculationRecord) = save(
        record.expression, record.result, record.angleMode, record.decimalResult,
        record.calculationType, record.encodedDocument, record.scalarAnswer
    )

    suspend fun save(
        expression: String,
        result: String,
        angleMode: String,
        decimalResult: String? = null,
        calculationType: String = "NUMERIC",
        encodedDocument: String? = null,
        scalarAnswer: String? = null
    ) = saveMutex.withLock {
        val now = System.currentTimeMillis()
        val latest = dao.getLatest()
        val normalizedIncoming = normalizeExpressionForHistory(expression)
        val sameAsLatest = latest != null &&
            latest.calculationType == calculationType &&
            latest.angleMode == angleMode &&
            latest.result == result && latest.decimalResult == decimalResult &&
            latest.scalarAnswer == scalarAnswer &&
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
                    encodedDocument = encodedDocument,
                    scalarAnswer = scalarAnswer
                )
            )
        }
    }
    suspend fun delete(id: Long) = dao.delete(id)
    suspend fun clear() = dao.clear()
    suspend fun setFavorite(id: Long, favorite: Boolean) = dao.setFavorite(id, favorite)

    companion object {
        private const val RECENT_LIMIT = 6
        private const val ANSWER_BATCH = 32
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

data class CalculatorHistory(
    val recent: List<CalculationEntity> = emptyList(),
    val lastAnswer: String? = null
)
