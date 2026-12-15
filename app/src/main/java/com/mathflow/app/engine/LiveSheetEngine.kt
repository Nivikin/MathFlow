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

data class LiveSheetPreset(
    private val titleRu: String,
    private val titleEn: String,
    val lines: List<String>
) {
    constructor(title: String, lines: List<String>) : this(titleRu = title, titleEn = title, lines = lines)

    val title: String
        get() = EngineStrings.t(titleRu, titleEn)
}

data class LiveSheetLineResult(
    val id: Long,
    val text: String,
    val assignedVariable: String?,
    val displayResult: String,
    val numericValue: Double?,
    val isError: Boolean = false,
    val inlineGraphExpression: String? = null,
    val inlineGraphParams: Map<String, Double> = emptyMap()
)

object LiveSheetEngine {

    val BUILT_IN_PRESETS: List<LiveSheetPreset> = listOf(
        LiveSheetPreset(
            titleRu = "Треугольник",
            titleEn = "Triangle",
            lines = listOf("a = 12", "b = 5", "c = hypot(a; b)", "S = a * b / 2", "P = a + b + c")
        ),
        LiveSheetPreset(
            titleRu = "Закон Ома",
            titleEn = "Ohm's Law",
            lines = listOf("U = 220", "R = 44", "I = U / R", "P = U * I")
        ),
        LiveSheetPreset(
            titleRu = "Смета + НДС",
            titleEn = "Estimate + VAT",
            lines = listOf("price = 4800", "qty = 3", "base = price * qty", "nds = base * 20%", "base + nds")
        ),
        LiveSheetPreset(
            titleRu = "Кинематика",
            titleEn = "Kinematics",
            lines = listOf("v0 = 15", "a = 2.5", "t = 6", "v = v0 + a * t", "S = v0 * t + a * t^2 / 2")
        ),
        LiveSheetPreset(
            titleRu = "Дорога (СИ)",
            titleEn = "Road Trip (SI)",
            lines = listOf("S = 120 km", "t = 1.5 h", "v = S / t", "cost = 500 ₽ + 20%")
        )
    )

    private val RAW_ASSIGNMENT_REGEX = Regex("""^\s*([A-Za-z_][A-Za-z0-9_]*)\s*=(?!=)(.*)$""")
    private val FUNCTION_OF_X_REGEX = Regex("""^\s*([A-Za-z][A-Za-z0-9_]*)\s*\(\s*x\s*\)\s*=(?!=)(.*)$""", RegexOption.IGNORE_CASE)
    private val FREE_X_TOKEN_REGEX = Regex("""(?<![A-Za-z0-9_])x(?![A-Za-z0-9_])""", RegexOption.IGNORE_CASE)

    /**
     * Inline SI/currency unit factors for Soulver-style sheet lines like
     * `220 V / 44 ohm`, `30 cm + 0.5 m`, `120 km / 1.5 h`, `500 ₽ + 20%`.
     * Applied only when a unit token follows a number separated by whitespace and is NOT a user variable.
     */
    private val INLINE_UNIT_FACTORS: Map<String, Double> = mapOf(
        "km" to 1000.0, "км" to 1000.0,
        "m" to 1.0, "м" to 1.0,
        "cm" to 0.01, "см" to 0.01,
        "mm" to 0.001, "мм" to 0.001,
        "kg" to 1.0, "кг" to 1.0,
        "g" to 0.001, "г" to 0.001,
        "h" to 3600.0, "hr" to 3600.0, "ч" to 3600.0, "час" to 3600.0,
        "min" to 60.0, "мин" to 60.0,
        "s" to 1.0, "sec" to 1.0, "с" to 1.0,
        "ms" to 0.001, "мс" to 0.001,
        "kW" to 1000.0, "кВт" to 1000.0,
        "W" to 1.0, "Вт" to 1.0,
        "V" to 1.0, "В" to 1.0,
        "A" to 1.0, "А" to 1.0,
        "ohm" to 1.0, "Ohm" to 1.0, "Ом" to 1.0, "Ω" to 1.0,
        "₽" to 1.0, "$" to 1.0, "€" to 1.0
    )

    private val INLINE_UNIT_REGEX = Regex(
        """(\d+(?:[.,]\d+)?)\s+(km|cm|mm|kg|ms|min|sec|hr|kW|ohm|Ohm|час|км|см|мм|кг|мс|мин|кВт|Вт|Ом|м|г|ч|с|В|А|m|g|h|s|W|V|A|Ω|₽|\$|€)(?![A-Za-zА-Яа-я0-9_])"""
    )

    /** Normalizes inline units (e.g. `30 cm + 0.5 m` -> `(30 * 0.01) + 0.5`) without overriding user variables. */
    fun normalizeInlineUnits(source: String, activeVariables: Set<String> = emptySet()): String {
        val withoutAttachedCurrency = source.replace(Regex("""(\d+(?:[.,]\d+)?)\s*([₽$€])"""), "$1")
        return INLINE_UNIT_REGEX.replace(withoutAttachedCurrency) { match ->
            val num = match.groupValues[1]
            val unit = match.groupValues[2]
            if (activeVariables.any { it.equals(unit, ignoreCase = true) }) {
                match.value
            } else {
                val factor = INLINE_UNIT_FACTORS[unit] ?: return@replace match.value
                if (factor == 1.0) num else "($num * $factor)"
            }
        }
    }

    fun evaluateSheet(
        lines: List<LiveSheetLineInput>,
        angleMode: AngleMode = AngleMode.DEG,
        precision: Int = 6,
        decimalSeparator: Char = ',',
        initialVariables: Map<String, UserVariable> = emptyMap()
    ): List<LiveSheetLineResult> {
        val env = LinkedHashMap<String, UserVariable>(initialVariables)
        val dimEnv = LinkedHashMap<String, DimensionalQuantity>()
        for ((k, v) in initialVariables) {
            parseExactDouble(v.displayValue)?.let { d ->
                dimEnv[k] = DimensionalQuantity(d, UnitDimension.SCALAR)
            }
        }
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

            // Detect inline function-of-x definitions like `f(x) = a*sin(x)` or `y = a*x^2 + b`
            val fnOfX = FUNCTION_OF_X_REGEX.matchEntire(raw)
            if (fnOfX != null) {
                val fnName = fnOfX.groupValues[1]
                val rhsRaw = fnOfX.groupValues[2].trim()
                val inlinePlot = tryBuildInlineGraph(rhsRaw, env, dimEnv)
                if (inlinePlot != null) {
                    results += LiveSheetLineResult(
                        id = line.id,
                        text = line.text,
                        assignedVariable = null,
                        displayResult = "$fnName(x)",
                        numericValue = null,
                        inlineGraphExpression = inlinePlot.first,
                        inlineGraphParams = inlinePlot.second
                    )
                    continue
                }
            }

            val assignment = UserVariableManager.parseAssignmentCandidate(raw, allowUppercaseI = true)
            if (assignment != null) {
                val (varName, rhs) = assignment
                // If RHS contains free `x` (and `x` is NOT defined upstream and LHS is not `x`), render inline graph!
                if (!varName.equals("x", ignoreCase = true) && !env.keys.any { it.equals("x", ignoreCase = true) }) {
                    val inlinePlot = tryBuildInlineGraph(rhs, env, dimEnv)
                    if (inlinePlot != null) {
                        results += LiveSheetLineResult(
                            id = line.id,
                            text = line.text,
                            assignedVariable = null,
                            displayResult = "$varName(x)",
                            numericValue = null,
                            inlineGraphExpression = inlinePlot.first,
                            inlineGraphParams = inlinePlot.second
                        )
                        continue
                    }
                }
                when (val dimEval = DimensionalEngine.evaluate(rhs, dimEnv)) {
                    is DimensionalEvalResult.Success -> {
                        val qty = dimEval.quantity
                        val formatted = qty.formatDisplay(precision.coerceAtMost(6), decimalSeparator)
                        val scalarStr = NumericExpressionEngine.formatApproximation(qty.siValue, precision)
                        dimEnv[varName] = qty
                        env[varName] = UserVariable(varName, scalarStr, scalarStr, isComplex = false)
                        lastNumeric = scalarStr
                        results += LiveSheetLineResult(
                            id = line.id,
                            text = line.text,
                            assignedVariable = varName,
                            displayResult = formatted,
                            numericValue = qty.siValue
                        )
                        continue
                    }
                    is DimensionalEvalResult.Error -> {
                        results += LiveSheetLineResult(
                            id = line.id,
                            text = line.text,
                            assignedVariable = varName,
                            displayResult = dimEval.message,
                            numericValue = null,
                            isError = true
                        )
                        continue
                    }
                    DimensionalEvalResult.NotApplicable -> Unit
                }
                val normalizedRhs = SmartPasteNormalizer.normalize(normalizeInlineUnits(rhs, env.keys))
                val eval = UserVariableManager.evaluateDefinition(
                    name = varName,
                    expression = normalizedRhs,
                    existingVariables = env,
                    angleMode = angleMode,
                    precision = precision,
                    lastAnswer = lastNumeric,
                    allowUppercaseI = true
                )
                when (eval) {
                    is UserVariableEvaluation.Valid -> {
                        val formatted = MathDisplayFormatter.format(eval.displayValue, decimalSeparator)
                        val numeric = parseExactDouble(eval.displayValue)
                        env[varName] = UserVariable(
                            name = varName,
                            expression = normalizedRhs,
                            displayValue = eval.displayValue,
                            isComplex = eval.isComplex
                        )
                        if (numeric != null && numeric.isFinite()) {
                            dimEnv[varName] = DimensionalQuantity(numeric, UnitDimension.SCALAR)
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
                val rawAssign = RAW_ASSIGNMENT_REGEX.matchEntire(raw)
                if (rawAssign != null) {
                    val badName = rawAssign.groupValues[1]
                    val rhs = rawAssign.groupValues[2].trim()
                    val reason = when {
                        rhs.isEmpty() -> EngineStrings.t(
                            ru = "Введите выражение после «=»",
                            en = "Enter an expression after \"=\""
                        )
                        badName == "i" -> EngineStrings.t(
                            ru = "«i» — мнимая единица; для переменной используйте заглавную «I»",
                            en = "\"i\" is the imaginary unit; use uppercase \"I\" for a variable"
                        )
                        FunctionRegistry.isFunction(badName.lowercase()) -> EngineStrings.t(
                            ru = "«$badName» — встроенная функция; выберите другое имя",
                            en = "\"$badName\" is a built-in function; choose another name"
                        )
                        else -> EngineStrings.t(
                            ru = "Имя «$badName» зарезервировано — выберите другое",
                            en = "Name \"$badName\" is reserved — choose another"
                        )
                    }
                    results += LiveSheetLineResult(
                        id = line.id,
                        text = line.text,
                        assignedVariable = null,
                        displayResult = reason,
                        numericValue = null,
                        isError = true
                    )
                    continue
                }
                // Bare free-x expression (e.g. `a * sin(x) + b`) when `x` is not a scalar variable above
                if (!env.keys.any { it.equals("x", ignoreCase = true) }) {
                    val inlinePlot = tryBuildInlineGraph(raw, env, dimEnv)
                    if (inlinePlot != null) {
                        results += LiveSheetLineResult(
                            id = line.id,
                            text = line.text,
                            assignedVariable = null,
                            displayResult = "f(x)",
                            numericValue = null,
                            inlineGraphExpression = inlinePlot.first,
                            inlineGraphParams = inlinePlot.second
                        )
                        continue
                    }
                }
                when (val dimEval = DimensionalEngine.evaluate(raw, dimEnv)) {
                    is DimensionalEvalResult.Success -> {
                        val qty = dimEval.quantity
                        val formatted = qty.formatDisplay(precision.coerceAtMost(6), decimalSeparator)
                        lastNumeric = NumericExpressionEngine.formatApproximation(qty.siValue, precision)
                        results += LiveSheetLineResult(line.id, line.text, null, formatted, qty.siValue)
                        continue
                    }
                    is DimensionalEvalResult.Error -> {
                        results += LiveSheetLineResult(line.id, line.text, null, dimEval.message, null, isError = true)
                        continue
                    }
                    DimensionalEvalResult.NotApplicable -> Unit
                }
                val normalized = SmartPasteNormalizer.normalize(normalizeInlineUnits(raw, env.keys))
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

    private fun tryBuildInlineGraph(
        rawExpr: String,
        env: Map<String, UserVariable>,
        dimEnv: Map<String, DimensionalQuantity>
    ): Pair<String, Map<String, Double>>? {
        val trimmed = rawExpr.trim()
        if (trimmed.isEmpty() || !FREE_X_TOKEN_REGEX.containsMatchIn(trimmed)) return null
        val normalized = SmartPasteNormalizer.normalize(normalizeInlineUnits(trimmed, env.keys))
        val spec = runCatching { GraphEngine.compile(normalized) }.getOrNull() ?: return null
        if (spec !is CompiledGraphSpec.SingleFunction) return null
        val params = LinkedHashMap<String, Double>()
        for ((k, v) in env) {
            if (k.equals("x", ignoreCase = true)) continue
            val d = dimEnv[k]?.siValue ?: parseExactDouble(v.displayValue)
            if (d != null && d.isFinite()) {
                params[k.lowercase()] = d
            }
        }
        return normalized to params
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
