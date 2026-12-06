package com.mathflow.app.engine

import kotlin.math.abs

enum class UnitCategory(val title: String) {
    LENGTH("Длина"),
    MASS("Масса"),
    AREA("Площадь"),
    VOLUME("Объём"),
    SPEED("Скорость"),
    TEMPERATURE("Температура"),
    TIME("Время"),
    PRESSURE("Давление"),
    ENERGY("Энергия"),
    POWER("Мощность"),
    DATA("Данные"),
    FREQUENCY("Частота")
}

data class ConversionUnit(
    val id: String,
    val label: String,
    val factorToBase: Double,
    val offsetToBase: Double = 0.0
)

object UnitConverter {
    private val unitsByCategory: Map<UnitCategory, List<ConversionUnit>> by lazy(LazyThreadSafetyMode.NONE) {
        mapOf(
        UnitCategory.LENGTH to listOf(
            ConversionUnit("mm", "мм", 0.001),
            ConversionUnit("cm", "см", 0.01),
            ConversionUnit("dm", "дм", 0.1),
            ConversionUnit("m", "м", 1.0),
            ConversionUnit("km", "км", 1000.0),
            ConversionUnit("in", "дюйм (in)", 0.0254),
            ConversionUnit("ft", "фут (ft)", 0.3048),
            ConversionUnit("yd", "ярд (yd)", 0.9144),
            ConversionUnit("mi", "миля (mi)", 1609.344),
            ConversionUnit("nmi", "мор. миля", 1852.0)
        ),
        UnitCategory.MASS to listOf(
            ConversionUnit("mg", "мг", 1e-6),
            ConversionUnit("g", "г", 0.001),
            ConversionUnit("kg", "кг", 1.0),
            ConversionUnit("t", "т", 1000.0),
            ConversionUnit("oz", "унция (oz)", 0.028349523125),
            ConversionUnit("lb", "фунт (lb)", 0.45359237)
        ),
        UnitCategory.AREA to listOf(
            ConversionUnit("mm2", "мм²", 1e-6),
            ConversionUnit("cm2", "см²", 1e-4),
            ConversionUnit("m2", "м²", 1.0),
            ConversionUnit("a", "ар (сотка)", 100.0),
            ConversionUnit("ha", "гектар (га)", 10_000.0),
            ConversionUnit("km2", "км²", 1_000_000.0),
            ConversionUnit("ft2", "фут² (ft²)", 0.09290304),
            ConversionUnit("acre", "акр", 4046.8564224)
        ),
        UnitCategory.VOLUME to listOf(
            ConversionUnit("ml", "мл", 1e-6),
            ConversionUnit("cm3", "см³", 1e-6),
            ConversionUnit("l", "л", 0.001),
            ConversionUnit("m3", "м³", 1.0),
            ConversionUnit("floz", "унция ж. (fl oz)", 2.95735295625e-5),
            ConversionUnit("gal", "галлон (gal US)", 0.003785411784)
        ),
        UnitCategory.SPEED to listOf(
            ConversionUnit("mps", "м/с", 1.0),
            ConversionUnit("kmh", "км/ч", 1.0 / 3.6),
            ConversionUnit("mpm", "м/мин", 1.0 / 60.0),
            ConversionUnit("kn", "узел (kn)", 1852.0 / 3600.0),
            ConversionUnit("mph", "миля/ч (mph)", 0.44704)
        ),
        UnitCategory.TEMPERATURE to listOf(
            ConversionUnit("C", "°C", 1.0, 273.15),
            ConversionUnit("F", "°F", 5.0 / 9.0, 273.15 - 32.0 * 5.0 / 9.0),
            ConversionUnit("K", "K", 1.0, 0.0)
        ),
        UnitCategory.TIME to listOf(
            ConversionUnit("ms", "мс", 0.001),
            ConversionUnit("s", "с", 1.0),
            ConversionUnit("min", "мин", 60.0),
            ConversionUnit("h", "ч", 3600.0),
            ConversionUnit("d", "сут", 86_400.0),
            ConversionUnit("wk", "нед", 604_800.0)
        ),
        UnitCategory.PRESSURE to listOf(
            ConversionUnit("Pa", "Па", 1.0),
            ConversionUnit("kPa", "кПа", 1000.0),
            ConversionUnit("MPa", "МПа", 1_000_000.0),
            ConversionUnit("bar", "бар", 100_000.0),
            ConversionUnit("atm", "атм", 101_325.0),
            ConversionUnit("mmHg", "мм рт. ст.", 133.322387415),
            ConversionUnit("psi", "psi", 6894.757293168361)
        ),
        UnitCategory.ENERGY to listOf(
            ConversionUnit("J", "Дж", 1.0),
            ConversionUnit("kJ", "кДж", 1000.0),
            ConversionUnit("MJ", "МДж", 1_000_000.0),
            ConversionUnit("cal", "кал", 4.184),
            ConversionUnit("kcal", "ккал", 4184.0),
            ConversionUnit("Wh", "Вт·ч", 3600.0),
            ConversionUnit("kWh", "кВт·ч", 3_600_000.0),
            ConversionUnit("eV", "эВ (eV)", 1.602176634e-19)
        ),
        UnitCategory.POWER to listOf(
            ConversionUnit("W", "Вт", 1.0),
            ConversionUnit("kW", "кВт", 1000.0),
            ConversionUnit("MW", "МВт", 1_000_000.0),
            ConversionUnit("hp", "л.с. (метрич.)", 735.49875)
        ),
        UnitCategory.DATA to listOf(
            ConversionUnit("bit", "бит", 0.125),
            ConversionUnit("B", "байт (Б)", 1.0),
            ConversionUnit("KB", "КБ", 1024.0),
            ConversionUnit("MB", "МБ", 1048576.0),
            ConversionUnit("GB", "ГБ", 1073741824.0),
            ConversionUnit("TB", "ТБ", 1099511627776.0)
        ),
        UnitCategory.FREQUENCY to listOf(
            ConversionUnit("Hz", "Гц", 1.0),
            ConversionUnit("kHz", "кГц", 1000.0),
            ConversionUnit("MHz", "МГц", 1_000_000.0),
            ConversionUnit("GHz", "ГГц", 1_000_000_000.0)
        )
        )
    }

    fun unitsFor(category: UnitCategory): List<ConversionUnit> =
        unitsByCategory[category].orEmpty()

    fun convert(value: Double, from: ConversionUnit, to: ConversionUnit): Double {
        if (!value.isFinite()) return Double.NaN
        if (from.id == to.id) return value
        val base = value * from.factorToBase + from.offsetToBase
        val result = (base - to.offsetToBase) / to.factorToBase
        return if (abs(result) < 1e-15) 0.0 else result
    }

    fun convertTemperature(value: Double, fromId: String, toId: String): Double = when (fromId to toId) {
        "C" to "C", "F" to "F", "K" to "K" -> value
        "C" to "F" -> value * 9.0 / 5.0 + 32.0
        "F" to "C" -> (value - 32.0) * 5.0 / 9.0
        "C" to "K" -> value + 273.15
        "K" to "C" -> value - 273.15
        "F" to "K" -> (value - 32.0) * 5.0 / 9.0 + 273.15
        "K" to "F" -> (value - 273.15) * 9.0 / 5.0 + 32.0
        else -> Double.NaN
    }

    fun convertClean(category: UnitCategory, value: Double, from: ConversionUnit, to: ConversionUnit): Double {
        if (category == UnitCategory.TEMPERATURE) {
            return convertTemperature(value, from.id, to.id)
        }
        return convert(value, from, to)
    }

    fun formatValue(value: Double, precision: Int = 8, decimalSeparator: Char = ','): String {
        if (!value.isFinite()) return "—"
        if (abs(value) < 1e-15) return "0"
        val formatted = if (abs(value) >= 1e12 || abs(value) < 1e-6) {
            "%.${precision.coerceIn(2, 10)}g".format(java.util.Locale.US, value)
        } else {
            NumericExpressionEngine.formatApproximation(value, precision)
        }
        return MathDisplayFormatter.format(formatted, decimalSeparator)
    }
}
