package com.mathflow.app.engine

import java.math.BigInteger
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToLong
internal fun CalculusEngine.solveSeries(
    call: FunctionCall,
    isProduct: Boolean,
    angleMode: AngleMode,
    budget: CalculationBudget
): MathResult {
    if (call.arguments.size != 4) {
        return MathResult.Failure(
            EngineStrings.t("${call.name} принимает 4 аргумента", "${call.name} takes 4 arguments"),
            call.sourceRange.start,
            call.sourceRange
        )
    }
    val exprNode = call.arguments[0]
    val varName = extractVarName(call.arguments[1])
        ?: return MathResult.Failure(
            EngineStrings.t("Укажите переменную индексации", "Specify the index variable"),
            call.arguments[1].sourceRange.start,
            call.arguments[1].sourceRange
        )
    val loVal = NumericExpressionEngine.evaluateTreeValue(call.arguments[2], angleMode, budget = budget)
    val hiVal = NumericExpressionEngine.evaluateTreeValue(call.arguments[3], angleMode, budget = budget)
    val loRat = (loVal as? NumericValue.Exact)?.value
    val hiRat = (hiVal as? NumericValue.Exact)?.value
    if (loRat == null || hiRat == null || !loRat.isInteger() || !hiRat.isInteger()) {
        return MathResult.Failure(
            EngineStrings.t("Границы диапазона должны быть целыми числами", "Range bounds must be integers"),
            call.sourceRange.start,
            call.sourceRange
        )
    }
    val lo = loRat.numerator.toExactLongOrNull()
        ?: return MathResult.Unsupported(EngineStrings.t("Слишком большая нижняя граница", "Lower bound is too large"))
    val hi = hiRat.numerator.toExactLongOrNull()
        ?: return MathResult.Unsupported(EngineStrings.t("Слишком большая верхняя граница", "Upper bound is too large"))
    val sym = if (isProduct) "∏" else "∑"
    val header = SolutionStep(
        if (isProduct) EngineStrings.t("Произведение", "Product") else EngineStrings.t("Сумма ряда", "Series sum"),
        "$sym($varName = $lo..$hi) ${renderClean(exprNode)}"
    )
    if (lo > hi) {
        val emptyAns = if (isProduct) "1" else "0"
        return MathResult.ExactScalar(
            emptyAns,
            steps = listOf(header, SolutionStep(EngineStrings.t("Пустой диапазон ($lo > $hi)", "Empty range ($lo > $hi)"), emptyAns))
        )
    }
    val count = hi - lo + 1L
    if (count > MAX_SERIES_TERMS) {
        return MathResult.Unsupported(
            EngineStrings.t(
                "Максимум $MAX_SERIES_TERMS шагов в ряду (задано $count)",
                "Maximum $MAX_SERIES_TERMS terms allowed in series (got $count)"
            )
        )
    }
    val value = try {
        evaluateSeriesNumeric(call, angleMode, budget, emptyMap()) { sub, subBounds ->
            NumericExpressionEngine.evaluateTreeValue(sub, angleMode, budget = budget, boundValues = subBounds)
        }
    } catch (err: NumericOverflow) {
        return MathResult.Failure(
            err.message ?: EngineStrings.t("Число превышает допустимый размер", "Number exceeds allowed size"),
            call.sourceRange.start,
            call.sourceRange
        )
    }
    return when (value) {
        is NumericValue.Exact -> {
            val txt = value.value.toString()
            MathResult.ExactScalar(
                txt,
                steps = listOf(header, SolutionStep(EngineStrings.t("Вычислено $count шагов", "Computed $count terms"), txt.replace('-', '−')))
            )
        }
        is NumericValue.Approximate -> {
            val fmt = NumericExpressionEngine.formatApproximation(value.value, 8)
            MathResult.ApproximateScalar(
                value.value,
                fmt,
                8,
                steps = listOf(header, SolutionStep(EngineStrings.t("Вычислено $count шагов", "Computed $count terms"), "≈ ${fmt.replace('-', '−')}"))
            )
        }
    }
}

internal fun CalculusEngine.evaluateSeriesNumericImpl(
    call: FunctionCall,
    angleMode: AngleMode,
    budget: CalculationBudget,
    parentBounds: Map<String, NumericValue>,
    evalSub: (ExpressionNode, Map<String, NumericValue>) -> NumericValue
): NumericValue {
    if (call.arguments.size != 4) {
        throw DomainError(EngineStrings.t("${call.name} принимает 4 аргумента", "${call.name} takes 4 arguments"), call.sourceRange)
    }
    val isProduct = call.name == "prod"
    val exprNode = call.arguments[0]
    val varName = extractVarName(call.arguments[1])
        ?: throw DomainError(EngineStrings.t("Укажите переменную индексации", "Specify the index variable"), call.arguments[1].sourceRange)
    val loVal = evalSub(call.arguments[2], parentBounds)
    val hiVal = evalSub(call.arguments[3], parentBounds)
    val loRat = (loVal as? NumericValue.Exact)?.value
    val hiRat = (hiVal as? NumericValue.Exact)?.value
    if (loRat == null || hiRat == null || !loRat.isInteger() || !hiRat.isInteger()) {
        throw DomainError(EngineStrings.t("Границы диапазона должны быть целыми числами", "Range bounds must be integers"), call.sourceRange)
    }
    val lo = loRat.numerator.toExactLongOrNull()
        ?: throw NumericOverflow(EngineStrings.t("Нижняя граница слишком велика", "Lower bound is too large"), call.sourceRange)
    val hi = hiRat.numerator.toExactLongOrNull()
        ?: throw NumericOverflow(EngineStrings.t("Верхняя граница слишком велика", "Upper bound is too large"), call.sourceRange)
    if (lo > hi) {
        return NumericValue.Exact(if (isProduct) Rational.ONE else Rational.ZERO)
    }
    val count = hi - lo + 1L
    if (count > MAX_SERIES_TERMS) {
        throw UnsupportedOperation(
            EngineStrings.t("Максимум $MAX_SERIES_TERMS шагов в ряду", "Maximum $MAX_SERIES_TERMS terms allowed in series"),
            call.sourceRange
        )
    }
    var exactAcc: Rational? = if (isProduct) Rational.ONE else Rational.ZERO
    var doubleAcc = if (isProduct) 1.0 else 0.0
    for (k in lo..hi) {
        budget.check()
        val iterBounds = parentBounds + (varName to NumericValue.Exact(Rational.of(k)))
        val term = evalSub(exprNode, iterBounds)
        if (exactAcc != null && term is NumericValue.Exact) {
            try {
                val nextExact = if (isProduct) exactAcc * term.value else exactAcc + term.value
                if (nextExact.numerator.abs().bitLength() > Rational.MAX_COMPONENT_BITS ||
                    nextExact.denominator.bitLength() > Rational.MAX_COMPONENT_BITS
                ) {
                    throw NumericOverflow(
                        EngineStrings.t(
                            "Превышено ограничение точности Rational (${Rational.MAX_COMPONENT_BITS} бит)",
                            "Rational precision limit exceeded (${Rational.MAX_COMPONENT_BITS} bits)"
                        ),
                        call.sourceRange
                    )
                }
                exactAcc = nextExact
                if (isProduct && exactAcc == Rational.ZERO) {
                    doubleAcc = 0.0
                }
            } catch (err: IllegalStateException) {
                throw NumericOverflow(
                    EngineStrings.t(
                        "Превышено ограничение точности Rational (${Rational.MAX_COMPONENT_BITS} бит)",
                        "Rational precision limit exceeded (${Rational.MAX_COMPONENT_BITS} bits)"
                    ),
                    call.sourceRange
                )
            }
        } else {
            val base = exactAcc?.let { asDouble(NumericValue.Exact(it)) } ?: doubleAcc
            exactAcc = null
            val termD = asDouble(term)
            doubleAcc = if (isProduct) base * termD else base + termD
            if (!doubleAcc.isFinite()) {
                throw NumericOverflow(EngineStrings.t("Переполнение при вычислении ряда", "Overflow while evaluating series"), call.sourceRange)
            }
        }
    }
    return if (exactAcc != null) NumericValue.Exact(exactAcc) else NumericValue.Approximate(doubleAcc)
}


internal fun CalculusEngine.solveLimit(call: FunctionCall, budget: CalculationBudget = CalculationBudgetScope.current()): MathResult {
    budget.check()
    if (call.arguments.size !in 3..4) {
        return MathResult.Failure(
            EngineStrings.t("limit принимает 3 или 4 аргумента", "limit takes 3 or 4 arguments"),
            call.sourceRange.start,
            call.sourceRange
        )
    }
    val exprNode = call.arguments[0]
    val varName = extractVarName(call.arguments[1])
        ?: return MathResult.Failure(
            EngineStrings.t("Укажите переменную предела", "Specify the limit variable"),
            call.arguments[1].sourceRange.start,
            call.arguments[1].sourceRange
        )
    val targetNode = unwrap(call.arguments[2])
    val direction = parseLimitDirection(call.arguments.getOrNull(3))

    val infSign = infinitySign(targetNode)
    if (infSign != 0) {
        return solveLimitAtInfinity(exprNode, varName, positiveInf = infSign > 0)
    }

    val targetVal = NumericExpressionEngine.evaluateTreeValue(targetNode, AngleMode.RAD, budget = budget)
    val a = asDouble(targetVal)

    // Exact rational function evaluation at x = a (or removable 0/0 via polynomial division / L'Hopital)
    if (targetVal is NumericValue.Exact) {
        val ratLimit = tryExactRationalLimit(exprNode, varName, targetVal.value, budget, direction)
        if (ratLimit != null) return ratLimit
    }

    return solveFiniteLimitWithLHopital(exprNode, varName, a, budget, direction)
}

internal fun CalculusEngine.parseLimitDirection(node: ExpressionNode?): LimitDirection {
    if (node == null) return LimitDirection.BOTH
    val u = unwrap(node)
    return when {
        u is Constant && u.name.equals("left", ignoreCase = true) -> LimitDirection.LEFT
        u is Constant && u.name.equals("right", ignoreCase = true) -> LimitDirection.RIGHT
        u is NumberLiteral && u.value == Rational.ONE -> LimitDirection.RIGHT
        u is UnaryExpression && u.operator == UnaryOperator.MINUS && u.operand is NumberLiteral && u.operand.value == Rational.ONE -> LimitDirection.LEFT
        else -> LimitDirection.BOTH
    }
}

internal fun CalculusEngine.directionSuffix(direction: LimitDirection): String = when (direction) {
    LimitDirection.LEFT -> "⁻"
    LimitDirection.RIGHT -> "⁺"
    LimitDirection.BOTH -> ""
}

internal fun CalculusEngine.tryExactRationalLimit(
    node: ExpressionNode,
    varName: String,
    target: Rational,
    budget: CalculationBudget,
    direction: LimitDirection = LimitDirection.BOTH
): MathResult? {
    val ratio = splitNumeratorDenominator(simplifyNode(node))
    val numPoly = runCatchingRespectingCancellation { Polynomial.fromAst(ratio.first) }.getOrNull() ?: return null
    val denPoly = runCatchingRespectingCancellation { Polynomial.fromAst(ratio.second) }.getOrNull() ?: return null
    if ((numPoly.variables + denPoly.variables - varName).isNotEmpty()) return null

    val headerStep = SolutionStep(EngineStrings.t("Предел", "Limit"), "lim[$varName → $target${directionSuffix(direction)}] (${renderClean(node)})")
    var p = numPoly
    var q = denPoly
    var lhopitalIter = 0
    repeat(4) {
        budget.check()
        val qVal = q.evaluate(mapOf(varName to target)) ?: return null
        val pVal = p.evaluate(mapOf(varName to target)) ?: return null
        if (qVal != Rational.ZERO) {
            val value = (pVal / qVal).toString()
            val steps = buildList {
                add(headerStep)
                if (lhopitalIter > 0) {
                    add(SolutionStep(EngineStrings.t("Неопределённость", "Indeterminate form"), "0 / 0"))
                    add(
                        SolutionStep(
                            EngineStrings.t("Правило Лопиталя (×$lhopitalIter)", "L'Hôpital's rule (×$lhopitalIter)"),
                            "(${renderClean(p.toAst())}) / (${renderClean(q.toAst())})"
                        )
                    )
                }
                add(
                    SolutionStep(
                        EngineStrings.t("Подстановка $varName = $target", "Substitution $varName = $target"),
                        "($pVal) / ($qVal) = $value"
                    )
                )
            }
            return MathResult.ExactScalar(value, steps = steps)
        }
        if (pVal != Rational.ZERO) {
            // Nonzero / 0 -> verify +/- infinity or Does Not Exist
            return null
        }
        // 0 / 0: apply L'Hopital on polynomials
        p = diffPolynomial(p, varName)
        q = diffPolynomial(q, varName)
        lhopitalIter++
        if (q.isZero && !p.isZero) return MathResult.Undefined(EngineStrings.t("Предел не существует", "Limit does not exist"))
    }
    return null
}

internal fun CalculusEngine.solveFiniteLimitWithLHopital(
    exprNode: ExpressionNode,
    varName: String,
    a: Double,
    budget: CalculationBudget,
    direction: LimitDirection = LimitDirection.BOTH
): MathResult {
    budget.check()
    val aText = NumericExpressionEngine.formatApproximation(a, 6).replace('-', '−')
    val dirSuffix = directionSuffix(direction)
    val headerStep = SolutionStep(EngineStrings.t("Предел", "Limit"), "lim[$varName → $aText$dirSuffix] (${renderClean(exprNode)})")
    val left1 = evalForVar(exprNode, varName, a - 1e-4)
    val left2 = evalForVar(exprNode, varName, a - 1e-6)
    val left3 = evalForVar(exprNode, varName, a - 1e-8)
    val right1 = evalForVar(exprNode, varName, a + 1e-4)
    val right2 = evalForVar(exprNode, varName, a + 1e-6)
    val right3 = evalForVar(exprNode, varName, a + 1e-8)
    val direct = evalForVar(exprNode, varName, a)

    // L'Hopital symbolic up to 3 iterations if ratio N/D gives 0/0 or inf/inf at target
    val ratio = splitNumeratorDenominator(exprNode)
    if (ratio.second != NumberLiteral(Rational.ONE, "1", zeroRange)) {
        var curN = simplifyNode(ratio.first)
        var curD = simplifyNode(ratio.second)
        for (iter in 0..3) {
            budget.check()
            val nVal = evalForVar(curN, varName, a)
            val dVal = evalForVar(curD, varName, a)
            if (nVal.isFinite() && dVal.isFinite() && abs(dVal) > 1e-11) {
                val v = nVal / dVal
                if (v.isFinite()) {
                    val lOk = direction == LimitDirection.RIGHT || !left2.isFinite() || abs(left2 - v) < 1e-2
                    val rOk = direction == LimitDirection.LEFT || !right2.isFinite() || abs(right2 - v) < 1e-2
                    if (iter == 0 || (lOk && rOk)) {
                        val midStep = if (iter > 0) {
                            listOf(
                                SolutionStep(EngineStrings.t("Неопределённость", "Indeterminate form"), "0 / 0"),
                                SolutionStep(
                                    EngineStrings.t("Правило Лопиталя (×$iter)", "L'Hôpital's rule (×$iter)"),
                                    "(${renderClean(curN)}) / (${renderClean(curD)})"
                                )
                            )
                        } else {
                            listOf(SolutionStep(EngineStrings.t("Подстановка", "Substitution"), "$varName → $aText$dirSuffix"))
                        }
                        return formatNumericLimit(v, listOf(headerStep) + midStep)
                    }
                }
            }
            val isZeroOverZero = (!nVal.isFinite() || abs(nVal) < 1e-7) && (!dVal.isFinite() || abs(dVal) < 1e-7)
            if (!isZeroOverZero) break
            curN = diffAst(curN, varName)
            curD = diffAst(curD, varName)
        }
    }

    if (direction == LimitDirection.LEFT) {
        if (direct.isFinite() && left2.isFinite() && left3.isFinite() &&
            abs(left3 - direct) < 1e-2 && abs(left2 - direct) < 1e-1
        ) {
            return formatNumericLimit(direct, listOf(headerStep, SolutionStep(EngineStrings.t("Непрерывность слева", "Left continuity"), "f($aText⁻)")))
        }
        if (left2.isFinite() && left3.isFinite()) {
            if (abs(left3 - left2) < 1e-3 && abs(left2 - left1) < 1e-1) {
                return formatNumericLimit(left3, listOf(headerStep, SolutionStep(EngineStrings.t("Предел слева", "Left-hand limit"), "$varName → $aText⁻")))
            }
            if (abs(left3) > 1e5 && abs(left3) > abs(left1) * 10.0) {
                val res = if (left3 > 0) "+∞" else "−∞"
                return MathResult.CalculusResult(
                    "limit",
                    res,
                    steps = listOf(headerStep, SolutionStep(EngineStrings.t("Расходимость слева", "Left divergence"), "$varName → $aText⁻ ⇒ $res"))
                )
            }
        }
        return MathResult.Undefined(EngineStrings.t("Предел слева не существует", "Left-hand limit does not exist"))
    }

    if (direction == LimitDirection.RIGHT) {
        if (direct.isFinite() && right2.isFinite() && right3.isFinite() &&
            abs(right3 - direct) < 1e-2 && abs(right2 - direct) < 1e-1
        ) {
            return formatNumericLimit(direct, listOf(headerStep, SolutionStep(EngineStrings.t("Непрерывность справа", "Right continuity"), "f($aText⁺)")))
        }
        if (right2.isFinite() && right3.isFinite()) {
            if (abs(right3 - right2) < 1e-3 && abs(right2 - right1) < 1e-1) {
                return formatNumericLimit(right3, listOf(headerStep, SolutionStep(EngineStrings.t("Предел справа", "Right-hand limit"), "$varName → $aText⁺")))
            }
            if (abs(right3) > 1e5 && abs(right3) > abs(right1) * 10.0) {
                val res = if (right3 > 0) "+∞" else "−∞"
                return MathResult.CalculusResult(
                    "limit",
                    res,
                    steps = listOf(headerStep, SolutionStep(EngineStrings.t("Расходимость справа", "Right divergence"), "$varName → $aText⁺ ⇒ $res"))
                )
            }
        }
        return MathResult.Undefined(EngineStrings.t("Предел справа не существует", "Right-hand limit does not exist"))
    }

    // Check direct continuity
    if (direct.isFinite() && left2.isFinite() && right2.isFinite() &&
        abs(left2 - direct) < 1e-3 && abs(right2 - direct) < 1e-3
    ) {
        return formatNumericLimit(direct, listOf(headerStep, SolutionStep(EngineStrings.t("Непрерывность", "Continuity"), "f($aText)")))
    }

    // Check if both left and right converge to the same finite limit
    if (left1.isFinite() && left2.isFinite() && right1.isFinite() && right2.isFinite()) {
        val leftStable = abs(left2 - left1) < 1e-2
        val rightStable = abs(right2 - right1) < 1e-2
        if (leftStable && rightStable && abs(left2 - right2) < 1e-3) {
            return formatNumericLimit(
                0.5 * (left2 + right2),
                listOf(
                    headerStep,
                    SolutionStep(
                        EngineStrings.t("Односторонние пределы", "One-sided limits"),
                        EngineStrings.t("$varName → $aText⁻  и  $varName → $aText⁺", "$varName → $aText⁻  and  $varName → $aText⁺")
                    )
                )
            )
        }
        if (leftStable && rightStable && abs(left2 - right2) > 1e-2) {
            return MathResult.Undefined(
                EngineStrings.t("Предел не существует (разные пределы слева и справа)", "Limit does not exist (left and right limits differ)")
            )
        }
    }

    // Check blow-up (+inf / -inf / DNE)
    if ((!left2.isFinite() || abs(left2) > 1e4) && (!right2.isFinite() || abs(right2) > 1e4)) {
        if (left2.isFinite() && right2.isFinite() && left2 * right2 < 0.0) {
            return MathResult.Undefined(
                EngineStrings.t("Предел не существует (разные пределы слева и справа)", "Limit does not exist (left and right limits differ)")
            )
        }
        if (left2.isFinite() && right2.isFinite()) {
            val res = if (left2 > 0) "+∞" else "−∞"
            return MathResult.CalculusResult(
                "limit",
                res,
                steps = listOf(headerStep, SolutionStep(EngineStrings.t("Расходимость", "Divergence"), "$varName → $aText ⇒ $res"))
            )
        }
    }
    return MathResult.Undefined(EngineStrings.t("Предел не существует", "Limit does not exist"))
}

internal fun CalculusEngine.solveLimitAtInfinity(exprNode: ExpressionNode, varName: String, positiveInf: Boolean): MathResult {
    val infStr = if (positiveInf) "+∞" else "−∞"
    val headerStep = SolutionStep(
        EngineStrings.t("Предел на бесконечности", "Limit at infinity"),
        "lim[$varName → $infStr] (${renderClean(exprNode)})"
    )
    // Exact polynomial ratio check
    val ratio = splitNumeratorDenominator(simplifyNode(exprNode))
    val numPoly = runCatching { Polynomial.fromAst(ratio.first) }.getOrNull()
    val denPoly = runCatching { Polynomial.fromAst(ratio.second) }.getOrNull()
    if (numPoly != null && denPoly != null && !denPoly.isZero && (numPoly.variables + denPoly.variables - varName).isEmpty()) {
        val degN = numPoly.degree
        val degD = denPoly.degree
        val degStep = SolutionStep(EngineStrings.t("Степени многочленов", "Polynomial degrees"), "deg P = $degN;  deg Q = $degD")
        return when {
            numPoly.isZero -> MathResult.ExactScalar("0", steps = listOf(headerStep, SolutionStep(EngineStrings.t("Ответ", "Answer"), "0")))
            degN < degD -> MathResult.ExactScalar("0", steps = listOf(headerStep, degStep, SolutionStep(EngineStrings.t("Ответ", "Answer"), "deg P < deg Q ⇒ 0")))
            degN == degD -> {
                val cN = numPoly.coefficient(varName, degN)
                val cD = denPoly.coefficient(varName, degD)
                val ans = (cN / cD).toString()
                MathResult.ExactScalar(
                    ans,
                    steps = listOf(
                        headerStep,
                        degStep,
                        SolutionStep(EngineStrings.t("Отношение старших коэффициентов", "Ratio of leading coefficients"), "($cN) / ($cD) = $ans")
                    )
                )
            }
            else -> {
                val leadSign = (numPoly.coefficient(varName, degN) / denPoly.coefficient(varName, degD)).numerator.signum()
                val diffDeg = degN - degD
                val sign = if (!positiveInf && diffDeg % 2 != 0) -leadSign else leadSign
                val infRes = if (sign >= 0) "+∞" else "−∞"
                MathResult.CalculusResult(
                    "limit",
                    infRes,
                    steps = listOf(headerStep, degStep, SolutionStep(EngineStrings.t("Ответ", "Answer"), "deg P > deg Q ⇒ $infRes"))
                )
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
            return formatNumericLimit(
                v3,
                listOf(
                    headerStep,
                    SolutionStep(EngineStrings.t("Стабилизация при |$varName| → ∞", "Stabilization as |$varName| → ∞"), "$varName → $infStr")
                )
            )
        }
        if (abs(v3) > abs(v2) * 1.5 && abs(v2) > abs(v1) * 1.5 && abs(v3) > 1e4) {
            val infRes = if (v3 > 0) "+∞" else "−∞"
            return MathResult.CalculusResult(
                "limit",
                infRes,
                steps = listOf(headerStep, SolutionStep(EngineStrings.t("Рост без границ", "Unbounded growth"), "$varName → $infStr ⇒ $infRes"))
            )
        }
    }
    return MathResult.Undefined(EngineStrings.t("Предел не существует", "Limit does not exist"))
}

internal fun CalculusEngine.formatNumericLimit(value: Double, prefixSteps: List<SolutionStep> = emptyList()): MathResult {
    val rat = recognizeSmallRational(value)
    if (rat != null && abs(value - rat.toDoubleChecked()) < 1e-6) {
        return MathResult.ExactScalar(
            rat.toString(),
            steps = prefixSteps + SolutionStep(EngineStrings.t("Предел", "Limit"), rat.toString().replace('-', '−'))
        )
    }
    val formatted = NumericExpressionEngine.formatApproximation(value, 8)
    return MathResult.ApproximateScalar(
        value,
        formatted,
        8,
        steps = prefixSteps + SolutionStep(EngineStrings.t("Предел", "Limit"), formatted.replace('-', '−'))
    )
}

// --- Symbolic differentiation rules ---

