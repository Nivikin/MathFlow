package com.mathflow.app.engine

import java.math.BigInteger
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToLong

object CalculusEngine {
    private val zeroRange = SourceRange(0, 0)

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

    fun evaluateCalculusCall(call: FunctionCall, angleMode: AngleMode = AngleMode.RAD): MathResult = try {
        when (call.name) {
            "diff" -> solveDerivative(call)
            "int" -> solveIndefiniteIntegral(call)
            "defint" -> solveDefiniteIntegral(call)
            "limit" -> solveLimit(call)
            else -> MathResult.Unsupported("Операция «${call.name}» не поддерживается")
        }
    } catch (error: MathEngineError) {
        MathResult.Failure(error.message ?: "Ошибка вычисления", error.sourceRange?.start, error.sourceRange)
    }

    fun diffAst(node: ExpressionNode, varName: String): ExpressionNode =
        simplifyNode(rawDiff(unwrap(node), varName.lowercase()))

    fun integrateAst(node: ExpressionNode, varName: String): ExpressionNode? =
        rawIntegrate(simplifyNode(unwrap(node)), varName.lowercase())?.let(::simplifyNode)

    fun renderNode(node: ExpressionNode): String = SymbolicAlgebra.render(SymbolicAlgebra.fromAst(node))

    private fun solveDerivative(call: FunctionCall): MathResult {
        if (call.arguments.size !in 2..3) {
            return MathResult.Failure("diff принимает 2 или 3 аргумента", call.sourceRange.start, call.sourceRange)
        }
        val exprNode = call.arguments[0]
        val varName = extractVarName(call.arguments[1])
            ?: return MathResult.Failure("Укажите переменную дифференцирования", call.arguments[1].sourceRange.start, call.arguments[1].sourceRange)
        val derivAst = diffAst(exprNode, varName)
        val derivText = renderClean(derivAst)

        if (call.arguments.size == 3) {
            val pointNode = call.arguments[2]
            val substituted = substituteVar(derivAst, varName, pointNode)
            val evaluated = NumericExpressionEngine.evaluateTree(substituted, NumericRequest(renderClean(substituted), AngleMode.RAD))
            val pointHint = when (evaluated) {
                is MathResult.ExactScalar -> evaluated.value
                is MathResult.ApproximateScalar -> evaluated.formatted
                else -> null
            }
            if (pointHint != null) {
                return MathResult.CalculusResult(
                    operation = "diff",
                    display = pointHint,
                    sourceFunction = renderClean(exprNode),
                    derivativeFunction = derivText,
                    approximateValue = derivText
                )
            }
        }

        // If derivative is a pure constant, evaluate cleanly
        if (!containsVariable(derivAst, varName) && !containsUnknownVars(derivAst)) {
            val evaluated = NumericExpressionEngine.evaluateTree(derivAst, NumericRequest(derivText, AngleMode.RAD))
            when (evaluated) {
                is MathResult.ExactScalar -> return MathResult.CalculusResult(
                    operation = "diff",
                    display = evaluated.value,
                    sourceFunction = renderClean(exprNode),
                    derivativeFunction = evaluated.value
                )
                is MathResult.ApproximateScalar -> return MathResult.CalculusResult(
                    operation = "diff",
                    display = derivText,
                    sourceFunction = renderClean(exprNode),
                    derivativeFunction = derivText,
                    approximateValue = evaluated.formatted
                )
                else -> Unit
            }
        }

        return MathResult.CalculusResult(
            operation = "diff",
            display = derivText,
            sourceFunction = renderClean(exprNode),
            derivativeFunction = derivText
        )
    }

    private fun solveIndefiniteIntegral(call: FunctionCall): MathResult {
        if (call.arguments.size != 2) {
            return MathResult.Failure("int принимает 2 аргумента", call.sourceRange.start, call.sourceRange)
        }
        val exprNode = call.arguments[0]
        val varName = extractVarName(call.arguments[1])
            ?: return MathResult.Failure("Укажите переменную интегрирования", call.arguments[1].sourceRange.start, call.arguments[1].sourceRange)
        val anti = integrateAst(exprNode, varName)
            ?: return MathResult.Unsupported("Элементарная первообразная в закрытом виде не найдена")
        val antiText = "${renderClean(anti)} + C"
        return MathResult.CalculusResult(
            operation = "int",
            display = antiText,
            sourceFunction = renderClean(exprNode)
        )
    }

    private fun solveDefiniteIntegral(call: FunctionCall): MathResult {
        if (call.arguments.size != 4) {
            return MathResult.Failure("Определённый интеграл требует 4 аргумента", call.sourceRange.start, call.sourceRange)
        }
        val exprNode = call.arguments[0]
        val varName = extractVarName(call.arguments[1])
            ?: return MathResult.Failure("Укажите переменную интегрирования", call.arguments[1].sourceRange.start, call.arguments[1].sourceRange)

        val lowerRes = NumericExpressionEngine.evaluateTreeValue(call.arguments[2], AngleMode.RAD)
        val upperRes = NumericExpressionEngine.evaluateTreeValue(call.arguments[3], AngleMode.RAD)
        val aDouble = asDouble(lowerRes)
        val bDouble = asDouble(upperRes)
        if (!aDouble.isFinite() || !bDouble.isFinite()) {
            return MathResult.Unsupported("Несобственные пределы интегрирования пока не поддерживаются")
        }
        if (abs(aDouble - bDouble) < 1e-15) {
            return MathResult.ExactScalar("0")
        }

        // Exact polynomial path via Rational when integrand is polynomial in varName and bounds are Exact
        if (lowerRes is NumericValue.Exact && upperRes is NumericValue.Exact) {
            val poly = runCatching { Polynomial.fromAst(exprNode) }.getOrNull()
            if (poly != null && (poly.variables - varName).isEmpty()) {
                val integrated = integratePolynomial(poly, varName)
                val upperVal = integrated.evaluate(mapOf(varName to upperRes.value))
                val lowerVal = integrated.evaluate(mapOf(varName to lowerRes.value))
                if (upperVal != null && lowerVal != null) {
                    return MathResult.ExactScalar((upperVal - lowerVal).toString())
                }
            }
        }

        val sign = if (aDouble > bDouble) -1.0 else 1.0
        val lo = minOf(aDouble, bDouble)
        val hi = maxOf(aDouble, bDouble)
        val f: (Double) -> Double = { x -> evalForVar(exprNode, varName, x) }
        val startTime = System.nanoTime()
        val approx = sign * adaptiveGaussKronrod(f, lo, hi, tol = 1e-9, depth = 0, maxDepth = 12, startNanos = startTime)
        if (!approx.isFinite()) {
            return MathResult.Undefined("Интеграл не сходится или содержит разрыв на отрезке")
        }

        // Attempt exact integer / small rational recognition
        val recognizedRational = recognizeSmallRational(approx)
        if (recognizedRational != null) {
            // Double check exactness if elementary antiderivative exists
            val anti = runCatching { integrateAst(exprNode, varName) }.getOrNull()
            if (anti != null) {
                val fb = evalForVar(anti, varName, bDouble)
                val fa = evalForVar(anti, varName, aDouble)
                if (fb.isFinite() && fa.isFinite() && abs((fb - fa) - recognizedRational.toDoubleChecked()) < 1e-8) {
                    return MathResult.ExactScalar(recognizedRational.toString())
                }
            }
            if (abs(approx - recognizedRational.toDoubleChecked()) < 1e-10) {
                return MathResult.ExactScalar(recognizedRational.toString())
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

        return MathResult.CalculusResult(
            operation = "defint",
            display = piForm ?: approxStr,
            approximateValue = if (piForm != null) approxStr else null
        )
    }

    private fun solveLimit(call: FunctionCall): MathResult {
        if (call.arguments.size != 3) {
            return MathResult.Failure("limit принимает 3 аргумента", call.sourceRange.start, call.sourceRange)
        }
        val exprNode = call.arguments[0]
        val varName = extractVarName(call.arguments[1])
            ?: return MathResult.Failure("Укажите переменную предела", call.arguments[1].sourceRange.start, call.arguments[1].sourceRange)
        val targetNode = unwrap(call.arguments[2])

        val infSign = infinitySign(targetNode)
        if (infSign != 0) {
            return solveLimitAtInfinity(exprNode, varName, positiveInf = infSign > 0)
        }

        val targetVal = NumericExpressionEngine.evaluateTreeValue(targetNode, AngleMode.RAD)
        val a = asDouble(targetVal)

        // Exact rational function evaluation at x = a (or removable 0/0 via polynomial division / L'Hopital)
        if (targetVal is NumericValue.Exact) {
            val ratLimit = tryExactRationalLimit(exprNode, varName, targetVal.value)
            if (ratLimit != null) return ratLimit
        }

        return solveFiniteLimitWithLHopital(exprNode, varName, a)
    }

    private fun tryExactRationalLimit(node: ExpressionNode, varName: String, target: Rational): MathResult? {
        val ratio = splitNumeratorDenominator(simplifyNode(node))
        val numPoly = runCatching { Polynomial.fromAst(ratio.first) }.getOrNull() ?: return null
        val denPoly = runCatching { Polynomial.fromAst(ratio.second) }.getOrNull() ?: return null
        if ((numPoly.variables + denPoly.variables - varName).isNotEmpty()) return null

        var p = numPoly
        var q = denPoly
        repeat(4) {
            val qVal = q.evaluate(mapOf(varName to target)) ?: return null
            val pVal = p.evaluate(mapOf(varName to target)) ?: return null
            if (qVal != Rational.ZERO) {
                return MathResult.ExactScalar((pVal / qVal).toString())
            }
            if (pVal != Rational.ZERO) {
                // Nonzero / 0 -> verify +/- infinity or Does Not Exist
                return null
            }
            // 0 / 0: apply L'Hopital on polynomials
            p = diffPolynomial(p, varName)
            q = diffPolynomial(q, varName)
            if (q.isZero && !p.isZero) return MathResult.Undefined("Предел не существует")
        }
        return null
    }

    private fun solveFiniteLimitWithLHopital(exprNode: ExpressionNode, varName: String, a: Double): MathResult {
        // Sample left & right close to a
        val left1 = evalForVar(exprNode, varName, a - 1e-4)
        val left2 = evalForVar(exprNode, varName, a - 1e-6)
        val right1 = evalForVar(exprNode, varName, a + 1e-4)
        val right2 = evalForVar(exprNode, varName, a + 1e-6)
        val direct = evalForVar(exprNode, varName, a)

        // L'Hopital symbolic up to 3 iterations if ratio N/D gives 0/0 or inf/inf at target
        val ratio = splitNumeratorDenominator(exprNode)
        if (ratio.second != NumberLiteral(Rational.ONE, "1", zeroRange)) {
            var curN = simplifyNode(ratio.first)
            var curD = simplifyNode(ratio.second)
            for (iter in 0..3) {
                val nVal = evalForVar(curN, varName, a)
                val dVal = evalForVar(curD, varName, a)
                if (nVal.isFinite() && dVal.isFinite() && abs(dVal) > 1e-11) {
                    val v = nVal / dVal
                    if (v.isFinite()) {
                        val lOk = !left2.isFinite() || abs(left2 - v) < 1e-2
                        val rOk = !right2.isFinite() || abs(right2 - v) < 1e-2
                        if (iter == 0 || (lOk && rOk)) {
                            return formatNumericLimit(v)
                        }
                    }
                }
                val isZeroOverZero = (!nVal.isFinite() || abs(nVal) < 1e-7) && (!dVal.isFinite() || abs(dVal) < 1e-7)
                if (!isZeroOverZero) break
                curN = diffAst(curN, varName)
                curD = diffAst(curD, varName)
            }
        }

        // Check direct continuity
        if (direct.isFinite() && left2.isFinite() && right2.isFinite() &&
            abs(left2 - direct) < 1e-3 && abs(right2 - direct) < 1e-3
        ) {
            return formatNumericLimit(direct)
        }

        // Check if both left and right converge to the same finite limit
        if (left1.isFinite() && left2.isFinite() && right1.isFinite() && right2.isFinite()) {
            val leftStable = abs(left2 - left1) < 1e-2
            val rightStable = abs(right2 - right1) < 1e-2
            if (leftStable && rightStable && abs(left2 - right2) < 1e-3) {
                return formatNumericLimit(0.5 * (left2 + right2))
            }
            if (leftStable && rightStable && abs(left2 - right2) > 1e-2) {
                return MathResult.Undefined("Предел не существует")
            }
        }

        // Check blow-up (+inf / -inf / DNE)
        if ((!left2.isFinite() || abs(left2) > 1e4) && (!right2.isFinite() || abs(right2) > 1e4)) {
            if (left2.isFinite() && right2.isFinite() && left2 * right2 < 0.0) {
                return MathResult.Undefined("Предел не существует")
            }
            if (left2.isFinite() && right2.isFinite()) {
                return MathResult.CalculusResult("limit", if (left2 > 0) "+∞" else "−∞")
            }
        }
        return MathResult.Undefined("Предел не существует")
    }

    private fun solveLimitAtInfinity(exprNode: ExpressionNode, varName: String, positiveInf: Boolean): MathResult {
        // Exact polynomial ratio check
        val ratio = splitNumeratorDenominator(simplifyNode(exprNode))
        val numPoly = runCatching { Polynomial.fromAst(ratio.first) }.getOrNull()
        val denPoly = runCatching { Polynomial.fromAst(ratio.second) }.getOrNull()
        if (numPoly != null && denPoly != null && !denPoly.isZero && (numPoly.variables + denPoly.variables - varName).isEmpty()) {
            val degN = numPoly.degree
            val degD = denPoly.degree
            return when {
                numPoly.isZero -> MathResult.ExactScalar("0")
                degN < degD -> MathResult.ExactScalar("0")
                degN == degD -> {
                    val cN = numPoly.coefficient(varName, degN)
                    val cD = denPoly.coefficient(varName, degD)
                    MathResult.ExactScalar((cN / cD).toString())
                }
                else -> {
                    val leadSign = (numPoly.coefficient(varName, degN) / denPoly.coefficient(varName, degD)).numerator.signum()
                    val diffDeg = degN - degD
                    val sign = if (!positiveInf && diffDeg % 2 != 0) -leadSign else leadSign
                    MathResult.CalculusResult("limit", if (sign >= 0) "+∞" else "−∞")
                }
            }
        }

        // Numeric sampling as x -> +-infty
        val s = if (positiveInf) 1.0 else -1.0
        val v1 = evalForVar(exprNode, varName, s * 1e3)
        val v2 = evalForVar(exprNode, varName, s * 1e5)
        val v3 = evalForVar(exprNode, varName, s * 1e7)

        if (v1.isFinite() && v2.isFinite() && v3.isFinite()) {
            if (abs(v3 - v2) < 1e-6 && abs(v2 - v1) < 1e-3) {
                return formatNumericLimit(v3)
            }
            if (abs(v3) > abs(v2) * 1.5 && abs(v2) > abs(v1) * 1.5 && abs(v3) > 1e4) {
                return MathResult.CalculusResult("limit", if (v3 > 0) "+∞" else "−∞")
            }
        }
        return MathResult.Undefined("Предел не существует")
    }

    private fun formatNumericLimit(value: Double): MathResult {
        val rat = recognizeSmallRational(value)
        if (rat != null && abs(value - rat.toDoubleChecked()) < 1e-6) {
            return MathResult.ExactScalar(rat.toString())
        }
        return MathResult.ApproximateScalar(value, NumericExpressionEngine.formatApproximation(value, 8), 8)
    }

    // --- Symbolic differentiation rules ---

    private fun rawDiff(node: ExpressionNode, v: String): ExpressionNode = when (node) {
        is NumberLiteral -> num(Rational.ZERO)
        is Constant -> if (node.name.equals(v, ignoreCase = true)) num(Rational.ONE) else num(Rational.ZERO)
        is GroupExpression -> rawDiff(node.expression, v)
        is UnaryExpression -> when (node.operator) {
            UnaryOperator.PLUS -> rawDiff(node.operand, v)
            UnaryOperator.MINUS -> neg(rawDiff(node.operand, v))
            UnaryOperator.SQUARE_ROOT -> {
                val u = node.operand
                val uPrime = rawDiff(u, v)
                div(uPrime, mul(num(Rational.of(2)), sqrtNode(u)))
            }
        }
        is BinaryExpression -> {
            val u = node.left
            val w = node.right
            val du = rawDiff(u, v)
            val dw = rawDiff(w, v)
            when (node.operator) {
                BinaryOperator.ADD -> add(du, dw)
                BinaryOperator.SUBTRACT -> sub(du, dw)
                BinaryOperator.MULTIPLY -> add(mul(du, w), mul(u, dw))
                BinaryOperator.DIVIDE -> div(sub(mul(du, w), mul(u, dw)), pow(w, num(Rational.of(2))))
                BinaryOperator.POWER -> when {
                    !containsVariable(w, v) -> {
                        val wMinus1 = sub(w, num(Rational.ONE))
                        mul(mul(w, pow(u, wMinus1)), du)
                    }
                    !containsVariable(u, v) -> {
                        val lnU = if (u is Constant && u.name.equals("e", ignoreCase = true)) num(Rational.ONE)
                        else fn("ln", u)
                        mul(mul(pow(u, w), lnU), dw)
                    }
                    else -> mul(pow(u, w), add(mul(dw, fn("ln", u)), div(mul(w, du), u)))
                }
            }
        }
        is FunctionCall -> {
            val arg = node.arguments.lastOrNull() ?: throw UnsupportedOperation("Пустой вызов функции")
            val du = rawDiff(arg, v)
            when (node.name) {
                "sin" -> mul(fn("cos", arg), du)
                "cos" -> neg(mul(fn("sin", arg), du))
                "tan" -> div(du, pow(fn("cos", arg), num(Rational.of(2))))
                "asin" -> div(du, sqrtNode(sub(num(Rational.ONE), pow(arg, num(Rational.of(2))))))
                "acos" -> neg(div(du, sqrtNode(sub(num(Rational.ONE), pow(arg, num(Rational.of(2)))))))
                "atan" -> div(du, add(num(Rational.ONE), pow(arg, num(Rational.of(2)))))
                "sqrt" -> div(du, mul(num(Rational.of(2)), sqrtNode(arg)))
                "ln" -> div(du, arg)
                "log10" -> div(du, mul(arg, fn("ln", num(Rational.of(10)))))
                "log" -> if (node.arguments.size == 2) {
                    val base = node.arguments[0]
                    if (containsVariable(base, v)) throw UnsupportedOperation("Переменное основание логарифма не поддерживается")
                    div(du, mul(arg, fn("ln", base)))
                } else {
                    div(du, mul(arg, fn("ln", num(Rational.of(10)))))
                }
                "exp" -> mul(fn("exp", arg), du)
                "abs" -> mul(div(arg, fn("abs", arg)), du)
                "pow" -> if (node.arguments.size == 2) {
                    rawDiff(pow(node.arguments[0], node.arguments[1]), v)
                } else throw UnsupportedOperation("pow требует 2 аргумента")
                else -> throw UnsupportedOperation("Производная для «${node.name}» не поддерживается")
            }
        }
        is PostfixExpression -> throw UnsupportedOperation("Производная для постфиксного оператора не поддерживается")
    }

    // --- Symbolic elementary antiderivatives ---

    private fun rawIntegrate(node: ExpressionNode, v: String): ExpressionNode? {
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
                // c / cos(ax+b)^2
                if (denUnwrapped is BinaryExpression && denUnwrapped.operator == BinaryOperator.POWER &&
                    evalExactConstant(denUnwrapped.right) == Rational.of(2)
                ) {
                    val cosCall = unwrap(denUnwrapped.left)
                    if (cosCall is FunctionCall && cosCall.name == "cos" && cosCall.arguments.size == 1) {
                        val affine = extractAffine(cosCall.arguments.single(), v)
                        if (affine != null) {
                            return mul(div(num, num(affine.first)), fn("tan", cosCall.arguments.single()))
                        }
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
                "exp" -> div(fn("exp", arg), num(a))
                "sqrt" -> integrateLinearPower(arg, Rational.of(BigInteger.ONE, BigInteger.valueOf(2)), v)
                else -> null
            }
        }
        return null
    }

    private fun integrateLinearPower(baseNode: ExpressionNode, exp: Rational, v: String): ExpressionNode? {
        val (a, _) = extractAffine(baseNode, v) ?: return null
        if (exp == -Rational.ONE) {
            return div(fn("ln", fn("abs", baseNode)), num(a))
        }
        val newExp = exp + Rational.ONE
        val denom = a * newExp
        return mul(num(Rational.ONE / denom), pow(baseNode, num(newExp)))
    }

    private fun integratePolynomial(poly: Polynomial, v: String): Polynomial {
        var result = Polynomial.ZERO
        for ((monomial, coeff) in poly.terms) {
            val deg = monomial.powers[v] ?: 0
            val newDeg = deg + 1
            val termCoeff = coeff / Rational.of(newDeg.toLong())
            result += Polynomial.constant(termCoeff) * Polynomial.variable(v).pow(newDeg)
        }
        return result
    }

    private fun diffPolynomial(poly: Polynomial, v: String): Polynomial {
        var result = Polynomial.ZERO
        for ((monomial, coeff) in poly.terms) {
            val deg = monomial.powers[v] ?: 0
            if (deg > 0) {
                val termCoeff = coeff * Rational.of(deg.toLong())
                result += if (deg - 1 == 0) Polynomial.constant(termCoeff)
                else Polynomial.constant(termCoeff) * Polynomial.variable(v).pow(deg - 1)
            }
        }
        return result
    }

    // --- Adaptive Gauss-Kronrod Quadrature (G7-K15) ---

    private fun adaptiveGaussKronrod(
        f: (Double) -> Double,
        a: Double,
        b: Double,
        tol: Double,
        depth: Int,
        maxDepth: Int,
        startNanos: Long
    ): Double {
        if ((System.nanoTime() - startNanos) > 400_000_000L) {
            throw ExpressionTooComplex("Превышено время интегрирования")
        }
        val mid = 0.5 * (a + b)
        val halfLen = 0.5 * (b - a)
        var resG7 = 0.0
        var resK15 = 0.0
        for (i in 0 until 15) {
            val x = mid + halfLen * K15_NODES[i]
            val y = f(x)
            if (!y.isFinite()) {
                if (depth < maxDepth) {
                    val q1 = adaptiveGaussKronrod(f, a, mid, tol * 0.5, depth + 1, maxDepth, startNanos)
                    val q2 = adaptiveGaussKronrod(f, mid, b, tol * 0.5, depth + 1, maxDepth, startNanos)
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
        return adaptiveGaussKronrod(f, a, mid, tol * 0.5, depth + 1, maxDepth, startNanos) +
            adaptiveGaussKronrod(f, mid, b, tol * 0.5, depth + 1, maxDepth, startNanos)
    }

    // --- Deep Simplification ---

    fun simplifyNode(node: ExpressionNode): ExpressionNode {
        val raw = unwrap(node)
        return when (raw) {
            is NumberLiteral, is Constant -> raw
            is GroupExpression -> simplifyNode(raw.expression)
            is PostfixExpression -> raw.copy(operand = simplifyNode(raw.operand))
            is FunctionCall -> {
                val args = raw.arguments.map(::simplifyNode)
                if (raw.name == "ln" && args.size == 1) {
                    val arg = args.single()
                    if (arg is NumberLiteral && arg.value == Rational.ONE) return num(Rational.ZERO)
                    if (arg is Constant && arg.name.equals("e", ignoreCase = true)) return num(Rational.ONE)
                }
                raw.copy(arguments = args)
            }
            is UnaryExpression -> {
                val op = simplifyNode(raw.operand)
                when (raw.operator) {
                    UnaryOperator.PLUS -> op
                    UnaryOperator.MINUS -> when {
                        op is NumberLiteral -> num(-op.value)
                        op is UnaryExpression && op.operator == UnaryOperator.MINUS -> op.operand
                        else -> UnaryExpression(UnaryOperator.MINUS, op, raw.sourceRange)
                    }
                    UnaryOperator.SQUARE_ROOT -> {
                        if (op is NumberLiteral && op.value.numerator.signum() >= 0) {
                            val exact = Factorizer.exactSquareRoot(op.value)
                            if (exact != null) return num(exact)
                        }
                        UnaryExpression(UnaryOperator.SQUARE_ROOT, op, raw.sourceRange)
                    }
                }
            }
            is BinaryExpression -> simplifyBinary(raw.operator, simplifyNode(raw.left), simplifyNode(raw.right), raw.sourceRange)
        }
    }

    private fun simplifyBinary(op: BinaryOperator, l: ExpressionNode, r: ExpressionNode, range: SourceRange): ExpressionNode {
        // If pure polynomial expression, simplify identically with exact Polynomial!
        val candidate = BinaryExpression(op, l, r, range)
        val poly = runCatching { Polynomial.fromAst(candidate) }.getOrNull()
        if (poly != null) return poly.toAst()

        return when (op) {
            BinaryOperator.ADD -> simplifySum(candidate)
            BinaryOperator.SUBTRACT -> simplifySum(candidate)
            BinaryOperator.MULTIPLY -> when {
                isConst(l, Rational.ZERO) || isConst(r, Rational.ZERO) -> num(Rational.ZERO)
                isConst(l, Rational.ONE) -> r
                isConst(r, Rational.ONE) -> l
                isConst(l, -Rational.ONE) -> simplifyNode(neg(r))
                isConst(r, -Rational.ONE) -> simplifyNode(neg(l))
                l is NumberLiteral && r is NumberLiteral -> num(l.value * r.value)
                l is NumberLiteral && r is BinaryExpression && r.operator == BinaryOperator.MULTIPLY && r.left is NumberLiteral ->
                    simplifyBinary(BinaryOperator.MULTIPLY, num(l.value * r.left.value), r.right, range)
                r is NumberLiteral && l !is NumberLiteral -> simplifyBinary(BinaryOperator.MULTIPLY, r, l, range)
                l == r -> simplifyBinary(BinaryOperator.POWER, l, num(Rational.of(2)), range)
                else -> candidate
            }
            BinaryOperator.DIVIDE -> when {
                isConst(r, Rational.ZERO) -> throw DivisionByZero(range)
                isConst(l, Rational.ZERO) -> num(Rational.ZERO)
                isConst(r, Rational.ONE) -> l
                isConst(r, -Rational.ONE) -> simplifyNode(neg(l))
                l is NumberLiteral && r is NumberLiteral -> num(l.value / r.value)
                else -> candidate
            }
            BinaryOperator.POWER -> when {
                isConst(r, Rational.ZERO) -> num(Rational.ONE)
                isConst(r, Rational.ONE) -> l
                isConst(l, Rational.ONE) -> num(Rational.ONE)
                l is NumberLiteral && r is NumberLiteral && r.value.isInteger() && abs(r.value.numerator.toLong()) <= 20 ->
                    runCatching { num(l.value.pow(r.value.numerator.toInt())) }.getOrElse { candidate }
                else -> candidate
            }
        }
    }

    private fun simplifySum(node: ExpressionNode): ExpressionNode {
        // Flatten + / - and combine like terms (coeff * coreNode)
        val flat = mutableListOf<Pair<Boolean, ExpressionNode>>() // true = positive
        fun collect(cur: ExpressionNode, pos: Boolean) {
            if (cur is BinaryExpression && (cur.operator == BinaryOperator.ADD || cur.operator == BinaryOperator.SUBTRACT)) {
                collect(cur.left, pos)
                collect(cur.right, if (cur.operator == BinaryOperator.ADD) pos else !pos)
            } else {
                flat += pos to cur
            }
        }
        collect(node, true)

        var constTotal = Rational.ZERO
        val grouped = LinkedHashMap<ExpressionNode, Rational>()
        for ((pos, item) in flat) {
            var sign = if (pos) Rational.ONE else -Rational.ONE
            var core = item
            while (core is UnaryExpression && (core.operator == UnaryOperator.MINUS || core.operator == UnaryOperator.PLUS)) {
                if (core.operator == UnaryOperator.MINUS) sign = -sign
                core = core.operand
            }
            if (core is NumberLiteral) {
                constTotal += sign * core.value
                continue
            }
            val (coeff, base) = extractNumericCoeff(core)
            val effectiveCoeff = sign * coeff
            grouped[base] = (grouped[base] ?: Rational.ZERO) + effectiveCoeff
        }

        val terms = mutableListOf<Pair<Rational, ExpressionNode>>()
        grouped.forEach { (base, coeff) ->
            if (coeff != Rational.ZERO) terms += coeff to base
        }
        if (constTotal != Rational.ZERO) terms += constTotal to num(Rational.ONE)
        if (terms.isEmpty()) return num(Rational.ZERO)

        fun buildSignedTerm(coeff: Rational, base: ExpressionNode): Pair<Boolean, ExpressionNode> {
            val isNeg = coeff.numerator.signum() < 0
            val absC = coeff.abs()
            val expr = when {
                base == num(Rational.ONE) -> num(absC)
                absC == Rational.ONE -> base
                else -> BinaryExpression(BinaryOperator.MULTIPLY, num(absC), base, zeroRange)
            }
            return isNeg to expr
        }

        val (firstNeg, firstExpr) = buildSignedTerm(terms[0].first, terms[0].second)
        var acc: ExpressionNode = if (firstNeg) neg(firstExpr) else firstExpr
        for (i in 1 until terms.size) {
            val (negSign, tExpr) = buildSignedTerm(terms[i].first, terms[i].second)
            acc = if (negSign) sub(acc, tExpr) else add(acc, tExpr)
        }
        return acc
    }

    private fun extractNumericCoeff(node: ExpressionNode): Pair<Rational, ExpressionNode> = when (node) {
        is BinaryExpression -> when {
            node.operator == BinaryOperator.MULTIPLY && node.left is NumberLiteral ->
                node.left.value to node.right
            node.operator == BinaryOperator.MULTIPLY && node.right is NumberLiteral ->
                node.right.value to node.left
            node.operator == BinaryOperator.DIVIDE && node.right is NumberLiteral && node.right.value != Rational.ZERO -> {
                val (innerC, innerB) = extractNumericCoeff(node.left)
                (innerC / node.right.value) to innerB
            }
            else -> Rational.ONE to node
        }
        else -> Rational.ONE to node
    }

    private fun splitNumeratorDenominator(node: ExpressionNode): Pair<ExpressionNode, ExpressionNode> =
        if (node is BinaryExpression && node.operator == BinaryOperator.DIVIDE) {
            node.left to node.right
        } else {
            node to num(Rational.ONE)
        }

    // --- Helpers ---

    private fun renderClean(node: ExpressionNode): String = renderNode(simplifyNode(node))

    private fun extractVarName(node: ExpressionNode): String? {
        val c = unwrap(node) as? Constant ?: return null
        if (FunctionRegistry.isConstant(c.name)) return null
        return c.name.lowercase()
    }

    private fun extractAffine(node: ExpressionNode, varName: String): Pair<Rational, Rational>? {
        val poly = runCatching { Polynomial.fromAst(node) }.getOrNull() ?: return null
        if (poly.degree != 1 || (poly.variables - varName).isNotEmpty()) return null
        val a = poly.coefficient(varName, 1)
        if (a == Rational.ZERO) return null
        val b = poly.terms[Monomial.ONE] ?: Rational.ZERO
        return a to b
    }

    private fun evalExactConstant(node: ExpressionNode): Rational? {
        val res = runCatching { NumericExpressionEngine.evaluateTreeValue(node, AngleMode.RAD) }.getOrNull()
        return (res as? NumericValue.Exact)?.value
    }

    private fun substituteVar(node: ExpressionNode, varName: String, replacement: ExpressionNode): ExpressionNode = when (node) {
        is Constant -> if (node.name.equals(varName, ignoreCase = true)) replacement else node
        is GroupExpression -> GroupExpression(substituteVar(node.expression, varName, replacement), node.sourceRange)
        is UnaryExpression -> node.copy(operand = substituteVar(node.operand, varName, replacement))
        is PostfixExpression -> node.copy(operand = substituteVar(node.operand, varName, replacement))
        is BinaryExpression -> node.copy(left = substituteVar(node.left, varName, replacement), right = substituteVar(node.right, varName, replacement))
        is FunctionCall -> node.copy(arguments = node.arguments.map { substituteVar(it, varName, replacement) })
        else -> node
    }

    private fun evalForVar(node: ExpressionNode, varName: String, x: Double): Double = when (node) {
        is Constant -> when (node.name.lowercase()) {
            varName -> x
            "pi", "π" -> PI
            "e" -> kotlin.math.E
            else -> Double.NaN
        }
        is NumberLiteral -> runCatching { node.value.toDoubleChecked() }.getOrElse { Double.NaN }
        is GroupExpression -> evalForVar(node.expression, varName, x)
        is UnaryExpression -> {
            val v = evalForVar(node.operand, varName, x)
            when (node.operator) {
                UnaryOperator.PLUS -> v
                UnaryOperator.MINUS -> -v
                UnaryOperator.SQUARE_ROOT -> if (v < 0.0) Double.NaN else kotlin.math.sqrt(v)
            }
        }
        is BinaryExpression -> {
            val l = evalForVar(node.left, varName, x)
            val r = evalForVar(node.right, varName, x)
            when (node.operator) {
                BinaryOperator.ADD -> l + r
                BinaryOperator.SUBTRACT -> l - r
                BinaryOperator.MULTIPLY -> l * r
                BinaryOperator.DIVIDE -> if (abs(r) < 1e-14) Double.NaN else l / r
                BinaryOperator.POWER -> l.pow(r)
            }
        }
        is PostfixExpression -> {
            val v = evalForVar(node.operand, varName, x)
            if (node.operator == PostfixOperator.PERCENT) v / 100.0 else Double.NaN
        }
        is FunctionCall -> {
            val substituted = substituteVar(node, varName, NumberLiteral(Rational.ZERO, "0", zeroRange))
            // Reuse GraphEngine when varName is "x", else substituteVar cleanly
            if (varName == "x") GraphEngine.evalFast(node, x, AngleMode.RAD)
            else {
                val lit = NumberLiteral(Rational.fromDecimalLiteral(NumericExpressionEngine.formatApproximation(x, 12)), "0", zeroRange)
                val replaced = substituteVar(node, varName, lit)
                GraphEngine.evalFast(replaced, 0.0, AngleMode.RAD)
            }
        }
    }

    private fun infinitySign(node: ExpressionNode): Int = when (node) {
        is Constant -> if (node.name == "∞" || node.name.equals("inf", ignoreCase = true)) 1 else 0
        is UnaryExpression -> when (node.operator) {
            UnaryOperator.PLUS -> infinitySign(node.operand)
            UnaryOperator.MINUS -> -infinitySign(node.operand)
            else -> 0
        }
        is GroupExpression -> infinitySign(node.expression)
        else -> 0
    }

    private fun recognizeSmallRational(value: Double, maxDen: Long = 10000L, tol: Double = 1e-9): Rational? {
        if (!value.isFinite() || abs(value) > 1e6) return null
        val rounded = value.roundToLong()
        if (abs(value - rounded.toDouble()) < tol) return Rational.of(rounded)
        // Continued fraction expansion
        var x = value
        var h0 = 0L; var k0 = 1L
        var h1 = 1L; var k1 = 0L
        repeat(16) {
            val a = kotlin.math.floor(x).toLong()
            val h2 = a * h1 + h0
            val k2 = a * k1 + k0
            if (k2 > maxDen) return@repeat
            if (k2 > 0 && abs(value - h2.toDouble() / k2.toDouble()) < tol) {
                return Rational.of(BigInteger.valueOf(h2), BigInteger.valueOf(k2))
            }
            h0 = h1; k0 = k1
            h1 = h2; k1 = k2
            val frac = x - a
            if (abs(frac) < 1e-13) return@repeat
            x = 1.0 / frac
        }
        return null
    }

    private fun containsVariable(node: ExpressionNode, varName: String): Boolean = when (node) {
        is Constant -> node.name.equals(varName, ignoreCase = true)
        is GroupExpression -> containsVariable(node.expression, varName)
        is UnaryExpression -> containsVariable(node.operand, varName)
        is PostfixExpression -> containsVariable(node.operand, varName)
        is BinaryExpression -> containsVariable(node.left, varName) || containsVariable(node.right, varName)
        is FunctionCall -> node.arguments.any { containsVariable(it, varName) }
        else -> false
    }

    private fun containsUnknownVars(node: ExpressionNode): Boolean = when (node) {
        is Constant -> !FunctionRegistry.isConstant(node.name)
        is GroupExpression -> containsUnknownVars(node.expression)
        is UnaryExpression -> containsUnknownVars(node.operand)
        is PostfixExpression -> containsUnknownVars(node.operand)
        is BinaryExpression -> containsUnknownVars(node.left) || containsUnknownVars(node.right)
        is FunctionCall -> node.arguments.any(::containsUnknownVars)
        else -> false
    }

    private fun asDouble(v: NumericValue): Double = when (v) {
        is NumericValue.Exact -> v.value.toDoubleChecked()
        is NumericValue.Approximate -> v.value
    }

    private fun unwrap(node: ExpressionNode): ExpressionNode =
        if (node is GroupExpression) unwrap(node.expression) else node

    private fun isConst(node: ExpressionNode, target: Rational): Boolean =
        node is NumberLiteral && node.value == target

    private fun num(r: Rational) = NumberLiteral(r, r.toString(), zeroRange)
    private fun neg(e: ExpressionNode) = UnaryExpression(UnaryOperator.MINUS, e, zeroRange)
    private fun sqrtNode(e: ExpressionNode) = UnaryExpression(UnaryOperator.SQUARE_ROOT, e, zeroRange)
    private fun add(l: ExpressionNode, r: ExpressionNode) = BinaryExpression(BinaryOperator.ADD, l, r, zeroRange)
    private fun sub(l: ExpressionNode, r: ExpressionNode) = BinaryExpression(BinaryOperator.SUBTRACT, l, r, zeroRange)
    private fun mul(l: ExpressionNode, r: ExpressionNode) = BinaryExpression(BinaryOperator.MULTIPLY, l, r, zeroRange)
    private fun div(l: ExpressionNode, r: ExpressionNode) = BinaryExpression(BinaryOperator.DIVIDE, l, r, zeroRange)
    private fun pow(l: ExpressionNode, r: ExpressionNode) = BinaryExpression(BinaryOperator.POWER, l, r, zeroRange)
    private fun fn(name: String, vararg args: ExpressionNode) = FunctionCall(name, args.toList(), zeroRange)
}
