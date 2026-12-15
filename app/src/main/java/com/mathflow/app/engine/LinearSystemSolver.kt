package com.mathflow.app.engine

sealed interface SystemSolutionSet {
    data class Unique(val values: Map<String, Rational>) : SystemSolutionSet
    data class InfiniteSolutions(val parametricForms: List<String>) : SystemSolutionSet
    data object NoSolutions : SystemSolutionSet
}

data class LinearSystemSolveResult(
    val variables: List<String>,
    val equationCount: Int,
    val solutions: SystemSolutionSet,
    val steps: List<SolutionStep> = emptyList()
) {
    val summary: String
        get() = when (val set = solutions) {
            is SystemSolutionSet.Unique ->
                variables.joinToString(", ") { v -> "$v = ${set.values.getValue(v).toString().replace('-', '−')}" }
            SystemSolutionSet.NoSolutions -> EngineStrings.t("Нет решений", "No solutions")
            is SystemSolutionSet.InfiniteSolutions -> EngineStrings.t("Бесконечно много решений", "Infinitely many solutions")
        }

    val parametricHint: String?
        get() = (solutions as? SystemSolutionSet.InfiniteSolutions)?.parametricForms?.joinToString("; ")?.ifBlank { null }
}

object LinearSystemSolver {
    private val PREFERRED_ORDER = mapOf("x" to 0, "y" to 1, "z" to 2, "w" to 3, "u" to 4, "v" to 5)

    fun canValidate(lines: List<String>): Boolean = runCatching {
        if (lines.size !in 2..6) return false
        val polys = lines.map { line ->
            val eq = EquationParser.parse(line)
            Polynomial.fromAst(eq.left) - Polynomial.fromAst(eq.right)
        }
        if (polys.any { it.degree > 1 }) return false
        val vars = polys.flatMapTo(linkedSetOf()) { it.variables }
        vars.size in 1..6
    }.getOrDefault(false)

    fun solve(source: String): LinearSystemSolveResult {
        val lines = source.lines().map { it.trim() }.filter { it.isNotEmpty() }
        return solveEquations(lines)
    }

    fun solveEquations(lines: List<String>): LinearSystemSolveResult {
        if (lines.size !in 2..6) {
            throw UnsupportedOperation(EngineStrings.t("Поддерживаются системы от 2 до 6 уравнений", "Systems of 2 to 6 equations are supported"))
        }
        val polys = lines.map { line ->
            val eq = EquationParser.parse(line)
            Polynomial.fromAst(eq.left) - Polynomial.fromAst(eq.right)
        }
        if (polys.any { it.degree > 1 }) {
            throw UnsupportedOperation(
                EngineStrings.t(
                    "Поддерживаются только системы линейных уравнений (1-й степени)",
                    "Only systems of linear equations (degree 1) are supported"
                )
            )
        }
        val allVars = polys.flatMapTo(linkedSetOf()) { it.variables }
        if (allVars.isEmpty() || allVars.size > 6) {
            throw UnsupportedOperation(
                EngineStrings.t("Система должна содержать от 1 до 6 переменных", "System must contain between 1 and 6 variables")
            )
        }
        val variables = allVars.sortedWith(compareBy({ PREFERRED_ORDER[it] ?: 100 }, { it }))
        val m = polys.size
        val n = variables.size
        val matrix = Array(m) { rowIdx ->
            val poly = polys[rowIdx]
            Array(n + 1) { colIdx ->
                if (colIdx < n) {
                    poly.coefficient(variables[colIdx], 1)
                } else {
                    -(poly.terms[Monomial.ONE] ?: Rational.ZERO)
                }
            }
        }
        val initialSnapshot = formatAugmentedMatrix(matrix, n)

        // Exact Gauss-Jordan RREF over Rational
        val budget = CalculationBudgetScope.currentOrNull()
        var pivotRow = 0
        val pivotCols = IntArray(m) { -1 }
        var didRowOps = false
        for (col in 0 until n) {
            budget?.check()
            if (pivotRow >= m) break
            var chosen = -1
            for (r in pivotRow until m) {
                if (matrix[r][col] != Rational.ZERO) {
                    chosen = r
                    break
                }
            }
            if (chosen == -1) continue
            if (chosen != pivotRow) {
                val tmp = matrix[pivotRow]
                matrix[pivotRow] = matrix[chosen]
                matrix[chosen] = tmp
                didRowOps = true
            }
            val pivotVal = matrix[pivotRow][col]
            if (pivotVal != Rational.ONE) {
                didRowOps = true
            }
            for (c in col..n) {
                matrix[pivotRow][c] = matrix[pivotRow][c] / pivotVal
            }
            for (r in 0 until m) {
                budget?.check()
                if (r == pivotRow) continue
                val factor = matrix[r][col]
                if (factor != Rational.ZERO) {
                    didRowOps = true
                    for (c in col..n) {
                        matrix[r][c] = matrix[r][c] - factor * matrix[pivotRow][c]
                    }
                }
            }
            pivotCols[pivotRow] = col
            pivotRow++
        }
        val rrefSnapshot = formatAugmentedMatrix(matrix, n)

        fun buildBaseSteps(finalStep: SolutionStep): List<SolutionStep> = buildList {
            add(SolutionStep(EngineStrings.t("Исходная система", "Original system"), lines.joinToString("\n")))
            add(SolutionStep(EngineStrings.t("Расширенная матрица", "Augmented matrix"), initialSnapshot))
            if (didRowOps && rrefSnapshot != initialSnapshot) {
                add(SolutionStep(EngineStrings.t("Ступенчатый вид (RREF)", "Reduced row echelon form (RREF)"), rrefSnapshot))
            }
            add(finalStep)
        }

        // Check consistency
        for (r in pivotRow until m) {
            if (matrix[r][n] != Rational.ZERO) {
                val rhs = matrix[r][n].toString().replace('-', '−')
                return LinearSystemSolveResult(
                    variables, m, SystemSolutionSet.NoSolutions,
                    steps = buildBaseSteps(
                        SolutionStep(
                            EngineStrings.t("Проверка совместности", "Consistency check"),
                            EngineStrings.t("0 = $rhs ≠ 0 ⇒ нет решений", "0 = $rhs ≠ 0 ⇒ no solutions")
                        )
                    )
                )
            }
        }
        // Any zero row among rows that skipped pivots?
        for (r in 0 until m) {
            if (pivotCols[r] == -1 && matrix[r][n] != Rational.ZERO) {
                val rhs = matrix[r][n].toString().replace('-', '−')
                return LinearSystemSolveResult(
                    variables, m, SystemSolutionSet.NoSolutions,
                    steps = buildBaseSteps(
                        SolutionStep(
                            EngineStrings.t("Проверка совместности", "Consistency check"),
                            EngineStrings.t("0 = $rhs ≠ 0 ⇒ нет решений", "0 = $rhs ≠ 0 ⇒ no solutions")
                        )
                    )
                )
            }
        }

        val rank = pivotCols.count { it >= 0 }
        if (rank == n) {
            val solutionMap = linkedMapOf<String, Rational>()
            for (r in 0 until m) {
                val col = pivotCols[r]
                if (col >= 0) solutionMap[variables[col]] = matrix[r][n]
            }
            val result = LinearSystemSolveResult(variables, m, SystemSolutionSet.Unique(solutionMap))
            return result.copy(steps = buildBaseSteps(SolutionStep(EngineStrings.t("Решение системы", "System solution"), result.summary)))
        }

        // Infinite solutions: build clean parametric expressions for pivot vars in terms of free vars
        val isPivotCol = BooleanArray(n)
        for (r in 0 until m) {
            if (pivotCols[r] >= 0) isPivotCol[pivotCols[r]] = true
        }
        val params = mutableListOf<String>()
        for (r in 0 until m) {
            val pCol = pivotCols[r]
            if (pCol < 0) continue
            val parts = mutableListOf<String>()
            val rhsConst = matrix[r][n]
            if (rhsConst != Rational.ZERO) parts += rhsConst.toString().replace('-', '−')
            for (c in 0 until n) {
                if (c != pCol && matrix[r][c] != Rational.ZERO) {
                    val coeff = -matrix[r][c]
                    val sign = if (parts.isEmpty()) {
                        if (coeff.numerator.signum() < 0) "−" else ""
                    } else {
                        if (coeff.numerator.signum() < 0) " − " else " + "
                    }
                    val absC = coeff.abs()
                    val term = if (absC == Rational.ONE) variables[c] else "$absC${variables[c]}"
                    parts += "$sign$term"
                }
            }
            params += "${variables[pCol]} = ${parts.joinToString("").ifEmpty { "0" }}"
        }
        for (c in 0 until n) {
            if (!isPivotCol[c]) params += "${variables[c]} ∈ ℝ"
        }
        return LinearSystemSolveResult(
            variables, m, SystemSolutionSet.InfiniteSolutions(params),
            steps = buildBaseSteps(SolutionStep(EngineStrings.t("Параметрический вид", "Parametric form"), params.joinToString("; ")))
        )
    }

    private fun formatAugmentedMatrix(matrix: Array<Array<Rational>>, varCount: Int): String =
        matrix.joinToString("\n") { row ->
            val lhs = (0 until varCount).joinToString("  ") { row[it].toString().replace('-', '−') }
            val rhs = row[varCount].toString().replace('-', '−')
            "[$lhs | $rhs]"
        }
}
