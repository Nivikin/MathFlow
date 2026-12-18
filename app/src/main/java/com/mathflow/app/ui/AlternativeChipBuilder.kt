package com.mathflow.app.ui

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import com.mathflow.app.data.AppSettings
import com.mathflow.app.data.CalculationRecord
import com.mathflow.app.engine.AngleMode
import com.mathflow.app.engine.EngineStrings
import com.mathflow.app.engine.AsyncCalculationExecutor
import com.mathflow.app.engine.BinaryExpression
import com.mathflow.app.engine.BinaryOperator
import com.mathflow.app.engine.ComplexExpressionEngine
import com.mathflow.app.engine.Constant
import com.mathflow.app.engine.EvaluatedPreview
import com.mathflow.app.engine.ExpressionNode
import com.mathflow.app.engine.ExpressionStatus
import com.mathflow.app.engine.ExpressionValidation
import com.mathflow.app.engine.ExpressionValidator
import com.mathflow.app.engine.FunctionRegistry
import com.mathflow.app.engine.FunctionSpec
import com.mathflow.app.engine.GraphEngine
import com.mathflow.app.engine.GroupExpression
import com.mathflow.app.engine.LocalMathEngine
import com.mathflow.app.engine.MathDisplayFormatter
import com.mathflow.app.engine.MathResult
import com.mathflow.app.engine.MatrixExpressionEngine
import com.mathflow.app.engine.NumberFormatMode
import com.mathflow.app.engine.NumberTheoryHelper
import com.mathflow.app.engine.NumberLiteral
import com.mathflow.app.engine.NumericRequest
import com.mathflow.app.engine.RationalDisplay
import com.mathflow.app.engine.UnaryExpression
import com.mathflow.app.engine.UnaryOperator
import com.mathflow.app.engine.UserVariable
import com.mathflow.app.engine.UserVariableEvaluation
import com.mathflow.app.engine.UserVariableManager
import com.mathflow.app.engine.ValidatedPlan
import com.mathflow.app.engine.ValidationMode
import com.mathflow.app.engine.VectorEngine
import com.mathflow.app.engine.solutionSteps
import com.mathflow.app.input.MathFieldController
import com.mathflow.app.input.MathFieldDocument
import com.mathflow.app.input.MathFieldDocumentCodec
import com.mathflow.app.input.MathFieldSerializer
import com.mathflow.app.input.MathPlaceholder
import com.mathflow.app.input.MathSlotRef
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext


@Immutable
data class AlternativeChip(
    val label: String,
    val copyValue: String,
    val togglesFormat: Boolean = false,
    val preferDecimal: Boolean = false,
    val togglesEng: Boolean = false,
    val opensGraph: Boolean = false,
    val opensSteps: Boolean = false,
    val evaluateComplexRealRoot: Boolean = false,
    val targetVariable: String? = null,
    val saveVariable: UserVariable? = null
)

internal object AlternativeChipBuilder {
    fun secondaryFunctionFor(name: String): String? = when (name) {
        "sin" -> "asin"
        "cos" -> "acos"
        "tan" -> "atan"
        "sqrt" -> "cbrt"
        "log" -> "log_base"
        else -> null
    }

    fun secondaryFunctionHint(name: String): String? = when (name) {
        "sin" -> "sin⁻¹"
        "cos" -> "cos⁻¹"
        "tan" -> "tan⁻¹"
        "sqrt" -> "∛"
        "log" -> "logₐ"
        else -> null
    }

    fun buildAlternativeChips(
        result: MathResult?,
        rawPrimary: String,
        rawSecondary: String,
        serializedExpression: String = "",
        decimalSeparator: Char = ',',
        activePrimaryDisplay: String = rawPrimary,
        userVariables: Map<String, UserVariable> = emptyMap(),
        angleMode: String = "DEG",
        precision: Int = 8,
        lastAnswer: String? = null,
        showEngPrimary: Boolean = false
    ): List<AlternativeChip> {
        val pctAllowedByExpr = '%' in serializedExpression
        val list = when (result) {
            is MathResult.ExactScalar -> {
                val out = mutableListOf<AlternativeChip>()
                val approxBd = RationalDisplay.toBigDecimalApprox(result.value)
                val numericVal = parseExactRatioAsDouble(result.value)
                val preferSciPrimary = RationalDisplay.shouldPreferScientificPrimary(result.value)
                if (preferSciPrimary) {
                    val sciDisplay = RationalDisplay.scientificFor(result.value, decimalSeparator, precision)
                    if (sciDisplay != null) {
                        out += AlternativeChip(sciDisplay, sciDisplay.removePrefix("≈").trim(), togglesFormat = true, preferDecimal = false)
                    }
                    val exactFormatted = MathDisplayFormatter.format(result.value, decimalSeparator)
                    if (exactFormatted.length <= 42) {
                        out += AlternativeChip(EngineStrings.t("Точно: $exactFormatted", "Exact: $exactFormatted"), exactFormatted, togglesFormat = true, preferDecimal = true)
                    } else {
                        out += AlternativeChip(EngineStrings.t("Копировать точно (${result.value.length} симв.)", "Copy exact (${result.value.length} chars)"), exactFormatted)
                    }
                } else if ('/' in result.value) {
                    val formattedFrac = MathDisplayFormatter.format(result.value, decimalSeparator)
                    out += AlternativeChip(formattedFrac, formattedFrac, togglesFormat = true, preferDecimal = false)
                    RationalDisplay.mixedFractionFor(result.value)?.let { mixed ->
                        val cleanMixed = MathDisplayFormatter.format(mixed, decimalSeparator)
                        out += AlternativeChip(cleanMixed, cleanMixed)
                    }
                    if (rawSecondary.isNotBlank()) {
                        val formattedDec = MathDisplayFormatter.format(rawSecondary, decimalSeparator)
                        out += AlternativeChip(formattedDec, formattedDec, togglesFormat = true, preferDecimal = true)
                        if ('(' in rawSecondary) {
                            RationalDisplay.roundedDecimalFor(result.value, decimalSeparator, precision)?.let { rounded ->
                                val cleanRounded = MathDisplayFormatter.format(rounded, decimalSeparator)
                                out += AlternativeChip(cleanRounded, cleanRounded)
                            }
                        }
                    }
                    if (pctAllowedByExpr || (numericVal != null && numericVal != 0.0 && kotlin.math.abs(numericVal) <= 2.0)) {
                        MathDisplayFormatter.formatPercentage(result.value, decimalSeparator)?.let { pct ->
                            out += AlternativeChip(pct, pct)
                        }
                    }
                }
                if (approxBd != null) {
                    MathDisplayFormatter.formatEngineeringSi(approxBd, decimalSeparator)?.let { eng ->
                        out += AlternativeChip(
                            label = if (showEngPrimary) EngineStrings.t("Обычн.", "Normal") else "ENG · $eng",
                            copyValue = eng,
                            togglesEng = true
                        )
                    }
                }
                // Smart integer chips: prime factorization + HEX / BIN for clean integer results
                val rawInt = result.value.trim().replace('−', '-').toLongOrNull()
                if (rawInt != null && kotlin.math.abs(rawInt) in 2L..1_000_000_000_000L) {
                    val factors = NumberTheoryHelper.primeFactorizationDisplay(rawInt)
                    if (factors != null) {
                        out += AlternativeChip(EngineStrings.t("Множ.: $factors", "Factors: $factors"), factors)
                    } else if (rawInt > 1L && rawInt <= 1_000_000L && NumberTheoryHelper.isPrime(rawInt)) {
                        out += AlternativeChip(EngineStrings.t("Простое число", "Prime number"), rawInt.toString())
                    }
                    if (kotlin.math.abs(rawInt) in 10L..1_000_000_000L) {
                        val hex = NumberTheoryHelper.formatBase(rawInt, 16)
                        out += AlternativeChip("HEX $hex", hex)
                    }
                    if (rawInt in 2L..4095L) {
                        val bin = NumberTheoryHelper.formatBase(rawInt, 2)
                        out += AlternativeChip("BIN $bin", bin)
                    }
                }
                out
            }
            is MathResult.ApproximateScalar -> {
                val out = mutableListOf<AlternativeChip>()
                val exact = result.exactDisplay
                if (exact != null) {
                    val cleanExact = MathDisplayFormatter.format(exact, decimalSeparator)
                    val rawApprox = MathDisplayFormatter.format(
                        if (result.isExactDecimal) result.formatted else "≈ ${result.formatted}",
                        decimalSeparator
                    )
                    if (rawApprox != cleanExact) {
                        out += AlternativeChip(cleanExact, cleanExact, togglesFormat = true, preferDecimal = false)
                        out += AlternativeChip(rawApprox, rawApprox.removePrefix("≈").trim(), togglesFormat = true, preferDecimal = true)
                    }
                }
                if (pctAllowedByExpr || (result.value != 0.0 && kotlin.math.abs(result.value) <= 2.0)) {
                    MathDisplayFormatter.formatPercentage(result.formatted, decimalSeparator)?.let { pct ->
                        out += AlternativeChip(pct, pct)
                    }
                }
                MathDisplayFormatter.formatEngineeringSi(result.value, decimalSeparator)?.let { eng ->
                    out += AlternativeChip(
                        label = if (showEngPrimary) EngineStrings.t("Обычн.", "Normal") else "ENG · $eng",
                        copyValue = eng,
                        togglesEng = true
                    )
                }
                if (angleMode == "DEG" && result.value.isFinite() && result.value != 0.0 && kotlin.math.abs(result.value) <= 36000.0 && result.value % 1.0 != 0.0) {
                    MathDisplayFormatter.formatDms(result.value, decimalSeparator)?.let { dms ->
                        out += AlternativeChip("DMS · $dms", dms)
                    }
                }
                out
            }
            is MathResult.Equation -> {
                val out = mutableListOf<AlternativeChip>()
                result.alternateVariableSolutions.forEach { (altVar, altSummary) ->
                    val formattedAlt = MathDisplayFormatter.format(altSummary, decimalSeparator)
                    out += AlternativeChip(
                        label = EngineStrings.t("Для $altVar: $formattedAlt", "For $altVar: $formattedAlt"),
                        copyValue = formattedAlt,
                        targetVariable = altVar
                    )
                }
                result.roots.filter { it.exactValue == null && it.approximateValue != null }.forEach { root ->
                    val approx = com.mathflow.app.engine.NumericExpressionEngine.formatApproximation(root.approximateValue!!, 4)
                    val formatted = "≈ ${MathDisplayFormatter.format(approx, decimalSeparator)}"
                    out += AlternativeChip(formatted, MathDisplayFormatter.format(approx, decimalSeparator))
                }
                result.domainRestrictions.forEach { odz ->
                    val fOdz = MathDisplayFormatter.format(odz, decimalSeparator)
                    out += AlternativeChip(fOdz, fOdz)
                }
                result.normalizedEquation?.let {
                    val clean = MathDisplayFormatter.format(it, decimalSeparator)
                    out += AlternativeChip(EngineStrings.t("Норм.: $clean", "Norm.: $clean"), clean)
                }
                result.factorizedForm?.let {
                    val clean = MathDisplayFormatter.format(it, decimalSeparator)
                    out += AlternativeChip(EngineStrings.t("Множ.: $clean", "Factors: $clean"), clean)
                }
                result.discriminant?.let {
                    val clean = MathDisplayFormatter.format(it, decimalSeparator)
                    out += AlternativeChip("D = $clean", clean)
                }
                out
            }
            is MathResult.Inequality -> {
                val out = mutableListOf<AlternativeChip>()
                val fForm = MathDisplayFormatter.format(result.inequalityForm, decimalSeparator)
                out += AlternativeChip(fForm, fForm)
                result.domainRestrictions.forEach { odz ->
                    val fOdz = MathDisplayFormatter.format(odz, decimalSeparator)
                    out += AlternativeChip(fOdz, fOdz)
                }
                result.normalizedExpression?.let {
                    val clean = MathDisplayFormatter.format(it, decimalSeparator)
                    out += AlternativeChip(EngineStrings.t("Норм.: $clean", "Norm.: $clean"), clean)
                }
                out
            }
            is MathResult.LinearSystem -> {
                val out = mutableListOf<AlternativeChip>()
                result.parametricHint?.let { hint ->
                    val clean = MathDisplayFormatter.format(hint, decimalSeparator)
                    out += AlternativeChip(clean, clean)
                }
                out
            }
            is MathResult.CalculusResult -> {
                val out = mutableListOf<AlternativeChip>()
                val clean = MathDisplayFormatter.format(result.display, decimalSeparator)
                out += AlternativeChip(clean, clean)
                result.approximateValue?.let { approx ->
                    val cleanApprox = MathDisplayFormatter.format(approx, decimalSeparator)
                    out += AlternativeChip("≈ $cleanApprox", cleanApprox)
                }
                out
            }
            is MathResult.ComplexResult -> {
                val alg = MathDisplayFormatter.format(result.algebraic, decimalSeparator)
                val mod = MathDisplayFormatter.format(result.modulus, decimalSeparator)
                val pol = MathDisplayFormatter.format(result.polar, decimalSeparator)
                val conj = MathDisplayFormatter.format(result.conjugate, decimalSeparator)
                val expForm = result.exponential.takeIf { it.isNotBlank() }?.let { MathDisplayFormatter.format(it, decimalSeparator) }
                val out = mutableListOf<AlternativeChip>()
                if (result.preferPolarPrimary) {
                    out += AlternativeChip("|z| = $mod", mod)
                    out += AlternativeChip("z̄ = $conj", conj)
                    if (expForm != null) out += AlternativeChip(expForm, expForm)
                } else {
                    out += AlternativeChip(alg, alg, togglesFormat = true, preferDecimal = false)
                    out += AlternativeChip(pol, pol, togglesFormat = true, preferDecimal = true)
                    out += AlternativeChip("|z| = $mod", mod)
                    out += AlternativeChip("z̄ = $conj", conj)
                    if (expForm != null) out += AlternativeChip(expForm, expForm)
                }
                out
            }
            is MathResult.Expression -> {
                val clean = MathDisplayFormatter.format(result.display, decimalSeparator)
                mutableListOf(AlternativeChip(clean, clean))
            }
            is MathResult.Matrix -> {
                val out = mutableListOf<AlternativeChip>()
                val exactText = result.rows.formatMatrixText(decimalSeparator)
                val decText = result.decimalRows?.formatMatrixText(decimalSeparator)
                if (decText != null && decText != exactText) {
                    out += AlternativeChip(EngineStrings.t("Дроби", "Fractions"), exactText, togglesFormat = true, preferDecimal = false)
                    out += AlternativeChip(EngineStrings.t("Десятичные", "Decimals"), decText, togglesFormat = true, preferDecimal = true)
                }
                result.determinant?.let { d ->
                    val clean = MathDisplayFormatter.format(d, decimalSeparator)
                    out += AlternativeChip("det = $clean", clean)
                }
                result.rank?.let { r ->
                    out += AlternativeChip("rank = $r", r.toString())
                }
                result.trace?.let { tr ->
                    val clean = MathDisplayFormatter.format(tr, decimalSeparator)
                    out += AlternativeChip("trace = $clean", clean)
                }
                out
            }
            is MathResult.Vector -> {
                val out = mutableListOf<AlternativeChip>()
                val exactVec = "(${result.components.joinToString("; ") { MathDisplayFormatter.format(it, decimalSeparator) }})"
                val decVec = "(${result.decimalComponents.joinToString("; ") { MathDisplayFormatter.format(it, decimalSeparator) }})"
                if (decVec != exactVec) {
                    out += AlternativeChip(EngineStrings.t("Дроби", "Fractions"), exactVec, togglesFormat = true, preferDecimal = false)
                    out += AlternativeChip(EngineStrings.t("Десятичные", "Decimals"), decVec, togglesFormat = true, preferDecimal = true)
                }
                result.norm?.let { n ->
                    val cleanN = MathDisplayFormatter.format(n, decimalSeparator)
                    out += AlternativeChip("|v| = $cleanN", cleanN)
                }
                result.normDecimal?.takeIf { it != result.norm }?.let { nd ->
                    val cleanNd = MathDisplayFormatter.format(nd, decimalSeparator)
                    out += AlternativeChip("≈ $cleanNd", cleanNd)
                }
                out
            }
            else -> mutableListOf()
        }.toMutableList()

        val stepsList = result?.solutionSteps().orEmpty()
        var insertIdx = 0
        UserVariableManager.parseAssignmentCandidate(serializedExpression)?.let { (varName, rhsText) ->
            val engineAngle = AngleMode.fromCode(angleMode)
            val varEval = UserVariableManager.evaluateDefinition(
                name = varName,
                expression = rhsText,
                existingVariables = userVariables,
                angleMode = engineAngle,
                precision = precision,
                lastAnswer = lastAnswer
            )
            if (varEval is UserVariableEvaluation.Valid) {
                val existing = UserVariableManager.resolve(userVariables, varName)
                if (existing?.expression != rhsText || existing.name != varName) {
                    val cleanVal = MathDisplayFormatter.format(varEval.displayValue, decimalSeparator)
                    list.add(
                        insertIdx++,
                        AlternativeChip(
                            label = EngineStrings.t("Запомнить $varName = $cleanVal", "Save $varName = $cleanVal"),
                            copyValue = "",
                            saveVariable = UserVariable(
                                name = varName,
                                expression = rhsText,
                                displayValue = varEval.displayValue,
                                isComplex = varEval.isComplex
                            )
                        )
                    )
                }
            }
        }
        if (stepsList.size >= 2) {
            list.add(insertIdx++, AlternativeChip(EngineStrings.t("Ход решения (${stepsList.size})", "Steps (${stepsList.size})"), "", opensSteps = true))
        }
        if (canShowGraphFor(serializedExpression, result)) {
            list.add(insertIdx, AlternativeChip(EngineStrings.t("График", "Graph"), "", opensGraph = true))
        }
        val activeNorm = normalizeChipCompare(MathDisplayFormatter.format(activePrimaryDisplay, decimalSeparator))
        return list
            .distinctBy { normalizeChipCompare(it.label) }
            .filter { chip ->
                chip.opensGraph || chip.opensSteps || chip.togglesEng || chip.saveVariable != null || normalizeChipCompare(chip.label) != activeNorm
            }
    }

    fun formatEngineeringForResult(result: MathResult?, decimalSeparator: Char): String? = when (result) {
        is MathResult.ExactScalar -> RationalDisplay.toBigDecimalApprox(result.value)?.let {
            MathDisplayFormatter.formatEngineeringSi(it, decimalSeparator)
        }
        is MathResult.ApproximateScalar -> MathDisplayFormatter.formatEngineeringSi(result.value, decimalSeparator)
        else -> null
    }

    fun buildErrorAlternativeChips(
        serializedExpression: String,
        validation: ExpressionValidation,
        angleMode: String,
        precision: Int,
        decimalSeparator: Char,
        userVariables: Map<String, UserVariable> = emptyMap(),
        lastAnswer: String? = null
    ): List<AlternativeChip> {
        if (validation.status != ExpressionStatus.DOMAIN_ERROR) return emptyList()
        val msg = validation.message.orEmpty()
        if (!msg.contains("вещественного корня", ignoreCase = true) &&
            !msg.contains("корень из отриц", ignoreCase = true) &&
            !msg.contains("real root", ignoreCase = true) &&
            !msg.contains("root of a negative", ignoreCase = true)
        ) return emptyList()
        val angle = AngleMode.fromCode(angleMode)
        val res = LocalMathEngine.evaluateComplexExpression(
            expression = serializedExpression,
            angleMode = angle,
            precision = precision,
            userVariables = userVariables,
            lastAnswer = lastAnswer
        ) ?: return emptyList()
        val primaryRaw = res.primaryDisplay().orEmpty()
        if (primaryRaw.isBlank()) return emptyList()
        val formatted = MathDisplayFormatter.format(primaryRaw, decimalSeparator)
        return listOf(
            AlternativeChip(
                label = EngineStrings.t("Посчитать с i → $formatted", "Compute with i → $formatted"),
                copyValue = formatted,
                evaluateComplexRealRoot = true
            )
        )
    }

    private fun normalizeChipCompare(text: String): String =
        text.trim().removePrefix("≈").replace(" ", "")

    internal fun parseExactRatioAsDouble(text: String): Double? {
        val parts = text.trim().replace('−', '-').split('/')
        return when (parts.size) {
            1 -> parts[0].replace(',', '.').toDoubleOrNull()
            2 -> {
                val n = parts[0].trim().toDoubleOrNull() ?: return null
                val d = parts[1].trim().toDoubleOrNull()?.takeIf { it != 0.0 } ?: return null
                n / d
            }
            else -> null
        }
    }

    internal fun canShowGraphFor(serializedExpression: String, result: MathResult?): Boolean {
        if (serializedExpression.isBlank() || '\n' in serializedExpression) return false
        if (result is MathResult.LinearSystem || result is MathResult.ComplexResult || result is MathResult.Matrix || result is MathResult.Vector) return false
        if (result is MathResult.CalculusResult && result.operation != "diff") return false
        if (serializedExpression.any { it in setOf('<', '>', '≤', '≥') }) return false
        val imagRegex = Regex("(?<![a-zA-Z])i(?![a-zA-Z0-9])", RegexOption.IGNORE_CASE)
        if (imagRegex.containsMatchIn(serializedExpression)) return false
        if (result is MathResult.Equation && result.availableVariables.isNotEmpty()) {
            val allowed = setOf("x", "y", "r", "θ", "theta", "t")
            return result.availableVariables.all { it.lowercase() in allowed }
        }
        val graphVarToken = Regex("(?<![a-zA-Z])(x|theta|θ)(?![a-zA-Z0-9])", RegexOption.IGNORE_CASE)
        if (graphVarToken.containsMatchIn(serializedExpression)) return true
        if (';' in serializedExpression && GraphEngine.compile(serializedExpression) != null) return true
        return false
    }
}
