package com.mathflow.app.engine

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AsyncCalculationExecutorTest {
    @Test fun returnsComputedResultWithinTimeout() = runBlocking {
        val result = AsyncCalculationExecutor.run(timeoutMs = 500L, dispatcher = Dispatchers.Default) {
            EvaluatedPreview(
                validation = ExpressionValidation(ExpressionStatus.VALID_EXPRESSION),
                result = MathResult.ExactScalar("3/5"),
                primary = "3/5",
                secondary = "0,6",
                record = null
            )
        }
        assertEquals(ExpressionStatus.VALID_EXPRESSION, result.validation.status)
        assertEquals("3/5", result.primary)
    }

    @Test fun returnsGracefulComplexityErrorOnTimeout() = runBlocking {
        val timedOut = AsyncCalculationExecutor.run(timeoutMs = 30L, dispatcher = Dispatchers.Default) {
            delay(250L)
            EvaluatedPreview(
                validation = ExpressionValidation(ExpressionStatus.VALID_EXPRESSION),
                result = MathResult.ExactScalar("1"),
                primary = "1",
                secondary = "",
                record = null
            )
        }
        assertEquals(ExpressionStatus.UNSUPPORTED, timedOut.validation.status)
        assertEquals("Слишком сложное выражение", timedOut.validation.message)
        assertNull(timedOut.result)
    }
}
