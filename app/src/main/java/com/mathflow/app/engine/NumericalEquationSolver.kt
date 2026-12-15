package com.mathflow.app.engine

import java.math.BigInteger
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sqrt
internal fun EquationSolver.canEvaluateNumericallyForVariable(left: ExpressionNode, right: ExpressionNode, variable: String): Boolean {
    val probes = doubleArrayOf(0.0, 0.5, 1.0, -1.0, 2.0, -2.0, 0.25, 3.0)
    return probes.any { x ->
        val l = GraphEngine.evalImplicitFast(left, x, Double.NaN, AngleMode.RAD, variable to x)
        val r = GraphEngine.evalImplicitFast(right, x, Double.NaN, AngleMode.RAD, variable to x)
        l.isFinite() && r.isFinite()
    }
}

/**
 * Hybrid numerical solver for arbitrary single-variable equations f(x) = g(x):
 * Multi-start scanning across [-10000; 10000] + Brent's method on sign changes + Newton refinement.
 */
internal fun EquationSolver.solveNumericalEquation(
    source: String,
    left: ExpressionNode,
    right: ExpressionNode,
    variable: String,
    angleMode: AngleMode
): EquationSolveResult? {
    val budget = CalculationBudgetScope.currentOrNull()
    fun f(x: Double): Double {
        val l = GraphEngine.evalImplicitFast(left, x, Double.NaN, angleMode, variable to x)
        val r = GraphEngine.evalImplicitFast(right, x, Double.NaN, angleMode, variable to x)
        return if (l.isFinite() && r.isFinite()) l - r else Double.NaN
    }

    // Build multi-scale scan grid: dense near 0, wider further out
    val grid = ArrayList<Double>(560)
    for (i in -200..200) grid += i * 0.1            // [-20, 20] step 0.1
    for (i in -200..-21) grid += i * 1.0           // [-200, -21]
    for (i in 21..200) grid += i * 1.0             // [21, 200]
    val outer = doubleArrayOf(300.0, 500.0, 1000.0, 2500.0, 5000.0, 10000.0)
    for (v in outer) { grid += -v; grid += v }
    grid.sort()

    val found = mutableListOf<Double>()
    fun addIfValid(candidate: Double) {
        if (!candidate.isFinite()) return
        val refined = newtonRefine(::f, candidate)
        val res = f(refined)
        if (!res.isFinite() || abs(res) > 1e-6) return
        val clean = if (abs(refined) < 1e-10) 0.0 else refined
        if (found.none { abs(it - clean) < 1e-4 }) {
            found += clean
        }
    }

    var prevX = grid[0]
    var prevF = f(prevX)
    if (prevF.isFinite() && abs(prevF) < 1e-9) addIfValid(prevX)

    for (i in 1 until grid.size) {
        budget?.check()
        val curX = grid[i]
        val curF = f(curX)
        if (curF.isFinite()) {
            if (abs(curF) < 1e-9) {
                addIfValid(curX)
            } else if (prevF.isFinite() && prevF * curF < 0.0) {
                // Reject vertical asymptote jumps where |f| explodes on both sides
                val brent = brentRoot(::f, prevX, curX, prevF, curF)
                if (brent != null) addIfValid(brent)
            } else if (prevF.isFinite() && i + 1 < grid.size) {
                val nextF = f(grid[i + 1])
                if (nextF.isFinite() && abs(curF) < 0.05 &&
                    abs(curF) <= abs(prevF) && abs(curF) <= abs(nextF)
                ) {
                    // Touching root candidate (even multiplicity, e.g. (x-1)^2 = 0)
                    addIfValid(curX)
                }
            }
        }
        prevX = curX
        prevF = curF
        if (found.size >= 8) break
    }

    if (found.isEmpty()) return null
    found.sort()
    val roots = found.map { r ->
        val fmt = NumericExpressionEngine.formatApproximation(r, 7).replace('-', '−')
        EquationRoot.Approximate(r, fmt)
    }
    val summary = if (roots.size == 1) {
        "$variable ≈ ${NumericExpressionEngine.formatApproximation(found.single(), 7).replace('-', '−')}"
    } else {
        found.mapIndexed { idx, r ->
            val sub = when (idx + 1) { 1 -> "₁"; 2 -> "₂"; 3 -> "₃"; 4 -> "₄"; else -> "${idx + 1}" }
            "$variable$sub ≈ ${NumericExpressionEngine.formatApproximation(r, 7).replace('-', '−')}"
        }.joinToString(", ")
    }
    val maxResidual = found.maxOf { abs(f(it)) }
    val resText = NumericExpressionEngine.formatApproximation(maxResidual, 3)
    val steps = listOf(
        SolutionStep(EngineStrings.t("Уравнение", "Equation"), source),
        SolutionStep(
            EngineStrings.t("Численный метод (Брент + Ньютон)", "Numerical method (Brent + Newton)"),
            EngineStrings.t("Сканирование области и уточнение корней f($variable) = 0", "Scanning domain and refining roots of f($variable) = 0")
        ),
        SolutionStep(
            EngineStrings.t("Найденные корни", "Roots found"),
            summary,
            EngineStrings.t("Макс. невязка |f($variable)| ≈ $resText", "Max residual |f($variable)| ≈ $resText")
        )
    )
    return EquationSolveResult(
        original = source,
        variable = variable,
        normalizedPolynomial = null,
        solutions = EquationSolutionSet.Roots(variable, roots, formattedSummary = summary),
        steps = steps
    )
}

private fun EquationSolver.brentRoot(f: (Double) -> Double, a0: Double, b0: Double, fa0: Double, fb0: Double): Double? {
    var a = a0
    var b = b0
    var fa = fa0
    var fb = fb0
    if (fa * fb > 0.0) return null
    var c = a
    var fc = fa
    var d = b - a
    var e = d
    val tol = 1e-12
    repeat(60) {
        if (fb * fc > 0.0) {
            c = a; fc = fa; d = b - a; e = d
        }
        if (abs(fc) < abs(fb)) {
            a = b; b = c; c = a
            fa = fb; fb = fc; fc = fa
        }
        val xm = 0.5 * (c - b)
        val mTol = 2.0 * 1e-15 * abs(b) + 0.5 * tol
        if (abs(xm) <= mTol || fb == 0.0) return b
        if (abs(e) >= mTol && abs(fa) > abs(fb)) {
            val s = fb / fa
            var p: Double
            var q: Double
            if (a == c) {
                p = 2.0 * xm * s
                q = 1.0 - s
            } else {
                val qRatio = fa / fc
                val rRatio = fb / fc
                p = s * (2.0 * xm * qRatio * (qRatio - rRatio) - (b - a) * (rRatio - 1.0))
                q = (qRatio - 1.0) * (rRatio - 1.0) * (s - 1.0)
            }
            if (p > 0.0) q = -q else p = -p
            if (2.0 * p < kotlin.math.min(3.0 * xm * q - abs(mTol * q), abs(e * q))) {
                e = d; d = p / q
            } else {
                d = xm; e = d
            }
        } else {
            d = xm; e = d
        }
        a = b; fa = fb
        b += if (abs(d) > mTol) d else if (xm > 0.0) mTol else -mTol
        fb = f(b)
        if (!fb.isFinite()) return null
    }
    return b
}

private fun EquationSolver.newtonRefine(f: (Double) -> Double, x0: Double): Double {
    var x = x0
    repeat(8) {
        val fx = f(x)
        if (!fx.isFinite() || abs(fx) < 1e-13) return x
        val h = (abs(x) * 1e-6).coerceAtLeast(1e-7)
        val fp = f(x + h)
        val fm = f(x - h)
        if (!fp.isFinite() || !fm.isFinite()) return x
        val dfx = (fp - fm) / (2.0 * h)
        if (abs(dfx) < 1e-14) return x
        val step = fx / dfx
        if (!step.isFinite() || abs(step) > 2.0) return x
        x -= step
    }
    return x
}

