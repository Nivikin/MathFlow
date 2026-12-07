package com.mathflow.app.engine

import java.math.BigDecimal
import java.math.BigInteger
import java.math.RoundingMode
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cbrt
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

enum class GeometryShape(val title: String, val supportsSides: Boolean = false) {
    CUBE("Куб"),
    BOX("Параллелепипед"),
    SPHERE("Шар"),
    CYLINDER("Цилиндр"),
    CONE("Конус"),
    FRUSTUM("Усеч. конус"),
    PYRAMID("Пирамида", supportsSides = true),
    PRISM("Призма", supportsSides = true),
    TETRAHEDRON("Тетраэдр"),
    TORUS("Тор")
}

data class GeometryGivenField(
    val key: String,
    val label: String,
    val defaultText: String
)

enum class GeometryGivenMode(
    val shape: GeometryShape,
    val title: String,
    val fields: List<GeometryGivenField>
) {
    CUBE_A(GeometryShape.CUBE, "Ребро a", listOf(GeometryGivenField("a", "Ребро a", "6"))),
    CUBE_V(GeometryShape.CUBE, "Объём", listOf(GeometryGivenField("v", "Объём V", "216"))),
    CUBE_S(GeometryShape.CUBE, "Площадь", listOf(GeometryGivenField("s", "Площадь S", "216"))),
    CUBE_D(GeometryShape.CUBE, "Диаг.", listOf(GeometryGivenField("d", "Диагональ d", "10"))),

    BOX_ABC(
        GeometryShape.BOX,
        "a, b, c",
        listOf(
            GeometryGivenField("a", "Длина a", "6"),
            GeometryGivenField("b", "Ширина b", "4"),
            GeometryGivenField("c", "Высота c", "5")
        )
    ),
    BOX_ABV(
        GeometryShape.BOX,
        "a, b и V",
        listOf(
            GeometryGivenField("a", "Длина a", "6"),
            GeometryGivenField("b", "Ширина b", "4"),
            GeometryGivenField("v", "Объём V", "120")
        )
    ),
    BOX_ABD(
        GeometryShape.BOX,
        "a, b и d",
        listOf(
            GeometryGivenField("a", "Длина a", "6"),
            GeometryGivenField("b", "Ширина b", "4"),
            GeometryGivenField("d", "Диагональ d", "9")
        )
    ),

    SPHERE_R(GeometryShape.SPHERE, "Радиус", listOf(GeometryGivenField("r", "Радиус R", "5"))),
    SPHERE_D(GeometryShape.SPHERE, "Диаметр", listOf(GeometryGivenField("d", "Диаметр D", "10"))),
    SPHERE_V(GeometryShape.SPHERE, "Объём", listOf(GeometryGivenField("v", "Объём V", "500"))),
    SPHERE_S(GeometryShape.SPHERE, "Площадь", listOf(GeometryGivenField("s", "Площадь S", "100"))),

    CYL_RH(
        GeometryShape.CYLINDER,
        "r и h",
        listOf(GeometryGivenField("r", "Радиус r", "3"), GeometryGivenField("h", "Высота h", "8"))
    ),
    CYL_RV(
        GeometryShape.CYLINDER,
        "r и V",
        listOf(GeometryGivenField("r", "Радиус r", "3"), GeometryGivenField("v", "Объём V", "200"))
    ),
    CYL_RS_LAT(
        GeometryShape.CYLINDER,
        "r и Sбок",
        listOf(GeometryGivenField("r", "Радиус r", "3"), GeometryGivenField("slat", "Бок. площ. Sбок", "150"))
    ),
    CYL_HV(
        GeometryShape.CYLINDER,
        "h и V",
        listOf(GeometryGivenField("h", "Высота h", "8"), GeometryGivenField("v", "Объём V", "200"))
    ),

    CONE_RH(
        GeometryShape.CONE,
        "r и h",
        listOf(GeometryGivenField("r", "Радиус r", "3"), GeometryGivenField("h", "Высота h", "8"))
    ),
    CONE_RL(
        GeometryShape.CONE,
        "r и l",
        listOf(GeometryGivenField("r", "Радиус r", "3"), GeometryGivenField("l", "Образующая l", "8,5"))
    ),
    CONE_HL(
        GeometryShape.CONE,
        "h и l",
        listOf(GeometryGivenField("h", "Высота h", "8"), GeometryGivenField("l", "Образующая l", "8,5"))
    ),
    CONE_RV(
        GeometryShape.CONE,
        "r и V",
        listOf(GeometryGivenField("r", "Радиус r", "3"), GeometryGivenField("v", "Объём V", "75"))
    ),

    FRUSTUM_RRH(
        GeometryShape.FRUSTUM,
        "R, r, h",
        listOf(
            GeometryGivenField("bigR", "Нижний рад. R", "5"),
            GeometryGivenField("smallR", "Верхний рад. r", "3"),
            GeometryGivenField("h", "Высота h", "7")
        )
    ),
    FRUSTUM_RRL(
        GeometryShape.FRUSTUM,
        "R, r, l",
        listOf(
            GeometryGivenField("bigR", "Нижний рад. R", "5"),
            GeometryGivenField("smallR", "Верхний рад. r", "3"),
            GeometryGivenField("l", "Образующая l", "7,5")
        )
    ),

    PYR_AH(
        GeometryShape.PYRAMID,
        "a и h",
        listOf(GeometryGivenField("a", "Сторона осн. a", "6"), GeometryGivenField("h", "Высота h", "8"))
    ),
    PYR_AL(
        GeometryShape.PYRAMID,
        "a и апоф. l",
        listOf(GeometryGivenField("a", "Сторона осн. a", "6"), GeometryGivenField("l", "Апофема l", "8,5"))
    ),
    PYR_AB(
        GeometryShape.PYRAMID,
        "a и ребро b",
        listOf(GeometryGivenField("a", "Сторона осн. a", "6"), GeometryGivenField("b", "Бок. ребро b", "9,5"))
    ),

    PRISM_AH(
        GeometryShape.PRISM,
        "a и h",
        listOf(GeometryGivenField("a", "Сторона осн. a", "5"), GeometryGivenField("h", "Высота h", "8"))
    ),
    PRISM_AV(
        GeometryShape.PRISM,
        "a и V",
        listOf(GeometryGivenField("a", "Сторона осн. a", "5"), GeometryGivenField("v", "Объём V", "200"))
    ),

    TET_A(GeometryShape.TETRAHEDRON, "Ребро a", listOf(GeometryGivenField("a", "Ребро a", "6"))),
    TET_H(GeometryShape.TETRAHEDRON, "Высота h", listOf(GeometryGivenField("h", "Высота h", "5"))),
    TET_V(GeometryShape.TETRAHEDRON, "Объём V", listOf(GeometryGivenField("v", "Объём V", "30"))),
    TET_S(GeometryShape.TETRAHEDRON, "Площадь S", listOf(GeometryGivenField("s", "Площадь S", "60"))),

    TORUS_RR(
        GeometryShape.TORUS,
        "R и r",
        listOf(
            GeometryGivenField("bigR", "Большой рад. R", "6"),
            GeometryGivenField("smallR", "Малый рад. r", "2")
        )
    );

    companion object {
        fun modesFor(shape: GeometryShape): List<GeometryGivenMode> =
            entries.filter { it.shape == shape }
    }
}

data class GeometryMetric(
    val id: String,
    val label: String,
    val symbol: String,
    val exactForm: String?,
    val decimalValue: String,
    val rawValue: Double
) {
    val displayText: String
        get() = if (!exactForm.isNullOrBlank() && exactForm != decimalValue) {
            "$exactForm  ($decimalValue)"
        } else {
            decimalValue
        }
}

data class GeometryModelDimensions(
    val shape: GeometryShape,
    val a: Double = 1.0,
    val b: Double = 1.0,
    val c: Double = 1.0,
    val radius: Double = 1.0,
    val secondaryRadius: Double = 0.5,
    val height: Double = 1.0,
    val slant: Double = 1.0,
    val diagonal: Double = 1.0,
    val sidesCount: Int = 4,
    val labelA: String = "",
    val labelB: String = "",
    val labelC: String = "",
    val labelRadius: String = "",
    val labelSecondaryRadius: String = "",
    val labelHeight: String = "",
    val labelSlant: String = "",
    val labelDiagonal: String = ""
)

data class Geometry3DResult(
    val shape: GeometryShape,
    val mode: GeometryGivenMode,
    val volume: GeometryMetric,
    val surfaceArea: GeometryMetric,
    val metrics: List<GeometryMetric>,
    val dimensions: GeometryModelDimensions
)

sealed interface Geometry3DOutcome {
    data class Success(val result: Geometry3DResult) : Geometry3DOutcome
    data class Error(val message: String) : Geometry3DOutcome
}

object Geometry3DEngine {
    private const val MAX_DIM = 1e9

    fun sidesOptionsFor(shape: GeometryShape): List<Int> = when (shape) {
        GeometryShape.PYRAMID -> listOf(3, 4, 6)
        GeometryShape.PRISM -> listOf(3, 4, 5, 6)
        else -> emptyList()
    }

    fun parsePositive(raw: String): Double? {
        val cleaned = raw.trim()
            .replace(" ", "")
            .replace("\u00A0", "")
            .replace("\u202F", "")
            .replace(',', '.')
            .replace('−', '-')
        if (cleaned.isEmpty()) return null
        val v = cleaned.toDoubleOrNull() ?: return null
        if (!v.isFinite() || v <= 0.0 || v > MAX_DIM * 1e6) return null
        return v
    }

    /**
     * Preserves the physical solid geometry when switching [targetMode] under "Дано:" by
     * pre-filling the new mode's fields from [previousResult] (rounded to 2 decimal places).
     */
    fun resolveModeSwitchInputs(
        targetMode: GeometryGivenMode,
        previousResult: Geometry3DResult?,
        decimalSeparator: Char
    ): Map<String, String> {
        fun localizedDefault(raw: String): String =
            if (decimalSeparator == '.') raw.replace(',', '.') else raw.replace('.', decimalSeparator)

        if (previousResult == null || previousResult.shape != targetMode.shape) {
            return targetMode.fields.associate { it.key to localizedDefault(it.defaultText) }
        }
        val byId = previousResult.metrics.associateBy { it.id }
        fun valueForKey(key: String): Double? = when (key) {
            "v" -> previousResult.volume.rawValue
            "s" -> previousResult.surfaceArea.rawValue
            "slat" -> byId["S_lat"]?.rawValue
            "bigR" -> byId["R"]?.rawValue
            "smallR" -> byId["r"]?.rawValue
            "r" -> (byId["r"] ?: byId["R"])?.rawValue
            "d" -> (byId["d"] ?: byId["D"])?.rawValue
            else -> byId[key]?.rawValue
        }?.takeIf { it.isFinite() && it > 0.0 }

        return targetMode.fields.associate { f ->
            val preserved = valueForKey(f.key)
            val text = if (preserved != null) {
                formatDecimal(preserved, decimalSeparator, 2)
            } else {
                localizedDefault(f.defaultText)
            }
            f.key to text
        }
    }

    fun calculate(
        mode: GeometryGivenMode,
        inputs: Map<String, Double>,
        sidesCount: Int = 4,
        angleMode: AngleMode = AngleMode.DEG,
        decimalSeparator: Char = ',',
        precision: Int = 6
    ): Geometry3DOutcome {
        val capPrec = precision.coerceIn(2, 10)
        for (f in mode.fields) {
            val v = inputs[f.key]
            if (v == null || !v.isFinite() || v <= 0.0) {
                return Geometry3DOutcome.Error("Введите положительное значение для «${f.label}»")
            }
        }
        return when (mode.shape) {
            GeometryShape.CUBE -> calcCube(mode, inputs, decimalSeparator, capPrec)
            GeometryShape.BOX -> calcBox(mode, inputs, decimalSeparator, capPrec)
            GeometryShape.SPHERE -> calcSphere(mode, inputs, decimalSeparator, capPrec)
            GeometryShape.CYLINDER -> calcCylinder(mode, inputs, decimalSeparator, capPrec)
            GeometryShape.CONE -> calcCone(mode, inputs, angleMode, decimalSeparator, capPrec)
            GeometryShape.FRUSTUM -> calcFrustum(mode, inputs, decimalSeparator, capPrec)
            GeometryShape.PYRAMID -> calcPyramid(mode, inputs, sidesCount, decimalSeparator, capPrec)
            GeometryShape.PRISM -> calcPrism(mode, inputs, sidesCount, decimalSeparator, capPrec)
            GeometryShape.TETRAHEDRON -> calcTetrahedron(mode, inputs, decimalSeparator, capPrec)
            GeometryShape.TORUS -> calcTorus(mode, inputs, decimalSeparator, capPrec)
        }
    }

    private fun calcCube(
        mode: GeometryGivenMode,
        inputs: Map<String, Double>,
        sep: Char,
        prec: Int
    ): Geometry3DOutcome {
        val a = when (mode) {
            GeometryGivenMode.CUBE_A -> inputs.getValue("a")
            GeometryGivenMode.CUBE_V -> cbrt(inputs.getValue("v"))
            GeometryGivenMode.CUBE_S -> sqrt(inputs.getValue("s") / 6.0)
            GeometryGivenMode.CUBE_D -> inputs.getValue("d") / sqrt(3.0)
            else -> return Geometry3DOutcome.Error("Неверный режим")
        }
        if (!a.isFinite() || a <= 0.0 || a > MAX_DIM) return overflowError()
        val v = a * a * a
        val sTotal = 6.0 * a * a
        val sFace = a * a
        val dFace = a * sqrt(2.0)
        val dSpace = a * sqrt(3.0)
        val rIn = a / 2.0
        val rOut = a * sqrt(3.0) / 2.0
        val edgeSum = 12.0 * a
        if (!v.isFinite() || !sTotal.isFinite()) return overflowError()

        val volMetric = metric("V", "Объём", "V", null, v, sep, prec)
        val areaMetric = metric("S", "Полная площадь", "S", null, sTotal, sep, prec)
        val dFaceExact = formatRootCoeff(a, 2, sep)
        val dSpaceExact = formatRootCoeff(a, 3, sep)
        val rOutExact = formatRootCoeff(a / 2.0, 3, sep)

        return Geometry3DOutcome.Success(
            Geometry3DResult(
                shape = GeometryShape.CUBE,
                mode = mode,
                volume = volMetric,
                surfaceArea = areaMetric,
                metrics = listOfNotNull(
                    metric("a", "Ребро куба", "a", null, a, sep, prec),
                    metric("S_face", "Площадь грани", "Sгр", null, sFace, sep, prec),
                    metric("d_face", "Диагональ грани", "dгр", dFaceExact, dFace, sep, prec),
                    metric("d", "Простр. диагональ", "d", dSpaceExact, dSpace, sep, prec),
                    metric("r_in", "Радиус впис. сферы", "rвп", formatFraction(a / 2.0), rIn, sep, prec),
                    metric("R_out", "Радиус опис. сферы", "Rоп", rOutExact, rOut, sep, prec),
                    metric("L", "Сумма всех рёбер", "L", null, edgeSum, sep, prec)
                ),
                dimensions = GeometryModelDimensions(
                    shape = GeometryShape.CUBE,
                    a = a,
                    b = a,
                    c = a,
                    diagonal = dSpace,
                    labelA = "a = ${compactVal(a, sep)}",
                    labelDiagonal = "d = ${compactVal(dSpace, sep)}"
                )
            )
        )
    }

    private fun calcBox(
        mode: GeometryGivenMode,
        inputs: Map<String, Double>,
        sep: Char,
        prec: Int
    ): Geometry3DOutcome {
        val a = inputs.getValue("a")
        val b = inputs.getValue("b")
        val c = when (mode) {
            GeometryGivenMode.BOX_ABC -> inputs.getValue("c")
            GeometryGivenMode.BOX_ABV -> inputs.getValue("v") / (a * b)
            GeometryGivenMode.BOX_ABD -> {
                val d = inputs.getValue("d")
                val minD = sqrt(a * a + b * b)
                if (d <= minD + 1e-12) {
                    return Geometry3DOutcome.Error("Диагональ d должна быть больше √(a² + b²) = ${compactVal(minD, sep)}")
                }
                sqrt((d * d - a * a - b * b).coerceAtLeast(0.0))
            }
            else -> return Geometry3DOutcome.Error("Неверный режим")
        }
        if (!c.isFinite() || c <= 0.0 || c > MAX_DIM || a > MAX_DIM || b > MAX_DIM) return overflowError()
        val v = a * b * c
        val sBase = a * b
        val sLat = 2.0 * c * (a + b)
        val sTotal = 2.0 * (a * b + b * c + a * c)
        val d = sqrt(a * a + b * b + c * c)
        val edgeSum = 4.0 * (a + b + c)
        if (!v.isFinite() || !sTotal.isFinite()) return overflowError()

        return Geometry3DOutcome.Success(
            Geometry3DResult(
                shape = GeometryShape.BOX,
                mode = mode,
                volume = metric("V", "Объём", "V", null, v, sep, prec),
                surfaceArea = metric("S", "Полная площадь", "Sполн", null, sTotal, sep, prec),
                metrics = listOf(
                    metric("a", "Длина", "a", null, a, sep, prec),
                    metric("b", "Ширина", "b", null, b, sep, prec),
                    metric("c", "Высота", "c", null, c, sep, prec),
                    metric("S_lat", "Боковая площадь", "Sбок", null, sLat, sep, prec),
                    metric("S_base", "Площадь основания", "Sосн", null, sBase, sep, prec),
                    metric("d", "Простр. диагональ", "d", null, d, sep, prec),
                    metric("L", "Сумма всех рёбер", "L", null, edgeSum, sep, prec)
                ),
                dimensions = GeometryModelDimensions(
                    shape = GeometryShape.BOX,
                    a = a,
                    b = b,
                    c = c,
                    diagonal = d,
                    labelA = "a = ${compactVal(a, sep)}",
                    labelB = "b = ${compactVal(b, sep)}",
                    labelC = "c = ${compactVal(c, sep)}",
                    labelDiagonal = "d = ${compactVal(d, sep)}"
                )
            )
        )
    }

    private fun calcSphere(
        mode: GeometryGivenMode,
        inputs: Map<String, Double>,
        sep: Char,
        prec: Int
    ): Geometry3DOutcome {
        val r = when (mode) {
            GeometryGivenMode.SPHERE_R -> inputs.getValue("r")
            GeometryGivenMode.SPHERE_D -> inputs.getValue("d") / 2.0
            GeometryGivenMode.SPHERE_V -> cbrt(3.0 * inputs.getValue("v") / (4.0 * PI))
            GeometryGivenMode.SPHERE_S -> sqrt(inputs.getValue("s") / (4.0 * PI))
            else -> return Geometry3DOutcome.Error("Неверный режим")
        }
        if (!r.isFinite() || r <= 0.0 || r > MAX_DIM) return overflowError()
        val d = 2.0 * r
        val vCoeff = (4.0 / 3.0) * r * r * r
        val sCoeff = 4.0 * r * r
        val cCoeff = 2.0 * r
        val greatCoeff = r * r
        val v = vCoeff * PI
        val s = sCoeff * PI
        if (!v.isFinite() || !s.isFinite()) return overflowError()

        return Geometry3DOutcome.Success(
            Geometry3DResult(
                shape = GeometryShape.SPHERE,
                mode = mode,
                volume = metric("V", "Объём", "V", formatPiCoeff(vCoeff, "π"), v, sep, prec),
                surfaceArea = metric("S", "Площадь сферы", "S", formatPiCoeff(sCoeff, "π"), s, sep, prec),
                metrics = listOf(
                    metric("R", "Радиус", "R", null, r, sep, prec),
                    metric("D", "Диаметр", "D", null, d, sep, prec),
                    metric("C", "Длина экватора", "C", formatPiCoeff(cCoeff, "π"), cCoeff * PI, sep, prec),
                    metric("S_circle", "Площадь больш. круга", "Sкр", formatPiCoeff(greatCoeff, "π"), greatCoeff * PI, sep, prec)
                ),
                dimensions = GeometryModelDimensions(
                    shape = GeometryShape.SPHERE,
                    radius = r,
                    labelRadius = "R = ${compactVal(r, sep)}"
                )
            )
        )
    }

    private fun calcCylinder(
        mode: GeometryGivenMode,
        inputs: Map<String, Double>,
        sep: Char,
        prec: Int
    ): Geometry3DOutcome {
        val r: Double
        val h: Double
        when (mode) {
            GeometryGivenMode.CYL_RH -> {
                r = inputs.getValue("r")
                h = inputs.getValue("h")
            }
            GeometryGivenMode.CYL_RV -> {
                r = inputs.getValue("r")
                h = inputs.getValue("v") / (PI * r * r)
            }
            GeometryGivenMode.CYL_RS_LAT -> {
                r = inputs.getValue("r")
                h = inputs.getValue("slat") / (2.0 * PI * r)
            }
            GeometryGivenMode.CYL_HV -> {
                h = inputs.getValue("h")
                r = sqrt(inputs.getValue("v") / (PI * h))
            }
            else -> return Geometry3DOutcome.Error("Неверный режим")
        }
        if (!r.isFinite() || !h.isFinite() || r <= 0.0 || h <= 0.0 || r > MAX_DIM || h > MAX_DIM) return overflowError()
        val vCoeff = r * r * h
        val sLatCoeff = 2.0 * r * h
        val sBaseCoeff = r * r
        val sTotCoeff = 2.0 * r * (r + h)
        val v = vCoeff * PI
        val sTot = sTotCoeff * PI
        if (!v.isFinite() || !sTot.isFinite()) return overflowError()

        return Geometry3DOutcome.Success(
            Geometry3DResult(
                shape = GeometryShape.CYLINDER,
                mode = mode,
                volume = metric("V", "Объём", "V", formatPiCoeff(vCoeff, "π"), v, sep, prec),
                surfaceArea = metric("S", "Полная площадь", "Sполн", formatPiCoeff(sTotCoeff, "π"), sTot, sep, prec),
                metrics = listOf(
                    metric("r", "Радиус основания", "r", null, r, sep, prec),
                    metric("D", "Диаметр основания", "D", null, 2.0 * r, sep, prec),
                    metric("h", "Высота", "h", null, h, sep, prec),
                    metric("S_lat", "Боковая площадь", "Sбок", formatPiCoeff(sLatCoeff, "π"), sLatCoeff * PI, sep, prec),
                    metric("S_base", "Площадь основания", "Sосн", formatPiCoeff(sBaseCoeff, "π"), sBaseCoeff * PI, sep, prec),
                    metric("S_ax", "Площадь осевого сеч.", "Sсеч", null, 2.0 * r * h, sep, prec)
                ),
                dimensions = GeometryModelDimensions(
                    shape = GeometryShape.CYLINDER,
                    radius = r,
                    height = h,
                    labelRadius = "r = ${compactVal(r, sep)}",
                    labelHeight = "h = ${compactVal(h, sep)}"
                )
            )
        )
    }

    private fun calcCone(
        mode: GeometryGivenMode,
        inputs: Map<String, Double>,
        angleMode: AngleMode,
        sep: Char,
        prec: Int
    ): Geometry3DOutcome {
        val r: Double
        val h: Double
        val l: Double
        when (mode) {
            GeometryGivenMode.CONE_RH -> {
                r = inputs.getValue("r")
                h = inputs.getValue("h")
                l = sqrt(r * r + h * h)
            }
            GeometryGivenMode.CONE_RL -> {
                r = inputs.getValue("r")
                l = inputs.getValue("l")
                if (l <= r + 1e-12) {
                    return Geometry3DOutcome.Error("Образующая l должна быть строго больше радиуса r")
                }
                h = sqrt((l * l - r * r).coerceAtLeast(0.0))
            }
            GeometryGivenMode.CONE_HL -> {
                h = inputs.getValue("h")
                l = inputs.getValue("l")
                if (l <= h + 1e-12) {
                    return Geometry3DOutcome.Error("Образующая l должна быть строго больше высоты h")
                }
                r = sqrt((l * l - h * h).coerceAtLeast(0.0))
            }
            GeometryGivenMode.CONE_RV -> {
                r = inputs.getValue("r")
                h = 3.0 * inputs.getValue("v") / (PI * r * r)
                l = sqrt(r * r + h * h)
            }
            else -> return Geometry3DOutcome.Error("Неверный режим")
        }
        if (!r.isFinite() || !h.isFinite() || !l.isFinite() || r <= 0.0 || h <= 0.0 || r > MAX_DIM || h > MAX_DIM) {
            return overflowError()
        }
        val vCoeff = (r * r * h) / 3.0
        val sBaseCoeff = r * r
        val sLatCoeff = r * l
        val sTotCoeff = r * (r + l)
        val apexRad = 2.0 * atan(r / h)
        val apexDisplay = if (angleMode == AngleMode.DEG) apexRad * 180.0 / PI else apexRad
        val apexSuffix = if (angleMode == AngleMode.DEG) "°" else " рад"

        return Geometry3DOutcome.Success(
            Geometry3DResult(
                shape = GeometryShape.CONE,
                mode = mode,
                volume = metric("V", "Объём", "V", formatPiCoeff(vCoeff, "π"), vCoeff * PI, sep, prec),
                surfaceArea = metric("S", "Полная площадь", "Sполн", formatPiCoeff(sTotCoeff, "π"), sTotCoeff * PI, sep, prec),
                metrics = listOf(
                    metric("r", "Радиус основания", "r", null, r, sep, prec),
                    metric("h", "Высота", "h", null, h, sep, prec),
                    metric("l", "Образующая", "l", null, l, sep, prec),
                    metric("S_lat", "Боковая площадь", "Sбок", formatPiCoeff(sLatCoeff, "π"), sLatCoeff * PI, sep, prec),
                    metric("S_base", "Площадь основания", "Sосн", formatPiCoeff(sBaseCoeff, "π"), sBaseCoeff * PI, sep, prec),
                    metric("alpha", "Угол при вершине", "α", "${formatDecimal(apexDisplay, sep, 4)}$apexSuffix", "${formatDecimal(apexDisplay, sep, 4)}$apexSuffix", apexDisplay)
                ),
                dimensions = GeometryModelDimensions(
                    shape = GeometryShape.CONE,
                    radius = r,
                    height = h,
                    slant = l,
                    labelRadius = "r = ${compactVal(r, sep)}",
                    labelHeight = "h = ${compactVal(h, sep)}",
                    labelSlant = "l = ${compactVal(l, sep)}"
                )
            )
        )
    }

    private fun calcFrustum(
        mode: GeometryGivenMode,
        inputs: Map<String, Double>,
        sep: Char,
        prec: Int
    ): Geometry3DOutcome {
        val bigR = inputs.getValue("bigR")
        val smallR = inputs.getValue("smallR")
        val h: Double
        val l: Double
        when (mode) {
            GeometryGivenMode.FRUSTUM_RRH -> {
                h = inputs.getValue("h")
                l = sqrt(h * h + (bigR - smallR).pow(2))
            }
            GeometryGivenMode.FRUSTUM_RRL -> {
                l = inputs.getValue("l")
                val minL = abs(bigR - smallR)
                if (l <= minL + 1e-12) {
                    return Geometry3DOutcome.Error("Образующая l должна быть больше |R − r| = ${compactVal(minL, sep)}")
                }
                h = sqrt((l * l - (bigR - smallR).pow(2)).coerceAtLeast(0.0))
            }
            else -> return Geometry3DOutcome.Error("Неверный режим")
        }
        if (!h.isFinite() || !l.isFinite() || h <= 0.0 || bigR > MAX_DIM || smallR > MAX_DIM || h > MAX_DIM) {
            return overflowError()
        }
        val vCoeff = h * (bigR * bigR + bigR * smallR + smallR * smallR) / 3.0
        val sLatCoeff = (bigR + smallR) * l
        val s1Coeff = bigR * bigR
        val s2Coeff = smallR * smallR
        val sTotCoeff = sLatCoeff + s1Coeff + s2Coeff

        return Geometry3DOutcome.Success(
            Geometry3DResult(
                shape = GeometryShape.FRUSTUM,
                mode = mode,
                volume = metric("V", "Объём", "V", formatPiCoeff(vCoeff, "π"), vCoeff * PI, sep, prec),
                surfaceArea = metric("S", "Полная площадь", "Sполн", formatPiCoeff(sTotCoeff, "π"), sTotCoeff * PI, sep, prec),
                metrics = listOf(
                    metric("R", "Нижний радиус", "R", null, bigR, sep, prec),
                    metric("r", "Верхний радиус", "r", null, smallR, sep, prec),
                    metric("h", "Высота", "h", null, h, sep, prec),
                    metric("l", "Образующая", "l", null, l, sep, prec),
                    metric("S_lat", "Боковая площадь", "Sбок", formatPiCoeff(sLatCoeff, "π"), sLatCoeff * PI, sep, prec),
                    metric("S1", "Площадь нижн. осн.", "S₁", formatPiCoeff(s1Coeff, "π"), s1Coeff * PI, sep, prec),
                    metric("S2", "Площадь верхн. осн.", "S₂", formatPiCoeff(s2Coeff, "π"), s2Coeff * PI, sep, prec)
                ),
                dimensions = GeometryModelDimensions(
                    shape = GeometryShape.FRUSTUM,
                    radius = bigR,
                    secondaryRadius = smallR,
                    height = h,
                    slant = l,
                    labelRadius = "R = ${compactVal(bigR, sep)}",
                    labelSecondaryRadius = "r = ${compactVal(smallR, sep)}",
                    labelHeight = "h = ${compactVal(h, sep)}",
                    labelSlant = "l = ${compactVal(l, sep)}"
                )
            )
        )
    }

    private fun calcPyramid(
        mode: GeometryGivenMode,
        inputs: Map<String, Double>,
        sidesCount: Int,
        sep: Char,
        prec: Int
    ): Geometry3DOutcome {
        val n = sidesCount.coerceIn(3, 8)
        val a = inputs.getValue("a")
        val rInBase = a / (2.0 * tan(PI / n))
        val rOutBase = a / (2.0 * sin(PI / n))
        val h: Double
        val apothem: Double
        val sideEdge: Double
        when (mode) {
            GeometryGivenMode.PYR_AH -> {
                h = inputs.getValue("h")
                apothem = sqrt(h * h + rInBase * rInBase)
                sideEdge = sqrt(h * h + rOutBase * rOutBase)
            }
            GeometryGivenMode.PYR_AL -> {
                apothem = inputs.getValue("l")
                if (apothem <= rInBase + 1e-12) {
                    return Geometry3DOutcome.Error("Апофема l должна быть больше rосн = ${compactVal(rInBase, sep)}")
                }
                h = sqrt((apothem * apothem - rInBase * rInBase).coerceAtLeast(0.0))
                sideEdge = sqrt(h * h + rOutBase * rOutBase)
            }
            GeometryGivenMode.PYR_AB -> {
                sideEdge = inputs.getValue("b")
                if (sideEdge <= rOutBase + 1e-12) {
                    return Geometry3DOutcome.Error("Бок. ребро b должно быть больше Rосн = ${compactVal(rOutBase, sep)}")
                }
                h = sqrt((sideEdge * sideEdge - rOutBase * rOutBase).coerceAtLeast(0.0))
                apothem = sqrt(h * h + rInBase * rInBase)
            }
            else -> return Geometry3DOutcome.Error("Неверный режим")
        }
        if (!h.isFinite() || h <= 0.0 || a > MAX_DIM || h > MAX_DIM) return overflowError()
        val sBase = n * a * a / (4.0 * tan(PI / n))
        val sLat = 0.5 * n * a * apothem
        val sTotal = sBase + sLat
        val v = sBase * h / 3.0

        return Geometry3DOutcome.Success(
            Geometry3DResult(
                shape = GeometryShape.PYRAMID,
                mode = mode,
                volume = metric("V", "Объём", "V", null, v, sep, prec),
                surfaceArea = metric("S", "Полная площадь", "Sполн", null, sTotal, sep, prec),
                metrics = listOf(
                    metric("a", "Сторона основания ($n-уг.)", "a", null, a, sep, prec),
                    metric("h", "Высота", "h", null, h, sep, prec),
                    metric("l", "Апофема", "l", null, apothem, sep, prec),
                    metric("b", "Боковое ребро", "b", null, sideEdge, sep, prec),
                    metric("S_lat", "Боковая площадь", "Sбок", null, sLat, sep, prec),
                    metric("S_base", "Площадь основания", "Sосн", null, sBase, sep, prec),
                    metric("r_base", "Радиус впис. окр. осн.", "rосн", null, rInBase, sep, prec),
                    metric("R_base", "Радиус опис. окр. осн.", "Rосн", null, rOutBase, sep, prec)
                ),
                dimensions = GeometryModelDimensions(
                    shape = GeometryShape.PYRAMID,
                    a = a,
                    radius = rOutBase,
                    height = h,
                    slant = apothem,
                    sidesCount = n,
                    labelA = "a = ${compactVal(a, sep)}",
                    labelHeight = "h = ${compactVal(h, sep)}",
                    labelSlant = "l = ${compactVal(apothem, sep)}"
                )
            )
        )
    }

    private fun calcPrism(
        mode: GeometryGivenMode,
        inputs: Map<String, Double>,
        sidesCount: Int,
        sep: Char,
        prec: Int
    ): Geometry3DOutcome {
        val n = sidesCount.coerceIn(3, 8)
        val a = inputs.getValue("a")
        val sBase = n * a * a / (4.0 * tan(PI / n))
        val h = when (mode) {
            GeometryGivenMode.PRISM_AH -> inputs.getValue("h")
            GeometryGivenMode.PRISM_AV -> inputs.getValue("v") / sBase
            else -> return Geometry3DOutcome.Error("Неверный режим")
        }
        if (!h.isFinite() || h <= 0.0 || a > MAX_DIM || h > MAX_DIM) return overflowError()
        val perim = n * a
        val sLat = perim * h
        val sTotal = 2.0 * sBase + sLat
        val v = sBase * h
        val rOutBase = a / (2.0 * sin(PI / n))
        val edgeSum = 2.0 * perim + n * h

        return Geometry3DOutcome.Success(
            Geometry3DResult(
                shape = GeometryShape.PRISM,
                mode = mode,
                volume = metric("V", "Объём", "V", null, v, sep, prec),
                surfaceArea = metric("S", "Полная площадь", "Sполн", null, sTotal, sep, prec),
                metrics = listOf(
                    metric("a", "Сторона основания ($n-уг.)", "a", null, a, sep, prec),
                    metric("h", "Высота", "h", null, h, sep, prec),
                    metric("P", "Периметр основания", "Pосн", null, perim, sep, prec),
                    metric("S_base", "Площадь основания", "Sосн", null, sBase, sep, prec),
                    metric("S_lat", "Боковая площадь", "Sбок", null, sLat, sep, prec),
                    metric("L", "Сумма всех рёбер", "L", null, edgeSum, sep, prec)
                ),
                dimensions = GeometryModelDimensions(
                    shape = GeometryShape.PRISM,
                    a = a,
                    radius = rOutBase,
                    height = h,
                    sidesCount = n,
                    labelA = "a = ${compactVal(a, sep)}",
                    labelHeight = "h = ${compactVal(h, sep)}"
                )
            )
        )
    }

    private fun calcTetrahedron(
        mode: GeometryGivenMode,
        inputs: Map<String, Double>,
        sep: Char,
        prec: Int
    ): Geometry3DOutcome {
        val a = when (mode) {
            GeometryGivenMode.TET_A -> inputs.getValue("a")
            GeometryGivenMode.TET_H -> inputs.getValue("h") * 3.0 / sqrt(6.0)
            GeometryGivenMode.TET_V -> cbrt(12.0 * inputs.getValue("v") / sqrt(2.0))
            GeometryGivenMode.TET_S -> sqrt(inputs.getValue("s") / sqrt(3.0))
            else -> return Geometry3DOutcome.Error("Неверный режим")
        }
        if (!a.isFinite() || a <= 0.0 || a > MAX_DIM) return overflowError()
        val h = a * sqrt(6.0) / 3.0
        val apothem = a * sqrt(3.0) / 2.0
        val s = a * a * sqrt(3.0)
        val v = a * a * a * sqrt(2.0) / 12.0
        val rIn = a * sqrt(6.0) / 12.0
        val rOut = a * sqrt(6.0) / 4.0
        if (!v.isFinite() || !s.isFinite()) return overflowError()

        return Geometry3DOutcome.Success(
            Geometry3DResult(
                shape = GeometryShape.TETRAHEDRON,
                mode = mode,
                volume = metric("V", "Объём", "V", formatRootCoeff(a * a * a / 12.0, 2, sep), v, sep, prec),
                surfaceArea = metric("S", "Полная площадь", "S", formatRootCoeff(a * a, 3, sep), s, sep, prec),
                metrics = listOf(
                    metric("a", "Ребро", "a", null, a, sep, prec),
                    metric("h", "Высота", "h", formatRootCoeff(a / 3.0, 6, sep), h, sep, prec),
                    metric("l", "Апофема грани", "m", formatRootCoeff(a / 2.0, 3, sep), apothem, sep, prec),
                    metric("r_in", "Радиус впис. сферы", "rвп", formatRootCoeff(a / 12.0, 6, sep), rIn, sep, prec),
                    metric("R_out", "Радиус опис. сферы", "Rоп", formatRootCoeff(a / 4.0, 6, sep), rOut, sep, prec)
                ),
                dimensions = GeometryModelDimensions(
                    shape = GeometryShape.TETRAHEDRON,
                    a = a,
                    height = h,
                    labelA = "a = ${compactVal(a, sep)}",
                    labelHeight = "h = ${compactVal(h, sep)}"
                )
            )
        )
    }

    private fun calcTorus(
        mode: GeometryGivenMode,
        inputs: Map<String, Double>,
        sep: Char,
        prec: Int
    ): Geometry3DOutcome {
        val bigR = inputs.getValue("bigR")
        val smallR = inputs.getValue("smallR")
        if (bigR <= smallR + 1e-12) {
            return Geometry3DOutcome.Error("Большой радиус R должен быть строго больше малого радиуса r")
        }
        if (bigR > MAX_DIM || smallR > MAX_DIM) return overflowError()
        val vCoeff = 2.0 * bigR * smallR * smallR
        val sCoeff = 4.0 * bigR * smallR
        val v = vCoeff * PI * PI
        val s = sCoeff * PI * PI
        if (!v.isFinite() || !s.isFinite()) return overflowError()

        return Geometry3DOutcome.Success(
            Geometry3DResult(
                shape = GeometryShape.TORUS,
                mode = mode,
                volume = metric("V", "Объём", "V", formatPiCoeff(vCoeff, "π²"), v, sep, prec),
                surfaceArea = metric("S", "Площадь поверхности", "S", formatPiCoeff(sCoeff, "π²"), s, sep, prec),
                metrics = listOf(
                    metric("R", "Большой радиус", "R", null, bigR, sep, prec),
                    metric("r", "Малый радиус трубки", "r", null, smallR, sep, prec),
                    metric("D_ext", "Внешний диаметр", "Dвнеш", null, 2.0 * (bigR + smallR), sep, prec),
                    metric("D_in", "Внутренний диаметр", "dотв", null, 2.0 * (bigR - smallR), sep, prec)
                ),
                dimensions = GeometryModelDimensions(
                    shape = GeometryShape.TORUS,
                    radius = bigR,
                    secondaryRadius = smallR,
                    labelRadius = "R = ${compactVal(bigR, sep)}",
                    labelSecondaryRadius = "r = ${compactVal(smallR, sep)}"
                )
            )
        )
    }

    private fun overflowError() = Geometry3DOutcome.Error("Слишком большие размеры фигуры — уменьшите значения")

    private fun metric(
        id: String,
        label: String,
        symbol: String,
        exactForm: String?,
        value: Double,
        sep: Char,
        prec: Int
    ): GeometryMetric = GeometryMetric(
        id = id,
        label = label,
        symbol = symbol,
        exactForm = exactForm,
        decimalValue = formatDecimal(value, sep, prec),
        rawValue = value
    )

    private fun formatMetricValue(raw: String, sep: Char): String = raw.replace('-', '−').replace('.', sep)

    private fun metric(
        id: String,
        label: String,
        symbol: String,
        exactForm: String?,
        decimalText: String,
        value: Double
    ): GeometryMetric = GeometryMetric(id, label, symbol, exactForm, decimalText, value)

    fun formatDecimal(value: Double, decimalSeparator: Char = ',', precision: Int = 6): String {
        if (!value.isFinite()) return "—"
        if (abs(value) < 1e-12) return "0"
        val formatted = if (abs(value) >= 1e12 || abs(value) < 1e-4) {
            String.format(Locale.ROOT, "%.${precision.coerceIn(2, 8)}g", value)
        } else {
            BigDecimal.valueOf(value)
                .setScale(precision.coerceIn(2, 8), RoundingMode.HALF_UP)
                .stripTrailingZeros()
                .toPlainString()
        }
        return if (decimalSeparator == '.') formatted.replace('-', '−')
        else formatted.replace('.', decimalSeparator).replace('-', '−')
    }

    private fun compactVal(value: Double, sep: Char): String = formatDecimal(value, sep, 2)

    private fun toSmallRationalOrNull(value: Double): Rational? {
        if (!value.isFinite() || value <= 0.0 || value > 1e6) return null
        val maxDen = 24
        for (den in 1..maxDen) {
            val scaled = value * den.toDouble()
            val rounded = kotlin.math.round(scaled)
            if (abs(scaled - rounded) < 1e-8) {
                val n = rounded.toLong()
                if (n > 0) return Rational.of(BigInteger.valueOf(n), BigInteger.valueOf(den.toLong()))
            }
        }
        return null
    }

    private fun formatFraction(value: Double): String? {
        val rat = toSmallRationalOrNull(value) ?: return null
        if (rat.isInteger()) return null
        return rat.toString().replace('-', '−')
    }

    private fun formatPiCoeff(coeff: Double, piSymbol: String): String? {
        val rat = toSmallRationalOrNull(coeff) ?: return null
        val num = rat.numerator
        val den = rat.denominator
        return when {
            num == BigInteger.ONE && den == BigInteger.ONE -> piSymbol
            den == BigInteger.ONE -> "$num$piSymbol"
            num == BigInteger.ONE -> "$piSymbol/$den"
            else -> "$num$piSymbol/$den"
        }
    }

    private fun formatRootCoeff(coeff: Double, radicand: Int, sep: Char): String? {
        val rat = toSmallRationalOrNull(coeff) ?: return null
        val num = rat.numerator
        val den = rat.denominator
        val rad = "√$radicand"
        return when {
            num == BigInteger.ONE && den == BigInteger.ONE -> rad
            den == BigInteger.ONE -> "$num$rad"
            num == BigInteger.ONE -> "$rad/$den"
            else -> "$num$rad/$den"
        }
    }
}
