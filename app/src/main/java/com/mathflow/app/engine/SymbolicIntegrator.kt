package com.mathflow.app.engine

import java.math.BigInteger
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToLong
// 7-point Gauss and 15-point Kronrod nodes/weights on [-1, 1]
private val K15_NODES = doubleArrayOf(
    -0.9914553711208126, -0.9491079123427585, -0.8648644233597691, -0.7415311855993945,
    -0.5860872354676911, -0.4058451513773972, -0.2077849550078985, 0.0,
    0.2077849550078985, 0.4058451513773972, 0.5860872354676911, 0.7415311855993945,
    0.8648644233597691, 0.9491079123427585, 0.9914553711208126
)
private val K15_WEIGHTS = doubleArrayOf(
    0.0229353220105292, 0.0630920926299786, 0.1047900103222502, 0.1406532597155259,
    0.1690047266392679, 0.1903505780647854, 0.2044329400752989, 0.2094821410847278,
    0.2044329400752989, 0.1903505780647854, 0.1690047266392679, 0.1406532597155259,
    0.1047900103222502, 0.0630920926299786, 0.0229353220105292
)
private val G7_WEIGHTS = doubleArrayOf(
    0.0, 0.1294849661688697, 0.0, 0.2797053914892767,
    0.0, 0.3818300505051189, 0.0, 0.4179591836734694,
    0.0, 0.3818300505051189, 0.0, 0.2797053914892767,
    0.0, 0.1294849661688697, 0.0
)


internal fun CalculusEngine.solveIndefiniteIntegral(call: FunctionCall): MathResult {
    if (call.arguments.size != 2) {
        return MathResult.Failure(
            EngineStrings.t("int принимает 2 аргумента", "int takes 2 arguments"),
            call.sourceRange.start,
            call.sourceRange
        )
    }
    val exprNode = call.arguments[0]
    val varName = extractVarName(call.arguments[1])
        ?: return MathResult.Failure(
            EngineStrings.t("Укажите переменную интегрирования", "Specify the integration variable"),
            call.arguments[1].sourceRange.start,
            call.arguments[1].sourceRange
        )
    val exprText = renderClean(exprNode)
    val anti = integrateAst(exprNode, varName)
        ?: return MathResult.Unsupported(
            EngineStrings.t("Элементарная первообразная в закрытом виде не найдена", "No closed-form elementary antiderivative found")
        )
    val antiCore = renderClean(anti)
    val antiText = "$antiCore + C"
    return MathResult.CalculusResult(
        operation = "int",
        display = antiText,
        sourceFunction = exprText,
        steps = listOf(
            SolutionStep(EngineStrings.t("Неопределённый интеграл", "Indefinite integral"), "∫($exprText) d$varName"),
            SolutionStep(EngineStrings.t("Первообразная", "Antiderivative"), "F($varName) = $antiCore"),
            SolutionStep(EngineStrings.t("Ответ", "Answer"), "F($varName) + C = $antiText")
        )
    )
}

internal fun CalculusEngine.solveDefiniteIntegral(call: FunctionCall, budget: CalculationBudget = CalculationBudgetScope.current()): MathResult {
    if (call.arguments.size != 4) {
        return MathResult.Failure(
            EngineStrings.t("Определённый интеграл требует 4 аргумента", "Definite integral requires 4 arguments"),
            call.sourceRange.start,
            call.sourceRange
        )
    }
    val exprNode = call.arguments[0]
    val varName = extractVarName(call.arguments[1])
        ?: return MathResult.Failure(
            EngineStrings.t("Укажите переменную интегрирования", "Specify the integration variable"),
            call.arguments[1].sourceRange.start,
            call.arguments[1].sourceRange
        )
    val exprText = renderClean(exprNode)
    val aLabel = renderClean(call.arguments[2])
    val bLabel = renderClean(call.arguments[3])
    val integralTitle = SolutionStep(
        EngineStrings.t("Определённый интеграл", "Definite integral"),
        "∫[$aLabel; $bLabel] ($exprText) d$varName"
    )

    val lowerRes = NumericExpressionEngine.evaluateTreeValue(call.arguments[2], AngleMode.RAD, budget = budget)
    val upperRes = NumericExpressionEngine.evaluateTreeValue(call.arguments[3], AngleMode.RAD, budget = budget)
    val aDouble = asDouble(lowerRes)
    val bDouble = asDouble(upperRes)
    if (!aDouble.isFinite() || !bDouble.isFinite()) {
        return MathResult.Unsupported(
            EngineStrings.t("Несобственные пределы интегрирования пока не поддерживаются", "Improper integration limits are not supported yet")
        )
    }
    if (abs(aDouble - bDouble) < 1e-15) {
        return MathResult.ExactScalar(
            "0",
            steps = listOf(
                integralTitle,
                SolutionStep(EngineStrings.t("Равные пределы", "Equal limits"), "∫[a; a] f($varName) d$varName = 0")
            )
        )
    }

    // Exact polynomial path via Rational when integrand is polynomial in varName and bounds are Exact
    if (lowerRes is NumericValue.Exact && upperRes is NumericValue.Exact) {
        val poly = runCatchingRespectingCancellation { Polynomial.fromAst(exprNode) }.getOrNull()
        if (poly != null && (poly.variables - varName).isEmpty()) {
            val integrated = integratePolynomial(poly, varName)
            val upperVal = integrated.evaluate(mapOf(varName to upperRes.value))
            val lowerVal = integrated.evaluate(mapOf(varName to lowerRes.value))
            if (upperVal != null && lowerVal != null) {
                val diff = upperVal - lowerVal
                return MathResult.ExactScalar(
                    diff.toString(),
                    steps = listOf(
                        integralTitle,
                        SolutionStep(EngineStrings.t("Первообразная", "Antiderivative"), "F($varName) = ${renderClean(integrated.toAst())}"),
                        SolutionStep(EngineStrings.t("Подстановка пределов", "Evaluating limits"), "F($bLabel) = $upperVal;  F($aLabel) = $lowerVal"),
                        SolutionStep(EngineStrings.t("Ньютон–Лейбниц", "Fundamental Theorem of Calculus"), "$upperVal − $lowerVal = $diff")
                    )
                )
            }
        }
    }

    val sign = if (aDouble > bDouble) -1.0 else 1.0
    val lo = minOf(aDouble, bDouble)
    val hi = maxOf(aDouble, bDouble)
    val f: (Double) -> Double = { x ->
        budget.check()
        evalForVar(exprNode, varName, x)
    }

    // Handle endpoint integrable singularities (e.g. ∫₀¹ 1/√x dx = 2) rapidly when elementary antiderivative exists
    val anti = runCatchingRespectingCancellation { integrateAst(exprNode, varName) }.getOrNull()
    val fLoFinite = f(lo).isFinite()
    val fHiFinite = f(hi).isFinite()
    if (anti != null && (!fLoFinite || !fHiFinite)) {
        val mid = 0.5 * (lo + hi)
        val half = 0.5 * (hi - lo)
        val interiorSamplesOk = (0 until 15).all { idx ->
            val sx = mid + half * K15_NODES[idx]
            f(sx).isFinite()
        }
        if (interiorSamplesOk) {
            val fb = evalForVar(anti, varName, bDouble)
            val fa = evalForVar(anti, varName, aDouble)
            if (fb.isFinite() && fa.isFinite()) {
                val exactDiff = fb - fa
                val rational = recognizeSmallRational(exactDiff)
                val antiStr = renderClean(anti)
                if (rational != null && abs(exactDiff - rational.toDoubleChecked()) < 1e-9) {
                    return MathResult.ExactScalar(
                        rational.toString(),
                        steps = listOf(
                            integralTitle,
                            SolutionStep(EngineStrings.t("Первообразная", "Antiderivative"), "F($varName) = $antiStr"),
                            SolutionStep(EngineStrings.t("Ньютон–Лейбниц", "Fundamental Theorem of Calculus"), "F($bLabel) − F($aLabel) = $rational")
                        )
                    )
                }
                val approxExact = NumericExpressionEngine.formatApproximation(exactDiff, 8)
                return MathResult.CalculusResult(
                    operation = "defint",
                    display = approxExact,
                    steps = listOf(
                        integralTitle,
                        SolutionStep(EngineStrings.t("Первообразная", "Antiderivative"), "F($varName) = $antiStr"),
                        SolutionStep(EngineStrings.t("Ньютон–Лейбниц", "Fundamental Theorem of Calculus"), "F($bLabel) − F($aLabel) = $approxExact")
                    )
                )
            }
        }
    }

    val approx = sign * adaptiveGaussKronrod(f, lo, hi, tol = 1e-9, depth = 0, maxDepth = 12, budget = budget)
    if (!approx.isFinite()) {
        return MathResult.Undefined(
            EngineStrings.t("Интеграл не сходится или содержит разрыв на отрезке", "Integral does not converge or has a discontinuity on the interval")
        )
    }

    // Attempt exact integer / small rational recognition
    val recognizedRational = recognizeSmallRational(approx)
    if (recognizedRational != null) {
        // Double check exactness if elementary antiderivative exists
        if (anti != null) {
            val fb = evalForVar(anti, varName, bDouble)
            val fa = evalForVar(anti, varName, aDouble)
            if (fb.isFinite() && fa.isFinite() && abs((fb - fa) - recognizedRational.toDoubleChecked()) < 1e-8) {
                return MathResult.ExactScalar(
                    recognizedRational.toString(),
                    steps = listOf(
                        integralTitle,
                        SolutionStep(EngineStrings.t("Первообразная", "Antiderivative"), "F($varName) = ${renderClean(anti)}"),
                        SolutionStep(EngineStrings.t("Ньютон–Лейбниц", "Fundamental Theorem of Calculus"), "F($bLabel) − F($aLabel) = $recognizedRational")
                    )
                )
            }
        }
        if (abs(approx - recognizedRational.toDoubleChecked()) < 1e-10) {
            return MathResult.ExactScalar(
                recognizedRational.toString(),
                steps = buildDefintNumericSteps(integralTitle, anti, varName, aLabel, bLabel, recognizedRational.toString(), approx)
            )
        }
    }

    // Check small rational multiple of PI
    val piMultiple = recognizeSmallRational(approx / PI)
    val approxStr = NumericExpressionEngine.formatApproximation(approx, 8)
    val piForm = if (piMultiple != null && piMultiple != Rational.ZERO && abs(approx - piMultiple.toDoubleChecked() * PI) < 1e-9) {
        when (piMultiple) {
            Rational.ONE -> "π"
            -Rational.ONE -> "−π"
            else -> "${piMultiple}π"
        }
    } else null

    val disp = piForm ?: approxStr
    return MathResult.CalculusResult(
        operation = "defint",
        display = disp,
        approximateValue = if (piForm != null) approxStr else null,
        steps = buildDefintNumericSteps(integralTitle, anti, varName, aLabel, bLabel, disp, approx, approxStr)
    )
}

private fun CalculusEngine.buildDefintNumericSteps(
    integralTitle: SolutionStep,
    anti: ExpressionNode?,
    varName: String,
    aLabel: String,
    bLabel: String,
    finalText: String,
    approx: Double,
    approxText: String = NumericExpressionEngine.formatApproximation(approx, 8)
): List<SolutionStep> = buildList {
    add(integralTitle)
    if (anti != null) {
        add(SolutionStep(EngineStrings.t("Первообразная", "Antiderivative"), "F($varName) = ${renderClean(anti)}"))
        add(SolutionStep(EngineStrings.t("Ньютон–Лейбниц", "Fundamental Theorem of Calculus"), "F($bLabel) − F($aLabel) = $finalText"))
    } else {
        add(
            SolutionStep(
                EngineStrings.t("Численный метод", "Numerical method"),
                EngineStrings.t("Квадратура Гаусса–Кронрода G7–K15", "Gauss–Kronrod G7–K15 quadrature")
            )
        )
        add(SolutionStep(EngineStrings.t("Результат", "Result"), if (finalText == approxText) "S ≈ $approxText" else "S = $finalText ≈ $approxText"))
    }
}


internal fun CalculusEngine.rawIntegrate(node: ExpressionNode, v: String): ExpressionNode? {
    val unwrapped = unwrap(node)
    if (!containsVariable(unwrapped, v)) {
        return mul(unwrapped, Constant(v, zeroRange))
    }
    // Try exact polynomial form directly
    val poly = runCatching { Polynomial.fromAst(unwrapped) }.getOrNull()
    if (poly != null && (poly.variables - v).isEmpty()) {
        return integratePolynomial(poly, v).toAst()
    }

    // Linearity over + and -
    if (unwrapped is BinaryExpression && (unwrapped.operator == BinaryOperator.ADD || unwrapped.operator == BinaryOperator.SUBTRACT)) {
        val l = rawIntegrate(unwrapped.left, v) ?: return null
        val r = rawIntegrate(unwrapped.right, v) ?: return null
        return if (unwrapped.operator == BinaryOperator.ADD) add(l, r) else sub(l, r)
    }
    // Unary minus
    if (unwrapped is UnaryExpression && unwrapped.operator == UnaryOperator.MINUS) {
        val inner = rawIntegrate(unwrapped.operand, v) ?: return null
        return neg(inner)
    }
    if (unwrapped is UnaryExpression && unwrapped.operator == UnaryOperator.SQUARE_ROOT) {
        return integrateLinearPower(unwrapped.operand, Rational.of(BigInteger.ONE, BigInteger.valueOf(2)), v)
    }

    // Pull constant factor c * g(x) or g(x) / c
    if (unwrapped is BinaryExpression && unwrapped.operator == BinaryOperator.MULTIPLY) {
        if (!containsVariable(unwrapped.left, v)) {
            val rhs = rawIntegrate(unwrapped.right, v) ?: return null
            return mul(unwrapped.left, rhs)
        }
        if (!containsVariable(unwrapped.right, v)) {
            val lhs = rawIntegrate(unwrapped.left, v) ?: return null
            return mul(unwrapped.right, lhs)
        }
    }

    if (unwrapped is BinaryExpression && unwrapped.operator == BinaryOperator.DIVIDE) {
        val num = unwrapped.left
        val den = unwrapped.right
        if (!containsVariable(den, v)) {
            val lhs = rawIntegrate(num, v) ?: return null
            return div(lhs, den)
        }
        if (!containsVariable(num, v)) {
            // c / (ax + b) -> c/a * ln|ax+b|
            val affine = extractAffine(den, v)
            if (affine != null) {
                val (a, _) = affine
                val lnAbs = fn("ln", fn("abs", den))
                return mul(div(num, num(a)), lnAbs)
            }
            // c / ((ax+b)^n)
            val denUnwrapped = unwrap(den)
            if (denUnwrapped is BinaryExpression && denUnwrapped.operator == BinaryOperator.POWER) {
                val expRat = evalExactConstant(denUnwrapped.right)
                if (expRat != null) {
                    val res = integrateLinearPower(denUnwrapped.left, -expRat, v) ?: return null
                    return mul(num, res)
                }
            }
            // c / sqrt(ax+b) -> (c/a) * 2 * sqrt(ax+b)
            val sqrtInner = when {
                denUnwrapped is UnaryExpression && denUnwrapped.operator == UnaryOperator.SQUARE_ROOT -> denUnwrapped.operand
                denUnwrapped is FunctionCall && denUnwrapped.name == "sqrt" && denUnwrapped.arguments.size == 1 -> denUnwrapped.arguments.single()
                else -> null
            }
            if (sqrtInner != null) {
                val negHalf = Rational.of(BigInteger.valueOf(-1), BigInteger.valueOf(2))
                val res = integrateLinearPower(sqrtInner, negHalf, v)
                if (res != null) return mul(num, res)
            }
            // c / (a*x^2 + b) with same sign -> arctan
            val denPoly = runCatching { Polynomial.fromAst(den) }.getOrNull()
            if (denPoly != null && denPoly.degree == 2 && (denPoly.variables - v).isEmpty() &&
                denPoly.coefficient(v, 1) == Rational.ZERO
            ) {
                val aCoeff = denPoly.coefficient(v, 2)
                val bCoeff = denPoly.coefficient(v, 0)
                if (aCoeff.numerator.signum() > 0 && bCoeff.numerator.signum() > 0) {
                    val k = bCoeff / aCoeff
                    val kSqrt = Factorizer.exactSquareRoot(k)
                    val kSqrtAst = if (kSqrt != null) num(kSqrt) else sqrtNode(num(k))
                    val atanArg = div(Constant(v, zeroRange), kSqrtAst)
                    val factor = div(num, mul(num(aCoeff), kSqrtAst))
                    return mul(factor, fn("atan", atanArg))
                }
            }
            // c / cos(ax+b)^2, c / sin(ax+b)^2, c / cosh(ax+b)^2, c / sinh(ax+b)^2
            if (denUnwrapped is BinaryExpression && denUnwrapped.operator == BinaryOperator.POWER &&
                evalExactConstant(denUnwrapped.right) == Rational.of(2)
            ) {
                val callInner = unwrap(denUnwrapped.left)
                if (callInner is FunctionCall && callInner.arguments.size == 1) {
                    val innerArg = callInner.arguments.single()
                    val affine = extractAffine(innerArg, v)
                    if (affine != null) {
                        when (callInner.name) {
                            "cos" -> return mul(div(num, num(affine.first)), fn("tan", innerArg))
                            "sin" -> return neg(mul(div(num, num(affine.first)), fn("cot", innerArg)))
                            "cosh" -> return mul(div(num, num(affine.first)), fn("tanh", innerArg))
                            "sinh" -> return neg(mul(div(num, num(affine.first)), fn("coth", innerArg)))
                        }
                    }
                }
            }
        }
    }

    // sec(ax+b)^2, csc(ax+b)^2, sech(ax+b)^2, csch(ax+b)^2
    if (unwrapped is BinaryExpression && unwrapped.operator == BinaryOperator.POWER &&
        evalExactConstant(unwrapped.right) == Rational.of(2)
    ) {
        val baseCall = unwrap(unwrapped.left)
        if (baseCall is FunctionCall && baseCall.arguments.size == 1) {
            val innerArg = baseCall.arguments.single()
            val affine = extractAffine(innerArg, v)
            if (affine != null) {
                when (baseCall.name) {
                    "sec" -> return div(fn("tan", innerArg), num(affine.first))
                    "csc" -> return neg(div(fn("cot", innerArg), num(affine.first)))
                    "sech" -> return div(fn("tanh", innerArg), num(affine.first))
                    "csch" -> return neg(div(fn("coth", innerArg), num(affine.first)))
                }
            }
        }
    }

    // Power: (ax+b)^k or base^(ax+b)
    if (unwrapped is BinaryExpression && unwrapped.operator == BinaryOperator.POWER) {
        val expRat = evalExactConstant(unwrapped.right)
        if (expRat != null) {
            return integrateLinearPower(unwrapped.left, expRat, v)
        }
        if (!containsVariable(unwrapped.left, v)) {
            val affine = extractAffine(unwrapped.right, v) ?: return null
            val a = affine.first
            val base = unwrapped.left
            return if (base is Constant && base.name.equals("e", ignoreCase = true)) {
                div(unwrapped, num(a))
            } else {
                div(unwrapped, mul(num(a), fn("ln", base)))
            }
        }
    }

    // Elementary functions f(ax + b)
    if (unwrapped is FunctionCall && unwrapped.arguments.size == 1) {
        val arg = unwrapped.arguments.single()
        val affine = extractAffine(arg, v) ?: return null
        val a = affine.first
        return when (unwrapped.name) {
            "sin" -> div(neg(fn("cos", arg)), num(a))
            "cos" -> div(fn("sin", arg), num(a))
            "sinh" -> div(fn("cosh", arg), num(a))
            "cosh" -> div(fn("sinh", arg), num(a))
            "exp" -> div(fn("exp", arg), num(a))
            "sqrt" -> integrateLinearPower(arg, Rational.of(BigInteger.ONE, BigInteger.valueOf(2)), v)
            else -> null
        }
    }
    return null
}

internal fun CalculusEngine.integrateLinearPower(baseNode: ExpressionNode, exp: Rational, v: String): ExpressionNode? {
    val (a, _) = extractAffine(baseNode, v) ?: return null
    if (exp == -Rational.ONE) {
        return div(fn("ln", fn("abs", baseNode)), num(a))
    }
    val newExp = exp + Rational.ONE
    val denom = a * newExp
    return mul(num(Rational.ONE / denom), pow(baseNode, num(newExp)))
}

internal fun CalculusEngine.integratePolynomial(poly: Polynomial, v: String): Polynomial {
    var result = Polynomial.ZERO
    for ((monomial, coeff) in poly.terms) {
        val deg = monomial.powers[v] ?: 0
        val newDeg = deg + 1
        val termCoeff = coeff / Rational.of(newDeg.toLong())
        result += Polynomial.constant(termCoeff) * Polynomial.variable(v).pow(newDeg)
    }
    return result
}


internal fun CalculusEngine.adaptiveGaussKronrod(
    f: (Double) -> Double,
    a: Double,
    b: Double,
    tol: Double,
    depth: Int,
    maxDepth: Int,
    budget: CalculationBudget
): Double {
    budget.check()
    val mid = 0.5 * (a + b)
    val halfLen = 0.5 * (b - a)
    var resG7 = 0.0
    var resK15 = 0.0
    for (i in 0 until 15) {
        budget.check()
        val x = mid + halfLen * K15_NODES[i]
        val y = f(x)
        if (!y.isFinite()) {
            if (depth < maxDepth) {
                val q1 = adaptiveGaussKronrod(f, a, mid, tol * 0.5, depth + 1, maxDepth, budget)
                val q2 = adaptiveGaussKronrod(f, mid, b, tol * 0.5, depth + 1, maxDepth, budget)
                return q1 + q2
            }
            return Double.NaN
        }
        resK15 += K15_WEIGHTS[i] * y
        if (G7_WEIGHTS[i] != 0.0) {
            resG7 += G7_WEIGHTS[i] * y
        }
    }
    resK15 *= halfLen
    resG7 *= halfLen
    val err = abs(resK15 - resG7)
    if (err <= tol || err <= 1e-12 * abs(resK15) || depth >= maxDepth) {
        return resK15
    }
    return adaptiveGaussKronrod(f, a, mid, tol * 0.5, depth + 1, maxDepth, budget) +
        adaptiveGaussKronrod(f, mid, b, tol * 0.5, depth + 1, maxDepth, budget)
}

// --- Deep Simplification ---

