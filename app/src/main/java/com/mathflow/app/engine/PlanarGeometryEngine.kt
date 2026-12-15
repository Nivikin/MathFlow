package com.mathflow.app.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

enum class TriangleSolveMode(private val labelRu: String, private val labelEn: String) {
    SSS("3 стороны (a, b, c)", "3 sides (a, b, c)"),
    SAS("2 стороны + угол γ", "2 sides + angle γ"),
    ASA("Сторона c + 2 угла", "Side c + 2 angles");

    val label: String get() = EngineStrings.t(labelRu, labelEn)
}

data class TriangleSolution(
    val a: Double,
    val b: Double,
    val c: Double,
    val alphaDeg: Double,
    val betaDeg: Double,
    val gammaDeg: Double,
    val perimeter: Double,
    val area: Double,
    val inradius: Double,
    val circumradius: Double,
    val heightC: Double,
    val medianC: Double,
    // Normalized 2D vertex coordinates (A at (0,0), B at (c,0), C in upper half-plane)
    val ax: Double,
    val ay: Double,
    val bx: Double,
    val by: Double,
    val cx: Double,
    val cy: Double,
    val incenterX: Double,
    val incenterY: Double,
    val circumcenterX: Double,
    val circumcenterY: Double,
    val steps: List<SolutionStep>
)

data class Matrix2x2Analysis(
    val a: Double,
    val b: Double,
    val c: Double,
    val d: Double,
    val determinant: Double,
    val trace: Double,
    val eigenvaluesDisplay: String,
    val geometricMeaning: String
)

/**
 * Pure-Kotlin 2D planar geometry solver (triangles with inscribed/circumscribed circles)
 * and 2×2 linear transformation analyzer.
 */
object PlanarGeometryEngine {

    fun solveTriangleSSS(a: Double, b: Double, c: Double): TriangleSolution {
        require(a > 0 && b > 0 && c > 0 && a.isFinite() && b.isFinite() && c.isFinite()) {
            EngineStrings.t(
                "Стороны треугольника должны быть положительными",
                "Triangle sides must be positive"
            )
        }
        require(a + b > c + 1e-9 && a + c > b + 1e-9 && b + c > a + 1e-9) {
            EngineStrings.t(
                "Нарушено неравенство треугольника (сумма двух сторон должна быть больше третьей)",
                "Triangle inequality violated (the sum of any two sides must exceed the third)"
            )
        }
        val cosAlpha = ((b * b + c * c - a * a) / (2.0 * b * c)).coerceIn(-1.0, 1.0)
        val cosBeta = ((a * a + c * c - b * b) / (2.0 * a * c)).coerceIn(-1.0, 1.0)
        val alphaDeg = Math.toDegrees(acos(cosAlpha))
        val betaDeg = Math.toDegrees(acos(cosBeta))
        val gammaDeg = 180.0 - alphaDeg - betaDeg
        return buildTriangleSolution(
            a, b, c, alphaDeg, betaDeg, gammaDeg,
            EngineStrings.t("Теорема косинусов и формула Герона", "Law of cosines and Heron's formula")
        )
    }

    fun solveTriangleSAS(a: Double, b: Double, gammaDeg: Double): TriangleSolution {
        require(a > 0 && b > 0 && a.isFinite() && b.isFinite()) {
            EngineStrings.t(
                "Стороны a и b должны быть положительными",
                "Sides a and b must be positive"
            )
        }
        require(gammaDeg > 0.0 && gammaDeg < 180.0) {
            EngineStrings.t(
                "Угол γ должен быть в интервале (0°; 180°)",
                "Angle γ must be in the interval (0°, 180°)"
            )
        }
        val gammaRad = Math.toRadians(gammaDeg)
        val c = sqrt((a * a + b * b - 2.0 * a * b * cos(gammaRad)).coerceAtLeast(1e-12))
        val cosAlpha = ((b * b + c * c - a * a) / (2.0 * b * c)).coerceIn(-1.0, 1.0)
        val alphaDeg = Math.toDegrees(acos(cosAlpha))
        val betaDeg = 180.0 - alphaDeg - gammaDeg
        return buildTriangleSolution(
            a, b, c, alphaDeg, betaDeg, gammaDeg,
            EngineStrings.t(
                "Теорема косинусов: c² = a² + b² − 2ab·cos(γ)",
                "Law of cosines: c² = a² + b² − 2ab·cos(γ)"
            )
        )
    }

    fun solveTriangleASA(c: Double, alphaDeg: Double, betaDeg: Double): TriangleSolution {
        require(c > 0 && c.isFinite()) {
            EngineStrings.t("Сторона c должна быть положительной", "Side c must be positive")
        }
        require(alphaDeg > 0.0 && betaDeg > 0.0 && alphaDeg + betaDeg < 180.0) {
            EngineStrings.t(
                "Углы α и β должны быть > 0°, а их сумма < 180°",
                "Angles α and β must be > 0° and their sum < 180°"
            )
        }
        val gammaDeg = 180.0 - alphaDeg - betaDeg
        val sinGamma = sin(Math.toRadians(gammaDeg))
        val a = c * sin(Math.toRadians(alphaDeg)) / sinGamma
        val b = c * sin(Math.toRadians(betaDeg)) / sinGamma
        return buildTriangleSolution(
            a, b, c, alphaDeg, betaDeg, gammaDeg,
            EngineStrings.t(
                "Теорема синусов: a/sin(α) = b/sin(β) = c/sin(γ)",
                "Law of sines: a/sin(α) = b/sin(β) = c/sin(γ)"
            )
        )
    }

    private fun buildTriangleSolution(
        a: Double,
        b: Double,
        c: Double,
        alphaDeg: Double,
        betaDeg: Double,
        gammaDeg: Double,
        methodNote: String
    ): TriangleSolution {
        val perimeter = a + b + c
        val p = perimeter * 0.5
        val area = sqrt((p * (p - a) * (p - b) * (p - c)).coerceAtLeast(0.0))
        val inradius = if (p > 0.0) area / p else 0.0
        val circumradius = if (area > 1e-12) (a * b * c) / (4.0 * area) else 0.0
        val heightC = if (c > 0.0) 2.0 * area / c else 0.0
        val medianC = 0.5 * sqrt((2.0 * a * a + 2.0 * b * b - c * c).coerceAtLeast(0.0))

        // Vertices: A=(0,0), B=(c,0), C=(b*cos(α), b*sin(α))
        val alphaRad = Math.toRadians(alphaDeg)
        val ax = 0.0
        val ay = 0.0
        val bx = c
        val by = 0.0
        val cx = b * cos(alphaRad)
        val cy = b * sin(alphaRad)

        val incenterX = (a * ax + b * bx + c * cx) / perimeter
        val incenterY = (a * ay + b * by + c * cy) / perimeter

        val d = 2.0 * (ax * (by - cy) + bx * (cy - ay) + cx * (ay - by))
        val (circX, circY) = if (abs(d) > 1e-12) {
            val a2 = ax * ax + ay * ay
            val b2 = bx * bx + by * by
            val c2 = cx * cx + cy * cy
            val ux = (a2 * (by - cy) + b2 * (cy - ay) + c2 * (ay - by)) / d
            val uy = (a2 * (cx - bx) + b2 * (ax - cx) + c2 * (bx - ax)) / d
            ux to uy
        } else {
            (c * 0.5) to 0.0
        }

        fun f(v: Double) = NumericExpressionEngine.formatApproximation(v, 4)
        val steps = listOf(
            SolutionStep(EngineStrings.t("Метод решения", "Solution method"), methodNote),
            SolutionStep(
                EngineStrings.t("Стороны и углы", "Sides and angles"),
                "a = ${f(a)}, b = ${f(b)}, c = ${f(c)} · α = ${f(alphaDeg)}°, β = ${f(betaDeg)}°, γ = ${f(gammaDeg)}°"
            ),
            SolutionStep(
                EngineStrings.t("Площадь (Герон)", "Area (Heron)"),
                "p = ${f(p)} ⇒ S = √(p(p−a)(p−b)(p−c)) = ${f(area)}"
            ),
            SolutionStep(
                EngineStrings.t("Окружности и высота", "Circles and altitude"),
                "r = S/p = ${f(inradius)}, R = abc/(4S) = ${f(circumradius)}, h_c = ${f(heightC)}"
            )
        )

        return TriangleSolution(
            a = a, b = b, c = c,
            alphaDeg = alphaDeg, betaDeg = betaDeg, gammaDeg = gammaDeg,
            perimeter = perimeter, area = area, inradius = inradius,
            circumradius = circumradius, heightC = heightC, medianC = medianC,
            ax = ax, ay = ay, bx = bx, by = by, cx = cx, cy = cy,
            incenterX = incenterX, incenterY = incenterY,
            circumcenterX = circX, circumcenterY = circY,
            steps = steps
        )
    }

    fun analyzeMatrix2x2(a: Double, b: Double, c: Double, d: Double): Matrix2x2Analysis {
        val det = a * d - b * c
        val tr = a + d
        val disc = tr * tr - 4.0 * det
        fun f(v: Double) = NumericExpressionEngine.formatApproximation(if (abs(v) < 1e-10) 0.0 else v, 3)

        val eigText = when {
            disc > 1e-9 -> {
                val sd = sqrt(disc)
                val l1 = (tr + sd) * 0.5
                val l2 = (tr - sd) * 0.5
                "λ₁ = ${f(l1)}; λ₂ = ${f(l2)}"
            }
            abs(disc) <= 1e-9 -> EngineStrings.t(
                "λ = ${f(tr * 0.5)} (кратный)",
                "λ = ${f(tr * 0.5)} (repeated)"
            )
            else -> {
                val re = tr * 0.5
                val im = sqrt(-disc) * 0.5
                "λ = ${f(re)} ± ${f(im)}i"
            }
        }

        val norm1 = hypot(a, c)
        val norm2 = hypot(b, d)
        val dot = a * b + c * d
        val meaning = when {
            abs(det) < 1e-9 -> EngineStrings.t(
                "Вырожденное: сжимает плоскость в прямую или точку (det = 0)",
                "Singular: collapses the plane into a line or point (det = 0)"
            )
            abs(norm1 - 1.0) < 1e-3 && abs(norm2 - 1.0) < 1e-3 && abs(dot) < 1e-3 && det > 0 ->
                EngineStrings.t(
                    "Чистый поворот на ${f(Math.toDegrees(kotlin.math.atan2(c, a)))}° (площадь сохраняется)",
                    "Pure rotation by ${f(Math.toDegrees(kotlin.math.atan2(c, a)))}° (area preserved)"
                )
            det < 0.0 -> EngineStrings.t(
                "Отражение с изменением площади в ${f(abs(det))}× (меняет ориентацию)",
                "Reflection scaling area by ${f(abs(det))}× (reverses orientation)"
            )
            abs(b) < 1e-9 && abs(c) < 1e-9 -> EngineStrings.t(
                "Масштабирование по осям: X в ${f(a)}×, Y в ${f(d)}×",
                "Axis scaling: X by ${f(a)}×, Y by ${f(d)}×"
            )
            else -> EngineStrings.t(
                "Аффинная деформация · площадь изменяется в ${f(abs(det))}×",
                "Affine deformation · area scaled by ${f(abs(det))}×"
            )
        }

        return Matrix2x2Analysis(
            a = a, b = b, c = c, d = d,
            determinant = det,
            trace = tr,
            eigenvaluesDisplay = eigText,
            geometricMeaning = meaning
        )
    }
}
