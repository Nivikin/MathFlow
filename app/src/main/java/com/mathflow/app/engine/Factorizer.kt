package com.mathflow.app.engine

import java.math.BigInteger
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sqrt
data class FactorizationResult(val original: String, val factored: String, val factoredSuccessfully: Boolean, val reason: String? = null)

object Factorizer {
    fun factor(source: String): FactorizationResult =
        factorPolynomialResult(Polynomial.fromAst(ExpressionParser(source).parse()), source)

    fun factorPolynomialResult(polynomial: Polynomial, original: String = polynomial.toString()): FactorizationResult {
        val factored = factorPolynomial(polynomial, 0)
        return FactorizationResult(
            original,
            factored ?: original,
            factored != null,
            if (factored == null) {
                EngineStrings.t(
                    "Для этого выражения подходящий точный метод факторизации не найден",
                    "No suitable exact factorization method found for this expression"
                )
            } else null
        )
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
