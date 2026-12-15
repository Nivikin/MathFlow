package com.mathflow.app.engine

import java.math.BigInteger
import kotlin.math.abs

/** Exact matrix over Rational numbers with Gauss-Jordan elimination and bounded dimensions. */
data class ExactMatrix(
    val rows: Int,
    val cols: Int,
    val cells: List<List<Rational>>
) {
    init {
        require(rows in 1..6 && cols in 1..6) {
            EngineStrings.t(
                "Поддерживаются матрицы размером от 1×1 до 6×6",
                "Matrix sizes from 1×1 to 6×6 are supported"
            )
        }
        require(cells.size == rows && cells.all { it.size == cols }) {
            EngineStrings.t("Некорректная структура матрицы", "Invalid matrix structure")
        }
    }

    val isSquare: Boolean get() = rows == cols

    operator fun unaryMinus(): ExactMatrix =
        ExactMatrix(rows, cols, cells.map { row -> row.map { -it } })

    operator fun plus(other: ExactMatrix): ExactMatrix {
        if (rows != other.rows || cols != other.cols) {
            throw DomainError(
                EngineStrings.t(
                    "Нельзя сложить матрицы ${rows}×$cols и ${other.rows}×${other.cols}",
                    "Cannot add ${rows}×$cols and ${other.rows}×${other.cols} matrices"
                ),
                ZERO_RANGE
            )
        }
        return ExactMatrix(rows, cols, List(rows) { r ->
            List(cols) { c -> cells[r][c] + other.cells[r][c] }
        })
    }

    operator fun minus(other: ExactMatrix): ExactMatrix {
        if (rows != other.rows || cols != other.cols) {
            throw DomainError(
                EngineStrings.t(
                    "Нельзя вычесть матрицы ${rows}×$cols и ${other.rows}×${other.cols}",
                    "Cannot subtract ${rows}×$cols and ${other.rows}×${other.cols} matrices"
                ),
                ZERO_RANGE
            )
        }
        return ExactMatrix(rows, cols, List(rows) { r ->
            List(cols) { c -> cells[r][c] - other.cells[r][c] }
        })
    }

    operator fun times(other: ExactMatrix): ExactMatrix {
        if (cols != other.rows) {
            throw DomainError(
                EngineStrings.t(
                    "Несовместимые размеры матриц для умножения: ${rows}×$cols и ${other.rows}×${other.cols}",
                    "Incompatible matrix dimensions for multiplication: ${rows}×$cols and ${other.rows}×${other.cols}"
                ),
                ZERO_RANGE
            )
        }
        return ExactMatrix(rows, other.cols, List(rows) { r ->
            List(other.cols) { c ->
                var sum = Rational.ZERO
                for (k in 0 until cols) {
                    sum += cells[r][k] * other.cells[k][c]
                }
                sum
            }
        })
    }

    fun scale(scalar: Rational): ExactMatrix =
        ExactMatrix(rows, cols, cells.map { row -> row.map { it * scalar } })

    fun divScalar(scalar: Rational): ExactMatrix {
        if (scalar == Rational.ZERO) throw DivisionByZero(ZERO_RANGE)
        return ExactMatrix(rows, cols, cells.map { row -> row.map { it / scalar } })
    }

    fun transpose(): ExactMatrix = ExactMatrix(cols, rows, List(cols) { c ->
        List(rows) { r -> cells[r][c] }
    })

    fun trace(): Rational {
        if (!isSquare) throw DomainError(
            EngineStrings.t("След определён только для квадратной матрицы", "Trace is only defined for a square matrix"),
            ZERO_RANGE
        )
        var sum = Rational.ZERO
        for (i in 0 until rows) sum += cells[i][i]
        return sum
    }

    fun determinant(): Rational {
        if (!isSquare) throw DomainError(
            EngineStrings.t("Определитель определён только для квадратной матрицы", "Determinant is only defined for a square matrix"),
            ZERO_RANGE
        )
        val budget = CalculationBudgetScope.currentOrNull()
        val n = rows
        val work = Array(n) { r -> cells[r].toTypedArray() }
        var det = Rational.ONE
        for (col in 0 until n) {
            budget?.check()
            var pivot = -1
            for (r in col until n) {
                if (work[r][col] != Rational.ZERO) {
                    pivot = r
                    break
                }
            }
            if (pivot == -1) return Rational.ZERO
            if (pivot != col) {
                val tmp = work[col]
                work[col] = work[pivot]
                work[pivot] = tmp
                det = -det
            }
            val pivotVal = work[col][col]
            det *= pivotVal
            for (r in col + 1 until n) {
                budget?.check()
                val factor = work[r][col]
                if (factor == Rational.ZERO) continue
                val ratio = factor / pivotVal
                for (c in col until n) {
                    work[r][c] = work[r][c] - ratio * work[col][c]
                }
            }
        }
        return det
    }

    fun rref(): ExactMatrix {
        val budget = CalculationBudgetScope.currentOrNull()
        val work = Array(rows) { r -> cells[r].toTypedArray() }
        var r = 0
        for (c in 0 until cols) {
            budget?.check()
            if (r >= rows) break
            var pivot = -1
            for (i in r until rows) {
                if (work[i][c] != Rational.ZERO) {
                    pivot = i
                    break
                }
            }
            if (pivot == -1) continue
            if (pivot != r) {
                val tmp = work[r]
                work[r] = work[pivot]
                work[pivot] = tmp
            }
            val pivotVal = work[r][c]
            for (j in c until cols) {
                work[r][j] = work[r][j] / pivotVal
            }
            for (i in 0 until rows) {
                budget?.check()
                if (i == r || work[i][c] == Rational.ZERO) continue
                val factor = work[i][c]
                for (j in c until cols) {
                    work[i][j] = work[i][j] - factor * work[r][j]
                }
            }
            r++
        }
        return ExactMatrix(rows, cols, List(rows) { rowIdx -> work[rowIdx].toList() })
    }

    fun rank(): Int {
        val budget = CalculationBudgetScope.currentOrNull()
        val work = Array(rows) { r -> cells[r].toTypedArray() }
        var r = 0
        for (c in 0 until cols) {
            budget?.check()
            if (r >= rows) break
            var pivot = -1
            for (i in r until rows) {
                if (work[i][c] != Rational.ZERO) {
                    pivot = i
                    break
                }
            }
            if (pivot == -1) continue
            if (pivot != r) {
                val tmp = work[r]
                work[r] = work[pivot]
                work[pivot] = tmp
            }
            val pivotVal = work[r][c]
            for (j in c until cols) {
                work[r][j] = work[r][j] / pivotVal
            }
            for (i in 0 until rows) {
                budget?.check()
                if (i == r || work[i][c] == Rational.ZERO) continue
                val factor = work[i][c]
                for (j in c until cols) {
                    work[i][j] = work[i][j] - factor * work[r][j]
                }
            }
            r++
        }
        return r
    }

    fun inverse(): ExactMatrix {
        if (!isSquare) throw DomainError(
            EngineStrings.t("Обратная матрица определена только для квадратной матрицы", "Inverse is only defined for a square matrix"),
            ZERO_RANGE
        )
        val budget = CalculationBudgetScope.currentOrNull()
        val n = rows
        val aug = Array(n) { r ->
            Array(2 * n) { c ->
                when {
                    c < n -> cells[r][c]
                    c - n == r -> Rational.ONE
                    else -> Rational.ZERO
                }
            }
        }
        for (col in 0 until n) {
            budget?.check()
            var pivot = -1
            for (r in col until n) {
                if (aug[r][col] != Rational.ZERO) {
                    pivot = r
                    break
                }
            }
            if (pivot == -1) {
                throw DomainError(
                    EngineStrings.t(
                        "Матрица вырождена (det = 0): обратной матрицы не существует",
                        "Matrix is singular (det = 0): inverse does not exist"
                    ),
                    ZERO_RANGE
                )
            }
            if (pivot != col) {
                val tmp = aug[col]
                aug[col] = aug[pivot]
                aug[pivot] = tmp
            }
            val pivotVal = aug[col][col]
            for (c in 0 until 2 * n) {
                aug[col][c] = aug[col][c] / pivotVal
            }
            for (r in 0 until n) {
                budget?.check()
                if (r == col || aug[r][col] == Rational.ZERO) continue
                val factor = aug[r][col]
                for (c in 0 until 2 * n) {
                    aug[r][c] = aug[r][c] - factor * aug[col][c]
                }
            }
        }
        return ExactMatrix(n, n, List(n) { r ->
            List(n) { c -> aug[r][n + c] }
        })
    }

    fun pow(exponent: Int): ExactMatrix {
        if (!isSquare) throw DomainError(
            EngineStrings.t("В степень можно возводить только квадратную матрицу", "Only a square matrix can be raised to a power"),
            ZERO_RANGE
        )
        if (abs(exponent) > 64) throw ExpressionTooComplex(
            EngineStrings.t("Показатель степени матрицы не должен превышать 64", "Matrix exponent must not exceed 64")
        )
        if (exponent == 0) return identity(rows)
        val budget = CalculationBudgetScope.currentOrNull()
        val base = if (exponent < 0) inverse() else this
        var exp = abs(exponent)
        var res = identity(rows)
        var cur = base
        while (exp > 0) {
            budget?.check()
            if ((exp and 1) == 1) res *= cur
            exp = exp ushr 1
            if (exp > 0) cur *= cur
        }
        return res
    }

    companion object {
        private val ZERO_RANGE = SourceRange(0, 0)

        fun identity(size: Int): ExactMatrix = ExactMatrix(size, size, List(size) { r ->
            List(size) { c -> if (r == c) Rational.ONE else Rational.ZERO }
        })
    }
}

private data class ApproxMatrix(val rows: Int, val cols: Int, val cells: List<List<Double>>) {
    operator fun unaryMinus() = ApproxMatrix(rows, cols, cells.map { r -> r.map { -it } })

    operator fun plus(other: ApproxMatrix): ApproxMatrix {
        if (rows != other.rows || cols != other.cols) {
            throw DomainError(
                EngineStrings.t(
                    "Нельзя сложить матрицы ${rows}×$cols и ${other.rows}×${other.cols}",
                    "Cannot add ${rows}×$cols and ${other.rows}×${other.cols} matrices"
                ),
                SourceRange(0, 0)
            )
        }
        return ApproxMatrix(rows, cols, List(rows) { r -> List(cols) { c -> cells[r][c] + other.cells[r][c] } })
    }

    operator fun minus(other: ApproxMatrix): ApproxMatrix {
        if (rows != other.rows || cols != other.cols) {
            throw DomainError(
                EngineStrings.t(
                    "Нельзя вычесть матрицы ${rows}×$cols и ${other.rows}×${other.cols}",
                    "Cannot subtract ${rows}×$cols and ${other.rows}×${other.cols} matrices"
                ),
                SourceRange(0, 0)
            )
        }
        return ApproxMatrix(rows, cols, List(rows) { r -> List(cols) { c -> cells[r][c] - other.cells[r][c] } })
    }

    operator fun times(other: ApproxMatrix): ApproxMatrix {
        if (cols != other.rows) {
            throw DomainError(
                EngineStrings.t(
                    "Несовместимые размеры матриц для умножения: ${rows}×$cols и ${other.rows}×${other.cols}",
                    "Incompatible matrix dimensions for multiplication: ${rows}×$cols and ${other.rows}×${other.cols}"
                ),
                SourceRange(0, 0)
            )
        }
        return ApproxMatrix(rows, other.cols, List(rows) { r ->
            List(other.cols) { c ->
                var s = 0.0
                for (k in 0 until cols) s += cells[r][k] * other.cells[k][c]
                s
            }
        })
    }

    fun scale(k: Double) = ApproxMatrix(rows, cols, cells.map { r -> r.map { it * k } })

    fun divScalar(k: Double): ApproxMatrix {
        if (abs(k) < 1e-15) throw DivisionByZero(SourceRange(0, 0))
        return ApproxMatrix(rows, cols, cells.map { r -> r.map { it / k } })
    }

    fun transpose() = ApproxMatrix(cols, rows, List(cols) { c -> List(rows) { r -> cells[r][c] } })

    fun trace(): Double {
        if (rows != cols) throw DomainError(
            EngineStrings.t("След определён только для квадратной матрицы", "Trace is only defined for a square matrix"),
            SourceRange(0, 0)
        )
        return (0 until rows).sumOf { cells[it][it] }
    }

    fun determinant(): Double {
        if (rows != cols) throw DomainError(
            EngineStrings.t("Определитель определён только для квадратной матрицы", "Determinant is only defined for a square matrix"),
            SourceRange(0, 0)
        )
        val n = rows
        val work = Array(n) { r -> cells[r].toDoubleArray() }
        var det = 1.0
        for (col in 0 until n) {
            var pivot = col
            for (r in col + 1 until n) if (abs(work[r][col]) > abs(work[pivot][col])) pivot = r
            if (abs(work[pivot][col]) < 1e-12) return 0.0
            if (pivot != col) {
                val tmp = work[col]; work[col] = work[pivot]; work[pivot] = tmp
                det = -det
            }
            det *= work[col][col]
            for (r in col + 1 until n) {
                val factor = work[r][col] / work[col][col]
                for (c in col until n) work[r][c] -= factor * work[col][c]
            }
        }
        return det
    }

    fun rref(): ApproxMatrix {
        val work = Array(rows) { r -> cells[r].toDoubleArray() }
        var r = 0
        for (c in 0 until cols) {
            if (r >= rows) break
            var pivot = r
            for (i in r + 1 until rows) if (abs(work[i][c]) > abs(work[pivot][c])) pivot = i
            if (abs(work[pivot][c]) < 1e-11) continue
            if (pivot != r) { val tmp = work[r]; work[r] = work[pivot]; work[pivot] = tmp }
            val pv = work[r][c]
            for (j in c until cols) work[r][j] /= pv
            for (i in 0 until rows) {
                if (i == r || abs(work[i][c]) < 1e-11) continue
                val f = work[i][c]
                for (j in c until cols) work[i][j] -= f * work[r][j]
            }
            r++
        }
        return ApproxMatrix(rows, cols, List(rows) { rowIdx ->
            work[rowIdx].map { if (abs(it) < 1e-12) 0.0 else it }
        })
    }

    fun rank(): Int {
        val work = Array(rows) { r -> cells[r].toDoubleArray() }
        var r = 0
        for (c in 0 until cols) {
            if (r >= rows) break
            var pivot = r
            for (i in r + 1 until rows) if (abs(work[i][c]) > abs(work[pivot][c])) pivot = i
            if (abs(work[pivot][c]) < 1e-11) continue
            if (pivot != r) { val tmp = work[r]; work[r] = work[pivot]; work[pivot] = tmp }
            val pv = work[r][c]
            for (j in c until cols) work[r][j] /= pv
            for (i in 0 until rows) {
                if (i == r || abs(work[i][c]) < 1e-11) continue
                val f = work[i][c]
                for (j in c until cols) work[i][j] -= f * work[r][j]
            }
            r++
        }
        return r
    }

    fun inverse(): ApproxMatrix {
        if (rows != cols) throw DomainError(
            EngineStrings.t("Обратная матрица определена только для квадратной матрицы", "Inverse is only defined for a square matrix"),
            SourceRange(0, 0)
        )
        val n = rows
        val aug = Array(n) { r -> DoubleArray(2 * n) { c -> when { c < n -> cells[r][c]; c - n == r -> 1.0; else -> 0.0 } } }
        for (col in 0 until n) {
            var pivot = col
            for (r in col + 1 until n) if (abs(aug[r][col]) > abs(aug[pivot][col])) pivot = r
            if (abs(aug[pivot][col]) < 1e-12) {
                throw DomainError(
                    EngineStrings.t(
                        "Матрица вырождена (det = 0): обратной матрицы не существует",
                        "Matrix is singular (det = 0): inverse does not exist"
                    ),
                    SourceRange(0, 0)
                )
            }
            if (pivot != col) { val tmp = aug[col]; aug[col] = aug[pivot]; aug[pivot] = tmp }
            val pv = aug[col][col]
            for (c in 0 until 2 * n) aug[col][c] /= pv
            for (r in 0 until n) {
                if (r == col || abs(aug[r][col]) < 1e-12) continue
                val f = aug[r][col]
                for (c in 0 until 2 * n) aug[r][c] -= f * aug[col][c]
            }
        }
        return ApproxMatrix(n, n, List(n) { r -> List(n) { c -> aug[r][n + c] } })
    }

    fun pow(exponent: Int): ApproxMatrix {
        if (rows != cols) throw DomainError(
            EngineStrings.t("В степень можно возводить только квадратную матрицу", "Only a square matrix can be raised to a power"),
            SourceRange(0, 0)
        )
        if (abs(exponent) > 64) throw ExpressionTooComplex(
            EngineStrings.t("Показатель степени матрицы не должен превышать 64", "Matrix exponent must not exceed 64")
        )
        if (exponent == 0) return ApproxMatrix(rows, rows, List(rows) { r -> List(rows) { c -> if (r == c) 1.0 else 0.0 } })
        val base = if (exponent < 0) inverse() else this
        var exp = abs(exponent)
        var res = ApproxMatrix(rows, rows, List(rows) { r -> List(rows) { c -> if (r == c) 1.0 else 0.0 } })
        var cur = base
        while (exp > 0) {
            if ((exp and 1) == 1) res *= cur
            exp = exp ushr 1
            if (exp > 0) cur *= cur
        }
        return res
    }
}

object MatrixExpressionEngine {
    private val MATRIX_FUNCTIONS = setOf("__list__", "det", "inv", "trans", "rank", "rref", "trace")

    fun usesMatrixSemantics(node: ExpressionNode): Boolean = when (node) {
        is GroupExpression -> usesMatrixSemantics(node.expression)
        is UnaryExpression -> usesMatrixSemantics(node.operand)
        is PostfixExpression -> usesMatrixSemantics(node.operand)
        is BinaryExpression -> usesMatrixSemantics(node.left) || usesMatrixSemantics(node.right)
        is FunctionCall -> node.name in MATRIX_FUNCTIONS || node.arguments.any(::usesMatrixSemantics)
        else -> false
    }

    fun evaluate(
        node: ExpressionNode,
        angleMode: AngleMode,
        precision: Int,
        ansValue: NumericValue?
    ): MathResult {
        val v = evalValue(node, angleMode, ansValue)
        val steps = buildMatrixSteps(node, v, angleMode, precision, ansValue)
        return when (v) {
            is MatrixValue.ExactMat -> toMatrixResult(v.matrix, precision).copy(steps = steps)
            is MatrixValue.ApproxMat -> toApproxMatrixResult(v.matrix, precision).copy(steps = steps)
            is MatrixValue.ExactScalar -> MathResult.ExactScalar(v.value.toString(), steps = steps)
            is MatrixValue.ApproxScalar -> MathResult.ApproximateScalar(
                v.value,
                NumericExpressionEngine.formatApproximation(v.value, precision),
                precision,
                steps = steps
            )
        }
    }

    private fun buildMatrixSteps(
        node: ExpressionNode,
        resultValue: MatrixValue,
        angleMode: AngleMode,
        precision: Int,
        ansValue: NumericValue?
    ): List<SolutionStep> {
        val unwrapped = unwrapGroup(node)
        fun fmtVal(mv: MatrixValue): String = when (mv) {
            is MatrixValue.ExactMat -> formatExactMatrixRows(mv.matrix)
            is MatrixValue.ApproxMat -> formatApproxMatrixRows(mv.matrix, precision)
            is MatrixValue.ExactScalar -> mv.value.toString().replace('-', '−')
            is MatrixValue.ApproxScalar -> NumericExpressionEngine.formatApproximation(mv.value, precision).replace('-', '−')
        }
        return when {
            unwrapped is FunctionCall && unwrapped.name == "det" && unwrapped.arguments.size == 1 -> {
                val argVal = runCatching { evalValue(unwrapped.arguments.single(), angleMode, ansValue) }.getOrNull() ?: return emptyList()
                val resText = fmtVal(resultValue)
                buildList {
                    add(SolutionStep(EngineStrings.t("Исходная матрица", "Original matrix"), fmtVal(argVal)))
                    when {
                        argVal is MatrixValue.ExactMat && argVal.matrix.rows == 2 && argVal.matrix.cols == 2 -> {
                            val c = argVal.matrix.cells
                            add(
                                SolutionStep(
                                    EngineStrings.t("Определитель 2×2", "2×2 Determinant"),
                                    "(${fmtRat(c[0][0])})·(${fmtRat(c[1][1])}) − (${fmtRat(c[0][1])})·(${fmtRat(c[1][0])})"
                                )
                            )
                        }
                        argVal is MatrixValue.ApproxMat && argVal.matrix.rows == 2 && argVal.matrix.cols == 2 -> {
                            val c = argVal.matrix.cells
                            val f = { d: Double -> NumericExpressionEngine.formatApproximation(d, precision).replace('-', '−') }
                            add(
                                SolutionStep(
                                    EngineStrings.t("Определитель 2×2", "2×2 Determinant"),
                                    "(${f(c[0][0])})·(${f(c[1][1])}) − (${f(c[0][1])})·(${f(c[1][0])})"
                                )
                            )
                        }
                        else -> add(
                            SolutionStep(
                                EngineStrings.t("Метод Гаусса", "Gaussian elimination"),
                                EngineStrings.t("Приведение к треугольному виду", "Row reduction to triangular form")
                            )
                        )
                    }
                    add(SolutionStep(EngineStrings.t("Определитель", "Determinant"), "det = $resText"))
                }
            }
            unwrapped is FunctionCall && unwrapped.name == "inv" && unwrapped.arguments.size == 1 -> {
                val argVal = runCatching { evalValue(unwrapped.arguments.single(), angleMode, ansValue) }.getOrNull() ?: return emptyList()
                val detText = when (argVal) {
                    is MatrixValue.ExactMat -> runCatching { fmtRat(argVal.matrix.determinant()) }.getOrNull()
                    is MatrixValue.ApproxMat -> runCatching { NumericExpressionEngine.formatApproximation(argVal.matrix.determinant(), precision).replace('-', '−') }.getOrNull()
                    else -> null
                }
                buildList {
                    add(SolutionStep(EngineStrings.t("Исходная матрица A", "Original matrix A"), fmtVal(argVal)))
                    if (detText != null) add(
                        SolutionStep(
                            EngineStrings.t("Проверка невырожденности", "Non-singularity check"),
                            "det(A) = $detText ≠ 0"
                        )
                    )
                    add(SolutionStep(EngineStrings.t("Метод Гаусса–Жордана", "Gauss–Jordan elimination"), "[A | I] → [I | A⁻¹]"))
                    add(SolutionStep(EngineStrings.t("Обратная матрица A⁻¹", "Inverse matrix A⁻¹"), fmtVal(resultValue)))
                }
            }
            unwrapped is FunctionCall && unwrapped.name == "trans" && unwrapped.arguments.size == 1 -> {
                val argVal = runCatching { evalValue(unwrapped.arguments.single(), angleMode, ansValue) }.getOrNull() ?: return emptyList()
                listOf(
                    SolutionStep(EngineStrings.t("Исходная матрица A", "Original matrix A"), fmtVal(argVal)),
                    SolutionStep(EngineStrings.t("Транспонирование", "Transpose"), "(Aᵀ)ᵢⱼ = Aⱼᵢ"),
                    SolutionStep(EngineStrings.t("Результат Aᵀ", "Result Aᵀ"), fmtVal(resultValue))
                )
            }
            unwrapped is FunctionCall && (unwrapped.name == "rank" || unwrapped.name == "trace") && unwrapped.arguments.size == 1 -> {
                val argVal = runCatching { evalValue(unwrapped.arguments.single(), angleMode, ansValue) }.getOrNull() ?: return emptyList()
                val title = if (unwrapped.name == "rank") {
                    EngineStrings.t("Ранг матрицы", "Matrix rank")
                } else {
                    EngineStrings.t("След матрицы", "Matrix trace")
                }
                val opFormula = if (unwrapped.name == "rank") {
                    EngineStrings.t("rank(A) = число ненулевых строк RREF", "rank(A) = number of non-zero rows in RREF")
                } else {
                    "tr(A) = ∑ aᵢᵢ"
                }
                listOf(
                    SolutionStep(EngineStrings.t("Исходная матрица A", "Original matrix A"), fmtVal(argVal)),
                    SolutionStep(title, "$opFormula = ${fmtVal(resultValue)}")
                )
            }
            unwrapped is BinaryExpression && (resultValue is MatrixValue.ExactMat || resultValue is MatrixValue.ApproxMat) -> {
                val lVal = runCatching { evalValue(unwrapped.left, angleMode, ansValue) }.getOrNull()
                val rVal = runCatching { evalValue(unwrapped.right, angleMode, ansValue) }.getOrNull()
                if (lVal != null && rVal != null) {
                    val opSym = when (unwrapped.operator) {
                        BinaryOperator.ADD -> "+"
                        BinaryOperator.SUBTRACT -> "−"
                        BinaryOperator.MULTIPLY -> "×"
                        BinaryOperator.DIVIDE -> "÷"
                        BinaryOperator.POWER -> "^"
                    }
                    listOf(
                        SolutionStep(EngineStrings.t("Операнд 1", "Operand 1"), fmtVal(lVal)),
                        SolutionStep(EngineStrings.t("Операция ($opSym)", "Operation ($opSym)"), fmtVal(rVal)),
                        SolutionStep(EngineStrings.t("Результат", "Result"), fmtVal(resultValue))
                    )
                } else emptyList()
            }
            else -> emptyList()
        }
    }

    private fun unwrapGroup(node: ExpressionNode): ExpressionNode =
        if (node is GroupExpression) unwrapGroup(node.expression) else node

    private fun fmtRat(r: Rational): String = r.toString().replace('-', '−')

    private fun formatExactMatrixRows(m: ExactMatrix): String =
        m.cells.joinToString("\n") { row ->
            "[${row.joinToString("  ") { fmtRat(it) }}]"
        }

    private fun formatApproxMatrixRows(m: ApproxMatrix, precision: Int): String =
        m.cells.joinToString("\n") { row ->
            "[${row.joinToString("  ") { NumericExpressionEngine.formatApproximation(it, precision).replace('-', '−') }}]"
        }

    internal fun parseExactMatrixNodeOrNull(
        node: ExpressionNode,
        angleMode: AngleMode,
        ansValue: NumericValue?
    ): ExactMatrix? = when (val v = runCatching { evalValue(node, angleMode, ansValue) }.getOrNull()) {
        is MatrixValue.ExactMat -> v.matrix
        else -> null
    }

    private sealed interface MatrixValue {
        data class ExactMat(val matrix: ExactMatrix) : MatrixValue
        data class ApproxMat(val matrix: ApproxMatrix) : MatrixValue
        data class ExactScalar(val value: Rational) : MatrixValue
        data class ApproxScalar(val value: Double) : MatrixValue
    }

    private fun toApprox(m: ExactMatrix): ApproxMatrix =
        ApproxMatrix(m.rows, m.cols, m.cells.map { r -> r.map { it.toDoubleChecked() } })

    private fun evalValue(node: ExpressionNode, angleMode: AngleMode, ansValue: NumericValue?): MatrixValue = when (node) {
        is GroupExpression -> evalValue(node.expression, angleMode, ansValue)
        is NumberLiteral -> MatrixValue.ExactScalar(node.value)
        is FunctionCall -> when (node.name) {
            "__list__" -> evalMatrixLiteral(node, angleMode, ansValue)
            "det" -> {
                val arg = evalValue(
                    node.arguments.singleOrNull() ?: throw SyntaxError(
                        EngineStrings.t("det ожидает матрицу", "det expects a matrix"),
                        node.sourceRange
                    ),
                    angleMode,
                    ansValue
                )
                when (arg) {
                    is MatrixValue.ExactMat -> MatrixValue.ExactScalar(arg.matrix.determinant())
                    is MatrixValue.ApproxMat -> MatrixValue.ApproxScalar(arg.matrix.determinant())
                    else -> throw DomainError(
                        EngineStrings.t("Аргумент det должен быть матрицей", "Argument of det must be a matrix"),
                        node.sourceRange
                    )
                }
            }
            "inv" -> {
                val arg = evalValue(
                    node.arguments.singleOrNull() ?: throw SyntaxError(
                        EngineStrings.t("inv ожидает матрицу", "inv expects a matrix"),
                        node.sourceRange
                    ),
                    angleMode,
                    ansValue
                )
                when (arg) {
                    is MatrixValue.ExactMat -> MatrixValue.ExactMat(arg.matrix.inverse())
                    is MatrixValue.ApproxMat -> MatrixValue.ApproxMat(arg.matrix.inverse())
                    else -> throw DomainError(
                        EngineStrings.t("Аргумент inv должен быть матрицей", "Argument of inv must be a matrix"),
                        node.sourceRange
                    )
                }
            }
            "trans" -> {
                val arg = evalValue(
                    node.arguments.singleOrNull() ?: throw SyntaxError(
                        EngineStrings.t("trans ожидает матрицу", "trans expects a matrix"),
                        node.sourceRange
                    ),
                    angleMode,
                    ansValue
                )
                when (arg) {
                    is MatrixValue.ExactMat -> MatrixValue.ExactMat(arg.matrix.transpose())
                    is MatrixValue.ApproxMat -> MatrixValue.ApproxMat(arg.matrix.transpose())
                    else -> throw DomainError(
                        EngineStrings.t("Аргумент trans должен быть матрицей", "Argument of trans must be a matrix"),
                        node.sourceRange
                    )
                }
            }
            "rank" -> {
                val arg = evalValue(
                    node.arguments.singleOrNull() ?: throw SyntaxError(
                        EngineStrings.t("rank ожидает матрицу", "rank expects a matrix"),
                        node.sourceRange
                    ),
                    angleMode,
                    ansValue
                )
                when (arg) {
                    is MatrixValue.ExactMat -> MatrixValue.ExactScalar(Rational.of(arg.matrix.rank().toLong()))
                    is MatrixValue.ApproxMat -> MatrixValue.ExactScalar(Rational.of(arg.matrix.rank().toLong()))
                    else -> throw DomainError(
                        EngineStrings.t("Аргумент rank должен быть матрицей", "Argument of rank must be a matrix"),
                        node.sourceRange
                    )
                }
            }
            "rref" -> {
                val arg = evalValue(
                    node.arguments.singleOrNull() ?: throw SyntaxError(
                        EngineStrings.t("rref ожидает матрицу", "rref expects a matrix"),
                        node.sourceRange
                    ),
                    angleMode,
                    ansValue
                )
                when (arg) {
                    is MatrixValue.ExactMat -> MatrixValue.ExactMat(arg.matrix.rref())
                    is MatrixValue.ApproxMat -> MatrixValue.ApproxMat(arg.matrix.rref())
                    else -> throw DomainError(
                        EngineStrings.t("Аргумент rref должен быть матрицей", "Argument of rref must be a matrix"),
                        node.sourceRange
                    )
                }
            }
            "trace" -> {
                val arg = evalValue(
                    node.arguments.singleOrNull() ?: throw SyntaxError(
                        EngineStrings.t("trace ожидает матрицу", "trace expects a matrix"),
                        node.sourceRange
                    ),
                    angleMode,
                    ansValue
                )
                when (arg) {
                    is MatrixValue.ExactMat -> MatrixValue.ExactScalar(arg.matrix.trace())
                    is MatrixValue.ApproxMat -> MatrixValue.ApproxScalar(arg.matrix.trace())
                    else -> throw DomainError(
                        EngineStrings.t("Аргумент trace должен быть матрицей", "Argument of trace must be a matrix"),
                        node.sourceRange
                    )
                }
            }
            else -> evalScalarNode(node, angleMode, ansValue)
        }
        is UnaryExpression -> {
            val op = evalValue(node.operand, angleMode, ansValue)
            when (node.operator) {
                UnaryOperator.PLUS -> op
                UnaryOperator.MINUS -> when (op) {
                    is MatrixValue.ExactMat -> MatrixValue.ExactMat(-op.matrix)
                    is MatrixValue.ApproxMat -> MatrixValue.ApproxMat(-op.matrix)
                    is MatrixValue.ExactScalar -> MatrixValue.ExactScalar(-op.value)
                    is MatrixValue.ApproxScalar -> MatrixValue.ApproxScalar(-op.value)
                }
                UnaryOperator.SQUARE_ROOT -> evalScalarNode(node, angleMode, ansValue)
            }
        }
        is BinaryExpression -> evalBinary(node, angleMode, ansValue)
        else -> evalScalarNode(node, angleMode, ansValue)
    }

    private fun evalScalarNode(node: ExpressionNode, angleMode: AngleMode, ansValue: NumericValue?): MatrixValue =
        when (val v = NumericExpressionEngine.evaluateTreeValue(node, angleMode, ansValue)) {
            is NumericValue.Exact -> MatrixValue.ExactScalar(v.value)
            is NumericValue.Approximate -> MatrixValue.ApproxScalar(v.value)
        }

    private fun evalMatrixLiteral(call: FunctionCall, angleMode: AngleMode, ansValue: NumericValue?): MatrixValue {
        if (call.arguments.isEmpty()) throw SyntaxError(
            EngineStrings.t("Матрица не может быть пустой", "Matrix cannot be empty"),
            call.sourceRange
        )
        val first = call.arguments.first()
        val rawRows = if (first is FunctionCall && first.name == "__list__") {
            call.arguments.map { arg ->
                if (arg !is FunctionCall || arg.name != "__list__" || arg.arguments.isEmpty()) {
                    throw SyntaxError(
                        EngineStrings.t("Некорректная строка матрицы", "Invalid matrix row"),
                        arg.sourceRange
                    )
                }
                arg.arguments
            }
        } else {
            listOf(call.arguments)
        }
        val rowCount = rawRows.size
        val colCount = rawRows.first().size
        if (rowCount !in 1..6 || colCount !in 1..6) {
            throw DomainError(
                EngineStrings.t("Размер матрицы должен быть от 1×1 до 6×6", "Matrix size must be between 1×1 and 6×6"),
                call.sourceRange
            )
        }
        if (rawRows.any { it.size != colCount }) {
            throw SyntaxError(
                EngineStrings.t(
                    "Все строки матрицы должны иметь одинаковую длину",
                    "All matrix rows must have the same length"
                ),
                call.sourceRange
            )
        }
        var allExact = true
        val evaluatedRows = rawRows.map { row ->
            row.map { cell ->
                val v = NumericExpressionEngine.evaluateTreeValue(cell, angleMode, ansValue)
                if (v !is NumericValue.Exact) allExact = false
                v
            }
        }
        return if (allExact) {
            MatrixValue.ExactMat(ExactMatrix(rowCount, colCount, evaluatedRows.map { r -> r.map { (it as NumericValue.Exact).value } }))
        } else {
            MatrixValue.ApproxMat(ApproxMatrix(rowCount, colCount, evaluatedRows.map { r ->
                r.map {
                    when (it) {
                        is NumericValue.Exact -> it.value.toDoubleChecked()
                        is NumericValue.Approximate -> it.value
                    }
                }
            }))
        }
    }

    private fun evalBinary(node: BinaryExpression, angleMode: AngleMode, ansValue: NumericValue?): MatrixValue {
        val left = evalValue(node.left, angleMode, ansValue)
        val right = evalValue(node.right, angleMode, ansValue)
        return when (node.operator) {
            BinaryOperator.ADD -> when {
                left is MatrixValue.ExactMat && right is MatrixValue.ExactMat -> MatrixValue.ExactMat(left.matrix + right.matrix)
                left.isMatrix() && right.isMatrix() -> MatrixValue.ApproxMat(left.asApproxMat() + right.asApproxMat())
                left.isScalar() && right.isScalar() -> combineScalars(BinaryOperator.ADD, left, right, node.sourceRange)
                else -> throw DomainError(
                    EngineStrings.t("Нельзя сложить матрицу и число", "Cannot add a matrix and a scalar"),
                    node.sourceRange
                )
            }
            BinaryOperator.SUBTRACT -> when {
                left is MatrixValue.ExactMat && right is MatrixValue.ExactMat -> MatrixValue.ExactMat(left.matrix - right.matrix)
                left.isMatrix() && right.isMatrix() -> MatrixValue.ApproxMat(left.asApproxMat() - right.asApproxMat())
                left.isScalar() && right.isScalar() -> combineScalars(BinaryOperator.SUBTRACT, left, right, node.sourceRange)
                else -> throw DomainError(
                    EngineStrings.t("Нельзя вычесть матрицу и число", "Cannot subtract a matrix and a scalar"),
                    node.sourceRange
                )
            }
            BinaryOperator.MULTIPLY -> when {
                left is MatrixValue.ExactMat && right is MatrixValue.ExactMat -> MatrixValue.ExactMat(left.matrix * right.matrix)
                left.isMatrix() && right.isMatrix() -> MatrixValue.ApproxMat(left.asApproxMat() * right.asApproxMat())
                left is MatrixValue.ExactMat && right is MatrixValue.ExactScalar -> MatrixValue.ExactMat(left.matrix.scale(right.value))
                left is MatrixValue.ExactScalar && right is MatrixValue.ExactMat -> MatrixValue.ExactMat(right.matrix.scale(left.value))
                left.isMatrix() && right.isScalar() -> MatrixValue.ApproxMat(left.asApproxMat().scale(right.asDouble()))
                left.isScalar() && right.isMatrix() -> MatrixValue.ApproxMat(right.asApproxMat().scale(left.asDouble()))
                left.isScalar() && right.isScalar() -> combineScalars(BinaryOperator.MULTIPLY, left, right, node.sourceRange)
                else -> throw DomainError(
                    EngineStrings.t("Некорректное умножение", "Invalid multiplication"),
                    node.sourceRange
                )
            }
            BinaryOperator.DIVIDE -> when {
                left is MatrixValue.ExactMat && right is MatrixValue.ExactScalar -> MatrixValue.ExactMat(left.matrix.divScalar(right.value))
                left.isMatrix() && right.isScalar() -> MatrixValue.ApproxMat(left.asApproxMat().divScalar(right.asDouble()))
                left.isScalar() && right.isScalar() -> combineScalars(BinaryOperator.DIVIDE, left, right, node.sourceRange)
                else -> throw DomainError(
                    EngineStrings.t(
                        "Деление на матрицу не определено: используйте inv(A)",
                        "Division by a matrix is undefined: use inv(A)"
                    ),
                    node.sourceRange
                )
            }
            BinaryOperator.POWER -> when {
                left.isMatrix() && right.isScalar() -> {
                    val expRat = (right as? MatrixValue.ExactScalar)?.value
                    val expInt = if (expRat != null && expRat.isInteger() && expRat.numerator.abs() <= BigInteger.valueOf(64)) {
                        expRat.numerator.toInt()
                    } else {
                        val d = right.asDouble()
                        val rounded = kotlin.math.round(d)
                        if (abs(d - rounded) > 1e-9 || abs(rounded) > 64) {
                            throw DomainError(
                                EngineStrings.t(
                                    "Показатель степени матрицы должен быть целым числом",
                                    "Matrix exponent must be an integer"
                                ),
                                node.sourceRange
                            )
                        }
                        rounded.toInt()
                    }
                    if (left is MatrixValue.ExactMat) MatrixValue.ExactMat(left.matrix.pow(expInt))
                    else MatrixValue.ApproxMat(left.asApproxMat().pow(expInt))
                }
                left.isScalar() && right.isScalar() -> combineScalars(BinaryOperator.POWER, left, right, node.sourceRange)
                else -> throw DomainError(
                    EngineStrings.t(
                        "Некорректная операция возведения в степень",
                        "Invalid exponentiation operation"
                    ),
                    node.sourceRange
                )
            }
        }
    }

    private fun MatrixValue.isMatrix() = this is MatrixValue.ExactMat || this is MatrixValue.ApproxMat
    private fun MatrixValue.isScalar() = this is MatrixValue.ExactScalar || this is MatrixValue.ApproxScalar
    private fun MatrixValue.asApproxMat() = when (this) {
        is MatrixValue.ExactMat -> toApprox(matrix)
        is MatrixValue.ApproxMat -> matrix
        else -> error("Not a matrix")
    }
    private fun MatrixValue.asDouble() = when (this) {
        is MatrixValue.ExactScalar -> value.toDoubleChecked()
        is MatrixValue.ApproxScalar -> value
        else -> error("Not a scalar")
    }

    private fun combineScalars(op: BinaryOperator, left: MatrixValue, right: MatrixValue, range: SourceRange): MatrixValue {
        if (left is MatrixValue.ExactScalar && right is MatrixValue.ExactScalar) {
            return when (op) {
                BinaryOperator.ADD -> MatrixValue.ExactScalar(left.value + right.value)
                BinaryOperator.SUBTRACT -> MatrixValue.ExactScalar(left.value - right.value)
                BinaryOperator.MULTIPLY -> MatrixValue.ExactScalar(left.value * right.value)
                BinaryOperator.DIVIDE -> if (right.value == Rational.ZERO) throw DivisionByZero(range) else MatrixValue.ExactScalar(left.value / right.value)
                BinaryOperator.POWER -> {
                    val exact = RadicalMath.exactRationalPower(left.value, right.value)
                    if (exact != null) MatrixValue.ExactScalar(exact)
                    else MatrixValue.ApproxScalar(Math.pow(left.value.toDoubleChecked(), right.value.toDoubleChecked()))
                }
            }
        }
        val l = left.asDouble()
        val r = right.asDouble()
        return when (op) {
            BinaryOperator.ADD -> MatrixValue.ApproxScalar(l + r)
            BinaryOperator.SUBTRACT -> MatrixValue.ApproxScalar(l - r)
            BinaryOperator.MULTIPLY -> MatrixValue.ApproxScalar(l * r)
            BinaryOperator.DIVIDE -> if (abs(r) < 1e-15) throw DivisionByZero(range) else MatrixValue.ApproxScalar(l / r)
            BinaryOperator.POWER -> MatrixValue.ApproxScalar(Math.pow(l, r))
        }
    }

    private fun toMatrixResult(matrix: ExactMatrix, precision: Int): MathResult.Matrix {
        val exactRows = matrix.cells.map { row -> row.map { it.toString() } }
        val decimalRows = matrix.cells.map { row ->
            row.map { r ->
                if (r.isInteger()) r.numerator.toString()
                else NumericExpressionEngine.formatApproximation(r.toDoubleChecked(), precision)
            }
        }
        val det = if (matrix.isSquare) runCatching { matrix.determinant() }.getOrNull() else null
        val tr = if (matrix.isSquare) runCatching { matrix.trace() }.getOrNull() else null
        val rk = runCatching { matrix.rank() }.getOrNull()
        return MathResult.Matrix(
            rows = exactRows,
            decimalRows = decimalRows,
            determinant = det?.toString(),
            determinantDecimal = det?.let {
                if (it.isInteger()) it.numerator.toString()
                else NumericExpressionEngine.formatApproximation(it.toDoubleChecked(), precision)
            },
            rank = rk,
            trace = tr?.toString(),
            traceDecimal = tr?.let {
                if (it.isInteger()) it.numerator.toString()
                else NumericExpressionEngine.formatApproximation(it.toDoubleChecked(), precision)
            }
        )
    }

    private fun toApproxMatrixResult(matrix: ApproxMatrix, precision: Int): MathResult.Matrix {
        val formattedRows = matrix.cells.map { row ->
            row.map { NumericExpressionEngine.formatApproximation(it, precision) }
        }
        val det = if (matrix.rows == matrix.cols) runCatching { matrix.determinant() }.getOrNull() else null
        val tr = if (matrix.rows == matrix.cols) runCatching { matrix.trace() }.getOrNull() else null
        val rk = runCatching { matrix.rank() }.getOrNull()
        return MathResult.Matrix(
            rows = formattedRows,
            decimalRows = formattedRows,
            determinant = det?.let { NumericExpressionEngine.formatApproximation(it, precision) },
            determinantDecimal = det?.let { NumericExpressionEngine.formatApproximation(it, precision) },
            rank = rk,
            trace = tr?.let { NumericExpressionEngine.formatApproximation(it, precision) },
            traceDecimal = tr?.let { NumericExpressionEngine.formatApproximation(it, precision) }
        )
    }
}
