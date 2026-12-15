package com.mathflow.app.engine

import java.math.BigDecimal
import java.math.BigInteger
import java.math.MathContext
import java.math.RoundingMode
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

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

    private val groupingCandidateRegex by lazy(LazyThreadSafetyMode.NONE) {
        Regex("(?<![\\d.,₀₁₂₃₄₅₆₇₈₉⁰¹²³⁴⁵⁶⁷⁸⁹])(\\d{5,})(?![\\d⁰¹²³⁴⁵⁶⁷⁸⁹])")
    }

    fun stripGroupingSpaces(text: String): String =
        text.replace("\u202F", "").replace("\u00A0", "")

    fun format(raw: String, decimalSeparator: Char = ',', groupingEnabled: Boolean = false): String {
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
        if (groupingEnabled) {
            text = applyThousandsGrouping(text, decimalSeparator)
        }
        return text
    }

    private fun applyThousandsGrouping(text: String, decimalSeparator: Char): String {
        return groupingCandidateRegex.replace(text) { match ->
            val start = match.range.first
            // Skip fractional digits right after a decimal separator
            if (start > 0 && (text[start - 1] == decimalSeparator || text[start - 1] == '.' || text[start - 1] == ',')) {
                return@replace match.value
            }
            val digits = match.value
            buildString(digits.length + digits.length / 3) {
                val rem = digits.length % 3
                for (i in digits.indices) {
                    if (i > 0 && (i - rem) % 3 == 0) append('\u202F')
                    append(digits[i])
                }
            }
        }
    }

    internal fun toSuperscript(exp: String): String = exp.map { ch ->
        when (ch) {
            '-', '−' -> '⁻'
            '0' -> '⁰'; '1' -> '¹'; '2' -> '²'; '3' -> '³'; '4' -> '⁴'
            '5' -> '⁵'; '6' -> '⁶'; '7' -> '⁷'; '8' -> '⁸'; '9' -> '⁹'
            else -> ch
        }
    }.joinToString("")

    fun formatScientific(
        value: BigDecimal,
        precision: Int = 8,
        decimalSeparator: Char = '.'
    ): String {
        if (value.compareTo(BigDecimal.ZERO) == 0) return "0"
        val sigFigs = (precision.coerceIn(1, 15) + 1).coerceIn(2, 16)
        val rounded = value.round(MathContext(sigFigs, RoundingMode.HALF_UP)).stripTrailingZeros()
        if (rounded.compareTo(BigDecimal.ZERO) == 0) return "0"
        val neg = rounded.signum() < 0
        val absVal = rounded.abs()
        val exp = absVal.precision() - absVal.scale() - 1
        val mantissa = absVal.movePointLeft(exp).stripTrailingZeros().toPlainString()
        val localizedMantissa = if (decimalSeparator != '.') mantissa.replace('.', decimalSeparator) else mantissa
        val sign = if (neg) "−" else ""
        if (exp == 0) return "$sign$localizedMantissa"
        return "$sign$localizedMantissa × 10${toSuperscript(exp.toString())}"
    }

    fun formatScientific(
        value: Double,
        precision: Int = 8,
        decimalSeparator: Char = '.'
    ): String {
        if (!value.isFinite()) return if (value < 0.0) "−∞" else "∞"
        if (value == 0.0) return "0"
        return formatScientific(BigDecimal.valueOf(value), precision, decimalSeparator)
    }

    fun formatEngineeringSi(value: Double, decimalSeparator: Char = ',', precision: Int = 4): String? {
        if (!value.isFinite() || value == 0.0) return null
        return formatEngineeringSi(BigDecimal.valueOf(value), decimalSeparator, precision)
    }

    fun formatEngineeringSi(value: BigDecimal, decimalSeparator: Char = ',', precision: Int = 4): String? {
        if (value.compareTo(BigDecimal.ZERO) == 0) return null
        val absVal = value.abs()
        val upperThreshold = BigDecimal("1000")
        val lowerThreshold = BigDecimal("0.01")
        if (absVal < upperThreshold && absVal >= lowerThreshold) return null

        val normalized = absVal.stripTrailingZeros()
        val rawExp = normalized.precision() - normalized.scale() - 1
        var exp3 = Math.floorDiv(rawExp, 3) * 3
        if (exp3 == 0) return null

        val scaleDigits = precision.coerceIn(1, 6)
        var bd = value.movePointLeft(exp3).setScale(scaleDigits, RoundingMode.HALF_UP)
        if (bd.abs() >= upperThreshold) {
            exp3 += 3
            bd = value.movePointLeft(exp3).setScale(scaleDigits, RoundingMode.HALF_UP)
        }
        if (bd.compareTo(BigDecimal.ZERO) == 0) return null

        val prefix = when (exp3) {
            -24 -> EngineStrings.t("и", "y")
            -21 -> EngineStrings.t("з", "z")
            -18 -> EngineStrings.t("а", "a")
            -15 -> EngineStrings.t("ф", "f")
            -12 -> EngineStrings.t("п", "p")
            -9 -> EngineStrings.t("н", "n")
            -6 -> EngineStrings.t("мк", "μ")
            -3 -> EngineStrings.t("м", "m")
            3 -> EngineStrings.t("к", "k")
            6 -> EngineStrings.t("М", "M")
            9 -> EngineStrings.t("Г", "G")
            12 -> EngineStrings.t("Т", "T")
            15 -> EngineStrings.t("П", "P")
            18 -> EngineStrings.t("Э", "E")
            21 -> EngineStrings.t("З", "Z")
            24 -> EngineStrings.t("И", "Y")
            else -> null
        }
        var plain = bd.stripTrailingZeros().toPlainString()
        if (plain == "-0") plain = "0"
        if (plain == "0") return null
        val typographic = plain.replace('-', '−')
        val localized = if (decimalSeparator != '.') typographic.replace('.', decimalSeparator) else typographic
        return if (prefix != null) {
            "$localized $prefix"
        } else {
            "$localized × 10${toSuperscript(exp3.toString())}"
        }
    }

    fun formatPercentage(exactFraction: String, decimalSeparator: Char = ','): String? {
        val cleaned = exactFraction.trim().removePrefix("≈").removeSuffix("…").trim().replace('−', '-')
        val parts = cleaned.split('/')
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

    /** Formats a numeric value explicitly according to [NumberFormatMode] (NORM / FIX / SCI / ENG). */
    fun formatNumberByMode(
        value: Double,
        mode: NumberFormatMode,
        precision: Int = 8,
        decimalSeparator: Char = '.'
    ): String {
        if (!value.isFinite()) return if (value < 0.0) "−∞" else "∞"
        val clean = if (value == 0.0) 0.0 else value
        val bd = BigDecimal.valueOf(clean)
        return when (mode) {
            NumberFormatMode.NORM -> {
                val raw = NumericExpressionEngine.formatApproximation(clean, precision)
                if (decimalSeparator != '.') raw.replace('.', decimalSeparator) else raw
            }
            NumberFormatMode.FIX -> {
                val scale = precision.coerceIn(0, 15)
                val fixed = bd.setScale(scale, RoundingMode.HALF_UP).toPlainString()
                    .replace('-', '−')
                if (decimalSeparator != '.') fixed.replace('.', decimalSeparator) else fixed
            }
            NumberFormatMode.SCI -> formatScientific(bd, precision.coerceIn(1, 15), decimalSeparator)
            NumberFormatMode.ENG -> {
                if (bd.compareTo(BigDecimal.ZERO) == 0) return "0"
                val absVal = bd.abs().stripTrailingZeros()
                val rawExp = absVal.precision() - absVal.scale() - 1
                var exp3 = Math.floorDiv(rawExp, 3) * 3
                val sigDigits = precision.coerceIn(1, 15)
                var scaled = bd.movePointLeft(exp3).round(MathContext(sigDigits + 1, RoundingMode.HALF_UP))
                if (scaled.abs() >= BigDecimal("1000")) {
                    exp3 += 3
                    scaled = bd.movePointLeft(exp3).round(MathContext(sigDigits + 1, RoundingMode.HALF_UP))
                }
                val mantissa = scaled.stripTrailingZeros().toPlainString()
                    .replace('-', '−')
                    .let { if (decimalSeparator != '.') it.replace('.', decimalSeparator) else it }
                if (exp3 == 0) mantissa else "$mantissa × 10${toSuperscript(exp3.toString())}"
            }
        }
    }

    /** Converts decimal degrees to Degrees° Minutes′ Seconds″ (e.g. 45.5041667 -> 45° 30′ 15″). */
    fun formatDms(decimalDegrees: Double, decimalSeparator: Char = ','): String? {
        if (!decimalDegrees.isFinite() || kotlin.math.abs(decimalDegrees) > 1e7) return null
        val sign = if (decimalDegrees < 0.0) "−" else ""
        val totalSeconds = kotlin.math.abs(decimalDegrees) * 3600.0
        val roundedSec100 = kotlin.math.round(totalSeconds * 100.0) / 100.0
        val deg = (roundedSec100 / 3600.0).toLong()
        val remAfterDeg = roundedSec100 - deg * 3600.0
        val min = (remAfterDeg / 60.0).toLong()
        val sec = (remAfterDeg - min * 60.0).coerceAtLeast(0.0)
        val secInt = kotlin.math.round(sec)
        val secStr = if (kotlin.math.abs(sec - secInt) < 1e-2) {
            secInt.toLong().toString()
        } else {
            BigDecimal.valueOf(sec).setScale(2, RoundingMode.HALF_UP)
                .stripTrailingZeros().toPlainString()
                .let { if (decimalSeparator != '.') it.replace('.', decimalSeparator) else it }
        }
        return "$sign${deg}° ${min}′ ${secStr}″"
    }

    /** Converts DMS components back to decimal degrees. */
    fun dmsToDecimal(degrees: Double, minutes: Double = 0.0, seconds: Double = 0.0): Double {
        val sign = if (degrees < 0.0) -1.0 else 1.0
        return sign * (kotlin.math.abs(degrees) + kotlin.math.abs(minutes) / 60.0 + kotlin.math.abs(seconds) / 3600.0)
    }
}
