package com.mathflow.app.engine

import com.mathflow.app.data.CalculationRecord
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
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
        val budget = CalculationBudget.withTimeoutMillis((timeoutMs - 30L).coerceAtLeast(20L))
        withTimeout(timeoutMs) {
            withContext(dispatcher + CalculationBudgetScope.asContextElement(budget)) {
                val workerThread = Thread.currentThread()
                val handle = currentCoroutineContext()[Job]?.invokeOnCompletion { cause ->
                    if (cause != null) workerThread.interrupt()
                }
                try {
                    compute()
                } finally {
                    handle?.dispose()
                    Thread.interrupted()
                }
            }
        }
    } catch (_: TimeoutCancellationException) {
        timeoutPreview()
    } catch (_: CalculationCancelledException) {
        timeoutPreview()
    }

    private fun timeoutPreview(): EvaluatedPreview = EvaluatedPreview(
        validation = ExpressionValidation(
            ExpressionStatus.UNSUPPORTED,
            EngineStrings.t("Слишком сложное выражение", "Expression is too complex")
        ),
        result = null,
        primary = "",
        secondary = "",
        record = null
    )
}
