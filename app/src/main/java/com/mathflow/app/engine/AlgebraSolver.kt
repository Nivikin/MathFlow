package com.mathflow.app.engine

import java.math.BigInteger
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sqrt
data class ParsedEquation(val original: String, val left: ExpressionNode, val right: ExpressionNode) {
    val normalized: Polynomial get() = Polynomial.fromAst(left) - Polynomial.fromAst(right)
}

object EquationParser {
    fun parse(source: String): ParsedEquation {
        var depth = 0
        var separator = -1
        source.forEachIndexed { index, char ->
            when (char) {
                '(' -> depth++
                ')' -> depth--
                '=' -> if (depth == 0) {
                    if (separator >= 0) throw SyntaxError("Уравнение должно содержать один знак =", SourceRange(index, index + 1))
                    separator = index
                }
            }
            if (depth < 0) throw SyntaxError("Лишняя закрывающая скобка", SourceRange(index, index + 1))
        }
        if (depth != 0) throw SyntaxError("Не закрыта скобка", SourceRange(source.length, source.length))
        if (separator < 0) throw SyntaxError("Уравнение должно содержать знак =", SourceRange(source.length, source.length))
        val leftText = source.substring(0, separator).trim()
        val rightText = source.substring(separator + 1).trim()
        if (leftText.isEmpty() || rightText.isEmpty()) throw SyntaxError("Обе части уравнения должны быть заполнены", SourceRange(separator, separator + 1))
        return ParsedEquation(source, ExpressionParser(leftText).parse(), ExpressionParser(rightText).parse())
    }
}

sealed interface EquationSolutionSet {
    data class Roots(
        val variable: String,
        val roots: List<EquationRoot>,
        val discriminant: Rational? = null,
        val formattedSummary: String? = null
    ) : EquationSolutionSet
    data class InfiniteSolutions(val variable: String?) : EquationSolutionSet
    data object NoSolutions : EquationSolutionSet
    data class NoRealSolutions(
        val variable: String,
        val discriminant: Rational,
        val complexRoots: List<String> = emptyList(),
        val complexSummary: String? = null
    ) : EquationSolutionSet
}

sealed interface EquationRoot {
    val multiplicity: Int
    data class Exact(val value: Rational, override val multiplicity: Int = 1) : EquationRoot
    data class Approximate(val value: Double, val exactForm: String, override val multiplicity: Int = 1) : EquationRoot
}

data class EquationSolveResult(
    val original: String,
    val variable: String?,
    val normalizedPolynomial: Polynomial?,
    val solutions: EquationSolutionSet,
    val factorizedForm: String? = null,
    val domainRestrictions: List<String> = emptyList(),
    val availableVariables: List<String> = listOfNotNull(variable),
    val alternateVariableSolutions: Map<String, String> = emptyMap(),
    val steps: List<SolutionStep> = emptyList()
) {
    val summary: String get() = when (val set = solutions) {
        is EquationSolutionSet.InfiniteSolutions -> "Бесконечно много решений"
        EquationSolutionSet.NoSolutions -> "Решений нет"
        is EquationSolutionSet.NoRealSolutions -> set.complexSummary ?: "Действительных решений нет"
        is EquationSolutionSet.Roots -> set.formattedSummary ?: formatRootList(set.variable, set.roots)
    }

    companion object {
        fun formatRootList(variable: String, roots: List<EquationRoot>): String {
            if (roots.size == 1) {
                val root = roots.single()
                return when (root) {
                    is EquationRoot.Exact -> if (root.multiplicity > 1) "$variable = ${root.value} (кратность ${root.multiplicity})" else "$variable = ${root.value}"
                    is EquationRoot.Approximate -> "$variable = ${root.exactForm}"
                }
            }
            return roots.mapIndexed { idx, root ->
                val sub = subscriptIndex(idx + 1)
                when (root) {
                    is EquationRoot.Exact -> "$variable$sub = ${root.value}"
                    is EquationRoot.Approximate -> if (root.exactForm.startsWith("(") && "√" !in root.exactForm) {
                        "$variable$sub ≈ ${NumericExpressionEngine.formatApproximation(root.value, 6)}"
                    } else {
                        "$variable$sub = ${root.exactForm}"
                    }
                }
            }.joinToString(", ")
        }

        private fun subscriptIndex(n: Int): String = when (n) {
            1 -> "₁"; 2 -> "₂"; 3 -> "₃"; 4 -> "₄"
            else -> "$n"
        }
    }
}

object EquationSolver {
    fun solve(source: String, variableHint: String? = null, angleMode: AngleMode = AngleMode.RAD): EquationSolveResult {
        val equation = EquationParser.parse(source)
        val variables = collectVariables(equation.left) + collectVariables(equation.right)
        val preferredHint = variableHint?.lowercase()
        if (preferredHint != null && preferredHint !in variables && variables.isNotEmpty()) {
            throw UnsupportedOperation("Уравнение не содержит переменную $preferredHint")
        }

        if (containsImaginaryUnit(equation.left) || containsImaginaryUnit(equation.right)) {
            trySolveComplexEquation(source, equation.left, equation.right, preferredHint)?.let { return it }
        }

        val leftPoly = runCatching { Polynomial.fromAst(equation.left) }.getOrNull()
        val rightPoly = runCatching { Polynomial.fromAst(equation.right) }.getOrNull()
        if (leftPoly != null && rightPoly != null) {
            return solvePolynomials(source, leftPoly, rightPoly, preferredHint)
        }

        // Try rational polynomial fraction reduction (P(x)/Q(x) = R(x)/S(x))
        val rationalAttempt = runCatching { solveRationalEquation(source, equation.left, equation.right, preferredHint) }
        rationalAttempt.getOrNull()?.let { return it }
        rationalAttempt.exceptionOrNull()?.let { err ->
            if (err is UnsupportedOperation && err.message?.contains("области определения") == true) throw err
        }

        // Try exponential and logarithmic equations (single variable)
        val singleVar = preferredHint ?: variables.singleOrNull()
        if (singleVar != null && variables == setOf(singleVar)) {
            solveTranscendentalEquation(source, equation.left, equation.right, singleVar, angleMode)?.let { return it }
            solveNumericalEquation(source, equation.left, equation.right, singleVar, angleMode)?.let { return it }
        }

        // Fallback error via standard Polynomial.fromAst
        return solvePolynomials(source, Polynomial.fromAst(equation.left), Polynomial.fromAst(equation.right), preferredHint)
    }

    fun canValidateAsEquation(parsed: ParsedEquation, variable: String?): Boolean {
        if (containsImaginaryUnit(parsed.left) || containsImaginaryUnit(parsed.right)) {
            return canValidateComplexEquation(parsed, variable)
        }
        val variables = collectVariables(parsed.left) + collectVariables(parsed.right)
        val leftPoly = runCatching { Polynomial.fromAst(parsed.left) }.getOrNull()
        val rightPoly = runCatching { Polynomial.fromAst(parsed.right) }.getOrNull()
        if (leftPoly != null && rightPoly != null) {
            val diff = leftPoly - rightPoly
            if (variables.size > 1) {
                return pickMultivariableTarget(diff, variables, variable) != null
            }
            if (variable == null) return false
            return diff.degree <= 3 || isBiquadratic(diff, variable) || diff.degree <= 8
        }
        if (runCatching { toRationalForm(parsed.left) }.isSuccess && runCatching { toRationalForm(parsed.right) }.isSuccess) {
            val leftR = toRationalForm(parsed.left)
            val rightR = toRationalForm(parsed.right)
            val combinedNum = leftR.numerator * rightR.denominator - rightR.numerator * leftR.denominator
            if (combinedNum.isZero && (leftR.restrictions + rightR.restrictions).any { it.degree > 0 }) return false
            if (variables.size > 1) {
                return pickMultivariableTarget(combinedNum, variables, variable) != null
            }
            if (variable == null) return false
            return combinedNum.degree <= 3 || isBiquadratic(combinedNum, variable) || combinedNum.degree <= 8
        }
        return if (variable != null && variables.size == 1) {
            canAnalyzeTranscendental(parsed.left, parsed.right, variable) ||
                canEvaluateNumericallyForVariable(parsed.left, parsed.right, variable)
        } else false
    }

    fun solvePolynomials(
        source: String,
        leftPolynomial: Polynomial,
        rightPolynomial: Polynomial,
        variableHint: String? = null
    ): EquationSolveResult = solvePolynomialsImpl(source, leftPolynomial, rightPolynomial, variableHint)

    internal fun formatPrettyPolynomial(
        polynomial: Polynomial,
        constantFirstIfPositive: Boolean = false
    ): String = formatPrettyPolynomialImpl(polynomial, constantFirstIfPositive)

    internal fun collectVariables(node: ExpressionNode): Set<String> = when (node) {
        is NumberLiteral -> emptySet()
        is Constant -> if (FunctionRegistry.isConstant(node.name)) emptySet() else setOf(node.name.lowercase())
        is GroupExpression -> collectVariables(node.expression)
        is UnaryExpression -> collectVariables(node.operand)
        is PostfixExpression -> collectVariables(node.operand)
        is BinaryExpression -> collectVariables(node.left) + collectVariables(node.right)
        is FunctionCall -> node.arguments.flatMapTo(linkedSetOf(), ::collectVariables)
    }
}
