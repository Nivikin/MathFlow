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
import com.mathflow.app.engine.AppLanguage
import com.mathflow.app.engine.EngineLocale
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
data class CalculationInputSnapshot(
    val expression: String,
    val expressionVersion: Long,
    val hasPlaceholders: Boolean,
    val angleMode: String,
    val numberFormatMode: String = "NORM",
    val implicitMultHigherPrecedence: Boolean = false,
    val precision: Int,
    val decimalSeparator: Char,
    val keyboardMode: CalculatorKeyboardMode,
    val lastAnswer: String?,
    val targetVariable: String? = null,
    val userVariables: Map<String, UserVariable> = emptyMap(),
    val isScrubbing: Boolean = false,
    val suppressHistorySave: Boolean = false,
    val appLanguage: AppLanguage = EngineLocale.current
)

internal object CalculatorEvaluationPipeline {
    fun validateAndEvaluate(
        expression: String,
        angleMode: String,
        precision: Int = 8,
        decimalSeparator: Char = ',',
        mode: CalculatorKeyboardMode,
        validationMode: ValidationMode,
        lastAnswer: String? = null,
        encodedDocument: String? = null,
        targetVariable: String? = null,
        userVariables: Map<String, UserVariable> = emptyMap(),
        numberFormatMode: String = "NORM",
        implicitMultHigherPrecedence: Boolean = false
    ): EvaluatedPreview {
        val plan: ValidatedPlan = ExpressionValidator.validatePlan(
            source = expression,
            mode = validationMode,
            checkNumericDomain = false,
            hasAns = lastAnswer != null,
            userVariables = userVariables,
            implicitMultHigherPrecedence = implicitMultHigherPrecedence
        )
        if (!plan.validation.canEvaluate) {
            return EvaluatedPreview(plan.validation, null, "", "", null)
        }
        val result = evaluatePlan(
            expression = expression,
            angleMode = angleMode,
            precision = precision,
            mode = mode,
            plan = plan,
            lastAnswer = lastAnswer,
            targetVariable = targetVariable,
            userVariables = userVariables,
            numberFormatMode = numberFormatMode,
            implicitMultHigherPrecedence = implicitMultHigherPrecedence
        )
        val finalValidation = when (result) {
            is MathResult.Failure -> {
                val isDomain = listOf(
                    "ноль", "не определ", "не существует", "определён только для чисел больше",
                    "нет вещественного корня", "вещественного корня", "корень из отриц",
                    "должен быть", "нет предыдущего результата", "не сходится",
                    "zero", "undefined", "does not exist", "only defined for",
                    "no real root", "real root", "negative",
                    "must be", "no previous result", "does not converge"
                ).any { result.message.contains(it, ignoreCase = true) }
                plan.validation.copy(
                    status = if (isDomain) ExpressionStatus.DOMAIN_ERROR else ExpressionStatus.INVALID_SYNTAX,
                    message = result.message,
                    errorRange = result.sourceRange ?: plan.validation.errorRange
                )
            }
            is MathResult.Undefined -> plan.validation.copy(status = ExpressionStatus.DOMAIN_ERROR, message = result.reason)
            is MathResult.Unsupported -> plan.validation.copy(status = ExpressionStatus.UNSUPPORTED, message = result.reason)
            else -> plan.validation
        }
        val echoSuppressed = finalValidation.canEvaluate && isTrivialSingleInputEcho(plan.expressionTree, result, expression)
        val record = if (finalValidation.canEvaluate && !echoSuppressed) {
            result.toCalculationRecord(expression, angleMode, precision, decimalSeparator, mode.name, encodedDocument)
        } else null
        val primary = if (echoSuppressed) "" else (record?.result ?: result.primaryDisplay().orEmpty())
        val secondary = if (echoSuppressed) "" else (record?.decimalResult ?: result.secondaryDisplay(decimalSeparator, precision).orEmpty())
        return EvaluatedPreview(
            validation = finalValidation,
            result = if (echoSuppressed) null else result,
            primary = primary,
            secondary = secondary,
            record = record
        )
    }

    private fun unwrapAstGroup(node: ExpressionNode): ExpressionNode =
        if (node is GroupExpression) unwrapAstGroup(node.expression) else node

    private fun isTrivialSingleInputEcho(
        tree: ExpressionNode?,
        result: MathResult,
        serializedExpression: String
    ): Boolean {
        if (tree == null) return false
        val unwrapped = unwrapAstGroup(tree)
        if (unwrapped is NumberLiteral) return true
        if (unwrapped is UnaryExpression &&
            (unwrapped.operator == UnaryOperator.MINUS || unwrapped.operator == UnaryOperator.PLUS) &&
            unwrapAstGroup(unwrapped.operand) is NumberLiteral
        ) return true
        if (unwrapped is Constant ||
            (unwrapped is UnaryExpression &&
                (unwrapped.operator == UnaryOperator.MINUS || unwrapped.operator == UnaryOperator.PLUS) &&
                unwrapAstGroup(unwrapped.operand) is Constant)
        ) {
            if (result is MathResult.Expression) return true
        }
        if (result is MathResult.Expression) {
            val normInput = MathDisplayFormatter.format(serializedExpression, '.')
                .replace(" ", "")
                .replace("*", "")
            val normOutput = MathDisplayFormatter.format(result.display, '.')
                .replace(" ", "")
                .replace("*", "")
            if (normInput.equals(normOutput, ignoreCase = true) && hasOnlySingleVariableOrMonomial(unwrapped)) {
                return true
            }
        }
        return false
    }

    private fun hasOnlySingleVariableOrMonomial(node: ExpressionNode): Boolean = when (node) {
        is NumberLiteral, is Constant -> true
        is UnaryExpression -> node.operator != UnaryOperator.SQUARE_ROOT && hasOnlySingleVariableOrMonomial(node.operand)
        is BinaryExpression -> node.operator in setOf(BinaryOperator.MULTIPLY, BinaryOperator.POWER) &&
            hasOnlySingleVariableOrMonomial(node.left) && hasOnlySingleVariableOrMonomial(node.right)
        is GroupExpression -> hasOnlySingleVariableOrMonomial(node.expression)
        else -> false
    }

    private fun evaluatePlan(
        expression: String,
        angleMode: String,
        precision: Int,
        mode: CalculatorKeyboardMode,
        plan: ValidatedPlan,
        lastAnswer: String?,
        targetVariable: String?,
        userVariables: Map<String, UserVariable>,
        numberFormatMode: String = "NORM",
        implicitMultHigherPrecedence: Boolean = false
    ): MathResult {
        val angle = AngleMode.fromCode(angleMode)
        val formatMode = NumberFormatMode.fromCode(numberFormatMode)
        if (mode == CalculatorKeyboardMode.ALGEBRA) {
            if ('\n' in expression) {
                return LocalMathEngine.solveSystemImmediate(expression)
            }
            if (expression.any { it in setOf('<', '>', '≤', '≥') }) {
                return LocalMathEngine.solveInequalityImmediate(expression)
            }
            val left = plan.leftPolynomial
            val right = plan.rightPolynomial
            if (left != null && right != null) {
                return LocalMathEngine.solveParsedImmediate(expression, left, right, targetVariable)
            }
            if ('=' in expression) {
                return LocalMathEngine.solveEquationImmediate(expression, targetVariable, angle)
            }
            val tree = plan.expressionTree
            if (tree != null) {
                if (UserVariableManager.usesComplexSemantics(tree, userVariables) ||
                    MatrixExpressionEngine.usesMatrixSemantics(tree) ||
                    VectorEngine.usesVectorSemantics(tree) ||
                    !ExpressionValidator.containsFreeVariable(tree, userVariables)
                ) {
                    return LocalMathEngine.evaluateTreeImmediate(
                        tree,
                        NumericRequest(expression, angle, precision, lastAnswer, userVariables, formatMode, implicitMultHigherPrecedence)
                    )
                }
                return LocalMathEngine.simplifyTreeImmediate(tree)
            }
            return LocalMathEngine.evaluateImmediate(
                NumericRequest(expression, angle, precision, lastAnswer, userVariables, formatMode, implicitMultHigherPrecedence)
            )
        }
        val assignment = UserVariableManager.parseAssignmentCandidate(expression)
        if (assignment != null) {
            val (lhs, rhs) = assignment
            val scopedVars = userVariables.filterKeys { !it.equals(lhs, ignoreCase = true) }
            val rhsTree = plan.expressionTree
            return if (rhsTree != null) {
                LocalMathEngine.evaluateTreeImmediate(
                    rhsTree,
                    NumericRequest(rhs, angle, precision, lastAnswer, scopedVars, formatMode, implicitMultHigherPrecedence)
                )
            } else {
                LocalMathEngine.evaluateImmediate(
                    NumericRequest(rhs, angle, precision, lastAnswer, scopedVars, formatMode, implicitMultHigherPrecedence)
                )
            }
        }
        val tree = plan.expressionTree
        return if (tree != null) {
            LocalMathEngine.evaluateTreeImmediate(
                tree,
                NumericRequest(expression, angle, precision, lastAnswer, userVariables, formatMode, implicitMultHigherPrecedence)
            )
        } else {
            LocalMathEngine.evaluateImmediate(
                NumericRequest(expression, angle, precision, lastAnswer, userVariables, formatMode, implicitMultHigherPrecedence)
            )
        }
    }

    internal fun extractTrailingBinaryOperation(expression: String): Pair<String, String>? {
        val tree = runCatching { com.mathflow.app.engine.ExpressionParser(expression).parse() }.getOrNull() ?: return null
        val unwrapped = unwrapAstGroup(tree) as? BinaryExpression ?: return null
        val opSym = when (unwrapped.operator) {
            BinaryOperator.ADD -> "+"
            BinaryOperator.SUBTRACT -> "−"
            BinaryOperator.MULTIPLY -> "×"
            BinaryOperator.DIVIDE -> "÷"
            BinaryOperator.POWER -> "^"
        }
        val rightRange = unwrapped.right.sourceRange
        val rhsText = if (rightRange.start in 0..expression.length && rightRange.endExclusive in rightRange.start..expression.length) {
            expression.substring(rightRange.start, rightRange.endExclusive).trim()
        } else return null
        if (rhsText.isEmpty() || rhsText.contains("ans", ignoreCase = true)) return null
        return opSym to rhsText
    }

    internal fun emptyPreview() = EvaluatedPreview(
        validation = ExpressionValidation(ExpressionStatus.EMPTY),
        result = null,
        primary = "",
        secondary = "",
        record = null
    )
}

internal fun MathResult.toCalculationRecord(
    expression: String,
    angleMode: String,
    precision: Int,
    decimalSeparator: Char,
    calculationType: String,
    encodedDocument: String?
): CalculationRecord? = when (this) {
    is MathResult.ExactScalar -> {
        val sciPrimary = if (RationalDisplay.shouldPreferScientificPrimary(value)) {
            RationalDisplay.scientificFor(value, decimalSeparator, precision)
        } else null
        if (sciPrimary != null) {
            CalculationRecord(
                expression,
                sciPrimary,
                if (value.length <= 42) value else null,
                angleMode,
                calculationType,
                encodedDocument,
                scalarAnswer = value
            )
        } else {
            CalculationRecord(
                expression,
                value,
                RationalDisplay.cleanDecimalFor(value, decimalSeparator, precision),
                angleMode,
                calculationType,
                encodedDocument,
                scalarAnswer = value
            )
        }
    }
    is MathResult.ApproximateScalar -> {
        val exact = exactDisplay
        val answer = exactAnswer ?: value.takeIf { it.isFinite() }?.let { "≈$it" }
        if (exact != null) {
            val decText = MathDisplayFormatter.format(
                if (isExactDecimal) formatted else "≈ $formatted",
                decimalSeparator
            )
            val normExact = MathDisplayFormatter.format(exact, decimalSeparator)
            CalculationRecord(
                expression,
                exact,
                if (decText == normExact) null else decText,
                angleMode,
                calculationType,
                encodedDocument,
                scalarAnswer = answer
            )
        } else {
            CalculationRecord(
                expression,
                formatApproximateScalarDisplay(this),
                null,
                angleMode,
                calculationType,
                encodedDocument,
                scalarAnswer = answer
            )
        }
    }
    is MathResult.Expression -> CalculationRecord(expression, display, null, angleMode, calculationType, encodedDocument)
    is MathResult.Equation -> {
        val details = listOfNotNull(
            normalizedEquation?.let { EngineStrings.t("Нормальная форма: $it", "Normal form: $it") },
            discriminant?.let { "D = $it" },
            factorizedForm?.let { EngineStrings.t("Факторизация: $it", "Factorization: $it") }
        ).plus(domainRestrictions).joinToString(" · ").ifBlank { null }
        CalculationRecord(expression, summary, details, angleMode, calculationType, encodedDocument)
    }
    is MathResult.Inequality -> CalculationRecord(
        expression,
        summary,
        listOf(inequalityForm).plus(domainRestrictions).joinToString(" · "),
        angleMode,
        calculationType,
        encodedDocument
    )
    is MathResult.LinearSystem -> CalculationRecord(
        expression,
        summary,
        parametricHint ?: EngineStrings.t("Система ${equationCount} ур.", "System of $equationCount eq."),
        angleMode,
        "ALGEBRA",
        encodedDocument
    )
    is MathResult.CalculusResult -> CalculationRecord(
        expression,
        display,
        approximateValue,
        angleMode,
        calculationType,
        encodedDocument
    )
    is MathResult.ComplexResult -> CalculationRecord(
        expression,
        if (preferPolarPrimary) polar else algebraic,
        if (preferPolarPrimary) algebraic else polar,
        angleMode,
        calculationType,
        encodedDocument
    )
    is MathResult.Matrix -> CalculationRecord(
        expression,
        rows.formatMatrixText(decimalSeparator),
        listOfNotNull(
            determinant?.let { "det = ${MathDisplayFormatter.format(it, decimalSeparator)}" },
            rank?.let { "rank = $it" },
            trace?.let { "trace = ${MathDisplayFormatter.format(it, decimalSeparator)}" }
        ).joinToString(" · ").ifBlank { null },
        angleMode,
        calculationType,
        encodedDocument
    )
    is MathResult.Vector -> CalculationRecord(
        expression,
        "(${components.joinToString("; ")})",
        norm?.let { "|v| = $it" },
        angleMode,
        calculationType,
        encodedDocument
    )
    else -> null
}

internal fun List<List<String>>.formatMatrixText(decimalSeparator: Char): String =
    "[${joinToString("; ") { row -> "[${row.joinToString("; ") { MathDisplayFormatter.format(it, decimalSeparator) }}]" }}]"

internal fun MathResult.primaryDisplay(): String? = when (this) {
    is MathResult.ExactScalar -> value
    is MathResult.ApproximateScalar -> exactDisplay ?: formatApproximateScalarDisplay(this)
    is MathResult.Expression -> display
    is MathResult.Equation -> summary
    is MathResult.Inequality -> summary
    is MathResult.LinearSystem -> summary
    is MathResult.CalculusResult -> display
    is MathResult.ComplexResult -> if (preferPolarPrimary) polar else algebraic
    is MathResult.Matrix -> rows.formatMatrixText(',')
    is MathResult.Vector -> "(${components.joinToString("; ")})"
    else -> null
}

internal fun MathResult.secondaryDisplay(decimalSeparator: Char, precision: Int): String? = when (this) {
    is MathResult.ExactScalar -> RationalDisplay.cleanDecimalFor(value, decimalSeparator, precision)
    is MathResult.ApproximateScalar -> exactDisplay?.let { exact ->
        val dec = if (isExactDecimal) formatted else "≈ $formatted"
        if (MathDisplayFormatter.format(dec, decimalSeparator) == MathDisplayFormatter.format(exact, decimalSeparator)) {
            null
        } else {
            MathDisplayFormatter.format(dec, decimalSeparator)
        }
    }
    is MathResult.Equation -> listOfNotNull(
        normalizedEquation?.let { EngineStrings.t("Нормальная форма: $it", "Normal form: $it") },
        discriminant?.let { "D = $it" },
        factorizedForm?.let { EngineStrings.t("Факторизация: $it", "Factorization: $it") }
    ).plus(domainRestrictions).joinToString(" · ").ifBlank { null }
    is MathResult.Inequality -> listOf(inequalityForm).plus(domainRestrictions).joinToString(" · ")
    is MathResult.LinearSystem -> parametricHint
    is MathResult.CalculusResult -> approximateValue
    is MathResult.ComplexResult -> if (preferPolarPrimary) algebraic else polar
    is MathResult.Matrix -> decimalRows?.formatMatrixText(decimalSeparator)
    is MathResult.Vector -> "(${decimalComponents.joinToString("; ") { MathDisplayFormatter.format(it, decimalSeparator) }})"
    else -> null
}

internal fun formatApproximateScalarDisplay(approx: MathResult.ApproximateScalar): String {
    if (approx.formatted == "0") return "0"
    val parsed = approx.formatted.replace(',', '.').toBigDecimalOrNull()?.toDouble()
    val fracDigits = approx.formatted.substringAfter('.', "").length
    val isExactDecimal = parsed != null &&
        kotlin.math.abs(approx.value - parsed) <= 1e-13 &&
        fracDigits < approx.precision.coerceAtMost(8)
    return if (isExactDecimal) approx.formatted else "≈ ${approx.formatted}"
}

internal fun MathResult.userMessage(): String = when (this) {
    is MathResult.Failure -> message
    is MathResult.Undefined -> reason
    is MathResult.Unsupported -> reason
    else -> EngineStrings.t("Не удалось вычислить выражение", "Could not evaluate expression")
}
