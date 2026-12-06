package com.mathflow.app.engine

import com.mathflow.app.data.CalculationRecord
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

data class EvaluatedPreview(
    val validation: ExpressionValidation,
    val result: MathResult?,
    val primary: String,
    val secondary: String,
    val record: CalculationRecord?
)

object AsyncCalculationExecutor {
    const val DEFAULT_TIMEOUT_MS = 500L

    suspend fun run(
        timeoutMs: Long = DEFAULT_TIMEOUT_MS,
        dispatcher: CoroutineDispatcher = Dispatchers.Default,
        compute: suspend () -> EvaluatedPreview
    ): EvaluatedPreview = try {
        withTimeout(timeoutMs) {
            withContext(dispatcher) {
                compute()
            }
        }
    } catch (_: TimeoutCancellationException) {
        EvaluatedPreview(
            validation = ExpressionValidation(ExpressionStatus.UNSUPPORTED, "Слишком сложное выражение"),
            result = null,
            primary = "",
            secondary = "",
            record = null
        )
    }
}
