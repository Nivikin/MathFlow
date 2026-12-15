package com.mathflow.app.engine

import java.math.BigInteger
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sqrt
internal data class RationalPolyForm(
    val numerator: Polynomial,
    val denominator: Polynomial,
    val restrictions: List<Polynomial>
)

internal fun EquationSolver.toRationalForm(node: ExpressionNode): RationalPolyForm = when (node) {
    is NumberLiteral -> RationalPolyForm(Polynomial.constant(node.value), Polynomial.ONE, emptyList())
    is Constant -> {
        if (FunctionRegistry.isConstant(node.name)) {
            throw UnsupportedOperation(EngineStrings.t("Трансцендентная константа", "Transcendental constant"))
        }
        RationalPolyForm(Polynomial.variable(node.name.lowercase()), Polynomial.ONE, emptyList())
    }
    is GroupExpression -> toRationalForm(node.expression)
    is UnaryExpression -> when (node.operator) {
        UnaryOperator.PLUS -> toRationalForm(node.operand)
        UnaryOperator.MINUS -> toRationalForm(node.operand).let { it.copy(numerator = -it.numerator) }
        UnaryOperator.SQUARE_ROOT -> throw UnsupportedOperation(
            EngineStrings.t("Радикалы в полиноме не поддерживаются", "Radicals are not supported in polynomials")
        )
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
                    ?: throw UnsupportedOperation(EngineStrings.t("Степень должна быть целым числом", "Exponent must be an integer"))
                if (!expVal.isInteger() || abs(expVal.numerator.toLong()) > 6L) {
                    throw UnsupportedOperation(EngineStrings.t("Слишком сложная степень", "Exponent is too complex"))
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
    else -> throw UnsupportedOperation(
        EngineStrings.t("Операция не поддерживается в рациональном уравнении", "Operation is not supported in a rational equation")
    )
}

private fun EquationSolver.powPoly(poly: Polynomial, exp: Int): Polynomial {
    val budget = CalculationBudgetScope.currentOrNull()
    var acc = Polynomial.ONE
    repeat(exp) {
        budget?.check()
        acc *= poly
    }
    return acc
}

internal fun EquationSolver.solveRationalEquation(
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
        throw UnsupportedOperation(
            EngineStrings.t(
                "Тождество вида 0/g(x) = 0 требует анализа области определения",
                "An identity of the form 0/g(x) = 0 requires domain analysis"
            )
        )
    }
    val polySolve = solvePolynomials(source, combinedNum, Polynomial.ZERO, variable)
    val activeVar = polySolve.variable ?: return polySolve
    val activeVars = allRestrictions.flatMapTo(mutableSetOf()) { it.variables } + activeVar
    if (polySolve.availableVariables.size > 1) {
        val varRestrictions = allRestrictions
            .filter { it.variables.size > 1 }
            .map {
                val polyStr = formatPrettyPolynomial(it)
                EngineStrings.t("ОДЗ: $polyStr ≠ 0", "Domain: $polyStr ≠ 0")
            }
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
            add(SolutionStep(EngineStrings.t("ОДЗ (знаменатель ≠ 0)", "Domain (denominator ≠ 0)"), restrictionStrings.joinToString("; ")))
        }
        add(SolutionStep(EngineStrings.t("Числитель разности дробей", "Numerator of the fraction difference"), "${formatPrettyPolynomial(combinedNum)} = 0"))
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
            steps = ratBaseSteps + SolutionStep(
                EngineStrings.t("Проверка ОДЗ", "Domain check"),
                EngineStrings.t("Корни не входят в ОДЗ ⇒ решений нет", "Roots are outside the domain ⇒ no solutions")
            )
        )
    }
    val summaryOverride = if (validRoots.size == rawSet.roots.size) rawSet.formattedSummary else null
    val finalRatSteps = if (validRoots.size < rawSet.roots.size) {
        ratBaseSteps + SolutionStep(
            EngineStrings.t("С учётом ОДЗ", "Applying domain restrictions"),
            EquationSolveResult.formatRootList(activeVar, validRoots)
        )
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

private fun EquationSolver.formatDenominatorRestrictions(restrictions: List<Polynomial>, variable: String): List<String> {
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
    return excluded.map {
        val valStr = it.replace('-', '−')
        EngineStrings.t("ОДЗ: $variable ≠ $valStr", "Domain: $variable ≠ $valStr")
    }
}

internal fun EquationSolver.evaluatePolyDouble(poly: Polynomial, variable: String, x: Double): Double {
    var total = 0.0
    for ((monomial, coeff) in poly.terms) {
        val power = monomial.powers[variable] ?: 0
        total += coeff.toDoubleChecked() * x.pow(power)
    }
    return total
}
