package com.mathflow.app.engine

import kotlinx.coroutines.ThreadContextElement
import kotlinx.coroutines.asContextElement

/** Cooperative cancellation exception thrown when a computation exceeds its time/step budget or thread interrupt. */
class CalculationCancelledException(
    message: String = EngineStrings.t("Слишком сложное выражение", "Expression is too complex")
) : RuntimeException(message)

/**
 * Lightweight cooperative execution budget checked inside CPU-bound engine loops so timeouts and
 * coroutine cancellations stop actual worker threads cleanly without awaiting completion.
 */
class CalculationBudget(
    val deadlineNanos: Long = System.nanoTime() + DEFAULT_DEADLINE_NANOS,
    val maxSteps: Int = DEFAULT_MAX_STEPS
) {
    private var steps: Int = 0

    fun check() {
        val count = ++steps
        if (count > maxSteps) {
            throw CalculationCancelledException(
                EngineStrings.t("Превышен лимит вычислительных шагов", "Calculation step limit exceeded")
            )
        }
        if ((count and 0x3F) == 0 || count == 1) {
            if (Thread.currentThread().isInterrupted) {
                throw CalculationCancelledException(
                    EngineStrings.t("Вычисление отменено", "Calculation cancelled")
                )
            }
            if (System.nanoTime() > deadlineNanos) {
                throw CalculationCancelledException(
                    EngineStrings.t("Слишком сложное выражение", "Expression is too complex")
                )
            }
        }
    }

    companion object {
        const val DEFAULT_DEADLINE_NANOS = 450_000_000L
        const val DEFAULT_MAX_STEPS = 250_000

        fun withTimeoutMillis(timeoutMs: Long, maxSteps: Int = DEFAULT_MAX_STEPS): CalculationBudget =
            CalculationBudget(
                deadlineNanos = System.nanoTime() + timeoutMs.coerceAtLeast(1L) * 1_000_000L,
                maxSteps = maxSteps
            )
    }
}

object CalculationBudgetScope {
    @PublishedApi
    internal val localBudget = ThreadLocal<CalculationBudget?>()

    fun currentOrNull(): CalculationBudget? = localBudget.get()

    fun current(): CalculationBudget = localBudget.get() ?: CalculationBudget()

    fun asContextElement(budget: CalculationBudget): ThreadContextElement<CalculationBudget?> =
        localBudget.asContextElement(value = budget)

    inline fun <T> withBudget(budget: CalculationBudget, block: () -> T): T {
        val previous = localBudget.get()
        localBudget.set(budget)
        return try {
            block()
        } finally {
            localBudget.set(previous)
        }
    }
}

internal inline fun <T> runCatchingRespectingCancellation(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (cancelled: CalculationCancelledException) {
    throw cancelled
} catch (error: Throwable) {
    Result.failure(error)
}
