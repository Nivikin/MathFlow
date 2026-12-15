package com.mathflow.app.engine

import java.math.BigInteger
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sqrt
internal fun EquationSolver.solvePolynomialsImpl(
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
    if (variable != null && variables.any { it != variable }) throw UnsupportedOperation(
        EngineStrings.t("Уравнение содержит переменные кроме $variable", "Equation contains variables other than $variable")
    )
    if (polynomial.isZero) return EquationSolveResult(
        source, variable, polynomial, EquationSolutionSet.InfiniteSolutions(variable),
        steps = listOf(
            SolutionStep(EngineStrings.t("Нормальная форма", "Standard form"), "0 = 0"),
            SolutionStep(EngineStrings.t("Вывод", "Conclusion"), EngineStrings.t("Тождество: бесконечно много решений", "Identity: infinitely many solutions"))
        )
    )
    if (polynomial.degree == 0) return EquationSolveResult(
        source, variable, polynomial, EquationSolutionSet.NoSolutions,
        steps = listOf(
            SolutionStep(EngineStrings.t("Нормальная форма", "Standard form"), "${fmtRat(polynomial.constantValue ?: Rational.ZERO)} = 0"),
            SolutionStep(EngineStrings.t("Вывод", "Conclusion"), EngineStrings.t("Противоречие: решений нет", "Contradiction: no solutions"))
        )
    )
    if (variable == null) throw IllegalStateException(EngineStrings.t("Переменная не определена", "Variable is undefined"))
    if (polynomial.degree == 3) {
        return solveCubic(source, polynomial, variable)
    }
    if (polynomial.degree == 4 && isBiquadratic(polynomial, variable)) {
        return solveBiquadratic(source, polynomial, variable)
    }
    if (polynomial.degree > 2) {
        val parsedEq = runCatching { EquationParser.parse(source) }.getOrNull()
        if (parsedEq != null) {
            solveNumericalEquation(source, parsedEq.left, parsedEq.right, variable, AngleMode.RAD)?.let { return it }
        }
        throw UnsupportedOperation(
            EngineStrings.t(
                "Поддерживаются линейные, квадратные, кубические, биквадратные и численные уравнения",
                "Linear, quadratic, cubic, biquadratic, and numerical equations are supported"
            )
        )
    }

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
            add(SolutionStep(EngineStrings.t("Нормальная форма", "Standard form"), normalFormula))
            if (b != Rational.ONE || c != Rational.ZERO) {
                add(SolutionStep(EngineStrings.t("Разделение слагаемых", "Isolating terms"), "$linTerm = ${fmtRat(-c)}"))
            }
            add(SolutionStep(EngineStrings.t("Ответ", "Answer"), "$variable = ${fmtRat(root)}"))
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
                SolutionStep(EngineStrings.t("Нормальная форма", "Standard form"), normalFormula),
                SolutionStep(EngineStrings.t("Дискриминант", "Discriminant"), discFormula),
                SolutionStep(EngineStrings.t("Оценка", "Analysis"), EngineStrings.t("D < 0 ⇒ корни комплексные", "D < 0 ⇒ complex roots")),
                SolutionStep(EngineStrings.t("Корни", "Roots"), complexSummary)
            )
        )
    }
    val exactSqrt = Factorizer.exactSquareRoot(discriminant)
    val roots: List<EquationRoot>
    var formattedSummary: String? = null
    val rootSteps = mutableListOf(
        SolutionStep(EngineStrings.t("Нормальная форма", "Standard form"), normalFormula),
        SolutionStep(EngineStrings.t("Дискриминант", "Discriminant"), discFormula)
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
            rootSteps += SolutionStep(EngineStrings.t("Корень дискриминанта", "Square root of discriminant"), "√D = ${fmtRat(exactSqrt)}")
        }
        rootSteps += SolutionStep(EngineStrings.t("Корни", "Roots"), EquationSolveResult.formatRootList(variable, roots))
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
        rootSteps += SolutionStep(EngineStrings.t("Упрощение радикала", "Radical simplification"), "√D = ${radRaw.format(includeSign = false)}")
        rootSteps += SolutionStep(EngineStrings.t("Корни", "Roots"), formattedSummary)
    }
    return EquationSolveResult(
        source, variable, polynomial,
        EquationSolutionSet.Roots(variable, roots, discriminant, formattedSummary),
        factored,
        steps = rootSteps
    )
}

internal fun EquationSolver.isBiquadratic(polynomial: Polynomial, variable: String): Boolean {
    if (polynomial.degree != 4) return false
    return polynomial.coefficient(variable, 3) == Rational.ZERO &&
        polynomial.coefficient(variable, 1) == Rational.ZERO
}

/** Analytical cubic solver: Rational Root deflation + Cardano / Viète depressed cubic. */
internal fun EquationSolver.solveCubic(source: String, polynomial: Polynomial, variable: String): EquationSolveResult {
    val a = polynomial.coefficient(variable, 3)
    val b = polynomial.coefficient(variable, 2)
    val c = polynomial.coefficient(variable, 1)
    val d = polynomial.coefficient(variable, 0)
    val normalFormula = "${formatPrettyPolynomial(polynomial)} = 0"
    val steps = mutableListOf(SolutionStep(EngineStrings.t("Нормальная форма", "Standard form"), normalFormula))

    // 1. Try exact rational root via Rational Root Theorem (for clean integer-scaled coefficients)
    val rationalRoot = findRationalCubicRoot(a, b, c, d)
    if (rationalRoot != null) {
        // Synthetic division by (x - r): a x^2 + (b + a*r) x + (c + b*r + a*r^2)
        val qA = a
        val qB = b + a * rationalRoot
        val qC = c + qB * rationalRoot
        val shift = if (rationalRoot.numerator.signum() < 0) "($variable + ${fmtRat(rationalRoot.abs())})" else "($variable − ${fmtRat(rationalRoot)})"
        val xPoly = Polynomial.variable(variable)
        val quadPoly = Polynomial.constant(qA) * xPoly * xPoly + Polynomial.constant(qB) * xPoly + Polynomial.constant(qC)
        val rootFmt = fmtRat(rationalRoot)
        val quadFmt = formatPrettyPolynomial(quadPoly)
        steps += SolutionStep(
            EngineStrings.t("Рациональный корень", "Rational root"),
            EngineStrings.t(
                "$variable₁ = $rootFmt, разложение: $shift·($quadFmt) = 0",
                "$variable₁ = $rootFmt, factored: $shift·($quadFmt) = 0"
            )
        )
        val disc = qB * qB - Rational.of(4) * qA * qC
        val denom = Rational.of(2) * qA
        val collected = mutableListOf<EquationRoot>(EquationRoot.Exact(rationalRoot))
        if (disc.numerator.signum() >= 0) {
            val exactSqrt = Factorizer.exactSquareRoot(disc)
            if (exactSqrt != null) {
                val r2 = (-qB - exactSqrt) / denom
                val r3 = (-qB + exactSqrt) / denom
                collected += EquationRoot.Exact(r2)
                collected += EquationRoot.Exact(r3)
            } else {
                val radRaw = RadicalMath.simplifySquareRootOfRational(disc, allowImaginary = false)
                val radCoeff = (radRaw.coefficient / denom).abs()
                val normRad = radRaw.copy(coefficient = radCoeff)
                val ratPart = -qB / denom
                val pD = ratPart.toDoubleChecked()
                val delta = normRad.toDoubleApprox()
                collected += EquationRoot.Approximate(pD - delta, RadicalMath.formatShiftedRadical(ratPart, -radCoeff, normRad.radicand, false))
                collected += EquationRoot.Approximate(pD + delta, RadicalMath.formatShiftedRadical(ratPart, radCoeff, normRad.radicand, false))
            }
            val merged = mergeCubicRoots(collected)
            val summary = EquationSolveResult.formatRootList(variable, merged)
            steps += SolutionStep(EngineStrings.t("Корни кубического уравнения", "Roots of cubic equation"), summary)
            return EquationSolveResult(
                original = source,
                variable = variable,
                normalizedPolynomial = polynomial,
                solutions = EquationSolutionSet.Roots(variable, merged, disc),
                steps = steps
            )
        } else {
            val ratPart = -qB / denom
            val sqrtNeg = RadicalMath.simplifySquareRootOfRational(disc, allowImaginary = true)
            val normRad = sqrtNeg.copy(coefficient = (sqrtNeg.coefficient / denom).abs())
            val complexPair = RadicalMath.formatConjugateQuadratic(ratPart, normRad)
            steps += SolutionStep(
                EngineStrings.t("Квадратный множитель (D < 0)", "Quadratic factor (D < 0)"),
                EngineStrings.t("Комплексные корни: $variable = $complexPair", "Complex roots: $variable = $complexPair")
            )
            steps += SolutionStep(EngineStrings.t("Вещественный корень", "Real root"), "$variable = $rootFmt")
            return EquationSolveResult(
                original = source,
                variable = variable,
                normalizedPolynomial = polynomial,
                solutions = EquationSolutionSet.Roots(
                    variable = variable,
                    roots = listOf(EquationRoot.Exact(rationalRoot)),
                    discriminant = disc,
                    formattedSummary = EngineStrings.t(
                        "$variable₁ = $rootFmt (комплексные: $complexPair)",
                        "$variable₁ = $rootFmt (complex: $complexPair)"
                    )
                ),
                steps = steps
            )
        }
    }

    // 2. General Cardano / Viète formula via depressed cubic t^3 + p*t + q = 0
    val aD = a.toDoubleChecked()
    val bD = b.toDoubleChecked()
    val cD = c.toDoubleChecked()
    val dD = d.toDoubleChecked()
    val shiftD = bD / (3.0 * aD)
    val p = (3.0 * aD * cD - bD * bD) / (3.0 * aD * aD)
    val q = (2.0 * bD * bD * bD - 9.0 * aD * bD * cD + 27.0 * aD * aD * dD) / (27.0 * aD * aD * aD)
    val delta = (q * 0.5) * (q * 0.5) + (p / 3.0) * (p / 3.0) * (p / 3.0)
    steps += SolutionStep(
        EngineStrings.t("Приведённая форма Кардано", "Depressed cubic (Cardano's form)"),
        "t³ + (${NumericExpressionEngine.formatApproximation(p, 6)})t + (${NumericExpressionEngine.formatApproximation(q, 6)}) = 0,  Δ = ${NumericExpressionEngine.formatApproximation(delta, 6)}"
    )

    fun refineCubic(x0: Double): Double {
        var x = x0
        repeat(6) {
            val fx = ((aD * x + bD) * x + cD) * x + dD
            val dfx = (3.0 * aD * x + 2.0 * bD) * x + cD
            if (abs(dfx) < 1e-14) return x
            val next = x - fx / dfx
            if (!next.isFinite()) return x
            x = next
        }
        return if (abs(x) < 1e-11) 0.0 else x
    }

    val realRootsDouble = when {
        delta > 1e-12 -> {
            val s = sqrt(delta)
            val u = kotlin.math.cbrt(-q * 0.5 + s)
            val v = kotlin.math.cbrt(-q * 0.5 - s)
            listOf(refineCubic(u + v - shiftD))
        }
        delta < -1e-12 -> {
            val r = 2.0 * sqrt(-p / 3.0)
            val cosArg = ((-q * 0.5) / sqrt(-(p / 3.0) * (p / 3.0) * (p / 3.0))).coerceIn(-1.0, 1.0)
            val phi = kotlin.math.acos(cosArg)
            listOf(
                refineCubic(r * kotlin.math.cos(phi / 3.0) - shiftD),
                refineCubic(r * kotlin.math.cos((phi + 2.0 * kotlin.math.PI) / 3.0) - shiftD),
                refineCubic(r * kotlin.math.cos((phi + 4.0 * kotlin.math.PI) / 3.0) - shiftD)
            ).sorted()
        }
        else -> {
            val u = kotlin.math.cbrt(-q * 0.5)
            listOf(refineCubic(2.0 * u - shiftD), refineCubic(-u - shiftD)).sorted()
        }
    }

    val deduped = mutableListOf<Double>()
    for (rv in realRootsDouble) {
        if (deduped.none { abs(it - rv) < 1e-6 }) deduped += rv
    }
    val roots = deduped.map { rv ->
        val approxTxt = NumericExpressionEngine.formatApproximation(rv, 6).replace('-', '−')
        EquationRoot.Approximate(rv, approxTxt)
    }
    val summary = if (roots.size == 1) {
        "$variable ≈ ${NumericExpressionEngine.formatApproximation(deduped.single(), 6).replace('-', '−')}"
    } else {
        deduped.mapIndexed { idx, rv ->
            val sub = when (idx + 1) { 1 -> "₁"; 2 -> "₂"; 3 -> "₃"; else -> "${idx + 1}" }
            "$variable$sub ≈ ${NumericExpressionEngine.formatApproximation(rv, 6).replace('-', '−')}"
        }.joinToString(", ")
    }
    steps += SolutionStep(EngineStrings.t("Вещественные корни", "Real roots"), summary)
    return EquationSolveResult(
        original = source,
        variable = variable,
        normalizedPolynomial = polynomial,
        solutions = EquationSolutionSet.Roots(variable, roots, formattedSummary = summary),
        steps = steps
    )
}

private fun EquationSolver.findRationalCubicRoot(a: Rational, b: Rational, c: Rational, d: Rational): Rational? {
    if (d == Rational.ZERO) return Rational.ZERO
    // Clear denominators
    val commonDen = lcmBig(lcmBig(a.denominator, b.denominator), lcmBig(c.denominator, d.denominator))
    if (commonDen.bitLength() > 30) return null
    val aI = (a.numerator * (commonDen / a.denominator)).abs()
    val dI = (d.numerator * (commonDen / d.denominator)).abs()
    if (aI.bitLength() > 18 || dI.bitLength() > 18) return null
    val aLong = aI.toLong()
    val dLong = dI.toLong()
    val pDivs = smallDivisors(dLong)
    val qDivs = smallDivisors(aLong)
    val tested = HashSet<Rational>()
    for (p in pDivs) {
        for (q in qDivs) {
            for (sign in intArrayOf(1, -1)) {
                val cand = Rational.of(BigInteger.valueOf(sign * p), BigInteger.valueOf(q))
                if (!tested.add(cand)) continue
                val value = ((a * cand + b) * cand + c) * cand + d
                if (value == Rational.ZERO) return cand
            }
        }
    }
    return null
}

private fun EquationSolver.smallDivisors(n: Long): List<Long> {
    val out = mutableListOf<Long>()
    val limit = kotlin.math.sqrt(n.toDouble()).toLong().coerceAtMost(100_000L)
    var i = 1L
    while (i <= limit && out.size < 48) {
        if (n % i == 0L) {
            out += i
            if (i != n / i) out += n / i
        }
        i++
    }
    return out
}

private fun EquationSolver.lcmBig(a: BigInteger, b: BigInteger): BigInteger {
    if (a == BigInteger.ZERO || b == BigInteger.ZERO) return BigInteger.ONE
    return a.divide(a.gcd(b)).multiply(b).abs()
}

private fun EquationSolver.mergeCubicRoots(roots: List<EquationRoot>): List<EquationRoot> {
    val sorted = roots.sortedBy {
        when (it) {
            is EquationRoot.Exact -> it.value.toDoubleChecked()
            is EquationRoot.Approximate -> it.value
        }
    }
    val merged = mutableListOf<EquationRoot>()
    for (r in sorted) {
        val prev = merged.lastOrNull()
        if (prev is EquationRoot.Exact && r is EquationRoot.Exact && prev.value == r.value) {
            merged[merged.lastIndex] = prev.copy(multiplicity = prev.multiplicity + r.multiplicity)
        } else {
            merged += r
        }
    }
    return merged
}


internal fun EquationSolver.orderedVariables(variables: Set<String>): List<String> =
    variables.sortedWith(compareBy<String> {
        when (it) {
            "y" -> 0
            "x" -> 1
            "z" -> 2
            else -> 3
        }
    }.thenBy { it })

internal fun EquationSolver.pickMultivariableTarget(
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

internal fun EquationSolver.solveMultivariablePolynomial(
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
        ?: throw UnsupportedOperation(
            EngineStrings.t("Степень по выбранной переменной выше поддерживаемой", "Degree in the selected variable exceeds supported limit")
        )

    val primarySolved = solveForSingleMultivariableTarget(source, polynomial, target)
        ?: throw UnsupportedOperation(
            EngineStrings.t("Не удалось выразить переменную $target аналитически", "Could not solve analytically for variable $target")
        )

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
        add(SolutionStep(EngineStrings.t("Нормальная форма", "Standard form"), "${formatPrettyPolynomial(polynomial)} = 0"))
        if (restrictions.isNotEmpty()) {
            add(SolutionStep(EngineStrings.t("ОДЗ", "Domain"), restrictions.joinToString("; ")))
        }
        add(SolutionStep(EngineStrings.t("Выражение для $target", "Expression for $target"), primarySolved.first))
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

private fun EquationSolver.solveForSingleMultivariableTarget(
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
            val denPretty = formatPrettyPolynomial(den)
            "$target = $numText / $denText" to listOf(EngineStrings.t("ОДЗ: $denPretty ≠ 0", "Domain: $denPretty ≠ 0"))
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
            val denPretty = formatPrettyPolynomial(den)
            return "$target = ±√($numText / $denText)" to listOf(EngineStrings.t("ОДЗ: $denPretty ≠ 0", "Domain: $denPretty ≠ 0"))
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

internal fun EquationSolver.formatPrettyPolynomialImpl(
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

private fun EquationSolver.formatPrettyMonomial(monomial: Monomial): String =
    monomial.powers.toSortedMap().entries.joinToString("·") { (name, exp) ->
        if (exp == 1) name else "$name${toUnicodeSuperscript(exp)}"
    }

private fun EquationSolver.toUnicodeSuperscript(n: Int): String = n.toString().map { ch ->
    when (ch) {
        '0' -> '⁰'; '1' -> '¹'; '2' -> '²'; '3' -> '³'; '4' -> '⁴'
        '5' -> '⁵'; '6' -> '⁶'; '7' -> '⁷'; '8' -> '⁸'; '9' -> '⁹'
        else -> ch
    }
}.joinToString("")

internal fun EquationSolver.solveBiquadratic(source: String, polynomial: Polynomial, variable: String): EquationSolveResult {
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
    val tStep = SolutionStep(
        EngineStrings.t("Замена переменной", "Variable substitution"),
        "t = $variable² ≥ 0 ⇒ ${formatPrettyPolynomial(tPoly)} = 0"
    )
    val discStep = SolutionStep(EngineStrings.t("Дискриминант по t", "Discriminant in t"), "D = ${fmtRat(disc)}")
    if (disc.numerator.signum() < 0) {
        val sqrtNeg = RadicalMath.simplifySquareRootOfRational(disc, allowImaginary = true)
        val imagCoeff = (sqrtNeg.coefficient / denom).abs()
        val realPart = -b / denom
        val summary = "$variable² = ${RadicalMath.formatConjugateQuadratic(realPart, sqrtNeg.copy(coefficient = imagCoeff))}"
        return EquationSolveResult(
            source, variable, polynomial,
            EquationSolutionSet.NoRealSolutions(
                variable, disc, emptyList(),
                EngineStrings.t("Действительных корней нет ($summary)", "No real roots ($summary)")
            ),
            steps = listOf(
                SolutionStep(EngineStrings.t("Нормальная форма", "Standard form"), biNormal),
                tStep,
                discStep,
                SolutionStep(EngineStrings.t("Вывод", "Conclusion"), EngineStrings.t("D < 0 ⇒ действительных корней нет", "D < 0 ⇒ no real roots"))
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
                SolutionStep(EngineStrings.t("Нормальная форма", "Standard form"), biNormal),
                tStep,
                discStep,
                SolutionStep(
                    EngineStrings.t("Обратная подстановка", "Back-substitution"),
                    complexSummary ?: EngineStrings.t("t < 0 ⇒ действительных корней нет", "t < 0 ⇒ no real roots")
                )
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
            SolutionStep(EngineStrings.t("Нормальная форма", "Standard form"), biNormal),
            tStep,
            discStep,
            SolutionStep(
                EngineStrings.t("Обратная подстановка", "Back-substitution"),
                summaryStr ?: EquationSolveResult.formatRootList(variable, sortedRoots)
            )
        )
    )
}

