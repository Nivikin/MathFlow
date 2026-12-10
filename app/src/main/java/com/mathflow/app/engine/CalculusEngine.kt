package com.mathflow.app.engine

import java.math.BigInteger
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToLong

object CalculusEngine {
    const val MAX_SERIES_TERMS = 10_000
    private val zeroRange = SourceRange(0, 0)
    private val MIN_LONG_BIG = BigInteger.valueOf(Long.MIN_VALUE)
    private val MAX_LONG_BIG = BigInteger.valueOf(Long.MAX_VALUE)

    private fun BigInteger.toExactLongOrNull(): Long? =
        if (this in MIN_LONG_BIG..MAX_LONG_BIG) toLong() else null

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

    fun evaluateCalculusCall(
        call: FunctionCall,
        angleMode: AngleMode = AngleMode.RAD,
        budget: CalculationBudget = CalculationBudgetScope.current()
    ): MathResult = try {
        budget.check()
        when (call.name) {
            "diff" -> solveDerivative(call)
            "pdiff" -> solvePartialDerivativeCall(call)
            "grad" -> solveGradientCall(call)
            "diffn" -> solveNthDerivative(call, budget)
            "int" -> solveIndefiniteIntegral(call)
            "defint" -> solveDefiniteIntegral(call, budget)
            "limit" -> solveLimit(call, budget)
            "sum" -> solveSeries(call, isProduct = false, angleMode = angleMode, budget = budget)
            "prod" -> solveSeries(call, isProduct = true, angleMode = angleMode, budget = budget)
            else -> MathResult.Unsupported("Операция «${call.name}» не поддерживается")
        }
    } catch (error: MathEngineError) {
        MathResult.Failure(error.message ?: "Ошибка вычисления", error.sourceRange?.start, error.sourceRange)
    } catch (cancelled: CalculationCancelledException) {
        MathResult.Failure(cancelled.message ?: "Слишком сложное выражение", call.sourceRange.start, call.sourceRange)
    }

    fun diffAst(node: ExpressionNode, varName: String): ExpressionNode =
        simplifyNode(rawDiff(unwrap(node), varName.lowercase()))

    data class PartialDerivativeResult(
        val variable: String,
        val expression: String,
        val derivative: String,
        val steps: List<SolutionStep>
    )

    data class GradientResult(
        val expression: String,
        val variables: List<String>,
        val components: List<Pair<String, String>>,
        val formattedVector: String,
        val steps: List<SolutionStep>
    )

    data class TaylorSeriesResult(
        val expression: String,
        val variable: String,
        val center: Double,
        val order: Int,
        val polynomial: String,
        val steps: List<SolutionStep>
    )

    /** Частная производная ∂f/∂v (остальные переменные считаются константами). */
    fun partialDiff(expression: String, variable: String): PartialDerivativeResult {
        val cleanVar = variable.trim().lowercase()
        require(cleanVar.isNotEmpty() && cleanVar.first().isLetter()) { "Укажите переменную дифференцирования" }
        val ast = ExpressionParser(expression.trim()).parse()
        val exprClean = renderClean(ast)
        val derivAst = diffAst(ast, cleanVar)
        val derivClean = renderClean(derivAst)
        val heldVars = collectAllVars(ast).filter { it != cleanVar }.sorted()
        val heldNote = if (heldVars.isEmpty()) {
            "Дифференцируем функцию по переменной $cleanVar"
        } else {
            "Считаем переменные ${heldVars.joinToString(", ")} константами и дифференцируем по $cleanVar"
        }
        val steps = listOf(
            SolutionStep("Исходная функция", "f = $exprClean", heldNote),
            detectDiffRuleStep(ast, cleanVar, derivClean),
            SolutionStep("Частная производная", "∂f/∂$cleanVar = $derivClean")
        )
        return PartialDerivativeResult(cleanVar, exprClean, derivClean, steps)
    }

    /** Градиент ∇f = (∂f/∂v₁, ∂f/∂v₂, ...) по заданным или автоматически найденным переменным. */
    fun gradient(expression: String, variables: List<String> = emptyList()): GradientResult {
        val ast = ExpressionParser(expression.trim()).parse()
        val exprClean = renderClean(ast)
        val vars = variables.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct().ifEmpty {
            val found = collectAllVars(ast).sorted()
            if (found.size >= 2) found else listOf("x", "y")
        }
        val comps = vars.map { v -> v to renderClean(diffAst(ast, v)) }
        val formatted = "(${comps.joinToString("; ") { it.second }})"
        val steps = buildList {
            add(
                SolutionStep(
                    title = "Исходная функция",
                    formula = "f(${vars.joinToString(", ")}) = $exprClean",
                    explanation = "Градиент — это вектор частных производных ∇f = (${vars.joinToString(", ") { "∂f/∂$it" }})"
                )
            )
            comps.forEach { (v, d) ->
                add(SolutionStep("Компонента по $v", "∂f/∂$v = $d"))
            }
            add(SolutionStep("Градиент ∇f", "∇f = $formatted"))
        }
        return GradientResult(exprClean, vars, comps, formatted, steps)
    }

    /** Разложение функции в ряд Тейлора (Маклорена при center = 0) порядка 1..7. */
    fun taylorSeries(
        expression: String,
        variable: String = "x",
        center: Double = 0.0,
        order: Int = 4,
        budget: CalculationBudget = CalculationBudgetScope.current()
    ): TaylorSeriesResult {
        val cleanVar = variable.trim().lowercase().ifEmpty { "x" }
        val safeOrder = order.coerceIn(1, 7)
        val ast = ExpressionParser(expression.trim()).parse()
        val exprClean = renderClean(ast)
        val steps = ArrayList<SolutionStep>(safeOrder + 2)
        val centerStr = NumericExpressionEngine.formatApproximation(center, 4)
        steps += SolutionStep(
            title = "Формула ряда Тейлора",
            formula = "f($cleanVar) ≈ ∑ f⁽ᵏ⁾($centerStr)/k! · ($cleanVar − $centerStr)ᵏ",
            explanation = "Вычисляем производные до $safeOrder-го порядка в точке $cleanVar₀ = $centerStr"
        )

        var curAst = unwrap(ast)
        var fact = 1L
        val polyParts = ArrayList<Pair<Boolean, String>>()

        for (k in 0..safeOrder) {
            budget.check()
            if (k > 0) {
                fact *= k.toLong()
                curAst = diffAst(curAst, cleanVar)
                if (astNodeCount(curAst) > 750) break
            }
            val valueAtCenter = GraphEngine.evalImplicitFast(curAst, center, Double.NaN, AngleMode.RAD, cleanVar to center)
            if (!valueAtCenter.isFinite()) {
                throw DomainError("Производная $k-го порядка не определена в точке $cleanVar = $centerStr", zeroRange)
            }
            val coeff = valueAtCenter / fact.toDouble()
            if (k > 0) {
                steps += SolutionStep(
                    title = "Производная порядка $k",
                    formula = "f⁽$k⁾($centerStr) = ${NumericExpressionEngine.formatApproximation(valueAtCenter, 5)}",
                    explanation = "Коэффициент при ($cleanVar${if (center == 0.0) "" else " - $centerStr"})^$k равен ${NumericExpressionEngine.formatApproximation(valueAtCenter, 5)} / $fact"
                )
            }
            if (abs(coeff) < 1e-10) continue
            val negative = coeff < 0.0
            val absCoeff = abs(coeff)
            val coeffExact = formatSimpleRationalCoeff(absCoeff, fact)
            val baseStr = when {
                abs(center) < 1e-10 -> cleanVar
                center > 0.0 -> "($cleanVar - $centerStr)"
                else -> "($cleanVar + ${NumericExpressionEngine.formatApproximation(-center, 4)})"
            }
            val termBody = when (k) {
                0 -> coeffExact
                1 -> if (coeffExact == "1") baseStr else "$coeffExact*$baseStr"
                else -> if (coeffExact == "1") "$baseStr^$k" else "$coeffExact*$baseStr^$k"
            }
            polyParts += negative to termBody
        }

        val polynomial = if (polyParts.isEmpty()) {
            "0"
        } else {
            buildString {
                polyParts.forEachIndexed { idx, (neg, body) ->
                    when {
                        idx == 0 && neg -> append("-").append(body)
                        idx == 0 -> append(body)
                        neg -> append(" - ").append(body)
                        else -> append(" + ").append(body)
                    }
                }
            }
        }
        steps += SolutionStep("Полином Тейлора порядка $safeOrder", "P_$safeOrder($cleanVar) = $polynomial")
        return TaylorSeriesResult(exprClean, cleanVar, center, safeOrder, polynomial, steps)
    }

    private fun formatSimpleRationalCoeff(absCoeff: Double, maxDen: Long): String {
        val rounded = absCoeff.roundToLong()
        if (abs(absCoeff - rounded.toDouble()) < 1e-8) return rounded.toString()
        val limitDen = maxDen.coerceIn(1L, 5040L)
        val scaled = absCoeff * limitDen.toDouble()
        val numCandidate = scaled.roundToLong()
        if (abs(scaled - numCandidate.toDouble()) < 1e-6 && numCandidate > 0L) {
            val g = BigInteger.valueOf(numCandidate).gcd(BigInteger.valueOf(limitDen)).toLong()
            val n = numCandidate / g
            val d = limitDen / g
            return if (d == 1L) n.toString() else "($n/$d)"
        }
        return NumericExpressionEngine.formatApproximation(absCoeff, 5)
    }

    private fun collectAllVars(node: ExpressionNode): Set<String> = when (node) {
        is Constant -> if (FunctionRegistry.isConstant(node.name)) emptySet() else setOf(node.name.lowercase())
        is GroupExpression -> collectAllVars(node.expression)
        is UnaryExpression -> collectAllVars(node.operand)
        is PostfixExpression -> collectAllVars(node.operand)
        is BinaryExpression -> collectAllVars(node.left) + collectAllVars(node.right)
        is FunctionCall -> node.arguments.flatMapTo(linkedSetOf(), ::collectAllVars)
        else -> emptySet()
    }

    private fun solvePartialDerivativeCall(call: FunctionCall): MathResult {
        if (call.arguments.size != 2) {
            return MathResult.Failure("pdiff принимает 2 аргумента: pdiff(выражение; переменная)", call.sourceRange.start, call.sourceRange)
        }
        val varName = extractVarName(call.arguments[1])
            ?: return MathResult.Failure("Укажите переменную дифференцирования", call.arguments[1].sourceRange.start, call.arguments[1].sourceRange)
        val res = partialDiff(renderClean(call.arguments[0]), varName)
        return MathResult.CalculusResult(
            operation = "pdiff",
            display = res.derivative,
            sourceFunction = res.expression,
            derivativeFunction = res.derivative,
            steps = res.steps
        )
    }

    private fun solveGradientCall(call: FunctionCall): MathResult {
        if (call.arguments.isEmpty()) {
            return MathResult.Failure("grad принимает выражение и (необязательно) переменные", call.sourceRange.start, call.sourceRange)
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
        val exprText = renderClean(exprNode)
        val derivAst = diffAst(exprNode, varName)
        val derivText = renderClean(derivAst)

        fun buildDiffSteps(finalDisplay: String, pointText: String? = null): List<SolutionStep> = buildList {
            add(SolutionStep("Исходная функция", "f($varName) = $exprText"))
            add(detectDiffRuleStep(exprNode, varName, derivText))
            add(SolutionStep("Производная", "f'($varName) = $derivText"))
            if (pointText != null) {
                add(SolutionStep("Подстановка точки", "f'($pointText) = $finalDisplay"))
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

    private fun solveNthDerivative(call: FunctionCall, budget: CalculationBudget): MathResult {
        if (call.arguments.size !in 3..4) {
            return MathResult.Failure("diffn принимает 3 или 4 аргумента", call.sourceRange.start, call.sourceRange)
        }
        val exprNode = call.arguments[0]
        val varName = extractVarName(call.arguments[1])
            ?: return MathResult.Failure("Укажите переменную дифференцирования", call.arguments[1].sourceRange.start, call.arguments[1].sourceRange)
        val orderVal = NumericExpressionEngine.evaluateTreeValue(call.arguments[2], AngleMode.RAD, budget = budget)
        val orderRat = (orderVal as? NumericValue.Exact)?.value
        if (orderRat == null || !orderRat.isInteger()) {
            return MathResult.Failure("Порядок производной должен быть целым числом от 1 до 5", call.arguments[2].sourceRange.start, call.arguments[2].sourceRange)
        }
        val orderLong = orderRat.numerator.toExactLongOrNull() ?: -1L
        if (orderLong !in 1L..5L) {
            return MathResult.Unsupported("Поддерживаются производные порядка от 1 до 5")
        }
        val order = orderLong.toInt()
        if (order == 1 && call.arguments.size == 3) {
            return solveDerivative(FunctionCall("diff", listOf(exprNode, call.arguments[1]), call.sourceRange))
        }
        val exprText = renderClean(exprNode)
        val steps = mutableListOf(SolutionStep("Исходная функция", "f($varName) = $exprText"))
        var current = unwrap(exprNode)
        for (stepIdx in 1..order) {
            budget.check()
            current = diffAst(current, varName)
            if (astNodeCount(current) > 750) {
                return MathResult.Unsupported("Выражение для ${stepIdx}-й производной слишком сложное")
            }
            steps += SolutionStep("${stepIdx}-я производная", "${derivativeLabel(varName, stepIdx)} = ${renderClean(current)}")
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
                steps += SolutionStep("Значение в точке $pointText", "${derivativeLabel(pointText, order)} = $pointHint")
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

    private fun derivativeLabel(varText: String, order: Int): String = when (order) {
        1 -> "f'($varText)"
        2 -> "f''($varText)"
        3 -> "f'''($varText)"
        4 -> "f⁽⁴⁾($varText)"
        5 -> "f⁽⁵⁾($varText)"
        else -> "f⁽$order⁾($varText)"
    }

    private fun astNodeCount(node: ExpressionNode): Int = when (node) {
        is GroupExpression -> 1 + astNodeCount(node.expression)
        is UnaryExpression -> 1 + astNodeCount(node.operand)
        is PostfixExpression -> 1 + astNodeCount(node.operand)
        is BinaryExpression -> 1 + astNodeCount(node.left) + astNodeCount(node.right)
        is FunctionCall -> 1 + node.arguments.sumOf(::astNodeCount)
        else -> 1
    }

    private fun solveSeries(
        call: FunctionCall,
        isProduct: Boolean,
        angleMode: AngleMode,
        budget: CalculationBudget
    ): MathResult {
        if (call.arguments.size != 4) {
            return MathResult.Failure("${call.name} принимает 4 аргумента", call.sourceRange.start, call.sourceRange)
        }
        val exprNode = call.arguments[0]
        val varName = extractVarName(call.arguments[1])
            ?: return MathResult.Failure("Укажите переменную индексации", call.arguments[1].sourceRange.start, call.arguments[1].sourceRange)
        val loVal = NumericExpressionEngine.evaluateTreeValue(call.arguments[2], angleMode, budget = budget)
        val hiVal = NumericExpressionEngine.evaluateTreeValue(call.arguments[3], angleMode, budget = budget)
        val loRat = (loVal as? NumericValue.Exact)?.value
        val hiRat = (hiVal as? NumericValue.Exact)?.value
        if (loRat == null || hiRat == null || !loRat.isInteger() || !hiRat.isInteger()) {
            return MathResult.Failure("Границы диапазона должны быть целыми числами", call.sourceRange.start, call.sourceRange)
        }
        val lo = loRat.numerator.toExactLongOrNull()
            ?: return MathResult.Unsupported("Слишком большая нижняя граница")
        val hi = hiRat.numerator.toExactLongOrNull()
            ?: return MathResult.Unsupported("Слишком большая верхняя граница")
        val sym = if (isProduct) "∏" else "∑"
        val header = SolutionStep(
            if (isProduct) "Произведение" else "Сумма ряда",
            "$sym($varName = $lo..$hi) ${renderClean(exprNode)}"
        )
        if (lo > hi) {
            val emptyAns = if (isProduct) "1" else "0"
            return MathResult.ExactScalar(emptyAns, steps = listOf(header, SolutionStep("Пустой диапазон ($lo > $hi)", emptyAns)))
        }
        val count = hi - lo + 1L
        if (count > MAX_SERIES_TERMS) {
            return MathResult.Unsupported("Максимум $MAX_SERIES_TERMS шагов в ряду (задано $count)")
        }
        val value = try {
            evaluateSeriesNumeric(call, angleMode, budget, emptyMap()) { sub, subBounds ->
                NumericExpressionEngine.evaluateTreeValue(sub, angleMode, budget = budget, boundValues = subBounds)
            }
        } catch (err: NumericOverflow) {
            return MathResult.Failure(err.message ?: "Число превышает допустимый размер", call.sourceRange.start, call.sourceRange)
        }
        return when (value) {
            is NumericValue.Exact -> {
                val txt = value.value.toString()
                MathResult.ExactScalar(txt, steps = listOf(header, SolutionStep("Вычислено $count шагов", txt.replace('-', '−'))))
            }
            is NumericValue.Approximate -> {
                val fmt = NumericExpressionEngine.formatApproximation(value.value, 8)
                MathResult.ApproximateScalar(
                    value.value,
                    fmt,
                    8,
                    steps = listOf(header, SolutionStep("Вычислено $count шагов", "≈ ${fmt.replace('-', '−')}"))
                )
            }
        }
    }

    internal fun evaluateSeriesNumeric(
        call: FunctionCall,
        angleMode: AngleMode,
        budget: CalculationBudget,
        parentBounds: Map<String, NumericValue>,
        evalSub: (ExpressionNode, Map<String, NumericValue>) -> NumericValue
    ): NumericValue {
        if (call.arguments.size != 4) {
            throw DomainError("${call.name} принимает 4 аргумента", call.sourceRange)
        }
        val isProduct = call.name == "prod"
        val exprNode = call.arguments[0]
        val varName = extractVarName(call.arguments[1])
            ?: throw DomainError("Укажите переменную индексации", call.arguments[1].sourceRange)
        val loVal = evalSub(call.arguments[2], parentBounds)
        val hiVal = evalSub(call.arguments[3], parentBounds)
        val loRat = (loVal as? NumericValue.Exact)?.value
        val hiRat = (hiVal as? NumericValue.Exact)?.value
        if (loRat == null || hiRat == null || !loRat.isInteger() || !hiRat.isInteger()) {
            throw DomainError("Границы диапазона должны быть целыми числами", call.sourceRange)
        }
        val lo = loRat.numerator.toExactLongOrNull()
            ?: throw NumericOverflow("Нижняя граница слишком велика", call.sourceRange)
        val hi = hiRat.numerator.toExactLongOrNull()
            ?: throw NumericOverflow("Верхняя граница слишком велика", call.sourceRange)
        if (lo > hi) {
            return NumericValue.Exact(if (isProduct) Rational.ONE else Rational.ZERO)
        }
        val count = hi - lo + 1L
        if (count > MAX_SERIES_TERMS) {
            throw UnsupportedOperation("Максимум $MAX_SERIES_TERMS шагов в ряду", call.sourceRange)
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
                        throw NumericOverflow("Превышено ограничение точности Rational (${Rational.MAX_COMPONENT_BITS} бит)", call.sourceRange)
                    }
                    exactAcc = nextExact
                    if (isProduct && exactAcc == Rational.ZERO) {
                        doubleAcc = 0.0
                    }
                } catch (err: IllegalStateException) {
                    throw NumericOverflow("Превышено ограничение точности Rational (${Rational.MAX_COMPONENT_BITS} бит)", call.sourceRange)
                }
            } else {
                val base = exactAcc?.let { asDouble(NumericValue.Exact(it)) } ?: doubleAcc
                exactAcc = null
                val termD = asDouble(term)
                doubleAcc = if (isProduct) base * termD else base + termD
                if (!doubleAcc.isFinite()) {
                    throw NumericOverflow("Переполнение при вычислении ряда", call.sourceRange)
                }
            }
        }
        return if (exactAcc != null) NumericValue.Exact(exactAcc) else NumericValue.Approximate(doubleAcc)
    }

    private fun detectDiffRuleStep(node: ExpressionNode, v: String, derivText: String): SolutionStep {
        val u = unwrap(node)
        val poly = runCatching { Polynomial.fromAst(u) }.getOrNull()
        if (poly != null && (poly.variables - v).isEmpty()) {
            return SolutionStep("Правило степени", "(${v}ⁿ)' = n·${v}ⁿ⁻¹")
        }
        return when (u) {
            is BinaryExpression -> when (u.operator) {
                BinaryOperator.MULTIPLY -> if (containsVariable(u.left, v) && containsVariable(u.right, v)) {
                    SolutionStep("Производная произведения", "(u·w)' = u'·w + u·w'")
                } else SolutionStep("Постоянный множитель", "(c·f)' = c·f'")
                BinaryOperator.DIVIDE -> if (containsVariable(u.right, v)) {
                    SolutionStep("Производная частного", "(u/w)' = (u'·w − u·w') / w²")
                } else SolutionStep("Линейность", "(u/c)' = u'/c")
                BinaryOperator.POWER -> SolutionStep("Степенное правило", "(uⁿ)' = n·uⁿ⁻¹·u'")
                BinaryOperator.ADD, BinaryOperator.SUBTRACT -> SolutionStep("Линейность", "(u ± w)' = u' ± w'")
            }
            is UnaryExpression -> when (u.operator) {
                UnaryOperator.SQUARE_ROOT -> SolutionStep("Производная корня", "(√u)' = u' / (2√u)")
                else -> SolutionStep("Дифференцирование", "f'($v) = $derivText")
            }
            is FunctionCall -> {
                val arg = u.arguments.lastOrNull()
                if (arg != null && unwrap(arg) !is Constant) {
                    SolutionStep("Цепное правило", "(f(g($v)))' = f'(g($v))·g'($v)")
                } else {
                    SolutionStep("Табличная производная", "(${u.name}($v))' = $derivText")
                }
            }
            else -> SolutionStep("Дифференцирование", "f'($v) = $derivText")
        }
    }

    private fun solveIndefiniteIntegral(call: FunctionCall): MathResult {
        if (call.arguments.size != 2) {
            return MathResult.Failure("int принимает 2 аргумента", call.sourceRange.start, call.sourceRange)
        }
        val exprNode = call.arguments[0]
        val varName = extractVarName(call.arguments[1])
            ?: return MathResult.Failure("Укажите переменную интегрирования", call.arguments[1].sourceRange.start, call.arguments[1].sourceRange)
        val exprText = renderClean(exprNode)
        val anti = integrateAst(exprNode, varName)
            ?: return MathResult.Unsupported("Элементарная первообразная в закрытом виде не найдена")
        val antiCore = renderClean(anti)
        val antiText = "$antiCore + C"
        return MathResult.CalculusResult(
            operation = "int",
            display = antiText,
            sourceFunction = exprText,
            steps = listOf(
                SolutionStep("Неопределённый интеграл", "∫($exprText) d$varName"),
                SolutionStep("Первообразная", "F($varName) = $antiCore"),
                SolutionStep("Ответ", "F($varName) + C = $antiText")
            )
        )
    }

    private fun solveDefiniteIntegral(call: FunctionCall, budget: CalculationBudget = CalculationBudgetScope.current()): MathResult {
        if (call.arguments.size != 4) {
            return MathResult.Failure("Определённый интеграл требует 4 аргумента", call.sourceRange.start, call.sourceRange)
        }
        val exprNode = call.arguments[0]
        val varName = extractVarName(call.arguments[1])
            ?: return MathResult.Failure("Укажите переменную интегрирования", call.arguments[1].sourceRange.start, call.arguments[1].sourceRange)
        val exprText = renderClean(exprNode)
        val aLabel = renderClean(call.arguments[2])
        val bLabel = renderClean(call.arguments[3])
        val integralTitle = SolutionStep("Определённый интеграл", "∫[$aLabel; $bLabel] ($exprText) d$varName")

        val lowerRes = NumericExpressionEngine.evaluateTreeValue(call.arguments[2], AngleMode.RAD, budget = budget)
        val upperRes = NumericExpressionEngine.evaluateTreeValue(call.arguments[3], AngleMode.RAD, budget = budget)
        val aDouble = asDouble(lowerRes)
        val bDouble = asDouble(upperRes)
        if (!aDouble.isFinite() || !bDouble.isFinite()) {
            return MathResult.Unsupported("Несобственные пределы интегрирования пока не поддерживаются")
        }
        if (abs(aDouble - bDouble) < 1e-15) {
            return MathResult.ExactScalar(
                "0",
                steps = listOf(
                    integralTitle,
                    SolutionStep("Равные пределы", "∫[a; a] f($varName) d$varName = 0")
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
                            SolutionStep("Первообразная", "F($varName) = ${renderClean(integrated.toAst())}"),
                            SolutionStep("Подстановка пределов", "F($bLabel) = $upperVal;  F($aLabel) = $lowerVal"),
                            SolutionStep("Ньютон–Лейбниц", "$upperVal − $lowerVal = $diff")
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
                                SolutionStep("Первообразная", "F($varName) = $antiStr"),
                                SolutionStep("Ньютон–Лейбниц", "F($bLabel) − F($aLabel) = $rational")
                            )
                        )
                    }
                    val approxExact = NumericExpressionEngine.formatApproximation(exactDiff, 8)
                    return MathResult.CalculusResult(
                        operation = "defint",
                        display = approxExact,
                        steps = listOf(
                            integralTitle,
                            SolutionStep("Первообразная", "F($varName) = $antiStr"),
                            SolutionStep("Ньютон–Лейбниц", "F($bLabel) − F($aLabel) = $approxExact")
                        )
                    )
                }
            }
        }

        val approx = sign * adaptiveGaussKronrod(f, lo, hi, tol = 1e-9, depth = 0, maxDepth = 12, budget = budget)
        if (!approx.isFinite()) {
            return MathResult.Undefined("Интеграл не сходится или содержит разрыв на отрезке")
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
                            SolutionStep("Первообразная", "F($varName) = ${renderClean(anti)}"),
                            SolutionStep("Ньютон–Лейбниц", "F($bLabel) − F($aLabel) = $recognizedRational")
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

    private fun buildDefintNumericSteps(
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
            add(SolutionStep("Первообразная", "F($varName) = ${renderClean(anti)}"))
            add(SolutionStep("Ньютон–Лейбниц", "F($bLabel) − F($aLabel) = $finalText"))
        } else {
            add(SolutionStep("Численный метод", "Квадратура Гаусса–Кронрода G7–K15"))
            add(SolutionStep("Результат", if (finalText == approxText) "S ≈ $approxText" else "S = $finalText ≈ $approxText"))
        }
    }

    private fun solveLimit(call: FunctionCall, budget: CalculationBudget = CalculationBudgetScope.current()): MathResult {
        budget.check()
        if (call.arguments.size !in 3..4) {
            return MathResult.Failure("limit принимает 3 или 4 аргумента", call.sourceRange.start, call.sourceRange)
        }
        val exprNode = call.arguments[0]
        val varName = extractVarName(call.arguments[1])
            ?: return MathResult.Failure("Укажите переменную предела", call.arguments[1].sourceRange.start, call.arguments[1].sourceRange)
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

    private fun parseLimitDirection(node: ExpressionNode?): LimitDirection {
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

    private fun directionSuffix(direction: LimitDirection): String = when (direction) {
        LimitDirection.LEFT -> "⁻"
        LimitDirection.RIGHT -> "⁺"
        LimitDirection.BOTH -> ""
    }

    private fun tryExactRationalLimit(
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

        val headerStep = SolutionStep("Предел", "lim[$varName → $target${directionSuffix(direction)}] (${renderClean(node)})")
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
                        add(SolutionStep("Неопределённость", "0 / 0"))
                        add(SolutionStep("Правило Лопиталя (×$lhopitalIter)", "(${renderClean(p.toAst())}) / (${renderClean(q.toAst())})"))
                    }
                    add(SolutionStep("Подстановка $varName = $target", "($pVal) / ($qVal) = $value"))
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
            if (q.isZero && !p.isZero) return MathResult.Undefined("Предел не существует")
        }
        return null
    }

    private fun solveFiniteLimitWithLHopital(
        exprNode: ExpressionNode,
        varName: String,
        a: Double,
        budget: CalculationBudget,
        direction: LimitDirection = LimitDirection.BOTH
    ): MathResult {
        budget.check()
        val aText = NumericExpressionEngine.formatApproximation(a, 6).replace('-', '−')
        val dirSuffix = directionSuffix(direction)
        val headerStep = SolutionStep("Предел", "lim[$varName → $aText$dirSuffix] (${renderClean(exprNode)})")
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
                                    SolutionStep("Неопределённость", "0 / 0"),
                                    SolutionStep("Правило Лопиталя (×$iter)", "(${renderClean(curN)}) / (${renderClean(curD)})")
                                )
                            } else {
                                listOf(SolutionStep("Подстановка", "$varName → $aText$dirSuffix"))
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
                return formatNumericLimit(direct, listOf(headerStep, SolutionStep("Непрерывность слева", "f($aText⁻)")))
            }
            if (left2.isFinite() && left3.isFinite()) {
                if (abs(left3 - left2) < 1e-3 && abs(left2 - left1) < 1e-1) {
                    return formatNumericLimit(left3, listOf(headerStep, SolutionStep("Предел слева", "$varName → $aText⁻")))
                }
                if (abs(left3) > 1e5 && abs(left3) > abs(left1) * 10.0) {
                    val res = if (left3 > 0) "+∞" else "−∞"
                    return MathResult.CalculusResult(
                        "limit",
                        res,
                        steps = listOf(headerStep, SolutionStep("Расходимость слева", "$varName → $aText⁻ ⇒ $res"))
                    )
                }
            }
            return MathResult.Undefined("Предел слева не существует")
        }

        if (direction == LimitDirection.RIGHT) {
            if (direct.isFinite() && right2.isFinite() && right3.isFinite() &&
                abs(right3 - direct) < 1e-2 && abs(right2 - direct) < 1e-1
            ) {
                return formatNumericLimit(direct, listOf(headerStep, SolutionStep("Непрерывность справа", "f($aText⁺)")))
            }
            if (right2.isFinite() && right3.isFinite()) {
                if (abs(right3 - right2) < 1e-3 && abs(right2 - right1) < 1e-1) {
                    return formatNumericLimit(right3, listOf(headerStep, SolutionStep("Предел справа", "$varName → $aText⁺")))
                }
                if (abs(right3) > 1e5 && abs(right3) > abs(right1) * 10.0) {
                    val res = if (right3 > 0) "+∞" else "−∞"
                    return MathResult.CalculusResult(
                        "limit",
                        res,
                        steps = listOf(headerStep, SolutionStep("Расходимость справа", "$varName → $aText⁺ ⇒ $res"))
                    )
                }
            }
            return MathResult.Undefined("Предел справа не существует")
        }

        // Check direct continuity
        if (direct.isFinite() && left2.isFinite() && right2.isFinite() &&
            abs(left2 - direct) < 1e-3 && abs(right2 - direct) < 1e-3
        ) {
            return formatNumericLimit(direct, listOf(headerStep, SolutionStep("Непрерывность", "f($aText)")))
        }

        // Check if both left and right converge to the same finite limit
        if (left1.isFinite() && left2.isFinite() && right1.isFinite() && right2.isFinite()) {
            val leftStable = abs(left2 - left1) < 1e-2
            val rightStable = abs(right2 - right1) < 1e-2
            if (leftStable && rightStable && abs(left2 - right2) < 1e-3) {
                return formatNumericLimit(
                    0.5 * (left2 + right2),
                    listOf(headerStep, SolutionStep("Односторонние пределы", "$varName → $aText⁻  и  $varName → $aText⁺"))
                )
            }
            if (leftStable && rightStable && abs(left2 - right2) > 1e-2) {
                return MathResult.Undefined("Предел не существует (разные пределы слева и справа)")
            }
        }

        // Check blow-up (+inf / -inf / DNE)
        if ((!left2.isFinite() || abs(left2) > 1e4) && (!right2.isFinite() || abs(right2) > 1e4)) {
            if (left2.isFinite() && right2.isFinite() && left2 * right2 < 0.0) {
                return MathResult.Undefined("Предел не существует (разные пределы слева и справа)")
            }
            if (left2.isFinite() && right2.isFinite()) {
                val res = if (left2 > 0) "+∞" else "−∞"
                return MathResult.CalculusResult(
                    "limit",
                    res,
                    steps = listOf(headerStep, SolutionStep("Расходимость", "$varName → $aText ⇒ $res"))
                )
            }
        }
        return MathResult.Undefined("Предел не существует")
    }

    private fun solveLimitAtInfinity(exprNode: ExpressionNode, varName: String, positiveInf: Boolean): MathResult {
        val infStr = if (positiveInf) "+∞" else "−∞"
        val headerStep = SolutionStep("Предел на бесконечности", "lim[$varName → $infStr] (${renderClean(exprNode)})")
        // Exact polynomial ratio check
        val ratio = splitNumeratorDenominator(simplifyNode(exprNode))
        val numPoly = runCatching { Polynomial.fromAst(ratio.first) }.getOrNull()
        val denPoly = runCatching { Polynomial.fromAst(ratio.second) }.getOrNull()
        if (numPoly != null && denPoly != null && !denPoly.isZero && (numPoly.variables + denPoly.variables - varName).isEmpty()) {
            val degN = numPoly.degree
            val degD = denPoly.degree
            val degStep = SolutionStep("Степени многочленов", "deg P = $degN;  deg Q = $degD")
            return when {
                numPoly.isZero -> MathResult.ExactScalar("0", steps = listOf(headerStep, SolutionStep("Ответ", "0")))
                degN < degD -> MathResult.ExactScalar("0", steps = listOf(headerStep, degStep, SolutionStep("Ответ", "deg P < deg Q ⇒ 0")))
                degN == degD -> {
                    val cN = numPoly.coefficient(varName, degN)
                    val cD = denPoly.coefficient(varName, degD)
                    val ans = (cN / cD).toString()
                    MathResult.ExactScalar(
                        ans,
                        steps = listOf(
                            headerStep,
                            degStep,
                            SolutionStep("Отношение старших коэффициентов", "($cN) / ($cD) = $ans")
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
                        steps = listOf(headerStep, degStep, SolutionStep("Ответ", "deg P > deg Q ⇒ $infRes"))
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
                return formatNumericLimit(v3, listOf(headerStep, SolutionStep("Стабилизация при |$varName| → ∞", "$varName → $infStr")))
            }
            if (abs(v3) > abs(v2) * 1.5 && abs(v2) > abs(v1) * 1.5 && abs(v3) > 1e4) {
                val infRes = if (v3 > 0) "+∞" else "−∞"
                return MathResult.CalculusResult(
                    "limit",
                    infRes,
                    steps = listOf(headerStep, SolutionStep("Рост без границ", "$varName → $infStr ⇒ $infRes"))
                )
            }
        }
        return MathResult.Undefined("Предел не существует")
    }

    private fun formatNumericLimit(value: Double, prefixSteps: List<SolutionStep> = emptyList()): MathResult {
        val rat = recognizeSmallRational(value)
        if (rat != null && abs(value - rat.toDoubleChecked()) < 1e-6) {
            return MathResult.ExactScalar(
                rat.toString(),
                steps = prefixSteps + SolutionStep("Предел", rat.toString().replace('-', '−'))
            )
        }
        val formatted = NumericExpressionEngine.formatApproximation(value, 8)
        return MathResult.ApproximateScalar(
            value,
            formatted,
            8,
            steps = prefixSteps + SolutionStep("Предел", formatted.replace('-', '−'))
        )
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
        is Constant -> when {
            node.name.equals(varName, ignoreCase = true) -> x
            node.name.equals("pi", ignoreCase = true) || node.name == "π" -> PI
            node.name.equals("e", ignoreCase = true) -> kotlin.math.E
            else -> PhysicalConstants.find(node.name)?.approxValue ?: Double.NaN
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
            when (node.operator) {
                PostfixOperator.PERCENT -> v / 100.0
                PostfixOperator.DEGREE -> v * Math.PI / 180.0
                PostfixOperator.FACTORIAL -> Double.NaN
            }
        }
        is FunctionCall -> {
            val argArr = DoubleArray(node.arguments.size) { evalForVar(node.arguments[it], varName, x) }
            if (argArr.isEmpty()) Double.NaN else GraphEngine.evalFuncFast(node.name, argArr, AngleMode.RAD)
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
