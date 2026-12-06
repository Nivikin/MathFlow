package com.mathflow.core

import kotlin.math.sqrt

data class FactorizationResult(val original: String, val factored: String, val factoredSuccessfully: Boolean, val reason: String? = null)

object Factorizer {
    fun factor(source: String): FactorizationResult {
        val polynomial = Polynomial.fromAst(ExpressionParser(source).parse())
        val factored = factorPolynomial(polynomial, 0)
        return FactorizationResult(source, factored ?: source, factored != null,
            if (factored == null) "Для этого выражения подходящий точный метод факторизации не найден" else null)
    }

    private fun factorPolynomial(polynomial: Polynomial, depth: Int): String? {
        if (depth > 4 || polynomial.degree <= 0) return null
        val commonMonomial = commonMonomial(polynomial)
        val leadingCoefficient = polynomial.terms.entries.sortedBy { it.key }.first().value
        if (commonMonomial != Monomial.ONE || (leadingCoefficient.abs() != Rational.ONE && polynomial.terms.size > 1)) {
            val quotient = polynomial.divideByMonomial(commonMonomial, leadingCoefficient)
            if (quotient.constantValue == Rational.ONE) {
                val factor = buildString {
                    if (leadingCoefficient != Rational.ONE) append(leadingCoefficient)
                    commonMonomial.toString().takeIf { it.isNotEmpty() }?.let { if (isNotEmpty()) append("*"); append(it) }
                }
                return factor.takeIf { it.isNotEmpty() }
            }
            val inner = factorPolynomial(quotient, depth + 1) ?: quotient.toString()
            val factor = buildString {
                if (leadingCoefficient != Rational.ONE) append(leadingCoefficient)
                commonMonomial.toString().takeIf { it.isNotEmpty() }?.let {
                    if (isNotEmpty()) append("*")
                    append(it)
                }
            }
            return if (factor.isNotEmpty()) "$factor*($inner)" else null
        }

        if (polynomial.terms.size == 2) differenceOfSquares(polynomial)?.let { return it }
        val variable = polynomial.variables.singleOrNull() ?: return null
        if (polynomial.degree != 2) return null
        val a = polynomial.coefficient(variable, 2)
        val b = polynomial.coefficient(variable, 1)
        val c = polynomial.coefficient(variable, 0)
        val discriminant = b * b - Rational.of(4) * a * c
        if (discriminant.numerator.signum() < 0) return null
        val root = exactSquareRoot(discriminant) ?: return null
        val denominator = Rational.of(2) * a
        val r1 = (-b - root) / denominator
        val r2 = (-b + root) / denominator
        val factors = listOf(r1, r2).sortedDescending().map { value ->
            if (value.numerator.signum() < 0) "($variable + ${value.abs()})" else "($variable - $value)"
        }
        val leading = if (a == Rational.ONE) "" else "$a*"
        return "$leading${factors.joinToString("*")}"
    }

    private fun commonMonomial(polynomial: Polynomial): Monomial {
        val entries = polynomial.terms.keys
        if (entries.isEmpty()) return Monomial.ONE
        val common = entries.map { it.powers.keys }.reduce { left, right -> left intersect right }
            .associateWith { name -> entries.minOf { it.powers[name] ?: 0 } }
        return Monomial.of(common)
    }

    private fun differenceOfSquares(polynomial: Polynomial): String? {
        val positive = polynomial.terms.filterValues { it.numerator.signum() > 0 }
        val negative = polynomial.terms.filterValues { it.numerator.signum() < 0 }
        if (positive.size != 1 || negative.size != 1) return null
        val (leftMonomial, leftCoefficient) = positive.entries.single().toPair()
        val (rightMonomial, rightSignedCoefficient) = negative.entries.single().toPair()
        val leftCoefficientRoot = exactSquareRoot(leftCoefficient) ?: return null
        val rightCoefficientRoot = exactSquareRoot(rightSignedCoefficient.abs()) ?: return null
        fun rootMonomial(monomial: Monomial): String? {
            if (monomial.powers.values.any { it % 2 != 0 }) return null
            return Monomial.of(monomial.powers.mapValues { it.value / 2 }).toString().ifEmpty { "1" }
        }
        val left = rootMonomial(leftMonomial) ?: return null
        val right = rootMonomial(rightMonomial) ?: return null
        val leftText = when { left == "1" -> leftCoefficientRoot.toString(); leftCoefficientRoot == Rational.ONE -> left; else -> "$leftCoefficientRoot*$left" }
        val rightText = when { right == "1" -> rightCoefficientRoot.toString(); rightCoefficientRoot == Rational.ONE -> right; else -> "$rightCoefficientRoot*$right" }
        return "($leftText - $rightText)*($leftText + $rightText)"
    }

    internal fun exactSquareRoot(value: Rational): Rational? {
        if (value.numerator.signum() < 0) return null
        val numeratorRoot = Rational.integerSquareRoot(value.numerator)
        val denominatorRoot = Rational.integerSquareRoot(value.denominator)
        return if (numeratorRoot * numeratorRoot == value.numerator && denominatorRoot * denominatorRoot == value.denominator)
            Rational.of(numeratorRoot, denominatorRoot) else null
    }
}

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
    data class Roots(val variable: String, val roots: List<EquationRoot>, val discriminant: Rational? = null) : EquationSolutionSet
    data class InfiniteSolutions(val variable: String?) : EquationSolutionSet
    data object NoSolutions : EquationSolutionSet
    data class NoRealSolutions(val variable: String, val discriminant: Rational) : EquationSolutionSet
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
    val factorizedForm: String? = null
) {
    val summary: String get() = when (val set = solutions) {
        is EquationSolutionSet.InfiniteSolutions -> "Бесконечно много решений"
        EquationSolutionSet.NoSolutions -> "Решений нет"
        is EquationSolutionSet.NoRealSolutions -> "Действительных решений нет"
        is EquationSolutionSet.Roots -> set.roots.joinToString(", ") { root ->
            when (root) {
                is EquationRoot.Exact -> if (root.multiplicity > 1) "${set.variable} = ${root.value} (кратность ${root.multiplicity})" else "${set.variable} = ${root.value}"
                is EquationRoot.Approximate -> "${set.variable} ≈ ${"%.10g".format(root.value)}"
            }
        }
    }
}

object EquationSolver {
    fun solve(source: String, variableHint: String? = null): EquationSolveResult {
        val equation = EquationParser.parse(source)
        val leftPolynomial = Polynomial.fromAst(equation.left)
        val rightPolynomial = Polynomial.fromAst(equation.right)
        val polynomial = leftPolynomial - rightPolynomial
        val variables = leftPolynomial.variables + rightPolynomial.variables
        val variable = variableHint?.lowercase() ?: variables.singleOrNull()
        if (variable == null && variables.isNotEmpty()) throw UnsupportedOperation("Решатель поддерживает одну переменную; указаны: ${variables.joinToString()}")
        if (variable != null && variables.any { it != variable }) throw UnsupportedOperation("Уравнение содержит переменные кроме $variable")
        if (polynomial.isZero) return EquationSolveResult(source, variable, polynomial, EquationSolutionSet.InfiniteSolutions(variable))
        if (polynomial.degree == 0) return EquationSolveResult(source, variable, polynomial, EquationSolutionSet.NoSolutions)
        if (variable == null) throw IllegalStateException("Переменная не определена")
        if (polynomial.degree > 2) throw UnsupportedOperation("Поддерживаются только линейные и квадратные уравнения")
        if (polynomial.degree == 1) {
            val b = polynomial.coefficient(variable, 1)
            val c = polynomial.coefficient(variable, 0)
            val root = -c / b
            return EquationSolveResult(source, variable, polynomial,
                EquationSolutionSet.Roots(variable, listOf(EquationRoot.Exact(root))), Factorizer.factor(polynomial.toString()).takeIf { it.factoredSuccessfully }?.factored)
        }
        val a = polynomial.coefficient(variable, 2)
        val b = polynomial.coefficient(variable, 1)
        val c = polynomial.coefficient(variable, 0)
        val discriminant = b * b - Rational.of(4) * a * c
        if (discriminant.numerator.signum() < 0) return EquationSolveResult(source, variable, polynomial, EquationSolutionSet.NoRealSolutions(variable, discriminant))
        val exactSqrt = Factorizer.exactSquareRoot(discriminant)
        val denominator = Rational.of(2) * a
        val roots = if (exactSqrt != null) {
            val first = (-b - exactSqrt) / denominator
            val second = (-b + exactSqrt) / denominator
            if (first == second) listOf(EquationRoot.Exact(first, multiplicity = 2))
            else listOf(EquationRoot.Exact(first), EquationRoot.Exact(second)).sortedBy { (it as EquationRoot.Exact).value }
        } else {
            val sqrtValue = sqrt(discriminant.toDoubleChecked())
            listOf(
                EquationRoot.Approximate((-b.toDoubleChecked() - sqrtValue) / denominator.toDoubleChecked(), "(-$b - √($discriminant))/($denominator)"),
                EquationRoot.Approximate((-b.toDoubleChecked() + sqrtValue) / denominator.toDoubleChecked(), "(-$b + √($discriminant))/($denominator)")
            ).sortedBy { (it as EquationRoot.Approximate).value }
        }
        return EquationSolveResult(source, variable, polynomial, EquationSolutionSet.Roots(variable, roots, discriminant),
            Factorizer.factor(polynomial.toString()).takeIf { it.factoredSuccessfully }?.factored)
    }
}

