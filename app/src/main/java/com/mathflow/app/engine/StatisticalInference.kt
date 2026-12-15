package com.mathflow.app.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Statistical inference for MathFlow: probability distributions, hypothesis tests and
 * confidence intervals. Pure Kotlin, no Android or network dependencies.
 */
object StatisticalInferenceEngine {

    const val DEFAULT_ALPHA = 0.05
    private const val EPS = 3.0e-14
    private const val FPMIN = 1.0e-300
    private const val MAX_ITERATIONS = 500

    // ---------------------------------------------------------------------
    // Distributions
    // ---------------------------------------------------------------------

    fun normalPdf(x: Double, mean: Double = 0.0, standardDeviation: Double = 1.0): Double {
        require(standardDeviation > 0.0) {
            EngineStrings.t("Стандартное отклонение должно быть > 0", "Standard deviation must be > 0")
        }
        val z = (x - mean) / standardDeviation
        return exp(-0.5 * z * z) / (standardDeviation * sqrt(2.0 * PI))
    }

    /** Normal CDF via the complementary error function. */
    fun normalCdf(x: Double, mean: Double = 0.0, standardDeviation: Double = 1.0): Double {
        require(standardDeviation > 0.0) {
            EngineStrings.t("Стандартное отклонение должно быть > 0", "Standard deviation must be > 0")
        }
        val z = (x - mean) / standardDeviation
        return (0.5 * erfc(-z / sqrt(2.0))).coerceIn(0.0, 1.0)
    }

    /** Inverse standard normal CDF (Acklam approximation with one Halley refinement). */
    fun normalInverseCdf(p: Double, mean: Double = 0.0, standardDeviation: Double = 1.0): Double {
        require(p > 0.0 && p < 1.0) {
            EngineStrings.t("Вероятность должна быть в (0; 1)", "Probability must be in (0, 1)")
        }
        require(standardDeviation > 0.0) {
            EngineStrings.t("Стандартное отклонение должно быть > 0", "Standard deviation must be > 0")
        }
        val z = standardNormalQuantile(p)
        return mean + standardDeviation * z
    }

    fun studentTPdf(x: Double, df: Double): Double {
        require(df > 0.0) {
            EngineStrings.t("Степени свободы должны быть > 0", "Degrees of freedom must be > 0")
        }
        val logCoefficient = lnGamma((df + 1.0) / 2.0) -
            lnGamma(df / 2.0) - 0.5 * ln(df * PI)
        return exp(logCoefficient - 0.5 * (df + 1.0) * ln(1.0 + x * x / df))
    }

    fun studentTCdf(x: Double, df: Double): Double {
        require(df > 0.0) {
            EngineStrings.t("Степени свободы должны быть > 0", "Degrees of freedom must be > 0")
        }
        if (x.isNaN()) return Double.NaN
        if (x == 0.0) return 0.5
        val tail = 0.5 * regularizedIncompleteBeta(df / 2.0, 0.5, df / (df + x * x))
        return if (x > 0.0) (1.0 - tail).coerceIn(0.0, 1.0) else tail.coerceIn(0.0, 1.0)
    }

    fun studentTInverseCdf(p: Double, df: Double): Double {
        require(p > 0.0 && p < 1.0) {
            EngineStrings.t("Вероятность должна быть в (0; 1)", "Probability must be in (0, 1)")
        }
        require(df > 0.0) {
            EngineStrings.t("Степени свободы должны быть > 0", "Degrees of freedom must be > 0")
        }
        if (p == 0.5) return 0.0
        if (p < 0.5) return -studentTInverseCdf(1.0 - p, df)
        var low = 0.0
        var high = 1.0
        while (studentTCdf(high, df) < p) {
            low = high
            high *= 2.0
            if (high > 1.0e12) break
        }
        repeat(160) {
            val mid = (low + high) / 2.0
            if (studentTCdf(mid, df) < p) low = mid else high = mid
        }
        return (low + high) / 2.0
    }

    fun chiSquaredPdf(x: Double, df: Double): Double {
        require(df > 0.0) {
            EngineStrings.t("Степени свободы должны быть > 0", "Degrees of freedom must be > 0")
        }
        if (x < 0.0) return 0.0
        if (x == 0.0) {
            return when {
                df < 2.0 -> Double.POSITIVE_INFINITY
                df == 2.0 -> 0.5
                else -> 0.0
            }
        }
        val halfDf = df / 2.0
        val logPdf = (halfDf - 1.0) * ln(x) - x / 2.0 - halfDf * ln(2.0) - lnGamma(halfDf)
        return exp(logPdf)
    }

    fun chiSquaredCdf(x: Double, df: Double): Double {
        require(df > 0.0) {
            EngineStrings.t("Степени свободы должны быть > 0", "Degrees of freedom must be > 0")
        }
        if (x <= 0.0) return 0.0
        return regularizedGammaP(df / 2.0, x / 2.0).coerceIn(0.0, 1.0)
    }

    fun fPdf(x: Double, df1: Double, df2: Double): Double {
        require(df1 > 0.0 && df2 > 0.0) {
            EngineStrings.t("Степени свободы должны быть > 0", "Degrees of freedom must be > 0")
        }
        if (x <= 0.0) return 0.0
        val logPdf = (df1 / 2.0) * ln(df1) + (df2 / 2.0) * ln(df2) +
            (df1 / 2.0 - 1.0) * ln(x) -
            ((df1 + df2) / 2.0) * ln(df2 + df1 * x) -
            lnBeta(df1 / 2.0, df2 / 2.0)
        return exp(logPdf)
    }

    fun fCdf(x: Double, df1: Double, df2: Double): Double {
        require(df1 > 0.0 && df2 > 0.0) {
            EngineStrings.t("Степени свободы должны быть > 0", "Degrees of freedom must be > 0")
        }
        if (x <= 0.0) return 0.0
        val y = df1 * x / (df1 * x + df2)
        return regularizedIncompleteBeta(df1 / 2.0, df2 / 2.0, y).coerceIn(0.0, 1.0)
    }

    // ---------------------------------------------------------------------
    // Hypothesis tests
    // ---------------------------------------------------------------------

    fun oneSampleTTest(
        sample: DoubleArray,
        mu0: Double,
        alpha: Double = DEFAULT_ALPHA
    ): HypothesisTestResult {
        validateAlpha(alpha)
        requireFinite(sample, "выборка", "sample")
        require(sample.size >= 2) {
            EngineStrings.t(
                "Для t-теста нужно минимум 2 наблюдения",
                "At least 2 observations are required for a t-test"
            )
        }
        val n = sample.size
        val mean = sample.average()
        val s = sampleStdDev(sample)
        require(s > 0.0) {
            EngineStrings.t(
                "Стандартное отклонение выборки должно быть > 0",
                "Sample standard deviation must be > 0"
            )
        }
        val statistic = (mean - mu0) / (s / sqrt(n.toDouble()))
        val df = n - 1.0
        val pValue = twoTailedTPValue(statistic, df)
        return HypothesisTestResult(
            testName = EngineStrings.t("Одновыборочный t-тест", "One-sample t-test"),
            statistic = statistic,
            pValue = pValue,
            degreesOfFreedom = df,
            alpha = alpha,
            rejectNull = pValue < alpha,
            nullHypothesis = "H₀: μ = ${formatNumber(mu0)}",
            alternative = "H₁: μ ≠ ${formatNumber(mu0)}",
            interpretation = interpretation(
                reject = pValue < alpha,
                pValue = pValue,
                alpha = alpha,
                rejectText = EngineStrings.t(
                    "Среднее значимо отличается от ${formatNumber(mu0)}.",
                    "The mean differs significantly from ${formatNumber(mu0)}."
                ),
                keepText = EngineStrings.t(
                    "Нет оснований считать среднее отличным от ${formatNumber(mu0)}.",
                    "No evidence that the mean differs from ${formatNumber(mu0)}."
                )
            )
        )
    }

    fun welchTTest(
        sample1: DoubleArray,
        sample2: DoubleArray,
        alpha: Double = DEFAULT_ALPHA
    ): HypothesisTestResult {
        validateAlpha(alpha)
        requireFinite(sample1, "первая выборка", "first sample")
        requireFinite(sample2, "вторая выборка", "second sample")
        require(sample1.size >= 2 && sample2.size >= 2) {
            EngineStrings.t(
                "Для двухвыборочного t-теста нужно минимум 2 наблюдения в каждой выборке",
                "At least 2 observations per sample are required for a two-sample t-test"
            )
        }
        val n1 = sample1.size.toDouble()
        val n2 = sample2.size.toDouble()
        val mean1 = sample1.average()
        val mean2 = sample2.average()
        val v1 = sampleVariance(sample1)
        val v2 = sampleVariance(sample2)
        val seSquared = v1 / n1 + v2 / n2
        require(seSquared > 0.0) {
            EngineStrings.t(
                "Дисперсии обеих выборок не могут быть нулевыми",
                "Variances of both samples cannot both be zero"
            )
        }
        val statistic = (mean1 - mean2) / sqrt(seSquared)
        val df = seSquared * seSquared /
            ((v1 / n1).pow(2) / (n1 - 1.0) + (v2 / n2).pow(2) / (n2 - 1.0))
        val pValue = twoTailedTPValue(statistic, df)
        return HypothesisTestResult(
            testName = EngineStrings.t("Двухвыборочный t-тест Уэлча", "Welch's two-sample t-test"),
            statistic = statistic,
            pValue = pValue,
            degreesOfFreedom = df,
            alpha = alpha,
            rejectNull = pValue < alpha,
            nullHypothesis = "H₀: μ₁ = μ₂",
            alternative = "H₁: μ₁ ≠ μ₂",
            interpretation = interpretation(
                reject = pValue < alpha,
                pValue = pValue,
                alpha = alpha,
                rejectText = EngineStrings.t(
                    "Средние двух выборок значимо различаются.",
                    "The two sample means differ significantly."
                ),
                keepText = EngineStrings.t(
                    "Нет оснований считать средние двух выборок различными.",
                    "No evidence that the two sample means differ."
                )
            )
        )
    }

    fun pairedTTest(
        sample1: DoubleArray,
        sample2: DoubleArray,
        alpha: Double = DEFAULT_ALPHA
    ): HypothesisTestResult {
        validateAlpha(alpha)
        requireFinite(sample1, "первая выборка", "first sample")
        requireFinite(sample2, "вторая выборка", "second sample")
        require(sample1.size == sample2.size) {
            EngineStrings.t(
                "Выборки для парного теста должны быть одного размера",
                "Samples for a paired test must have equal size"
            )
        }
        require(sample1.size >= 2) {
            EngineStrings.t(
                "Для парного t-теста нужно минимум 2 пары",
                "At least 2 pairs are required for a paired t-test"
            )
        }
        val differences = DoubleArray(sample1.size) { sample1[it] - sample2[it] }
        val base = oneSampleTTest(differences, 0.0, alpha)
        return base.copy(
            testName = EngineStrings.t("Парный t-тест", "Paired t-test"),
            nullHypothesis = "H₀: μd = 0",
            alternative = "H₁: μd ≠ 0",
            interpretation = interpretation(
                reject = base.rejectNull,
                pValue = base.pValue,
                alpha = alpha,
                rejectText = EngineStrings.t(
                    "Средняя разность пар значимо отличается от нуля.",
                    "The mean paired difference differs significantly from zero."
                ),
                keepText = EngineStrings.t(
                    "Нет оснований считать среднюю разность пар отличной от нуля.",
                    "No evidence that the mean paired difference differs from zero."
                )
            )
        )
    }

    fun chiSquaredTest(
        observed: DoubleArray,
        expected: DoubleArray,
        alpha: Double = DEFAULT_ALPHA
    ): HypothesisTestResult {
        validateAlpha(alpha)
        requireFinite(observed, "наблюдаемые частоты", "observed frequencies")
        requireFinite(expected, "ожидаемые частоты", "expected frequencies")
        require(observed.size == expected.size) {
            EngineStrings.t(
                "Размеры наблюдаемых и ожидаемых частот должны совпадать",
                "Observed and expected frequency arrays must have the same length"
            )
        }
        require(observed.size >= 2) {
            EngineStrings.t(
                "Для критерия χ² нужно минимум 2 категории",
                "At least 2 categories are required for the χ² test"
            )
        }
        require(observed.all { it >= 0.0 }) {
            EngineStrings.t(
                "Наблюдаемые частоты не могут быть отрицательными",
                "Observed frequencies cannot be negative"
            )
        }
        require(expected.all { it > 0.0 }) {
            EngineStrings.t("Ожидаемые частоты должны быть > 0", "Expected frequencies must be > 0")
        }
        var statistic = 0.0
        for (i in observed.indices) {
            val diff = observed[i] - expected[i]
            statistic += diff * diff / expected[i]
        }
        val df = observed.size - 1.0
        val pValue = (1.0 - chiSquaredCdf(statistic, df)).coerceIn(0.0, 1.0)
        return HypothesisTestResult(
            testName = EngineStrings.t("Критерий согласия χ²", "Chi-squared goodness-of-fit test"),
            statistic = statistic,
            pValue = pValue,
            degreesOfFreedom = df,
            alpha = alpha,
            rejectNull = pValue < alpha,
            nullHypothesis = EngineStrings.t(
                "H₀: распределение соответствует ожидаемому",
                "H₀: distribution matches expected"
            ),
            alternative = EngineStrings.t(
                "H₁: распределение отличается от ожидаемого",
                "H₁: distribution differs from expected"
            ),
            interpretation = interpretation(
                reject = pValue < alpha,
                pValue = pValue,
                alpha = alpha,
                rejectText = EngineStrings.t(
                    "Наблюдаемые частоты значимо отличаются от ожидаемых.",
                    "Observed frequencies differ significantly from expected."
                ),
                keepText = EngineStrings.t(
                    "Наблюдаемые частоты согласуются с ожидаемыми.",
                    "Observed frequencies are consistent with expected."
                )
            )
        )
    }

    // ---------------------------------------------------------------------
    // Confidence intervals
    // ---------------------------------------------------------------------

    fun confidenceIntervalMean(
        sample: DoubleArray,
        confidenceLevel: Double = 0.95
    ): ConfidenceInterval {
        validateConfidenceLevel(confidenceLevel)
        requireFinite(sample, "выборка", "sample")
        require(sample.size >= 2) {
            EngineStrings.t(
                "Для доверительного интервала нужно минимум 2 наблюдения",
                "At least 2 observations are required for a confidence interval"
            )
        }
        val n = sample.size
        val mean = sample.average()
        val s = sampleStdDev(sample)
        require(s > 0.0) {
            EngineStrings.t(
                "Стандартное отклонение выборки должно быть > 0",
                "Sample standard deviation must be > 0"
            )
        }
        val df = n - 1.0
        val critical = studentTInverseCdf((1.0 + confidenceLevel) / 2.0, df)
        val margin = critical * s / sqrt(n.toDouble())
        return ConfidenceInterval(
            estimate = mean,
            lower = mean - margin,
            upper = mean + margin,
            marginOfError = margin,
            confidenceLevel = confidenceLevel,
            degreesOfFreedom = df
        )
    }

    fun confidenceIntervalDifference(
        sample1: DoubleArray,
        sample2: DoubleArray,
        confidenceLevel: Double = 0.95
    ): ConfidenceInterval {
        validateConfidenceLevel(confidenceLevel)
        requireFinite(sample1, "первая выборка", "first sample")
        requireFinite(sample2, "вторая выборка", "second sample")
        require(sample1.size >= 2 && sample2.size >= 2) {
            EngineStrings.t(
                "Для доверительного интервала нужно минимум 2 наблюдения в каждой выборке",
                "At least 2 observations per sample are required for a confidence interval"
            )
        }
        val n1 = sample1.size.toDouble()
        val n2 = sample2.size.toDouble()
        val v1 = sampleVariance(sample1)
        val v2 = sampleVariance(sample2)
        val seSquared = v1 / n1 + v2 / n2
        require(seSquared > 0.0) {
            EngineStrings.t(
                "Дисперсии обеих выборок не могут быть нулевыми",
                "Variances of both samples cannot both be zero"
            )
        }
        val df = seSquared * seSquared /
            ((v1 / n1).pow(2) / (n1 - 1.0) + (v2 / n2).pow(2) / (n2 - 1.0))
        val critical = studentTInverseCdf((1.0 + confidenceLevel) / 2.0, df)
        val estimate = sample1.average() - sample2.average()
        val margin = critical * sqrt(seSquared)
        return ConfidenceInterval(
            estimate = estimate,
            lower = estimate - margin,
            upper = estimate + margin,
            marginOfError = margin,
            confidenceLevel = confidenceLevel,
            degreesOfFreedom = df
        )
    }

    // ---------------------------------------------------------------------
    // Special functions
    // ---------------------------------------------------------------------

    /** Error function using the Abramowitz & Stegun 7.1.26 approximation (|error| < 1.5e-7). */
    fun erf(x: Double): Double {
        val sign = if (x < 0.0) -1.0 else 1.0
        val ax = abs(x)
        val t = 1.0 / (1.0 + 0.3275911 * ax)
        val y = 1.0 - (((((1.061405429 * t - 1.453152027) * t) + 1.421413741) * t -
            0.284496736) * t + 0.254829592) * t * exp(-ax * ax)
        return sign * y
    }

    fun erfc(x: Double): Double = 1.0 - erf(x)

    /** Lanczos log-gamma for x > 0. */
    fun lnGamma(x: Double): Double {
        require(x > 0.0) {
            EngineStrings.t("lnGamma определён только для x > 0", "lnGamma is only defined for x > 0")
        }
        val coefficients = doubleArrayOf(
            76.18009172947146,
            -86.50532032941677,
            24.01409824083091,
            -1.231739572450155,
            0.1208650973866179e-2,
            -0.5395239384953e-5
        )
        var y = x
        val t = x + 5.5
        var sum = 1.000000000190015
        for (coefficient in coefficients) {
            y += 1.0
            sum += coefficient / y
        }
        val tmp = t - (x + 0.5) * ln(t)
        return -tmp + ln(2.5066282746310005 * sum / x)
    }

    fun lnBeta(a: Double, b: Double): Double {
        require(a > 0.0 && b > 0.0) {
            EngineStrings.t(
                "Параметры бета-функции должны быть > 0",
                "Beta function parameters must be > 0"
            )
        }
        return lnGamma(a) + lnGamma(b) - lnGamma(a + b)
    }

    /** Regularized incomplete beta I_x(a,b). */
    fun regularizedIncompleteBeta(a: Double, b: Double, x: Double): Double {
        require(a > 0.0 && b > 0.0) {
            EngineStrings.t(
                "Параметры бета-функции должны быть > 0",
                "Beta function parameters must be > 0"
            )
        }
        require(x in 0.0..1.0) {
            EngineStrings.t("x должен быть в [0; 1]", "x must be in [0, 1]")
        }
        if (x == 0.0) return 0.0
        if (x == 1.0) return 1.0
        val logBeta = lnGamma(a + b) - lnGamma(a) - lnGamma(b) + a * ln(x) + b * ln(1.0 - x)
        val bt = exp(logBeta)
        return if (x < (a + 1.0) / (a + b + 2.0)) {
            bt * betaContinuedFraction(a, b, x) / a
        } else {
            1.0 - bt * betaContinuedFraction(b, a, 1.0 - x) / b
        }.coerceIn(0.0, 1.0)
    }

    /** Regularized lower incomplete gamma P(a,x). */
    fun regularizedGammaP(a: Double, x: Double): Double {
        require(a > 0.0) {
            EngineStrings.t("Параметр a должен быть > 0", "Parameter a must be > 0")
        }
        if (x <= 0.0) return 0.0
        if (x < a + 1.0) {
            var sum = 1.0 / a
            var term = sum
            var ap = a
            repeat(MAX_ITERATIONS) {
                ap += 1.0
                term *= x / ap
                sum += term
                if (abs(term) < abs(sum) * EPS) {
                    return (sum * exp(-x + a * ln(x) - lnGamma(a))).coerceIn(0.0, 1.0)
                }
            }
            return (sum * exp(-x + a * ln(x) - lnGamma(a))).coerceIn(0.0, 1.0)
        }
        // Continued fraction for Q(a,x); use the standard modified Lentz algorithm.
        var b = x + 1.0 - a
        var c = 1.0 / FPMIN
        var d = 1.0 / b
        var h = d
        var i = 1
        while (i <= MAX_ITERATIONS) {
            val an = -i * (i - a)
            b += 2.0
            d = an * d + b
            if (abs(d) < FPMIN) d = FPMIN
            c = b + an / c
            if (abs(c) < FPMIN) c = FPMIN
            d = 1.0 / d
            val delta = d * c
            h *= delta
            if (abs(delta - 1.0) < EPS) break
            i++
        }
        val q = exp(-x + a * ln(x) - lnGamma(a)) * h
        return (1.0 - q).coerceIn(0.0, 1.0)
    }

    // ---------------------------------------------------------------------
    // Internal helpers
    // ---------------------------------------------------------------------

    private fun betaContinuedFraction(a: Double, b: Double, x: Double): Double {
        val qab = a + b
        val qap = a + 1.0
        val qam = a - 1.0
        var c = 1.0
        var d = 1.0 - qab * x / qap
        if (abs(d) < FPMIN) d = FPMIN
        d = 1.0 / d
        var h = d
        var m = 1
        while (m <= MAX_ITERATIONS) {
            val m2 = 2 * m
            var aa = m * (b - m) * x / ((qam + m2) * (a + m2))
            d = 1.0 + aa * d
            if (abs(d) < FPMIN) d = FPMIN
            c = 1.0 + aa / c
            if (abs(c) < FPMIN) c = FPMIN
            d = 1.0 / d
            h *= d * c
            aa = -(a + m) * (qab + m) * x / ((a + m2) * (qap + m2))
            d = 1.0 + aa * d
            if (abs(d) < FPMIN) d = FPMIN
            c = 1.0 + aa / c
            if (abs(c) < FPMIN) c = FPMIN
            d = 1.0 / d
            val delta = d * c
            h *= delta
            if (abs(delta - 1.0) < EPS) break
            m++
        }
        return h
    }

    private fun standardNormalQuantile(p: Double): Double {
        // Peter J. Acklam's rational approximation.
        val a = doubleArrayOf(
            -3.969683028665376e+01,
            2.209460984245205e+02,
            -2.759285104469687e+02,
            1.383577518672690e+02,
            -3.066479806614716e+01,
            2.506628277459239e+00
        )
        val b = doubleArrayOf(
            -5.447609879822406e+01,
            1.615858368580409e+02,
            -1.556989798598866e+02,
            6.680131188771972e+01,
            -1.328068155288572e+01
        )
        val c = doubleArrayOf(
            -7.784894002430293e-03,
            -3.223964580411365e-01,
            -2.400758277161838e+00,
            -2.549732539343734e+00,
            4.374664141464968e+00,
            2.938163982698783e+00
        )
        val d = doubleArrayOf(
            7.784695709041462e-03,
            3.224671290700398e-01,
            2.445134137142996e+00,
            3.754408661907416e+00
        )
        val low = 0.02425
        val high = 1.0 - low
        var x: Double
        when {
            p < low -> {
                val q = sqrt(-2.0 * ln(p))
                x = (((((c[0] * q + c[1]) * q + c[2]) * q + c[3]) * q + c[4]) * q + c[5]) /
                    ((((d[0] * q + d[1]) * q + d[2]) * q + d[3]) * q + 1.0)
            }
            p <= high -> {
                val q = p - 0.5
                val r = q * q
                x = (((((a[0] * r + a[1]) * r + a[2]) * r + a[3]) * r + a[4]) * r + a[5]) * q /
                    (((((b[0] * r + b[1]) * r + b[2]) * r + b[3]) * r + b[4]) * r + 1.0)
            }
            else -> {
                val q = sqrt(-2.0 * ln(1.0 - p))
                x = -(((((c[0] * q + c[1]) * q + c[2]) * q + c[3]) * q + c[4]) * q + c[5]) /
                    ((((d[0] * q + d[1]) * q + d[2]) * q + d[3]) * q + 1.0)
            }
        }
        // Acklam's approximation is accurate to ~1e-9 over (0,1); no refinement needed.
        return x
    }

    private fun twoTailedTPValue(statistic: Double, df: Double): Double {
        val cdf = studentTCdf(abs(statistic), df)
        return (2.0 * (1.0 - cdf)).coerceIn(0.0, 1.0)
    }

    private fun sampleVariance(sample: DoubleArray): Double {
        val mean = sample.average()
        var sum = 0.0
        for (value in sample) {
            val diff = value - mean
            sum += diff * diff
        }
        return sum / (sample.size - 1).toDouble()
    }

    private fun sampleStdDev(sample: DoubleArray): Double = sqrt(sampleVariance(sample))

    private fun validateAlpha(alpha: Double) {
        require(alpha > 0.0 && alpha < 1.0) {
            EngineStrings.t(
                "Уровень значимости α должен быть в (0; 1)",
                "Significance level α must be in (0, 1)"
            )
        }
    }

    private fun validateConfidenceLevel(level: Double) {
        require(level > 0.0 && level < 1.0) {
            EngineStrings.t(
                "Доверительная вероятность должна быть в (0; 1)",
                "Confidence level must be in (0, 1)"
            )
        }
    }

    private fun requireFinite(values: DoubleArray, labelRu: String, labelEn: String) {
        require(values.isNotEmpty()) { EngineStrings.t("Пустая $labelRu", "Empty $labelEn") }
        require(values.all { it.isFinite() }) {
            EngineStrings.t("В $labelRu есть неконечные значения", "Non-finite values in $labelEn")
        }
    }

    private fun interpretation(
        reject: Boolean,
        pValue: Double,
        alpha: Double,
        rejectText: String,
        keepText: String
    ): String {
        val decision = if (reject) {
            EngineStrings.t(
                "p = ${formatNumber(pValue)} < α = ${formatNumber(alpha)}: H₀ отвергается. $rejectText",
                "p = ${formatNumber(pValue)} < α = ${formatNumber(alpha)}: reject H₀. $rejectText"
            )
        } else {
            EngineStrings.t(
                "p = ${formatNumber(pValue)} ≥ α = ${formatNumber(alpha)}: нет оснований отвергнуть H₀. $keepText",
                "p = ${formatNumber(pValue)} ≥ α = ${formatNumber(alpha)}: fail to reject H₀. $keepText"
            )
        }
        return decision
    }

    private fun formatNumber(value: Double): String {
        val absValue = abs(value)
        return when {
            absValue != 0.0 && (absValue < 1e-4 || absValue >= 1e6) ->
                String.format(java.util.Locale.ROOT, "%.4e", value)
            else -> String.format(java.util.Locale.ROOT, "%.6f", value)
                .trimEnd('0')
                .trimEnd('.')
        }
    }
}

data class HypothesisTestResult(
    val testName: String,
    val statistic: Double,
    val pValue: Double,
    val degreesOfFreedom: Double,
    val alpha: Double,
    val rejectNull: Boolean,
    val nullHypothesis: String,
    val alternative: String,
    val interpretation: String
)

data class ConfidenceInterval(
    val estimate: Double,
    val lower: Double,
    val upper: Double,
    val marginOfError: Double,
    val confidenceLevel: Double,
    val degreesOfFreedom: Double
)
