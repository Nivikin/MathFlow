package com.mathflow.app.engine

import java.math.BigInteger
import kotlin.math.abs
import kotlin.math.sqrt

data class SimplifiedRadical(val coefficient: BigInteger, val radicand: BigInteger)

data class RationalSquareRootForm(
    val coefficient: Rational,
    val radicand: BigInteger,
    val imaginary: Boolean
) {
    val isRational: Boolean get() = !imaginary && radicand == BigInteger.ONE || radicand == BigInteger.ZERO

    fun toDoubleApprox(): Double {
        val c = coefficient.toDoubleChecked()
        val r = sqrt(radicand.toDouble())
        return c * r
    }

    fun format(includeSign: Boolean = true): String {
        if (radicand == BigInteger.ZERO || coefficient == Rational.ZERO) return "0"
        val neg = coefficient.numerator.signum() < 0
        val absCoeff = coefficient.abs()
        val signPrefix = when {
            !includeSign -> ""
            neg -> "−"
            else -> ""
        }
        val num = absCoeff.numerator
        val den = absCoeff.denominator
        if (radicand == BigInteger.ONE) {
            return if (imaginary) {
                val body = when {
                    absCoeff == Rational.ONE -> "i"
                    den == BigInteger.ONE -> "${num}i"
                    else -> "(${num}i)/$den"
                }
                "$signPrefix$body"
            } else {
                if (neg && includeSign) "−$absCoeff" else absCoeff.toString()
            }
        }
        val radPart = if (imaginary) "i√$radicand" else "√$radicand"
        val body = when {
            num == BigInteger.ONE && den == BigInteger.ONE -> radPart
            den == BigInteger.ONE -> "$num$radPart"
            num == BigInteger.ONE -> "$radPart/$den"
            else -> "($num$radPart)/$den"
        }
        return "$signPrefix$body"
    }
}

object RadicalMath {
    private const val MAX_TRIAL_FACTOR = 100_000L

    fun simplifyIntegerSquareRoot(value: BigInteger): SimplifiedRadical {
        require(value.signum() >= 0) { "Radicand must be non-negative" }
        if (value == BigInteger.ZERO) return SimplifiedRadical(BigInteger.ZERO, BigInteger.ZERO)
        if (value == BigInteger.ONE) return SimplifiedRadical(BigInteger.ONE, BigInteger.ONE)

        val exact = Rational.integerSquareRoot(value)
        if (exact.multiply(exact) == value) return SimplifiedRadical(exact, BigInteger.ONE)

        var factor = BigInteger.ONE
        var remainder = value

        val four = BigInteger.valueOf(4)
        val two = BigInteger.valueOf(2)
        while (remainder.mod(four) == BigInteger.ZERO) {
            factor = factor.multiply(two)
            remainder = remainder.divide(four)
        }

        var d = 3L
        while (d <= MAX_TRIAL_FACTOR) {
            val dBig = BigInteger.valueOf(d)
            val dSq = dBig.multiply(dBig)
            if (dSq > remainder) break
            while (remainder.mod(dSq) == BigInteger.ZERO) {
                factor = factor.multiply(dBig)
                remainder = remainder.divide(dSq)
            }
            d += 2L
        }
        return SimplifiedRadical(factor, remainder)
    }

    fun simplifySquareRootOfRational(value: Rational, allowImaginary: Boolean = true): RationalSquareRootForm {
        val imaginary = value.numerator.signum() < 0
        require(!imaginary || allowImaginary) { "Square root of negative rational" }
        val absVal = value.abs()
        if (absVal == Rational.ZERO) return RationalSquareRootForm(Rational.ZERO, BigInteger.ZERO, imaginary = false)
        // sqrt(p/q) = sqrt(p * q) / q
        val pq = absVal.numerator.multiply(absVal.denominator)
        val simplified = simplifyIntegerSquareRoot(pq)
        val coeff = Rational.of(simplified.coefficient, absVal.denominator)
        return RationalSquareRootForm(coeff, simplified.radicand, imaginary)
    }

    fun formatConjugateQuadratic(
        rationalPart: Rational,
        radicalForm: RationalSquareRootForm
    ): String {
        val radicalAbs = radicalForm.copy(coefficient = radicalForm.coefficient.abs())
        val radText = radicalAbs.format(includeSign = false)
        return if (rationalPart == Rational.ZERO) {
            "±$radText"
        } else {
            val pText = rationalPart.toString().replace('-', '−')
            "$pText ± $radText"
        }
    }

    fun formatShiftedRadical(
        rationalPart: Rational,
        coeff: Rational,
        radicand: BigInteger,
        imaginary: Boolean
    ): String {
        if (radicand == BigInteger.ZERO || coeff == Rational.ZERO) {
            return rationalPart.toString().replace('-', '−')
        }
        if (radicand == BigInteger.ONE && !imaginary) {
            return (rationalPart + coeff).toString().replace('-', '−')
        }
        val radForm = RationalSquareRootForm(coeff, radicand, imaginary)
        if (rationalPart == Rational.ZERO) return radForm.format(includeSign = true)
        val negCoeff = coeff.numerator.signum() < 0
        val pText = rationalPart.toString().replace('-', '−')
        val absRad = radForm.copy(coefficient = coeff.abs()).format(includeSign = false)
        return if (negCoeff) "$pText − $absRad" else "$pText + $absRad"
    }

    fun simplifySquareRootToAst(value: Rational): SymbolicExpression? {
        if (value.numerator.signum() < 0) return null
        val simplified = simplifySquareRootOfRational(value, allowImaginary = false)
        if (simplified.radicand == BigInteger.ZERO) return SymbolicExpression.Number(Rational.ZERO)
        if (simplified.radicand == BigInteger.ONE) return SymbolicExpression.Number(simplified.coefficient)

        val sqrtNode = SymbolicExpression.Unary(
            UnaryOperator.SQUARE_ROOT,
            SymbolicExpression.Number(Rational.of(simplified.radicand, BigInteger.ONE))
        )
        val num = simplified.coefficient.numerator
        val den = simplified.coefficient.denominator
        val numeratorExpr = if (num == BigInteger.ONE) {
            sqrtNode
        } else {
            SymbolicExpression.Binary(
                BinaryOperator.MULTIPLY,
                SymbolicExpression.Number(Rational.of(num, BigInteger.ONE)),
                sqrtNode
            )
        }
        return if (den == BigInteger.ONE) {
            numeratorExpr
        } else {
            SymbolicExpression.Binary(
                BinaryOperator.DIVIDE,
                numeratorExpr,
                SymbolicExpression.Number(Rational.of(den, BigInteger.ONE))
            )
        }
    }

    fun exactIntegerNthRoot(value: BigInteger, n: Int): BigInteger? {
        if (n <= 0) return null
        if (n == 1) return value
        if (value == BigInteger.ZERO || value == BigInteger.ONE) return value
        if (value.signum() < 0 && n % 2 == 0) return null
        val negative = value.signum() < 0
        val absVal = value.abs()
        var low = BigInteger.ONE
        var high = BigInteger.ONE.shiftLeft((absVal.bitLength() + n - 1) / n)
        while (low <= high) {
            val mid = low.add(high).shiftRight(1)
            val pow = mid.pow(n)
            val cmp = pow.compareTo(absVal)
            when {
                cmp == 0 -> return if (negative) mid.negate() else mid
                cmp < 0 -> low = mid.add(BigInteger.ONE)
                else -> high = mid.subtract(BigInteger.ONE)
            }
        }
        return null
    }

    fun exactRationalLog(base: Rational, arg: Rational): Rational? {
        if (base <= Rational.ZERO || base == Rational.ONE || arg <= Rational.ZERO) return null
        if (arg == Rational.ONE) return Rational.ZERO
        // Check small integer powers base^k = arg or base^(-k) = arg
        val maxExp = 20
        var power = Rational.ONE
        for (k in 1..maxExp) {
            power = runCatching { power * base }.getOrNull() ?: break
            if (power == arg) return Rational.of(k.toLong())
            if (power.inverseOrNull() == arg) return Rational.of((-k).toLong())
        }
        // Check fractional powers like 4^(3/2) = 8 -> b^p == a^q for small q in 2..6
        for (q in 2..6) {
            val argQ = runCatching { arg.pow(q) }.getOrNull() ?: continue
            var bPow = Rational.ONE
            for (p in 1..12) {
                bPow = runCatching { bPow * base }.getOrNull() ?: break
                if (bPow == argQ) return Rational.of(BigInteger.valueOf(p.toLong()), BigInteger.valueOf(q.toLong()))
                if (bPow.inverseOrNull() == argQ) return Rational.of(BigInteger.valueOf((-p).toLong()), BigInteger.valueOf(q.toLong()))
            }
        }
        return null
    }

    private fun Rational.inverseOrNull(): Rational? =
        if (numerator.signum() == 0) null else Rational.of(denominator, numerator)

    fun exactRationalPower(base: Rational, exp: Rational): Rational? {
        if (exp.isInteger()) {
            val n = exp.numerator.toIntOrNullSafe() ?: return null
            if (abs(n) > 20) return null
            return runCatching { base.pow(n) }.getOrNull()
        }
        val den = exp.denominator.toIntOrNullSafe() ?: return null
        val num = exp.numerator.toIntOrNullSafe() ?: return null
        if (den !in 2..12 || abs(num) > 12) return null
        val rootNum = exactIntegerNthRoot(base.numerator, den) ?: return null
        val rootDen = exactIntegerNthRoot(base.denominator, den) ?: return null
        val rooted = Rational.of(rootNum, rootDen)
        return runCatching { rooted.pow(num) }.getOrNull()
    }

    private fun BigInteger.toIntOrNullSafe(): Int? =
        if (bitLength() < 31) toInt() else null
}
