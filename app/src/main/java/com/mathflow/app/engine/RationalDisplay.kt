package com.mathflow.app.engine

import java.math.BigDecimal
import java.math.BigInteger
import java.math.RoundingMode

/** Supplementary decimal formatting with exact periodic detection and honest approximation markers. */
object RationalDisplay {
    private const val MAX_PERIOD_LENGTH = 6
    private const val MAX_PREPERIOD_LENGTH = 6

    fun decimalFor(
        exact: String,
        decimalSeparator: Char = ',',
        precision: Int = 6
    ): String? {
        val rational = parse(exact) ?: return null
        if (rational.isInteger()) return null
        val denominator = rational.denominator
        var rest = denominator
        var twos = 0
        var fives = 0
        val two = BigInteger.valueOf(2)
        val five = BigInteger.valueOf(5)
        while (rest.mod(two) == BigInteger.ZERO) { rest = rest.divide(two); twos++ }
        while (rest.mod(five) == BigInteger.ZERO) { rest = rest.divide(five); fives++ }

        val capPrecision = precision.coerceIn(1, 10)
        val preperiodLen = maxOf(twos, fives)
        if (rest == BigInteger.ONE && preperiodLen <= capPrecision) {
            val value = BigDecimal(rational.numerator)
                .divide(BigDecimal(rational.denominator), preperiodLen, RoundingMode.UNNECESSARY)
                .stripTrailingZeros()
                .toPlainString()
            return localizeNumber(value, decimalSeparator)
        }

        if (rest != BigInteger.ONE && preperiodLen <= MAX_PREPERIOD_LENGTH) {
            formatShortPeriodicOrNull(rational, preperiodLen, decimalSeparator)?.let { return it }
        }

        return roundedDecimalFor(exact, decimalSeparator, capPrecision)
    }

    /** Returns an approximated decimal string prefixed with "≈ " and without trailing ellipsis. */
    fun roundedDecimalFor(
        exact: String,
        decimalSeparator: Char = ',',
        precision: Int = 6
    ): String? {
        val rational = parse(exact) ?: return null
        if (rational.isInteger()) return null
        val capPrecision = precision.coerceIn(1, 10)
        val value = BigDecimal(rational.numerator)
            .divide(BigDecimal(rational.denominator), capPrecision, RoundingMode.HALF_UP)
            .stripTrailingZeros()
            .toPlainString()
        val localized = localizeNumber(value, decimalSeparator)
        return "≈ $localized"
    }

    /**
     * Backward-compatible entry point returning the same honest decimal representation
     * (exact finite decimals, short periodic decimals like 0,(3), or "≈ ..." without trailing '…').
     */
    fun cleanDecimalFor(
        exact: String,
        decimalSeparator: Char = ',',
        precision: Int = 6
    ): String? = decimalFor(exact, decimalSeparator, precision)

    /** Converts an improper fraction such as "6565/57" to "115 10/57", or null if not mixed. */
    fun mixedFractionFor(exact: String): String? {
        val rational = parse(exact) ?: return null
        if (rational.isInteger() || rational.numerator.abs() <= rational.denominator) return null
        val whole = rational.numerator / rational.denominator
        val rem = rational.numerator.abs() % rational.denominator
        if (rem == BigInteger.ZERO) return null
        return "$whole $rem/${rational.denominator}".replace('-', '−')
    }

    fun copyText(exact: String, decimal: String?): String = if (decimal == null) exact else "$exact\n$decimal"

    private fun formatShortPeriodicOrNull(
        rational: Rational,
        preperiodLen: Int,
        decimalSeparator: Char
    ): String? {
        val neg = rational.numerator.signum() < 0
        val absN = rational.numerator.abs()
        val d = rational.denominator
        if (d.bitLength() > 64) return null

        val ten = BigInteger.TEN
        val whole = absN / d
        var rem = absN % d

        val preperiod = StringBuilder(preperiodLen)
        repeat(preperiodLen) {
            rem *= ten
            preperiod.append((rem / d).toString())
            rem %= d
        }

        val cycleStartRem = rem
        val period = StringBuilder(MAX_PERIOD_LENGTH)
        var found = false
        for (len in 1..MAX_PERIOD_LENGTH) {
            rem *= ten
            period.append((rem / d).toString())
            rem %= d
            if (rem == cycleStartRem) {
                found = true
                break
            }
        }
        if (!found) return null

        val sign = if (neg) "-" else ""
        return "$sign$whole$decimalSeparator$preperiod($period)"
    }

    private fun localizeNumber(plain: String, decimalSeparator: Char): String =
        if (decimalSeparator == '.') plain else plain.replace('.', decimalSeparator)

    private fun parse(text: String): Rational? = try {
        val parts = text.trim().replace('−', '-').split('/')
        when (parts.size) {
            1 -> Rational.fromDecimalLiteral(parts.single())
            2 -> Rational.of(parts[0].trim().toBigInteger(), parts[1].trim().toBigInteger())
            else -> null
        }
    } catch (_: Exception) { null }
}
