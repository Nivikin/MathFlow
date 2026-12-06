package com.mathflow.app.engine

import java.math.BigDecimal
import java.math.BigInteger
import java.math.RoundingMode

/**
 * Formats mathematical expressions and answers for human-friendly UI display:
 * removes programmer '*' before letters/parentheses, uses typographical minus '−',
 * renders ln(abs(x)) -> ln|x|, and applies user decimal separator without altering engine representations.
 */
object MathDisplayFormatter {
    private val multBeforeVarOrParen by lazy(LazyThreadSafetyMode.NONE) {
        Regex("([0-9)a-zA-Zπ])\\s*\\*\\s*([a-zA-Zπ(√])")
    }
    private val multAfterParen by lazy(LazyThreadSafetyMode.NONE) {
        Regex("\\)\\s*\\*\\s*([0-9a-zA-Zπ(√])")
    }
    private val binaryMinus by lazy(LazyThreadSafetyMode.NONE) { Regex("\\s-\\s") }
    private val leadingOrAfterParenMinus by lazy(LazyThreadSafetyMode.NONE) {
        Regex("(^|[(,=;\\s])-(?=[0-9a-zA-Zπ(√])")
    }
    private val lnAbsRegex by lazy(LazyThreadSafetyMode.NONE) {
        Regex("ln\\(abs\\(([^()]+)\\)\\)")
    }
    private val parensExponentRegex by lazy(LazyThreadSafetyMode.NONE) {
        Regex("\\^\\(([−\\-]?[0-9]+)\\)")
    }
    private val simpleExponentRegex by lazy(LazyThreadSafetyMode.NONE) {
        Regex("\\^([0-9]+)(?![0-9a-zA-Z])")
    }
    private val decimalDotInNumber by lazy(LazyThreadSafetyMode.NONE) { Regex("(\\d)\\.(\\d)") }
    private val powerSpacesRegex by lazy(LazyThreadSafetyMode.NONE) { Regex("\\s*\\^\\s*") }

    fun format(raw: String, decimalSeparator: Char = ','): String {
        if (raw.isEmpty()) return raw
        var text = raw.trim()
        text = lnAbsRegex.replace(text, "ln|$1|")
        var previous: String
        do {
            previous = text
            text = multBeforeVarOrParen.replace(text, "$1$2")
            text = multAfterParen.replace(text, ")$1")
        } while (text != previous)
        text = text.replace(Regex("(\\d)\\s*\\*\\s*(\\d)"), "$1×$2")
        text = powerSpacesRegex.replace(text, "^")
        text = parensExponentRegex.replace(text) { toSuperscript(it.groupValues[1]) }
        text = simpleExponentRegex.replace(text) { toSuperscript(it.groupValues[1]) }
        text = binaryMinus.replace(text, " − ")
        text = leadingOrAfterParenMinus.replace(text, "$1−")
        if (decimalSeparator != '.') {
            text = decimalDotInNumber.replace(text, "$1$decimalSeparator$2")
        }
        return text
    }

    private fun toSuperscript(exp: String): String = exp.map { ch ->
        when (ch) {
            '-', '−' -> '⁻'
            '0' -> '⁰'; '1' -> '¹'; '2' -> '²'; '3' -> '³'; '4' -> '⁴'
            '5' -> '⁵'; '6' -> '⁶'; '7' -> '⁷'; '8' -> '⁸'; '9' -> '⁹'
            else -> ch
        }
    }.joinToString("")

    fun formatPercentage(exactFraction: String, decimalSeparator: Char = ','): String? {
        val parts = exactFraction.trim().split('/')
        val rational = try {
            when (parts.size) {
                1 -> Rational.fromDecimalLiteral(parts.single())
                2 -> Rational.of(parts[0].trim().toBigInteger(), parts[1].trim().toBigInteger())
                else -> return null
            }
        } catch (_: Exception) {
            return null
        }
        val pct = rational * Rational.of(100)
        if (pct.isInteger()) return "${pct.numerator.toString().replace('-', '−')}%"
        val two = BigInteger.valueOf(2)
        val five = BigInteger.valueOf(5)
        var rest = pct.denominator
        var twos = 0
        var fives = 0
        while (rest.mod(two) == BigInteger.ZERO) { rest = rest.divide(two); twos++ }
        while (rest.mod(five) == BigInteger.ZERO) { rest = rest.divide(five); fives++ }
        val finite = rest == BigInteger.ONE
        val maxFractionDigits = maxOf(twos, fives)
        val exactFinite = finite && maxFractionDigits <= 6
        val scale = if (exactFinite) maxFractionDigits else 2
        val roundingMode = if (exactFinite) RoundingMode.UNNECESSARY else RoundingMode.HALF_UP
        val plain = BigDecimal(pct.numerator)
            .divide(BigDecimal(pct.denominator), scale, roundingMode)
            .stripTrailingZeros()
            .toPlainString()
            .replace('.', decimalSeparator)
            .replace('-', '−')
        return if (exactFinite) "$plain%" else "≈ $plain%"
    }
}
