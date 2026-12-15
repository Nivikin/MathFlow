package com.mathflow.app.engine

import java.math.BigDecimal
import java.math.BigInteger
import java.math.MathContext
import java.math.RoundingMode

/** An exact, normalized rational number with bounded intermediate complexity. */
class Rational private constructor(
    val numerator: BigInteger,
    val denominator: BigInteger
) : Comparable<Rational> {
    init {
        check(denominator.signum() > 0)
        check(numerator.abs().bitLength() <= MAX_COMPONENT_BITS)
        check(denominator.bitLength() <= MAX_COMPONENT_BITS)
    }

    operator fun unaryMinus(): Rational = of(numerator.negate(), denominator)
    fun abs(): Rational = if (numerator.signum() < 0) -this else this

    operator fun plus(other: Rational): Rational {
        val common = denominator.gcd(other.denominator)
        val leftScale = other.denominator.divide(common)
        val rightScale = denominator.divide(common)
        return of(numerator.multiply(leftScale).add(other.numerator.multiply(rightScale)), denominator.multiply(leftScale))
    }

    operator fun minus(other: Rational): Rational = this + -other

    operator fun times(other: Rational): Rational {
        val leftCancel = numerator.abs().gcd(other.denominator)
        val rightCancel = other.numerator.abs().gcd(denominator)
        return of(
            numerator.divide(leftCancel).multiply(other.numerator.divide(rightCancel)),
            denominator.divide(rightCancel).multiply(other.denominator.divide(leftCancel))
        )
    }

    operator fun div(other: Rational): Rational {
        if (other.numerator.signum() == 0) throw DivisionByZero(SourceRange(0, 0))
        return of(numerator.multiply(other.denominator), denominator.multiply(other.numerator))
    }

    fun pow(exponent: Int): Rational {
        if (exponent == 0) return ONE
        if (exponent !in -MAX_POWER..MAX_POWER) throw ExpressionTooComplex(EngineStrings.t("Показатель степени превышает предел $MAX_POWER", "Exponent exceeds the limit of $MAX_POWER"))
        if (exponent < 0 && numerator.signum() == 0) throw DivisionByZero(SourceRange(0, 0))
        val power = kotlin.math.abs(exponent)
        checkPowerSize(numerator, power)
        checkPowerSize(denominator, power)
        val poweredNumerator = numerator.pow(power)
        val poweredDenominator = denominator.pow(power)
        return if (exponent < 0) of(poweredDenominator, poweredNumerator) else of(poweredNumerator, poweredDenominator)
    }

    fun floor(): Rational = of(integral(RoundingMode.FLOOR), BigInteger.ONE)
    fun ceil(): Rational = of(integral(RoundingMode.CEILING), BigInteger.ONE)
    fun roundHalfEven(): Rational = of(toBigDecimal(0, RoundingMode.HALF_EVEN).toBigIntegerExact(), BigInteger.ONE)
    fun isInteger(): Boolean = denominator == BigInteger.ONE

    fun toDoubleChecked(): Double {
        val result = BigDecimal(numerator).divide(BigDecimal(denominator), MathContext.DECIMAL64).toDouble()
        if (!result.isFinite()) throw NumericOverflow(EngineStrings.t("Число нельзя представить конечным приближением", "Number cannot be represented as a finite approximation"))
        if (numerator.signum() != 0 && result == 0.0) throw NumericOverflow(EngineStrings.t("Число слишком мало для конечного приближения", "Number is too small for a finite approximation"))
        return result
    }

    fun toBigDecimal(scale: Int, roundingMode: RoundingMode): BigDecimal =
        BigDecimal(numerator).divide(BigDecimal(denominator), scale, roundingMode)

    override fun compareTo(other: Rational): Int =
        numerator.multiply(other.denominator).compareTo(other.numerator.multiply(denominator))

    override fun equals(other: Any?): Boolean =
        other is Rational && numerator == other.numerator && denominator == other.denominator

    override fun hashCode(): Int = 31 * numerator.hashCode() + denominator.hashCode()

    override fun toString(): String = if (denominator == BigInteger.ONE) numerator.toString() else "$numerator/$denominator"

    private fun integral(roundingMode: RoundingMode): BigInteger = toBigDecimal(0, roundingMode).toBigIntegerExact()

    companion object {
        const val MAX_COMPONENT_BITS = 10_000
        const val MAX_POWER = 1000
        private val TEN = BigInteger.TEN
        val ZERO: Rational = Rational(BigInteger.ZERO, BigInteger.ONE)
        val ONE: Rational = Rational(BigInteger.ONE, BigInteger.ONE)

        fun of(numerator: BigInteger, denominator: BigInteger = BigInteger.ONE): Rational {
            if (denominator.signum() == 0) throw DivisionByZero(SourceRange(0, 0))
            if (numerator.signum() == 0) return ZERO
            val sign = if (denominator.signum() < 0) BigInteger.valueOf(-1) else BigInteger.ONE
            val positiveDenominator = denominator.abs()
            val divisor = numerator.abs().gcd(positiveDenominator)
            val normalizedNumerator = numerator.divide(divisor).multiply(sign)
            val normalizedDenominator = positiveDenominator.divide(divisor)
            ensureSize(normalizedNumerator, normalizedDenominator)
            return Rational(normalizedNumerator, normalizedDenominator)
        }

        fun of(value: Long): Rational = of(BigInteger.valueOf(value))

        fun integerSquareRoot(value: BigInteger, budget: CalculationBudget? = CalculationBudgetScope.currentOrNull()): BigInteger {
            require(value.signum() >= 0)
            if (value <= BigInteger.ONE) return value
            if (value.bitLength() > MAX_COMPONENT_BITS) {
                throw NumericOverflow(EngineStrings.t("Слишком большое число для точного корня", "Number is too large for an exact root"))
            }
            var estimate = BigInteger.ONE.shiftLeft((value.bitLength() + 1) / 2)
            while (true) {
                budget?.check()
                val next = estimate.add(value.divide(estimate)).shiftRight(1)
                if (next >= estimate) return estimate
                estimate = next
            }
        }

        fun fromDecimalLiteral(literal: String): Rational {
            val normalized = literal.replace(',', '.').replace('−', '-')
            val eIndex = normalized.indexOfFirst { it == 'e' || it == 'E' }
            val mantissa = if (eIndex < 0) normalized else normalized.substring(0, eIndex)
            val exponent = if (eIndex < 0) 0 else normalized.substring(eIndex + 1).toIntOrNull()
                ?: throw NumericOverflow(EngineStrings.t("Некорректный показатель числа", "Invalid number exponent"))
            if (kotlin.math.abs(exponent) > MAX_POWER) throw ExpressionTooComplex(EngineStrings.t("Показатель числа превышает предел $MAX_POWER", "Number exponent exceeds the limit of $MAX_POWER"))

            val point = mantissa.indexOf('.')
            val fractionalDigits = if (point < 0) 0 else mantissa.length - point - 1
            val digits = mantissa.replace(".", "")
            if (digits.isEmpty() || digits.any { it !in '0'..'9' }) throw NumericOverflow(EngineStrings.t("Некорректное число", "Invalid number"))
            val unscaled = digits.toBigIntegerOrNull() ?: throw NumericOverflow(EngineStrings.t("Некорректное число", "Invalid number"))
            val scale = fractionalDigits - exponent
            // Guard against BigInteger allocation explosion before calling TEN.pow
            if (kotlin.math.abs(scale) > 3000) {
                throw NumericOverflow(EngineStrings.t("Число превышает допустимую точность", "Number exceeds supported precision"))
            }
            if (scale >= 0) return of(unscaled, TEN.pow(scale))
            return of(unscaled.multiply(TEN.pow(-scale)))
        }

        private fun checkPowerSize(value: BigInteger, exponent: Int) {
            val bits = value.abs().bitLength()
            if (bits > 1 && bits.toLong() * exponent > MAX_COMPONENT_BITS) {
                throw NumericOverflow(EngineStrings.t("Результат степени превышает ограничение точности", "Power result exceeds precision limit"))
            }
        }

        private fun ensureSize(numerator: BigInteger, denominator: BigInteger) {
            if (numerator.abs().bitLength() > MAX_COMPONENT_BITS || denominator.bitLength() > MAX_COMPONENT_BITS) {
                throw NumericOverflow(EngineStrings.t("Рациональное число превышает ограничение ${MAX_COMPONENT_BITS} бит", "Rational number exceeds the ${MAX_COMPONENT_BITS}-bit limit"))
            }
        }
    }
}
