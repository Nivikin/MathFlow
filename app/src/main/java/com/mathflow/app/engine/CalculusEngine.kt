package com.mathflow.app.engine

import java.math.BigInteger
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToLong
object CalculusEngine {
    const val MAX_SERIES_TERMS = 10_000
    internal val zeroRange = SourceRange(0, 0)
    private val MIN_LONG_BIG = BigInteger.valueOf(Long.MIN_VALUE)
    private val MAX_LONG_BIG = BigInteger.valueOf(Long.MAX_VALUE)

    internal fun BigInteger.toExactLongOrNull(): Long? =
        if (this in MIN_LONG_BIG..MAX_LONG_BIG) toLong() else null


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
            else -> MathResult.Unsupported(
                EngineStrings.t("Операция «${call.name}» не поддерживается", "Operation \"${call.name}\" is not supported")
            )
        }
    } catch (error: MathEngineError) {
        MathResult.Failure(error.message ?: EngineStrings.t("Ошибка вычисления", "Calculation error"), error.sourceRange?.start, error.sourceRange)
    } catch (cancelled: CalculationCancelledException) {
        MathResult.Failure(cancelled.message ?: EngineStrings.t("Слишком сложное выражение", "Expression is too complex"), call.sourceRange.start, call.sourceRange)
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
        require(cleanVar.isNotEmpty() && cleanVar.first().isLetter()) {
            EngineStrings.t("Укажите переменную дифференцирования", "Specify the differentiation variable")
        }
        val ast = ExpressionParser(expression.trim()).parse()
        val exprClean = renderClean(ast)
        val derivAst = diffAst(ast, cleanVar)
        val derivClean = renderClean(derivAst)
        val heldVars = collectAllVars(ast).filter { it != cleanVar }.sorted()
        val heldNote = if (heldVars.isEmpty()) {
            EngineStrings.t(
                "Дифференцируем функцию по переменной $cleanVar",
                "Differentiating the function with respect to $cleanVar"
            )
        } else {
            EngineStrings.t(
                "Считаем переменные ${heldVars.joinToString(", ")} константами и дифференцируем по $cleanVar",
                "Treating ${heldVars.joinToString(", ")} as constants and differentiating with respect to $cleanVar"
            )
        }
        val steps = listOf(
            SolutionStep(EngineStrings.t("Исходная функция", "Original function"), "f = $exprClean", heldNote),
            detectDiffRuleStep(ast, cleanVar, derivClean),
            SolutionStep(EngineStrings.t("Частная производная", "Partial derivative"), "∂f/∂$cleanVar = $derivClean")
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
                    title = EngineStrings.t("Исходная функция", "Original function"),
                    formula = "f(${vars.joinToString(", ")}) = $exprClean",
                    explanation = EngineStrings.t(
                        "Градиент — это вектор частных производных ∇f = (${vars.joinToString(", ") { "∂f/∂$it" }})",
                        "The gradient is the vector of partial derivatives ∇f = (${vars.joinToString(", ") { "∂f/∂$it" }})"
                    )
                )
            )
            comps.forEach { (v, d) ->
                add(SolutionStep(EngineStrings.t("Компонента по $v", "Component along $v"), "∂f/∂$v = $d"))
            }
            add(SolutionStep(EngineStrings.t("Градиент ∇f", "Gradient ∇f"), "∇f = $formatted"))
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
            title = EngineStrings.t("Формула ряда Тейлора", "Taylor series formula"),
            formula = "f($cleanVar) ≈ ∑ f⁽ᵏ⁾($centerStr)/k! · ($cleanVar − $centerStr)ᵏ",
            explanation = EngineStrings.t(
                "Вычисляем производные до $safeOrder-го порядка в точке $cleanVar₀ = $centerStr",
                "Computing derivatives up to order $safeOrder at $cleanVar₀ = $centerStr"
            )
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
                throw DomainError(
                    EngineStrings.t(
                        "Производная $k-го порядка не определена в точке $cleanVar = $centerStr",
                        "Derivative of order $k is undefined at $cleanVar = $centerStr"
                    ),
                    zeroRange
                )
            }
            val coeff = valueAtCenter / fact.toDouble()
            if (k > 0) {
                steps += SolutionStep(
                    title = EngineStrings.t("Производная порядка $k", "Derivative of order $k"),
                    formula = "f⁽$k⁾($centerStr) = ${NumericExpressionEngine.formatApproximation(valueAtCenter, 5)}",
                    explanation = EngineStrings.t(
                        "Коэффициент при ($cleanVar${if (center == 0.0) "" else " - $centerStr"})^$k равен ${NumericExpressionEngine.formatApproximation(valueAtCenter, 5)} / $fact",
                        "Coefficient of ($cleanVar${if (center == 0.0) "" else " - $centerStr"})^$k is ${NumericExpressionEngine.formatApproximation(valueAtCenter, 5)} / $fact"
                    )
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
        steps += SolutionStep(
            EngineStrings.t("Полином Тейлора порядка $safeOrder", "Taylor polynomial of order $safeOrder"),
            "P_$safeOrder($cleanVar) = $polynomial"
        )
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


    fun integrateAst(node: ExpressionNode, varName: String): ExpressionNode? =
        rawIntegrate(simplifyNode(unwrap(node)), varName.lowercase())?.let(::simplifyNode)

    fun renderNode(node: ExpressionNode): String = SymbolicAlgebra.render(SymbolicAlgebra.fromAst(node))


    internal fun evaluateSeriesNumeric(
        call: FunctionCall,
        angleMode: AngleMode,
        budget: CalculationBudget,
        parentBounds: Map<String, NumericValue>,
        evalSub: (ExpressionNode, Map<String, NumericValue>) -> NumericValue
    ): NumericValue = evaluateSeriesNumericImpl(call, angleMode, budget, parentBounds, evalSub)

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

    internal fun simplifyBinary(op: BinaryOperator, l: ExpressionNode, r: ExpressionNode, range: SourceRange): ExpressionNode {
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

    internal fun simplifySum(node: ExpressionNode): ExpressionNode {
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

    internal fun extractNumericCoeff(node: ExpressionNode): Pair<Rational, ExpressionNode> = when (node) {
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

    internal fun splitNumeratorDenominator(node: ExpressionNode): Pair<ExpressionNode, ExpressionNode> =
        if (node is BinaryExpression && node.operator == BinaryOperator.DIVIDE) {
            node.left to node.right
        } else {
            node to num(Rational.ONE)
        }

    // --- Helpers ---

    internal fun renderClean(node: ExpressionNode): String = renderNode(simplifyNode(node))

    internal fun extractVarName(node: ExpressionNode): String? {
        val c = unwrap(node) as? Constant ?: return null
        if (FunctionRegistry.isConstant(c.name)) return null
        return c.name.lowercase()
    }

    internal fun extractAffine(node: ExpressionNode, varName: String): Pair<Rational, Rational>? {
        val poly = runCatching { Polynomial.fromAst(node) }.getOrNull() ?: return null
        if (poly.degree != 1 || (poly.variables - varName).isNotEmpty()) return null
        val a = poly.coefficient(varName, 1)
        if (a == Rational.ZERO) return null
        val b = poly.terms[Monomial.ONE] ?: Rational.ZERO
        return a to b
    }

    internal fun evalExactConstant(node: ExpressionNode): Rational? {
        val res = runCatching { NumericExpressionEngine.evaluateTreeValue(node, AngleMode.RAD) }.getOrNull()
        return (res as? NumericValue.Exact)?.value
    }

    internal fun substituteVar(node: ExpressionNode, varName: String, replacement: ExpressionNode): ExpressionNode = when (node) {
        is Constant -> if (node.name.equals(varName, ignoreCase = true)) replacement else node
        is GroupExpression -> GroupExpression(substituteVar(node.expression, varName, replacement), node.sourceRange)
        is UnaryExpression -> node.copy(operand = substituteVar(node.operand, varName, replacement))
        is PostfixExpression -> node.copy(operand = substituteVar(node.operand, varName, replacement))
        is BinaryExpression -> node.copy(left = substituteVar(node.left, varName, replacement), right = substituteVar(node.right, varName, replacement))
        is FunctionCall -> node.copy(arguments = node.arguments.map { substituteVar(it, varName, replacement) })
        else -> node
    }

    internal fun evalForVar(node: ExpressionNode, varName: String, x: Double): Double = when (node) {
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

    internal fun infinitySign(node: ExpressionNode): Int = when (node) {
        is Constant -> if (node.name == "∞" || node.name.equals("inf", ignoreCase = true)) 1 else 0
        is UnaryExpression -> when (node.operator) {
            UnaryOperator.PLUS -> infinitySign(node.operand)
            UnaryOperator.MINUS -> -infinitySign(node.operand)
            else -> 0
        }
        is GroupExpression -> infinitySign(node.expression)
        else -> 0
    }

    internal fun recognizeSmallRational(value: Double, maxDen: Long = 10000L, tol: Double = 1e-9): Rational? {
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

    internal fun containsVariable(node: ExpressionNode, varName: String): Boolean = when (node) {
        is Constant -> node.name.equals(varName, ignoreCase = true)
        is GroupExpression -> containsVariable(node.expression, varName)
        is UnaryExpression -> containsVariable(node.operand, varName)
        is PostfixExpression -> containsVariable(node.operand, varName)
        is BinaryExpression -> containsVariable(node.left, varName) || containsVariable(node.right, varName)
        is FunctionCall -> node.arguments.any { containsVariable(it, varName) }
        else -> false
    }

    internal fun containsUnknownVars(node: ExpressionNode): Boolean = when (node) {
        is Constant -> !FunctionRegistry.isConstant(node.name)
        is GroupExpression -> containsUnknownVars(node.expression)
        is UnaryExpression -> containsUnknownVars(node.operand)
        is PostfixExpression -> containsUnknownVars(node.operand)
        is BinaryExpression -> containsUnknownVars(node.left) || containsUnknownVars(node.right)
        is FunctionCall -> node.arguments.any(::containsUnknownVars)
        else -> false
    }

    internal fun asDouble(v: NumericValue): Double = when (v) {
        is NumericValue.Exact -> v.value.toDoubleChecked()
        is NumericValue.Approximate -> v.value
    }

    internal fun unwrap(node: ExpressionNode): ExpressionNode =
        if (node is GroupExpression) unwrap(node.expression) else node

    internal fun isConst(node: ExpressionNode, target: Rational): Boolean =
        node is NumberLiteral && node.value == target

    internal fun num(r: Rational) = NumberLiteral(r, r.toString(), zeroRange)
    internal fun neg(e: ExpressionNode) = UnaryExpression(UnaryOperator.MINUS, e, zeroRange)
    internal fun sqrtNode(e: ExpressionNode) = UnaryExpression(UnaryOperator.SQUARE_ROOT, e, zeroRange)
    internal fun add(l: ExpressionNode, r: ExpressionNode) = BinaryExpression(BinaryOperator.ADD, l, r, zeroRange)
    internal fun sub(l: ExpressionNode, r: ExpressionNode) = BinaryExpression(BinaryOperator.SUBTRACT, l, r, zeroRange)
    internal fun mul(l: ExpressionNode, r: ExpressionNode) = BinaryExpression(BinaryOperator.MULTIPLY, l, r, zeroRange)
    internal fun div(l: ExpressionNode, r: ExpressionNode) = BinaryExpression(BinaryOperator.DIVIDE, l, r, zeroRange)
    internal fun pow(l: ExpressionNode, r: ExpressionNode) = BinaryExpression(BinaryOperator.POWER, l, r, zeroRange)
    internal fun fn(name: String, vararg args: ExpressionNode) = FunctionCall(name, args.toList(), zeroRange)
}
