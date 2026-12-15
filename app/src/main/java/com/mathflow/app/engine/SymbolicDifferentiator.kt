package com.mathflow.app.engine

import java.math.BigInteger
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToLong
internal fun CalculusEngine.solvePartialDerivativeCall(call: FunctionCall): MathResult {
    if (call.arguments.size != 2) {
        return MathResult.Failure(
            EngineStrings.t(
                "pdiff принимает 2 аргумента: pdiff(выражение; переменная)",
                "pdiff takes 2 arguments: pdiff(expression; variable)"
            ),
            call.sourceRange.start,
            call.sourceRange
        )
    }
    val varName = extractVarName(call.arguments[1])
        ?: return MathResult.Failure(
            EngineStrings.t("Укажите переменную дифференцирования", "Specify the differentiation variable"),
            call.arguments[1].sourceRange.start,
            call.arguments[1].sourceRange
        )
    val res = partialDiff(renderClean(call.arguments[0]), varName)
    return MathResult.CalculusResult(
        operation = "pdiff",
        display = res.derivative,
        sourceFunction = res.expression,
        derivativeFunction = res.derivative,
        steps = res.steps
    )
}

internal fun CalculusEngine.solveGradientCall(call: FunctionCall): MathResult {
    if (call.arguments.isEmpty()) {
        return MathResult.Failure(
            EngineStrings.t(
                "grad принимает выражение и (необязательно) переменные",
                "grad takes an expression and (optionally) variables"
            ),
            call.sourceRange.start,
            call.sourceRange
        )
    }
    val vars = call.arguments.drop(1).mapNotNull { extractVarName(it) }
    val res = gradient(renderClean(call.arguments[0]), vars)
    return MathResult.CalculusResult(
        operation = "grad",
        display = res.formattedVector,
        sourceFunction = res.expression,
        derivativeFunction = res.formattedVector,
        steps = res.steps
    )
}

internal fun CalculusEngine.solveDerivative(call: FunctionCall): MathResult {
    if (call.arguments.size !in 2..3) {
        return MathResult.Failure(
            EngineStrings.t("diff принимает 2 или 3 аргумента", "diff takes 2 or 3 arguments"),
            call.sourceRange.start,
            call.sourceRange
        )
    }
    val exprNode = call.arguments[0]
    val varName = extractVarName(call.arguments[1])
        ?: return MathResult.Failure(
            EngineStrings.t("Укажите переменную дифференцирования", "Specify the differentiation variable"),
            call.arguments[1].sourceRange.start,
            call.arguments[1].sourceRange
        )
    val exprText = renderClean(exprNode)
    val derivAst = diffAst(exprNode, varName)
    val derivText = renderClean(derivAst)

    fun buildDiffSteps(finalDisplay: String, pointText: String? = null): List<SolutionStep> = buildList {
        add(SolutionStep(EngineStrings.t("Исходная функция", "Original function"), "f($varName) = $exprText"))
        add(detectDiffRuleStep(exprNode, varName, derivText))
        add(SolutionStep(EngineStrings.t("Производная", "Derivative"), "f'($varName) = $derivText"))
        if (pointText != null) {
            add(SolutionStep(EngineStrings.t("Подстановка точки", "Point evaluation"), "f'($pointText) = $finalDisplay"))
        }
    }

    if (call.arguments.size == 3) {
        val pointNode = call.arguments[2]
        val pointText = renderClean(pointNode)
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
                sourceFunction = exprText,
                derivativeFunction = derivText,
                approximateValue = derivText,
                steps = buildDiffSteps(pointHint, pointText)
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
                sourceFunction = exprText,
                derivativeFunction = evaluated.value,
                steps = buildDiffSteps(evaluated.value)
            )
            is MathResult.ApproximateScalar -> return MathResult.CalculusResult(
                operation = "diff",
                display = derivText,
                sourceFunction = exprText,
                derivativeFunction = derivText,
                approximateValue = evaluated.formatted,
                steps = buildDiffSteps(derivText)
            )
            else -> Unit
        }
    }

    return MathResult.CalculusResult(
        operation = "diff",
        display = derivText,
        sourceFunction = exprText,
        derivativeFunction = derivText,
        steps = buildDiffSteps(derivText)
    )
}

internal fun CalculusEngine.solveNthDerivative(call: FunctionCall, budget: CalculationBudget): MathResult {
    if (call.arguments.size !in 3..4) {
        return MathResult.Failure(
            EngineStrings.t("diffn принимает 3 или 4 аргумента", "diffn takes 3 or 4 arguments"),
            call.sourceRange.start,
            call.sourceRange
        )
    }
    val exprNode = call.arguments[0]
    val varName = extractVarName(call.arguments[1])
        ?: return MathResult.Failure(
            EngineStrings.t("Укажите переменную дифференцирования", "Specify the differentiation variable"),
            call.arguments[1].sourceRange.start,
            call.arguments[1].sourceRange
        )
    val orderVal = NumericExpressionEngine.evaluateTreeValue(call.arguments[2], AngleMode.RAD, budget = budget)
    val orderRat = (orderVal as? NumericValue.Exact)?.value
    if (orderRat == null || !orderRat.isInteger()) {
        return MathResult.Failure(
            EngineStrings.t(
                "Порядок производной должен быть целым числом от 1 до 5",
                "Derivative order must be an integer from 1 to 5"
            ),
            call.arguments[2].sourceRange.start,
            call.arguments[2].sourceRange
        )
    }
    val orderLong = orderRat.numerator.toExactLongOrNull() ?: -1L
    if (orderLong !in 1L..5L) {
        return MathResult.Unsupported(EngineStrings.t("Поддерживаются производные порядка от 1 до 5", "Derivatives of order 1 to 5 are supported"))
    }
    val order = orderLong.toInt()
    if (order == 1 && call.arguments.size == 3) {
        return solveDerivative(FunctionCall("diff", listOf(exprNode, call.arguments[1]), call.sourceRange))
    }
    val exprText = renderClean(exprNode)
    val steps = mutableListOf(SolutionStep(EngineStrings.t("Исходная функция", "Original function"), "f($varName) = $exprText"))
    var current = unwrap(exprNode)
    for (stepIdx in 1..order) {
        budget.check()
        current = diffAst(current, varName)
        if (astNodeCount(current) > 750) {
            return MathResult.Unsupported(
                EngineStrings.t(
                    "Выражение для ${stepIdx}-й производной слишком сложное",
                    "Expression for derivative of order $stepIdx is too complex"
                )
            )
        }
        steps += SolutionStep(
            EngineStrings.t("${stepIdx}-я производная", "Derivative of order $stepIdx"),
            "${derivativeLabel(varName, stepIdx)} = ${renderClean(current)}"
        )
    }
    val derivText = renderClean(current)
    if (call.arguments.size == 4) {
        val pointNode = call.arguments[3]
        val pointText = renderClean(pointNode)
        val substituted = substituteVar(current, varName, pointNode)
        val evaluated = NumericExpressionEngine.evaluateTree(substituted, NumericRequest(renderClean(substituted), AngleMode.RAD), budget)
        val pointHint = when (evaluated) {
            is MathResult.ExactScalar -> evaluated.value
            is MathResult.ApproximateScalar -> evaluated.formatted
            else -> null
        }
        if (pointHint != null) {
            steps += SolutionStep(
                EngineStrings.t("Значение в точке $pointText", "Value at $pointText"),
                "${derivativeLabel(pointText, order)} = $pointHint"
            )
            return MathResult.CalculusResult(
                operation = "diff",
                display = pointHint,
                sourceFunction = exprText,
                derivativeFunction = derivText,
                approximateValue = derivText,
                steps = steps
            )
        }
    }
    if (!containsVariable(current, varName) && !containsUnknownVars(current)) {
        val evaluated = NumericExpressionEngine.evaluateTree(current, NumericRequest(derivText, AngleMode.RAD), budget)
        when (evaluated) {
            is MathResult.ExactScalar -> return MathResult.CalculusResult(
                operation = "diff",
                display = evaluated.value,
                sourceFunction = exprText,
                derivativeFunction = evaluated.value,
                steps = steps
            )
            is MathResult.ApproximateScalar -> return MathResult.CalculusResult(
                operation = "diff",
                display = derivText,
                sourceFunction = exprText,
                derivativeFunction = derivText,
                approximateValue = evaluated.formatted,
                steps = steps
            )
            else -> Unit
        }
    }
    return MathResult.CalculusResult(
        operation = "diff",
        display = derivText,
        sourceFunction = exprText,
        derivativeFunction = derivText,
        steps = steps
    )
}

internal fun CalculusEngine.derivativeLabel(varText: String, order: Int): String = when (order) {
    1 -> "f'($varText)"
    2 -> "f''($varText)"
    3 -> "f'''($varText)"
    4 -> "f⁽⁴⁾($varText)"
    5 -> "f⁽⁵⁾($varText)"
    else -> "f⁽$order⁾($varText)"
}

internal fun CalculusEngine.astNodeCount(node: ExpressionNode): Int = when (node) {
    is GroupExpression -> 1 + astNodeCount(node.expression)
    is UnaryExpression -> 1 + astNodeCount(node.operand)
    is PostfixExpression -> 1 + astNodeCount(node.operand)
    is BinaryExpression -> 1 + astNodeCount(node.left) + astNodeCount(node.right)
    is FunctionCall -> 1 + node.arguments.sumOf(::astNodeCount)
    else -> 1
}


internal fun CalculusEngine.detectDiffRuleStep(node: ExpressionNode, v: String, derivText: String): SolutionStep {
    val u = unwrap(node)
    val poly = runCatching { Polynomial.fromAst(u) }.getOrNull()
    if (poly != null && (poly.variables - v).isEmpty()) {
        return SolutionStep(EngineStrings.t("Правило степени", "Power rule"), "(${v}ⁿ)' = n·${v}ⁿ⁻¹")
    }
    return when (u) {
        is BinaryExpression -> when (u.operator) {
            BinaryOperator.MULTIPLY -> if (containsVariable(u.left, v) && containsVariable(u.right, v)) {
                SolutionStep(EngineStrings.t("Производная произведения", "Product rule"), "(u·w)' = u'·w + u·w'")
            } else SolutionStep(EngineStrings.t("Постоянный множитель", "Constant multiple rule"), "(c·f)' = c·f'")
            BinaryOperator.DIVIDE -> if (containsVariable(u.right, v)) {
                SolutionStep(EngineStrings.t("Производная частного", "Quotient rule"), "(u/w)' = (u'·w − u·w') / w²")
            } else SolutionStep(EngineStrings.t("Линейность", "Linearity"), "(u/c)' = u'/c")
            BinaryOperator.POWER -> SolutionStep(EngineStrings.t("Степенное правило", "Generalized power rule"), "(uⁿ)' = n·uⁿ⁻¹·u'")
            BinaryOperator.ADD, BinaryOperator.SUBTRACT -> SolutionStep(EngineStrings.t("Линейность", "Linearity"), "(u ± w)' = u' ± w'")
        }
        is UnaryExpression -> when (u.operator) {
            UnaryOperator.SQUARE_ROOT -> SolutionStep(EngineStrings.t("Производная корня", "Square root rule"), "(√u)' = u' / (2√u)")
            else -> SolutionStep(EngineStrings.t("Дифференцирование", "Differentiation"), "f'($v) = $derivText")
        }
        is FunctionCall -> {
            val arg = u.arguments.lastOrNull()
            if (arg != null && unwrap(arg) !is Constant) {
                SolutionStep(EngineStrings.t("Цепное правило", "Chain rule"), "(f(g($v)))' = f'(g($v))·g'($v)")
            } else {
                SolutionStep(EngineStrings.t("Табличная производная", "Standard derivative"), "(${u.name}($v))' = $derivText")
            }
        }
        else -> SolutionStep(EngineStrings.t("Дифференцирование", "Differentiation"), "f'($v) = $derivText")
    }
}


internal fun CalculusEngine.rawDiff(node: ExpressionNode, v: String): ExpressionNode = when (node) {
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
        val arg = node.arguments.lastOrNull() ?: throw UnsupportedOperation(EngineStrings.t("Пустой вызов функции", "Empty function call"))
        val du = rawDiff(arg, v)
        when (node.name) {
            "sin" -> mul(fn("cos", arg), du)
            "cos" -> neg(mul(fn("sin", arg), du))
            "tan" -> div(du, pow(fn("cos", arg), num(Rational.of(2))))
            "cot" -> neg(div(du, pow(fn("sin", arg), num(Rational.of(2)))))
            "sec" -> mul(mul(fn("sec", arg), fn("tan", arg)), du)
            "csc" -> neg(mul(mul(fn("csc", arg), fn("cot", arg)), du))
            "asin" -> div(du, sqrtNode(sub(num(Rational.ONE), pow(arg, num(Rational.of(2))))))
            "acos" -> neg(div(du, sqrtNode(sub(num(Rational.ONE), pow(arg, num(Rational.of(2)))))))
            "atan" -> div(du, add(num(Rational.ONE), pow(arg, num(Rational.of(2)))))
            "acot" -> neg(div(du, add(num(Rational.ONE), pow(arg, num(Rational.of(2))))))
            "asec" -> div(du, mul(fn("abs", arg), sqrtNode(sub(pow(arg, num(Rational.of(2))), num(Rational.ONE)))))
            "acsc" -> neg(div(du, mul(fn("abs", arg), sqrtNode(sub(pow(arg, num(Rational.of(2))), num(Rational.ONE))))))
            "sinh" -> mul(fn("cosh", arg), du)
            "cosh" -> mul(fn("sinh", arg), du)
            "tanh" -> div(du, pow(fn("cosh", arg), num(Rational.of(2))))
            "coth" -> neg(div(du, pow(fn("sinh", arg), num(Rational.of(2)))))
            "sech" -> neg(mul(mul(fn("sech", arg), fn("tanh", arg)), du))
            "csch" -> neg(mul(mul(fn("csch", arg), fn("coth", arg)), du))
            "arsinh" -> div(du, sqrtNode(add(pow(arg, num(Rational.of(2))), num(Rational.ONE))))
            "arcosh" -> div(du, sqrtNode(sub(pow(arg, num(Rational.of(2))), num(Rational.ONE))))
            "artanh" -> div(du, sub(num(Rational.ONE), pow(arg, num(Rational.of(2)))))
            "arcoth" -> div(du, sub(num(Rational.ONE), pow(arg, num(Rational.of(2)))))
            "arsech" -> neg(div(du, mul(arg, sqrtNode(sub(num(Rational.ONE), pow(arg, num(Rational.of(2))))))))
            "arcsch" -> neg(div(du, mul(fn("abs", arg), sqrtNode(add(pow(arg, num(Rational.of(2))), num(Rational.ONE))))))
            "sqrt" -> div(du, mul(num(Rational.of(2)), sqrtNode(arg)))
            "ln" -> div(du, arg)
            "log10" -> div(du, mul(arg, fn("ln", num(Rational.of(10)))))
            "log" -> if (node.arguments.size == 2) {
                val base = node.arguments[0]
                if (containsVariable(base, v)) throw UnsupportedOperation(
                    EngineStrings.t("Переменное основание логарифма не поддерживается", "Variable logarithm base is not supported")
                )
                div(du, mul(arg, fn("ln", base)))
            } else {
                div(du, mul(arg, fn("ln", num(Rational.of(10)))))
            }
            "exp" -> mul(fn("exp", arg), du)
            "abs" -> mul(div(arg, fn("abs", arg)), du)
            "pow" -> if (node.arguments.size == 2) {
                rawDiff(pow(node.arguments[0], node.arguments[1]), v)
            } else throw UnsupportedOperation(EngineStrings.t("pow требует 2 аргумента", "pow requires 2 arguments"))
            else -> throw UnsupportedOperation(
                EngineStrings.t("Производная для «${node.name}» не поддерживается", "Derivative for \"${node.name}\" is not supported")
            )
        }
    }
    is PostfixExpression -> throw UnsupportedOperation(
        EngineStrings.t("Производная для постфиксного оператора не поддерживается", "Derivative for postfix operator is not supported")
    )
}

// --- Symbolic elementary antiderivatives ---


internal fun CalculusEngine.diffPolynomial(poly: Polynomial, v: String): Polynomial {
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

