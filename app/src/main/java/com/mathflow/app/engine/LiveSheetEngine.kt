package com.mathflow.app.engine

/**
 * Pure-Kotlin multi-line reactive calculation sheet engine (Soulver / Mathcad-style).
 * Lines are evaluated sequentially top-to-bottom: assignments (`a = 12`, `c = hypot(a; b)`)
 * automatically become available to all subsequent lines, and changing any number in an
 * upper line instantly recomputes the entire dependency chain.
 */
data class LiveSheetLineInput(
    val id: Long,
    val text: String
)

data class LiveSheetLineResult(
    val id: Long,
    val text: String,
    val assignedVariable: String?,
    val displayResult: String,
    val numericValue: Double?,
    val isError: Boolean = false
)

object LiveSheetEngine {

    fun evaluateSheet(
        lines: List<LiveSheetLineInput>,
        angleMode: AngleMode = AngleMode.DEG,
        precision: Int = 6,
        decimalSeparator: Char = ',',
        initialVariables: Map<String, UserVariable> = emptyMap()
    ): List<LiveSheetLineResult> {
        val env = LinkedHashMap<String, UserVariable>(initialVariables)
        val results = ArrayList<LiveSheetLineResult>(lines.size)
        var lastNumeric: String? = null

        for (line in lines) {
            val raw = line.text.trim()
            if (raw.isEmpty() || raw.startsWith("#") || raw.startsWith("//")) {
                results += LiveSheetLineResult(
                    id = line.id,
                    text = line.text,
                    assignedVariable = null,
                    displayResult = "",
                    numericValue = null
                )
                continue
            }

            val assignment = UserVariableManager.parseAssignmentCandidate(raw)
            if (assignment != null) {
                val (varName, rhs) = assignment
                val normalizedRhs = SmartPasteNormalizer.normalize(rhs)
                val eval = UserVariableManager.evaluateDefinition(
                    name = varName,
                    expression = normalizedRhs,
                    existingVariables = env,
                    angleMode = angleMode,
                    precision = precision,
                    lastAnswer = lastNumeric
                )
                when (eval) {
                    is UserVariableEvaluation.Valid -> {
                        val formatted = MathDisplayFormatter.format(eval.displayValue, decimalSeparator)
                        val numeric = eval.displayValue.replace('−', '-').replace(',', '.').toDoubleOrNull()
                        env[varName] = UserVariable(
                            name = varName,
                            expression = normalizedRhs,
                            displayValue = eval.displayValue,
                            isComplex = eval.isComplex
                        )
                        if (numeric != null && numeric.isFinite()) {
                            lastNumeric = eval.displayValue
                        }
                        results += LiveSheetLineResult(
                            id = line.id,
                            text = line.text,
                            assignedVariable = varName,
                            displayResult = formatted,
                            numericValue = numeric
                        )
                    }
                    is UserVariableEvaluation.Invalid -> {
                        results += LiveSheetLineResult(
                            id = line.id,
                            text = line.text,
                            assignedVariable = varName,
                            displayResult = eval.message,
                            numericValue = null,
                            isError = true
                        )
                    }
                }
            } else {
                val normalized = SmartPasteNormalizer.normalize(raw)
                val res = NumericExpressionEngine.evaluate(
                    NumericRequest(
                        expression = normalized,
                        angleMode = angleMode,
                        precision = precision,
                        lastAnswer = lastNumeric,
                        variables = env
                    )
                )
                when (res) {
                    is MathResult.ExactScalar -> {
                        val formatted = MathDisplayFormatter.format(res.value, decimalSeparator)
                        val numeric = parseExactDouble(res.value)
                        lastNumeric = res.value
                        results += LiveSheetLineResult(line.id, line.text, null, formatted, numeric)
                    }
                    is MathResult.ApproximateScalar -> {
                        val formatted = MathDisplayFormatter.format(res.exactDisplay ?: res.formatted, decimalSeparator)
                        lastNumeric = res.formatted
                        results += LiveSheetLineResult(line.id, line.text, null, formatted, res.value)
                    }
                    is MathResult.ComplexResult -> {
                        val formatted = MathDisplayFormatter.format(res.algebraic, decimalSeparator)
                        results += LiveSheetLineResult(line.id, line.text, null, formatted, null)
                    }
                    is MathResult.CalculusResult -> {
                        val formatted = MathDisplayFormatter.format(res.display, decimalSeparator)
                        results += LiveSheetLineResult(line.id, line.text, null, formatted, null)
                    }
                    is MathResult.Failure -> {
                        results += LiveSheetLineResult(line.id, line.text, null, res.message, null, isError = true)
                    }
                    is MathResult.Undefined -> {
                        results += LiveSheetLineResult(line.id, line.text, null, res.reason, null, isError = true)
                    }
                    else -> {
                        results += LiveSheetLineResult(line.id, line.text, null, "—", null)
                    }
                }
            }
        }
        return results
    }

    /** Formats the full sheet as clean copyable text. */
    fun exportPlainText(results: List<LiveSheetLineResult>): String =
        results.filter { it.text.isNotBlank() }.joinToString("\n") { row ->
            if (row.displayResult.isBlank() || row.isError) row.text
            else "${row.text}  →  ${row.displayResult}"
        }

    private fun parseExactDouble(text: String): Double? {
        val clean = text.trim().replace('−', '-').replace(',', '.')
        clean.toDoubleOrNull()?.let { return it }
        val parts = clean.split('/')
        if (parts.size == 2) {
            val a = parts[0].trim().toDoubleOrNull() ?: return null
            val b = parts[1].trim().toDoubleOrNull() ?: return null
            if (b != 0.0) return a / b
        }
        return null
    }
}
