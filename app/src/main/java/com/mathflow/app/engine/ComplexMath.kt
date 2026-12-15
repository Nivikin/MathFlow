package com.mathflow.app.engine

import java.math.BigInteger
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.cosh
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sinh
import kotlin.math.sqrt
import kotlin.math.tan

data class ComplexRational(val re: Rational, val im: Rational) {
    operator fun unaryMinus() = ComplexRational(-re, -im)
    operator fun plus(other: ComplexRational) = ComplexRational(re + other.re, im + other.im)
    operator fun minus(other: ComplexRational) = ComplexRational(re - other.re, im - other.im)
    operator fun times(other: ComplexRational) = ComplexRational(
        re = re * other.re - im * other.im,
        im = re * other.im + im * other.re
    )

    operator fun div(other: ComplexRational): ComplexRational {
        val denom = other.re * other.re + other.im * other.im
        if (denom == Rational.ZERO) throw DivisionByZero(SourceRange(0, 0))
        return ComplexRational(
            re = (re * other.re + im * other.im) / denom,
            im = (im * other.re - re * other.im) / denom
        )
    }

    fun conjugate() = ComplexRational(re, -im)

    fun pow(exponent: Int): ComplexRational {
        if (exponent == 0) return ONE
        if (exponent < 0) return (ONE / this).pow(-exponent)
        var result = ONE
        var base = this
        var e = exponent
        while (e > 0) {
            if ((e and 1) == 1) result *= base
            e = e ushr 1
            if (e > 0) base *= base
        }
        return result
    }

    fun modulusSquared(): Rational = re * re + im * im

    fun format(): String = when {
        re == Rational.ZERO && im == Rational.ZERO -> "0"
        im == Rational.ZERO -> re.toString().replace('-', '−')
        re == Rational.ZERO -> formatImagTerm(im, leading = true)
        else -> {
            val reStr = re.toString().replace('-', '−')
            val sign = if (im.numerator.signum() < 0) " − " else " + "
            "$reStr$sign${formatImagTerm(im.abs(), leading = false)}"
        }
    }

    private fun formatImagTerm(valIm: Rational, leading: Boolean): String {
        val sign = if (leading && valIm.numerator.signum() < 0) "−" else ""
        val absV = valIm.abs()
        return when {
            absV == Rational.ONE -> "${sign}i"
            absV.isInteger() -> "$sign${absV}i"
            else -> "$sign(${absV})i"
        }
    }

    companion object {
        val ZERO = ComplexRational(Rational.ZERO, Rational.ZERO)
        val ONE = ComplexRational(Rational.ONE, Rational.ZERO)
        val I = ComplexRational(Rational.ZERO, Rational.ONE)
    }
}

data class ComplexDouble(val re: Double, val im: Double) {
    operator fun unaryMinus() = ComplexDouble(-re, -im)
    operator fun plus(other: ComplexDouble) = ComplexDouble(re + other.re, im + other.im)
    operator fun minus(other: ComplexDouble) = ComplexDouble(re - other.re, im - other.im)
    operator fun times(other: ComplexDouble) = ComplexDouble(
        re = re * other.re - im * other.im,
        im = re * other.im + im * other.re
    )

    operator fun div(other: ComplexDouble): ComplexDouble {
        val denom = other.re * other.re + other.im * other.im
        if (denom < 1e-30) throw DivisionByZero(SourceRange(0, 0))
        return ComplexDouble(
            re = (re * other.re + im * other.im) / denom,
            im = (im * other.re - re * other.im) / denom
        )
    }

    fun conjugate() = ComplexDouble(re, -im)
    fun absVal(): Double = hypot(re, im)
    fun argRad(): Double = atan2(im, re)

    fun sqrtPrincipal(): ComplexDouble {
        val r = absVal()
        if (r == 0.0) return ComplexDouble(0.0, 0.0)
        val outRe = sqrt(0.5 * (r + re).coerceAtLeast(0.0))
        val outImMag = sqrt(0.5 * (r - re).coerceAtLeast(0.0))
        val outIm = if (im < 0.0) -outImMag else outImMag
        return ComplexDouble(outRe, outIm)
    }

    fun powComplex(w: ComplexDouble): ComplexDouble {
        val r = absVal()
        if (r == 0.0) {
            if (w.im == 0.0 && w.re > 0.0) return ComplexDouble(0.0, 0.0)
            if (w.im == 0.0 && w.re == 0.0) return ComplexDouble(1.0, 0.0)
            throw DivisionByZero(SourceRange(0, 0))
        }
        val lnZ = ComplexDouble(ln(r), argRad())
        val prod = w * lnZ
        val mag = exp(prod.re)
        return ComplexDouble(mag * cos(prod.im), mag * sin(prod.im))
    }

    fun sinComplex() = ComplexDouble(sin(re) * cosh(im), cos(re) * sinh(im))
    fun cosComplex() = ComplexDouble(cos(re) * cosh(im), -sin(re) * sinh(im))
    fun expComplex(): ComplexDouble {
        val eRe = exp(re)
        return ComplexDouble(eRe * cos(im), eRe * sin(im))
    }
    fun lnComplex(): ComplexDouble {
        val r = absVal()
        if (r == 0.0) throw DomainError(EngineStrings.t("Логарифм от 0 не определён", "Logarithm of 0 is undefined"), SourceRange(0, 0))
        return ComplexDouble(ln(r), argRad())
    }
}

object ComplexExpressionEngine {
    sealed interface Value {
        data class Exact(val c: ComplexRational) : Value
        data class Approx(val c: ComplexDouble) : Value

        fun asDouble(): ComplexDouble = when (this) {
            is Exact -> ComplexDouble(c.re.toDoubleChecked(), c.im.toDoubleChecked())
            is Approx -> c
        }
    }

    fun usesComplexSemantics(node: ExpressionNode): Boolean = when (node) {
        is Constant -> node.name.equals("i", ignoreCase = true)
        is GroupExpression -> usesComplexSemantics(node.expression)
        is UnaryExpression -> usesComplexSemantics(node.operand)
        is PostfixExpression -> usesComplexSemantics(node.operand)
        is BinaryExpression -> usesComplexSemantics(node.left) || usesComplexSemantics(node.right)
        is FunctionCall -> node.name in setOf("conj", "arg", "polar") || node.arguments.any(::usesComplexSemantics)
        else -> false
    }

    fun isCanonicalAlgebraicLiteral(node: ExpressionNode): Boolean {
        val unwrapped = unwrapGroup(node)
        fun isRealAtom(n: ExpressionNode): Boolean = when (val u = unwrapGroup(n)) {
            is NumberLiteral -> true
            is UnaryExpression -> u.operator in setOf(UnaryOperator.PLUS, UnaryOperator.MINUS) && isRealAtom(u.operand)
            is BinaryExpression -> u.operator == BinaryOperator.DIVIDE && isRealAtom(u.left) && isRealAtom(u.right)
            else -> false
        }
        fun isImagAtom(n: ExpressionNode): Boolean = when (val u = unwrapGroup(n)) {
            is Constant -> u.name.equals("i", ignoreCase = true)
            is UnaryExpression -> u.operator in setOf(UnaryOperator.PLUS, UnaryOperator.MINUS) && isImagAtom(u.operand)
            is BinaryExpression -> u.operator == BinaryOperator.MULTIPLY &&
                ((isRealAtom(u.left) && isImagAtom(u.right)) || (isImagAtom(u.left) && isRealAtom(u.right)))
            else -> false
        }
        return when (unwrapped) {
            is BinaryExpression -> unwrapped.operator in setOf(BinaryOperator.ADD, BinaryOperator.SUBTRACT) &&
                ((isRealAtom(unwrapped.left) && isImagAtom(unwrapped.right)) ||
                    (isImagAtom(unwrapped.left) && isRealAtom(unwrapped.right)))
            else -> isImagAtom(unwrapped)
        }
    }

    private fun unwrapGroup(node: ExpressionNode): ExpressionNode =
        if (node is GroupExpression) unwrapGroup(node.expression) else node

    fun evaluate(tree: ExpressionNode, angleMode: AngleMode = AngleMode.DEG, precision: Int = 6): MathResult = try {
        val canonicalLiteral = isCanonicalAlgebraicLiteral(tree)
        when (val result = eval(tree, angleMode)) {
            is Value.Exact -> {
                val c = result.c
                if (c.im == Rational.ZERO) {
                    MathResult.ExactScalar(c.re.toString())
                } else {
                    val modSq = c.modulusSquared()
                    val exactMod = Factorizer.exactSquareRoot(modSq)
                    val modStr = exactMod?.toString()
                        ?: RadicalMath.simplifySquareRootOfRational(modSq, allowImaginary = false).format()
                    val reD = c.re.toDoubleChecked()
                    val imD = c.im.toDoubleChecked()
                    val prec = precision.coerceAtMost(4)
                    val algStr = c.format()
                    val polarStr = formatPolar(reD, imD, angleMode, prec)
                    val conjStr = c.conjugate().format()
                    val expStr = formatExponential(reD, imD, prec)
                    MathResult.ComplexResult(
                        algebraic = algStr,
                        modulus = modStr,
                        polar = polarStr,
                        conjugate = conjStr,
                        exponential = expStr,
                        preferPolarPrimary = canonicalLiteral,
                        steps = buildComplexSteps(
                            algStr = algStr,
                            reLabel = formatRationalParen(c.re),
                            imLabel = formatRationalParen(c.im),
                            reArg = c.re.toString().replace('-', '−'),
                            imArg = c.im.toString().replace('-', '−'),
                            modStr = modStr,
                            reD = reD,
                            imD = imD,
                            angleMode = angleMode,
                            prec = prec,
                            polarStr = polarStr,
                            conjStr = conjStr,
                            expStr = expStr
                        )
                    )
                }
            }
            is Value.Approx -> {
                val c = cleanNearZero(result.c)
                if (abs(c.im) < 1e-11) {
                    MathResult.ApproximateScalar(
                        c.re,
                        NumericExpressionEngine.formatApproximation(c.re, precision),
                        precision
                    )
                } else {
                    val r = c.absVal()
                    val modStr = NumericExpressionEngine.formatApproximation(r, precision.coerceAtMost(6))
                    val prec = precision.coerceAtMost(4)
                    val algStr = formatApproxComplex(c, precision)
                    val polarStr = formatPolar(c.re, c.im, angleMode, prec)
                    val conjStr = formatApproxComplex(c.conjugate(), precision)
                    val expStr = formatExponential(c.re, c.im, prec)
                    val reFormatted = formatNum(c.re, prec)
                    val imFormatted = formatNum(c.im, prec)
                    MathResult.ComplexResult(
                        algebraic = algStr,
                        modulus = modStr,
                        polar = polarStr,
                        conjugate = conjStr,
                        exponential = expStr,
                        preferPolarPrimary = canonicalLiteral,
                        steps = buildComplexSteps(
                            algStr = algStr,
                            reLabel = if (c.re < 0) "($reFormatted)" else reFormatted,
                            imLabel = if (c.im < 0) "($imFormatted)" else imFormatted,
                            reArg = reFormatted,
                            imArg = imFormatted,
                            modStr = modStr,
                            reD = c.re,
                            imD = c.im,
                            angleMode = angleMode,
                            prec = prec,
                            polarStr = polarStr,
                            conjStr = conjStr,
                            expStr = expStr
                        )
                    )
                }
            }
        }
    } catch (error: MathEngineError) {
        MathResult.Failure(
            error.message ?: EngineStrings.t("Ошибка комплексного вычисления", "Complex calculation error"),
            error.sourceRange?.start,
            error.sourceRange
        )
    }

    private fun eval(node: ExpressionNode, angleMode: AngleMode): Value = when (node) {
        is NumberLiteral -> Value.Exact(ComplexRational(node.value, Rational.ZERO))
        is Constant -> when (node.name.lowercase()) {
            "i" -> Value.Exact(ComplexRational.I)
            "pi", "π" -> Value.Approx(ComplexDouble(PI, 0.0))
            "e" -> Value.Approx(ComplexDouble(kotlin.math.E, 0.0))
            else -> throw UnsupportedOperation(
                EngineStrings.t(
                    "Переменная «${node.name}» не поддерживается в численном режиме",
                    "Variable \"${node.name}\" is not supported in numeric mode"
                ),
                node.sourceRange
            )
        }
        is GroupExpression -> eval(node.expression, angleMode)
        is UnaryExpression -> {
            val v = eval(node.operand, angleMode)
            when (node.operator) {
                UnaryOperator.PLUS -> v
                UnaryOperator.MINUS -> when (v) {
                    is Value.Exact -> Value.Exact(-v.c)
                    is Value.Approx -> Value.Approx(-v.c)
                }
                UnaryOperator.SQUARE_ROOT -> complexSqrt(v)
            }
        }
        is BinaryExpression -> {
            val l = eval(node.left, angleMode)
            val r = eval(node.right, angleMode)
            when (node.operator) {
                BinaryOperator.ADD -> if (l is Value.Exact && r is Value.Exact) Value.Exact(l.c + r.c)
                else Value.Approx(l.asDouble() + r.asDouble())
                BinaryOperator.SUBTRACT -> if (l is Value.Exact && r is Value.Exact) Value.Exact(l.c - r.c)
                else Value.Approx(l.asDouble() - r.asDouble())
                BinaryOperator.MULTIPLY -> if (l is Value.Exact && r is Value.Exact) Value.Exact(l.c * r.c)
                else Value.Approx(l.asDouble() * r.asDouble())
                BinaryOperator.DIVIDE -> if (l is Value.Exact && r is Value.Exact) Value.Exact(l.c / r.c)
                else Value.Approx(l.asDouble() / r.asDouble())
                BinaryOperator.POWER -> {
                    if (l is Value.Exact && r is Value.Exact && r.c.im == Rational.ZERO && r.c.re.isInteger() && abs(r.c.re.numerator.toLong()) <= 20L) {
                        Value.Exact(l.c.pow(r.c.re.numerator.toInt()))
                    } else {
                        Value.Approx(l.asDouble().powComplex(r.asDouble()))
                    }
                }
            }
        }
        is PostfixExpression -> {
            val v = eval(node.operand, angleMode)
            when (node.operator) {
                PostfixOperator.PERCENT -> {
                    if (v is Value.Exact) Value.Exact(v.c / ComplexRational(Rational.of(100), Rational.ZERO))
                    else Value.Approx(v.asDouble() / ComplexDouble(100.0, 0.0))
                }
                PostfixOperator.DEGREE -> {
                    val f = angleMode.degreeToCurrentFactor()
                    if (f == 1.0) v else Value.Approx(v.asDouble() * ComplexDouble(f, 0.0))
                }
                PostfixOperator.FACTORIAL -> {
                    throw DomainError(
                        EngineStrings.t("Факториал определён только для целых чисел ≥ 0", "Factorial is defined only for integers ≥ 0"),
                        node.sourceRange
                    )
                }
            }
        }
        is FunctionCall -> evalFunc(node, angleMode)
    }

    private fun evalFunc(node: FunctionCall, angleMode: AngleMode): Value {
        val args = node.arguments.map { eval(it, angleMode) }
        val a0 = args.firstOrNull() ?: throw DomainError(
            EngineStrings.t("Недостаточно аргументов", "Not enough arguments"),
            node.sourceRange
        )
        return when (node.name) {
            "sqrt" -> complexSqrt(a0)
            "abs" -> {
                if (a0 is Value.Exact) {
                    val modSq = a0.c.modulusSquared()
                    val exact = Factorizer.exactSquareRoot(modSq)
                    if (exact != null) return Value.Exact(ComplexRational(exact, Rational.ZERO))
                }
                Value.Approx(ComplexDouble(a0.asDouble().absVal(), 0.0))
            }
            "conj" -> when (a0) {
                is Value.Exact -> Value.Exact(a0.c.conjugate())
                is Value.Approx -> Value.Approx(a0.c.conjugate())
            }
            "polar" -> {
                if (args.size != 2) throw DomainError(
                    EngineStrings.t("Оператор ∠ принимает 2 операнда", "Operator ∠ takes 2 operands"),
                    node.sourceRange
                )
                val mag = a0.asDouble()
                val ang = args[1].asDouble()
                if (abs(mag.im) > 1e-11 || abs(ang.im) > 1e-11) {
                    throw DomainError(
                        EngineStrings.t("Модуль и угол в r ∠ φ должны быть вещественными", "Modulus and angle in r ∠ φ must be real"),
                        node.sourceRange
                    )
                }
                val r = mag.re
                val degOrRad = ang.re
                val phiRad = angleMode.toRadians(degOrRad)
                val c = kotlin.math.cos(phiRad).let { if (abs(it) < 1e-12) 0.0 else it }
                val s = kotlin.math.sin(phiRad).let { if (abs(it) < 1e-12) 0.0 else it }
                val re = (r * c).let { if (abs(it) < 1e-12) 0.0 else it }
                val im = (r * s).let { if (abs(it) < 1e-12) 0.0 else it }
                if (a0 is Value.Exact && a0.c.im == Rational.ZERO && (abs(c) < 1e-12 || abs(abs(c) - 1.0) < 1e-12) &&
                    (abs(s) < 1e-12 || abs(abs(s) - 1.0) < 1e-12)
                ) {
                    val reRat = if (abs(c) < 1e-12) Rational.ZERO else if (c > 0) a0.c.re else -a0.c.re
                    val imRat = if (abs(s) < 1e-12) Rational.ZERO else if (s > 0) a0.c.re else -a0.c.re
                    Value.Exact(ComplexRational(reRat, imRat))
                } else {
                    Value.Approx(ComplexDouble(re, im))
                }
            }
            "arg" -> {
                val rad = a0.asDouble().argRad()
                val out = angleMode.fromRadians(rad)
                Value.Approx(ComplexDouble(out, 0.0))
            }
            "sin" -> Value.Approx(a0.asDouble().sinComplex())
            "cos" -> Value.Approx(a0.asDouble().cosComplex())
            "tan" -> {
                val d = a0.asDouble()
                Value.Approx(d.sinComplex() / d.cosComplex())
            }
            "exp" -> Value.Approx(a0.asDouble().expComplex())
            "ln" -> Value.Approx(a0.asDouble().lnComplex())
            "log", "log10" -> if (args.size == 2) {
                Value.Approx(args[1].asDouble().lnComplex() / args[0].asDouble().lnComplex())
            } else {
                Value.Approx(a0.asDouble().lnComplex() / ComplexDouble(ln(10.0), 0.0))
            }
            else -> throw UnsupportedOperation(
                EngineStrings.t(
                    "Функция «${node.name}» не поддерживается для комплексных чисел",
                    "Function \"${node.name}\" is not supported for complex numbers"
                ),
                node.sourceRange
            )
        }
    }

    private fun complexSqrt(v: Value): Value {
        if (v is Value.Exact && v.c.im == Rational.ZERO) {
            val r = v.c.re
            val exact = Factorizer.exactSquareRoot(r.abs())
            if (exact != null) {
                return if (r.numerator.signum() >= 0) {
                    Value.Exact(ComplexRational(exact, Rational.ZERO))
                } else {
                    Value.Exact(ComplexRational(Rational.ZERO, exact))
                }
            }
        }
        return Value.Approx(v.asDouble().sqrtPrincipal())
    }

    fun formatExponential(re: Double, im: Double, decimals: Int = 4): String {
        val rStr = formatNum(hypot(re, im), decimals)
        val phiStr = formatNum(atan2(im, re), decimals)
        return "$rStr·e${toUnicodeSuperscript("${phiStr}i")}"
    }

    private fun toUnicodeSuperscript(raw: String): String = buildString(raw.length) {
        for (ch in raw) {
            append(
                when (ch) {
                    '0' -> '⁰'
                    '1' -> '¹'
                    '2' -> '²'
                    '3' -> '³'
                    '4' -> '⁴'
                    '5' -> '⁵'
                    '6' -> '⁶'
                    '7' -> '⁷'
                    '8' -> '⁸'
                    '9' -> '⁹'
                    '+', ' ' -> '⁺'
                    '-', '−' -> '⁻'
                    '.', ',' -> '·'
                    'i' -> 'ⁱ'
                    else -> ch
                }
            )
        }
    }

    fun formatPolar(re: Double, im: Double, angleMode: AngleMode, decimals: Int = 2): String {
        val r = hypot(re, im)
        val rawAngle = atan2(im, re)
        val angle = angleMode.fromRadians(rawAngle)
        val rStr = formatNum(r, decimals)
        val aStr = formatNum(angle, decimals)
        val unit = angleMode.unitSuffix()
        return "$rStr ∠ $aStr$unit"
    }

    private fun formatApproxComplex(c: ComplexDouble, precision: Int): String {
        val reClean = if (abs(c.re) < 1e-11) 0.0 else c.re
        val imClean = if (abs(c.im) < 1e-11) 0.0 else c.im
        if (imClean == 0.0) return formatNum(reClean, precision)
        val imAbs = formatNum(abs(imClean), precision)
        val imPart = if (abs(abs(imClean) - 1.0) < 1e-10) "i" else "${imAbs}i"
        if (reClean == 0.0) return if (imClean < 0) "−$imPart" else imPart
        val reStr = formatNum(reClean, precision)
        val sign = if (imClean < 0) " − " else " + "
        return "$reStr$sign$imPart"
    }

    private fun formatNum(value: Double, precision: Int): String =
        NumericExpressionEngine.formatApproximation(value, precision).replace('-', '−')

    private fun formatRationalParen(r: Rational): String {
        val text = r.toString().replace('-', '−')
        return if (r.numerator.signum() < 0 || !r.isInteger()) "($text)" else text
    }

    private fun buildComplexSteps(
        algStr: String,
        reLabel: String,
        imLabel: String,
        reArg: String,
        imArg: String,
        modStr: String,
        reD: Double,
        imD: Double,
        angleMode: AngleMode,
        prec: Int,
        polarStr: String,
        conjStr: String,
        expStr: String
    ): List<SolutionStep> {
        val rawAngle = atan2(imD, reD)
        val angleVal = angleMode.fromRadians(rawAngle)
        val unit = angleMode.unitSuffix()
        val angleStr = "${formatNum(angleVal, prec)}$unit"
        return listOf(
            SolutionStep(EngineStrings.t("Алгебраическая форма", "Algebraic form"), "z = $algStr"),
            SolutionStep(EngineStrings.t("Модуль", "Modulus"), "|z| = √($reLabel² + $imLabel²) = $modStr"),
            SolutionStep(EngineStrings.t("Аргумент", "Argument"), "φ = atan2($imArg; $reArg) = $angleStr"),
            SolutionStep(EngineStrings.t("Тригонометрическая форма", "Polar form"), "z = $polarStr"),
            SolutionStep(EngineStrings.t("Сопряжённое и показательная форма", "Conjugate and exponential form"), "z̄ = $conjStr;  $expStr")
        )
    }

    private fun cleanNearZero(c: ComplexDouble): ComplexDouble = ComplexDouble(
        re = if (abs(c.re) < 1e-12) 0.0 else c.re,
        im = if (abs(c.im) < 1e-12) 0.0 else c.im
    )
}
