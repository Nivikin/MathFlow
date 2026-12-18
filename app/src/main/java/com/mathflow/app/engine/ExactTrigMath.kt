package com.mathflow.app.engine

import java.math.BigDecimal
import java.math.BigInteger
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Represents an exact real number in Q(sqrt(d1), sqrt(d2), ...) + Q * pi.
 * Invariant: every key in [terms] is square-free >= 1 and every coefficient is non-zero.
 */
data class ExactRadicalSum(
    val terms: Map<BigInteger, Rational> = emptyMap(),
    val piCoeff: Rational = Rational.ZERO
) {
    val isZero: Boolean get() = terms.isEmpty() && piCoeff == Rational.ZERO
    val hasRadicals: Boolean get() = terms.keys.any { it > BigInteger.ONE }
    val hasPi: Boolean get() = piCoeff != Rational.ZERO
    val isPureRational: Boolean get() = !hasPi && !hasRadicals

    fun asPureRational(): Rational? = when {
        hasPi || hasRadicals -> null
        terms.isEmpty() -> Rational.ZERO
        else -> terms[BigInteger.ONE]
    }

    fun toDoubleChecked(): Double {
        var acc = if (hasPi) piCoeff.toDoubleChecked() * PI else 0.0
        for ((d, coeff) in terms) {
            val c = coeff.toDoubleChecked()
            val root = if (d == BigInteger.ONE) 1.0 else sqrt(d.toDouble())
            acc += c * root
        }
        if (!acc.isFinite()) throw NumericOverflow(
            EngineStrings.t("Результат превышает диапазон Double", "Result exceeds Double range")
        )
        return acc
    }

    operator fun unaryMinus(): ExactRadicalSum = ExactRadicalSum(
        terms = terms.mapValues { (_, v) -> -v },
        piCoeff = -piCoeff
    )

    operator fun plus(other: ExactRadicalSum): ExactRadicalSum {
        val merged = LinkedHashMap<BigInteger, Rational>(terms)
        for ((d, c) in other.terms) {
            val next = (merged[d] ?: Rational.ZERO) + c
            if (next == Rational.ZERO) merged.remove(d) else merged[d] = next
        }
        if (merged.size > MAX_TERMS) throw ExpressionTooComplex(
            EngineStrings.t("Слишком много радикальных членов", "Too many radical terms")
        )
        return ExactRadicalSum(merged, piCoeff + other.piCoeff)
    }

    operator fun minus(other: ExactRadicalSum): ExactRadicalSum = this + (-other)

    fun timesOrNull(other: ExactRadicalSum): ExactRadicalSum? {
        if (isZero || other.isZero) return ZERO
        if (hasPi && other.hasPi) return null
        if (hasPi) {
            val q = other.asPureRational() ?: return null
            return ExactRadicalSum(
                terms = terms.mapValues { (_, c) -> c * q }.filterValues { it != Rational.ZERO },
                piCoeff = piCoeff * q
            )
        }
        if (other.hasPi) {
            val q = asPureRational() ?: return null
            return ExactRadicalSum(
                terms = other.terms.mapValues { (_, c) -> c * q }.filterValues { it != Rational.ZERO },
                piCoeff = other.piCoeff * q
            )
        }
        if (terms.size * other.terms.size > 32) return null
        val acc = LinkedHashMap<BigInteger, Rational>()
        for ((d1, c1) in terms) {
            for ((d2, c2) in other.terms) {
                val rawCoeff = c1 * c2
                if (rawCoeff == Rational.ZERO) continue
                val g = d1.gcd(d2)
                val newRad = (d1.divide(g)).multiply(d2.divide(g))
                val newCoeff = rawCoeff * Rational.of(g, BigInteger.ONE)
                val next = (acc[newRad] ?: Rational.ZERO) + newCoeff
                if (next == Rational.ZERO) acc.remove(newRad) else acc[newRad] = next
            }
        }
        if (acc.size > MAX_TERMS) return null
        return ExactRadicalSum(acc, Rational.ZERO)
    }

    fun dividedByOrNull(divisor: ExactRadicalSum, range: SourceRange? = null): ExactRadicalSum? {
        if (divisor.isZero) throw DivisionByZero(range ?: SourceRange(0, 0))
        if (isZero) return ZERO
        if (divisor.hasPi) {
            // Supports exact ratios of pure pi multiples such as (pi/3) / (pi/6) = 2.
            if (terms.isEmpty() && divisor.terms.isEmpty()) {
                return ofRational(piCoeff / divisor.piCoeff)
            }
            return null
        }
        divisor.asPureRational()?.let { q ->
            val inv = Rational.ONE / q
            return timesOrNull(ofRational(inv))
        }
        // Single radical term divisor: a / (c * sqrt(d)) = a * sqrt(d) / (c * d)
        if (divisor.terms.size == 1 && !hasPi) {
            val (d, c) = divisor.terms.entries.single()
            val scale = Rational.ONE / (c * Rational.of(d, BigInteger.ONE))
            return timesOrNull(ExactRadicalSum(mapOf(d to scale)))
        }
        // Binomial divisor c1*sqrt(d1) + c2*sqrt(d2): multiply by conjugate c1*sqrt(d1) - c2*sqrt(d2)
        if (divisor.terms.size == 2 && !hasPi) {
            val entries = divisor.terms.entries.toList()
            val (d1, c1) = entries[0]
            val (d2, c2) = entries[1]
            val norm = (c1 * c1) * Rational.of(d1, BigInteger.ONE) - (c2 * c2) * Rational.of(d2, BigInteger.ONE)
            if (norm == Rational.ZERO) return null
            val conjugate = ExactRadicalSum(mapOf(d1 to c1, d2 to -c2))
            val numerator = timesOrNull(conjugate) ?: return null
            return numerator.timesOrNull(ofRational(Rational.ONE / norm))
        }
        return null
    }

    fun powOrNull(exponent: Int, range: SourceRange? = null): ExactRadicalSum? {
        if (exponent == 0) {
            if (isZero) return null
            return ONE
        }
        if (abs(exponent) > 12) return null
        if (hasPi) return null
        if (exponent < 0) {
            val inv = ONE.dividedByOrNull(this, range) ?: return null
            return inv.powOrNull(-exponent, range)
        }
        var result = ONE
        var base: ExactRadicalSum = this
        var exp = exponent
        while (exp > 0) {
            if ((exp and 1) == 1) {
                result = result.timesOrNull(base) ?: return null
            }
            exp = exp shr 1
            if (exp > 0) {
                base = base.timesOrNull(base) ?: return null
            }
        }
        return result
    }

    fun format(): String {
        if (isZero) return "0"
        val rationalOnly = asPureRational()
        if (rationalOnly != null) {
            return rationalOnly.toString().replace('-', '−')
        }
        val piText = formatPiPart(piCoeff)
        val radText = formatRadicalPart(terms)
        return when {
            piText == null -> radText ?: "0"
            radText == null -> piText
            radText.startsWith("−") -> "$piText − ${radText.removePrefix("−")}"
            else -> "$piText + $radText"
        }
    }

    fun isTerminatingDecimal(): Boolean {
        val rat = asPureRational() ?: return false
        var rest = rat.denominator
        val two = BigInteger.valueOf(2)
        val five = BigInteger.valueOf(5)
        while (rest.mod(two) == BigInteger.ZERO) rest = rest.divide(two)
        while (rest.mod(five) == BigInteger.ZERO) rest = rest.divide(five)
        return rest == BigInteger.ONE
    }

    companion object {
        private const val MAX_TERMS = 8
        val ZERO = ExactRadicalSum()
        val ONE = ExactRadicalSum(mapOf(BigInteger.ONE to Rational.ONE))

        fun ofRational(r: Rational): ExactRadicalSum =
            if (r == Rational.ZERO) ZERO else ExactRadicalSum(mapOf(BigInteger.ONE to r))

        fun ofPi(coeff: Rational): ExactRadicalSum =
            if (coeff == Rational.ZERO) ZERO else ExactRadicalSum(emptyMap(), coeff)

        fun fromSqrtRational(value: Rational): ExactRadicalSum? {
            if (value.numerator.signum() < 0) return null
            if (value == Rational.ZERO) return ZERO
            val simplified = RadicalMath.simplifySquareRootOfRational(value, allowImaginary = false)
            return ExactRadicalSum(mapOf(simplified.radicand to simplified.coefficient))
        }

        private fun formatPiPart(coeff: Rational): String? {
            if (coeff == Rational.ZERO) return null
            val neg = coeff.numerator.signum() < 0
            val absVal = coeff.abs()
            val num = absVal.numerator
            val den = absVal.denominator
            val sign = if (neg) "−" else ""
            return when {
                num == BigInteger.ONE && den == BigInteger.ONE -> "${sign}π"
                den == BigInteger.ONE -> "${sign}${num}π"
                num == BigInteger.ONE -> "${sign}π/$den"
                else -> "${sign}${num}π/$den"
            }
        }

        private fun formatRadicalPart(terms: Map<BigInteger, Rational>): String? {
            if (terms.isEmpty()) return null
            if (terms.size == 1) {
                val (d, coeff) = terms.entries.single()
                if (d == BigInteger.ONE) return coeff.toString().replace('-', '−')
                val neg = coeff.numerator.signum() < 0
                val absC = coeff.abs()
                val num = absC.numerator
                val den = absC.denominator
                val sign = if (neg) "−" else ""
                val rad = "√$d"
                return when {
                    num == BigInteger.ONE && den == BigInteger.ONE -> "$sign$rad"
                    den == BigInteger.ONE -> "$sign$num$rad"
                    num == BigInteger.ONE -> "$sign$rad/$den"
                    else -> "$sign$num$rad/$den"
                }
            }

            // Common denominator across terms so (√6 - √2)/4 or 2 - √3 format naturally.
            var commonDen = BigInteger.ONE
            for (c in terms.values) {
                val g = commonDen.gcd(c.denominator)
                commonDen = commonDen.divide(g).multiply(c.denominator)
            }
            val ordered = terms.entries.sortedWith { a, b ->
                when {
                    a.key == BigInteger.ONE -> -1
                    b.key == BigInteger.ONE -> 1
                    else -> b.key.compareTo(a.key)
                }
            }
            val scaled = ordered.map { (d, c) ->
                val k = c.numerator.multiply(commonDen.divide(c.denominator))
                d to k
            }
            val numBody = buildString {
                scaled.forEachIndexed { index, (d, k) ->
                    val neg = k.signum() < 0
                    val absK = k.abs()
                    val termCore = when {
                        d == BigInteger.ONE -> absK.toString()
                        absK == BigInteger.ONE -> "√$d"
                        else -> "${absK}√$d"
                    }
                    if (index == 0) {
                        if (neg) append('−')
                        append(termCore)
                    } else {
                        append(if (neg) " − " else " + ")
                        append(termCore)
                    }
                }
            }
            return if (commonDen == BigInteger.ONE) numBody else "($numBody)/$commonDen"
        }
    }
}

data class ExactTrigEvaluation(
    val value: ExactRadicalSum,
    val display: String,
    val doubleValue: Double,
    val isExactDecimal: Boolean
)

/**
 * Exact symbolic trigonometry engine for degree multiples of 15 deg and radian multiples of pi/12,
 * inverse trigonometric table values, and arithmetic compositions over quadratic radicals + pi.
 */
object ExactTrigMath {
    private val TRIG_FUNCTIONS = setOf(
        "sin", "cos", "tan", "cot", "sec", "csc",
        "asin", "acos", "atan", "acot", "asec", "acsc",
        "sinh", "cosh", "tanh", "coth", "sech", "csch",
        "arsinh", "arcosh", "artanh", "arcoth", "arsech", "arcsch"
    )

    private fun rat(n: Long, d: Long = 1L): Rational =
        Rational.of(BigInteger.valueOf(n), BigInteger.valueOf(d))

    private val sinQ1: List<ExactRadicalSum> by lazy(LazyThreadSafetyMode.NONE) {
        val quarter = rat(1, 4)
        val half = rat(1, 2)
        val six = BigInteger.valueOf(6)
        val two = BigInteger.valueOf(2)
        val three = BigInteger.valueOf(3)
        listOf(
            ExactRadicalSum.ZERO,                                               // 0°
            ExactRadicalSum(mapOf(six to quarter, two to -quarter)),            // 15°: (√6 - √2)/4
            ExactRadicalSum.ofRational(half),                                   // 30°: 1/2
            ExactRadicalSum(mapOf(two to half)),                                // 45°: √2/2
            ExactRadicalSum(mapOf(three to half)),                              // 60°: √3/2
            ExactRadicalSum(mapOf(six to quarter, two to quarter)),             // 75°: (√6 + √2)/4
            ExactRadicalSum.ONE                                                 // 90°: 1
        )
    }

    private val asinLookup: Map<ExactRadicalSum, Int> by lazy(LazyThreadSafetyMode.NONE) {
        buildMap {
            for (step in -6..6) {
                putIfAbsent(exactSinByStep(step), step)
            }
        }
    }

    private val acosLookup: Map<ExactRadicalSum, Int> by lazy(LazyThreadSafetyMode.NONE) {
        buildMap {
            for (step in 0..12) {
                putIfAbsent(exactCosByStep(step), step)
            }
        }
    }

    private val atanLookup: Map<ExactRadicalSum, Int> by lazy(LazyThreadSafetyMode.NONE) {
        buildMap {
            for (step in -5..5) {
                exactTanByStep(step, null)?.let { putIfAbsent(it, step) }
            }
        }
    }

    private val acotLookup: Map<ExactRadicalSum, Int> by lazy(LazyThreadSafetyMode.NONE) {
        buildMap {
            // Principal continuous branch arccot(x) in (0, pi) -> steps 1..11 (15..165 deg)
            for (step in 1..11) {
                exactCotByStep(step, null)?.let { putIfAbsent(it, step) }
            }
        }
    }

    fun containsTrigCall(node: ExpressionNode): Boolean = when (node) {
        is FunctionCall -> node.name in TRIG_FUNCTIONS || node.arguments.any(::containsTrigCall)
        is GroupExpression -> containsTrigCall(node.expression)
        is UnaryExpression -> containsTrigCall(node.operand)
        is BinaryExpression -> containsTrigCall(node.left) || containsTrigCall(node.right)
        is PostfixExpression -> containsTrigCall(node.operand)
        else -> false
    }

    fun evaluateExactOrNull(
        source: String,
        angleMode: AngleMode = AngleMode.DEG,
        lastAnswer: String? = null
    ): ExactTrigEvaluation? {
        val tree = runCatching { NumericExpressionEngine.parse(source) }.getOrNull() ?: return null
        return tryEvaluateTree(tree, angleMode, lastAnswer, CalculationBudget())
    }

    fun tryEvaluateTree(
        tree: ExpressionNode,
        angleMode: AngleMode,
        lastAnswer: String? = null,
        budget: CalculationBudget = CalculationBudgetScope.current()
    ): ExactTrigEvaluation? {
        if (!containsTrigCall(tree)) return null
        val parsedAns = lastAnswer?.takeUnless { it.trimStart().startsWith("≈") }?.let { parseDisplayValueOrNull(it) }
        val result = evalExactOrNull(tree, angleMode, parsedAns, budget) ?: return null
        val approx = runCatching { result.toDoubleChecked() }.getOrNull() ?: return null
        if (!approx.isFinite()) return null
        return ExactTrigEvaluation(
            value = result,
            display = result.format(),
            doubleValue = approx,
            isExactDecimal = result.isTerminatingDecimal()
        )
    }

    fun evaluateNodeExactOrNull(
        node: ExpressionNode,
        angleMode: AngleMode = AngleMode.RAD,
        ans: ExactRadicalSum? = null,
        budget: CalculationBudget = CalculationBudget()
    ): ExactRadicalSum? = runCatching { evalExactOrNull(node, angleMode, ans, budget) }.getOrNull()

    fun inverseStepOrNull(baseFunction: String, argument: ExactRadicalSum): Int? = when (baseFunction) {
        "sin" -> asinLookup[argument]
        "cos" -> acosLookup[argument]
        "tan" -> atanLookup[argument]
        "cot" -> acotLookup[argument]
        else -> null
    }

    fun parseDisplayValueOrNull(raw: String): ExactRadicalSum? {
        val clean = raw.trim()
            .removePrefix("≈")
            .removeSuffix("…")
            .trim()
        if (clean.isEmpty()) return null
        val tree = runCatching { NumericExpressionEngine.parse(clean) }.getOrNull() ?: return null
        return evalExactOrNull(tree, AngleMode.DEG, ans = null, CalculationBudget())
    }

    fun exactSinByStep(rawStep: Int): ExactRadicalSum {
        val k = ((rawStep % 24) + 24) % 24
        return when {
            k <= 6 -> sinQ1[k]
            k <= 12 -> sinQ1[12 - k]
            k <= 18 -> -sinQ1[k - 12]
            else -> -sinQ1[24 - k]
        }
    }

    fun exactCosByStep(rawStep: Int): ExactRadicalSum = exactSinByStep(rawStep + 6)

    fun exactTanByStep(rawStep: Int, range: SourceRange?, angleLabel: String = ""): ExactRadicalSum? {
        val k = ((rawStep % 24) + 24) % 24
        if (k == 6 || k == 18) {
            if (range != null) {
                val at = angleLabel.ifEmpty { "${k * 15}°" }
                throw DomainError(
                    EngineStrings.t(
                        "Не определено: tan $at не существует (cos $at = 0)",
                        "Undefined: tan $at does not exist (cos $at = 0)"
                    ),
                    range
                )
            }
            return null
        }
        return exactSinByStep(k).dividedByOrNull(exactCosByStep(k), range)
    }

    fun exactCotByStep(rawStep: Int, range: SourceRange?, angleLabel: String = ""): ExactRadicalSum? {
        val k = ((rawStep % 24) + 24) % 24
        if (k == 0 || k == 12) {
            if (range != null) {
                val at = angleLabel.ifEmpty { "${k * 15}°" }
                throw DomainError(
                    EngineStrings.t(
                        "Не определено: cot $at не существует (sin $at = 0)",
                        "Undefined: cot $at does not exist (sin $at = 0)"
                    ),
                    range
                )
            }
            return null
        }
        return exactCosByStep(k).dividedByOrNull(exactSinByStep(k), range)
    }

    fun exactSecByStep(rawStep: Int, range: SourceRange?, angleLabel: String = ""): ExactRadicalSum? {
        val k = ((rawStep % 24) + 24) % 24
        if (k == 6 || k == 18) {
            if (range != null) {
                val at = angleLabel.ifEmpty { "${k * 15}°" }
                throw DomainError(
                    EngineStrings.t(
                        "Не определено: sec $at не существует (cos $at = 0)",
                        "Undefined: sec $at does not exist (cos $at = 0)"
                    ),
                    range
                )
            }
            return null
        }
        return ExactRadicalSum.ONE.dividedByOrNull(exactCosByStep(k), range)
    }

    fun exactCscByStep(rawStep: Int, range: SourceRange?, angleLabel: String = ""): ExactRadicalSum? {
        val k = ((rawStep % 24) + 24) % 24
        if (k == 0 || k == 12) {
            if (range != null) {
                val at = angleLabel.ifEmpty { "${k * 15}°" }
                throw DomainError(
                    EngineStrings.t(
                        "Не определено: csc $at не существует (sin $at = 0)",
                        "Undefined: csc $at does not exist (sin $at = 0)"
                    ),
                    range
                )
            }
            return null
        }
        return ExactRadicalSum.ONE.dividedByOrNull(exactSinByStep(k), range)
    }

    private fun angleStepFromArg(arg: ExactRadicalSum, angleMode: AngleMode): Int? {
        if (angleMode == AngleMode.DEG) {
            val deg = arg.asPureRational() ?: return null
            val steps = deg / Rational.of(15)
            if (!steps.isInteger()) return null
            val mod = steps.numerator.mod(BigInteger.valueOf(24))
            return mod.toInt()
        }
        if (angleMode == AngleMode.GRAD) {
            val grad = arg.asPureRational() ?: return null
            // 15 deg = 50/3 grad -> steps = grad * 3 / 50
            val steps = grad * rat(3, 50)
            if (!steps.isInteger()) return null
            val mod = steps.numerator.mod(BigInteger.valueOf(24))
            return mod.toInt()
        }
        if (arg.isZero) return 0
        if (arg.terms.isNotEmpty()) return null
        val steps = arg.piCoeff * Rational.of(12)
        if (!steps.isInteger()) return null
        val mod = steps.numerator.mod(BigInteger.valueOf(24))
        return mod.toInt()
    }

    private fun angleResultFromStep(step: Int, angleMode: AngleMode): ExactRadicalSum =
        when (angleMode) {
            AngleMode.DEG -> ExactRadicalSum.ofRational(Rational.of((step * 15).toLong()))
            AngleMode.GRAD -> ExactRadicalSum.ofRational(rat(step.toLong() * 50L, 3L))
            AngleMode.RAD -> ExactRadicalSum.ofPi(rat(step.toLong(), 12L))
        }

    private fun evalExactOrNull(
        node: ExpressionNode,
        angleMode: AngleMode,
        ans: ExactRadicalSum?,
        budget: CalculationBudget
    ): ExactRadicalSum? {
        budget.check()
        return when (node) {
            is NumberLiteral -> ExactRadicalSum.ofRational(node.value)
            is Constant -> when (node.name) {
                "pi", "π" -> ExactRadicalSum.ofPi(Rational.ONE)
                "ans" -> ans
                else -> PhysicalConstants.find(node.name)?.exactRational?.let { ExactRadicalSum.ofRational(it) }
            }
            is GroupExpression -> evalExactOrNull(node.expression, angleMode, ans, budget)
            is UnaryExpression -> {
                val operand = evalExactOrNull(node.operand, angleMode, ans, budget) ?: return null
                when (node.operator) {
                    UnaryOperator.PLUS -> operand
                    UnaryOperator.MINUS -> -operand
                    UnaryOperator.SQUARE_ROOT -> {
                        val rat = operand.asPureRational() ?: return null
                        if (rat.numerator.signum() < 0) {
                            throw DomainError(EngineStrings.t("Нет вещественного корня", "No real root"), node.sourceRange)
                        }
                        ExactRadicalSum.fromSqrtRational(rat)
                    }
                }
            }
            is BinaryExpression -> evalBinaryExact(node, angleMode, ans, budget)
            is PostfixExpression -> {
                val operand = evalExactOrNull(node.operand, angleMode, ans, budget) ?: return null
                when (node.operator) {
                    PostfixOperator.PERCENT -> operand.timesOrNull(ExactRadicalSum.ofRational(rat(1, 100)))
                    PostfixOperator.FACTORIAL -> null
                    PostfixOperator.DEGREE -> when (angleMode) {
                        AngleMode.RAD -> operand.timesOrNull(ExactRadicalSum.ofPi(rat(1, 180)))
                        AngleMode.GRAD -> operand.timesOrNull(ExactRadicalSum.ofRational(rat(10, 9)))
                        AngleMode.DEG -> operand
                    }
                }
            }
            is FunctionCall -> evalFunctionExact(node, angleMode, ans, budget)
        }
    }

    private fun evalBinaryExact(
        node: BinaryExpression,
        angleMode: AngleMode,
        ans: ExactRadicalSum?,
        budget: CalculationBudget
    ): ExactRadicalSum? {
        val left = evalExactOrNull(node.left, angleMode, ans, budget) ?: return null
        val right = evalExactOrNull(node.right, angleMode, ans, budget) ?: return null
        return when (node.operator) {
            BinaryOperator.ADD -> left + right
            BinaryOperator.SUBTRACT -> left - right
            BinaryOperator.MULTIPLY -> left.timesOrNull(right)
            BinaryOperator.DIVIDE -> left.dividedByOrNull(right, node.sourceRange)
            BinaryOperator.POWER -> {
                val expRat = right.asPureRational() ?: return null
                if (!expRat.isInteger() || expRat.numerator.bitLength() > 16) return null
                left.powOrNull(expRat.numerator.toInt(), node.sourceRange)
            }
        }
    }

    private fun evalFunctionExact(
        node: FunctionCall,
        angleMode: AngleMode,
        ans: ExactRadicalSum?,
        budget: CalculationBudget
    ): ExactRadicalSum? {
        if (node.arguments.size != 1) return null
        val arg = evalExactOrNull(node.arguments[0], angleMode, ans, budget) ?: return null
        return when (node.name) {
            "sqrt" -> {
                val rat = arg.asPureRational() ?: return null
                if (rat.numerator.signum() < 0) {
                    throw DomainError(EngineStrings.t("Нет вещественного корня", "No real root"), node.sourceRange)
                }
                ExactRadicalSum.fromSqrtRational(rat)
            }
            "abs" -> {
                val approx = runCatching { arg.toDoubleChecked() }.getOrNull() ?: return null
                if (approx < 0.0) -arg else arg
            }
            "sin" -> {
                val step = angleStepFromArg(arg, angleMode) ?: return null
                exactSinByStep(step)
            }
            "cos" -> {
                val step = angleStepFromArg(arg, angleMode) ?: return null
                exactCosByStep(step)
            }
            "tan" -> {
                val step = angleStepFromArg(arg, angleMode) ?: return null
                val lbl = if (angleMode == AngleMode.DEG) "${arg.format()}°" else arg.format()
                exactTanByStep(step, node.sourceRange, lbl)
            }
            "cot" -> {
                val step = angleStepFromArg(arg, angleMode) ?: return null
                val lbl = if (angleMode == AngleMode.DEG) "${arg.format()}°" else arg.format()
                exactCotByStep(step, node.sourceRange, lbl)
            }
            "sec" -> {
                val step = angleStepFromArg(arg, angleMode) ?: return null
                val lbl = if (angleMode == AngleMode.DEG) "${arg.format()}°" else arg.format()
                exactSecByStep(step, node.sourceRange, lbl)
            }
            "csc" -> {
                val step = angleStepFromArg(arg, angleMode) ?: return null
                val lbl = if (angleMode == AngleMode.DEG) "${arg.format()}°" else arg.format()
                exactCscByStep(step, node.sourceRange, lbl)
            }
            "asin" -> {
                val approx = runCatching { arg.toDoubleChecked() }.getOrNull() ?: return null
                if (approx < -1.0 - 1e-12 || approx > 1.0 + 1e-12) {
                    throw DomainError(
                        EngineStrings.t("Аргумент arcsin должен быть от −1 до 1", "Argument of arcsin must be between −1 and 1"),
                        node.sourceRange
                    )
                }
                val step = asinLookup[arg] ?: return null
                angleResultFromStep(step, angleMode)
            }
            "acos" -> {
                val approx = runCatching { arg.toDoubleChecked() }.getOrNull() ?: return null
                if (approx < -1.0 - 1e-12 || approx > 1.0 + 1e-12) {
                    throw DomainError(
                        EngineStrings.t("Аргумент arccos должен быть от −1 до 1", "Argument of arccos must be between −1 and 1"),
                        node.sourceRange
                    )
                }
                val step = acosLookup[arg] ?: return null
                angleResultFromStep(step, angleMode)
            }
            "atan" -> {
                val step = atanLookup[arg] ?: return null
                angleResultFromStep(step, angleMode)
            }
            "acot" -> {
                val step = acotLookup[arg] ?: return null
                angleResultFromStep(step, angleMode)
            }
            "asec" -> {
                val approx = runCatching { arg.toDoubleChecked() }.getOrNull() ?: return null
                if (abs(approx) < 1.0 - 1e-12) {
                    throw DomainError(
                        EngineStrings.t("Аргумент arcsec должен удовлетворять |x| ≥ 1", "Argument of arcsec must satisfy |x| ≥ 1"),
                        node.sourceRange
                    )
                }
                val inv = ExactRadicalSum.ONE.dividedByOrNull(arg, node.sourceRange) ?: return null
                val step = acosLookup[inv] ?: return null
                angleResultFromStep(step, angleMode)
            }
            "acsc" -> {
                val approx = runCatching { arg.toDoubleChecked() }.getOrNull() ?: return null
                if (abs(approx) < 1.0 - 1e-12) {
                    throw DomainError(
                        EngineStrings.t("Аргумент arccsc должен удовлетворять |x| ≥ 1", "Argument of arccsc must satisfy |x| ≥ 1"),
                        node.sourceRange
                    )
                }
                val inv = ExactRadicalSum.ONE.dividedByOrNull(arg, node.sourceRange) ?: return null
                val step = asinLookup[inv] ?: return null
                angleResultFromStep(step, angleMode)
            }
            "sinh", "tanh", "arsinh", "artanh" -> if (arg.isZero) ExactRadicalSum.ZERO else {
                if (node.name == "artanh") {
                    val approx = runCatching { arg.toDoubleChecked() }.getOrNull() ?: return null
                    if (abs(approx) >= 1.0 - 1e-12) {
                        throw DomainError(
                            EngineStrings.t("Аргумент artanh должен удовлетворять |x| < 1", "Argument of artanh must satisfy |x| < 1"),
                            node.sourceRange
                        )
                    }
                }
                null
            }
            "cosh", "sech" -> if (arg.isZero) ExactRadicalSum.ONE else null
            "coth" -> if (arg.isZero) throw DomainError(
                EngineStrings.t("Не определено: coth(0) не существует (sinh 0 = 0)", "Undefined: coth(0) does not exist (sinh 0 = 0)"),
                node.sourceRange
            ) else null
            "csch" -> if (arg.isZero) throw DomainError(
                EngineStrings.t("Не определено: csch(0) не существует (sinh 0 = 0)", "Undefined: csch(0) does not exist (sinh 0 = 0)"),
                node.sourceRange
            ) else null
            "arcosh" -> {
                val approx = runCatching { arg.toDoubleChecked() }.getOrNull() ?: return null
                if (approx < 1.0 - 1e-12) throw DomainError(
                    EngineStrings.t("Аргумент arcosh должен быть ≥ 1", "Argument of arcosh must be ≥ 1"),
                    node.sourceRange
                )
                if (arg == ExactRadicalSum.ONE) ExactRadicalSum.ZERO else null
            }
            "arcoth" -> {
                val approx = runCatching { arg.toDoubleChecked() }.getOrNull() ?: return null
                if (abs(approx) <= 1.0 + 1e-12) throw DomainError(
                    EngineStrings.t("Аргумент arcoth должен удовлетворять |x| > 1", "Argument of arcoth must satisfy |x| > 1"),
                    node.sourceRange
                )
                null
            }
            "arsech" -> {
                val approx = runCatching { arg.toDoubleChecked() }.getOrNull() ?: return null
                if (approx <= 0.0 || approx > 1.0 + 1e-12) throw DomainError(
                    EngineStrings.t("Аргумент arsech должен удовлетворять 0 < x ≤ 1", "Argument of arsech must satisfy 0 < x ≤ 1"),
                    node.sourceRange
                )
                if (arg == ExactRadicalSum.ONE) ExactRadicalSum.ZERO else null
            }
            "arcsch" -> if (arg.isZero) throw DomainError(
                EngineStrings.t("Не определено: arcsch(0) не существует", "Undefined: arcsch(0) does not exist"),
                node.sourceRange
            ) else null
            else -> null
        }
    }
}
