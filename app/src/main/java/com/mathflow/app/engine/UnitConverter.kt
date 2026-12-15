package com.mathflow.app.engine

import java.math.BigInteger
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt

enum class UnitCategory(
    internal val titleRu: String,
    internal val titleEn: String
) {
    COOKING("Кулинария", "Cooking"),
    LENGTH("Длина", "Length"),
    MASS("Масса", "Mass"),
    TEMPERATURE("Температура", "Temperature"),
    VOLUME("Объём", "Volume"),
    AREA("Площадь", "Area"),
    SPEED("Скорость", "Speed"),
    DATA("Данные", "Data"),
    SHOE_SIZE("Обувь", "Shoe size"),
    RUNNING_PACE("Темп", "Pace"),
    FUEL_ECONOMY("Топливо", "Fuel economy"),
    FLOW_RATE("Расход жидкости", "Flow rate"),
    TYPOGRAPHY("Типографика", "Typography"),
    TIME("Время", "Time"),
    PRESSURE("Давление", "Pressure"),
    ENERGY("Энергия", "Energy"),
    POWER("Мощность", "Power"),
    FREQUENCY("Частота", "Frequency"),
    ANGLE("Угол", "Angle"),
    FORCE("Сила", "Force"),
    NETWORK_SPEED("Скорость сети", "Network speed"),
    TORQUE("Крутящий момент", "Torque"),
    DENSITY("Плотность", "Density"),
    ACCELERATION("Ускорение", "Acceleration"),
    NUMBER_BASE("Системы счисления", "Number bases");

    val title: String
        get() = EngineStrings.t(titleRu, titleEn)
}

data class ConversionUnit(
    val id: String,
    internal val labelRu: String,
    internal val labelEn: String,
    val factorToBase: Double,
    val offsetToBase: Double = 0.0,
    val radix: Int? = null
) {
    val label: String
        get() = EngineStrings.t(labelRu, labelEn)
}

object UnitConverter {
    private data class ShoeSizeRow(
        val mm: Double,
        val eu: Double,
        val uk: Double,
        val usMen: Double,
        val usWomen: Double
    )

    // ISO 19407:2023 adult shoe size correspondence table (mm -> EU / UK / US Men / US Women)
    private val shoeSizeTable: List<ShoeSizeRow> by lazy(LazyThreadSafetyMode.NONE) {
        listOf(
            ShoeSizeRow(220.0, 35.0, 3.0, 4.0, 5.0),
            ShoeSizeRow(225.0, 35.5, 3.5, 4.5, 5.5),
            ShoeSizeRow(230.0, 36.5, 4.0, 5.0, 6.0),
            ShoeSizeRow(235.0, 37.0, 4.5, 5.5, 6.5),
            ShoeSizeRow(240.0, 38.0, 5.5, 6.5, 7.5),
            ShoeSizeRow(245.0, 38.5, 6.0, 7.0, 8.0),
            ShoeSizeRow(250.0, 39.5, 6.5, 7.5, 8.5),
            ShoeSizeRow(255.0, 40.0, 7.0, 8.0, 9.0),
            ShoeSizeRow(260.0, 41.0, 7.5, 8.5, 9.5),
            ShoeSizeRow(265.0, 41.5, 8.5, 9.5, 10.5),
            ShoeSizeRow(270.0, 42.5, 9.0, 10.0, 11.0),
            ShoeSizeRow(275.0, 43.0, 9.5, 10.5, 11.5),
            ShoeSizeRow(280.0, 44.0, 10.0, 11.0, 12.0),
            ShoeSizeRow(285.0, 44.5, 10.5, 11.5, 12.5),
            ShoeSizeRow(290.0, 45.5, 11.0, 12.0, 13.0),
            ShoeSizeRow(295.0, 46.0, 12.0, 13.0, 14.0),
            ShoeSizeRow(300.0, 47.0, 12.5, 13.5, 14.5),
            ShoeSizeRow(305.0, 47.5, 13.0, 14.0, 15.0),
            ShoeSizeRow(310.0, 48.5, 13.5, 14.5, 15.5),
            ShoeSizeRow(315.0, 49.0, 14.0, 15.0, 16.0),
            ShoeSizeRow(320.0, 50.0, 15.0, 16.0, 17.0)
        )
    }

    private val unitsByCategory: Map<UnitCategory, List<ConversionUnit>> by lazy(LazyThreadSafetyMode.NONE) {
        mapOf(
            UnitCategory.COOKING to listOf(
                ConversionUnit("tsp", "ч. л.", "tsp (5 ml)", 5.0),
                ConversionUnit("dsp", "дес. л.", "dsp (10 ml)", 10.0),
                ConversionUnit("tbsp", "ст. л.", "tbsp (15 ml)", 15.0),
                ConversionUnit("glass", "гранёный стакан", "glass (200 ml)", 200.0),
                ConversionUnit("cup_metric", "стакан (250 мл)", "metric cup (250 ml)", 250.0),
                ConversionUnit("ml", "мл", "ml", 1.0),
                ConversionUnit("l", "л", "L", 1000.0),
                ConversionUnit("us_tsp", "US tsp", "US tsp", 4.92892159375),
                ConversionUnit("us_tbsp", "US tbsp", "US tbsp", 14.78676478125),
                ConversionUnit("us_fl_oz", "US fl oz", "US fl oz", 29.5735295625),
                ConversionUnit("us_cup", "US cup", "US cup", 236.5882365),
                ConversionUnit("us_pt", "US pt", "US pt", 473.176473),
                ConversionUnit("imp_pt", "Imp pt (UK)", "Imp pt (UK)", 568.26125)
            ),
            UnitCategory.LENGTH to listOf(
                ConversionUnit("mm", "мм", "mm", 0.001),
                ConversionUnit("cm", "см", "cm", 0.01),
                ConversionUnit("dm", "дм", "dm", 0.1),
                ConversionUnit("m", "м", "m", 1.0),
                ConversionUnit("km", "км", "km", 1000.0),
                ConversionUnit("in", "дюйм (in)", "inch (in)", 0.0254),
                ConversionUnit("ft", "фут (ft)", "foot (ft)", 0.3048),
                ConversionUnit("yd", "ярд (yd)", "yard (yd)", 0.9144),
                ConversionUnit("mi", "миля (mi)", "mile (mi)", 1609.344),
                ConversionUnit("nmi", "мор. миля", "nautical mi (nmi)", 1852.0)
            ),
            UnitCategory.MASS to listOf(
                ConversionUnit("mg", "мг", "mg", 1e-6),
                ConversionUnit("g", "г", "g", 0.001),
                ConversionUnit("kg", "кг", "kg", 1.0),
                ConversionUnit("q", "ц (центнер)", "q (100 kg)", 100.0),
                ConversionUnit("t", "т", "t", 1000.0),
                ConversionUnit("oz", "унция (oz)", "ounce (oz)", 0.028349523125),
                ConversionUnit("lb", "фунт (lb)", "pound (lb)", 0.45359237)
            ),
            UnitCategory.TEMPERATURE to listOf(
                ConversionUnit("C", "°C", "°C", 1.0, 273.15),
                ConversionUnit("F", "°F", "°F", 5.0 / 9.0, 273.15 - 32.0 * 5.0 / 9.0),
                ConversionUnit("K", "K", "K", 1.0, 0.0)
            ),
            UnitCategory.VOLUME to listOf(
                ConversionUnit("ml", "мл", "ml", 1e-6),
                ConversionUnit("cm3", "см³", "cm³", 1e-6),
                ConversionUnit("l", "л", "L", 0.001),
                ConversionUnit("m3", "м³", "m³", 1.0),
                ConversionUnit("floz", "унция ж. (fl oz)", "fl oz (US)", 2.95735295625e-5),
                ConversionUnit("gal", "галлон (gal US)", "gallon (US)", 0.003785411784),
                ConversionUnit("gal_uk", "галлон (gal UK)", "gallon (UK)", 0.00454609)
            ),
            UnitCategory.AREA to listOf(
                ConversionUnit("mm2", "мм²", "mm²", 1e-6),
                ConversionUnit("cm2", "см²", "cm²", 1e-4),
                ConversionUnit("m2", "м²", "m²", 1.0),
                ConversionUnit("a", "ар (сотка)", "are (100 m²)", 100.0),
                ConversionUnit("ha", "гектар (га)", "hectare (ha)", 10_000.0),
                ConversionUnit("km2", "км²", "km²", 1_000_000.0),
                ConversionUnit("ft2", "фут² (ft²)", "ft²", 0.09290304),
                ConversionUnit("acre", "акр", "acre", 4046.8564224)
            ),
            UnitCategory.SPEED to listOf(
                ConversionUnit("mps", "м/с", "m/s", 1.0),
                ConversionUnit("kmh", "км/ч", "km/h", 1.0 / 3.6),
                ConversionUnit("mpm", "м/мин", "m/min", 1.0 / 60.0),
                ConversionUnit("kn", "узел (kn)", "knot (kn)", 1852.0 / 3600.0),
                ConversionUnit("mph", "миля/ч (mph)", "mph", 0.44704)
            ),
            UnitCategory.DATA to listOf(
                ConversionUnit("bit", "бит", "bit", 0.125),
                ConversionUnit("B", "байт (Б)", "byte (B)", 1.0),
                ConversionUnit("KB", "КБ", "KB", 1024.0),
                ConversionUnit("MB", "МБ", "MB", 1048576.0),
                ConversionUnit("GB", "ГБ", "GB", 1073741824.0),
                ConversionUnit("TB", "ТБ", "TB", 1099511627776.0)
            ),
            UnitCategory.SHOE_SIZE to listOf(
                ConversionUnit("mm", "стопа (мм)", "foot (mm)", 1.0),
                ConversionUnit("cm", "стопа (см)", "foot (cm)", 10.0),
                ConversionUnit("EU", "EU", "EU", 1.0),
                ConversionUnit("UK", "UK", "UK", 1.0),
                ConversionUnit("US_M", "US муж.", "US Men", 1.0),
                ConversionUnit("US_W", "US жен.", "US Women", 1.0)
            ),
            UnitCategory.RUNNING_PACE to listOf(
                ConversionUnit("min_km", "мин/км", "min/km", 1.0),
                ConversionUnit("min_mi", "мин/миля", "min/mi", 1.0),
                ConversionUnit("kmh", "км/ч", "km/h", 1.0),
                ConversionUnit("mph", "миль/ч", "mph", 1.0),
                ConversionUnit("mps", "м/с", "m/s", 1.0)
            ),
            UnitCategory.FUEL_ECONOMY to listOf(
                ConversionUnit("l100km", "л/100 км", "L/100 km", 1.0),
                ConversionUnit("kml", "км/л", "km/L", 1.0),
                ConversionUnit("mpg_us", "mpg US", "mpg US", 1.0),
                ConversionUnit("mpg_uk", "mpg UK", "mpg UK", 1.0)
            ),
            UnitCategory.FLOW_RATE to listOf(
                ConversionUnit("l_min", "л/мин", "L/min", 1.0),
                ConversionUnit("l_s", "л/с", "L/s", 60.0),
                ConversionUnit("l_h", "л/ч", "L/h", 1.0 / 60.0),
                ConversionUnit("m3_h", "м³/ч", "m³/h", 1000.0 / 60.0),
                ConversionUnit("m3_s", "м³/с", "m³/s", 60_000.0),
                ConversionUnit("gpm_us", "гал/мин (GPM US)", "GPM (US)", 3.785411784)
            ),
            UnitCategory.TYPOGRAPHY to listOf(
                ConversionUnit("px", "px (96 dpi)", "px (96 dpi)", 1.0 / 96.0),
                ConversionUnit("pt", "pt (1/72 in)", "pt (1/72 in)", 1.0 / 72.0),
                ConversionUnit("pc", "pc (пика)", "pica (pc)", 12.0 / 72.0),
                ConversionUnit("mm", "мм", "mm", 1.0 / 25.4),
                ConversionUnit("cm", "см", "cm", 10.0 / 25.4),
                ConversionUnit("in", "дюйм (in)", "inch (in)", 1.0)
            ),
            UnitCategory.TIME to listOf(
                ConversionUnit("ms", "мс", "ms", 0.001),
                ConversionUnit("s", "с", "s", 1.0),
                ConversionUnit("min", "мин", "min", 60.0),
                ConversionUnit("h", "ч", "h", 3600.0),
                ConversionUnit("d", "сут", "d", 86_400.0),
                ConversionUnit("wk", "нед", "wk", 604_800.0),
                ConversionUnit("yr", "год (365 дн.)", "year (365 d)", 31_536_000.0)
            ),
            UnitCategory.PRESSURE to listOf(
                ConversionUnit("Pa", "Па", "Pa", 1.0),
                ConversionUnit("kPa", "кПа", "kPa", 1000.0),
                ConversionUnit("MPa", "МПа", "MPa", 1_000_000.0),
                ConversionUnit("bar", "бар", "bar", 100_000.0),
                ConversionUnit("atm", "атм", "atm", 101_325.0),
                ConversionUnit("mmHg", "мм рт. ст.", "mmHg", 133.322387415),
                ConversionUnit("psi", "psi", "psi", 6894.757293168361)
            ),
            UnitCategory.ENERGY to listOf(
                ConversionUnit("J", "Дж", "J", 1.0),
                ConversionUnit("kJ", "кДж", "kJ", 1000.0),
                ConversionUnit("MJ", "МДж", "MJ", 1_000_000.0),
                ConversionUnit("cal", "кал", "cal", 4.184),
                ConversionUnit("kcal", "ккал", "kcal", 4184.0),
                ConversionUnit("Wh", "Вт·ч", "Wh", 3600.0),
                ConversionUnit("kWh", "кВт·ч", "kWh", 3_600_000.0),
                ConversionUnit("eV", "эВ (eV)", "eV", 1.602176634e-19)
            ),
            UnitCategory.POWER to listOf(
                ConversionUnit("W", "Вт", "W", 1.0),
                ConversionUnit("kW", "кВт", "kW", 1000.0),
                ConversionUnit("MW", "МВт", "MW", 1_000_000.0),
                ConversionUnit("hp", "л.с. (метрич.)", "hp (metric)", 735.49875),
                ConversionUnit("hp_mech", "л.с. (мех. hp)", "hp (mech.)", 745.69987158)
            ),
            UnitCategory.FREQUENCY to listOf(
                ConversionUnit("Hz", "Гц", "Hz", 1.0),
                ConversionUnit("kHz", "кГц", "kHz", 1000.0),
                ConversionUnit("MHz", "МГц", "MHz", 1_000_000.0),
                ConversionUnit("GHz", "ГГц", "GHz", 1_000_000_000.0)
            ),
            UnitCategory.ANGLE to listOf(
                ConversionUnit("deg", "°", "°", 1.0),
                ConversionUnit("rad", "рад", "rad", 180.0 / PI),
                ConversionUnit("grad", "град", "grad", 0.9),
                ConversionUnit("arcmin", "угл. мин (')", "arcmin (')", 1.0 / 60.0),
                ConversionUnit("arcsec", "угл. сек (\")", "arcsec (\")", 1.0 / 3600.0),
                ConversionUnit("rev", "оборот", "rev", 360.0)
            ),
            UnitCategory.FORCE to listOf(
                ConversionUnit("N", "Н", "N", 1.0),
                ConversionUnit("kN", "кН", "kN", 1000.0),
                ConversionUnit("MN", "МН", "MN", 1_000_000.0),
                ConversionUnit("dyn", "дин", "dyn", 1e-5),
                ConversionUnit("kgf", "кгс", "kgf", 9.80665),
                ConversionUnit("lbf", "фунт-сила (lbf)", "lbf", 4.4482216152605)
            ),
            UnitCategory.NETWORK_SPEED to listOf(
                ConversionUnit("bps", "бит/с", "bps", 1.0),
                ConversionUnit("kbps", "Кбит/с", "Kbps", 1_000.0),
                ConversionUnit("mbps", "Мбит/с", "Mbps", 1_000_000.0),
                ConversionUnit("gbps", "Гбит/с", "Gbps", 1_000_000_000.0),
                ConversionUnit("kBps", "КБ/с", "KB/s", 8_000.0),
                ConversionUnit("mBps", "МБ/с", "MB/s", 8_000_000.0),
                ConversionUnit("gBps", "ГБ/с", "GB/s", 8_000_000_000.0)
            ),
            UnitCategory.TORQUE to listOf(
                ConversionUnit("Nm", "Н·м", "N·m", 1.0),
                ConversionUnit("kgfm", "кгс·м", "kgf·m", 9.80665),
                ConversionUnit("lbft", "фунт-фут (lb·ft)", "lb·ft", 1.3558179483314004),
                ConversionUnit("lbin", "фунт-дюйм (lb·in)", "lb·in", 0.1129848290276167)
            ),
            UnitCategory.DENSITY to listOf(
                ConversionUnit("kgm3", "кг/м³", "kg/m³", 1.0),
                ConversionUnit("gcm3", "г/см³", "g/cm³", 1000.0),
                ConversionUnit("gl", "г/л", "g/L", 1.0),
                ConversionUnit("kgl", "кг/л", "kg/L", 1000.0),
                ConversionUnit("lbft3", "lb/ft³", "lb/ft³", 16.018463373960138)
            ),
            UnitCategory.ACCELERATION to listOf(
                ConversionUnit("mps2", "м/с²", "m/s²", 1.0),
                ConversionUnit("g", "g (9,80665)", "g (9.80665)", 9.80665),
                ConversionUnit("cmps2", "см/с²", "cm/s²", 0.01),
                ConversionUnit("ftps2", "ft/s²", "ft/s²", 0.3048)
            ),
            UnitCategory.NUMBER_BASE to listOf(
                ConversionUnit("DEC", "DEC (10)", "DEC (10)", 1.0, radix = 10),
                ConversionUnit("BIN", "BIN (2)", "BIN (2)", 1.0, radix = 2),
                ConversionUnit("OCT", "OCT (8)", "OCT (8)", 1.0, radix = 8),
                ConversionUnit("HEX", "HEX (16)", "HEX (16)", 1.0, radix = 16)
            )
        )
    }

    fun unitsFor(category: UnitCategory): List<ConversionUnit> =
        unitsByCategory[category].orEmpty()

    fun defaultPairFor(category: UnitCategory): Pair<ConversionUnit, ConversionUnit> {
        val units = unitsFor(category)
        return when (category) {
            UnitCategory.COOKING -> units.getOrElse(2) { units.first() } to units.getOrElse(0) { units.last() } // ст. л. -> ч. л.
            UnitCategory.LENGTH -> units.getOrElse(3) { units.first() } to units.getOrElse(4) { units.last() }
            UnitCategory.SHOE_SIZE -> units.getOrElse(0) { units.first() } to units.getOrElse(2) { units.last() } // mm -> EU
            UnitCategory.RUNNING_PACE -> units.getOrElse(0) { units.first() } to units.getOrElse(2) { units.last() } // мин/км -> км/ч
            UnitCategory.NUMBER_BASE -> units.getOrElse(0) { units.first() } to units.getOrElse(3) { units.last() }
            else -> units.first() to units.getOrElse(1) { units.last() }
        }
    }

    fun defaultSeedText(category: UnitCategory): String = when (category) {
        UnitCategory.COOKING -> "2"
        UnitCategory.SHOE_SIZE -> "275"
        UnitCategory.RUNNING_PACE -> "5"
        UnitCategory.NUMBER_BASE -> "255"
        else -> "1"
    }

    fun filterCategories(query: String): List<UnitCategory> {
        val q = query.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) return UnitCategory.entries
        return UnitCategory.entries.filter { cat ->
            cat.titleRu.lowercase(Locale.ROOT).contains(q) ||
                cat.titleEn.lowercase(Locale.ROOT).contains(q) ||
                unitsFor(cat).any { u ->
                    u.labelRu.lowercase(Locale.ROOT).contains(q) ||
                        u.labelEn.lowercase(Locale.ROOT).contains(q) ||
                        u.id.lowercase(Locale.ROOT).contains(q)
                }
        }
    }

    fun convert(value: Double, from: ConversionUnit, to: ConversionUnit): Double {
        if (!value.isFinite()) return Double.NaN
        if (from.id == to.id) return value
        val base = value * from.factorToBase + from.offsetToBase
        val result = (base - to.offsetToBase) / to.factorToBase
        val hasOffset = from.offsetToBase != 0.0 || to.offsetToBase != 0.0
        return if (hasOffset && abs(result) < 1e-12) 0.0 else result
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

    /** Nonlinear reciprocal conversion for fuel economy with zero and non-positive guards. */
    fun convertFuelEconomy(value: Double, fromId: String, toId: String): Double {
        if (!value.isFinite() || value <= 0.0) return Double.NaN
        if (fromId == toId) return value
        val kmPerLiter = when (fromId) {
            "kml" -> value
            "l100km" -> 100.0 / value
            "mpg_us" -> value * (100.0 / 235.214583)
            "mpg_uk" -> value * (100.0 / 282.480936)
            else -> return Double.NaN
        }
        if (!kmPerLiter.isFinite() || kmPerLiter <= 0.0) return Double.NaN
        return when (toId) {
            "kml" -> kmPerLiter
            "l100km" -> 100.0 / kmPerLiter
            "mpg_us" -> kmPerLiter * (235.214583 / 100.0)
            "mpg_uk" -> kmPerLiter * (282.480936 / 100.0)
            else -> Double.NaN
        }
    }

    /** Nonlinear running pace / speed conversion with non-positive guards. */
    fun convertRunningPace(value: Double, fromId: String, toId: String): Double {
        if (!value.isFinite() || value <= 0.0) return Double.NaN
        if (fromId == toId) return value
        val kmPerMile = 1.609344
        val speedKmh = when (fromId) {
            "kmh" -> value
            "mph" -> value * kmPerMile
            "mps" -> value * 3.6
            "min_km" -> 60.0 / value
            "min_mi" -> (60.0 * kmPerMile) / value
            else -> return Double.NaN
        }
        if (!speedKmh.isFinite() || speedKmh <= 0.0) return Double.NaN
        return when (toId) {
            "kmh" -> speedKmh
            "mph" -> speedKmh / kmPerMile
            "mps" -> speedKmh / 3.6
            "min_km" -> 60.0 / speedKmh
            "min_mi" -> (60.0 * kmPerMile) / speedKmh
            else -> Double.NaN
        }
    }

    fun formatPaceMmSs(minutes: Double): String? {
        if (!minutes.isFinite() || minutes <= 0.0 || minutes > 600.0) return null
        val totalSeconds = (minutes * 60.0).roundToInt()
        val mins = totalSeconds / 60
        val secs = totalSeconds % 60
        return "$mins:${secs.toString().padStart(2, '0')}"
    }

    private fun shoeMetric(row: ShoeSizeRow, unitId: String): Double = when (unitId) {
        "mm" -> row.mm
        "cm" -> row.mm / 10.0
        "EU" -> row.eu
        "UK" -> row.uk
        "US_M" -> row.usMen
        "US_W" -> row.usWomen
        else -> Double.NaN
    }

    /** ISO 19407:2023 piecewise-linear interpolation between official table points, NaN out of range. */
    fun convertShoeSize(value: Double, fromId: String, toId: String): Double {
        if (!value.isFinite()) return Double.NaN
        if (fromId !in setOf("mm", "cm", "EU", "UK", "US_M", "US_W")) return Double.NaN
        if (toId !in setOf("mm", "cm", "EU", "UK", "US_M", "US_W")) return Double.NaN
        val rows = shoeSizeTable
        val minVal = shoeMetric(rows.first(), fromId)
        val maxVal = shoeMetric(rows.last(), fromId)
        if (value < minVal - 1e-6 || value > maxVal + 1e-6) return Double.NaN
        if (fromId == toId) return value
        val clamped = value.coerceIn(minVal, maxVal)
        for (i in 0 until rows.lastIndex) {
            val a = shoeMetric(rows[i], fromId)
            val b = shoeMetric(rows[i + 1], fromId)
            if (clamped <= b + 1e-9 || i == rows.lastIndex - 1) {
                val t = if (abs(b - a) < 1e-12) 0.0 else ((clamped - a) / (b - a)).coerceIn(0.0, 1.0)
                val outA = shoeMetric(rows[i], toId)
                val outB = shoeMetric(rows[i + 1], toId)
                return outA + t * (outB - outA)
            }
        }
        return shoeMetric(rows.last(), toId)
    }

    fun shoeOutOfRangeHint(value: Double?, unitId: String, decimalSeparator: Char = ','): String? {
        if (value == null || !value.isFinite()) return null
        val rows = shoeSizeTable
        val minV = shoeMetric(rows.first(), unitId)
        val maxV = shoeMetric(rows.last(), unitId)
        if (!minV.isFinite() || !maxV.isFinite()) return null
        if (value in (minV - 1e-6)..(maxV + 1e-6)) return null
        val minFmt = formatValue(minV, 2, decimalSeparator)
        val maxFmt = formatValue(maxV, 2, decimalSeparator)
        return EngineStrings.t(
            ru = "Вне таблицы ISO 19407 ($minFmt…$maxFmt)",
            en = "Outside ISO 19407 table ($minFmt…$maxFmt)"
        )
    }

    /** Arbitrary-precision integer radix conversion (DEC/BIN/OCT/HEX) using BigInteger. */
    fun convertNumberBase(
        rawInput: String,
        fromRadix: Int,
        toRadix: Int,
        groupDigits: Boolean = true
    ): String? {
        if (fromRadix !in listOf(2, 8, 10, 16) || toRadix !in listOf(2, 8, 10, 16)) return null
        val cleaned = rawInput.trim()
            .replace('−', '-')
            .replace(" ", "")
            .replace("_", "")
        if (cleaned.isEmpty()) return null
        val parsed = runCatching { BigInteger(cleaned, fromRadix) }.getOrNull() ?: return null
        val negative = parsed.signum() < 0
        val mag = parsed.abs().toString(toRadix).uppercase(Locale.ROOT)
        val formattedMag = if (groupDigits) groupDigitsForRadix(mag, toRadix) else mag
        return if (negative) "−$formattedMag" else formattedMag
    }

    fun numberBaseToDecimal(rawInput: String, fromRadix: Int): String? =
        convertNumberBase(rawInput, fromRadix, 10, groupDigits = false)

    private fun groupDigitsForRadix(digits: String, radix: Int): String {
        val groupSize = when (radix) {
            2, 16 -> 4
            8 -> 3
            10 -> 3
            else -> return digits
        }
        if (digits.length <= groupSize) return digits
        val out = StringBuilder(digits.length + digits.length / groupSize)
        val firstLen = digits.length % groupSize
        var idx = 0
        if (firstLen > 0) {
            out.append(digits, 0, firstLen)
            idx = firstLen
        }
        while (idx < digits.length) {
            if (out.isNotEmpty()) out.append(' ')
            out.append(digits, idx, idx + groupSize)
            idx += groupSize
        }
        return out.toString()
    }

    fun convertClean(category: UnitCategory, value: Double, from: ConversionUnit, to: ConversionUnit): Double =
        when (category) {
            UnitCategory.TEMPERATURE -> convertTemperature(value, from.id, to.id)
            UnitCategory.FUEL_ECONOMY -> convertFuelEconomy(value, from.id, to.id)
            UnitCategory.RUNNING_PACE -> convertRunningPace(value, from.id, to.id)
            UnitCategory.SHOE_SIZE -> convertShoeSize(value, from.id, to.id)
            UnitCategory.NUMBER_BASE -> value
            else -> convert(value, from, to)
        }

    fun formatValue(value: Double, precision: Int = 8, decimalSeparator: Char = ','): String {
        if (!value.isFinite()) return "—"
        if (abs(value) < 1e-300) return "0"
        val formatted = if (abs(value) >= 1e12 || abs(value) < 1e-6) {
            "%.${precision.coerceIn(2, 10)}g".format(Locale.ROOT, value)
        } else {
            NumericExpressionEngine.formatApproximation(value, precision)
        }
        return MathDisplayFormatter.format(formatted, decimalSeparator)
    }
}
