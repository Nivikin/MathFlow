package com.mathflow.app.engine

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sqrt

enum class RegressionModel(private val labelRu: String, private val labelEn: String) {
    LINEAR("Линейная", "Linear"),
    QUADRATIC("Квадратичная", "Quadratic"),
    EXPONENTIAL("Экспоненциальная", "Exponential");

    val label: String get() = EngineStrings.t(labelRu, labelEn)
}

data class DescriptiveStatsResult(
    val n: Int,
    val sum: Double,
    val mean: Double,
    val median: Double,
    val modes: List<Double>,
    val min: Double,
    val max: Double,
    val sampleVariance: Double?,
    val populationVariance: Double,
    val sampleStdDev: Double?,
    val populationStdDev: Double
)

data class RegressionResult(
    val model: RegressionModel,
    val coefficients: List<Double>,
    val equationText: String,
    val expressionForGraph: String,
    val rSquared: Double,
    val points: List<Pair<Double, Double>>
)

object StatsRegressionEngine {
    fun parseSampleNumbers(raw: String): List<Double> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return emptyList()
        val preSplit = trimmed
            .replace(";", " ")
            .replace("\n", " ")
            .replace("\t", " ")
            .replace("|", " ")
            .replace(Regex(",\\s+"), " ")
            .trim()
        val roughTokens = preSplit.split(Regex("\\s+")).filter { it.isNotBlank() }
        val result = mutableListOf<Double>()
        for (tok in roughTokens) {
            val commaCount = tok.count { it == ',' }
            if (commaCount > 1) {
                tok.split(',').filter { it.isNotBlank() }.forEach { sub ->
                    val v = sub.replace('−', '-').toDoubleOrNull()
                        ?: throw IllegalArgumentException(
                            EngineStrings.t("Некорректное число: $sub", "Invalid number: $sub")
                        )
                    if (!v.isFinite()) throw IllegalArgumentException(
                        EngineStrings.t("Неконечное число: $sub", "Non-finite number: $sub")
                    )
                    result += v
                }
            } else {
                val norm = tok.replace(',', '.').replace('−', '-')
                val v = norm.toDoubleOrNull()
                    ?: throw IllegalArgumentException(
                        EngineStrings.t("Некорректное число: $tok", "Invalid number: $tok")
                    )
                if (!v.isFinite()) throw IllegalArgumentException(
                    EngineStrings.t("Неконечное число: $tok", "Non-finite number: $tok")
                )
                result += v
            }
        }
        return result
    }

    fun parseNumber(raw: String): Double? {
        val norm = raw.trim().replace(',', '.').replace('−', '-')
        if (norm.isEmpty()) return null
        return norm.toDoubleOrNull()?.takeIf { it.isFinite() }
    }

    fun computeStats(values: List<Double>): DescriptiveStatsResult {
        require(values.isNotEmpty()) {
            EngineStrings.t("Введите хотя бы одно число", "Enter at least one number")
        }
        val sorted = values.sorted()
        val n = values.size
        val sum = values.sum()
        val mean = sum / n.toDouble()
        val median = if (n % 2 == 1) sorted[n / 2] else 0.5 * (sorted[n / 2 - 1] + sorted[n / 2])
        val min = sorted.first()
        val max = sorted.last()

        val freq = linkedMapOf<Double, Int>()
        values.forEach { v -> freq[v] = (freq[v] ?: 0) + 1 }
        val maxCount = freq.values.maxOrNull() ?: 1
        val modes = if (maxCount > 1) {
            freq.filterValues { it == maxCount }.keys.sorted()
        } else {
            emptyList()
        }

        val sqDiffSum = values.sumOf { (it - mean) * (it - mean) }
        val popVar = sqDiffSum / n.toDouble()
        val sampleVar = if (n >= 2) sqDiffSum / (n - 1).toDouble() else null
        return DescriptiveStatsResult(
            n = n,
            sum = sum,
            mean = mean,
            median = median,
            modes = modes,
            min = min,
            max = max,
            sampleVariance = sampleVar,
            populationVariance = popVar,
            sampleStdDev = sampleVar?.let(::sqrt),
            populationStdDev = sqrt(popVar)
        )
    }

    fun computeRegression(
        points: List<Pair<Double, Double>>,
        model: RegressionModel,
        precision: Int = 6
    ): RegressionResult {
        require(points.size >= 2) {
            EngineStrings.t("Для регрессии нужно минимум 2 точки", "At least 2 points are required for regression")
        }
        return when (model) {
            RegressionModel.LINEAR -> linearRegression(points, precision)
            RegressionModel.QUADRATIC -> quadraticRegression(points, precision)
            RegressionModel.EXPONENTIAL -> exponentialRegression(points, precision)
        }
    }

    private fun linearRegression(points: List<Pair<Double, Double>>, precision: Int): RegressionResult {
        val n = points.size.toDouble()
        val meanX = points.sumOf { it.first } / n
        val meanY = points.sumOf { it.second } / n
        var sxx = 0.0
        var sxy = 0.0
        for ((x, y) in points) {
            val dx = x - meanX
            sxx += dx * dx
            sxy += dx * (y - meanY)
        }
        require(sxx > 1e-14) {
            EngineStrings.t(
                "Все значения X совпадают — невозможно построить прямую",
                "All X values are identical — cannot fit a line"
            )
        }
        val a = cleanNearZero(sxy / sxx)
        val b = cleanNearZero(meanY - a * meanX)
        val r2 = computeRSquared(points) { x -> a * x + b }
        val aGraph = formatPlain(a, precision)
        val bGraph = formatPlain(abs(b), precision)
        val sign = if (b >= 0) "+" else "-"
        val exprGraph = "$aGraph*x $sign $bGraph"
        val displayEq = buildLinearDisplay(a, b, precision)
        return RegressionResult(RegressionModel.LINEAR, listOf(a, b), displayEq, exprGraph, r2, points)
    }

    private fun quadraticRegression(points: List<Pair<Double, Double>>, precision: Int): RegressionResult {
        require(points.size >= 3) {
            EngineStrings.t(
                "Для квадратичной регрессии нужно минимум 3 точки",
                "At least 3 points are required for quadratic regression"
            )
        }
        var sx = 0.0; var sx2 = 0.0; var sx3 = 0.0; var sx4 = 0.0
        var sy = 0.0; var sxy = 0.0; var sx2y = 0.0
        val n = points.size.toDouble()
        for ((x, y) in points) {
            val x2 = x * x
            sx += x
            sx2 += x2
            sx3 += x2 * x
            sx4 += x2 * x2
            sy += y
            sxy += x * y
            sx2y += x2 * y
        }
        val mat = arrayOf(
            doubleArrayOf(sx4, sx3, sx2, sx2y),
            doubleArrayOf(sx3, sx2, sx, sxy),
            doubleArrayOf(sx2, sx, n, sy)
        )
        val coeffs = solve3x3(mat)
        val a = cleanNearZero(coeffs[0])
        val b = cleanNearZero(coeffs[1])
        val c = cleanNearZero(coeffs[2])
        val r2 = computeRSquared(points) { x -> a * x * x + b * x + c }
        val bSign = if (b >= 0) "+" else "-"
        val cSign = if (c >= 0) "+" else "-"
        val exprGraph = "${formatPlain(a, precision)}*x^2 $bSign ${formatPlain(abs(b), precision)}*x $cSign ${formatPlain(abs(c), precision)}"
        val displayEq = buildQuadraticDisplay(a, b, c, precision)
        return RegressionResult(RegressionModel.QUADRATIC, listOf(a, b, c), displayEq, exprGraph, r2, points)
    }

    private fun exponentialRegression(points: List<Pair<Double, Double>>, precision: Int): RegressionResult {
        require(points.all { it.second > 0.0 }) {
            EngineStrings.t(
                "Для экспоненциальной регрессии все значения Y должны быть > 0",
                "All Y values must be > 0 for exponential regression"
            )
        }
        val logPoints = points.map { it.first to ln(it.second) }
        val lin = linearRegression(logPoints, precision)
        val b = cleanNearZero(lin.coefficients[0])
        val a = cleanNearZero(exp(lin.coefficients[1]))
        val r2 = computeRSquared(points) { x -> a * exp(b * x) }
        val aTxt = formatPlain(a, precision)
        val bTxt = formatPlain(b, precision)
        val exprGraph = "$aTxt*exp($bTxt*x)"
        val displayEq = "y = $aTxt·e^($bTxt·x)".replace('-', '−')
        return RegressionResult(RegressionModel.EXPONENTIAL, listOf(a, b), displayEq, exprGraph, r2, points)
    }

    private fun solve3x3(aug: Array<DoubleArray>): DoubleArray {
        for (col in 0 until 3) {
            var pivot = col
            for (r in col + 1 until 3) {
                if (abs(aug[r][col]) > abs(aug[pivot][col])) pivot = r
            }
            require(abs(aug[pivot][col]) > 1e-12) {
                EngineStrings.t(
                    "Точки вырождены — выберите различные значения X",
                    "Points are degenerate — choose distinct X values"
                )
            }
            if (pivot != col) {
                val tmp = aug[col]; aug[col] = aug[pivot]; aug[pivot] = tmp
            }
            val pv = aug[col][col]
            for (c in col until 4) aug[col][c] /= pv
            for (r in 0 until 3) {
                if (r == col) continue
                val f = aug[r][col]
                for (c in col until 4) aug[r][c] -= f * aug[col][c]
            }
        }
        return doubleArrayOf(aug[0][3], aug[1][3], aug[2][3])
    }

    private fun computeRSquared(points: List<Pair<Double, Double>>, predict: (Double) -> Double): Double {
        val meanY = points.sumOf { it.second } / points.size.toDouble()
        val ssTot = points.sumOf { (it.second - meanY).pow(2) }
        val ssRes = points.sumOf { (it.second - predict(it.first)).pow(2) }
        if (ssTot < 1e-14) return if (ssRes < 1e-12) 1.0 else 0.0
        return (1.0 - ssRes / ssTot).coerceAtLeast(0.0)
    }

    private fun cleanNearZero(v: Double): Double = if (abs(v) < 1e-11) 0.0 else v

    private fun formatPlain(v: Double, precision: Int): String =
        NumericExpressionEngine.formatApproximation(v, precision)

    private fun buildLinearDisplay(a: Double, b: Double, precision: Int): String {
        val aStr = formatPlain(a, precision)
        val bAbs = formatPlain(abs(b), precision)
        return when {
            abs(b) < 1e-11 -> "y = ${aStr}x"
            b > 0 -> "y = ${aStr}x + $bAbs"
            else -> "y = ${aStr}x − $bAbs"
        }.replace('-', '−')
    }

    private fun buildQuadraticDisplay(a: Double, b: Double, c: Double, precision: Int): String {
        val sb = StringBuilder("y = ${formatPlain(a, precision)}x²")
        if (abs(b) >= 1e-11) {
            sb.append(if (b > 0) " + " else " − ").append(formatPlain(abs(b), precision)).append('x')
        }
        if (abs(c) >= 1e-11) {
            sb.append(if (c > 0) " + " else " − ").append(formatPlain(abs(c), precision))
        }
        return sb.toString().replace('-', '−')
    }
}
