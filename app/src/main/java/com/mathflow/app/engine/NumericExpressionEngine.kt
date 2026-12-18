package com.mathflow.app.engine

import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.cbrt
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.cosh
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sinh
import kotlin.math.sqrt
import kotlin.math.tan
import kotlin.math.tanh

sealed interface NumericValue {
    data class Exact(val value: Rational) : NumericValue
    data class Approximate(val value: Double) : NumericValue {
        init { if (!value.isFinite()) throw NumericOverflow(EngineStrings.t("Результат не является конечным числом", "Result is not a finite number")) }
    }
}

object NumericExpressionEngine {
    fun parse(
        source: String,
        knownVariables: Set<String> = emptySet(),
        implicitMultHigherPrecedence: Boolean = false
    ): ExpressionNode =
        ExpressionParser(source, knownVariables, implicitMultHigherPrecedence).parse()

    fun evaluateValue(
        source: String,
        angleMode: AngleMode = AngleMode.DEG,
        lastAnswer: String? = null,
        budget: CalculationBudget = CalculationBudgetScope.current()
    ): NumericValue = evaluateTreeValue(parse(source), angleMode, parseAnsValue(lastAnswer), budget)

    fun evaluateTreeValue(
        tree: ExpressionNode,
        angleMode: AngleMode = AngleMode.DEG,
        ansValue: NumericValue? = null,
        budget: CalculationBudget = CalculationBudgetScope.current(),
        variables: Map<String, UserVariable> = emptyMap(),
        boundValues: Map<String, NumericValue> = emptyMap()
    ): NumericValue {
        val resolvedTree = if (variables.isEmpty()) tree else UserVariableManager.expandTree(tree, variables, boundValues.keys)
        return Evaluator(angleMode, ansValue, budget, boundValues).evaluate(resolvedTree)
    }

    fun evaluate(request: NumericRequest): MathResult = try {
        val trimmed = request.expression.trim()
        val assignment = UserVariableManager.parseAssignmentCandidate(trimmed)
        if (assignment != null) {
            val (lhs, rhs) = assignment
            val scopedVars = request.variables.filterKeys { !it.equals(lhs, ignoreCase = true) }
            evaluateTree(
                parse(rhs, scopedVars.keys, request.implicitMultHigherPrecedence),
                request.copy(expression = rhs, variables = scopedVars)
            )
        } else {
            evaluateTree(parse(request.expression, request.variables.keys, request.implicitMultHigherPrecedence), request)
        }
    } catch (error: MathEngineError) {
        MathResult.Failure(error.message ?: EngineStrings.t("Ошибка вычисления", "Calculation error"), error.sourceRange?.start, error.sourceRange)
    } catch (cancelled: CalculationCancelledException) {
        MathResult.Failure(cancelled.message ?: EngineStrings.t("Слишком сложное выражение", "Expression is too complex"), null, null)
    }

    fun evaluateTree(
        tree: ExpressionNode,
        request: NumericRequest,
        budget: CalculationBudget = CalculationBudgetScope.current()
    ): MathResult = try {
        budget.check()
        if (request.precision !in 0..15) throw DomainError(EngineStrings.t("Точность должна быть от 0 до 15 знаков", "Precision must be between 0 and 15 digits"), SourceRange(0, 0))
        val effectiveTree = if (request.variables.isEmpty()) {
            tree
        } else {
            UserVariableManager.expandTree(tree, request.variables)
        }
        val unwrapped = unwrapGroup(effectiveTree)
        val ansVal = parseAnsValue(request.lastAnswer)
        if (unwrapped is FunctionCall && unwrapped.name in setOf("diff", "pdiff", "grad", "diffn", "int", "defint", "limit", "sum", "prod")) {
            CalculusEngine.evaluateCalculusCall(unwrapped, request.angleMode, budget)
        } else if (VectorEngine.usesVectorSemantics(effectiveTree)) {
            VectorEngine.evaluate(effectiveTree, request.angleMode, request.precision, ansVal)
        } else if (MatrixExpressionEngine.usesMatrixSemantics(effectiveTree)) {
            MatrixExpressionEngine.evaluate(effectiveTree, request.angleMode, request.precision, ansVal)
        } else if (ComplexExpressionEngine.usesComplexSemantics(effectiveTree)) {
            ComplexExpressionEngine.evaluate(effectiveTree, request.angleMode, request.precision)
        } else {
            val exactTrig = ExactTrigMath.tryEvaluateTree(effectiveTree, request.angleMode, request.lastAnswer, budget)
            if (exactTrig != null) {
                val formatted = if (request.numberFormatMode == NumberFormatMode.NORM) {
                    formatApproximation(exactTrig.doubleValue, request.precision)
                } else {
                    MathDisplayFormatter.formatNumberByMode(exactTrig.doubleValue, request.numberFormatMode, request.precision, '.')
                }
                val steps = NumericStepGenerator.generateSteps(
                    tree = effectiveTree,
                    angleMode = request.angleMode,
                    ansValue = ansVal,
                    precision = request.precision,
                    finalDisplay = exactTrig.display,
                    budget = budget
                )
                MathResult.ApproximateScalar(
                    value = exactTrig.doubleValue,
                    formatted = formatted,
                    precision = request.precision,
                    exactDisplay = if (request.numberFormatMode == NumberFormatMode.NORM) exactTrig.display else null,
                    isExactDecimal = exactTrig.isExactDecimal && request.numberFormatMode == NumberFormatMode.NORM,
                    exactAnswer = exactTrig.display,
                    steps = steps
                )
            } else {
                when (val value = Evaluator(request.angleMode, ansVal, budget).evaluate(effectiveTree)) {
                    is NumericValue.Exact -> {
                        val dMode = if (request.numberFormatMode != NumberFormatMode.NORM) {
                            runCatching { value.value.toDoubleChecked() }.getOrNull()?.takeIf { it.isFinite() }
                        } else null
                        if (dMode != null) {
                            val formatted = MathDisplayFormatter.formatNumberByMode(dMode, request.numberFormatMode, request.precision, '.')
                            MathResult.ApproximateScalar(
                                value = dMode,
                                formatted = formatted,
                                exactAnswer = value.value.toString(),
                                precision = request.precision,
                                steps = NumericStepGenerator.generateSteps(
                                    tree = effectiveTree,
                                    angleMode = request.angleMode,
                                    ansValue = ansVal,
                                    precision = request.precision,
                                    finalDisplay = formatted,
                                    budget = budget
                                )
                            )
                        } else {
                            val display = value.value.toString()
                            val steps = NumericStepGenerator.generateSteps(
                                tree = effectiveTree,
                                angleMode = request.angleMode,
                                ansValue = ansVal,
                                precision = request.precision,
                                finalDisplay = display,
                                budget = budget
                            )
                            MathResult.ExactScalar(display, steps = steps)
                        }
                    }
                    is NumericValue.Approximate -> {
                        val formatted = if (request.numberFormatMode == NumberFormatMode.NORM) {
                            formatApproximation(value.value, request.precision)
                        } else {
                            MathDisplayFormatter.formatNumberByMode(value.value, request.numberFormatMode, request.precision, '.')
                        }
                        val steps = NumericStepGenerator.generateSteps(
                            tree = effectiveTree,
                            angleMode = request.angleMode,
                            ansValue = ansVal,
                            precision = request.precision,
                            finalDisplay = formatted,
                            budget = budget
                        )
                        MathResult.ApproximateScalar(
                            value = value.value,
                            formatted = formatted,
                            precision = request.precision,
                            steps = steps
                        )
                    }
                }
            }
        }
    } catch (error: MathEngineError) {
        MathResult.Failure(error.message ?: EngineStrings.t("Ошибка вычисления", "Calculation error"), error.sourceRange?.start, error.sourceRange)
    } catch (cancelled: CalculationCancelledException) {
        MathResult.Failure(cancelled.message ?: EngineStrings.t("Слишком сложное выражение", "Expression is too complex"), null, null)
    }

    private fun unwrapGroup(node: ExpressionNode): ExpressionNode =
        if (node is GroupExpression) unwrapGroup(node.expression) else node

    fun parseAnsValue(lastAnswer: String?): NumericValue? {
        val raw = lastAnswer?.trim()
            ?.removePrefix("≈")
            ?.removeSuffix("…")
            ?.trim()
            ?.replace('−', '-')
            ?.takeIf { it.isNotEmpty() }
            ?: return null
        val trimmed = normalizeScientificNotation(raw)
        if (lastAnswer.trimStart().startsWith("≈")) {
            trimmed.replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }?.let {
                return NumericValue.Approximate(it)
            }
        }
        val parts = trimmed.split('/')
        if (parts.size == 2) {
            val rational = runCatching {
                Rational.of(parts[0].trim().toBigInteger(), parts[1].trim().toBigInteger())
            }.getOrNull()
            if (rational != null) return NumericValue.Exact(rational)
        }
        parsePeriodicLiteral(trimmed)?.let { return NumericValue.Exact(it) }
        val decimal = runCatching { Rational.fromDecimalLiteral(trimmed.replace(',', '.')) }.getOrNull()
        if (decimal != null) return NumericValue.Exact(decimal)
        val approx = trimmed.replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }
        if (approx != null) return NumericValue.Approximate(approx)
        return ExactTrigMath.parseDisplayValueOrNull(trimmed)?.toDoubleChecked()?.takeIf { it.isFinite() }?.let {
            NumericValue.Approximate(it)
        }
    }

    private fun normalizeScientificNotation(text: String): String {
        val match = SCIENTIFIC_DISPLAY_REGEX.matchEntire(text) ?: return text
        val mantissa = match.groupValues[1].replace(',', '.').replace('−', '-')
        val expDigits = match.groupValues[2].map { ch ->
            when (ch) {
                '⁻', '−' -> '-'
                '⁺' -> '+'
                '⁰' -> '0'; '¹' -> '1'; '²' -> '2'; '³' -> '3'; '⁴' -> '4'
                '⁵' -> '5'; '⁶' -> '6'; '⁷' -> '7'; '⁸' -> '8'; '⁹' -> '9'
                else -> ch
            }
        }.joinToString("")
        return "${mantissa}e$expDigits"
    }

    private val SCIENTIFIC_DISPLAY_REGEX = Regex("""^([−\-]?\d+(?:[.,]\d+)?)\s*[×*·]\s*10([⁻⁺−\-+⁰¹²³⁴⁵⁶⁷⁸⁹0-9]+)$""")

    private fun parsePeriodicLiteral(text: String): Rational? {
        val match = Regex("^(-?)(\\d+)[.,](\\d*)\\((\\d+)\\)$").matchEntire(text) ?: return null
        val neg = match.groupValues[1] == "-"
        val whole = match.groupValues[2]
        val pre = match.groupValues[3]
        val rep = match.groupValues[4]
        if (rep.isEmpty()) return null
        val nonRepDigits = (whole + pre).toBigInteger()
        val allDigits = (whole + pre + rep).toBigInteger()
        val ten = java.math.BigInteger.TEN
        val numerator = allDigits - nonRepDigits
        val denominator = (ten.pow(pre.length + rep.length)) - ten.pow(pre.length)
        val rational = Rational.of(if (neg) -numerator else numerator, denominator)
        return rational
    }

    fun formatApproximation(value: Double, precision: Int): String {
        if (!value.isFinite()) return if (value < 0.0) "−∞" else "∞"
        if (value == 0.0) return "0"
        val absVal = abs(value)
        if (absVal < 1e-4 || absVal >= 1e12) {
            return MathDisplayFormatter.formatScientific(value, precision, '.')
        }
        val plain = BigDecimal.valueOf(value)
            .setScale(precision, RoundingMode.HALF_UP)
            .stripTrailingZeros()
            .toPlainString()
        if (plain == "0" || plain == "-0") {
            return MathDisplayFormatter.formatScientific(value, precision, '.')
        }
        return plain
    }

    private class Evaluator(
        private val angleMode: AngleMode,
        private val ansValue: NumericValue? = null,
        private val budget: CalculationBudget = CalculationBudgetScope.current(),
        private val boundValues: Map<String, NumericValue> = emptyMap()
    ) {
        fun evaluate(node: ExpressionNode): NumericValue = try {
            budget.check()
            eval(node, null)
        } catch (error: DivisionByZero) {
            throw DivisionByZero(error.sourceRange.takeIf { it.endExclusive > 0 } ?: node.sourceRange)
        } catch (error: NumericOverflow) {
            if (error.sourceRange == null) throw NumericOverflow(error.message ?: EngineStrings.t("Переполнение", "Numeric overflow"), node.sourceRange)
            throw error
        }

        private fun eval(node: ExpressionNode, percentBase: NumericValue?): NumericValue {
            budget.check()
            return when (node) {
            is NumberLiteral -> NumericValue.Exact(node.value)
            is Constant -> {
                boundValues[node.name.lowercase()]?.let { return@eval it }
                PhysicalConstants.find(node.name)?.let { spec ->
                    return@eval if (spec.exactRational != null) {
                        NumericValue.Exact(spec.exactRational)
                    } else {
                        NumericValue.Approximate(spec.approxValue)
                    }
                }
                when (node.name) {
                    "pi", "π" -> NumericValue.Approximate(PI)
                    "e" -> NumericValue.Approximate(kotlin.math.E)
                    "ans" -> ansValue ?: throw DomainError(EngineStrings.t("Нет предыдущего результата Ans", "No previous Ans result"), node.sourceRange)
                    else -> throw UnsupportedOperation(EngineStrings.t("Переменная «${node.name}» пока не поддерживается", "Variable \"${node.name}\" is not supported yet"), node.sourceRange)
                }
            }
            is GroupExpression -> eval(node.expression, percentBase)
            is UnaryExpression -> unary(node, percentBase)
            is BinaryExpression -> binary(node)
            is PostfixExpression -> postfix(node, percentBase)
            is FunctionCall -> function(node)
            }
        }

        private fun unary(node: UnaryExpression, percentBase: NumericValue? = null): NumericValue {
            val value = eval(node.operand, percentBase)
            return when (node.operator) {
                UnaryOperator.PLUS -> value
                UnaryOperator.MINUS -> when (value) {
                    is NumericValue.Exact -> NumericValue.Exact(-value.value)
                    is NumericValue.Approximate -> NumericValue.Approximate(-value.value)
                }
                UnaryOperator.SQUARE_ROOT -> squareRoot(value, node.sourceRange)
            }
        }

        private fun binary(node: BinaryExpression): NumericValue {
            val left = eval(node.left, null)
            val right = eval(node.right, if ((node.operator == BinaryOperator.ADD || node.operator == BinaryOperator.SUBTRACT) && hasDirectPercent(node.right)) left else null)
            if (node.operator == BinaryOperator.DIVIDE && isZero(right)) throw DivisionByZero(node.sourceRange)
            if (node.operator == BinaryOperator.POWER) return power(left, right, node.sourceRange)
            if (left is NumericValue.Exact && right is NumericValue.Exact) {
                return try {
                    NumericValue.Exact(when (node.operator) {
                        BinaryOperator.ADD -> left.value + right.value
                        BinaryOperator.SUBTRACT -> left.value - right.value
                        BinaryOperator.MULTIPLY -> left.value * right.value
                        BinaryOperator.DIVIDE -> left.value / right.value
                        BinaryOperator.POWER -> error("Handled above")
                    })
                } catch (error: DivisionByZero) {
                    throw DivisionByZero(node.sourceRange)
                } catch (error: NumericOverflow) {
                    throw NumericOverflow(error.message ?: EngineStrings.t("Число слишком велико", "Number is too large"), node.sourceRange)
                }
            }
            val a = asDouble(left, node.sourceRange)
            val b = asDouble(right, node.sourceRange)
            val result = when (node.operator) {
                BinaryOperator.ADD -> a + b
                BinaryOperator.SUBTRACT -> a - b
                BinaryOperator.MULTIPLY -> a * b
                BinaryOperator.DIVIDE -> a / b
                BinaryOperator.POWER -> error("Handled above")
            }
            return approximate(result, node.sourceRange)
        }

        private fun postfix(node: PostfixExpression, percentBase: NumericValue?): NumericValue {
            val value = eval(node.operand, null)
            return when (node.operator) {
                PostfixOperator.PERCENT -> {
                    val base = percentBase ?: NumericValue.Exact(Rational.ONE)
                    multiply(value, divide(base, NumericValue.Exact(Rational.of(100)), node.sourceRange), node.sourceRange)
                }
                PostfixOperator.FACTORIAL -> factorial(value, node.sourceRange)
                PostfixOperator.DEGREE -> when (angleMode) {
                    AngleMode.DEG -> value
                    AngleMode.RAD -> multiply(value, NumericValue.Approximate(PI / 180.0), node.sourceRange)
                    AngleMode.GRAD -> multiply(value, NumericValue.Exact(Rational.of(java.math.BigInteger.valueOf(10L), java.math.BigInteger.valueOf(9L))), node.sourceRange)
                }
            }
        }

        private fun function(node: FunctionCall): NumericValue {
            if (node.name == "sum" || node.name == "prod") {
                return CalculusEngine.evaluateSeriesNumeric(node, angleMode, budget, boundValues) { subNode, subBounds ->
                    Evaluator(angleMode, ansValue, budget, subBounds).evaluate(subNode)
                }
            }
            val args = node.arguments.map { eval(it, null) }
            fun one(): NumericValue {
                if (args.size != 1) throw DomainError(EngineStrings.t("Функция ${node.name} принимает один аргумент", "Function ${node.name} takes 1 argument"), node.sourceRange)
                return args[0]
            }
            fun two(): Pair<NumericValue, NumericValue> {
                if (args.size != 2) throw DomainError(EngineStrings.t("Функция ${node.name} принимает два аргумента", "Function ${node.name} takes 2 arguments"), node.sourceRange)
                return args[0] to args[1]
            }
            fun radians(value: Double) = angleMode.toRadians(value)
            fun angle(value: Double) = angleMode.fromRadians(value)
            fun fmtArg(raw: Double): String {
                val num = formatApproximation(raw, 4).replace('-', '−')
                return when (angleMode) {
                    AngleMode.DEG -> "${num}°"
                    AngleMode.GRAD -> "$num grad"
                    AngleMode.RAD -> num
                }
            }

            return when (node.name) {
                "sin" -> approximate(sin(radians(asDouble(one(), node.sourceRange))), node.sourceRange)
                "cos" -> approximate(cos(radians(asDouble(one(), node.sourceRange))), node.sourceRange)
                "tan" -> {
                    val raw = asDouble(one(), node.sourceRange)
                    val r = radians(raw)
                    if (abs(cos(r)) < 1e-14) {
                        throw DomainError(EngineStrings.t("Не определено: tan ${fmtArg(raw)} не существует (cos ${fmtArg(raw)} = 0)", "Undefined: tan ${fmtArg(raw)} does not exist (cos ${fmtArg(raw)} = 0)"), node.sourceRange)
                    }
                    approximate(tan(r), node.sourceRange)
                }
                "cot" -> {
                    val raw = asDouble(one(), node.sourceRange)
                    val r = radians(raw)
                    if (abs(sin(r)) < 1e-14) {
                        throw DomainError(EngineStrings.t("Не определено: cot ${fmtArg(raw)} не существует (sin ${fmtArg(raw)} = 0)", "Undefined: cot ${fmtArg(raw)} does not exist (sin ${fmtArg(raw)} = 0)"), node.sourceRange)
                    }
                    approximate(cos(r) / sin(r), node.sourceRange)
                }
                "sec" -> {
                    val raw = asDouble(one(), node.sourceRange)
                    val r = radians(raw)
                    val c = cos(r)
                    if (abs(c) < 1e-14) {
                        throw DomainError(EngineStrings.t("Не определено: sec ${fmtArg(raw)} не существует (cos ${fmtArg(raw)} = 0)", "Undefined: sec ${fmtArg(raw)} does not exist (cos ${fmtArg(raw)} = 0)"), node.sourceRange)
                    }
                    approximate(1.0 / c, node.sourceRange)
                }
                "csc" -> {
                    val raw = asDouble(one(), node.sourceRange)
                    val r = radians(raw)
                    val s = sin(r)
                    if (abs(s) < 1e-14) {
                        throw DomainError(EngineStrings.t("Не определено: csc ${fmtArg(raw)} не существует (sin ${fmtArg(raw)} = 0)", "Undefined: csc ${fmtArg(raw)} does not exist (sin ${fmtArg(raw)} = 0)"), node.sourceRange)
                    }
                    approximate(1.0 / s, node.sourceRange)
                }
                "asin" -> inverseTrig(one(), node.sourceRange) {
                    if (it !in -1.0..1.0) throw DomainError(EngineStrings.t("Аргумент arcsin должен быть от −1 до 1", "Argument of arcsin must be between −1 and 1"), node.sourceRange)
                    angle(asin(it))
                }
                "acos" -> inverseTrig(one(), node.sourceRange) {
                    if (it !in -1.0..1.0) throw DomainError(EngineStrings.t("Аргумент arccos должен быть от −1 до 1", "Argument of arccos must be between −1 and 1"), node.sourceRange)
                    angle(acos(it))
                }
                "atan" -> approximate(angle(atan(asDouble(one(), node.sourceRange))), node.sourceRange)
                "acot" -> approximate(angle(PI / 2.0 - atan(asDouble(one(), node.sourceRange))), node.sourceRange)
                "asec" -> inverseTrig(one(), node.sourceRange) {
                    if (abs(it) < 1.0) throw DomainError(EngineStrings.t("Аргумент arcsec должен удовлетворять |x| ≥ 1", "Argument of arcsec must satisfy |x| ≥ 1"), node.sourceRange)
                    angle(acos(1.0 / it))
                }
                "acsc" -> inverseTrig(one(), node.sourceRange) {
                    if (abs(it) < 1.0) throw DomainError(EngineStrings.t("Аргумент arccsc должен удовлетворять |x| ≥ 1", "Argument of arccsc must satisfy |x| ≥ 1"), node.sourceRange)
                    angle(asin(1.0 / it))
                }
                "sinh" -> approximate(sinh(asDouble(one(), node.sourceRange)), node.sourceRange)
                "cosh" -> approximate(cosh(asDouble(one(), node.sourceRange)), node.sourceRange)
                "tanh" -> approximate(tanh(asDouble(one(), node.sourceRange)), node.sourceRange)
                "coth" -> {
                    val x = asDouble(one(), node.sourceRange)
                    if (abs(x) < 1e-15) throw DomainError(EngineStrings.t("Не определено: coth(0) не существует (sinh 0 = 0)", "Undefined: coth(0) does not exist (sinh 0 = 0)"), node.sourceRange)
                    approximate(1.0 / tanh(x), node.sourceRange)
                }
                "sech" -> {
                    val x = asDouble(one(), node.sourceRange)
                    approximate(if (abs(x) > 709.0) 0.0 else 1.0 / cosh(x), node.sourceRange)
                }
                "csch" -> {
                    val x = asDouble(one(), node.sourceRange)
                    if (abs(x) < 1e-15) throw DomainError(EngineStrings.t("Не определено: csch(0) не существует (sinh 0 = 0)", "Undefined: csch(0) does not exist (sinh 0 = 0)"), node.sourceRange)
                    approximate(if (abs(x) > 709.0) 0.0 else 1.0 / sinh(x), node.sourceRange)
                }
                "arsinh" -> {
                    val x = asDouble(one(), node.sourceRange)
                    val res = when {
                        x == 0.0 -> 0.0
                        x < 0.0 -> -ln(-x + hypot(x, 1.0))
                        else -> ln(x + hypot(x, 1.0))
                    }
                    approximate(res, node.sourceRange)
                }
                "arcosh" -> {
                    val x = asDouble(one(), node.sourceRange)
                    if (x < 1.0) throw DomainError(EngineStrings.t("Аргумент arcosh должен быть ≥ 1", "Argument of arcosh must be ≥ 1"), node.sourceRange)
                    approximate(ln(x + sqrt(x - 1.0) * sqrt(x + 1.0)), node.sourceRange)
                }
                "artanh" -> {
                    val x = asDouble(one(), node.sourceRange)
                    if (abs(x) >= 1.0) throw DomainError(EngineStrings.t("Аргумент artanh должен удовлетворять |x| < 1", "Argument of artanh must satisfy |x| < 1"), node.sourceRange)
                    approximate(0.5 * ln((1.0 + x) / (1.0 - x)), node.sourceRange)
                }
                "arcoth" -> {
                    val x = asDouble(one(), node.sourceRange)
                    if (abs(x) <= 1.0) throw DomainError(EngineStrings.t("Аргумент arcoth должен удовлетворять |x| > 1", "Argument of arcoth must satisfy |x| > 1"), node.sourceRange)
                    approximate(0.5 * ln((x + 1.0) / (x - 1.0)), node.sourceRange)
                }
                "arsech" -> {
                    val x = asDouble(one(), node.sourceRange)
                    if (x <= 0.0 || x > 1.0) throw DomainError(EngineStrings.t("Аргумент arsech должен удовлетворять 0 < x ≤ 1", "Argument of arsech must satisfy 0 < x ≤ 1"), node.sourceRange)
                    approximate(ln((1.0 + sqrt(1.0 - x * x)) / x), node.sourceRange)
                }
                "arcsch" -> {
                    val x = asDouble(one(), node.sourceRange)
                    if (x == 0.0) throw DomainError(EngineStrings.t("Не определено: arcsch(0) не существует", "Undefined: arcsch(0) does not exist"), node.sourceRange)
                    val ax = abs(x)
                    val res = ln(1.0 / ax + hypot(1.0 / ax, 1.0))
                    approximate(if (x < 0.0) -res else res, node.sourceRange)
                }
                "sqrt" -> squareRoot(one(), node.sourceRange)
                "cbrt" -> cubeRoot(one(), node.sourceRange)
                "root" -> two().let { (degree, radicand) -> nthRoot(degree, radicand, node.sourceRange) }
                "abs" -> when (val value = one()) {
                    is NumericValue.Exact -> NumericValue.Exact(value.value.abs())
                    is NumericValue.Approximate -> NumericValue.Approximate(abs(value.value))
                }
                "ln" -> logarithm(one(), node.sourceRange, "ln") { ln(it) }
                "log" -> if (args.size == 2) {
                    logarithmWithBase(args[0], args[1], node.sourceRange)
                } else {
                    logarithm(one(), node.sourceRange, "log") { log10(it) }
                }
                "log10" -> logarithm(one(), node.sourceRange, "log") { log10(it) }
                "log2" -> logarithm(one(), node.sourceRange, "log2") { ln(it) / ln(2.0) }
                "exp" -> approximate(exp(asDouble(one(), node.sourceRange)), node.sourceRange)
                "floor" -> integralRound(one(), node.sourceRange, RoundMode.FLOOR)
                "ceil" -> integralRound(one(), node.sourceRange, RoundMode.CEIL)
                "round" -> integralRound(one(), node.sourceRange, RoundMode.HALF_EVEN)
                "sign" -> {
                    val v = asDouble(one(), node.sourceRange)
                    NumericValue.Exact(
                        when {
                            v > 0.0 -> Rational.ONE
                            v < 0.0 -> Rational.of(-1L)
                            else -> Rational.ZERO
                        }
                    )
                }
                "fact" -> factorial(one(), node.sourceRange)
                "gamma" -> approximate(SpecialMathFunctions.gamma(asDouble(one(), node.sourceRange), node.sourceRange), node.sourceRange)
                "normpdf" -> when (args.size) {
                    1 -> approximate(SpecialMathFunctions.normPdf(asDouble(args[0], node.sourceRange), range = node.sourceRange), node.sourceRange)
                    3 -> approximate(
                        SpecialMathFunctions.normPdf(
                            asDouble(args[0], node.sourceRange),
                            asDouble(args[1], node.sourceRange),
                            asDouble(args[2], node.sourceRange),
                            node.sourceRange
                        ),
                        node.sourceRange
                    )
                    else -> throw DomainError(EngineStrings.t("normPdf принимает 1 или 3 аргумента: normPdf(x) или normPdf(x; μ; σ)", "normPdf takes 1 or 3 arguments: normPdf(x) or normPdf(x; μ; σ)"), node.sourceRange)
                }
                "normcdf" -> when (args.size) {
                    1 -> approximate(SpecialMathFunctions.normCdf(asDouble(args[0], node.sourceRange), range = node.sourceRange), node.sourceRange)
                    3 -> approximate(
                        SpecialMathFunctions.normCdf(
                            asDouble(args[0], node.sourceRange),
                            asDouble(args[1], node.sourceRange),
                            asDouble(args[2], node.sourceRange),
                            node.sourceRange
                        ),
                        node.sourceRange
                    )
                    else -> throw DomainError(EngineStrings.t("normCdf принимает 1 или 3 аргумента: normCdf(x) или normCdf(x; μ; σ)", "normCdf takes 1 or 3 arguments: normCdf(x) or normCdf(x; μ; σ)"), node.sourceRange)
                }
                "invnorm" -> when (args.size) {
                    1 -> approximate(SpecialMathFunctions.invNorm(asDouble(args[0], node.sourceRange), range = node.sourceRange), node.sourceRange)
                    3 -> approximate(
                        SpecialMathFunctions.invNorm(
                            asDouble(args[0], node.sourceRange),
                            asDouble(args[1], node.sourceRange),
                            asDouble(args[2], node.sourceRange),
                            node.sourceRange
                        ),
                        node.sourceRange
                    )
                    else -> throw DomainError(EngineStrings.t("invNorm принимает 1 или 3 аргумента: invNorm(p) или invNorm(p; μ; σ)", "invNorm takes 1 or 3 arguments: invNorm(p) or invNorm(p; μ; σ)"), node.sourceRange)
                }
                "binompdf" -> {
                    if (args.size != 3) throw DomainError(EngineStrings.t("binomPdf принимает 3 аргумента: binomPdf(k; n; p)", "binomPdf takes 3 arguments: binomPdf(k; n; p)"), node.sourceRange)
                    approximate(
                        SpecialMathFunctions.binomPdf(
                            asDouble(args[0], node.sourceRange),
                            asDouble(args[1], node.sourceRange),
                            asDouble(args[2], node.sourceRange),
                            node.sourceRange
                        ),
                        node.sourceRange
                    )
                }
                "poissonpdf" -> two().let { (kVal, lamVal) ->
                    approximate(
                        SpecialMathFunctions.poissonPdf(
                            asDouble(kVal, node.sourceRange),
                            asDouble(lamVal, node.sourceRange),
                            node.sourceRange
                        ),
                        node.sourceRange
                    )
                }
                "ncr" -> two().let { (nVal, kVal) ->
                    val n = requireSmallInt(nVal, "nCr", node.sourceRange)
                    val k = requireSmallInt(kVal, "nCr", node.sourceRange)
                    exactOrApproxBigInt(NumberTheoryHelper.combinations(n, k, budget), node.sourceRange)
                }
                "npr" -> two().let { (nVal, kVal) ->
                    val n = requireSmallInt(nVal, "nPr", node.sourceRange)
                    val k = requireSmallInt(kVal, "nPr", node.sourceRange)
                    exactOrApproxBigInt(NumberTheoryHelper.permutations(n, k, budget), node.sourceRange)
                }
                "gcd" -> {
                    if (args.size < 2) throw DomainError(EngineStrings.t("gcd требует минимум 2 аргумента", "gcd requires at least 2 arguments"), node.sourceRange)
                    val ints = args.map { requireBigInt(it, "gcd", node.sourceRange) }
                    exactOrApproxBigInt(NumberTheoryHelper.gcd(ints), node.sourceRange)
                }
                "lcm" -> {
                    if (args.size < 2) throw DomainError(EngineStrings.t("lcm требует минимум 2 аргумента", "lcm requires at least 2 arguments"), node.sourceRange)
                    val ints = args.map { requireBigInt(it, "lcm", node.sourceRange) }
                    exactOrApproxBigInt(NumberTheoryHelper.lcm(ints, budget), node.sourceRange)
                }
                "mod" -> two().let { (aVal, bVal) ->
                    if (aVal is NumericValue.Exact && bVal is NumericValue.Exact &&
                        aVal.value.isInteger() && bVal.value.isInteger()
                    ) {
                        val b = bVal.value.numerator
                        if (b == java.math.BigInteger.ZERO) throw DivisionByZero(node.sourceRange)
                        val r = aVal.value.numerator.remainder(b)
                        val nonNeg = if (r.signum() < 0) r.add(b.abs()) else r
                        NumericValue.Exact(Rational.of(nonNeg, java.math.BigInteger.ONE))
                    } else {
                        val a = asDouble(aVal, node.sourceRange)
                        val b = asDouble(bVal, node.sourceRange)
                        if (b == 0.0) throw DivisionByZero(node.sourceRange)
                        val rem = ((a % b) + abs(b)) % abs(b)
                        approximate(rem, node.sourceRange)
                    }
                }
                "hypot" -> two().let { (a, b) -> approximate(hypot(asDouble(a, node.sourceRange), asDouble(b, node.sourceRange)), node.sourceRange) }
                "deg" -> approximate(asDouble(one(), node.sourceRange) * 180.0 / PI, node.sourceRange)
                "rad" -> approximate(asDouble(one(), node.sourceRange) * PI / 180.0, node.sourceRange)
                "clamp" -> {
                    if (args.size != 3) throw DomainError(EngineStrings.t("clamp принимает 3 аргумента: clamp(x; min; max)", "clamp takes 3 arguments: clamp(x; min; max)"), node.sourceRange)
                    val x = asDouble(args[0], node.sourceRange)
                    val lo = asDouble(args[1], node.sourceRange)
                    val hi = asDouble(args[2], node.sourceRange)
                    if (lo > hi) throw DomainError(EngineStrings.t("В clamp(x; min; max) должно быть min ≤ max", "clamp(x; min; max) requires min ≤ max"), node.sourceRange)
                    approximate(x.coerceIn(lo, hi), node.sourceRange)
                }
                "lerp" -> {
                    if (args.size != 3) throw DomainError(EngineStrings.t("lerp принимает 3 аргумента: lerp(a; b; t)", "lerp takes 3 arguments: lerp(a; b; t)"), node.sourceRange)
                    val a = asDouble(args[0], node.sourceRange)
                    val b = asDouble(args[1], node.sourceRange)
                    val t = asDouble(args[2], node.sourceRange)
                    approximate(a + (b - a) * t, node.sourceRange)
                }
                "bitand" -> two().let { (a, b) ->
                    val x = requireBigInt(a, "bitand", node.sourceRange)
                    val y = requireBigInt(b, "bitand", node.sourceRange)
                    exactOrApproxBigInt(x.and(y), node.sourceRange)
                }
                "bitor" -> two().let { (a, b) ->
                    val x = requireBigInt(a, "bitor", node.sourceRange)
                    val y = requireBigInt(b, "bitor", node.sourceRange)
                    exactOrApproxBigInt(x.or(y), node.sourceRange)
                }
                "bitxor" -> two().let { (a, b) ->
                    val x = requireBigInt(a, "bitxor", node.sourceRange)
                    val y = requireBigInt(b, "bitxor", node.sourceRange)
                    exactOrApproxBigInt(x.xor(y), node.sourceRange)
                }
                "bitnot" -> {
                    val x = requireBigInt(one(), "bitnot", node.sourceRange)
                    exactOrApproxBigInt(x.not(), node.sourceRange)
                }
                "shl" -> two().let { (a, b) ->
                    val x = requireBigInt(a, "shl", node.sourceRange)
                    val shift = requireSmallInt(b, "shl", node.sourceRange).coerceIn(0, 64)
                    exactOrApproxBigInt(x.shiftLeft(shift), node.sourceRange)
                }
                "shr" -> two().let { (a, b) ->
                    val x = requireBigInt(a, "shr", node.sourceRange)
                    val shift = requireSmallInt(b, "shr", node.sourceRange).coerceIn(0, 64)
                    exactOrApproxBigInt(x.shiftRight(shift), node.sourceRange)
                }
                "min", "max" -> {
                    if (args.isEmpty()) throw DomainError(EngineStrings.t("Функция ${node.name} требует хотя бы один аргумент", "Function ${node.name} requires at least 1 argument"), node.sourceRange)
                    args.reduce { best, next ->
                        val comparison = compare(best, next, node.sourceRange)
                        if ((node.name == "min" && comparison <= 0) || (node.name == "max" && comparison >= 0)) best else next
                    }
                }
                "pow" -> two().let { (a, b) -> power(a, b, node.sourceRange) }
                else -> throw UnsupportedOperation(EngineStrings.t("Функция «${node.name}» пока не поддерживается", "Function \"${node.name}\" is not supported yet"), node.sourceRange)
            }
        }

        private fun requireSmallInt(value: NumericValue, fnName: String, range: SourceRange): Int {
            val big = requireBigInt(value, fnName, range)
            if (big.bitLength() > 20) throw ExpressionTooComplex(EngineStrings.t("Аргумент $fnName слишком велик", "Argument of $fnName is too large"), range)
            return big.toInt()
        }

        private fun requireBigInt(value: NumericValue, fnName: String, range: SourceRange): java.math.BigInteger = when (value) {
            is NumericValue.Exact -> if (value.value.isInteger()) value.value.numerator
            else throw DomainError(EngineStrings.t("$fnName принимает только целые числа", "$fnName accepts only integers"), range)
            is NumericValue.Approximate -> if (value.value.isFinite() && value.value % 1.0 == 0.0 && abs(value.value) < 9e15) {
                value.value.toLong().toBigInteger()
            } else {
                throw DomainError(EngineStrings.t("$fnName принимает только целые числа", "$fnName accepts only integers"), range)
            }
        }

        private fun exactOrApproxBigInt(value: java.math.BigInteger, range: SourceRange): NumericValue {
            return try {
                NumericValue.Exact(Rational.of(value, java.math.BigInteger.ONE))
            } catch (_: MathEngineError) {
                approximate(value.toDouble(), range)
            }
        }

        private fun inverseTrig(value: NumericValue, range: SourceRange, block: (Double) -> Double): NumericValue =
            approximate(block(asDouble(value, range)), range)

        private fun logarithm(value: NumericValue, range: SourceRange, name: String, block: (Double) -> Double): NumericValue {
            val number = asDouble(value, range)
            if (number <= 0.0) throw DomainError(EngineStrings.t("Логарифм определён только для чисел больше 0", "Logarithm is defined only for numbers greater than 0"), range)
            return approximate(block(number), range)
        }

        private fun logarithmWithBase(base: NumericValue, arg: NumericValue, range: SourceRange): NumericValue {
            val baseDouble = asDouble(base, range)
            val argDouble = asDouble(arg, range)
            if (baseDouble <= 0.0 || baseDouble == 1.0) {
                throw DomainError(EngineStrings.t("Основание логарифма должно быть больше 0 и ≠ 1", "Logarithm base must be greater than 0 and ≠ 1"), range)
            }
            if (argDouble <= 0.0) {
                throw DomainError(EngineStrings.t("Логарифм определён только для чисел больше 0", "Logarithm is defined only for numbers greater than 0"), range)
            }
            if (base is NumericValue.Exact && arg is NumericValue.Exact) {
                RadicalMath.exactRationalLog(base.value, arg.value)?.let { return NumericValue.Exact(it) }
            }
            return approximate(ln(argDouble) / ln(baseDouble), range)
        }

        private fun nthRoot(degree: NumericValue, radicand: NumericValue, range: SourceRange): NumericValue {
            val nInt = when (degree) {
                is NumericValue.Exact -> if (degree.value.isInteger() && degree.value.numerator.bitLength() < 16) degree.value.numerator.toInt() else null
                is NumericValue.Approximate -> if (degree.value % 1.0 == 0.0 && abs(degree.value) <= 1000.0) degree.value.toInt() else null
            } ?: throw DomainError(EngineStrings.t("Степень корня должна быть целым числом ≠ 0", "Root degree must be a non-zero integer"), range)
            if (nInt <= 0) throw DomainError(EngineStrings.t("Степень корня должна быть положительным целым числом", "Root degree must be a positive integer"), range)
            if (radicand is NumericValue.Exact) {
                if (radicand.value.numerator.signum() < 0 && nInt % 2 == 0) {
                    throw DomainError(EngineStrings.t("Корень чётной степени из отрицательного числа не определён", "Even root of a negative number is undefined"), range)
                }
                val numRoot = RadicalMath.exactIntegerNthRoot(radicand.value.numerator, nInt)
                val denRoot = RadicalMath.exactIntegerNthRoot(radicand.value.denominator, nInt)
                if (numRoot != null && denRoot != null) {
                    return NumericValue.Exact(Rational.of(numRoot, denRoot))
                }
            }
            val x = asDouble(radicand, range)
            if (x < 0.0 && nInt % 2 == 0) {
                throw DomainError(EngineStrings.t("Корень чётной степени из отрицательного числа не определён", "Even root of a negative number is undefined"), range)
            }
            return if (x < 0.0) approximate(-(-x).pow(1.0 / nInt.toDouble()), range)
            else approximate(x.pow(1.0 / nInt.toDouble()), range)
        }

        private fun squareRoot(value: NumericValue, range: SourceRange): NumericValue {
            budget.check()
            if (value is NumericValue.Exact) {
                if (value.value.numerator.signum() < 0) throw DomainError(EngineStrings.t("Нет вещественного корня", "No real root"), range)
                val numeratorRoot = Rational.integerSquareRoot(value.value.numerator, budget)
                val denominatorRoot = Rational.integerSquareRoot(value.value.denominator, budget)
                if (numeratorRoot.multiply(numeratorRoot) == value.value.numerator && denominatorRoot.multiply(denominatorRoot) == value.value.denominator) {
                    return NumericValue.Exact(Rational.of(numeratorRoot, denominatorRoot))
                }
            }
            val number = asDouble(value, range)
            if (number < 0.0) throw DomainError(EngineStrings.t("Нет вещественного корня", "No real root"), range)
            return approximate(sqrt(number), range)
        }

        private fun cubeRoot(value: NumericValue, range: SourceRange): NumericValue {
            budget.check()
            if (value is NumericValue.Exact) {
                val numRoot = exactIntegerCubeRoot(value.value.numerator)
                val denRoot = exactIntegerCubeRoot(value.value.denominator)
                if (numRoot != null && denRoot != null) {
                    return NumericValue.Exact(Rational.of(numRoot, denRoot))
                }
            }
            return approximate(cbrt(asDouble(value, range)), range)
        }

        private fun exactIntegerCubeRoot(value: java.math.BigInteger): java.math.BigInteger? {
            if (value == java.math.BigInteger.ZERO || value == java.math.BigInteger.ONE) return value
            val negative = value.signum() < 0
            val absVal = value.abs()
            var low = java.math.BigInteger.ONE
            var high = java.math.BigInteger.ONE.shiftLeft((absVal.bitLength() + 2) / 3)
            while (low <= high) {
                budget.check()
                val mid = low.add(high).shiftRight(1)
                val cube = mid.pow(3)
                val cmp = cube.compareTo(absVal)
                when {
                    cmp == 0 -> return if (negative) mid.negate() else mid
                    cmp < 0 -> low = mid.add(java.math.BigInteger.ONE)
                    else -> high = mid.subtract(java.math.BigInteger.ONE)
                }
            }
            return null
        }

        private fun power(base: NumericValue, exponent: NumericValue, range: SourceRange): NumericValue {
            budget.check()
            if (exponent is NumericValue.Exact && exponent.value.isInteger()) {
                val integer = exponent.value.numerator
                if (integer.bitLength() > 31) {
                    val doubleFallback = runCatching { asDouble(base, range).pow(integer.toDouble()) }.getOrNull()
                    if (doubleFallback != null && doubleFallback.isFinite()) {
                        return approximate(doubleFallback, range)
                    }
                    throw ExpressionTooComplex(EngineStrings.t("Слишком большое число: показатель степени превышает допустимый диапазон", "Number too large: exponent exceeds the supported range"), range)
                }
                return when (base) {
                    is NumericValue.Exact -> try {
                        NumericValue.Exact(base.value.pow(integer.toInt()))
                    } catch (error: DivisionByZero) {
                        throw DivisionByZero(range)
                    } catch (error: MathEngineError) {
                        val approxVal = runCatching { base.value.toDoubleChecked().pow(integer.toInt()) }.getOrNull()
                        if (approxVal != null && approxVal.isFinite() && approxVal != 0.0) {
                            approximate(approxVal, range)
                        } else if (error is ExpressionTooComplex) {
                            throw ExpressionTooComplex(EngineStrings.t("Слишком большое число: ${error.message}", "Number too large: ${error.message}"), range)
                        } else {
                            throw NumericOverflow(EngineStrings.t("Слишком большое число", "Number is too large"), range)
                        }
                    }
                    is NumericValue.Approximate -> approximate(base.value.pow(integer.toInt()), range)
                }
            }
            val a = asDouble(base, range)
            val b = asDouble(exponent, range)
            if (a < 0.0 && b % 1.0 != 0.0) throw DomainError(EngineStrings.t("Дробная степень отрицательного числа не определена в вещественном режиме", "Fractional power of a negative number is undefined in real mode"), range)
            return approximate(a.pow(b), range)
        }

        private fun factorial(value: NumericValue, range: SourceRange): NumericValue {
            budget.check()
            val exactInt = when (value) {
                is NumericValue.Exact -> if (value.value.isInteger()) value.value.numerator else null
                is NumericValue.Approximate -> if (value.value.isFinite() && value.value % 1.0 == 0.0 && abs(value.value) <= Rational.MAX_POWER) value.value.toLong().toBigInteger() else null
            }
            if (exactInt == null) {
                // Fractional factorial via Gamma function: x! = Γ(x + 1)
                val x = asDouble(value, range)
                if (SpecialMathFunctions.isNonPositiveInteger(x + 1.0)) {
                    throw DomainError(EngineStrings.t("Факториал не определён для целых отрицательных чисел", "Factorial is not defined for negative integers"), range)
                }
                return approximate(SpecialMathFunctions.gamma(x + 1.0, range), range)
            }
            if (exactInt.signum() < 0) throw DomainError(EngineStrings.t("Факториал не определён для целых отрицательных чисел", "Factorial is not defined for negative integers"), range)
            if (exactInt.bitLength() > 16) throw ExpressionTooComplex(EngineStrings.t("Слишком большое число: аргумент факториала слишком велик", "Number too large: factorial argument is too large"), range)
            val n = exactInt.toInt()
            if (n > 1200) throw NumericOverflow(EngineStrings.t("Слишком большое число: $n! превышает 10 000 бит", "Number too large: $n! exceeds 10,000 bits"), range)
            var result = Rational.ONE
            var i = 2
            while (i <= n) {
                budget.check()
                result = try {
                    result * Rational.of(i.toLong())
                } catch (_: MathEngineError) {
                    throw NumericOverflow(EngineStrings.t("Слишком большое число: факториал превышает ограничение точности", "Number too large: factorial exceeds precision limit"), range)
                }
                i++
            }
            return NumericValue.Exact(result)
        }

        private enum class RoundMode { FLOOR, CEIL, HALF_EVEN }

        private fun integralRound(value: NumericValue, range: SourceRange, mode: RoundMode): NumericValue = when (value) {
            is NumericValue.Exact -> NumericValue.Exact(when (mode) {
                RoundMode.FLOOR -> value.value.floor()
                RoundMode.CEIL -> value.value.ceil()
                RoundMode.HALF_EVEN -> value.value.roundHalfEven()
            })
            is NumericValue.Approximate -> {
                val result = when (mode) {
                    RoundMode.FLOOR -> floor(value.value)
                    RoundMode.CEIL -> ceil(value.value)
                    RoundMode.HALF_EVEN -> kotlin.math.round(value.value)
                }
                approximate(result, range)
            }
        }

        private fun addLike(left: NumericValue, right: NumericValue, range: SourceRange, operator: (Rational, Rational) -> Rational, approximateOperation: (Double, Double) -> Double): NumericValue {
            if (left is NumericValue.Exact && right is NumericValue.Exact) return NumericValue.Exact(operator(left.value, right.value))
            return approximate(approximateOperation(asDouble(left, range), asDouble(right, range)), range)
        }

        private fun multiply(left: NumericValue, right: NumericValue, range: SourceRange): NumericValue =
            addLike(left, right, range, Rational::times, Double::times)

        private fun divide(left: NumericValue, right: NumericValue, range: SourceRange): NumericValue {
            if (isZero(right)) throw DivisionByZero(range)
            return addLike(left, right, range, Rational::div, Double::div)
        }

        private fun compare(left: NumericValue, right: NumericValue, range: SourceRange): Int =
            if (left is NumericValue.Exact && right is NumericValue.Exact) left.value.compareTo(right.value)
            else asDouble(left, range).compareTo(asDouble(right, range))

        private fun asDouble(value: NumericValue, range: SourceRange): Double = when (value) {
            is NumericValue.Exact -> try { value.value.toDoubleChecked() } catch (error: NumericOverflow) { throw NumericOverflow(error.message ?: EngineStrings.t("Переполнение", "Numeric overflow"), range) }
            is NumericValue.Approximate -> value.value
        }

        private fun approximate(value: Double, range: SourceRange): NumericValue {
            if (!value.isFinite()) throw NumericOverflow(EngineStrings.t("Результат не является конечным числом", "Result is not a finite number"), range)
            return NumericValue.Approximate(value)
        }

        private fun isZero(value: NumericValue): Boolean = when (value) {
            is NumericValue.Exact -> value.value.numerator.signum() == 0
            is NumericValue.Approximate -> value.value == 0.0
        }

        private fun hasDirectPercent(node: ExpressionNode): Boolean = when (node) {
            is GroupExpression -> hasDirectPercent(node.expression)
            is UnaryExpression -> hasDirectPercent(node.operand)
            is PostfixExpression -> node.operator == PostfixOperator.PERCENT
            else -> false
        }
    }
}

/** Local numeric adapter. Symbolic capabilities deliberately remain unavailable. */
object LocalMathEngine : MathEngine {
    @Volatile
    private var warmed = false

    val isWarmedUp: Boolean
        get() = warmed

    /**
     * Pre-warms parser/exact-trig/symbolic engine classes on first background call so cold ART
     * classloading never consumes the interactive 500ms calculation timeout budget.
     */
    @Synchronized
    fun ensureWarmedUp() {
        if (warmed) return
        runCatching {
            val plan = ExpressionValidator.validatePlan("2*15+sin(60)", ValidationMode.NUMERIC)
            plan.expressionTree?.let {
                evaluateTreeImmediate(it, NumericRequest("2*15+sin(60)", AngleMode.DEG, 8))
            }
            SymbolicAlgebra.simplify("x+1")
        }
        warmed = true
    }

    fun evaluateImmediate(request: NumericRequest): MathResult = NumericExpressionEngine.evaluate(request)
    fun evaluateTreeImmediate(tree: ExpressionNode, request: NumericRequest): MathResult =
        NumericExpressionEngine.evaluateTree(tree, request)
    fun evaluateComplexExpression(
        expression: String,
        angleMode: AngleMode = AngleMode.DEG,
        precision: Int = 8,
        userVariables: Map<String, UserVariable> = emptyMap(),
        lastAnswer: String? = null
    ): MathResult? = runCatching {
        val cleaned = if (lastAnswer != null && expression.contains("ans", ignoreCase = true)) {
            val scalar = lastAnswer.removePrefix("≈").trim()
            expression.replace(Regex("(?<![a-zA-Z])ans(?![a-zA-Z0-9])", RegexOption.IGNORE_CASE), "($scalar)")
        } else expression
        val parsed = ExpressionParser(cleaned, userVariables.keys).parse()
        val expanded = if (userVariables.isEmpty()) parsed else UserVariableManager.expandTree(parsed, userVariables)
        ComplexExpressionEngine.evaluate(expanded, angleMode, precision)
    }.getOrNull()?.takeIf { it is MathResult.ComplexResult || it is MathResult.ExactScalar || it is MathResult.ApproximateScalar }
    fun simplifyTreeImmediate(tree: ExpressionNode): MathResult = try {
        val budget = CalculationBudgetScope.current()
        budget.check()
        val unwrapped = if (tree is GroupExpression) tree.expression else tree
        if (unwrapped is FunctionCall && unwrapped.name in setOf("diff", "pdiff", "grad", "diffn", "int", "defint", "limit", "sum", "prod")) {
            CalculusEngine.evaluateCalculusCall(unwrapped, AngleMode.RAD, budget)
        } else {
            val result = SymbolicAlgebra.simplifyAst(tree)
            val srcText = NumericStepGenerator.renderAst(tree)
            val steps = if (srcText != result.text) {
                listOf(
                    SolutionStep(
                        title = EngineStrings.t("Раскрытие скобок и приведение подобных", "Expand parentheses and combine like terms"),
                        formula = srcText,
                        explanation = EngineStrings.t("Группируем одночлены одинаковых степеней и упрощаем коэффициенты", "Group terms of the same degree and simplify coefficients")
                    ),
                    SolutionStep(
                        title = EngineStrings.t("Упрощённый многочлен", "Simplified polynomial"),
                        formula = result.text,
                        explanation = EngineStrings.t("Записываем слагаемые в стандартном порядке убывания степеней", "Write terms in standard descending degree order")
                    )
                )
            } else emptyList()
            MathResult.Expression(result.text, result.text, steps = steps)
        }
    } catch (error: MathEngineError) {
        MathResult.Failure(error.message ?: EngineStrings.t("Не удалось упростить выражение", "Could not simplify expression"), error.sourceRange?.start, error.sourceRange)
    } catch (cancelled: CalculationCancelledException) {
        MathResult.Failure(cancelled.message ?: EngineStrings.t("Слишком сложное выражение", "Expression is too complex"), null, null)
    }
    fun solveParsedImmediate(source: String, left: Polynomial, right: Polynomial, variable: String? = null): MathResult = try {
        CalculationBudgetScope.current().check()
        equationToMathResult(EquationSolver.solvePolynomials(source, left, right, variable))
    } catch (error: MathEngineError) {
        MathResult.Failure(error.message ?: EngineStrings.t("Не удалось решить уравнение", "Could not solve equation"), error.sourceRange?.start, error.sourceRange)
    } catch (cancelled: CalculationCancelledException) {
        MathResult.Failure(cancelled.message ?: EngineStrings.t("Слишком сложное выражение", "Expression is too complex"), null, null)
    }
    fun solveEquationImmediate(source: String, variable: String? = null, angleMode: AngleMode = AngleMode.RAD): MathResult = try {
        CalculationBudgetScope.current().check()
        equationToMathResult(EquationSolver.solve(source, variable, angleMode))
    } catch (error: MathEngineError) {
        MathResult.Failure(error.message ?: EngineStrings.t("Не удалось решить уравнение", "Could not solve equation"), error.sourceRange?.start, error.sourceRange)
    } catch (cancelled: CalculationCancelledException) {
        MathResult.Failure(cancelled.message ?: EngineStrings.t("Слишком сложное выражение", "Expression is too complex"), null, null)
    }
    fun solveInequalityImmediate(source: String, variable: String? = null): MathResult = try {
        CalculationBudgetScope.current().check()
        val solved = InequalitySolver.solve(source, variable)
        MathResult.Inequality(
            summary = solved.intervalNotation,
            inequalityForm = solved.inequalityNotation,
            variable = solved.variable,
            normalizedExpression = solved.normalizedExpression,
            domainRestrictions = solved.domainRestrictions,
            steps = solved.steps
        )
    } catch (error: MathEngineError) {
        MathResult.Failure(error.message ?: EngineStrings.t("Не удалось решить неравенство", "Could not solve inequality"), error.sourceRange?.start, error.sourceRange)
    } catch (cancelled: CalculationCancelledException) {
        MathResult.Failure(cancelled.message ?: EngineStrings.t("Слишком сложное выражение", "Expression is too complex"), null, null)
    }
    fun solveSystemImmediate(source: String): MathResult = try {
        CalculationBudgetScope.current().check()
        val solved = LinearSystemSolver.solve(source)
        val map = when (val set = solved.solutions) {
            is SystemSolutionSet.Unique -> set.values.mapValues { (_, r) -> r.toString() }
            else -> emptyMap()
        }
        MathResult.LinearSystem(
            summary = solved.summary,
            values = map,
            parametricHint = solved.parametricHint,
            equationCount = solved.equationCount,
            steps = solved.steps
        )
    } catch (error: MathEngineError) {
        MathResult.Failure(error.message ?: EngineStrings.t("Не удалось решить систему", "Could not solve system"), error.sourceRange?.start, error.sourceRange)
    } catch (cancelled: CalculationCancelledException) {
        MathResult.Failure(cancelled.message ?: EngineStrings.t("Слишком сложное выражение", "Expression is too complex"), null, null)
    }
    override suspend fun evaluate(request: NumericRequest): MathResult = evaluateImmediate(request)
    override suspend fun simplify(request: SymbolicRequest): MathResult = try {
        val result = SymbolicAlgebra.simplify(request.expression)
        MathResult.Expression(result.text, result.text)
    } catch (error: MathEngineError) {
        MathResult.Failure(error.message ?: EngineStrings.t("Не удалось упростить выражение", "Could not simplify expression"), error.sourceRange?.start, error.sourceRange)
    }
    override suspend fun solve(request: SolveRequest): MathResult {
        if (request.equations.size != 1) return MathResult.Unsupported(EngineStrings.t("Пока поддерживается одно уравнение за раз", "Only one equation at a time is supported so far"))
        return try {
            equationToMathResult(EquationSolver.solve(request.equations.single(), request.variable))
        } catch (error: MathEngineError) {
            MathResult.Failure(error.message ?: EngineStrings.t("Не удалось решить уравнение", "Could not solve equation"), error.sourceRange?.start, error.sourceRange)
        }
    }
    private fun equationToMathResult(result: EquationSolveResult): MathResult.Equation {
        val status: EquationStatus
        val roots: List<EquationAnswer>
        val discriminant: String?
        when (val solutions = result.solutions) {
            is EquationSolutionSet.Roots -> {
                status = EquationStatus.ROOTS
                roots = solutions.roots.map { root -> when (root) {
                    is EquationRoot.Exact -> EquationAnswer(root.value.toString(), runCatching { root.value.toDoubleChecked() }.getOrNull(), null, root.multiplicity)
                    is EquationRoot.Approximate -> EquationAnswer(null, root.value, root.exactForm, root.multiplicity)
                } }
                discriminant = solutions.discriminant?.toString()
            }
            is EquationSolutionSet.InfiniteSolutions -> { status = EquationStatus.INFINITE_SOLUTIONS; roots = emptyList(); discriminant = null }
            EquationSolutionSet.NoSolutions -> { status = EquationStatus.NO_SOLUTIONS; roots = emptyList(); discriminant = null }
            is EquationSolutionSet.NoRealSolutions -> {
                status = EquationStatus.NO_REAL_SOLUTIONS
                roots = solutions.complexRoots.map { form -> EquationAnswer(null, null, form, 1) }
                discriminant = solutions.discriminant.toString()
            }
        }
        return MathResult.Equation(
            summary = result.summary,
            variable = result.variable,
            normalizedEquation = result.normalizedPolynomial?.let { "${it} = 0" },
            discriminant = discriminant,
            roots = roots,
            factorizedForm = result.factorizedForm,
            status = status,
            domainRestrictions = result.domainRestrictions,
            availableVariables = result.availableVariables,
            alternateVariableSolutions = result.alternateVariableSolutions,
            steps = result.steps
        )
    }
    override suspend fun differentiate(request: CalculusRequest): MathResult =
        CalculusEngine.evaluateCalculusCall(
            FunctionCall("diff", listOf(NumericExpressionEngine.parse(request.expression), Constant(request.variable, SourceRange(0, 0))), SourceRange(0, 0))
        )
    override suspend fun integrate(request: CalculusRequest): MathResult =
        CalculusEngine.evaluateCalculusCall(
            FunctionCall("int", listOf(NumericExpressionEngine.parse(request.expression), Constant(request.variable, SourceRange(0, 0))), SourceRange(0, 0))
        )
    override suspend fun calculateLimit(request: LimitRequest): MathResult =
        CalculusEngine.evaluateCalculusCall(
            FunctionCall(
                "limit",
                listOf(
                    NumericExpressionEngine.parse(request.expression),
                    Constant(request.variable, SourceRange(0, 0)),
                    NumericExpressionEngine.parse(request.approaches)
                ),
                SourceRange(0, 0)
            )
        )
}
