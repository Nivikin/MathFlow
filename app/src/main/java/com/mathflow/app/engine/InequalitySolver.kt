package com.mathflow.app.engine

import kotlin.math.abs
import kotlin.math.pow

enum class InequalityOperator(val symbol: String) {
    LT("<"),
    GT(">"),
    LE("≤"),
    GE("≥")
}

sealed interface BoundPoint {
    data object NegInfinity : BoundPoint
    data object PosInfinity : BoundPoint
    data class Finite(val value: Double, val exactRational: Rational?, val display: String) : BoundPoint
}

data class MathInterval(
    val left: BoundPoint,
    val leftClosed: Boolean,
    val right: BoundPoint,
    val rightClosed: Boolean
) {
    fun contains(x: Double, eps: Double = 1e-9): Boolean {
        val leftOk = when (left) {
            BoundPoint.NegInfinity -> true
            BoundPoint.PosInfinity -> false
            is BoundPoint.Finite -> if (leftClosed) x >= left.value - eps else x > left.value + eps
        }
        val rightOk = when (right) {
            BoundPoint.NegInfinity -> false
            BoundPoint.PosInfinity -> true
            is BoundPoint.Finite -> if (rightClosed) x <= right.value + eps else x < right.value - eps
        }
        return leftOk && rightOk
    }

    fun isSinglePoint(): Boolean =
        left is BoundPoint.Finite && right is BoundPoint.Finite &&
            leftClosed && rightClosed && abs(left.value - right.value) < 1e-11

    fun formatInterval(): String {
        if (isSinglePoint()) {
            return "{${(left as BoundPoint.Finite).display}}"
        }
        val lBracket = if (leftClosed) "[" else "("
        val rBracket = if (rightClosed) "]" else ")"
        val lText = when (left) {
            BoundPoint.NegInfinity -> "−∞"
            BoundPoint.PosInfinity -> "+∞"
            is BoundPoint.Finite -> left.display
        }
        val rText = when (right) {
            BoundPoint.NegInfinity -> "−∞"
            BoundPoint.PosInfinity -> "+∞"
            is BoundPoint.Finite -> right.display
        }
        return "$lBracket$lText; $rText$rBracket"
    }

    fun formatAsInequality(variable: String): String {
        if (isSinglePoint()) return "$variable = ${(left as BoundPoint.Finite).display}"
        return when {
            left == BoundPoint.NegInfinity && right == BoundPoint.PosInfinity -> "$variable ∈ ℝ"
            left == BoundPoint.NegInfinity && right is BoundPoint.Finite -> {
                val op = if (rightClosed) "≤" else "<"
                "$variable $op ${right.display}"
            }
            right == BoundPoint.PosInfinity && left is BoundPoint.Finite -> {
                val op = if (leftClosed) "≥" else ">"
                "$variable $op ${left.display}"
            }
            left is BoundPoint.Finite && right is BoundPoint.Finite -> {
                val op1 = if (leftClosed) "≤" else "<"
                val op2 = if (rightClosed) "≤" else "<"
                "${left.display} $op1 $variable $op2 ${right.display}"
            }
            else -> formatInterval()
        }
    }
}

data class InequalitySolveResult(
    val original: String,
    val variable: String,
    val intervals: List<MathInterval>,
    val isEmpty: Boolean,
    val isAllReals: Boolean,
    val normalizedExpression: String?,
    val domainRestrictions: List<String> = emptyList(),
    val steps: List<SolutionStep> = emptyList()
) {
    val intervalNotation: String
        get() = when {
            isEmpty -> "∅"
            isAllReals && intervals.size == 1 -> "$variable ∈ ℝ"
            intervals.isEmpty() -> "∅"
            intervals.size == 1 && intervals.single().isSinglePoint() -> "$variable = ${(intervals.single().left as BoundPoint.Finite).display}"
            else -> "$variable ∈ ${intervals.joinToString(" ∪ ") { it.formatInterval() }}"
        }

    val inequalityNotation: String
        get() = when {
            isEmpty -> EngineStrings.t("Решений нет", "No solutions")
            isAllReals && intervals.size == 1 -> "$variable ∈ (−∞; +∞)"
            intervals.isEmpty() -> EngineStrings.t("Решений нет", "No solutions")
            else -> intervals.joinToString(EngineStrings.t(" или ", " or ")) { it.formatAsInequality(variable) }
        }

    fun contains(x: Double, eps: Double = 1e-9): Boolean = intervals.any { it.contains(x, eps) }
}

data class ParsedInequality(
    val original: String,
    val left: ExpressionNode,
    val operator: InequalityOperator,
    val right: ExpressionNode
)

object InequalityParser {
    fun findTopLevelOperator(source: String): Triple<Int, Int, InequalityOperator>? {
        var depth = 0
        var found: Triple<Int, Int, InequalityOperator>? = null
        var i = 0
        while (i < source.length) {
            val c = source[i]
            when (c) {
                '(' -> depth++
                ')' -> {
                    depth--
                    if (depth < 0) throw SyntaxError(
                        EngineStrings.t("Лишняя закрывающая скобка", "Extra closing parenthesis"),
                        SourceRange(i, i + 1)
                    )
                }
                '<', '>', '≤', '≥' -> if (depth == 0) {
                    if (found != null) throw SyntaxError(
                        EngineStrings.t("Неравенство должно содержать один знак сравнения", "Inequality must contain a single comparison sign"),
                        SourceRange(i, i + 1)
                    )
                    val next = source.getOrNull(i + 1)
                    found = when {
                        c == '<' && next == '=' -> {
                            val res = Triple(i, i + 2, InequalityOperator.LE)
                            i++
                            res
                        }
                        c == '>' && next == '=' -> {
                            val res = Triple(i, i + 2, InequalityOperator.GE)
                            i++
                            res
                        }
                        c == '<' -> Triple(i, i + 1, InequalityOperator.LT)
                        c == '>' -> Triple(i, i + 1, InequalityOperator.GT)
                        c == '≤' -> Triple(i, i + 1, InequalityOperator.LE)
                        else -> Triple(i, i + 1, InequalityOperator.GE)
                    }
                }
            }
            i++
        }
        if (depth != 0) throw SyntaxError(
            EngineStrings.t("Не закрыта скобка", "Unclosed parenthesis"),
            SourceRange(source.length, source.length)
        )
        return found
    }

    fun parse(source: String): ParsedInequality {
        val found = findTopLevelOperator(source)
            ?: throw SyntaxError(
                EngineStrings.t("Неравенство должно содержать знак <, >, ≤ или ≥", "Inequality must contain <, >, ≤, or ≥"),
                SourceRange(source.length, source.length)
            )
        val (start, end, op) = found
        val leftText = source.substring(0, start).trim()
        val rightText = source.substring(end).trim()
        if (leftText.isEmpty() || rightText.isEmpty()) {
            throw SyntaxError(
                EngineStrings.t("Обе части неравенства должны быть заполнены", "Both sides of the inequality must be filled"),
                SourceRange(start, end)
            )
        }
        return ParsedInequality(source, ExpressionParser(leftText).parse(), op, ExpressionParser(rightText).parse())
    }
}

object InequalitySolver {
    fun canValidate(source: String): Boolean = runCatching {
        val parsed = InequalityParser.parse(source)
        val vars = collectVars(parsed.left) + collectVars(parsed.right)
        if (vars.size > 1) return false
        val variable = vars.singleOrNull() ?: return false
        val l = toRationalPoly(parsed.left) ?: return false
        val r = toRationalPoly(parsed.right) ?: return false
        val num = l.num * r.den - r.num * l.den
        val den = l.den * r.den
        val numOk = num.degree <= 2 || isBiquadratic(num, variable)
        val denOk = den.degree <= 2 || isBiquadratic(den, variable)
        numOk && denOk
    }.getOrDefault(false)

    fun solve(source: String, variableHint: String? = null): InequalitySolveResult {
        val budget = CalculationBudgetScope.currentOrNull()
        budget?.check()
        val parsed = InequalityParser.parse(source)
        val vars = collectVars(parsed.left) + collectVars(parsed.right)
        val variable = variableHint?.lowercase() ?: vars.singleOrNull()
            ?: if (vars.isEmpty()) throw UnsupportedOperation(EngineStrings.t("Укажите переменную в неравенстве", "Specify a variable in the inequality"))
            else throw UnsupportedOperation(EngineStrings.t("Решатель поддерживает одну переменную", "Solver supports a single variable"))
        if (vars.any { it != variable }) throw UnsupportedOperation(
            EngineStrings.t("Неравенство содержит переменные кроме $variable", "Inequality contains variables other than $variable")
        )

        val l = toRationalPoly(parsed.left) ?: throw UnsupportedOperation(
            EngineStrings.t("Поддерживаются линейные, квадратные и дробно-рациональные неравенства", "Linear, quadratic, and rational inequalities are supported")
        )
        val r = toRationalPoly(parsed.right) ?: throw UnsupportedOperation(
            EngineStrings.t("Поддерживаются линейные, квадратные и дробно-рациональные неравенства", "Linear, quadratic, and rational inequalities are supported")
        )

        val num = l.num * r.den - r.num * l.den
        val den = l.den * r.den
        val restrictions = (l.restrictions + r.restrictions).filter { it.degree > 0 }

        val poles = extractRoots(den, variable)
        val zeros = if (num.isZero) emptyList() else extractRoots(num, variable)

        val restrictionStrings = poles.map {
            EngineStrings.t("ОДЗ: $variable ≠ ${it.display}", "Domain: $variable ≠ ${it.display}")
        }.distinct()
        val normalizedStr = if (den == Polynomial.ONE) "$num ${parsed.operator.symbol} 0" else "($num)/($den) ${parsed.operator.symbol} 0"

        // Merge critical points sorted by Double value, deduplicating within eps
        data class CriticalPoint(val point: BoundPoint.Finite, val isPole: Boolean, val isZero: Boolean)
        val allRaw = mutableListOf<Pair<BoundPoint.Finite, Boolean>>() // point to isPole
        poles.forEach { allRaw += it to true }
        zeros.forEach { allRaw += it to false }
        allRaw.sortBy { it.first.value }

        val mergedPoints = mutableListOf<CriticalPoint>()
        for ((pt, isPole) in allRaw) {
            val prev = mergedPoints.lastOrNull()
            if (prev != null && abs(prev.point.value - pt.value) < 1e-10) {
                mergedPoints[mergedPoints.lastIndex] = CriticalPoint(
                    point = if (prev.point.exactRational != null) prev.point else pt,
                    isPole = prev.isPole || isPole,
                    isZero = prev.isZero || !isPole
                )
            } else {
                mergedPoints += CriticalPoint(pt, isPole = isPole, isZero = !isPole)
            }
        }

        val allowZero = parsed.operator == InequalityOperator.LE || parsed.operator == InequalityOperator.GE
        val wantPositive = parsed.operator == InequalityOperator.GT || parsed.operator == InequalityOperator.GE

        fun evalSignAtSample(x: Double, xRat: Rational?): Int? {
            if (xRat != null) {
                val dVal = den.evaluate(mapOf(variable to xRat)) ?: return null
                if (dVal == Rational.ZERO) return null
                if (num.isZero) return 0
                val nVal = num.evaluate(mapOf(variable to xRat)) ?: return null
                return nVal.numerator.signum() * dVal.numerator.signum()
            }
            val dVal = evalPolyDouble(den, variable, x)
            if (abs(dVal) < 1e-12) return null
            if (num.isZero) return 0
            val nVal = evalPolyDouble(num, variable, x)
            val prod = nVal * dVal
            return if (abs(prod) < 1e-12) 0 else if (prod > 0) 1 else -1
        }

        fun evalSatisfiedAtSample(x: Double, xRat: Rational?): Boolean {
            val s = evalSignAtSample(x, xRat) ?: return false
            return if (s == 0) allowZero else if (wantPositive) s > 0 else s < 0
        }

        if (mergedPoints.isEmpty()) {
            val holds = evalSatisfiedAtSample(0.0, Rational.ZERO)
            val emptyPointSteps = buildList {
                add(SolutionStep(EngineStrings.t("Нормальная форма", "Standard form"), normalizedStr.replace('-', '−')))
                val verdict = if (holds) EngineStrings.t("верно всегда", "always true") else EngineStrings.t("не выполняется", "never satisfied")
                add(SolutionStep(EngineStrings.t("Пробная точка", "Test point"), "$variable = 0 ⇒ $verdict"))
                add(SolutionStep(EngineStrings.t("Ответ", "Answer"), if (holds) "$variable ∈ ℝ" else "∅"))
            }
            return if (holds) {
                InequalitySolveResult(
                    original = source,
                    variable = variable,
                    intervals = listOf(MathInterval(BoundPoint.NegInfinity, false, BoundPoint.PosInfinity, false)),
                    isEmpty = false,
                    isAllReals = true,
                    normalizedExpression = normalizedStr,
                    domainRestrictions = restrictionStrings,
                    steps = emptyPointSteps
                )
            } else {
                InequalitySolveResult(
                    original = source,
                    variable = variable,
                    intervals = emptyList(),
                    isEmpty = true,
                    isAllReals = false,
                    normalizedExpression = normalizedStr,
                    domainRestrictions = restrictionStrings,
                    steps = emptyPointSteps
                )
            }
        }

        val segments = mutableListOf<MathInterval>()
        val signLabels = mutableListOf<String>()
        // Sub-intervals: (-inf, p0), (p0, p1), ..., (pLast, +inf)
        val count = mergedPoints.size
        for (i in 0..count) {
            budget?.check()
            val leftCp = if (i == 0) null else mergedPoints[i - 1]
            val rightCp = if (i == count) null else mergedPoints[i]
            val (sampleDouble, sampleRat) = when {
                leftCp == null && rightCp != null -> (rightCp.point.value - 1.0) to rightCp.point.exactRational?.let { it - Rational.ONE }
                leftCp != null && rightCp == null -> (leftCp.point.value + 1.0) to leftCp.point.exactRational?.let { it + Rational.ONE }
                leftCp != null && rightCp != null -> {
                    val dMid = (leftCp.point.value + rightCp.point.value) * 0.5
                    val rMid = if (leftCp.point.exactRational != null && rightCp.point.exactRational != null) {
                        (leftCp.point.exactRational + rightCp.point.exactRational) / Rational.of(2)
                    } else null
                    dMid to rMid
                }
                else -> 0.0 to Rational.ZERO
            }
            val sign = evalSignAtSample(sampleDouble, sampleRat)
            if (sign != null && sign != 0) {
                val lStr = leftCp?.point?.display ?: "−∞"
                val rStr = rightCp?.point?.display ?: "+∞"
                val signChar = if (sign > 0) "+" else "−"
                signLabels += "($lStr; $rStr): $signChar"
            }
            if (evalSatisfiedAtSample(sampleDouble, sampleRat)) {
                val leftClosed = leftCp != null && !leftCp.isPole && allowZero
                val rightClosed = rightCp != null && !rightCp.isPole && allowZero
                segments += MathInterval(
                    left = leftCp?.point ?: BoundPoint.NegInfinity,
                    leftClosed = leftClosed,
                    right = rightCp?.point ?: BoundPoint.PosInfinity,
                    rightClosed = rightClosed
                )
            }
        }

        // Handle isolated zero points not adjacent to an active open interval (e.g. x^2 <= 0 -> {0})
        if (allowZero) {
            for (cp in mergedPoints) {
                if (!cp.isPole && cp.isZero) {
                    val alreadyCovered = segments.any { it.contains(cp.point.value) }
                    if (!alreadyCovered) {
                        segments += MathInterval(cp.point, true, cp.point, true)
                    }
                }
            }
        }

        // Merge intervals separated by a non-pole included point (e.g. (-inf, 2] U [2, +inf) -> (-inf, +inf))
        segments.sortBy {
            when (val lBound = it.left) {
                BoundPoint.NegInfinity -> Double.NEGATIVE_INFINITY
                BoundPoint.PosInfinity -> Double.POSITIVE_INFINITY
                is BoundPoint.Finite -> lBound.value
            }
        }
        val merged = mutableListOf<MathInterval>()
        for (seg in segments) {
            val prev = merged.lastOrNull()
            if (prev != null && prev.right is BoundPoint.Finite && seg.left is BoundPoint.Finite &&
                abs(prev.right.value - seg.left.value) < 1e-10 && prev.rightClosed && seg.leftClosed
            ) {
                merged[merged.lastIndex] = MathInterval(prev.left, prev.leftClosed, seg.right, seg.rightClosed)
            } else {
                merged += seg
            }
        }

        val isAll = merged.size == 1 && merged.single().left == BoundPoint.NegInfinity && merged.single().right == BoundPoint.PosInfinity
        val prelim = InequalitySolveResult(
            original = source,
            variable = variable,
            intervals = merged,
            isEmpty = merged.isEmpty(),
            isAllReals = isAll,
            normalizedExpression = normalizedStr,
            domainRestrictions = restrictionStrings
        )
        val critParts = buildList {
            if (zeros.isNotEmpty()) {
                val zList = zeros.joinToString(", ") { it.display }
                add(EngineStrings.t("нули: $zList", "zeros: $zList"))
            }
            if (poles.isNotEmpty()) {
                val pList = poles.joinToString(", ") { it.display }
                add(EngineStrings.t("ОДЗ ≠ $pList", "Domain ≠ $pList"))
            }
        }
        val ineqSteps = buildList {
            add(SolutionStep(EngineStrings.t("Нормальная форма", "Standard form"), normalizedStr.replace('-', '−')))
            if (critParts.isNotEmpty()) {
                add(SolutionStep(EngineStrings.t("Критические точки", "Critical points"), critParts.joinToString("; ")))
            }
            if (signLabels.isNotEmpty()) {
                add(SolutionStep(EngineStrings.t("Знаки на интервалах", "Signs on intervals"), signLabels.joinToString(", ")))
            }
            add(SolutionStep(EngineStrings.t("Ответ", "Answer"), prelim.intervalNotation))
        }
        return prelim.copy(steps = ineqSteps)
    }

    private fun extractRoots(poly: Polynomial, variable: String): List<BoundPoint.Finite> {
        if (poly.degree == 0) return emptyList()
        if (poly.degree > 2 && !isBiquadratic(poly, variable)) {
            throw UnsupportedOperation(
                EngineStrings.t("Поддерживаются неравенства степени не выше 2 (или биквадратные)", "Inequalities of degree at most 2 (or biquadratic) are supported")
            )
        }
        val solved = EquationSolver.solvePolynomials("", poly, Polynomial.ZERO, variable)
        val rootSet = solved.solutions as? EquationSolutionSet.Roots ?: return emptyList()
        return rootSet.roots.map { root ->
            when (root) {
                is EquationRoot.Exact -> BoundPoint.Finite(
                    value = root.value.toDoubleChecked(),
                    exactRational = root.value,
                    display = root.value.toString().replace('-', '−')
                )
                is EquationRoot.Approximate -> BoundPoint.Finite(
                    value = root.value,
                    exactRational = null,
                    display = root.exactForm.replace('-', '−')
                )
            }
        }
    }

    private data class RPoly(val num: Polynomial, val den: Polynomial, val restrictions: List<Polynomial>)

    private fun toRationalPoly(node: ExpressionNode): RPoly? {
        return when (node) {
        is NumberLiteral -> RPoly(Polynomial.constant(node.value), Polynomial.ONE, emptyList())
        is Constant -> if (FunctionRegistry.isConstant(node.name)) null else RPoly(Polynomial.variable(node.name.lowercase()), Polynomial.ONE, emptyList())
        is GroupExpression -> toRationalPoly(node.expression)
        is UnaryExpression -> when (node.operator) {
            UnaryOperator.PLUS -> toRationalPoly(node.operand)
            UnaryOperator.MINUS -> toRationalPoly(node.operand)?.let { it.copy(num = -it.num) }
            UnaryOperator.SQUARE_ROOT -> null
        }
        is BinaryExpression -> {
            val l = toRationalPoly(node.left) ?: return null
            val r = toRationalPoly(node.right) ?: return null
            when (node.operator) {
                BinaryOperator.ADD -> RPoly(l.num * r.den + r.num * l.den, l.den * r.den, l.restrictions + r.restrictions)
                BinaryOperator.SUBTRACT -> RPoly(l.num * r.den - r.num * l.den, l.den * r.den, l.restrictions + r.restrictions)
                BinaryOperator.MULTIPLY -> RPoly(l.num * r.num, l.den * r.den, l.restrictions + r.restrictions)
                BinaryOperator.DIVIDE -> {
                    if (r.num.isZero) throw DivisionByZero(node.sourceRange)
                    RPoly(l.num * r.den, l.den * r.num, l.restrictions + r.restrictions + r.num)
                }
                BinaryOperator.POWER -> {
                    val e = r.num.constantValue?.takeIf { r.den.constantValue == Rational.ONE } ?: return null
                    if (!e.isInteger() || e.numerator.signum() < 0 || e.numerator.toInt() > 4) return null
                    var acc = Polynomial.ONE
                    repeat(e.numerator.toInt()) { acc *= l.num }
                    var accDen = Polynomial.ONE
                    repeat(e.numerator.toInt()) { accDen *= l.den }
                    RPoly(acc, accDen, l.restrictions)
                }
            }
        }
        else -> null
        }
    }

    private fun isBiquadratic(poly: Polynomial, variable: String): Boolean =
        poly.degree == 4 && poly.coefficient(variable, 3) == Rational.ZERO && poly.coefficient(variable, 1) == Rational.ZERO

    private fun evalPolyDouble(poly: Polynomial, variable: String, x: Double): Double {
        var total = 0.0
        for ((m, c) in poly.terms) {
            total += c.toDoubleChecked() * x.pow(m.powers[variable] ?: 0)
        }
        return total
    }

    private fun collectVars(node: ExpressionNode): Set<String> = when (node) {
        is NumberLiteral -> emptySet()
        is Constant -> if (FunctionRegistry.isConstant(node.name)) emptySet() else setOf(node.name.lowercase())
        is GroupExpression -> collectVars(node.expression)
        is UnaryExpression -> collectVars(node.operand)
        is PostfixExpression -> collectVars(node.operand)
        is BinaryExpression -> collectVars(node.left) + collectVars(node.right)
        is FunctionCall -> node.arguments.flatMapTo(linkedSetOf(), ::collectVars)
    }
}
