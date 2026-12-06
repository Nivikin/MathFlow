package com.mathflow.app.engine

import java.math.BigDecimal
import java.math.BigInteger
import java.math.RoundingMode
import java.text.DecimalFormatSymbols

/** Supplementary decimal form; the Rational string remains the primary exact result. */
object RationalDisplay {
    fun decimalFor(
        exact: String,
        decimalSeparator: Char = DecimalFormatSymbols.getInstance().decimalSeparator,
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
        val finite = rest == BigInteger.ONE
        val capPrecision = precision.coerceIn(1, 10)
        val scale = maxOf(twos, fives).coerceAtMost(10)
        val exactFinite = finite && scale <= capPrecision
        val rounding = if (exactFinite) RoundingMode.UNNECESSARY else RoundingMode.HALF_UP
        val targetScale = if (exactFinite) scale else capPrecision
        val value = try {
            BigDecimal(rational.numerator).divide(BigDecimal(rational.denominator), targetScale, rounding)
                .stripTrailingZeros().toPlainString()
        } catch (_: ArithmeticException) {
            BigDecimal(rational.numerator).divide(BigDecimal(rational.denominator), capPrecision, RoundingMode.HALF_UP)
                .stripTrailingZeros().toPlainString()
        }
        val localized = if (decimalSeparator == '.') value else value.replace('.', decimalSeparator)
        return if (exactFinite) localized else "≈ $localized…"
    }

    /** Clean decimal form without '≈' or '…' for primary calculator answer display. */
    fun cleanDecimalFor(
        exact: String,
        decimalSeparator: Char = DecimalFormatSymbols.getInstance().decimalSeparator,
        precision: Int = 6
    ): String? = decimalFor(exact, decimalSeparator, precision)
        ?.removePrefix("≈ ")
        ?.removeSuffix("…")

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

    private fun parse(text: String): Rational? = try {
        val parts = text.trim().split('/')
        when (parts.size) {
            1 -> Rational.fromDecimalLiteral(parts.single())
            2 -> Rational.of(parts[0].trim().toBigInteger(), parts[1].trim().toBigInteger())
            else -> null
        }
    } catch (_: Exception) { null }
}
