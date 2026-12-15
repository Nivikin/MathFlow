package com.mathflow.app.engine

import java.math.BigInteger
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sqrt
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

private fun EquationSolver.safeRatDouble(r: Rational): Double? =
    runCatching { r.toDoubleChecked() }.getOrNull()?.takeIf { it.isFinite() }

private fun EquationSolver.safeSumDouble(sum: ExactRadicalSum): Double? =
    runCatching { sum.toDoubleChecked() }.getOrNull()?.takeIf { it.isFinite() }

private fun EquationSolver.constRational(node: ExpressionNode): Rational? {
    if (collectVariables(node).isNotEmpty()) return null
    val poly = runCatching { Polynomial.fromAst(node) }.getOrNull() ?: return null
    return poly.constantValue
}

private fun EquationSolver.matchLinearTrigForm(node: ExpressionNode, variable: String): LinearTrigForm? {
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

private fun EquationSolver.isTrigBothSidesForm(left: ExpressionNode, right: ExpressionNode, variable: String): Boolean {
    val lf = matchLinearTrigForm(left, variable) ?: return false
    val rf = matchLinearTrigForm(right, variable) ?: return false
    if (lf.call.name != rf.call.name) return false
    val lp = runCatching { Polynomial.fromAst(lf.call.arguments.single()) }.getOrNull() ?: return false
    val rp = runCatching { Polynomial.fromAst(rf.call.arguments.single()) }.getOrNull() ?: return false
    return lp == rp
}

private fun EquationSolver.isTrigEquationForm(fnNode: ExpressionNode, constNode: ExpressionNode, variable: String): Boolean {
    val form = matchLinearTrigForm(fnNode, variable) ?: return false
    if (form.coefficient.numerator.signum() == 0) return false
    return collectVariables(constNode).isEmpty()
}

private fun EquationSolver.trigConstantOf(node: ExpressionNode, angleMode: AngleMode): TrigConstant? {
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

private fun EquationSolver.scaleShiftTrigConstant(raw: TrigConstant, scale: Rational, offset: Rational): TrigConstant? {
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

private fun EquationSolver.reciprocalTrigConstant(raw: TrigConstant): TrigConstant? {
    if (raw.approx == 0.0) return null
    val rational = raw.rational?.let { Rational.ONE / it }
    val exact = raw.exact?.let { ExactRadicalSum.ONE.dividedByOrNull(it) }
    return TrigConstant(rational, exact, 1.0 / raw.approx)
}

private fun EquationSolver.trigConstantText(c: TrigConstant): String = when {
    c.exact != null -> c.exact.format()
    c.rational != null -> fmtRat(c.rational)
    else -> NumericExpressionEngine.formatApproximation(c.approx, 6)
}

private fun EquationSolver.formatPiPeriodRational(coeff: Rational): String {
    val absC = coeff.abs()
    return when {
        absC.denominator == java.math.BigInteger.ONE ->
            if (absC.numerator == java.math.BigInteger.ONE) "π" else "${absC.numerator}π"
        absC.numerator == java.math.BigInteger.ONE -> "π/${absC.denominator}"
        else -> "${absC.numerator}π/${absC.denominator}"
    }
}

private fun EquationSolver.formatDegPeriodRational(coeff: Rational): String {
    val absC = coeff.abs()
    return if (absC.denominator == java.math.BigInteger.ONE) "${absC.numerator}°" else "${absC.numerator}/${absC.denominator}°"
}

private fun EquationSolver.combineFamilyParts(baseText: String, periodText: String): String =
    if (baseText.isEmpty() || baseText == "0") periodText else "$baseText + $periodText"

private fun EquationSolver.buildExactRadFamilies(baseName: String, step: Int): List<TrigFamily>? {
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

private fun EquationSolver.buildExactDegFamilies(baseName: String, step: Int): List<TrigFamily>? {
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

private fun EquationSolver.buildApproximateFamilies(baseName: String, theta: Double, angleMode: AngleMode): List<TrigFamily> {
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

private fun EquationSolver.solveTrigFunctionToConstant(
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
                        SolutionStep(
                            EngineStrings.t("Тождество", "Identity"),
                            EngineStrings.t(
                                "Обе части равны — уравнение выполняется при всех значениях $variable",
                                "Both sides are equal — equation holds for all values of $variable"
                            )
                        ),
                        SolutionStep(EngineStrings.t("Ответ", "Answer"), EngineStrings.t("Бесконечно много решений", "Infinitely many solutions"))
                    )
                )
            } else {
                val leftOff = fmtRat(leftForm.offset)
                val rightOff = fmtRat(rightForm.offset)
                EquationSolveResult(
                    source, variable, null, EquationSolutionSet.NoSolutions,
                    steps = listOf(
                        SolutionStep(
                            EngineStrings.t("Противоречие", "Contradiction"),
                            EngineStrings.t("$leftOff = $rightOff не выполняется", "$leftOff = $rightOff does not hold")
                        ),
                        SolutionStep(EngineStrings.t("Ответ", "Answer"), EngineStrings.t("Решений нет", "No solutions"))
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
                        SolutionStep(
                            EngineStrings.t("Область значений", "Range"),
                            EngineStrings.t(
                                "Значения ${fn.name} по модулю не меньше 1 — нулём быть не может",
                                "Values of ${fn.name} have magnitude at least 1 — cannot equal zero"
                            )
                        ),
                        SolutionStep(EngineStrings.t("Ответ", "Answer"), EngineStrings.t("Решений нет", "No solutions"))
                    )
                )
            }
            effective = reciprocal
        }
        else -> return null
    }
    if ((baseName == "sin" || baseName == "cos") && kotlin.math.abs(effective.approx) > 1.0 + 1e-9) {
        val rhsApproxStr = NumericExpressionEngine.formatApproximation(effective.approx, 4)
        return EquationSolveResult(
            source, variable, null, EquationSolutionSet.NoSolutions,
            steps = listOf(
                SolutionStep(
                    EngineStrings.t("Область значений", "Range"),
                    if (baseName == "sin") {
                        EngineStrings.t("Значения sin по модулю не превышают 1", "Values of sin have magnitude at most 1")
                    } else {
                        EngineStrings.t("Значения cos по модулю не превышают 1", "Values of cos have magnitude at most 1")
                    }
                ),
                SolutionStep(
                    EngineStrings.t("Проверка", "Check"),
                    EngineStrings.t("Правая часть ≈ $rhsApproxStr", "Right-hand side ≈ $rhsApproxStr")
                ),
                SolutionStep(EngineStrings.t("Ответ", "Answer"), EngineStrings.t("Решений нет", "No solutions"))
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
            EngineStrings.t("Изоляция функции", "Isolating the function"),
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
        steps.add(SolutionStep(EngineStrings.t("Общий вид решений", "General form of solutions"), uParts.joinToString("; ") { "$argText = $it" }))
        steps.add(SolutionStep(EngineStrings.t("Выражение переменной", "Solving for variable"), "$variable = (u − ${fmtRat(argB)}) / ${fmtRat(argA)}"))
    }
    steps.add(SolutionStep(EngineStrings.t("Ответ", "Answer"), formattedSummary))

    return EquationSolveResult(
        source, variable, null,
        EquationSolutionSet.Roots(variable, roots, formattedSummary = formattedSummary),
        domainRestrictions = emptyList(),
        steps = steps
    )
}

internal fun EquationSolver.canAnalyzeTranscendental(left: ExpressionNode, right: ExpressionNode, variable: String): Boolean {
    val l = unwrapGroup(left)
    val r = unwrapGroup(right)
    if (isTrigEquationForm(l, r, variable) || isTrigEquationForm(r, l, variable)) return true
    return isExponentialEq(l, r, variable) || isExponentialEq(r, l, variable) ||
        isSingleLogEq(l, r, variable) || isSingleLogEq(r, l, variable) ||
        isSameBaseLogEq(l, r, variable) || isDoubleExpEq(l, r, variable)
}

internal fun EquationSolver.solveTranscendentalEquation(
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

private fun EquationSolver.isExponentialEq(powNode: ExpressionNode, constNode: ExpressionNode, variable: String): Boolean =
    powNode is BinaryExpression && powNode.operator == BinaryOperator.POWER &&
        collectVariables(powNode.left).isEmpty() &&
        collectVariables(constNode).isEmpty() &&
        collectVariables(powNode.right) == setOf(variable)

private fun EquationSolver.isDoubleExpEq(l: ExpressionNode, r: ExpressionNode, variable: String): Boolean =
    l is BinaryExpression && l.operator == BinaryOperator.POWER &&
        r is BinaryExpression && r.operator == BinaryOperator.POWER &&
        collectVariables(l.left).isEmpty() && collectVariables(r.left).isEmpty() &&
        (collectVariables(l.right) + collectVariables(r.right)) == setOf(variable)

private fun EquationSolver.isSingleLogEq(fnNode: ExpressionNode, constNode: ExpressionNode, variable: String): Boolean =
    fnNode is FunctionCall && fnNode.name in setOf("ln", "log", "log10") &&
        collectVariables(constNode).isEmpty() &&
        (fnNode.arguments.size == 1 && collectVariables(fnNode.arguments[0]) == setOf(variable) ||
            fnNode.arguments.size == 2 && collectVariables(fnNode.arguments[0]).isEmpty() && collectVariables(fnNode.arguments[1]) == setOf(variable))

private fun EquationSolver.isSameBaseLogEq(l: ExpressionNode, r: ExpressionNode, variable: String): Boolean =
    l is FunctionCall && r is FunctionCall && l.name == r.name && l.name in setOf("ln", "log", "log10") &&
        l.arguments.size == r.arguments.size &&
        (collectVariables(l.arguments.last()) + collectVariables(r.arguments.last())) == setOf(variable) &&
        (l.arguments.size == 1 || (collectVariables(l.arguments[0]).isEmpty() && collectVariables(r.arguments[0]).isEmpty()))

private fun EquationSolver.solveBasePowerToConstant(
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
                SolutionStep(EngineStrings.t("Сравнение оснований", "Equating exponents"), "${formatPrettyPolynomial(expPoly)} = ${fmtRat(exactLog)}")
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
                SolutionStep(EngineStrings.t("Логарифмирование", "Taking logarithm"), "${formatPrettyPolynomial(expPoly)} = $exactForm"),
                SolutionStep(EngineStrings.t("Ответ", "Answer"), "$variable = $str")
            )
        )
    }
    return null
}

private fun EquationSolver.solveDoubleExp(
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

private fun EquationSolver.solveSingleLogToConstant(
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
        if (k.numerator.signum() > 0) {
            listOf(EngineStrings.t("ОДЗ: $variable > $bound", "Domain: $variable > $bound"))
        } else {
            listOf(EngineStrings.t("ОДЗ: $variable < $bound", "Domain: $variable < $bound"))
        }
    } else emptyList()

    if (baseVal is NumericValue.Exact && expVal is NumericValue.Exact) {
        val rhsRat = RadicalMath.exactRationalPower(baseVal.value, expVal.value)
        if (rhsRat != null && rhsRat.numerator.signum() > 0) {
            val inner = solvePolynomials(source, argPoly, Polynomial.constant(rhsRat), variable)
            val logSteps = buildList {
                if (restriction.isNotEmpty()) add(SolutionStep(EngineStrings.t("ОДЗ", "Domain"), restriction.joinToString("; ")))
                add(SolutionStep(EngineStrings.t("Потенцирование", "Exponentiating"), "${formatPrettyPolynomial(argPoly)} = ${fmtRat(rhsRat)}"))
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
                if (restriction.isNotEmpty()) add(SolutionStep(EngineStrings.t("ОДЗ", "Domain"), restriction.joinToString("; ")))
                add(SolutionStep(EngineStrings.t("Потенцирование", "Exponentiating"), "${formatPrettyPolynomial(argPoly)} = ${formatConst(bDouble)}^${formatConst(cDouble)}"))
                add(SolutionStep(EngineStrings.t("Ответ", "Answer"), "$variable = $approxText"))
            }
        )
    }
    return null
}

private fun EquationSolver.solveEqualLogs(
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
    val logDomain = listOf(EngineStrings.t("ОДЗ: аргументы log > 0", "Domain: log arguments > 0"))
    return if (valid.isEmpty()) {
        EquationSolveResult(source, variable, raw.normalizedPolynomial, EquationSolutionSet.NoSolutions, domainRestrictions = logDomain)
    } else {
        EquationSolveResult(source, variable, raw.normalizedPolynomial, EquationSolutionSet.Roots(variable, valid), domainRestrictions = logDomain)
    }
}

internal fun EquationSolver.asDouble(v: NumericValue): Double? = when (v) {
    is NumericValue.Exact -> runCatching { v.value.toDoubleChecked() }.getOrNull()
    is NumericValue.Approximate -> v.value
}

internal fun EquationSolver.formatConst(v: Double): String = NumericExpressionEngine.formatApproximation(v, 6)

internal fun EquationSolver.unwrapGroup(node: ExpressionNode): ExpressionNode =
    if (node is GroupExpression) unwrapGroup(node.expression) else node

