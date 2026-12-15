package com.mathflow.app.engine

import kotlin.math.abs

enum class OdeMethod {
    RK4,
    EULER;

    val label: String
        get() = when (this) {
            RK4 -> EngineStrings.t("Рунге–Кутта 4", "Runge–Kutta 4")
            EULER -> EngineStrings.t("Метод Эйлера", "Euler method")
        }
}

data class OdePoint(val x: Double, val y: Double)

data class OdeSolveResult(
    val expression: String,
    val method: OdeMethod,
    val x0: Double,
    val y0: Double,
    val x1: Double,
    val step: Double,
    val points: List<OdePoint>,
    val finalY: Double,
    val steps: List<SolutionStep>
)

/**
 * Численный решатель обыкновенных дифференциальных уравнений первого порядка (задача Коши):
 * y' = f(x, y), y(x₀) = y₀ на отрезке [x₀, x₁] методами Эйлера и Рунге–Кутты 4-го порядка (RK4).
 */
object OdeSolver {

    private const val MAX_STEPS = 4_000
    private const val DIVERGENCE_LIMIT = 1e12

    fun solveOdeEuler(
        expr: String,
        y0: Double,
        x0: Double,
        x1: Double,
        step: Double,
        angleMode: AngleMode = AngleMode.RAD
    ): OdeSolveResult = solve(expr, y0, x0, x1, step, OdeMethod.EULER, angleMode)

    fun solveOdeRk4(
        expr: String,
        y0: Double,
        x0: Double,
        x1: Double,
        step: Double,
        angleMode: AngleMode = AngleMode.RAD
    ): OdeSolveResult = solve(expr, y0, x0, x1, step, OdeMethod.RK4, angleMode)

    fun solve(
        expr: String,
        y0: Double,
        x0: Double,
        x1: Double,
        step: Double,
        method: OdeMethod = OdeMethod.RK4,
        angleMode: AngleMode = AngleMode.RAD
    ): OdeSolveResult {
        val cleanExpr = expr.trim()
        if (cleanExpr.isEmpty()) throw SyntaxError(
            EngineStrings.t("Введите правую часть f(x, y)", "Enter the right-hand side f(x, y)"),
            SourceRange(0, 0)
        )
        if (!y0.isFinite() || !x0.isFinite() || !x1.isFinite() || !step.isFinite()) {
            throw DomainError(
                EngineStrings.t("Параметры задачи Коши должны быть конечными числами", "Initial value problem parameters must be finite numbers"),
                SourceRange(0, 0)
            )
        }
        val absStep = abs(step)
        if (absStep < 1e-6) {
            throw DomainError(
                EngineStrings.t("Шаг h должен быть больше 0 (≥ 10⁻⁶)", "Step h must be greater than 0 (≥ 10⁻⁶)"),
                SourceRange(0, 0)
            )
        }
        val span = abs(x1 - x0)
        if (span > 0.0 && span / absStep > MAX_STEPS) {
            throw DomainError(
                EngineStrings.t("Слишком много шагов (> $MAX_STEPS). Увеличьте шаг h", "Too many steps (> $MAX_STEPS). Increase step h"),
                SourceRange(0, 0)
            )
        }

        val ast = ExpressionParser(cleanExpr).parse()
        fun evalF(x: Double, y: Double): Double {
            val v = GraphEngine.evalImplicitFast(ast, x, y, angleMode)
            if (!v.isFinite()) {
                throw DomainError(
                    EngineStrings.t(
                        "Правая часть f(x, y) не определена в точке (${fmt(x)}; ${fmt(y)})",
                        "Right-hand side f(x, y) is undefined at (${fmt(x)}; ${fmt(y)})"
                    ),
                    SourceRange(0, 0)
                )
            }
            return v
        }

        val points = ArrayList<OdePoint>((span / absStep).toInt().coerceIn(2, MAX_STEPS + 2))
        points += OdePoint(x0, y0)

        var x = x0
        var y = y0
        val direction = if (x1 >= x0) 1.0 else -1.0
        var firstStepNote: SolutionStep? = null

        var iter = 0
        while (iter < MAX_STEPS && abs(x1 - x) > 1e-12) {
            val remaining = abs(x1 - x)
            val h = direction * minOf(absStep, remaining)
            val nextX = if (remaining <= absStep + 1e-12) x1 else x + h

            val nextY = when (method) {
                OdeMethod.EULER -> {
                    val k1 = evalF(x, y)
                    val ny = y + h * k1
                    if (iter == 0) {
                        firstStepNote = SolutionStep(
                            title = EngineStrings.t("Первый шаг (Эйлер)", "First step (Euler)"),
                            formula = "y₁ = ${fmt(y)} + (${fmt(h)}) · ${fmt(k1)} = ${fmt(ny)}",
                            explanation = EngineStrings.t(
                                "Формула Эйлера: yₙ₊₁ = yₙ + h · f(xₙ, yₙ)",
                                "Euler's formula: yₙ₊₁ = yₙ + h · f(xₙ, yₙ)"
                            )
                        )
                    }
                    ny
                }
                OdeMethod.RK4 -> {
                    val k1 = evalF(x, y)
                    val k2 = evalF(x + 0.5 * h, y + 0.5 * h * k1)
                    val k3 = evalF(x + 0.5 * h, y + 0.5 * h * k2)
                    val k4 = evalF(x + h, y + h * k3)
                    val ny = y + (h / 6.0) * (k1 + 2.0 * k2 + 2.0 * k3 + k4)
                    if (iter == 0) {
                        firstStepNote = SolutionStep(
                            title = EngineStrings.t("Первый шаг (RK4)", "First step (RK4)"),
                            formula = "k₁=${fmt(k1)}, k₂=${fmt(k2)}, k₃=${fmt(k3)}, k₄=${fmt(k4)} ⇒ y₁=${fmt(ny)}",
                            explanation = EngineStrings.t(
                                "Рунге–Кутта 4-го порядка: yₙ₊₁ = yₙ + (h/6)·(k₁ + 2k₂ + 2k₃ + k₄)",
                                "4th-order Runge–Kutta: yₙ₊₁ = yₙ + (h/6)·(k₁ + 2k₂ + 2k₃ + k₄)"
                            )
                        )
                    }
                    ny
                }
            }

            if (!nextY.isFinite() || abs(nextY) > DIVERGENCE_LIMIT) {
                throw DomainError(
                    EngineStrings.t(
                        "Решение расходится (|y| > 10¹²) при x ≈ ${fmt(nextX)}",
                        "Solution diverges (|y| > 10¹²) at x ≈ ${fmt(nextX)}"
                    ),
                    SourceRange(0, 0)
                )
            }
            x = nextX
            y = nextY
            points += OdePoint(x, y)
            iter++
        }

        val steps = buildList {
            add(
                SolutionStep(
                    title = EngineStrings.t("Задача Коши", "Initial value problem"),
                    formula = "y' = $cleanExpr,  y(${fmt(x0)}) = ${fmt(y0)}",
                    explanation = EngineStrings.t(
                        "Численное интегрирование на отрезке [${fmt(x0)}; ${fmt(x1)}] с шагом h = ${fmt(absStep)} (${points.size - 1} шагов)",
                        "Numerical integration on [${fmt(x0)}; ${fmt(x1)}] with step h = ${fmt(absStep)} (${points.size - 1} steps)"
                    )
                )
            )
            firstStepNote?.let(::add)
            add(
                SolutionStep(
                    title = EngineStrings.t("Значение в конечной точке", "Value at endpoint"),
                    formula = "y(${fmt(x1)}) ≈ ${fmt(y)}",
                    explanation = EngineStrings.t("Метод: ${method.label}", "Method: ${method.label}")
                )
            )
        }

        return OdeSolveResult(
            expression = cleanExpr,
            method = method,
            x0 = x0,
            y0 = y0,
            x1 = x1,
            step = absStep,
            points = points,
            finalY = y,
            steps = steps
        )
    }

    private fun fmt(v: Double): String {
        val clean = if (abs(v) < 1e-12) 0.0 else v
        return NumericExpressionEngine.formatApproximation(clean, 5)
    }
}
