package com.mathflow.app.engine

import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Pure-Kotlin SI dimensional vector (L=meter, M=kg, T=second, I=ampere) plus optional currency tag.
 * Supports dimensional arithmetic (`+`, `-`, `*`, `/`, `^`, `%`) with automatic derived unit naming
 * (В, А, Ом, Вт, кВт, м/с, км/ч, м², м³, Н, Дж, Па, ₽, $, €) and mismatch detection.
 */
data class UnitDimension(
    val m: Int = 0,
    val kg: Int = 0,
    val s: Int = 0,
    val a: Int = 0,
    val currency: String? = null
) {
    val isDimensionless: Boolean
        get() = m == 0 && kg == 0 && s == 0 && a == 0 && currency == null

    operator fun times(other: UnitDimension): UnitDimension = UnitDimension(
        m = m + other.m,
        kg = kg + other.kg,
        s = s + other.s,
        a = a + other.a,
        currency = currency ?: other.currency
    )

    operator fun div(other: UnitDimension): UnitDimension = UnitDimension(
        m = m - other.m,
        kg = kg - other.kg,
        s = s - other.s,
        a = a - other.a,
        currency = if (currency != null && currency == other.currency) null else currency ?: other.currency
    )

    fun pow(exp: Int): UnitDimension = UnitDimension(
        m = m * exp,
        kg = kg * exp,
        s = s * exp,
        a = a * exp,
        currency = if (exp == 0) null else currency
    )

    fun displaySymbol(): String {
        if (currency != null && m == 0 && kg == 0 && s == 0 && a == 0) return currency
        val sym = when {
            m == 1 && kg == 0 && s == 0 && a == 0 -> EngineStrings.t("м", "m")
            m == 2 && kg == 0 && s == 0 && a == 0 -> EngineStrings.t("м²", "m²")
            m == 3 && kg == 0 && s == 0 && a == 0 -> EngineStrings.t("м³", "m³")
            m == 0 && kg == 1 && s == 0 && a == 0 -> EngineStrings.t("кг", "kg")
            m == 0 && kg == 0 && s == 1 && a == 0 -> EngineStrings.t("с", "s")
            m == 0 && kg == 0 && s == -1 && a == 0 -> EngineStrings.t("Гц", "Hz")
            m == 0 && kg == 0 && s == 0 && a == 1 -> EngineStrings.t("А", "A")
            m == 1 && kg == 0 && s == -1 && a == 0 -> EngineStrings.t("м/с", "m/s")
            m == 1 && kg == 0 && s == -2 && a == 0 -> EngineStrings.t("м/с²", "m/s²")
            m == 1 && kg == 1 && s == -2 && a == 0 -> EngineStrings.t("Н", "N")
            m == 2 && kg == 1 && s == -2 && a == 0 -> EngineStrings.t("Дж", "J")
            m == 2 && kg == 1 && s == -3 && a == 0 -> EngineStrings.t("Вт", "W")
            m == 2 && kg == 1 && s == -3 && a == -1 -> EngineStrings.t("В", "V")
            m == 2 && kg == 1 && s == -3 && a == -2 -> EngineStrings.t("Ом", "Ω")
            m == -1 && kg == 1 && s == -2 && a == 0 -> EngineStrings.t("Па", "Pa")
            else -> buildCompositeSymbol()
        }
        return if (currency != null && sym.isNotEmpty()) "$currency·$sym" else sym
    }

    private fun buildCompositeSymbol(): String {
        val parts = ArrayList<String>(4)
        fun addPart(sym: String, p: Int) {
            if (p == 1) parts += sym
            else if (p != 0) parts += "$sym^$p"
        }
        addPart(EngineStrings.t("м", "m"), m)
        addPart(EngineStrings.t("кг", "kg"), kg)
        addPart(EngineStrings.t("с", "s"), s)
        addPart(EngineStrings.t("А", "A"), a)
        return parts.joinToString("·")
    }

    companion object {
        val SCALAR = UnitDimension()
        val METER = UnitDimension(m = 1)
        val KILOGRAM = UnitDimension(kg = 1)
        val SECOND = UnitDimension(s = 1)
        val AMPERE = UnitDimension(a = 1)
        val VOLT = UnitDimension(m = 2, kg = 1, s = -3, a = -1)
        val OHM = UnitDimension(m = 2, kg = 1, s = -3, a = -2)
        val WATT = UnitDimension(m = 2, kg = 1, s = -3, a = 0)
        val NEWTON = UnitDimension(m = 1, kg = 1, s = -2, a = 0)
        val JOULE = UnitDimension(m = 2, kg = 1, s = -2, a = 0)
    }
}

data class DimensionalQuantity(
    val siValue: Double,
    val dimension: UnitDimension,
    val preferKmPerHour: Boolean = false
) {
    fun formatDisplay(precision: Int = 4, decimalSeparator: Char = ','): String {
        if (dimension.isDimensionless) {
            return formatScalar(siValue, precision, decimalSeparator)
        }
        // Smart human-friendly scaling for velocity (km/h) and electrical power (kW)
        if (dimension == UnitDimension(m = 1, s = -1) && preferKmPerHour) {
            val kmh = siValue * 3.6
            return "${formatScalar(kmh, precision, decimalSeparator)} ${EngineStrings.t("км/ч", "km/h")}"
        }
        if (dimension == UnitDimension.WATT && abs(siValue) >= 1000.0) {
            return "${formatScalar(siValue / 1000.0, precision, decimalSeparator)} ${EngineStrings.t("кВт", "kW")}"
        }
        if (dimension == UnitDimension.METER && abs(siValue) >= 1000.0) {
            return "${formatScalar(siValue / 1000.0, precision, decimalSeparator)} ${EngineStrings.t("км", "km")}"
        }
        val sym = dimension.displaySymbol()
        return if (sym.isEmpty()) {
            formatScalar(siValue, precision, decimalSeparator)
        } else {
            "${formatScalar(siValue, precision, decimalSeparator)} $sym"
        }
    }

    private fun formatScalar(v: Double, precision: Int, decimalSeparator: Char): String {
        val clean = if (abs(v) < 1e-12) 0.0 else v
        return MathDisplayFormatter.format(
            NumericExpressionEngine.formatApproximation(clean, precision),
            decimalSeparator
        )
    }
}

sealed interface DimensionalEvalResult {
    data class Success(val quantity: DimensionalQuantity) : DimensionalEvalResult
    data class Error(val message: String) : DimensionalEvalResult
    data object NotApplicable : DimensionalEvalResult
}

/**
 * Evaluates arithmetic expressions carrying SI or currency units (`220 V / 44 ohm = 5 А`,
 * `120 km / 1.5 h = 80 км/ч`, `30 cm + 0.5 m = 0,8 м`, `500 ₽ + 20% = 600 ₽`).
 * Returns [DimensionalEvalResult.NotApplicable] for pure dimensionless expressions so
 * the full symbolic/exact [NumericExpressionEngine] handles them untouched.
 */
object DimensionalEngine {

    private data class UnitSpec(val factorToSi: Double, val dim: UnitDimension, val prefersKmh: Boolean = false)

    private val UNITS: Map<String, UnitSpec> = mapOf(
        "km" to UnitSpec(1000.0, UnitDimension.METER, prefersKmh = true),
        "км" to UnitSpec(1000.0, UnitDimension.METER, prefersKmh = true),
        "m" to UnitSpec(1.0, UnitDimension.METER),
        "м" to UnitSpec(1.0, UnitDimension.METER),
        "cm" to UnitSpec(0.01, UnitDimension.METER),
        "см" to UnitSpec(0.01, UnitDimension.METER),
        "mm" to UnitSpec(0.001, UnitDimension.METER),
        "мм" to UnitSpec(0.001, UnitDimension.METER),
        "kg" to UnitSpec(1.0, UnitDimension.KILOGRAM),
        "кг" to UnitSpec(1.0, UnitDimension.KILOGRAM),
        "g" to UnitSpec(0.001, UnitDimension.KILOGRAM),
        "г" to UnitSpec(0.001, UnitDimension.KILOGRAM),
        "h" to UnitSpec(3600.0, UnitDimension.SECOND, prefersKmh = true),
        "hr" to UnitSpec(3600.0, UnitDimension.SECOND, prefersKmh = true),
        "ч" to UnitSpec(3600.0, UnitDimension.SECOND, prefersKmh = true),
        "час" to UnitSpec(3600.0, UnitDimension.SECOND, prefersKmh = true),
        "min" to UnitSpec(60.0, UnitDimension.SECOND),
        "мин" to UnitSpec(60.0, UnitDimension.SECOND),
        "s" to UnitSpec(1.0, UnitDimension.SECOND),
        "sec" to UnitSpec(1.0, UnitDimension.SECOND),
        "с" to UnitSpec(1.0, UnitDimension.SECOND),
        "ms" to UnitSpec(0.001, UnitDimension.SECOND),
        "мс" to UnitSpec(0.001, UnitDimension.SECOND),
        "V" to UnitSpec(1.0, UnitDimension.VOLT),
        "В" to UnitSpec(1.0, UnitDimension.VOLT),
        "A" to UnitSpec(1.0, UnitDimension.AMPERE),
        "А" to UnitSpec(1.0, UnitDimension.AMPERE),
        "ohm" to UnitSpec(1.0, UnitDimension.OHM),
        "Ohm" to UnitSpec(1.0, UnitDimension.OHM),
        "Ом" to UnitSpec(1.0, UnitDimension.OHM),
        "Ω" to UnitSpec(1.0, UnitDimension.OHM),
        "W" to UnitSpec(1.0, UnitDimension.WATT),
        "Вт" to UnitSpec(1.0, UnitDimension.WATT),
        "kW" to UnitSpec(1000.0, UnitDimension.WATT),
        "кВт" to UnitSpec(1000.0, UnitDimension.WATT),
        "N" to UnitSpec(1.0, UnitDimension.NEWTON),
        "Н" to UnitSpec(1.0, UnitDimension.NEWTON),
        "J" to UnitSpec(1.0, UnitDimension.JOULE),
        "Дж" to UnitSpec(1.0, UnitDimension.JOULE),
        "₽" to UnitSpec(1.0, UnitDimension(currency = "₽")),
        "$" to UnitSpec(1.0, UnitDimension(currency = "$")),
        "€" to UnitSpec(1.0, UnitDimension(currency = "€"))
    )

    private sealed interface Tok {
        data class Num(val value: Double, val unit: UnitSpec?) : Tok
        data class Ident(val name: String) : Tok
        data class Op(val ch: Char) : Tok
    }

    fun evaluate(
        source: String,
        env: Map<String, DimensionalQuantity>
    ): DimensionalEvalResult {
        val tokens = tokenize(source, env.keys) ?: return DimensionalEvalResult.NotApplicable
        val hasAnyUnit = tokens.any { tok ->
            (tok is Tok.Num && tok.unit != null) ||
                (tok is Tok.Ident && env[tok.name]?.dimension?.isDimensionless == false)
        }
        if (!hasAnyUnit) return DimensionalEvalResult.NotApplicable

        val preferKmh = tokens.any { it is Tok.Num && it.unit?.prefersKmh == true } ||
            tokens.any { it is Tok.Ident && env[it.name]?.preferKmPerHour == true }

        val parser = Parser(tokens, env, preferKmh)
        return try {
            val result = parser.parseExpr()
            if (!parser.isAtEnd()) return DimensionalEvalResult.NotApplicable
            if (!result.siValue.isFinite()) {
                return DimensionalEvalResult.Error(EngineStrings.t("Неопределённое значение", "Undefined value"))
            }
            DimensionalEvalResult.Success(result.copy(preferKmPerHour = preferKmh))
        } catch (e: IllegalArgumentException) {
            DimensionalEvalResult.Error(e.message ?: EngineStrings.t("Ошибка единиц измерения", "Unit error"))
        }
    }

    private class Parser(
        private val tokens: List<Tok>,
        private val env: Map<String, DimensionalQuantity>,
        private val preferKmh: Boolean
    ) {
        private var pos = 0

        fun isAtEnd(): Boolean = pos == tokens.size
        private fun peek(): Tok? = tokens.getOrNull(pos)

        fun parseExpr(): DimensionalQuantity {
            var left = parseTerm()
            while (true) {
                val op = peek() as? Tok.Op ?: break
                if (op.ch != '+' && op.ch != '-') break
                pos++
                val isPercent = (peek() as? Tok.Num)?.let {
                    pos + 1 < tokens.size && (tokens[pos + 1] as? Tok.Op)?.ch == '%'
                } == true
                if (isPercent) {
                    val pctNum = (tokens[pos++] as Tok.Num).value
                    pos++ // consume '%'
                    val delta = left.siValue * (pctNum / 100.0)
                    left = left.copy(siValue = if (op.ch == '+') left.siValue + delta else left.siValue - delta)
                } else {
                    val right = parseTerm()
                    if (left.dimension != right.dimension) {
                        val leftSym = left.dimension.displaySymbol().ifEmpty { EngineStrings.t("число", "number") }
                        val rightSym = right.dimension.displaySymbol().ifEmpty { EngineStrings.t("число", "number") }
                        throw IllegalArgumentException(
                            EngineStrings.t(
                                ru = "Несовместимые единицы: $leftSym и $rightSym",
                                en = "Incompatible units: $leftSym and $rightSym"
                            )
                        )
                    }
                    left = DimensionalQuantity(
                        siValue = if (op.ch == '+') left.siValue + right.siValue else left.siValue - right.siValue,
                        dimension = left.dimension,
                        preferKmPerHour = left.preferKmPerHour || right.preferKmPerHour
                    )
                }
            }
            return left
        }

        private fun parseTerm(): DimensionalQuantity {
            var left = parsePower()
            while (true) {
                val op = peek() as? Tok.Op ?: break
                if (op.ch != '*' && op.ch != '/') break
                pos++
                val right = parsePower()
                left = if (op.ch == '*') {
                    DimensionalQuantity(
                        siValue = left.siValue * right.siValue,
                        dimension = left.dimension * right.dimension,
                        preferKmPerHour = preferKmh
                    )
                } else {
                    if (abs(right.siValue) < 1e-12) {
                        throw IllegalArgumentException(EngineStrings.t("Деление на ноль", "Division by zero"))
                    }
                    DimensionalQuantity(
                        siValue = left.siValue / right.siValue,
                        dimension = left.dimension / right.dimension,
                        preferKmPerHour = preferKmh
                    )
                }
            }
            return left
        }

        private fun parsePower(): DimensionalQuantity {
            var base = parseUnary()
            val op = peek() as? Tok.Op
            if (op != null && op.ch == '^') {
                pos++
                val exp = parseUnary()
                if (!exp.dimension.isDimensionless) {
                    throw IllegalArgumentException(
                        EngineStrings.t(
                            ru = "Показатель степени должен быть безразмерным",
                            en = "Exponent must be dimensionless"
                        )
                    )
                }
                val intExp = exp.siValue.roundToInt()
                if (!base.dimension.isDimensionless && abs(exp.siValue - intExp) > 1e-6) {
                    throw IllegalArgumentException(
                        EngineStrings.t(
                            ru = "Дробная степень величины с единицами не поддерживается",
                            en = "Fractional power of a dimensional quantity is not supported"
                        )
                    )
                }
                base = DimensionalQuantity(
                    siValue = base.siValue.pow(exp.siValue),
                    dimension = if (base.dimension.isDimensionless) UnitDimension.SCALAR else base.dimension.pow(intExp),
                    preferKmPerHour = base.preferKmPerHour
                )
            }
            return base
        }

        private fun parseUnary(): DimensionalQuantity {
            val op = peek() as? Tok.Op
            if (op != null && (op.ch == '+' || op.ch == '-')) {
                pos++
                val inner = parseUnary()
                return if (op.ch == '-') inner.copy(siValue = -inner.siValue) else inner
            }
            return parsePrimary()
        }

        private fun parsePrimary(): DimensionalQuantity {
            val tok = peek() ?: throw IllegalArgumentException(
                EngineStrings.t("Неожиданный конец выражения", "Unexpected end of expression")
            )
            var res = when (tok) {
                is Tok.Num -> {
                    pos++
                    val u = tok.unit
                    if (u != null) {
                        DimensionalQuantity(tok.value * u.factorToSi, u.dim, u.prefersKmh)
                    } else {
                        DimensionalQuantity(tok.value, UnitDimension.SCALAR)
                    }
                }
                is Tok.Ident -> {
                    pos++
                    env[tok.name]
                        ?: env.entries.firstOrNull { it.key.equals(tok.name, ignoreCase = true) }?.value
                        ?: throw IllegalArgumentException(
                            EngineStrings.t(
                                ru = "Неизвестная переменная «${tok.name}»",
                                en = "Unknown variable \"${tok.name}\""
                            )
                        )
                }
                is Tok.Op -> {
                    if (tok.ch == '(') {
                        pos++
                        val inside = parseExpr()
                        val close = peek() as? Tok.Op
                        if (close == null || close.ch != ')') {
                            throw IllegalArgumentException(EngineStrings.t("Ожидалась «)»", "Expected \")\""))
                        }
                        pos++
                        inside
                    } else {
                        throw IllegalArgumentException(
                            EngineStrings.t(
                                ru = "Недопустимый символ: ${tok.ch}",
                                en = "Invalid character: ${tok.ch}"
                            )
                        )
                    }
                }
            }
            if ((peek() as? Tok.Op)?.ch == '%') {
                pos++
                res = res.copy(siValue = res.siValue / 100.0)
            }
            return res
        }
    }

    private fun tokenize(source: String, envKeys: Set<String>): List<Tok>? {
        val clean = source
            .replace('−', '-')
            .replace('×', '*')
            .replace('·', '*')
            .replace('÷', '/')
            .trim()
        val out = ArrayList<Tok>()
        var i = 0
        val n = clean.length
        while (i < n) {
            val ch = clean[i]
            if (ch.isWhitespace()) {
                i++
                continue
            }
            if (ch in "+-*/^()%") {
                out += Tok.Op(ch)
                i++
                continue
            }
            if (ch.isDigit() || (ch == '.' && i + 1 < n && clean[i + 1].isDigit())) {
                val start = i
                while (i < n && (clean[i].isDigit() || clean[i] == '.' || clean[i] == ',')) i++
                val numVal = clean.substring(start, i).replace(',', '.').toDoubleOrNull() ?: return null
                // Optional whitespace followed by a known unit token
                var j = i
                while (j < n && clean[j].isWhitespace()) j++
                var matchedUnit: UnitSpec? = null
                if (j < n && clean[j] in "₽$€Ω") {
                    matchedUnit = UNITS[clean[j].toString()]
                    i = j + 1
                } else if (j > i && j < n && clean[j].isLetter()) {
                    val uStart = j
                    while (j < n && clean[j].isLetter()) j++
                    val cand = clean.substring(uStart, j)
                    val spec = UNITS[cand]
                    if (spec != null && envKeys.none { it.equals(cand, ignoreCase = true) }) {
                        matchedUnit = spec
                        i = j
                    }
                }
                out += Tok.Num(numVal, matchedUnit)
                continue
            }
            if (ch.isLetter() || ch == '_') {
                val start = i
                while (i < n && (clean[i].isLetterOrDigit() || clean[i] == '_')) i++
                val name = clean.substring(start, i)
                // If followed by '(' it's a function call (e.g. hypot, sin) -> defer to NumericExpressionEngine
                var k = i
                while (k < n && clean[k].isWhitespace()) k++
                if (k < n && clean[k] == '(') return null
                out += Tok.Ident(name)
                continue
            }
            return null
        }
        return out
    }
}
