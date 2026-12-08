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
            if (factored == null) "Для этого выражения подходящий точный метод факторизации не найден" else null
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
            return diff.degree <= 2 || isBiquadratic(diff, variable)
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
            return combinedNum.degree <= 2 || isBiquadratic(combinedNum, variable)
        }
        return if (variable != null && variables.size <= 1) canAnalyzeTranscendental(parsed.left, parsed.right, variable) else false
    }

    fun solvePolynomials(
        source: String,
        leftPolynomial: Polynomial,
        rightPolynomial: Polynomial,
        variableHint: String? = null
    ): EquationSolveResult {
        val polynomial = leftPolynomial - rightPolynomial
        val variables = leftPolynomial.variables + rightPolynomial.variables
        val budget = CalculationBudgetScope.currentOrNull()
        budget?.check()
        val requestedVar = variableHint?.lowercase()
        if (variables.size > 1) {
            return solveMultivariablePolynomial(source, polynomial, variables, requestedVar)
        }
        val variable = requestedVar ?: variables.singleOrNull()
        if (variable != null && variables.any { it != variable }) throw UnsupportedOperation("Уравнение содержит переменные кроме $variable")
        if (polynomial.isZero) return EquationSolveResult(
            source, variable, polynomial, EquationSolutionSet.InfiniteSolutions(variable),
            steps = listOf(
                SolutionStep("Нормальная форма", "0 = 0"),
                SolutionStep("Вывод", "Тождество: бесконечно много решений")
            )
        )
        if (polynomial.degree == 0) return EquationSolveResult(
            source, variable, polynomial, EquationSolutionSet.NoSolutions,
            steps = listOf(
                SolutionStep("Нормальная форма", "${fmtRat(polynomial.constantValue ?: Rational.ZERO)} = 0"),
                SolutionStep("Вывод", "Противоречие: решений нет")
            )
        )
        if (variable == null) throw IllegalStateException("Переменная не определена")
        if (polynomial.degree == 4 && isBiquadratic(polynomial, variable)) {
            return solveBiquadratic(source, polynomial, variable)
        }
        if (polynomial.degree > 2) throw UnsupportedOperation("Поддерживаются линейные, квадратные и биквадратные уравнения")

        val factored = Factorizer.factorPolynomialResult(polynomial).takeIf { it.factoredSuccessfully }?.factored
        val normalFormula = "${formatPrettyPolynomial(polynomial)} = 0"
        if (polynomial.degree == 1) {
            val b = polynomial.coefficient(variable, 1)
            val c = polynomial.coefficient(variable, 0)
            val root = -c / b
            val linTerm = when (b) {
                Rational.ONE -> variable
                -Rational.ONE -> "−$variable"
                else -> "${fmtRat(b)}$variable"
            }
            val linearSteps = buildList {
                add(SolutionStep("Нормальная форма", normalFormula))
                if (b != Rational.ONE || c != Rational.ZERO) {
                    add(SolutionStep("Разделение слагаемых", "$linTerm = ${fmtRat(-c)}"))
                }
                add(SolutionStep("Ответ", "$variable = ${fmtRat(root)}"))
            }
            return EquationSolveResult(
                source, variable, polynomial,
                EquationSolutionSet.Roots(variable, listOf(EquationRoot.Exact(root))),
                factored,
                steps = linearSteps
            )
        }
        val a = polynomial.coefficient(variable, 2)
        val b = polynomial.coefficient(variable, 1)
        val c = polynomial.coefficient(variable, 0)
        val discriminant = b * b - Rational.of(4) * a * c
        val denominator = Rational.of(2) * a
        val rationalPart = -b / denominator
        val discFormula = "D = ${fmtRatParen(b)}² − 4·${fmtRatParen(a)}·${fmtRatParen(c)} = ${fmtRat(discriminant)}"

        if (discriminant.numerator.signum() < 0) {
            val sqrtNeg = RadicalMath.simplifySquareRootOfRational(discriminant, allowImaginary = true)
            val imagCoeff = (sqrtNeg.coefficient / denominator).abs()
            val normRad = sqrtNeg.copy(coefficient = imagCoeff)
            val complex1 = RadicalMath.formatShiftedRadical(rationalPart, -imagCoeff, normRad.radicand, imaginary = true)
            val complex2 = RadicalMath.formatShiftedRadical(rationalPart, imagCoeff, normRad.radicand, imaginary = true)
            val complexSummary = "$variable = ${RadicalMath.formatConjugateQuadratic(rationalPart, normRad)}"
            return EquationSolveResult(
                source, variable, polynomial,
                EquationSolutionSet.NoRealSolutions(variable, discriminant, listOf(complex1, complex2), complexSummary),
                factored,
                steps = listOf(
                    SolutionStep("Нормальная форма", normalFormula),
                    SolutionStep("Дискриминант", discFormula),
                    SolutionStep("Оценка", "D < 0 ⇒ корни комплексные"),
                    SolutionStep("Корни", complexSummary)
                )
            )
        }
        val exactSqrt = Factorizer.exactSquareRoot(discriminant)
        val roots: List<EquationRoot>
        var formattedSummary: String? = null
        val rootSteps = mutableListOf(
            SolutionStep("Нормальная форма", normalFormula),
            SolutionStep("Дискриминант", discFormula)
        )
        if (exactSqrt != null) {
            val first = (-b - exactSqrt) / denominator
            val second = (-b + exactSqrt) / denominator
            roots = if (first == second) {
                listOf(EquationRoot.Exact(first, multiplicity = 2))
            } else {
                listOf(EquationRoot.Exact(first), EquationRoot.Exact(second)).sortedBy { (it as EquationRoot.Exact).value }
            }
            if (discriminant != Rational.ZERO) {
                rootSteps += SolutionStep("Корень дискриминанта", "√D = ${fmtRat(exactSqrt)}")
            }
            rootSteps += SolutionStep("Корни", EquationSolveResult.formatRootList(variable, roots))
        } else {
            val radRaw = RadicalMath.simplifySquareRootOfRational(discriminant, allowImaginary = false)
            val radCoeff = (radRaw.coefficient / denominator).abs()
            val normRad = radRaw.copy(coefficient = radCoeff)
            val delta = normRad.toDoubleApprox()
            val pDouble = rationalPart.toDoubleChecked()
            val lowVal = pDouble - delta
            val highVal = pDouble + delta
            val exactLow = RadicalMath.formatShiftedRadical(rationalPart, -radCoeff, normRad.radicand, imaginary = false)
            val exactHigh = RadicalMath.formatShiftedRadical(rationalPart, radCoeff, normRad.radicand, imaginary = false)
            roots = listOf(
                EquationRoot.Approximate(lowVal, exactLow),
                EquationRoot.Approximate(highVal, exactHigh)
            )
            formattedSummary = "$variable = ${RadicalMath.formatConjugateQuadratic(rationalPart, normRad)}"
            rootSteps += SolutionStep("Упрощение радикала", "√D = ${radRaw.format(includeSign = false)}")
            rootSteps += SolutionStep("Корни", formattedSummary)
        }
        return EquationSolveResult(
            source, variable, polynomial,
            EquationSolutionSet.Roots(variable, roots, discriminant, formattedSummary),
            factored,
            steps = rootSteps
        )
    }

    private fun isBiquadratic(polynomial: Polynomial, variable: String): Boolean {
        if (polynomial.degree != 4) return false
        return polynomial.coefficient(variable, 3) == Rational.ZERO &&
            polynomial.coefficient(variable, 1) == Rational.ZERO
    }

    private fun orderedVariables(variables: Set<String>): List<String> =
        variables.sortedWith(compareBy<String> {
            when (it) {
                "y" -> 0
                "x" -> 1
                "z" -> 2
                else -> 3
            }
        }.thenBy { it })

    private fun pickMultivariableTarget(
        polynomial: Polynomial,
        variables: Set<String>,
        requestedVar: String?
    ): String? {
        if (requestedVar != null) {
            if (requestedVar !in variables) return null
            val deg = polynomial.degreeIn(requestedVar)
            if (deg in 0..2) return requestedVar
            if (deg == 3) {
                val parts = polynomial.splitByVariablePower(requestedVar)
                if (parts.keys.all { it == 0 || it == 3 }) return requestedVar
            }
            return null
        }
        for (candidate in orderedVariables(variables)) {
            val deg = polynomial.degreeIn(candidate)
            if (deg in 1..2) return candidate
            if (deg == 3) {
                val parts = polynomial.splitByVariablePower(candidate)
                if (parts.keys.all { it == 0 || it == 3 }) return candidate
            }
        }
        return orderedVariables(variables).firstOrNull()
    }

    private fun solveMultivariablePolynomial(
        source: String,
        polynomial: Polynomial,
        variables: Set<String>,
        requestedVar: String?
    ): EquationSolveResult {
        val available = orderedVariables(variables)
        if (polynomial.isZero) {
            val target = requestedVar ?: available.firstOrNull()
            return EquationSolveResult(
                source, target, polynomial,
                EquationSolutionSet.InfiniteSolutions(target),
                availableVariables = available
            )
        }
        if (polynomial.degree == 0) {
            return EquationSolveResult(
                source, requestedVar ?: available.firstOrNull(), polynomial,
                EquationSolutionSet.NoSolutions,
                availableVariables = available
            )
        }
        val target = pickMultivariableTarget(polynomial, variables, requestedVar)
            ?: throw UnsupportedOperation("Степень по выбранной переменной выше поддерживаемой")

        val primarySolved = solveForSingleMultivariableTarget(source, polynomial, target)
            ?: throw UnsupportedOperation("Не удалось выразить переменную $target аналитически")

        val budget = CalculationBudgetScope.currentOrNull()
        val alternates = linkedMapOf<String, String>()
        for (altVar in available) {
            budget?.check()
            if (altVar == target) continue
            if (polynomial.degreeIn(altVar) <= 0) continue
            solveForSingleMultivariableTarget(source, polynomial, altVar)?.let { altResult ->
                alternates[altVar] = altResult.first
            }
        }

        val restrictions = primarySolved.second
        val multiSteps = buildList {
            add(SolutionStep("Нормальная форма", "${formatPrettyPolynomial(polynomial)} = 0"))
            if (restrictions.isNotEmpty()) {
                add(SolutionStep("ОДЗ", restrictions.joinToString("; ")))
            }
            add(SolutionStep("Выражение для $target", primarySolved.first))
        }
        return EquationSolveResult(
            original = source,
            variable = target,
            normalizedPolynomial = polynomial,
            solutions = EquationSolutionSet.Roots(
                variable = target,
                roots = emptyList(),
                formattedSummary = primarySolved.first
            ),
            domainRestrictions = restrictions,
            availableVariables = available,
            alternateVariableSolutions = alternates,
            steps = multiSteps
        )
    }

    private fun solveForSingleMultivariableTarget(
        source: String,
        polynomial: Polynomial,
        target: String
    ): Pair<String, List<String>>? {
        val deg = polynomial.degreeIn(target)
        val parts = polynomial.splitByVariablePower(target)
        if (deg <= 0) return null
        val cPoly = parts[0] ?: Polynomial.ZERO
        if (deg == 1) {
            val bPoly = parts[1] ?: return null
            val constB = bPoly.constantValue
            return if (constB != null) {
                val rhs = (-cPoly).divideByRational(constB)
                "$target = ${formatPrettyPolynomial(rhs)}" to emptyList()
            } else {
                var num = -cPoly
                var den = bPoly
                val lead = den.terms.entries.minByOrNull { it.key }?.value
                if (lead != null && lead.numerator.signum() < 0) {
                    num = -num
                    den = -den
                }
                val numText = if (num.terms.size > 1) "(${formatPrettyPolynomial(num)})" else formatPrettyPolynomial(num)
                val denText = if (den.terms.size > 1) "(${formatPrettyPolynomial(den)})" else formatPrettyPolynomial(den)
                "$target = $numText / $denText" to listOf("ОДЗ: ${formatPrettyPolynomial(den)} ≠ 0")
            }
        }
        if (deg == 2) {
            val aPoly = parts[2] ?: return null
            val bPoly = parts[1] ?: Polynomial.ZERO
            if (bPoly.isZero) {
                val constA = aPoly.constantValue
                if (constA != null) {
                    val rhs = (-cPoly).divideByRational(constA)
                    val inner = formatPrettyPolynomial(rhs, constantFirstIfPositive = true)
                    val rhsText = if (rhs.isSinglePositiveMonomial()) "±√$inner" else "±√($inner)"
                    return "$target = $rhsText" to emptyList()
                }
                var num = -cPoly
                var den = aPoly
                val lead = den.terms.entries.minByOrNull { it.key }?.value
                if (lead != null && lead.numerator.signum() < 0) {
                    num = -num
                    den = -den
                }
                val numText = if (num.terms.size > 1) "(${formatPrettyPolynomial(num)})" else formatPrettyPolynomial(num)
                val denText = if (den.terms.size > 1) "(${formatPrettyPolynomial(den)})" else formatPrettyPolynomial(den)
                return "$target = ±√($numText / $denText)" to listOf("ОДЗ: ${formatPrettyPolynomial(den)} ≠ 0")
            }
            val constA = aPoly.constantValue
            if (constA != null) {
                val discriminant = bPoly * bPoly - Polynomial.constant(Rational.of(4)) * aPoly * cPoly
                val discText = if (discriminant.terms.size > 1) "(${formatPrettyPolynomial(discriminant, constantFirstIfPositive = true)})"
                else formatPrettyPolynomial(discriminant)
                val denom2a = Rational.of(2) * constA
                val leadPart = (-bPoly).divideByRational(denom2a)
                val denomText = denom2a.abs().let { if (it == Rational.ONE) "" else "/$it" }
                val radPart = if (denomText.isEmpty()) "√$discText" else "√$discText$denomText"
                return if (leadPart.isZero) {
                    "$target = ±$radPart" to emptyList()
                } else {
                    "$target = ${formatPrettyPolynomial(leadPart)} ± $radPart" to emptyList()
                }
            }
            return null
        }
        if (deg == 3 && parts.keys.all { it == 0 || it == 3 }) {
            val aPoly = parts[3] ?: return null
            val constA = aPoly.constantValue ?: return null
            val rhs = (-cPoly).divideByRational(constA)
            val inner = formatPrettyPolynomial(rhs, constantFirstIfPositive = true)
            val rhsText = if (rhs.isSinglePositiveMonomial()) "∛$inner" else "∛($inner)"
            return "$target = $rhsText" to emptyList()
        }
        return null
    }

    private fun Polynomial.isSinglePositiveMonomial(): Boolean =
        terms.size == 1 && terms.values.single().numerator.signum() > 0 &&
            (terms.values.single() == Rational.ONE || terms.keys.single() == Monomial.ONE)

    internal fun formatPrettyPolynomial(
        polynomial: Polynomial,
        constantFirstIfPositive: Boolean = false
    ): String {
        if (polynomial.isZero) return "0"
        val entries = polynomial.terms.entries.sortedWith(
            compareBy<Map.Entry<Monomial, Rational>> { entry ->
                if (constantFirstIfPositive && entry.key == Monomial.ONE && entry.value.numerator.signum() > 0) 0 else 1
            }.thenBy { entry ->
                if (constantFirstIfPositive && entry.value.numerator.signum() < 0) 1 else 0
            }.thenBy { it.key }
        )
        return entries.mapIndexed { index, (monomial, coefficient) ->
            val neg = coefficient.numerator.signum() < 0
            val absVal = coefficient.abs()
            val varsText = formatPrettyMonomial(monomial)
            val body = when {
                varsText.isEmpty() -> absVal.toString()
                absVal == Rational.ONE -> varsText
                !absVal.isInteger() -> "$absVal·$varsText"
                else -> "$absVal$varsText"
            }
            when {
                index == 0 && neg -> "−$body"
                index == 0 -> body
                neg -> " − $body"
                else -> " + $body"
            }
        }.joinToString("")
    }

    private fun formatPrettyMonomial(monomial: Monomial): String =
        monomial.powers.toSortedMap().entries.joinToString("·") { (name, exp) ->
            if (exp == 1) name else "$name${toUnicodeSuperscript(exp)}"
        }

    private fun toUnicodeSuperscript(n: Int): String = n.toString().map { ch ->
        when (ch) {
            '0' -> '⁰'; '1' -> '¹'; '2' -> '²'; '3' -> '³'; '4' -> '⁴'
            '5' -> '⁵'; '6' -> '⁶'; '7' -> '⁷'; '8' -> '⁸'; '9' -> '⁹'
            else -> ch
        }
    }.joinToString("")

    private fun solveBiquadratic(source: String, polynomial: Polynomial, variable: String): EquationSolveResult {
        val a = polynomial.coefficient(variable, 4)
        val b = polynomial.coefficient(variable, 2)
        val c = polynomial.coefficient(variable, 0)
        // Solve a*t^2 + b*t + c = 0
        val disc = b * b - Rational.of(4) * a * c
        val denom = Rational.of(2) * a
        val biNormal = "${formatPrettyPolynomial(polynomial)} = 0"
        val tPoly = Polynomial.constant(a) * Polynomial.variable("t").pow(2) +
            Polynomial.constant(b) * Polynomial.variable("t") +
            Polynomial.constant(c)
        val tStep = SolutionStep("Замена переменной", "t = $variable² ≥ 0 ⇒ ${formatPrettyPolynomial(tPoly)} = 0")
        val discStep = SolutionStep("Дискриминант по t", "D = ${fmtRat(disc)}")
        if (disc.numerator.signum() < 0) {
            val sqrtNeg = RadicalMath.simplifySquareRootOfRational(disc, allowImaginary = true)
            val imagCoeff = (sqrtNeg.coefficient / denom).abs()
            val realPart = -b / denom
            val summary = "$variable² = ${RadicalMath.formatConjugateQuadratic(realPart, sqrtNeg.copy(coefficient = imagCoeff))}"
            return EquationSolveResult(
                source, variable, polynomial,
                EquationSolutionSet.NoRealSolutions(variable, disc, emptyList(), "Действительных корней нет ($summary)"),
                steps = listOf(
                    SolutionStep("Нормальная форма", biNormal),
                    tStep,
                    discStep,
                    SolutionStep("Вывод", "D < 0 ⇒ действительных корней нет")
                )
            )
        }
        val exactSqrtT = Factorizer.exactSquareRoot(disc)
        val realRoots = mutableListOf<EquationRoot>()
        val negTImagRoots = mutableListOf<String>()
        val formattedParts = mutableListOf<String>()

        if (exactSqrtT != null) {
            val tValues = listOf((-b - exactSqrtT) / denom, (-b + exactSqrtT) / denom).distinct().sorted()
            for (t in tValues) {
                when {
                    t == Rational.ZERO -> {
                        realRoots += EquationRoot.Exact(Rational.ZERO, multiplicity = 2)
                        formattedParts += "$variable = 0"
                    }
                    t.numerator.signum() > 0 -> {
                        val s = Factorizer.exactSquareRoot(t)
                        if (s != null) {
                            realRoots += EquationRoot.Exact(-s)
                            realRoots += EquationRoot.Exact(s)
                            formattedParts += "$variable = ±$s"
                        } else {
                            val rad = RadicalMath.simplifySquareRootOfRational(t, allowImaginary = false)
                            val approx = rad.toDoubleApprox()
                            val str = rad.format(includeSign = false)
                            realRoots += EquationRoot.Approximate(-approx, "−$str")
                            realRoots += EquationRoot.Approximate(approx, str)
                            formattedParts += "$variable = ±$str"
                        }
                    }
                    else -> {
                        val negRad = RadicalMath.simplifySquareRootOfRational(t, allowImaginary = true)
                        negTImagRoots += "±${negRad.format(includeSign = false)}"
                    }
                }
            }
        } else {
            val tSqrt = sqrt(disc.toDoubleChecked())
            val t1 = (-b.toDoubleChecked() - tSqrt) / denom.toDoubleChecked()
            val t2 = (-b.toDoubleChecked() + tSqrt) / denom.toDoubleChecked()
            listOf(t1, t2).sorted().forEach { tVal ->
                if (tVal > 1e-12) {
                    val r = sqrt(tVal)
                    val s = NumericExpressionEngine.formatApproximation(r, 6)
                    realRoots += EquationRoot.Approximate(-r, "−$s")
                    realRoots += EquationRoot.Approximate(r, s)
                    formattedParts += "$variable ≈ ±$s"
                } else if (abs(tVal) <= 1e-12) {
                    realRoots += EquationRoot.Exact(Rational.ZERO, multiplicity = 2)
                    formattedParts += "$variable = 0"
                }
            }
        }

        if (realRoots.isEmpty()) {
            val complexSummary = if (negTImagRoots.isNotEmpty()) "$variable = ${negTImagRoots.joinToString(", ")}" else null
            return EquationSolveResult(
                source, variable, polynomial,
                EquationSolutionSet.NoRealSolutions(variable, disc, negTImagRoots, complexSummary),
                steps = listOf(
                    SolutionStep("Нормальная форма", biNormal),
                    tStep,
                    discStep,
                    SolutionStep("Обратная подстановка", complexSummary ?: "t < 0 ⇒ действительных корней нет")
                )
            )
        }
        val sortedRoots = realRoots.sortedBy {
            when (it) {
                is EquationRoot.Exact -> it.value.toDoubleChecked()
                is EquationRoot.Approximate -> it.value
            }
        }
        val summaryStr = if (formattedParts.isNotEmpty()) formattedParts.joinToString(", ") else null
        return EquationSolveResult(
            source, variable, polynomial,
            EquationSolutionSet.Roots(variable, sortedRoots, disc, summaryStr),
            steps = listOf(
                SolutionStep("Нормальная форма", biNormal),
                tStep,
                discStep,
                SolutionStep("Обратная подстановка", summaryStr ?: EquationSolveResult.formatRootList(variable, sortedRoots))
            )
        )
    }

    private data class RationalPolyForm(
        val numerator: Polynomial,
        val denominator: Polynomial,
        val restrictions: List<Polynomial>
    )

    private fun toRationalForm(node: ExpressionNode): RationalPolyForm = when (node) {
        is NumberLiteral -> RationalPolyForm(Polynomial.constant(node.value), Polynomial.ONE, emptyList())
        is Constant -> {
            if (FunctionRegistry.isConstant(node.name)) throw UnsupportedOperation("Трансцендентная константа")
            RationalPolyForm(Polynomial.variable(node.name.lowercase()), Polynomial.ONE, emptyList())
        }
        is GroupExpression -> toRationalForm(node.expression)
        is UnaryExpression -> when (node.operator) {
            UnaryOperator.PLUS -> toRationalForm(node.operand)
            UnaryOperator.MINUS -> toRationalForm(node.operand).let { it.copy(numerator = -it.numerator) }
            UnaryOperator.SQUARE_ROOT -> throw UnsupportedOperation("Радикалы в полиноме не поддерживаются")
        }
        is BinaryExpression -> {
            val l = toRationalForm(node.left)
            val r = toRationalForm(node.right)
            when (node.operator) {
                BinaryOperator.ADD -> RationalPolyForm(
                    numerator = l.numerator * r.denominator + r.numerator * l.denominator,
                    denominator = l.denominator * r.denominator,
                    restrictions = l.restrictions + r.restrictions
                )
                BinaryOperator.SUBTRACT -> RationalPolyForm(
                    numerator = l.numerator * r.denominator - r.numerator * l.denominator,
                    denominator = l.denominator * r.denominator,
                    restrictions = l.restrictions + r.restrictions
                )
                BinaryOperator.MULTIPLY -> RationalPolyForm(
                    numerator = l.numerator * r.numerator,
                    denominator = l.denominator * r.denominator,
                    restrictions = l.restrictions + r.restrictions
                )
                BinaryOperator.DIVIDE -> {
                    if (r.numerator.isZero) throw DivisionByZero(node.sourceRange)
                    RationalPolyForm(
                        numerator = l.numerator * r.denominator,
                        denominator = l.denominator * r.numerator,
                        restrictions = l.restrictions + r.restrictions + r.numerator
                    )
                }
                BinaryOperator.POWER -> {
                    val expVal = r.numerator.constantValue?.takeIf { r.denominator.constantValue == Rational.ONE }
                        ?: throw UnsupportedOperation("Степень должна быть целым числом")
                    if (!expVal.isInteger() || abs(expVal.numerator.toLong()) > 6L) {
                        throw UnsupportedOperation("Слишком сложная степень")
                    }
                    val n = expVal.numerator.toInt()
                    when {
                        n == 0 -> RationalPolyForm(Polynomial.ONE, Polynomial.ONE, l.restrictions)
                        n > 0 -> RationalPolyForm(
                            numerator = powPoly(l.numerator, n),
                            denominator = powPoly(l.denominator, n),
                            restrictions = l.restrictions
                        )
                        else -> {
                            if (l.numerator.isZero) throw DivisionByZero(node.sourceRange)
                            val pos = -n
                            RationalPolyForm(
                                numerator = powPoly(l.denominator, pos),
                                denominator = powPoly(l.numerator, pos),
                                restrictions = l.restrictions + l.numerator
                            )
                        }
                    }
                }
            }
        }
        else -> throw UnsupportedOperation("Операция не поддерживается в рациональном уравнении")
    }

    private fun powPoly(poly: Polynomial, exp: Int): Polynomial {
        val budget = CalculationBudgetScope.currentOrNull()
        var acc = Polynomial.ONE
        repeat(exp) {
            budget?.check()
            acc *= poly
        }
        return acc
    }

    private fun solveRationalEquation(
        source: String,
        left: ExpressionNode,
        right: ExpressionNode,
        variable: String?
    ): EquationSolveResult? {
        val leftForm = toRationalForm(left)
        val rightForm = toRationalForm(right)
        val combinedNum = leftForm.numerator * rightForm.denominator - rightForm.numerator * leftForm.denominator
        val allRestrictions = (leftForm.restrictions + rightForm.restrictions)
            .filter { it.degree > 0 }
            .distinct()

        if (combinedNum.isZero && allRestrictions.isNotEmpty()) {
            throw UnsupportedOperation("Тождество вида 0/g(x) = 0 требует анализа области определения")
        }
        val polySolve = solvePolynomials(source, combinedNum, Polynomial.ZERO, variable)
        val activeVar = polySolve.variable ?: return polySolve
        val activeVars = allRestrictions.flatMapTo(mutableSetOf()) { it.variables } + activeVar
        if (polySolve.availableVariables.size > 1) {
            val varRestrictions = allRestrictions
                .filter { it.variables.size > 1 }
                .map { "ОДЗ: ${formatPrettyPolynomial(it)} ≠ 0" }
            val singleVarRestrictions = activeVars.flatMap { v ->
                formatDenominatorRestrictions(allRestrictions.filter { it.variables == setOf(v) }, v)
            }
            return polySolve.copy(
                domainRestrictions = (polySolve.domainRestrictions + singleVarRestrictions + varRestrictions).distinct()
            )
        }
        val restrictionStrings = formatDenominatorRestrictions(allRestrictions, activeVar)
        val ratBaseSteps = buildList {
            if (restrictionStrings.isNotEmpty()) {
                add(SolutionStep("ОДЗ (знаменатель ≠ 0)", restrictionStrings.joinToString("; ")))
            }
            add(SolutionStep("Числитель разности дробей", "${formatPrettyPolynomial(combinedNum)} = 0"))
            addAll(polySolve.steps.drop(1))
        }

        val rawSet = polySolve.solutions
        if (rawSet !is EquationSolutionSet.Roots) {
            return polySolve.copy(domainRestrictions = restrictionStrings, steps = ratBaseSteps)
        }

        val validRoots = rawSet.roots.filter { root ->
            when (root) {
                is EquationRoot.Exact -> allRestrictions.none { rPoly -> rPoly.evaluate(mapOf(activeVar to root.value)) == Rational.ZERO }
                is EquationRoot.Approximate -> allRestrictions.none { rPoly -> abs(evaluatePolyDouble(rPoly, activeVar, root.value)) < 1e-10 }
            }
        }

        if (validRoots.isEmpty()) {
            return EquationSolveResult(
                source, activeVar, combinedNum,
                EquationSolutionSet.NoSolutions,
                polySolve.factorizedForm,
                restrictionStrings,
                steps = ratBaseSteps + SolutionStep("Проверка ОДЗ", "Корни не входят в ОДЗ ⇒ решений нет")
            )
        }
        val summaryOverride = if (validRoots.size == rawSet.roots.size) rawSet.formattedSummary else null
        val finalRatSteps = if (validRoots.size < rawSet.roots.size) {
            ratBaseSteps + SolutionStep("С учётом ОДЗ", EquationSolveResult.formatRootList(activeVar, validRoots))
        } else {
            ratBaseSteps
        }
        return EquationSolveResult(
            source, activeVar, combinedNum,
            EquationSolutionSet.Roots(activeVar, validRoots, rawSet.discriminant, summaryOverride),
            polySolve.factorizedForm,
            restrictionStrings,
            steps = finalRatSteps
        )
    }

    private fun formatDenominatorRestrictions(restrictions: List<Polynomial>, variable: String): List<String> {
        val excluded = linkedSetOf<String>()
        restrictions.forEach { poly ->
            if (poly.degree == 1) {
                val b = poly.coefficient(variable, 1)
                val c = poly.coefficient(variable, 0)
                if (b != Rational.ZERO) excluded += (-c / b).toString()
            } else if (poly.degree == 2) {
                val solved = runCatching { solvePolynomials("", poly, Polynomial.ZERO, variable).solutions }.getOrNull()
                if (solved is EquationSolutionSet.Roots) {
                    solved.roots.forEach { r ->
                        when (r) {
                            is EquationRoot.Exact -> excluded += r.value.toString()
                            is EquationRoot.Approximate -> excluded += r.exactForm
                        }
                    }
                }
            }
        }
        return excluded.map { "ОДЗ: $variable ≠ ${it.replace('-', '−')}" }
    }

    private fun evaluatePolyDouble(poly: Polynomial, variable: String, x: Double): Double {
        var total = 0.0
        for ((monomial, coeff) in poly.terms) {
            val power = monomial.powers[variable] ?: 0
            total += coeff.toDoubleChecked() * x.pow(power)
        }
        return total
    }

    private val trigFunctionNames = setOf("sin", "cos", "tan", "cot", "sec", "csc")

    private data class LinearTrigForm(val coefficient: Rational, val call: FunctionCall, val offset: Rational)

    private data class TrigConstant(val rational: Rational?, val exact: ExactRadicalSum?, val approx: Double)

    private data class TrigFamily(
        val baseExact: ExactRadicalSum?,
        val baseDeg: Rational?,
        val baseApprox: Double,
        val periodPi: Rational?,
        val periodDeg: Rational?,
        val periodApprox: Double
    )

    private data class TrigFamilyOut(
        val x0: Double,
        val x0Exact: ExactRadicalSum?,
        val x0Deg: Rational?,
        val isExact: Boolean,
        val baseText: String,
        val periodText: String
    )

    private fun safeRatDouble(r: Rational): Double? =
        runCatching { r.toDoubleChecked() }.getOrNull()?.takeIf { it.isFinite() }

    private fun safeSumDouble(sum: ExactRadicalSum): Double? =
        runCatching { sum.toDoubleChecked() }.getOrNull()?.takeIf { it.isFinite() }

    private fun constRational(node: ExpressionNode): Rational? {
        if (collectVariables(node).isNotEmpty()) return null
        val poly = runCatching { Polynomial.fromAst(node) }.getOrNull() ?: return null
        return poly.constantValue
    }

    private fun matchLinearTrigForm(node: ExpressionNode, variable: String): LinearTrigForm? {
        return when (node) {
        is FunctionCall ->
            if (node.name in trigFunctionNames && node.arguments.size == 1 &&
                collectVariables(node.arguments.single()) == setOf(variable)
            ) LinearTrigForm(Rational.ONE, node, Rational.ZERO) else null
        is GroupExpression -> matchLinearTrigForm(node.expression, variable)
        is UnaryExpression -> when (node.operator) {
            UnaryOperator.PLUS -> matchLinearTrigForm(node.operand, variable)
            UnaryOperator.MINUS -> matchLinearTrigForm(node.operand, variable)
                ?.let { LinearTrigForm(-it.coefficient, it.call, -it.offset) }
            UnaryOperator.SQUARE_ROOT -> null
        }
        is BinaryExpression -> when (node.operator) {
            BinaryOperator.ADD, BinaryOperator.SUBTRACT -> {
                val negate = node.operator == BinaryOperator.SUBTRACT
                val leftForm = matchLinearTrigForm(node.left, variable)
                if (leftForm != null) {
                    val other = constRational(node.right)?.let { if (negate) -it else it } ?: return null
                    LinearTrigForm(leftForm.coefficient, leftForm.call, leftForm.offset + other)
                } else {
                    val rightForm = matchLinearTrigForm(node.right, variable)
                        ?.let { if (negate) LinearTrigForm(-it.coefficient, it.call, -it.offset) else it }
                        ?: return null
                    val other = constRational(node.left) ?: return null
                    LinearTrigForm(rightForm.coefficient, rightForm.call, rightForm.offset + other)
                }
            }
            BinaryOperator.MULTIPLY -> {
                val leftConst = constRational(node.left)
                if (leftConst != null && leftConst.numerator.signum() != 0) {
                    matchLinearTrigForm(node.right, variable)
                        ?.let { LinearTrigForm(leftConst * it.coefficient, it.call, leftConst * it.offset) }
                } else {
                    val rightConst = constRational(node.right)
                    if (rightConst == null || rightConst.numerator.signum() == 0) return null
                    matchLinearTrigForm(node.left, variable)
                        ?.let { LinearTrigForm(rightConst * it.coefficient, it.call, rightConst * it.offset) }
                }
            }
            BinaryOperator.DIVIDE -> {
                val divisor = constRational(node.right) ?: return null
                if (divisor.numerator.signum() == 0) return null
                matchLinearTrigForm(node.left, variable)
                    ?.let { LinearTrigForm(it.coefficient / divisor, it.call, it.offset / divisor) }
            }
            BinaryOperator.POWER -> null
        }
        else -> null
        }
    }

    private fun isTrigBothSidesForm(left: ExpressionNode, right: ExpressionNode, variable: String): Boolean {
        val lf = matchLinearTrigForm(left, variable) ?: return false
        val rf = matchLinearTrigForm(right, variable) ?: return false
        if (lf.call.name != rf.call.name) return false
        val lp = runCatching { Polynomial.fromAst(lf.call.arguments.single()) }.getOrNull() ?: return false
        val rp = runCatching { Polynomial.fromAst(rf.call.arguments.single()) }.getOrNull() ?: return false
        return lp == rp
    }

    private fun isTrigEquationForm(fnNode: ExpressionNode, constNode: ExpressionNode, variable: String): Boolean {
        val form = matchLinearTrigForm(fnNode, variable) ?: return false
        if (form.coefficient.numerator.signum() == 0) return false
        return collectVariables(constNode).isEmpty()
    }

    private fun trigConstantOf(node: ExpressionNode, angleMode: AngleMode): TrigConstant? {
        val exact = ExactTrigMath.evaluateNodeExactOrNull(node, angleMode)
        val approx = when {
            exact != null -> safeSumDouble(exact)
            else -> runCatching { asDouble(NumericExpressionEngine.evaluateTreeValue(node, angleMode)) }.getOrNull()
        }?.takeIf { it.isFinite() } ?: return null
        val rational = exact?.asPureRational() ?: runCatching {
            (NumericExpressionEngine.evaluateTreeValue(node, angleMode) as? NumericValue.Exact)?.value
        }.getOrNull()
        return TrigConstant(rational, exact, approx)
    }

    private fun scaleShiftTrigConstant(raw: TrigConstant, scale: Rational, offset: Rational): TrigConstant? {
        if (scale.numerator.signum() == 0) return null
        val inverse = Rational.ONE / scale
        val offsetDouble = safeRatDouble(offset) ?: return null
        val scaleDouble = safeRatDouble(scale) ?: return null
        val rational = raw.rational?.let { (it - offset) * inverse }
        val exact = raw.exact?.let { sum ->
            runCatching {
                (sum + ExactRadicalSum.ofRational(-offset)).timesOrNull(ExactRadicalSum.ofRational(inverse))
            }.getOrNull()
        }
        return TrigConstant(rational, exact, (raw.approx - offsetDouble) / scaleDouble)
    }

    private fun reciprocalTrigConstant(raw: TrigConstant): TrigConstant? {
        if (raw.approx == 0.0) return null
        val rational = raw.rational?.let { Rational.ONE / it }
        val exact = raw.exact?.let { ExactRadicalSum.ONE.dividedByOrNull(it) }
        return TrigConstant(rational, exact, 1.0 / raw.approx)
    }

    private fun trigConstantText(c: TrigConstant): String = when {
        c.exact != null -> c.exact.format()
        c.rational != null -> fmtRat(c.rational)
        else -> NumericExpressionEngine.formatApproximation(c.approx, 6)
    }

    private fun formatPiPeriodRational(coeff: Rational): String {
        val absC = coeff.abs()
        return when {
            absC.denominator == java.math.BigInteger.ONE ->
                if (absC.numerator == java.math.BigInteger.ONE) "π" else "${absC.numerator}π"
            absC.numerator == java.math.BigInteger.ONE -> "π/${absC.denominator}"
            else -> "${absC.numerator}π/${absC.denominator}"
        }
    }

    private fun formatDegPeriodRational(coeff: Rational): String {
        val absC = coeff.abs()
        return if (absC.denominator == java.math.BigInteger.ONE) "${absC.numerator}°" else "${absC.numerator}/${absC.denominator}°"
    }

    private fun combineFamilyParts(baseText: String, periodText: String): String =
        if (baseText.isEmpty() || baseText == "0") periodText else "$baseText + $periodText"

    private fun buildExactRadFamilies(baseName: String, step: Int): List<TrigFamily>? {
        fun family(stepValue: Int, periodPi: Rational): TrigFamily {
            val base = if (stepValue == 0) ExactRadicalSum.ZERO
            else ExactRadicalSum.ofPi(Rational.of(stepValue.toLong()) / Rational.of(12))
            val approxPeriod = safeRatDouble(periodPi)?.let { it * kotlin.math.PI } ?: 0.0
            return TrigFamily(base, null, stepValue * kotlin.math.PI / 12.0, periodPi, null, approxPeriod)
        }
        return when (baseName) {
            "sin" -> when {
                step == 0 -> listOf(family(0, Rational.ONE))
                kotlin.math.abs(step) == 6 -> listOf(family(step, Rational.of(2)))
                else -> listOf(family(step, Rational.of(2)), family(12 - step, Rational.of(2)))
            }
            "cos" -> when {
                step == 0 -> listOf(family(0, Rational.of(2)))
                step == 12 -> listOf(family(12, Rational.of(2)))
                step == 6 -> listOf(family(6, Rational.ONE))
                else -> listOf(family(step, Rational.of(2)), family(-step, Rational.of(2)))
            }
            "tan" -> listOf(family(step, Rational.ONE))
            "cot" -> listOf(family(step, Rational.ONE))
            else -> null
        }
    }

    private fun buildExactDegFamilies(baseName: String, step: Int): List<TrigFamily>? {
        fun family(stepValue: Int, period: Rational): TrigFamily =
            TrigFamily(null, Rational.of(stepValue.toLong() * 15), stepValue * 15.0, null, period,
                safeRatDouble(period) ?: 0.0)
        return when (baseName) {
            "sin" -> when {
                step == 0 -> listOf(family(0, Rational.of(180)))
                kotlin.math.abs(step) == 6 -> listOf(family(step, Rational.of(360)))
                else -> listOf(family(step, Rational.of(360)), family(12 - step, Rational.of(360)))
            }
            "cos" -> when {
                step == 0 -> listOf(family(0, Rational.of(360)))
                step == 12 -> listOf(family(12, Rational.of(360)))
                step == 6 -> listOf(family(6, Rational.of(180)))
                else -> listOf(family(step, Rational.of(360)), family(-step, Rational.of(360)))
            }
            "tan" -> listOf(family(step, Rational.of(180)))
            "cot" -> listOf(family(step, Rational.of(180)))
            else -> null
        }
    }

    private fun buildApproximateFamilies(baseName: String, theta: Double, angleMode: AngleMode): List<TrigFamily> {
        val twoPi = 2.0 * kotlin.math.PI
        val thetaDeg = theta * 180.0 / kotlin.math.PI
        return when (baseName) {
            "sin" -> if (angleMode == AngleMode.RAD) {
                listOf(TrigFamily(null, null, theta, null, null, twoPi), TrigFamily(null, null, kotlin.math.PI - theta, null, null, twoPi))
            } else {
                listOf(TrigFamily(null, null, thetaDeg, null, null, 360.0), TrigFamily(null, null, 180.0 - thetaDeg, null, null, 360.0))
            }
            "cos" -> if (angleMode == AngleMode.RAD) {
                listOf(TrigFamily(null, null, theta, null, null, twoPi), TrigFamily(null, null, -theta, null, null, twoPi))
            } else {
                listOf(TrigFamily(null, null, thetaDeg, null, null, 360.0), TrigFamily(null, null, -thetaDeg, null, null, 360.0))
            }
            "tan" -> if (angleMode == AngleMode.RAD) {
                listOf(TrigFamily(null, null, theta, null, null, kotlin.math.PI))
            } else {
                listOf(TrigFamily(null, null, thetaDeg, null, null, 180.0))
            }
            "cot" -> if (angleMode == AngleMode.RAD) {
                listOf(TrigFamily(null, null, theta, null, null, kotlin.math.PI))
            } else {
                listOf(TrigFamily(null, null, thetaDeg, null, null, 180.0))
            }
            else -> emptyList()
        }
    }

    private fun solveTrigFunctionToConstant(
        source: String,
        left: ExpressionNode,
        right: ExpressionNode,
        variable: String,
        angleMode: AngleMode
    ): EquationSolveResult? {
        val leftForm = matchLinearTrigForm(left, variable) ?: return null
        if (leftForm.coefficient.numerator.signum() == 0) return null
        val rightForm = matchLinearTrigForm(right, variable)

        val fn: FunctionCall
        val constant: TrigConstant
        var isolationStep: SolutionStep? = null
        if (rightForm == null) {
            fn = leftForm.call
            val raw = trigConstantOf(right, angleMode) ?: return null
            constant = scaleShiftTrigConstant(raw, leftForm.coefficient, leftForm.offset) ?: return null
        } else {
            if (rightForm.call.name != leftForm.call.name) return null
            // сравниваем аргументы структурно по полиному — data-class equality включает sourceRange
            val leftArgPoly = runCatching { Polynomial.fromAst(leftForm.call.arguments.single()) }.getOrNull()
            val rightArgPoly = runCatching { Polynomial.fromAst(rightForm.call.arguments.single()) }.getOrNull()
            if (leftArgPoly == null || rightArgPoly == null || leftArgPoly != rightArgPoly) return null
            fn = leftForm.call
            val denominator = leftForm.coefficient - rightForm.coefficient
            if (denominator.numerator.signum() == 0) {
                return if (leftForm.offset == rightForm.offset) {
                    EquationSolveResult(
                        source, variable, null, EquationSolutionSet.InfiniteSolutions(variable),
                        steps = listOf(
                            SolutionStep("Тождество", "Обе части равны — уравнение выполняется при всех значениях $variable"),
                            SolutionStep("Ответ", "Бесконечно много решений")
                        )
                    )
                } else {
                    EquationSolveResult(
                        source, variable, null, EquationSolutionSet.NoSolutions,
                        steps = listOf(
                            SolutionStep("Противоречие", "${fmtRat(leftForm.offset)} = ${fmtRat(rightForm.offset)} не выполняется"),
                            SolutionStep("Ответ", "Решений нет")
                        )
                    )
                }
            }
            val value = (rightForm.offset - leftForm.offset) / denominator
            constant = TrigConstant(value, null, safeRatDouble(value) ?: return null)
        }
        if (!constant.approx.isFinite()) return null

        val baseName: String
        val effective: TrigConstant
        when (fn.name) {
            "sin", "cos", "tan", "cot" -> {
                baseName = fn.name
                effective = constant
            }
            "sec", "csc" -> {
                baseName = if (fn.name == "sec") "cos" else "sin"
                val reciprocal = reciprocalTrigConstant(constant)
                if (reciprocal == null) {
                    return EquationSolveResult(
                        source, variable, null, EquationSolutionSet.NoSolutions,
                        steps = listOf(
                            SolutionStep("Область значений", "Значения ${fn.name} по модулю не меньше 1 — нулём быть не может"),
                            SolutionStep("Ответ", "Решений нет")
                        )
                    )
                }
                effective = reciprocal
            }
            else -> return null
        }
        if ((baseName == "sin" || baseName == "cos") && kotlin.math.abs(effective.approx) > 1.0 + 1e-9) {
            return EquationSolveResult(
                source, variable, null, EquationSolutionSet.NoSolutions,
                steps = listOf(
                    SolutionStep("Область значений", if (baseName == "sin") "Значения sin по модулю не превышают 1" else "Значения cos по модулю не превышают 1"),
                    SolutionStep("Проверка", "Правая часть ≈ ${NumericExpressionEngine.formatApproximation(effective.approx, 4)}"),
                    SolutionStep("Ответ", "Решений нет")
                )
            )
        }

        val step: Int? = when {
            effective.rational != null -> ExactTrigMath.inverseStepOrNull(baseName, ExactRadicalSum.ofRational(effective.rational))
            effective.exact != null -> ExactTrigMath.inverseStepOrNull(baseName, effective.exact)
            else -> null
        }
        val thetaApprox = when (baseName) {
            "sin" -> kotlin.math.asin(effective.approx.coerceIn(-1.0, 1.0))
            "cos" -> kotlin.math.acos(effective.approx.coerceIn(-1.0, 1.0))
            "tan" -> kotlin.math.atan(effective.approx)
            "cot" -> {
                val inv = if (effective.approx == 0.0) Double.POSITIVE_INFINITY else 1.0 / effective.approx
                kotlin.math.atan(inv).let { if (it <= 0.0) it + kotlin.math.PI else it }
            }
            else -> return null
        }

        val families = when {
            step != null && angleMode == AngleMode.RAD -> buildExactRadFamilies(baseName, step)
            step != null && angleMode == AngleMode.DEG -> buildExactDegFamilies(baseName, step)
            else -> buildApproximateFamilies(baseName, thetaApprox, angleMode)
        } ?: return null

        val argAst = fn.arguments.single()
        val argPoly = runCatching { Polynomial.fromAst(argAst) }.getOrNull() ?: return null
        if (argPoly.degree != 1) return null
        val argA = argPoly.coefficient(variable, 1)
        val argB = argPoly.coefficient(variable, 0)
        if (argA.numerator.signum() == 0) return null
        val argADouble = safeRatDouble(argA) ?: return null
        val argBDouble = safeRatDouble(argB)
        val inverseScale = Rational.ONE / argA
        val argText = formatPrettyPolynomial(argPoly)
        val trivialArgument = argA == Rational.ONE && argB == Rational.ZERO

        if (isolationStep == null && (leftForm.coefficient != Rational.ONE || leftForm.offset != Rational.ZERO)) {
            isolationStep = SolutionStep(
                "Изоляция функции",
                "${fn.name}($argText) = ${trigConstantText(constant)}"
            )
        }

        val familyOuts = mutableListOf<TrigFamilyOut>()
        for (family in families) {
            val x0Exact: ExactRadicalSum? = family.baseExact?.let { base ->
                runCatching {
                    (base + ExactRadicalSum.ofRational(-argB)).timesOrNull(ExactRadicalSum.ofRational(inverseScale))
                }.getOrNull()?.takeIf { safeSumDouble(it) != null }
            }
            val x0Deg: Rational? = family.baseDeg?.let { (it - argB) * inverseScale }
            val x0Approx = (family.baseApprox - (argBDouble ?: return null)) / argADouble
            if (family.baseExact != null || family.baseDeg != null) {
                val periodCoeff = if (angleMode == AngleMode.RAD) {
                    ((family.periodPi ?: return null) * inverseScale).abs()
                } else {
                    ((family.periodDeg ?: return null) * inverseScale).abs()
                }
                val periodText = if (angleMode == AngleMode.RAD) "k·${formatPiPeriodRational(periodCoeff)}" else "k·${formatDegPeriodRational(periodCoeff)}"
                val baseText = when {
                    x0Exact != null -> x0Exact.format()
                    x0Deg != null -> "${fmtRat(x0Deg)}°"
                    else -> "≈ ${NumericExpressionEngine.formatApproximation(x0Approx, 6)}"
                }
                val cleanBase = if (baseText == "0" || baseText == "0°") "" else baseText
                familyOuts.add(TrigFamilyOut(x0Approx, x0Exact, x0Deg, true, cleanBase, periodText))
            } else {
                val baseText = "≈ ${NumericExpressionEngine.formatApproximation(x0Approx, 6)}"
                familyOuts.add(TrigFamilyOut(x0Approx, null, null, false, baseText,
                    "k·${NumericExpressionEngine.formatApproximation(family.periodApprox / argADouble, 6)}"))
            }
        }
        if (familyOuts.isEmpty()) return null

        val symmetric = familyOuts.size == 2 && familyOuts[0].isExact && familyOuts[1].isExact &&
            kotlin.math.abs(familyOuts[0].x0 + familyOuts[1].x0) < 1e-9
        val familyTexts = familyOuts.map { combineFamilyParts(it.baseText, it.periodText) }
        val summaryText = if (symmetric) {
            val primary = if (familyOuts[0].x0 >= 0) familyOuts[0] else familyOuts[1]
            val magnitudeText = when {
                primary.x0Exact != null -> {
                    val positive = if ((safeSumDouble(primary.x0Exact) ?: 0.0) < 0) -primary.x0Exact else primary.x0Exact
                    positive.format()
                }
                primary.x0Deg != null -> "${fmtRat(primary.x0Deg.abs())}°"
                else -> primary.baseText.removePrefix("≈ ")
            }
            combineFamilyParts("±$magnitudeText", primary.periodText)
        } else {
            familyTexts.joinToString("; ")
        }
        val formattedSummary = "$summaryText (k ∈ ℤ)"

        val roots = familyOuts.mapIndexed { index, out -> EquationRoot.Approximate(out.x0, familyTexts[index]) }

        val steps = mutableListOf<SolutionStep>()
        isolationStep?.let { steps.add(it) }
        if (!trivialArgument) {
            val uPeriodText = when {
                families[0].periodPi != null -> "k·${formatPiPeriodRational(families[0].periodPi!!)}"
                families[0].periodDeg != null -> "k·${formatDegPeriodRational(families[0].periodDeg!!)}"
                else -> "k·${NumericExpressionEngine.formatApproximation(families[0].periodApprox, 6)}"
            }
            val uParts = families.map { family ->
                val uBase = when {
                    family.baseExact != null -> family.baseExact.format()
                    family.baseDeg != null -> "${fmtRat(family.baseDeg)}°"
                    else -> "≈ ${NumericExpressionEngine.formatApproximation(family.baseApprox, 6)}"
                }
                combineFamilyParts(uBase, uPeriodText)
            }
            steps.add(SolutionStep("Общий вид решений", uParts.joinToString("; ") { "$argText = $it" }))
            steps.add(SolutionStep("Выражение переменной", "$variable = (u − ${fmtRat(argB)}) / ${fmtRat(argA)}"))
        }
        steps.add(SolutionStep("Ответ", formattedSummary))

        return EquationSolveResult(
            source, variable, null,
            EquationSolutionSet.Roots(variable, roots, formattedSummary = formattedSummary),
            domainRestrictions = emptyList(),
            steps = steps
        )
    }

    private fun canAnalyzeTranscendental(left: ExpressionNode, right: ExpressionNode, variable: String): Boolean {
        val l = unwrapGroup(left)
        val r = unwrapGroup(right)
        if (isTrigEquationForm(l, r, variable) || isTrigEquationForm(r, l, variable)) return true
        return isExponentialEq(l, r, variable) || isExponentialEq(r, l, variable) ||
            isSingleLogEq(l, r, variable) || isSingleLogEq(r, l, variable) ||
            isSameBaseLogEq(l, r, variable) || isDoubleExpEq(l, r, variable)
    }

    private fun solveTranscendentalEquation(
        source: String,
        left: ExpressionNode,
        right: ExpressionNode,
        variable: String,
        angleMode: AngleMode
    ): EquationSolveResult? {
        val l = unwrapGroup(left)
        val r = unwrapGroup(right)

        // 1. a^(poly) = c (or c = a^(poly))
        if (isExponentialEq(l, r, variable)) return solveBasePowerToConstant(source, l as BinaryExpression, r, variable)
        if (isExponentialEq(r, l, variable)) return solveBasePowerToConstant(source, r as BinaryExpression, l, variable)

        // 2. a^(poly1) = b^(poly2)
        if (isDoubleExpEq(l, r, variable)) {
            return solveDoubleExp(source, l as BinaryExpression, r as BinaryExpression, variable)
        }

        // 3. log_a(poly) = c or ln(poly) = c or log(poly) = c
        if (isSingleLogEq(l, r, variable)) return solveSingleLogToConstant(source, l as FunctionCall, r, variable)
        if (isSingleLogEq(r, l, variable)) return solveSingleLogToConstant(source, r as FunctionCall, l, variable)

        // 4. log_a(poly1) = log_a(poly2) or ln(poly1) = ln(poly2)
        if (isSameBaseLogEq(l, r, variable)) {
            return solveEqualLogs(source, l as FunctionCall, r as FunctionCall, variable)
        }

        // 5. sin/cos/tan/cot/sec/csc(a*x + b) = c — параметрические семейства корней
        if (isTrigEquationForm(l, r, variable) || isTrigEquationForm(r, l, variable) ||
            isTrigBothSidesForm(l, r, variable)
        ) return solveTrigFunctionToConstant(source, l, r, variable, angleMode)
        return null
    }

    private fun isExponentialEq(powNode: ExpressionNode, constNode: ExpressionNode, variable: String): Boolean =
        powNode is BinaryExpression && powNode.operator == BinaryOperator.POWER &&
            collectVariables(powNode.left).isEmpty() &&
            collectVariables(constNode).isEmpty() &&
            collectVariables(powNode.right) == setOf(variable)

    private fun isDoubleExpEq(l: ExpressionNode, r: ExpressionNode, variable: String): Boolean =
        l is BinaryExpression && l.operator == BinaryOperator.POWER &&
            r is BinaryExpression && r.operator == BinaryOperator.POWER &&
            collectVariables(l.left).isEmpty() && collectVariables(r.left).isEmpty() &&
            (collectVariables(l.right) + collectVariables(r.right)) == setOf(variable)

    private fun isSingleLogEq(fnNode: ExpressionNode, constNode: ExpressionNode, variable: String): Boolean =
        fnNode is FunctionCall && fnNode.name in setOf("ln", "log", "log10") &&
            collectVariables(constNode).isEmpty() &&
            (fnNode.arguments.size == 1 && collectVariables(fnNode.arguments[0]) == setOf(variable) ||
                fnNode.arguments.size == 2 && collectVariables(fnNode.arguments[0]).isEmpty() && collectVariables(fnNode.arguments[1]) == setOf(variable))

    private fun isSameBaseLogEq(l: ExpressionNode, r: ExpressionNode, variable: String): Boolean =
        l is FunctionCall && r is FunctionCall && l.name == r.name && l.name in setOf("ln", "log", "log10") &&
            l.arguments.size == r.arguments.size &&
            (collectVariables(l.arguments.last()) + collectVariables(r.arguments.last())) == setOf(variable) &&
            (l.arguments.size == 1 || (collectVariables(l.arguments[0]).isEmpty() && collectVariables(r.arguments[0]).isEmpty()))

    private fun solveBasePowerToConstant(
        source: String,
        powExpr: BinaryExpression,
        constExpr: ExpressionNode,
        variable: String
    ): EquationSolveResult? {
        val expPoly = runCatching { Polynomial.fromAst(powExpr.right) }.getOrNull() ?: return null
        if (expPoly.degree !in 1..2) return null
        val baseVal = runCatching { NumericExpressionEngine.evaluateTreeValue(powExpr.left, AngleMode.RAD) }.getOrNull() ?: return null
        val targetVal = runCatching { NumericExpressionEngine.evaluateTreeValue(constExpr, AngleMode.RAD) }.getOrNull() ?: return null
        val bDouble = asDouble(baseVal) ?: return null
        val cDouble = asDouble(targetVal) ?: return null
        if (bDouble <= 0.0 || bDouble == 1.0) return null
        if (cDouble <= 0.0) {
            return EquationSolveResult(source, variable, null, EquationSolutionSet.NoSolutions)
        }
        if (baseVal is NumericValue.Exact && targetVal is NumericValue.Exact) {
            val exactLog = RadicalMath.exactRationalLog(baseVal.value, targetVal.value)
            if (exactLog != null) {
                val inner = solvePolynomials(source, expPoly, Polynomial.constant(exactLog), variable)
                val prefixSteps = listOf(
                    SolutionStep("Сравнение оснований", "${formatPrettyPolynomial(expPoly)} = ${fmtRat(exactLog)}")
                )
                return inner.copy(steps = prefixSteps + inner.steps.drop(1))
            }
        }
        val rhsApprox = ln(cDouble) / ln(bDouble)
        if (expPoly.degree == 1) {
            val k = expPoly.coefficient(variable, 1).toDoubleChecked()
            val b = expPoly.coefficient(variable, 0).toDoubleChecked()
            val root = (rhsApprox - b) / k
            val exactForm = "log(${formatConst(bDouble)};${formatConst(cDouble)})"
            val str = if (k == 1.0 && b == 0.0) exactForm else NumericExpressionEngine.formatApproximation(root, 6)
            return EquationSolveResult(
                source, variable, null,
                EquationSolutionSet.Roots(variable, listOf(EquationRoot.Approximate(root, str))),
                steps = listOf(
                    SolutionStep("Логарифмирование", "${formatPrettyPolynomial(expPoly)} = $exactForm"),
                    SolutionStep("Ответ", "$variable = $str")
                )
            )
        }
        return null
    }

    private fun solveDoubleExp(
        source: String,
        l: BinaryExpression,
        r: BinaryExpression,
        variable: String
    ): EquationSolveResult? {
        val poly1 = runCatching { Polynomial.fromAst(l.right) }.getOrNull() ?: return null
        val poly2 = runCatching { Polynomial.fromAst(r.right) }.getOrNull() ?: return null
        val b1 = runCatching { NumericExpressionEngine.evaluateTreeValue(l.left, AngleMode.RAD) }.getOrNull() ?: return null
        val b2 = runCatching { NumericExpressionEngine.evaluateTreeValue(r.left, AngleMode.RAD) }.getOrNull() ?: return null
        val d1 = asDouble(b1) ?: return null
        val d2 = asDouble(b2) ?: return null
        if (d1 <= 0.0 || d1 == 1.0 || d2 <= 0.0 || d2 == 1.0) return null
        if (b1 is NumericValue.Exact && b2 is NumericValue.Exact) {
            val ratio = RadicalMath.exactRationalLog(b2.value, b1.value)
            if (ratio != null) {
                // b1 = b2^ratio => ratio * poly1 = poly2
                return solvePolynomials(source, poly1 * Polynomial.constant(ratio), poly2, variable)
            }
            val rev = RadicalMath.exactRationalLog(b1.value, b2.value)
            if (rev != null) {
                return solvePolynomials(source, poly1, poly2 * Polynomial.constant(rev), variable)
            }
        }
        return null
    }

    private fun solveSingleLogToConstant(
        source: String,
        logFn: FunctionCall,
        constExpr: ExpressionNode,
        variable: String
    ): EquationSolveResult? {
        val argAst = logFn.arguments.last()
        val argPoly = runCatching { Polynomial.fromAst(argAst) }.getOrNull() ?: return null
        if (argPoly.degree !in 1..2) return null

        val baseVal: NumericValue = when {
            logFn.name == "ln" -> NumericValue.Approximate(kotlin.math.E)
            logFn.arguments.size == 1 -> NumericValue.Exact(Rational.of(10))
            else -> runCatching { NumericExpressionEngine.evaluateTreeValue(logFn.arguments[0], AngleMode.RAD) }.getOrNull() ?: return null
        }
        val bDouble = asDouble(baseVal) ?: return null
        if (bDouble <= 0.0 || bDouble == 1.0) return null

        val expVal = runCatching { NumericExpressionEngine.evaluateTreeValue(constExpr, AngleMode.RAD) }.getOrNull() ?: return null
        val cDouble = asDouble(expVal) ?: return null

        val restriction = if (argPoly.degree == 1) {
            val k = argPoly.coefficient(variable, 1)
            val b = argPoly.coefficient(variable, 0)
            val bound = (-b / k).toString().replace('-', '−')
            if (k.numerator.signum() > 0) listOf("ОДЗ: $variable > $bound") else listOf("ОДЗ: $variable < $bound")
        } else emptyList()

        if (baseVal is NumericValue.Exact && expVal is NumericValue.Exact) {
            val rhsRat = RadicalMath.exactRationalPower(baseVal.value, expVal.value)
            if (rhsRat != null && rhsRat.numerator.signum() > 0) {
                val inner = solvePolynomials(source, argPoly, Polynomial.constant(rhsRat), variable)
                val logSteps = buildList {
                    if (restriction.isNotEmpty()) add(SolutionStep("ОДЗ", restriction.joinToString("; ")))
                    add(SolutionStep("Потенцирование", "${formatPrettyPolynomial(argPoly)} = ${fmtRat(rhsRat)}"))
                    addAll(inner.steps.drop(1))
                }
                return inner.copy(domainRestrictions = restriction, steps = logSteps)
            }
        }
        if (argPoly.degree == 1) {
            val target = bDouble.pow(cDouble)
            val k = argPoly.coefficient(variable, 1).toDoubleChecked()
            val b = argPoly.coefficient(variable, 0).toDoubleChecked()
            val root = (target - b) / k
            if (k * root + b <= 0.0) {
                return EquationSolveResult(source, variable, null, EquationSolutionSet.NoSolutions, domainRestrictions = restriction)
            }
            val approxText = NumericExpressionEngine.formatApproximation(root, 6)
            return EquationSolveResult(
                source, variable, null,
                EquationSolutionSet.Roots(variable, listOf(EquationRoot.Approximate(root, approxText))),
                domainRestrictions = restriction,
                steps = buildList {
                    if (restriction.isNotEmpty()) add(SolutionStep("ОДЗ", restriction.joinToString("; ")))
                    add(SolutionStep("Потенцирование", "${formatPrettyPolynomial(argPoly)} = ${formatConst(bDouble)}^${formatConst(cDouble)}"))
                    add(SolutionStep("Ответ", "$variable = $approxText"))
                }
            )
        }
        return null
    }

    private fun solveEqualLogs(
        source: String,
        l: FunctionCall,
        r: FunctionCall,
        variable: String
    ): EquationSolveResult? {
        if (l.arguments.size == 2) {
            val b1 = runCatching { NumericExpressionEngine.evaluateTreeValue(l.arguments[0], AngleMode.RAD) }.getOrNull()?.let(::asDouble) ?: return null
            val b2 = runCatching { NumericExpressionEngine.evaluateTreeValue(r.arguments[0], AngleMode.RAD) }.getOrNull()?.let(::asDouble) ?: return null
            if (abs(b1 - b2) > 1e-12 || b1 <= 0.0 || b1 == 1.0) return null
        }
        val p1 = runCatching { Polynomial.fromAst(l.arguments.last()) }.getOrNull() ?: return null
        val p2 = runCatching { Polynomial.fromAst(r.arguments.last()) }.getOrNull() ?: return null
        val raw = solvePolynomials(source, p1, p2, variable)
        val rawSet = raw.solutions as? EquationSolutionSet.Roots ?: return raw
        val valid = rawSet.roots.filter { root ->
            val v = when (root) {
                is EquationRoot.Exact -> root.value.toDoubleChecked()
                is EquationRoot.Approximate -> root.value
            }
            evaluatePolyDouble(p1, variable, v) > 1e-11 && evaluatePolyDouble(p2, variable, v) > 1e-11
        }
        return if (valid.isEmpty()) {
            EquationSolveResult(source, variable, raw.normalizedPolynomial, EquationSolutionSet.NoSolutions, domainRestrictions = listOf("ОДЗ: аргументы log > 0"))
        } else {
            EquationSolveResult(source, variable, raw.normalizedPolynomial, EquationSolutionSet.Roots(variable, valid), domainRestrictions = listOf("ОДЗ: аргументы log > 0"))
        }
    }

    private fun asDouble(v: NumericValue): Double? = when (v) {
        is NumericValue.Exact -> runCatching { v.value.toDoubleChecked() }.getOrNull()
        is NumericValue.Approximate -> v.value
    }

    private fun formatConst(v: Double): String = NumericExpressionEngine.formatApproximation(v, 6)

    private fun unwrapGroup(node: ExpressionNode): ExpressionNode =
        if (node is GroupExpression) unwrapGroup(node.expression) else node

    private fun containsImaginaryUnit(node: ExpressionNode): Boolean = when (node) {
        is Constant -> node.name.equals("i", ignoreCase = true)
        is GroupExpression -> containsImaginaryUnit(node.expression)
        is UnaryExpression -> containsImaginaryUnit(node.operand)
        is PostfixExpression -> containsImaginaryUnit(node.operand)
        is BinaryExpression -> containsImaginaryUnit(node.left) || containsImaginaryUnit(node.right)
        is FunctionCall -> node.arguments.any(::containsImaginaryUnit)
        else -> false
    }

    private data class ComplexLinearForm(
        val coeffs: Map<String, ComplexRational>,
        val constant: ComplexRational
    ) {
        val isConstant: Boolean get() = coeffs.isEmpty()

        operator fun unaryMinus() = ComplexLinearForm(
            coeffs = coeffs.mapValues { -it.value },
            constant = -constant
        )

        operator fun plus(other: ComplexLinearForm): ComplexLinearForm {
            val merged = coeffs.toMutableMap()
            other.coeffs.forEach { (k, v) ->
                val sum = (merged[k] ?: ComplexRational.ZERO) + v
                if (sum == ComplexRational.ZERO) merged.remove(k) else merged[k] = sum
            }
            return ComplexLinearForm(merged, constant + other.constant)
        }

        operator fun minus(other: ComplexLinearForm) = this + (-other)

        fun scale(factor: ComplexRational): ComplexLinearForm =
            if (factor == ComplexRational.ZERO) ComplexLinearForm(emptyMap(), ComplexRational.ZERO)
            else ComplexLinearForm(
                coeffs = coeffs.mapValues { it.value * factor }.filterValues { it != ComplexRational.ZERO },
                constant = constant * factor
            )

        fun divide(divisor: ComplexRational): ComplexLinearForm =
            ComplexLinearForm(
                coeffs = coeffs.mapValues { it.value / divisor }.filterValues { it != ComplexRational.ZERO },
                constant = constant / divisor
            )
    }

    private fun toComplexLinear(node: ExpressionNode): ComplexLinearForm = when (node) {
        is NumberLiteral -> ComplexLinearForm(emptyMap(), ComplexRational(node.value, Rational.ZERO))
        is Constant -> when {
            node.name.equals("i", ignoreCase = true) -> ComplexLinearForm(emptyMap(), ComplexRational.I)
            FunctionRegistry.isConstant(node.name) ->
                throw UnsupportedOperation("Константа ${node.name} в символьном уравнении с i не поддерживается", node.sourceRange)
            else -> ComplexLinearForm(mapOf(node.name.lowercase() to ComplexRational.ONE), ComplexRational.ZERO)
        }
        is GroupExpression -> toComplexLinear(node.expression)
        is UnaryExpression -> when (node.operator) {
            UnaryOperator.PLUS -> toComplexLinear(node.operand)
            UnaryOperator.MINUS -> -toComplexLinear(node.operand)
            UnaryOperator.SQUARE_ROOT -> throw UnsupportedOperation("Радикалы в комплексном линейном уравнении", node.sourceRange)
        }
        is BinaryExpression -> {
            val l = toComplexLinear(node.left)
            val r = toComplexLinear(node.right)
            when (node.operator) {
                BinaryOperator.ADD -> l + r
                BinaryOperator.SUBTRACT -> l - r
                BinaryOperator.MULTIPLY -> when {
                    l.isConstant -> r.scale(l.constant)
                    r.isConstant -> l.scale(r.constant)
                    else -> throw UnsupportedOperation("Нелинейное произведение переменных в уравнении с i", node.sourceRange)
                }
                BinaryOperator.DIVIDE -> {
                    if (!r.isConstant || r.constant == ComplexRational.ZERO) {
                        throw UnsupportedOperation("Деление на переменную в уравнении с i не поддерживается", node.sourceRange)
                    }
                    l.divide(r.constant)
                }
                BinaryOperator.POWER -> {
                    if (!l.isConstant || !r.isConstant || r.constant.im != Rational.ZERO || !r.constant.re.isInteger()) {
                        throw UnsupportedOperation("Нелинейная степень в уравнении с i", node.sourceRange)
                    }
                    ComplexLinearForm(emptyMap(), l.constant.pow(r.constant.re.numerator.toInt()))
                }
            }
        }
        else -> throw UnsupportedOperation("Операция в уравнении с i не поддерживается")
    }

    private fun canValidateComplexEquation(parsed: ParsedEquation, variableHint: String?): Boolean {
        val linearOk = runCatching {
            val l = toComplexLinear(parsed.left)
            val r = toComplexLinear(parsed.right)
            val diff = l - r
            val vars = orderedVariables(diff.coeffs.keys)
            vars.isNotEmpty() && (variableHint == null || variableHint.lowercase() in vars)
        }.getOrDefault(false)
        if (linearOk) return true
        return solveDirectComplexIsolation(parsed.original, parsed.left, parsed.right, variableHint) != null
    }

    private fun trySolveComplexEquation(
        source: String,
        left: ExpressionNode,
        right: ExpressionNode,
        preferredHint: String?
    ): EquationSolveResult? {
        val linearAttempt = runCatching {
            val diff = toComplexLinear(left) - toComplexLinear(right)
            val vars = orderedVariables(diff.coeffs.keys)
            if (vars.isEmpty()) {
                return EquationSolveResult(
                    original = source,
                    variable = preferredHint,
                    normalizedPolynomial = null,
                    solutions = if (diff.constant == ComplexRational.ZERO) {
                        EquationSolutionSet.InfiniteSolutions(preferredHint)
                    } else {
                        EquationSolutionSet.NoSolutions
                    }
                )
            }
            val target = preferredHint ?: vars.first()
            val cTarget = diff.coeffs[target] ?: return null
            val summary = formatComplexLinearEquation(target, diff, cTarget, vars)
            val alternates = linkedMapOf<String, String>()
            for (altVar in vars) {
                if (altVar == target) continue
                val cAlt = diff.coeffs[altVar] ?: continue
                alternates[altVar] = formatComplexLinearEquation(altVar, diff, cAlt, vars)
            }
            EquationSolveResult(
                original = source,
                variable = target,
                normalizedPolynomial = null,
                solutions = EquationSolutionSet.Roots(
                    variable = target,
                    roots = emptyList(),
                    formattedSummary = summary
                ),
                availableVariables = vars,
                alternateVariableSolutions = alternates
            )
        }.getOrNull()
        if (linearAttempt != null) return linearAttempt

        return solveDirectComplexIsolation(source, left, right, preferredHint)
    }

    private fun solveDirectComplexIsolation(
        source: String,
        left: ExpressionNode,
        right: ExpressionNode,
        preferredHint: String?
    ): EquationSolveResult? {
        val lUnwrapped = unwrapGroup(left)
        val rUnwrapped = unwrapGroup(right)
        val (varSide, exprSide) = when {
            lUnwrapped is Constant && !FunctionRegistry.isConstant(lUnwrapped.name) && collectVariables(rUnwrapped).isEmpty() ->
                lUnwrapped.name.lowercase() to rUnwrapped
            rUnwrapped is Constant && !FunctionRegistry.isConstant(rUnwrapped.name) && collectVariables(lUnwrapped).isEmpty() ->
                rUnwrapped.name.lowercase() to lUnwrapped
            else -> return null
        }
        if (preferredHint != null && preferredHint != varSide) return null
        val eval = ComplexExpressionEngine.evaluate(exprSide, AngleMode.RAD)
        val valueText = when (eval) {
            is MathResult.ComplexResult -> eval.algebraic
            is MathResult.ExactScalar -> eval.value
            is MathResult.ApproximateScalar -> eval.formatted
            else -> return null
        }
        return EquationSolveResult(
            original = source,
            variable = varSide,
            normalizedPolynomial = null,
            solutions = EquationSolutionSet.Roots(
                variable = varSide,
                roots = emptyList(),
                formattedSummary = "$varSide = $valueText"
            ),
            availableVariables = listOf(varSide)
        )
    }

    private fun formatComplexLinearEquation(
        target: String,
        diff: ComplexLinearForm,
        targetCoeff: ComplexRational,
        orderedVars: List<String>
    ): String {
        val parts = mutableListOf<Pair<Boolean, String>>()
        for (v in orderedVars) {
            if (v == target) continue
            val raw = diff.coeffs[v] ?: continue
            val k = (-raw) / targetCoeff
            if (k == ComplexRational.ZERO) continue
            parts += formatComplexCoeffTerm(k, v)
        }
        val constVal = (-diff.constant) / targetCoeff
        if (constVal != ComplexRational.ZERO || parts.isEmpty()) {
            val constText = constVal.format()
            if (parts.isEmpty()) {
                return "$target = $constText"
            }
            if (constVal.re.numerator.signum() < 0 && constVal.im == Rational.ZERO) {
                parts += true to constVal.re.abs().toString()
            } else if (constVal.re == Rational.ZERO && constVal.im.numerator.signum() < 0) {
                parts += true to (-constVal).format()
            } else {
                parts += false to constText
            }
        }
        val rhs = buildString {
            parts.forEachIndexed { idx, (isNeg, body) ->
                when {
                    idx == 0 && isNeg -> append("−").append(body)
                    idx == 0 -> append(body)
                    isNeg -> append(" − ").append(body)
                    else -> append(" + ").append(body)
                }
            }
        }
        return "$target = $rhs"
    }

    private fun formatComplexCoeffTerm(k: ComplexRational, varName: String): Pair<Boolean, String> {
        if (k.im == Rational.ZERO) {
            val neg = k.re.numerator.signum() < 0
            val absR = k.re.abs()
            val text = when {
                absR == Rational.ONE -> varName
                !absR.isInteger() -> "$absR·$varName"
                else -> "$absR$varName"
            }
            return neg to text
        }
        if (k.re == Rational.ZERO) {
            val neg = k.im.numerator.signum() < 0
            val absIm = k.im.abs()
            val text = when {
                absIm == Rational.ONE -> "i$varName"
                !absIm.isInteger() -> "($absIm)i·$varName"
                else -> "${absIm}i$varName"
            }
            return neg to text
        }
        return false to "(${k.format()})$varName"
    }

    private fun fmtRat(r: Rational): String = r.toString().replace('-', '−')

    private fun fmtRatParen(r: Rational): String {
        val text = fmtRat(r)
        return if (r.numerator.signum() < 0 || !r.isInteger()) "($text)" else text
    }

    private fun collectVariables(node: ExpressionNode): Set<String> = when (node) {
        is NumberLiteral -> emptySet()
        is Constant -> if (FunctionRegistry.isConstant(node.name)) emptySet() else setOf(node.name.lowercase())
        is GroupExpression -> collectVariables(node.expression)
        is UnaryExpression -> collectVariables(node.operand)
        is PostfixExpression -> collectVariables(node.operand)
        is BinaryExpression -> collectVariables(node.left) + collectVariables(node.right)
        is FunctionCall -> node.arguments.flatMapTo(linkedSetOf(), ::collectVariables)
    }
}
