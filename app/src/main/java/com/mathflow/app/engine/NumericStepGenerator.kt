package com.mathflow.app.engine

import java.math.BigInteger
import kotlin.math.abs

/**
 * Пошаговый педагогический генератор решений в стиле Photomath для арифметики,
 * обыкновенных дробей, корней, степеней, логарифмов и тригонометрии.
 */
object NumericStepGenerator {

    private data class DirectFraction(val num: BigInteger, val den: BigInteger)

    fun generateSteps(
        tree: ExpressionNode,
        angleMode: AngleMode,
        ansValue: NumericValue?,
        precision: Int,
        finalDisplay: String,
        budget: CalculationBudget = CalculationBudgetScope.current()
    ): List<SolutionStep> = runCatching {
        val root = unwrap(tree)
        // Одиночное число или константа не требуют пошагового разбора
        if (root is NumberLiteral || root is Constant) return emptyList()

        // 1. Педагогический разбор сложения/вычитания/умножения/деления двух обыкновенных дробей
        tryBuildBinaryFractionSteps(root, precision)?.let { if (it.size >= 2) return it }

        // 2. Пошаговая редукция AST по приоритету операций (скобки -> функции/корни/степени -> * / -> + -)
        val steps = ArrayList<SolutionStep>(8)
        var current: ExpressionNode = tree
        var guard = 0

        while (guard < 7 && !isAtomicLeaf(unwrap(current))) {
            guard++
            val reduction = reduceOneStep(current, angleMode, ansValue, precision, budget) ?: break
            current = reduction.replacedTree
            val rendered = renderAst(current)
            if (steps.lastOrNull()?.formula != rendered) {
                steps += SolutionStep(
                    title = reduction.title,
                    formula = rendered,
                    explanation = reduction.explanation
                )
            }
        }

        val cleanFinal = finalDisplay.trim()
        if (cleanFinal.isNotEmpty()) {
            val lastFormula = steps.lastOrNull()?.formula
            if (lastFormula != null && lastFormula != cleanFinal) {
                steps += SolutionStep(
                    title = EngineStrings.t("Итоговое вычисление", "Final evaluation"),
                    formula = cleanFinal,
                    explanation = EngineStrings.t("Приводим выражение к окончательному ответу", "Evaluate to the final answer")
                )
            } else if (steps.size == 1 && renderAst(tree) != cleanFinal) {
                steps.add(
                    0,
                    SolutionStep(
                        title = EngineStrings.t("Исходное действие", "Initial operation"),
                        formula = renderAst(tree),
                        explanation = steps.first().explanation
                    )
                )
            }
        }

        if (steps.size >= 2) steps else emptyList()
    }.getOrDefault(emptyList())

    /**
     * Специальный школьный разбор действий с дробями: НОК знаменателей, дополнительные множители,
     * сложение/вычитание числителей, сокращение на НОД и выделение целой части.
     */
    private fun tryBuildBinaryFractionSteps(node: ExpressionNode, precision: Int): List<SolutionStep>? {
        if (node !is BinaryExpression) return null
        val leftFrac = extractDirectFraction(node.left) ?: return null
        val rightFrac = extractDirectFraction(node.right) ?: return null
        // Хотя бы один из операндов должен быть настоящей дробью со знаменателем > 1
        if (leftFrac.den == BigInteger.ONE && rightFrac.den == BigInteger.ONE) return null
        if (leftFrac.den.signum() <= 0 || rightFrac.den.signum() <= 0) return null
        if (leftFrac.den.bitLength() > 28 || rightFrac.den.bitLength() > 28) return null

        val p1 = leftFrac.num
        val q1 = leftFrac.den
        val p2 = rightFrac.num
        val q2 = rightFrac.den
        val steps = ArrayList<SolutionStep>(5)

        when (node.operator) {
            BinaryOperator.ADD, BinaryOperator.SUBTRACT -> {
                val isAdd = node.operator == BinaryOperator.ADD
                val opSym = if (isAdd) "+" else "-"

                if (q1 == q2) {
                    val rawNum = if (isAdd) p1.add(p2) else p1.subtract(p2)
                    steps += SolutionStep(
                        title = EngineStrings.t("Общий знаменатель", "Common denominator"),
                        formula = "($p1 $opSym $p2)/$q1",
                        explanation = EngineStrings.t(
                            "Знаменатели дробей уже равны ($q1), поэтому записываем числители над общим знаменателем",
                            "The denominators are already equal ($q1), so place the numerators over the common denominator"
                        )
                    )
                    steps += SolutionStep(
                        title = if (isAdd) {
                            EngineStrings.t("Складываем числители", "Add numerators")
                        } else {
                            EngineStrings.t("Вычитаем числители", "Subtract numerators")
                        },
                        formula = "$rawNum/$q1",
                        explanation = "$p1 $opSym $p2 = $rawNum"
                    )
                    appendReductionAndMixedSteps(steps, rawNum, q1, precision)
                } else {
                    val gcdDen = q1.gcd(q2)
                    val lcm = q1.divide(gcdDen).multiply(q2)
                    val m1 = lcm.divide(q1)
                    val m2 = lcm.divide(q2)
                    val n1 = p1.multiply(m1)
                    val n2 = p2.multiply(m2)
                    val rawNum = if (isAdd) n1.add(n2) else n1.subtract(n2)

                    steps += SolutionStep(
                        title = EngineStrings.t("Приведение к общему знаменателю", "Find a common denominator"),
                        formula = "($p1 * $m1)/($q1 * $m1) $opSym ($p2 * $m2)/($q2 * $m2)",
                        explanation = EngineStrings.t(
                            "Наименьший общий знаменатель НОК($q1; $q2) = $lcm. Дополнительные множители: ×$m1 и ×$m2",
                            "Least common denominator LCM($q1; $q2) = $lcm. Scale factors: ×$m1 and ×$m2"
                        )
                    )
                    steps += SolutionStep(
                        title = EngineStrings.t("Новые числители", "Scaled numerators"),
                        formula = "$n1/$lcm $opSym $n2/$lcm",
                        explanation = "$p1 · $m1 = $n1,  $p2 · $m2 = $n2"
                    )
                    steps += SolutionStep(
                        title = if (isAdd) {
                            EngineStrings.t("Складываем дроби", "Add fractions")
                        } else {
                            EngineStrings.t("Вычитаем дроби", "Subtract fractions")
                        },
                        formula = "($n1 $opSym $n2)/$lcm = $rawNum/$lcm",
                        explanation = EngineStrings.t(
                            "Выполняем действие в числителе: $n1 $opSym $n2 = $rawNum",
                            "Compute the numerator: $n1 $opSym $n2 = $rawNum"
                        )
                    )
                    appendReductionAndMixedSteps(steps, rawNum, lcm, precision)
                }
                return steps
            }

            BinaryOperator.MULTIPLY -> {
                val rawNum = p1.multiply(p2)
                val rawDen = q1.multiply(q2)
                steps += SolutionStep(
                    title = EngineStrings.t("Умножение дробей", "Multiply fractions"),
                    formula = "($p1 * $p2)/($q1 * $q2) = $rawNum/$rawDen",
                    explanation = EngineStrings.t(
                        "Перемножаем отдельно числители ($p1 · $p2) и знаменатели ($q1 · $q2)",
                        "Multiply numerators ($p1 · $p2) and denominators ($q1 · $q2)"
                    )
                )
                appendReductionAndMixedSteps(steps, rawNum, rawDen, precision)
                return steps
            }

            BinaryOperator.DIVIDE -> {
                if (p2 == BigInteger.ZERO) return null
                val flipNum = if (p2.signum() < 0) q2.negate() else q2
                val flipDen = p2.abs()
                val rawNum = p1.multiply(flipNum)
                val rawDen = q1.multiply(flipDen)
                steps += SolutionStep(
                    title = EngineStrings.t("Замена деления умножением", "Rewrite division as multiplication"),
                    formula = "($p1/$q1) * ($flipNum/$flipDen)",
                    explanation = EngineStrings.t(
                        "Чтобы разделить на дробь $p2/$q2, умножаем первую дробь на обратную (перевёрнутую) дробь $flipNum/$flipDen",
                        "To divide by $p2/$q2, multiply the first fraction by the reciprocal $flipNum/$flipDen"
                    )
                )
                steps += SolutionStep(
                    title = EngineStrings.t("Перемножаем числители и знаменатели", "Multiply numerators and denominators"),
                    formula = "$rawNum/$rawDen",
                    explanation = "$p1 · $flipNum = $rawNum,  $q1 · $flipDen = $rawDen"
                )
                appendReductionAndMixedSteps(steps, rawNum, rawDen, precision)
                return steps
            }

            else -> return null
        }
    }

    private fun appendReductionAndMixedSteps(
        steps: MutableList<SolutionStep>,
        rawNum: BigInteger,
        rawDen: BigInteger,
        precision: Int
    ) {
        if (rawNum == BigInteger.ZERO) {
            steps += SolutionStep(
                title = EngineStrings.t("Нулевой числитель", "Zero numerator"),
                formula = "0",
                explanation = EngineStrings.t("Ноль, делённый на любое ненулевое число, равен 0", "Zero divided by any non-zero number equals 0")
            )
            return
        }
        val g = rawNum.abs().gcd(rawDen)
        val redNum = rawNum.divide(g)
        val redDen = rawDen.divide(g)
        if (g > BigInteger.ONE) {
            val reducedText = if (redDen == BigInteger.ONE) redNum.toString() else "$redNum/$redDen"
            steps += SolutionStep(
                title = EngineStrings.t("Сокращаем дробь на НОД = $g", "Reduce fraction by GCD = $g"),
                formula = reducedText,
                explanation = EngineStrings.t(
                    "Делим числитель и знаменатель на НОД(${rawNum.abs()}; $rawDen) = $g",
                    "Divide numerator and denominator by GCD(${rawNum.abs()}; $rawDen) = $g"
                )
            )
        }
        if (redDen > BigInteger.ONE) {
            val rat = Rational.of(redNum, redDen)
            val approx = runCatching { NumericExpressionEngine.formatApproximation(rat.toDoubleChecked(), precision.coerceAtMost(6)) }.getOrNull()
            if (redNum.abs() > redDen) {
                val whole = redNum.divide(redDen)
                val rem = redNum.abs().mod(redDen)
                val approxPart = if (approx != null) " ≈ $approx" else ""
                steps += SolutionStep(
                    title = EngineStrings.t("Выделение целой части", "Convert to mixed number"),
                    formula = "$whole + $rem/$redDen$approxPart",
                    explanation = EngineStrings.t(
                        "Неправильная дробь: $redNum = $whole · $redDen + $rem",
                        "Improper fraction: $redNum = $whole · $redDen + $rem"
                    )
                )
            } else if (approx != null) {
                steps += SolutionStep(
                    title = EngineStrings.t("Десятичная форма", "Decimal form"),
                    formula = "≈ $approx",
                    explanation = EngineStrings.t(
                        "Делим $redNum на $redDen для перевода в десятичную дробь",
                        "Divide $redNum by $redDen to convert to a decimal"
                    )
                )
            }
        }
    }

    private fun extractDirectFraction(node: ExpressionNode): DirectFraction? {
        val u = unwrap(node)
        return when (u) {
            is NumberLiteral -> DirectFraction(u.value.numerator, u.value.denominator)
            is UnaryExpression -> {
                if (u.operator == UnaryOperator.MINUS) {
                    val inner = extractDirectFraction(u.operand) ?: return null
                    DirectFraction(inner.num.negate(), inner.den)
                } else null
            }
            is BinaryExpression -> {
                if (u.operator == BinaryOperator.DIVIDE) {
                    val top = extractSignedInt(u.left) ?: return null
                    val bot = extractSignedInt(u.right) ?: return null
                    if (bot == BigInteger.ZERO) return null
                    if (bot.signum() < 0) DirectFraction(top.negate(), bot.abs())
                    else DirectFraction(top, bot)
                } else null
            }
            else -> null
        }
    }

    private fun extractSignedInt(node: ExpressionNode): BigInteger? {
        val u = unwrap(node)
        return when (u) {
            is NumberLiteral -> if (u.value.isInteger()) u.value.numerator else null
            is UnaryExpression -> if (u.operator == UnaryOperator.MINUS) extractSignedInt(u.operand)?.negate() else null
            else -> null
        }
    }

    private data class StepReduction(
        val replacedTree: ExpressionNode,
        val title: String,
        val explanation: String
    )

    private fun reduceOneStep(
        node: ExpressionNode,
        angleMode: AngleMode,
        ansValue: NumericValue?,
        precision: Int,
        budget: CalculationBudget
    ): StepReduction? {
        return when (node) {
            is GroupExpression -> {
                val inner = node.expression
                if (isAtomicLeaf(inner)) {
                    StepReduction(
                        inner,
                        EngineStrings.t("Раскрытие скобок", "Remove parentheses"),
                        EngineStrings.t("Убираем скобки вокруг вычисленного числа", "Remove parentheses around the evaluated value")
                    )
                } else {
                    val sub = reduceOneStep(inner, angleMode, ansValue, precision, budget) ?: return null
                    val nextNode = if (isAtomicLeaf(sub.replacedTree)) {
                        sub.replacedTree
                    } else {
                        GroupExpression(sub.replacedTree, node.sourceRange)
                    }
                    StepReduction(nextNode, sub.title, sub.explanation)
                }
            }

            is UnaryExpression -> {
                if (node.operator == UnaryOperator.MINUS && node.operand is NumberLiteral) return null
                if (!isAtomicLeaf(node.operand)) {
                    val sub = reduceOneStep(node.operand, angleMode, ansValue, precision, budget) ?: return null
                    StepReduction(node.copy(operand = sub.replacedTree), sub.title, sub.explanation)
                } else {
                    val leaf = evalToLeaf(node, angleMode, ansValue, precision, budget) ?: return null
                    val (title, expl) = when (node.operator) {
                        UnaryOperator.SQUARE_ROOT -> EngineStrings.t("Извлечение квадратного корня", "Square root") to "√(${renderAst(node.operand)}) = ${renderAst(leaf)}"
                        UnaryOperator.MINUS -> EngineStrings.t("Смена знака", "Negate") to "−(${renderAst(node.operand)}) = ${renderAst(leaf)}"
                        UnaryOperator.PLUS -> EngineStrings.t("Упрощение знака", "Simplify sign") to renderAst(leaf)
                    }
                    StepReduction(leaf, title, expl)
                }
            }

            is PostfixExpression -> {
                if (!isAtomicLeaf(node.operand)) {
                    val sub = reduceOneStep(node.operand, angleMode, ansValue, precision, budget) ?: return null
                    StepReduction(node.copy(operand = sub.replacedTree), sub.title, sub.explanation)
                } else {
                    val leaf = evalToLeaf(node, angleMode, ansValue, precision, budget) ?: return null
                    val (title, expl) = when (node.operator) {
                        PostfixOperator.FACTORIAL -> EngineStrings.t("Вычисление факториала", "Factorial") to "${renderAst(node.operand)}! = ${renderAst(leaf)}"
                        PostfixOperator.PERCENT -> EngineStrings.t("Перевод процентов в долю", "Convert percent to ratio") to "${renderAst(node.operand)}% = ${renderAst(node.operand)} / 100 = ${renderAst(leaf)}"
                        PostfixOperator.DEGREE -> if (angleMode == AngleMode.RAD) {
                            EngineStrings.t("Перевод градусов в радианы", "Convert degrees to radians") to "${renderAst(node.operand)}° = ${renderAst(leaf)}"
                        } else {
                            EngineStrings.t("Угол в градусах", "Angle in degrees") to "${renderAst(node.operand)}° = ${renderAst(leaf)}°"
                        }
                    }
                    StepReduction(leaf, title, expl)
                }
            }

            is FunctionCall -> {
                for (idx in node.arguments.indices) {
                    val arg = node.arguments[idx]
                    if (!isAtomicLeaf(arg)) {
                        val sub = reduceOneStep(arg, angleMode, ansValue, precision, budget) ?: return null
                        val nextArgs = node.arguments.toMutableList().also { it[idx] = sub.replacedTree }
                        return StepReduction(node.copy(arguments = nextArgs), sub.title, sub.explanation)
                    }
                }
                val leaf = evalToLeaf(node, angleMode, ansValue, precision, budget) ?: return null
                val (title, expl) = describeFunctionStep(node, leaf, angleMode)
                StepReduction(leaf, title, expl)
            }

            is BinaryExpression -> {
                if (!isAtomicLeaf(node.left)) {
                    val sub = reduceOneStep(node.left, angleMode, ansValue, precision, budget) ?: return null
                    return StepReduction(node.copy(left = sub.replacedTree), sub.title, sub.explanation)
                }
                if (!isAtomicLeaf(node.right)) {
                    val sub = reduceOneStep(node.right, angleMode, ansValue, precision, budget) ?: return null
                    return StepReduction(node.copy(right = sub.replacedTree), sub.title, sub.explanation)
                }
                val leaf = evalToLeaf(node, angleMode, ansValue, precision, budget) ?: return null
                val lStr = renderAst(node.left)
                val rStr = renderAst(node.right)
                val resStr = renderAst(leaf)
                val (title, expl) = when (node.operator) {
                    BinaryOperator.POWER -> EngineStrings.t("Возведение в степень", "Exponentiation") to "$lStr^$rStr = $resStr"
                    BinaryOperator.MULTIPLY -> EngineStrings.t("Умножение", "Multiplication") to "$lStr · $rStr = $resStr"
                    BinaryOperator.DIVIDE -> EngineStrings.t("Деление", "Division") to "$lStr ÷ $rStr = $resStr"
                    BinaryOperator.ADD -> EngineStrings.t("Сложение", "Addition") to "$lStr + $rStr = $resStr"
                    BinaryOperator.SUBTRACT -> EngineStrings.t("Вычитание", "Subtraction") to "$lStr − $rStr = $resStr"
                }
                StepReduction(leaf, title, expl)
            }

            else -> null
        }
    }

    private fun describeFunctionStep(call: FunctionCall, resultLeaf: ExpressionNode, angleMode: AngleMode): Pair<String, String> {
        val name = call.name.lowercase()
        val resStr = renderAst(resultLeaf)
        val argsRendered = call.arguments.map(::renderAst)
        val degMark = if (angleMode == AngleMode.DEG) "°" else EngineStrings.t(" рад", " rad")
        return when (name) {
            "log" -> if (argsRendered.size == 2) {
                EngineStrings.t("Вычисление логарифма", "Logarithm") to "log_${argsRendered[0]}(${argsRendered[1]}) = ln(${argsRendered[1]}) / ln(${argsRendered[0]}) = $resStr"
            } else {
                EngineStrings.t("Десятичный логарифм", "Common logarithm") to EngineStrings.t(
                    "lg(${argsRendered.firstOrNull().orEmpty()}) = $resStr",
                    "log₁₀(${argsRendered.firstOrNull().orEmpty()}) = $resStr"
                )
            }
            "ln" -> EngineStrings.t("Натуральный логарифм", "Natural logarithm") to "ln(${argsRendered.firstOrNull().orEmpty()}) = $resStr"
            "sin", "cos", "tan", "cot" ->
                EngineStrings.t("Тригонометрическая функция", "Trigonometric function") to "$name(${argsRendered.firstOrNull().orEmpty()}$degMark) = $resStr"
            "asin", "acos", "atan", "acot" ->
                EngineStrings.t("Обратная тригонометрическая функция", "Inverse trigonometric function") to "$name(${argsRendered.firstOrNull().orEmpty()}) = $resStr"
            "sqrt" -> EngineStrings.t("Квадратный корень", "Square root") to "√(${argsRendered.firstOrNull().orEmpty()}) = $resStr"
            "cbrt" -> EngineStrings.t("Кубический корень", "Cube root") to "∛(${argsRendered.firstOrNull().orEmpty()}) = $resStr"
            "abs" -> EngineStrings.t("Модуль числа", "Absolute value") to "|${argsRendered.firstOrNull().orEmpty()}| = $resStr"
            else -> EngineStrings.t("Вычисление функции $name", "Evaluate function $name") to "$name(${argsRendered.joinToString("; ")}) = $resStr"
        }
    }

    private fun evalToLeaf(
        node: ExpressionNode,
        angleMode: AngleMode,
        ansValue: NumericValue?,
        precision: Int,
        budget: CalculationBudget
    ): ExpressionNode? {
        val range = node.sourceRange
        val exactTrig = ExactTrigMath.tryEvaluateTree(node, angleMode, null, budget)
        if (exactTrig != null) {
            val parsedExact = runCatching { ExpressionParser(exactTrig.display).parse() }.getOrNull()
            if (parsedExact != null && isAtomicLeaf(parsedExact)) return parsedExact
        }
        val v = NumericExpressionEngine.evaluateTreeValue(node, angleMode, ansValue, budget)
        return when (v) {
            is NumericValue.Exact -> rationalToNode(v.value, range)
            is NumericValue.Approximate -> {
                val formatted = NumericExpressionEngine.formatApproximation(v.value, precision.coerceAtMost(6))
                val clean = formatted.replace('−', '-')
                val negative = clean.startsWith("-")
                val unsigned = clean.removePrefix("-")
                val rat = runCatching { Rational.fromDecimalLiteral(unsigned) }.getOrNull() ?: return null
                val lit = NumberLiteral(rat, unsigned, range)
                if (negative) UnaryExpression(UnaryOperator.MINUS, lit, range) else lit
            }
        }
    }

    private fun rationalToNode(rat: Rational, range: SourceRange): ExpressionNode {
        if (rat.isInteger()) {
            val neg = rat.numerator.signum() < 0
            val absNum = rat.numerator.abs()
            val lit = NumberLiteral(Rational.of(absNum), absNum.toString(), range)
            return if (neg) UnaryExpression(UnaryOperator.MINUS, lit, range) else lit
        }
        // Оставляем дробь как атомарный NumberLiteral, чтобы она не редуцировалась бесконечно
        val neg = rat.numerator.signum() < 0
        val absRat = rat.abs()
        val lit = NumberLiteral(absRat, absRat.toString(), range)
        return if (neg) UnaryExpression(UnaryOperator.MINUS, lit, range) else lit
    }

    private fun isAtomicLeaf(node: ExpressionNode): Boolean = when (node) {
        is NumberLiteral -> true
        is UnaryExpression -> node.operator == UnaryOperator.MINUS && node.operand is NumberLiteral
        else -> false
    }

    private fun unwrap(node: ExpressionNode): ExpressionNode =
        if (node is GroupExpression) unwrap(node.expression) else node

    internal fun renderAst(node: ExpressionNode): String = when (node) {
        is NumberLiteral -> node.lexeme.ifBlank { node.value.toString() }
        is Constant -> if (node.name.equals("pi", ignoreCase = true)) "π" else node.name
        is GroupExpression -> "(${renderAst(node.expression)})"
        is UnaryExpression -> when (node.operator) {
            UnaryOperator.PLUS -> renderAst(node.operand)
            UnaryOperator.MINUS -> {
                val opStr = renderAst(node.operand)
                if (node.operand is BinaryExpression) "-(${opStr})" else "-$opStr"
            }
            UnaryOperator.SQUARE_ROOT -> "√(${renderAst(node.operand)})"
        }
        is PostfixExpression -> {
            val inner = if (node.operand is BinaryExpression) "(${renderAst(node.operand)})" else renderAst(node.operand)
            inner + when (node.operator) {
                PostfixOperator.FACTORIAL -> "!"
                PostfixOperator.PERCENT -> "%"
                PostfixOperator.DEGREE -> "°"
            }
        }
        is FunctionCall -> "${node.name}(${node.arguments.joinToString("; ", transform = ::renderAst)})"
        is BinaryExpression -> {
            val op = when (node.operator) {
                BinaryOperator.ADD -> " + "
                BinaryOperator.SUBTRACT -> " - "
                BinaryOperator.MULTIPLY -> " * "
                BinaryOperator.DIVIDE -> "/"
                BinaryOperator.POWER -> "^"
            }
            val l = wrapChildIfNeeded(node.left, node.operator, isRight = false)
            val r = wrapChildIfNeeded(node.right, node.operator, isRight = true)
            "$l$op$r"
        }
    }

    private fun wrapChildIfNeeded(child: ExpressionNode, parentOp: BinaryOperator, isRight: Boolean): String {
        val s = renderAst(child)
        if (child is NumberLiteral && !child.value.isInteger() && (parentOp == BinaryOperator.DIVIDE || parentOp == BinaryOperator.POWER)) {
            return "($s)"
        }
        if (child !is BinaryExpression) return s
        val parentRank = precedence(parentOp)
        val childRank = precedence(child.operator)
        val needParens = childRank < parentRank ||
            (isRight && childRank == parentRank && parentOp in setOf(BinaryOperator.SUBTRACT, BinaryOperator.DIVIDE, BinaryOperator.POWER)) ||
            (parentOp == BinaryOperator.DIVIDE && child.operator in setOf(BinaryOperator.MULTIPLY, BinaryOperator.DIVIDE))
        return if (needParens) "($s)" else s
    }

    private fun precedence(op: BinaryOperator): Int = when (op) {
        BinaryOperator.ADD, BinaryOperator.SUBTRACT -> 1
        BinaryOperator.MULTIPLY, BinaryOperator.DIVIDE -> 2
        BinaryOperator.POWER -> 3
    }
}
