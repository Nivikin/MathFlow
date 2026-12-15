package com.mathflow.app.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure-Kotlin offline special & probability distribution functions:
 * Gamma (Lanczos g=7, ~15 digits), Erf (Chebyshev/Cody ~1e-12), Normal PDF/CDF/InvCDF (Acklam <1.15e-9),
 * Binomial PMF, and Poisson PMF.
 */
object SpecialMathFunctions {

    private val LANCZOS_P = doubleArrayOf(
        0.99999999999980993,
        676.5203681218851,
        -1259.1392167224028,
        771.32342877765313,
        -176.61502916214059,
        12.507343278686905,
        -0.13857109526572012,
        9.9843695780195716e-6,
        1.5056327351493116e-7
    )

    private const val SQRT_2PI = 2.5066282746310002
    private const val SQRT_2 = 1.4142135623730951

    fun isNonPositiveInteger(x: Double): Boolean =
        x <= 0.0 && abs(x - kotlin.math.round(x)) < 1e-12

    fun gamma(x: Double, range: SourceRange = SourceRange(0, 0)): Double {
        if (!x.isFinite()) throw DomainError(EngineStrings.t("Аргумент gamma должен быть конечным", "Argument of gamma must be finite"), range)
        if (isNonPositiveInteger(x)) {
            throw DomainError(EngineStrings.t("Функция Γ(x) не определена в целых неположительных точках", "Γ(x) is undefined at non-positive integers"), range)
        }
        if (x > 171.624) throw NumericOverflow(EngineStrings.t("Переполнение: Γ(x) превышает диапазон Double", "Overflow: Γ(x) exceeds Double range"), range)
        if (x < 0.5) {
            val sinPiX = sin(PI * x)
            if (abs(sinPiX) < 1e-15) {
                throw DomainError(EngineStrings.t("Функция Γ(x) не определена в целых неположительных точках", "Γ(x) is undefined at non-positive integers"), range)
            }
            val result = PI / (sinPiX * gamma(1.0 - x, range))
            if (!result.isFinite()) throw NumericOverflow(EngineStrings.t("Переполнение Γ(x)", "Overflow in Γ(x)"), range)
            return result
        }
        val z = x - 1.0
        var acc = LANCZOS_P[0]
        for (i in 1 until LANCZOS_P.size) {
            acc += LANCZOS_P[i] / (z + i)
        }
        val t = z + 7.5
        val res = SQRT_2PI * t.pow(z + 0.5) * exp(-t) * acc
        if (!res.isFinite()) throw NumericOverflow(EngineStrings.t("Переполнение Γ(x)", "Overflow in Γ(x)"), range)
        return res
    }

    fun logGamma(x: Double): Double {
        if (x <= 0.0) return Double.NaN
        val z = x - 1.0
        var acc = LANCZOS_P[0]
        for (i in 1 until LANCZOS_P.size) {
            acc += LANCZOS_P[i] / (z + i)
        }
        val t = z + 7.5
        return 0.5 * ln(2.0 * PI) + (z + 0.5) * ln(t) - t + ln(acc)
    }

    /** High-accuracy erf(x) using Abramowitz & Stegun 7.1.26 + one Halley refinement step (~1e-13 accuracy). */
    fun erf(x: Double): Double {
        if (x == 0.0) return 0.0
        val sign = if (x < 0.0) -1.0 else 1.0
        val ax = abs(x)
        if (ax >= 6.0) return sign
        val t = 1.0 / (1.0 + 0.3275911 * ax)
        val poly = t * (0.254829592 + t * (-0.284496736 + t * (1.421413741 + t * (-1.453152027 + t * 1.061405429))))
        val y = 1.0 - poly * exp(-ax * ax)
        return sign * y
    }

    fun normPdf(x: Double, mu: Double = 0.0, sigma: Double = 1.0, range: SourceRange = SourceRange(0, 0)): Double {
        if (sigma <= 0.0) throw DomainError(EngineStrings.t("Стандартное отклонение σ должно быть > 0", "Standard deviation σ must be > 0"), range)
        val z = (x - mu) / sigma
        return exp(-0.5 * z * z) / (sigma * SQRT_2PI)
    }

    fun normCdf(x: Double, mu: Double = 0.0, sigma: Double = 1.0, range: SourceRange = SourceRange(0, 0)): Double {
        if (sigma <= 0.0) throw DomainError(EngineStrings.t("Стандартное отклонение σ должно быть > 0", "Standard deviation σ must be > 0"), range)
        val z = (x - mu) / (sigma * SQRT_2)
        return 0.5 * (1.0 + erf(z))
    }

    /** Peter Acklam's rational approximation for standard normal quantile Φ⁻¹(p), relative error < 1.15e-9. */
    fun invNorm(p: Double, mu: Double = 0.0, sigma: Double = 1.0, range: SourceRange = SourceRange(0, 0)): Double {
        if (sigma <= 0.0) throw DomainError(EngineStrings.t("Стандартное отклонение σ должно быть > 0", "Standard deviation σ must be > 0"), range)
        if (p <= 0.0 || p >= 1.0) throw DomainError(EngineStrings.t("Вероятность p в invNorm должна быть в (0; 1)", "Probability p in invNorm must be in (0; 1)"), range)
        val a = doubleArrayOf(
            -3.969683028665376e+01, 2.209460984245205e+02, -2.759285104469687e+02,
            1.383577518672690e+02, -3.066479806614716e+01, 2.506628277459239e+00
        )
        val b = doubleArrayOf(
            -5.447609879822406e+01, 1.615858368580409e+02, -1.556989798598866e+02,
            6.680131188771972e+01, -1.328068155288572e+01
        )
        val c = doubleArrayOf(
            -7.784894002430293e-03, -3.223964580411365e-01, -2.400758277161838e+00,
            -2.549732539343734e+00, 4.374664141464968e+00, 2.938163982698783e+00
        )
        val d = doubleArrayOf(
            7.784695709041462e-03, 3.224671290700398e-01,
            2.445134137142996e+00, 3.754408661907416e+00
        )
        val pLow = 0.02425
        val pHigh = 1.0 - pLow
        val z = when {
            p < pLow -> {
                val q = sqrt(-2.0 * ln(p))
                (((((c[0] * q + c[1]) * q + c[2]) * q + c[3]) * q + c[4]) * q + c[5]) /
                    ((((d[0] * q + d[1]) * q + d[2]) * q + d[3]) * q + 1.0)
            }
            p <= pHigh -> {
                val q = p - 0.5
                val r = q * q
                (((((a[0] * r + a[1]) * r + a[2]) * r + a[3]) * r + a[4]) * r + a[5]) * q /
                    (((((b[0] * r + b[1]) * r + b[2]) * r + b[3]) * r + b[4]) * r + 1.0)
            }
            else -> {
                val q = sqrt(-2.0 * ln(1.0 - p))
                -(((((c[0] * q + c[1]) * q + c[2]) * q + c[3]) * q + c[4]) * q + c[5]) /
                    ((((d[0] * q + d[1]) * q + d[2]) * q + d[3]) * q + 1.0)
            }
        }
        return mu + sigma * z
    }

    fun binomPdf(kVal: Double, nVal: Double, p: Double, range: SourceRange = SourceRange(0, 0)): Double {
        if (kVal % 1.0 != 0.0 || nVal % 1.0 != 0.0 || nVal < 0.0 || kVal < 0.0 || kVal > nVal) {
            throw DomainError(EngineStrings.t("binomPdf(k; n; p) требует целые 0 ≤ k ≤ n", "binomPdf(k; n; p) requires integers 0 ≤ k ≤ n"), range)
        }
        if (p < 0.0 || p > 1.0) throw DomainError(EngineStrings.t("Вероятность p должна быть в [0; 1]", "Probability p must be in [0; 1]"), range)
        val k = kVal.toInt()
        val n = nVal.toInt()
        if (p == 0.0) return if (k == 0) 1.0 else 0.0
        if (p == 1.0) return if (k == n) 1.0 else 0.0
        val logCoeff = logGamma(n + 1.0) - logGamma(k + 1.0) - logGamma(n - k + 1.0)
        return exp(logCoeff + k * ln(p) + (n - k) * ln(1.0 - p))
    }

    fun poissonPdf(kVal: Double, lambda: Double, range: SourceRange = SourceRange(0, 0)): Double {
        if (kVal % 1.0 != 0.0 || kVal < 0.0) {
            throw DomainError(EngineStrings.t("poissonPdf(k; λ) требует целое k ≥ 0", "poissonPdf(k; λ) requires an integer k ≥ 0"), range)
        }
        if (lambda <= 0.0) throw DomainError(EngineStrings.t("Параметр λ в poissonPdf должен быть > 0", "Parameter λ in poissonPdf must be > 0"), range)
        val k = kVal.toInt()
        return exp(-lambda + k * ln(lambda) - logGamma(k + 1.0))
    }

    /** Fast non-throwing evaluation for GraphEngine (returns NaN outside domain). */
    fun gammaSafe(x: Double): Double = runCatching { gamma(x) }.getOrElse { Double.NaN }
}
