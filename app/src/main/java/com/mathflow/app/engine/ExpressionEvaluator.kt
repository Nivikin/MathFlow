package com.mathflow.app.engine

/** Compatibility facade for callers that still require a Double result. */
object ExpressionEvaluator {
    fun evaluate(source: String, angleMode: AngleMode = AngleMode.DEG): Double =
        when (val value = NumericExpressionEngine.evaluateValue(source, angleMode)) {
            is NumericValue.Exact -> value.value.toDoubleChecked()
            is NumericValue.Approximate -> value.value
        }
}
