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

enum class GeometryShape(
    private val titleRu: String,
    private val titleEn: String,
    val supportsSides: Boolean = false
) {
    CUBE("Куб", "Cube"),
    BOX("Параллелепипед", "Cuboid"),
    SPHERE("Шар", "Sphere"),
    CYLINDER("Цилиндр", "Cylinder"),
    CONE("Конус", "Cone"),
    FRUSTUM("Усеч. конус", "Frustum"),
    PYRAMID("Пирамида", "Pyramid", supportsSides = true),
    PRISM("Призма", "Prism", supportsSides = true),
    TETRAHEDRON("Тетраэдр", "Tetrahedron"),
    TORUS("Тор", "Torus");

    val title: String get() = EngineStrings.t(titleRu, titleEn)
}

data class GeometryGivenField(
    val key: String,
    private val labelRu: String,
    private val labelEn: String,
    val defaultText: String
) {
    val label: String get() = EngineStrings.t(labelRu, labelEn)
}

enum class GeometryGivenMode(
    val shape: GeometryShape,
    private val titleRu: String,
    private val titleEn: String,
    val fields: List<GeometryGivenField>
) {
    CUBE_A(
        GeometryShape.CUBE,
        "Ребро a",
        "Edge a",
        listOf(GeometryGivenField("a", "Ребро a", "Edge a", "6"))
    ),
    CUBE_V(
        GeometryShape.CUBE,
        "Объём",
        "Volume",
        listOf(GeometryGivenField("v", "Объём V", "Volume V", "216"))
    ),
    CUBE_S(
        GeometryShape.CUBE,
        "Площадь",
        "Area",
        listOf(GeometryGivenField("s", "Площадь S", "Area S", "216"))
    ),
    CUBE_D(
        GeometryShape.CUBE,
        "Диаг.",
        "Diag.",
        listOf(GeometryGivenField("d", "Диагональ d", "Diagonal d", "10"))
    ),

    BOX_ABC(
        GeometryShape.BOX,
        "a, b, c",
        "a, b, c",
        listOf(
            GeometryGivenField("a", "Длина a", "Length a", "6"),
            GeometryGivenField("b", "Ширина b", "Width b", "4"),
            GeometryGivenField("c", "Высота c", "Height c", "5")
        )
    ),
    BOX_ABV(
        GeometryShape.BOX,
        "a, b и V",
        "a, b & V",
        listOf(
            GeometryGivenField("a", "Длина a", "Length a", "6"),
            GeometryGivenField("b", "Ширина b", "Width b", "4"),
            GeometryGivenField("v", "Объём V", "Volume V", "120")
        )
    ),
    BOX_ABD(
        GeometryShape.BOX,
        "a, b и d",
        "a, b & d",
        listOf(
            GeometryGivenField("a", "Длина a", "Length a", "6"),
            GeometryGivenField("b", "Ширина b", "Width b", "4"),
            GeometryGivenField("d", "Диагональ d", "Diagonal d", "9")
        )
    ),

    SPHERE_R(
        GeometryShape.SPHERE,
        "Радиус",
        "Radius",
        listOf(GeometryGivenField("r", "Радиус R", "Radius R", "5"))
    ),
    SPHERE_D(
        GeometryShape.SPHERE,
        "Диаметр",
        "Diameter",
        listOf(GeometryGivenField("d", "Диаметр D", "Diameter D", "10"))
    ),
    SPHERE_V(
        GeometryShape.SPHERE,
        "Объём",
        "Volume",
        listOf(GeometryGivenField("v", "Объём V", "Volume V", "500"))
    ),
    SPHERE_S(
        GeometryShape.SPHERE,
        "Площадь",
        "Area",
        listOf(GeometryGivenField("s", "Площадь S", "Area S", "100"))
    ),

    CYL_RH(
        GeometryShape.CYLINDER,
        "r и h",
        "r & h",
        listOf(
            GeometryGivenField("r", "Радиус r", "Radius r", "3"),
            GeometryGivenField("h", "Высота h", "Height h", "8")
        )
    ),
    CYL_RV(
        GeometryShape.CYLINDER,
        "r и V",
        "r & V",
        listOf(
            GeometryGivenField("r", "Радиус r", "Radius r", "3"),
            GeometryGivenField("v", "Объём V", "Volume V", "200")
        )
    ),
    CYL_RS_LAT(
        GeometryShape.CYLINDER,
        "r и Sбок",
        "r & S_lat",
        listOf(
            GeometryGivenField("r", "Радиус r", "Radius r", "3"),
            GeometryGivenField("slat", "Бок. площ. Sбок", "Lat. area S_lat", "150")
        )
    ),
    CYL_HV(
        GeometryShape.CYLINDER,
        "h и V",
        "h & V",
        listOf(
            GeometryGivenField("h", "Высота h", "Height h", "8"),
            GeometryGivenField("v", "Объём V", "Volume V", "200")
        )
    ),

    CONE_RH(
        GeometryShape.CONE,
        "r и h",
        "r & h",
        listOf(
            GeometryGivenField("r", "Радиус r", "Radius r", "3"),
            GeometryGivenField("h", "Высота h", "Height h", "8")
        )
    ),
    CONE_RL(
        GeometryShape.CONE,
        "r и l",
        "r & l",
        listOf(
            GeometryGivenField("r", "Радиус r", "Radius r", "3"),
            GeometryGivenField("l", "Образующая l", "Slant height l", "8,5")
        )
    ),
    CONE_HL(
        GeometryShape.CONE,
        "h и l",
        "h & l",
        listOf(
            GeometryGivenField("h", "Высота h", "Height h", "8"),
            GeometryGivenField("l", "Образующая l", "Slant height l", "8,5")
        )
    ),
    CONE_RV(
        GeometryShape.CONE,
        "r и V",
        "r & V",
        listOf(
            GeometryGivenField("r", "Радиус r", "Radius r", "3"),
            GeometryGivenField("v", "Объём V", "Volume V", "75")
        )
    ),

    FRUSTUM_RRH(
        GeometryShape.FRUSTUM,
        "R, r, h",
        "R, r, h",
        listOf(
            GeometryGivenField("bigR", "Нижний рад. R", "Bottom rad. R", "5"),
            GeometryGivenField("smallR", "Верхний рад. r", "Top rad. r", "3"),
            GeometryGivenField("h", "Высота h", "Height h", "7")
        )
    ),
    FRUSTUM_RRL(
        GeometryShape.FRUSTUM,
        "R, r, l",
        "R, r, l",
        listOf(
            GeometryGivenField("bigR", "Нижний рад. R", "Bottom rad. R", "5"),
            GeometryGivenField("smallR", "Верхний рад. r", "Top rad. r", "3"),
            GeometryGivenField("l", "Образующая l", "Slant height l", "7,5")
        )
    ),

    PYR_AH(
        GeometryShape.PYRAMID,
        "a и h",
        "a & h",
        listOf(
            GeometryGivenField("a", "Сторона осн. a", "Base edge a", "6"),
            GeometryGivenField("h", "Высота h", "Height h", "8")
        )
    ),
    PYR_AL(
        GeometryShape.PYRAMID,
        "a и апоф. l",
        "a & slant l",
        listOf(
            GeometryGivenField("a", "Сторона осн. a", "Base edge a", "6"),
            GeometryGivenField("l", "Апофема l", "Slant height l", "8,5")
        )
    ),
    PYR_AB(
        GeometryShape.PYRAMID,
        "a и ребро b",
        "a & edge b",
        listOf(
            GeometryGivenField("a", "Сторона осн. a", "Base edge a", "6"),
            GeometryGivenField("b", "Бок. ребро b", "Lateral edge b", "9,5")
        )
    ),

    PRISM_AH(
        GeometryShape.PRISM,
        "a и h",
        "a & h",
        listOf(
            GeometryGivenField("a", "Сторона осн. a", "Base edge a", "5"),
            GeometryGivenField("h", "Высота h", "Height h", "8")
        )
    ),
    PRISM_AV(
        GeometryShape.PRISM,
        "a и V",
        "a & V",
        listOf(
            GeometryGivenField("a", "Сторона осн. a", "Base edge a", "5"),
            GeometryGivenField("v", "Объём V", "Volume V", "200")
        )
    ),

    TET_A(
        GeometryShape.TETRAHEDRON,
        "Ребро a",
        "Edge a",
        listOf(GeometryGivenField("a", "Ребро a", "Edge a", "6"))
    ),
    TET_H(
        GeometryShape.TETRAHEDRON,
        "Высота h",
        "Height h",
        listOf(GeometryGivenField("h", "Высота h", "Height h", "5"))
    ),
    TET_V(
        GeometryShape.TETRAHEDRON,
        "Объём V",
        "Volume V",
        listOf(GeometryGivenField("v", "Объём V", "Volume V", "30"))
    ),
    TET_S(
        GeometryShape.TETRAHEDRON,
        "Площадь S",
        "Area S",
        listOf(GeometryGivenField("s", "Площадь S", "Area S", "60"))
    ),

    TORUS_RR(
        GeometryShape.TORUS,
        "R и r",
        "R & r",
        listOf(
            GeometryGivenField("bigR", "Большой рад. R", "Major rad. R", "6"),
            GeometryGivenField("smallR", "Малый рад. r", "Minor rad. r", "2")
        )
    );

    val title: String get() = EngineStrings.t(titleRu, titleEn)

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
                return Geometry3DOutcome.Error(
                    EngineStrings.t(
                        "Введите положительное значение для «${f.label}»",
                        "Enter a positive value for \"${f.label}\""
                    )
                )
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
            else -> return invalidModeError()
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

        val volMetric = metric("V", EngineStrings.t("Объём", "Volume"), "V", null, v, sep, prec)
        val areaMetric = metric("S", EngineStrings.t("Полная площадь", "Total surface area"), "S", null, sTotal, sep, prec)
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
                    metric("a", EngineStrings.t("Ребро куба", "Cube edge"), "a", null, a, sep, prec),
                    metric("S_face", EngineStrings.t("Площадь грани", "Face area"), EngineStrings.t("Sгр", "S_face"), null, sFace, sep, prec),
                    metric("d_face", EngineStrings.t("Диагональ грани", "Face diagonal"), EngineStrings.t("dгр", "d_face"), dFaceExact, dFace, sep, prec),
                    metric("d", EngineStrings.t("Простр. диагональ", "Space diagonal"), "d", dSpaceExact, dSpace, sep, prec),
                    metric("r_in", EngineStrings.t("Радиус впис. сферы", "Inscribed sphere radius"), EngineStrings.t("rвп", "r_in"), formatFraction(a / 2.0), rIn, sep, prec),
                    metric("R_out", EngineStrings.t("Радиус опис. сферы", "Circumscribed sphere radius"), EngineStrings.t("Rоп", "R_out"), rOutExact, rOut, sep, prec),
                    metric("L", EngineStrings.t("Сумма всех рёбер", "Total edge length"), "L", null, edgeSum, sep, prec)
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
                    return Geometry3DOutcome.Error(
                        EngineStrings.t(
                            "Диагональ d должна быть больше √(a² + b²) = ${compactVal(minD, sep)}",
                            "Diagonal d must be greater than √(a² + b²) = ${compactVal(minD, sep)}"
                        )
                    )
                }
                sqrt((d * d - a * a - b * b).coerceAtLeast(0.0))
            }
            else -> return invalidModeError()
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
                volume = metric("V", EngineStrings.t("Объём", "Volume"), "V", null, v, sep, prec),
                surfaceArea = metric("S", EngineStrings.t("Полная площадь", "Total surface area"), EngineStrings.t("Sполн", "S_tot"), null, sTotal, sep, prec),
                metrics = listOf(
                    metric("a", EngineStrings.t("Длина", "Length"), "a", null, a, sep, prec),
                    metric("b", EngineStrings.t("Ширина", "Width"), "b", null, b, sep, prec),
                    metric("c", EngineStrings.t("Высота", "Height"), "c", null, c, sep, prec),
                    metric("S_lat", EngineStrings.t("Боковая площадь", "Lateral surface area"), EngineStrings.t("Sбок", "S_lat"), null, sLat, sep, prec),
                    metric("S_base", EngineStrings.t("Площадь основания", "Base area"), EngineStrings.t("Sосн", "S_base"), null, sBase, sep, prec),
                    metric("d", EngineStrings.t("Простр. диагональ", "Space diagonal"), "d", null, d, sep, prec),
                    metric("L", EngineStrings.t("Сумма всех рёбер", "Total edge length"), "L", null, edgeSum, sep, prec)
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
            else -> return invalidModeError()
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
                volume = metric("V", EngineStrings.t("Объём", "Volume"), "V", formatPiCoeff(vCoeff, "π"), v, sep, prec),
                surfaceArea = metric("S", EngineStrings.t("Площадь сферы", "Sphere surface area"), "S", formatPiCoeff(sCoeff, "π"), s, sep, prec),
                metrics = listOf(
                    metric("R", EngineStrings.t("Радиус", "Radius"), "R", null, r, sep, prec),
                    metric("D", EngineStrings.t("Диаметр", "Diameter"), "D", null, d, sep, prec),
                    metric("C", EngineStrings.t("Длина экватора", "Great circle circumference"), "C", formatPiCoeff(cCoeff, "π"), cCoeff * PI, sep, prec),
                    metric("S_circle", EngineStrings.t("Площадь больш. круга", "Great circle area"), EngineStrings.t("Sкр", "S_circ"), formatPiCoeff(greatCoeff, "π"), greatCoeff * PI, sep, prec)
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
            else -> return invalidModeError()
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
                volume = metric("V", EngineStrings.t("Объём", "Volume"), "V", formatPiCoeff(vCoeff, "π"), v, sep, prec),
                surfaceArea = metric("S", EngineStrings.t("Полная площадь", "Total surface area"), EngineStrings.t("Sполн", "S_tot"), formatPiCoeff(sTotCoeff, "π"), sTot, sep, prec),
                metrics = listOf(
                    metric("r", EngineStrings.t("Радиус основания", "Base radius"), "r", null, r, sep, prec),
                    metric("D", EngineStrings.t("Диаметр основания", "Base diameter"), "D", null, 2.0 * r, sep, prec),
                    metric("h", EngineStrings.t("Высота", "Height"), "h", null, h, sep, prec),
                    metric("S_lat", EngineStrings.t("Боковая площадь", "Lateral surface area"), EngineStrings.t("Sбок", "S_lat"), formatPiCoeff(sLatCoeff, "π"), sLatCoeff * PI, sep, prec),
                    metric("S_base", EngineStrings.t("Площадь основания", "Base area"), EngineStrings.t("Sосн", "S_base"), formatPiCoeff(sBaseCoeff, "π"), sBaseCoeff * PI, sep, prec),
                    metric("S_ax", EngineStrings.t("Площадь осевого сеч.", "Axial cross-section area"), EngineStrings.t("Sсеч", "S_ax"), null, 2.0 * r * h, sep, prec)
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
                    return Geometry3DOutcome.Error(
                        EngineStrings.t(
                            "Образующая l должна быть строго больше радиуса r",
                            "Slant height l must be strictly greater than radius r"
                        )
                    )
                }
                h = sqrt((l * l - r * r).coerceAtLeast(0.0))
            }
            GeometryGivenMode.CONE_HL -> {
                h = inputs.getValue("h")
                l = inputs.getValue("l")
                if (l <= h + 1e-12) {
                    return Geometry3DOutcome.Error(
                        EngineStrings.t(
                            "Образующая l должна быть строго больше высоты h",
                            "Slant height l must be strictly greater than height h"
                        )
                    )
                }
                r = sqrt((l * l - h * h).coerceAtLeast(0.0))
            }
            GeometryGivenMode.CONE_RV -> {
                r = inputs.getValue("r")
                h = 3.0 * inputs.getValue("v") / (PI * r * r)
                l = sqrt(r * r + h * h)
            }
            else -> return invalidModeError()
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
        val apexSuffix = if (angleMode == AngleMode.DEG) "°" else EngineStrings.t(" рад", " rad")

        return Geometry3DOutcome.Success(
            Geometry3DResult(
                shape = GeometryShape.CONE,
                mode = mode,
                volume = metric("V", EngineStrings.t("Объём", "Volume"), "V", formatPiCoeff(vCoeff, "π"), vCoeff * PI, sep, prec),
                surfaceArea = metric("S", EngineStrings.t("Полная площадь", "Total surface area"), EngineStrings.t("Sполн", "S_tot"), formatPiCoeff(sTotCoeff, "π"), sTotCoeff * PI, sep, prec),
                metrics = listOf(
                    metric("r", EngineStrings.t("Радиус основания", "Base radius"), "r", null, r, sep, prec),
                    metric("h", EngineStrings.t("Высота", "Height"), "h", null, h, sep, prec),
                    metric("l", EngineStrings.t("Образующая", "Slant height"), "l", null, l, sep, prec),
                    metric("S_lat", EngineStrings.t("Боковая площадь", "Lateral surface area"), EngineStrings.t("Sбок", "S_lat"), formatPiCoeff(sLatCoeff, "π"), sLatCoeff * PI, sep, prec),
                    metric("S_base", EngineStrings.t("Площадь основания", "Base area"), EngineStrings.t("Sосн", "S_base"), formatPiCoeff(sBaseCoeff, "π"), sBaseCoeff * PI, sep, prec),
                    metric("alpha", EngineStrings.t("Угол при вершине", "Apex angle"), "α", "${formatDecimal(apexDisplay, sep, 4)}$apexSuffix", "${formatDecimal(apexDisplay, sep, 4)}$apexSuffix", apexDisplay)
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
                    return Geometry3DOutcome.Error(
                        EngineStrings.t(
                            "Образующая l должна быть больше |R − r| = ${compactVal(minL, sep)}",
                            "Slant height l must be greater than |R − r| = ${compactVal(minL, sep)}"
                        )
                    )
                }
                h = sqrt((l * l - (bigR - smallR).pow(2)).coerceAtLeast(0.0))
            }
            else -> return invalidModeError()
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
                volume = metric("V", EngineStrings.t("Объём", "Volume"), "V", formatPiCoeff(vCoeff, "π"), vCoeff * PI, sep, prec),
                surfaceArea = metric("S", EngineStrings.t("Полная площадь", "Total surface area"), EngineStrings.t("Sполн", "S_tot"), formatPiCoeff(sTotCoeff, "π"), sTotCoeff * PI, sep, prec),
                metrics = listOf(
                    metric("R", EngineStrings.t("Нижний радиус", "Bottom radius"), "R", null, bigR, sep, prec),
                    metric("r", EngineStrings.t("Верхний радиус", "Top radius"), "r", null, smallR, sep, prec),
                    metric("h", EngineStrings.t("Высота", "Height"), "h", null, h, sep, prec),
                    metric("l", EngineStrings.t("Образующая", "Slant height"), "l", null, l, sep, prec),
                    metric("S_lat", EngineStrings.t("Боковая площадь", "Lateral surface area"), EngineStrings.t("Sбок", "S_lat"), formatPiCoeff(sLatCoeff, "π"), sLatCoeff * PI, sep, prec),
                    metric("S1", EngineStrings.t("Площадь нижн. осн.", "Bottom base area"), "S₁", formatPiCoeff(s1Coeff, "π"), s1Coeff * PI, sep, prec),
                    metric("S2", EngineStrings.t("Площадь верхн. осн.", "Top base area"), "S₂", formatPiCoeff(s2Coeff, "π"), s2Coeff * PI, sep, prec)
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
                    return Geometry3DOutcome.Error(
                        EngineStrings.t(
                            "Апофема l должна быть больше rосн = ${compactVal(rInBase, sep)}",
                            "Slant height l must be greater than r_base = ${compactVal(rInBase, sep)}"
                        )
                    )
                }
                h = sqrt((apothem * apothem - rInBase * rInBase).coerceAtLeast(0.0))
                sideEdge = sqrt(h * h + rOutBase * rOutBase)
            }
            GeometryGivenMode.PYR_AB -> {
                sideEdge = inputs.getValue("b")
                if (sideEdge <= rOutBase + 1e-12) {
                    return Geometry3DOutcome.Error(
                        EngineStrings.t(
                            "Бок. ребро b должно быть больше Rосн = ${compactVal(rOutBase, sep)}",
                            "Lateral edge b must be greater than R_base = ${compactVal(rOutBase, sep)}"
                        )
                    )
                }
                h = sqrt((sideEdge * sideEdge - rOutBase * rOutBase).coerceAtLeast(0.0))
                apothem = sqrt(h * h + rInBase * rInBase)
            }
            else -> return invalidModeError()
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
                volume = metric("V", EngineStrings.t("Объём", "Volume"), "V", null, v, sep, prec),
                surfaceArea = metric("S", EngineStrings.t("Полная площадь", "Total surface area"), EngineStrings.t("Sполн", "S_tot"), null, sTotal, sep, prec),
                metrics = listOf(
                    metric("a", EngineStrings.t("Сторона основания ($n-уг.)", "Base edge ($n-gon)"), "a", null, a, sep, prec),
                    metric("h", EngineStrings.t("Высота", "Height"), "h", null, h, sep, prec),
                    metric("l", EngineStrings.t("Апофема", "Slant height"), "l", null, apothem, sep, prec),
                    metric("b", EngineStrings.t("Боковое ребро", "Lateral edge"), "b", null, sideEdge, sep, prec),
                    metric("S_lat", EngineStrings.t("Боковая площадь", "Lateral surface area"), EngineStrings.t("Sбок", "S_lat"), null, sLat, sep, prec),
                    metric("S_base", EngineStrings.t("Площадь основания", "Base area"), EngineStrings.t("Sосн", "S_base"), null, sBase, sep, prec),
                    metric("r_base", EngineStrings.t("Радиус впис. окр. осн.", "Base inradius"), EngineStrings.t("rосн", "r_base"), null, rInBase, sep, prec),
                    metric("R_base", EngineStrings.t("Радиус опис. окр. осн.", "Base circumradius"), EngineStrings.t("Rосн", "R_base"), null, rOutBase, sep, prec)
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
            else -> return invalidModeError()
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
                volume = metric("V", EngineStrings.t("Объём", "Volume"), "V", null, v, sep, prec),
                surfaceArea = metric("S", EngineStrings.t("Полная площадь", "Total surface area"), EngineStrings.t("Sполн", "S_tot"), null, sTotal, sep, prec),
                metrics = listOf(
                    metric("a", EngineStrings.t("Сторона основания ($n-уг.)", "Base edge ($n-gon)"), "a", null, a, sep, prec),
                    metric("h", EngineStrings.t("Высота", "Height"), "h", null, h, sep, prec),
                    metric("P", EngineStrings.t("Периметр основания", "Base perimeter"), EngineStrings.t("Pосн", "P_base"), null, perim, sep, prec),
                    metric("S_base", EngineStrings.t("Площадь основания", "Base area"), EngineStrings.t("Sосн", "S_base"), null, sBase, sep, prec),
                    metric("S_lat", EngineStrings.t("Боковая площадь", "Lateral surface area"), EngineStrings.t("Sбок", "S_lat"), null, sLat, sep, prec),
                    metric("L", EngineStrings.t("Сумма всех рёбер", "Total edge length"), "L", null, edgeSum, sep, prec)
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
            else -> return invalidModeError()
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
                volume = metric("V", EngineStrings.t("Объём", "Volume"), "V", formatRootCoeff(a * a * a / 12.0, 2, sep), v, sep, prec),
                surfaceArea = metric("S", EngineStrings.t("Полная площадь", "Total surface area"), "S", formatRootCoeff(a * a, 3, sep), s, sep, prec),
                metrics = listOf(
                    metric("a", EngineStrings.t("Ребро", "Edge"), "a", null, a, sep, prec),
                    metric("h", EngineStrings.t("Высота", "Height"), "h", formatRootCoeff(a / 3.0, 6, sep), h, sep, prec),
                    metric("l", EngineStrings.t("Апофема грани", "Face altitude"), "m", formatRootCoeff(a / 2.0, 3, sep), apothem, sep, prec),
                    metric("r_in", EngineStrings.t("Радиус впис. сферы", "Inscribed sphere radius"), EngineStrings.t("rвп", "r_in"), formatRootCoeff(a / 12.0, 6, sep), rIn, sep, prec),
                    metric("R_out", EngineStrings.t("Радиус опис. сферы", "Circumscribed sphere radius"), EngineStrings.t("Rоп", "R_out"), formatRootCoeff(a / 4.0, 6, sep), rOut, sep, prec)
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
            return Geometry3DOutcome.Error(
                EngineStrings.t(
                    "Большой радиус R должен быть строго больше малого радиуса r",
                    "Major radius R must be strictly greater than minor radius r"
                )
            )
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
                volume = metric("V", EngineStrings.t("Объём", "Volume"), "V", formatPiCoeff(vCoeff, "π²"), v, sep, prec),
                surfaceArea = metric("S", EngineStrings.t("Площадь поверхности", "Surface area"), "S", formatPiCoeff(sCoeff, "π²"), s, sep, prec),
                metrics = listOf(
                    metric("R", EngineStrings.t("Большой радиус", "Major radius"), "R", null, bigR, sep, prec),
                    metric("r", EngineStrings.t("Малый радиус трубки", "Tube radius"), "r", null, smallR, sep, prec),
                    metric("D_ext", EngineStrings.t("Внешний диаметр", "Outer diameter"), EngineStrings.t("Dвнеш", "D_out"), null, 2.0 * (bigR + smallR), sep, prec),
                    metric("D_in", EngineStrings.t("Внутренний диаметр", "Inner diameter"), EngineStrings.t("dотв", "d_in"), null, 2.0 * (bigR - smallR), sep, prec)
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

    private fun invalidModeError() = Geometry3DOutcome.Error(
        EngineStrings.t("Неверный режим", "Invalid mode")
    )

    private fun overflowError() = Geometry3DOutcome.Error(
        EngineStrings.t(
            "Слишком большие размеры фигуры — уменьшите значения",
            "Dimensions are too large — enter smaller values"
        )
    )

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
