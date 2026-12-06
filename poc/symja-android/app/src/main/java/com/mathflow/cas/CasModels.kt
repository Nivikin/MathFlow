package com.mathflow.cas

import com.mathflow.core.*

enum class CasOperation { SIMPLIFY, SOLVE, DIFFERENTIATE, INTEGRATE, LIMIT, MATRIX, COMPLEX, POLYNOMIAL }
enum class CasCapability { SIMPLIFY, SOLVE, DIFFERENTIATE, INTEGRATE, LIMIT, MATRIX, COMPLEX, POLYNOMIAL }
enum class CasLimitDirection { LEFT, RIGHT, BOTH }
enum class MatrixOperationKind { DETERMINANT, INVERSE, TRANSPOSE, MULTIPLY }
enum class ComplexOperationKind { ADD, SUBTRACT, MULTIPLY, DIVIDE }
enum class PolynomialOperationKind { FACTOR, EXPAND }

sealed interface CasRequest { val operation: CasOperation
    data class Simplify(val expression: ExpressionNode) : CasRequest { override val operation = CasOperation.SIMPLIFY }
    data class Solve(val equations: List<ParsedEquation>, val variables: List<String>) : CasRequest { override val operation = CasOperation.SOLVE }
    data class Differentiate(val expression: ExpressionNode, val variable: String, val order: Int = 1) : CasRequest { override val operation = CasOperation.DIFFERENTIATE }
    data class Integrate(val expression: ExpressionNode, val variable: String) : CasRequest { override val operation = CasOperation.INTEGRATE }
    data class Limit(val expression: ExpressionNode, val variable: String, val point: LimitPoint, val direction: CasLimitDirection = CasLimitDirection.BOTH) : CasRequest { override val operation = CasOperation.LIMIT }
    data class Matrix(val left: CasMatrix, val kind: MatrixOperationKind, val right: CasMatrix? = null) : CasRequest { override val operation = CasOperation.MATRIX }
    data class Complex(val left: ExactComplex, val kind: ComplexOperationKind, val right: ExactComplex) : CasRequest { override val operation = CasOperation.COMPLEX }
    data class Polynomial(val expression: ExpressionNode, val kind: PolynomialOperationKind) : CasRequest { override val operation = CasOperation.POLYNOMIAL }
}

sealed interface LimitPoint {
    data class Finite(val value: Rational) : LimitPoint
    data object PositiveInfinity : LimitPoint
    data object NegativeInfinity : LimitPoint
}

data class ExactComplex(val real: Rational, val imaginary: Rational)

data class CasMatrix(val rows: List<List<Rational>>) {
    val rowCount get() = rows.size
    val columnCount get() = rows.firstOrNull()?.size ?: 0
    init {
        require(rows.isNotEmpty() && rows.size <= MAX_DIMENSION) { "Matrix row count must be 1..$MAX_DIMENSION" }
        require(columnCount > 0 && columnCount <= MAX_DIMENSION) { "Matrix column count must be 1..$MAX_DIMENSION" }
        require(rows.all { it.size == columnCount }) { "Matrix rows must have equal lengths" }
    }
    companion object { const val MAX_DIMENSION = 8 }
}

data class CasBackendStatus(val initialized: Boolean, val available: Set<CasCapability>, val backend: String, val failure: String? = null)
sealed interface CasResult {
    data class Success(val expression: String, val operation: CasOperation, val elapsedMillis: Long, val exact: Boolean = true) : CasResult
    data class Unsupported(val message: String) : CasResult
    data class Timeout(val elapsedMillis: Long) : CasResult
    data object Cancelled : CasResult
    data object Busy : CasResult
    data class ComplexityLimit(val message: String) : CasResult
    data class Failure(val message: String, val sourceRange: SourceRange? = null) : CasResult
}

/** Parsing and equation semantics remain owned by MathFlow; CAS receives only validated typed values. */
object CasRequestParser {
    fun simplify(source: String) = CasRequest.Simplify(ExpressionParser(source).parse())
    fun differentiate(source: String, variable: String = "x", order: Int = 1) = CasRequest.Differentiate(ExpressionParser(source).parse(), variable, order)
    fun integrate(source: String, variable: String = "x") = CasRequest.Integrate(ExpressionParser(source).parse(), variable)
    fun solve(equations: List<String>, variables: List<String>): CasRequest.Solve {
        require(equations.isNotEmpty()) { "At least one equation is required" }
        require(variables.isNotEmpty()) { "At least one variable is required" }
        return CasRequest.Solve(equations.map(EquationParser::parse), variables)
    }
    fun solve(equation: String, variable: String) = solve(listOf(equation), listOf(variable))
    fun limit(source: String, variable: String, point: Rational, direction: CasLimitDirection = CasLimitDirection.BOTH) =
        CasRequest.Limit(ExpressionParser(source).parse(), variable, LimitPoint.Finite(point), direction)
    fun polynomial(source: String, kind: PolynomialOperationKind) = CasRequest.Polynomial(ExpressionParser(source).parse(), kind)
    fun matrix(matrix: CasMatrix, kind: MatrixOperationKind, right: CasMatrix? = null) = CasRequest.Matrix(matrix, kind, right)
    fun complex(left: ExactComplex, kind: ComplexOperationKind, right: ExactComplex) = CasRequest.Complex(left, kind, right)
}
