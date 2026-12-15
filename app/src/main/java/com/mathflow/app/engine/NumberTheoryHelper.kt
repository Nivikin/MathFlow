package com.mathflow.app.engine

import java.math.BigInteger
import kotlin.math.abs

/**
 * Pure-Kotlin number theory & combinatorics helpers used both by [NumericExpressionEngine]
 * (`nCr`, `nPr`, `gcd`, `lcm`) and smart result chips (prime factorization, BIN/OCT/HEX).
 */
object NumberTheoryHelper {

    private val SUPERSCRIPTS = mapOf(
        '0' to '⁰', '1' to '¹', '2' to '²', '3' to '³', '4' to '⁴',
        '5' to '⁵', '6' to '⁶', '7' to '⁷', '8' to '⁸', '9' to '⁹'
    )

    fun toSuperscript(n: Int): String = n.toString().map { SUPERSCRIPTS[it] ?: it }.joinToString("")

    fun combinations(n: Int, k: Int, budget: CalculationBudget = CalculationBudgetScope.current()): BigInteger {
        if (n < 0 || k < 0 || k > n) {
            throw DomainError(EngineStrings.t("nCr(n; k) определено для целых 0 ≤ k ≤ n", "nCr(n; k) is defined for integers 0 ≤ k ≤ n"), SourceRange(0, 0))
        }
        if (n > 2000) {
            throw ExpressionTooComplex(EngineStrings.t("Слишком большое n для nCr (макс. 2000)", "n is too large for nCr (max 2000)"), SourceRange(0, 0))
        }
        val r = minOf(k, n - k)
        var acc = BigInteger.ONE
        for (i in 1..r) {
            budget.check()
            acc = acc.multiply(BigInteger.valueOf((n - r + i).toLong()))
                .divide(BigInteger.valueOf(i.toLong()))
        }
        return acc
    }

    fun permutations(n: Int, k: Int, budget: CalculationBudget = CalculationBudgetScope.current()): BigInteger {
        if (n < 0 || k < 0 || k > n) {
            throw DomainError(EngineStrings.t("nPr(n; k) определено для целых 0 ≤ k ≤ n", "nPr(n; k) is defined for integers 0 ≤ k ≤ n"), SourceRange(0, 0))
        }
        if (n > 1500) {
            throw ExpressionTooComplex(EngineStrings.t("Слишком большое n для nPr (макс. 1500)", "n is too large for nPr (max 1500)"), SourceRange(0, 0))
        }
        var acc = BigInteger.ONE
        for (i in 0 until k) {
            budget.check()
            acc = acc.multiply(BigInteger.valueOf((n - i).toLong()))
        }
        return acc
    }

    fun gcd(values: List<BigInteger>): BigInteger {
        require(values.isNotEmpty())
        return values.fold(BigInteger.ZERO) { acc, v -> acc.gcd(v.abs()) }
    }

    fun lcm(values: List<BigInteger>, budget: CalculationBudget = CalculationBudgetScope.current()): BigInteger {
        require(values.isNotEmpty())
        return values.fold(BigInteger.ONE) { acc, raw ->
            budget.check()
            val v = raw.abs()
            if (acc == BigInteger.ZERO || v == BigInteger.ZERO) BigInteger.ZERO
            else acc.divide(acc.gcd(v)).multiply(v)
        }
    }

    /**
     * Prime factorization of a positive integer up to 10^12 (returns e.g. `2³·3²·5` or null if prime/trivial).
     */
    fun primeFactorizationDisplay(value: Long): String? {
        val n0 = abs(value)
        if (n0 < 4L || n0 > 1_000_000_000_000L) return null
        var rem = n0
        val factors = ArrayList<Pair<Long, Int>>()
        var count2 = 0
        while (rem % 2L == 0L) {
            count2++
            rem /= 2L
        }
        if (count2 > 0) factors += 2L to count2

        var d = 3L
        while (d * d <= rem && d <= 1_000_000L) {
            if (rem % d == 0L) {
                var c = 0
                while (rem % d == 0L) {
                    c++
                    rem /= d
                }
                factors += d to c
            }
            d += 2L
        }
        if (rem > 1L) {
            factors += rem to 1
        }
        // Skip trivial prime numbers (single factor with exponent 1)
        if (factors.size == 1 && factors[0].second == 1) return null
        val prefix = if (value < 0L) "−" else ""
        return prefix + factors.joinToString("·") { (p, e) ->
            if (e == 1) p.toString() else "$p${toSuperscript(e)}"
        }
    }

    fun isPrime(value: Long): Boolean {
        if (value < 2L || value > 1_000_000_000_000L) return false
        if (value == 2L || value == 3L) return true
        if (value % 2L == 0L || value % 3L == 0L) return false
        var d = 5L
        while (d * d <= value) {
            if (value % d == 0L || value % (d + 2L) == 0L) return false
            d += 6L
        }
        return true
    }

    fun formatBase(value: Long, radix: Int): String {
        val prefix = when (radix) {
            2 -> "0b"
            8 -> "0o"
            16 -> "0x"
            else -> ""
        }
        val sign = if (value < 0L) "−" else ""
        val absVal = if (value == Long.MIN_VALUE) return "${sign}${prefix}8000000000000000" else abs(value)
        return "$sign$prefix${absVal.toString(radix).uppercase()}"
    }
}
