package com.mathflow.app.engine

import kotlin.test.Test
import kotlin.test.assertTrue

/** Host-JVM micro-timings for the sprint report; intentionally has no wall-clock threshold. */
class NumericEngineTimingTest {
    @Test fun reportControlExpressionTimings() {
        val controls = listOf(
            "2+2",
            "1/3+1/3",
            "sin(30)+2^3^2",
            "2*(200+10%)"
        )
        val warmupIterations = 500
        val measuredIterations = 4_000

        for (expression in controls) {
            repeat(warmupIterations) { NumericExpressionEngine.evaluateValue(expression) }
            val started = System.nanoTime()
            repeat(measuredIterations) { NumericExpressionEngine.evaluateValue(expression) }
            val microsPerEvaluation = (System.nanoTime() - started).toDouble() / measuredIterations / 1_000.0
            System.out.printf("MATHFLOW_TIMING expression=%s mean_us=%.3f iterations=%d%n", expression, microsPerEvaluation, measuredIterations)
            assertTrue(microsPerEvaluation.isFinite())
        }
    }
}
