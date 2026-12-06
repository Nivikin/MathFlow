package com.mathflow.cas

import android.os.Bundle
import com.mathflow.core.*

/** Versioned Bundle wire format for the private cross-process CAS Binder/Messenger boundary. */
object CasWireCodec {
    private const val VERSION = 1
    fun encode(request: CasRequest): Bundle = Bundle().apply {
        putInt("v", VERSION); putString("op", request.operation.name)
        when (request) {
            is CasRequest.Simplify -> putBundle("expression", node(request.expression))
            is CasRequest.Differentiate -> { putBundle("expression", node(request.expression)); putString("variable", request.variable); putInt("order", request.order) }
            is CasRequest.Integrate -> { putBundle("expression", node(request.expression)); putString("variable", request.variable) }
            is CasRequest.Solve -> {
                putStringArrayList("variables", ArrayList(request.variables))
                putParcelableArrayList("equations", ArrayList(request.equations.map { Bundle().apply { putString("source", it.original); putBundle("left", node(it.left)); putBundle("right", node(it.right)) } }))
            }
            is CasRequest.Limit -> {
                putBundle("expression", node(request.expression)); putString("variable", request.variable); putString("direction", request.direction.name)
                when (val point = request.point) {
                    is LimitPoint.Finite -> { putString("point", "FINITE"); putString("num", point.value.numerator.toString()); putString("den", point.value.denominator.toString()) }
                    LimitPoint.PositiveInfinity -> putString("point", "POS_INF")
                    LimitPoint.NegativeInfinity -> putString("point", "NEG_INF")
                }
            }
            is CasRequest.Matrix -> {
                putString("matrixKind", request.kind.name); putMatrix("left", request.left); request.right?.let { putMatrix("right", it) }
            }
            is CasRequest.Complex -> {
                putString("complexKind", request.kind.name); putRational("lr", request.left.real); putRational("li", request.left.imaginary)
                putRational("rr", request.right.real); putRational("ri", request.right.imaginary)
            }
            is CasRequest.Polynomial -> { putBundle("expression", node(request.expression)); putString("polynomialKind", request.kind.name) }
        }
    }

    fun decode(bundle: Bundle): CasRequest {
        require(bundle.getInt("v") == VERSION) { "Unsupported CAS request wire version" }
        val op = CasOperation.valueOf(requireNotNull(bundle.getString("op")))
        fun expression() = node(requireNotNull(bundle.getBundle("expression")))
        fun variable() = requireNotNull(bundle.getString("variable"))
        return when (op) {
            CasOperation.SIMPLIFY -> CasRequest.Simplify(expression())
            CasOperation.DIFFERENTIATE -> CasRequest.Differentiate(expression(), variable(), bundle.getInt("order"))
            CasOperation.INTEGRATE -> CasRequest.Integrate(expression(), variable())
            CasOperation.SOLVE -> {
                val equations = requireNotNull(bundle.getParcelableArrayList<Bundle>("equations")).map {
                    ParsedEquation(requireNotNull(it.getString("source")), node(requireNotNull(it.getBundle("left"))), node(requireNotNull(it.getBundle("right"))))
                }
                CasRequest.Solve(equations, requireNotNull(bundle.getStringArrayList("variables")))
            }
            CasOperation.LIMIT -> {
                val point = when (bundle.getString("point")) {
                    "FINITE" -> LimitPoint.Finite(Rational.of(requireNotNull(bundle.getString("num")).toBigInteger(), requireNotNull(bundle.getString("den")).toBigInteger()))
                    "POS_INF" -> LimitPoint.PositiveInfinity
                    "NEG_INF" -> LimitPoint.NegativeInfinity
                    else -> throw IllegalArgumentException("Invalid limit point")
                }
                CasRequest.Limit(expression(), variable(), point, CasLimitDirection.valueOf(requireNotNull(bundle.getString("direction"))))
            }
            CasOperation.MATRIX -> CasRequest.Matrix(matrix(bundle, "left"), MatrixOperationKind.valueOf(requireNotNull(bundle.getString("matrixKind"))), if (bundle.containsKey("right.rows")) matrix(bundle, "right") else null)
            CasOperation.COMPLEX -> CasRequest.Complex(
                ExactComplex(rational(bundle, "lr"), rational(bundle, "li")), ComplexOperationKind.valueOf(requireNotNull(bundle.getString("complexKind"))),
                ExactComplex(rational(bundle, "rr"), rational(bundle, "ri")))
            CasOperation.POLYNOMIAL -> CasRequest.Polynomial(expression(), PolynomialOperationKind.valueOf(requireNotNull(bundle.getString("polynomialKind"))))
        }
    }

    fun encode(result: CasResult): Bundle = Bundle().apply {
        when (result) {
            is CasResult.Success -> { putString("type", "SUCCESS"); putString("expression", result.expression); putString("operation", result.operation.name); putLong("elapsed", result.elapsedMillis); putBoolean("exact", result.exact) }
            is CasResult.Unsupported -> { putString("type", "UNSUPPORTED"); putString("message", result.message) }
            is CasResult.Timeout -> { putString("type", "TIMEOUT"); putLong("elapsed", result.elapsedMillis) }
            is CasResult.Cancelled -> putString("type", "CANCELLED")
            is CasResult.Busy -> putString("type", "BUSY")
            is CasResult.ComplexityLimit -> { putString("type", "COMPLEXITY"); putString("message", result.message) }
            is CasResult.Failure -> { putString("type", "FAILURE"); putString("message", result.message) }
        }
    }

    fun decodeResult(bundle: Bundle): CasResult = when (bundle.getString("type")) {
        "SUCCESS" -> CasResult.Success(requireNotNull(bundle.getString("expression")), CasOperation.valueOf(requireNotNull(bundle.getString("operation"))), bundle.getLong("elapsed"), bundle.getBoolean("exact"))
        "UNSUPPORTED" -> CasResult.Unsupported(bundle.getString("message") ?: "Unsupported operation")
        "TIMEOUT" -> CasResult.Timeout(bundle.getLong("elapsed"))
        "CANCELLED" -> CasResult.Cancelled
        "BUSY" -> CasResult.Busy
        "COMPLEXITY" -> CasResult.ComplexityLimit(bundle.getString("message") ?: "Request too complex")
        else -> CasResult.Failure(bundle.getString("message") ?: "CAS operation failed")
    }

    private fun Bundle.putMatrix(key: String, matrix: CasMatrix) {
        putInt("$key.rows", matrix.rowCount); putInt("$key.cols", matrix.columnCount)
        val values = ArrayList<String>(matrix.rowCount * matrix.columnCount * 2)
        matrix.rows.flatten().forEach { values += it.numerator.toString(); values += it.denominator.toString() }
        putStringArrayList("$key.values", values)
    }
    private fun matrix(bundle: Bundle, key: String): CasMatrix {
        val rowCount = bundle.getInt("$key.rows"); val colCount = bundle.getInt("$key.cols")
        require(rowCount in 1..CasMatrix.MAX_DIMENSION && colCount in 1..CasMatrix.MAX_DIMENSION)
        val values = requireNotNull(bundle.getStringArrayList("$key.values"))
        require(values.size == rowCount * colCount * 2)
        var index = 0
        return CasMatrix(List(rowCount) { List(colCount) { Rational.of(values[index++].toBigInteger(), values[index++].toBigInteger()) } })
    }
    private fun Bundle.putRational(key: String, value: Rational) { putString("$key.n", value.numerator.toString()); putString("$key.d", value.denominator.toString()) }
    private fun rational(bundle: Bundle, key: String) = Rational.of(requireNotNull(bundle.getString("$key.n")).toBigInteger(), requireNotNull(bundle.getString("$key.d")).toBigInteger())

    private fun node(n: ExpressionNode): Bundle = Bundle().apply {
        when (n) {
            is NumberLiteral -> { putString("tag", "N"); putString("n", n.value.numerator.toString()); putString("d", n.value.denominator.toString()); putString("lexeme", n.lexeme) }
            is Constant -> { putString("tag", "C"); putString("name", n.name) }
            is GroupExpression -> { putString("tag", "G"); putBundle("child", node(n.expression)) }
            is UnaryExpression -> { putString("tag", "U"); putString("kind", n.operator.name); putBundle("child", node(n.operand)) }
            is BinaryExpression -> { putString("tag", "B"); putString("kind", n.operator.name); putBundle("left", node(n.left)); putBundle("right", node(n.right)) }
            is FunctionCall -> { putString("tag", "F"); putString("name", n.name); putParcelableArrayList("args", ArrayList(n.arguments.map(::node))) }
            is PostfixExpression -> { putString("tag", "P"); putString("kind", n.operator.name); putBundle("child", node(n.operand)) }
        }
    }
    private fun node(bundle: Bundle): ExpressionNode {
        val range = SourceRange(0, 0)
        return when (bundle.getString("tag")) {
            "N" -> NumberLiteral(Rational.of(requireNotNull(bundle.getString("n")).toBigInteger(), requireNotNull(bundle.getString("d")).toBigInteger()), bundle.getString("lexeme") ?: "0", range)
            "C" -> Constant(requireNotNull(bundle.getString("name")), range)
            "G" -> GroupExpression(node(requireNotNull(bundle.getBundle("child"))), range)
            "U" -> UnaryExpression(UnaryOperator.valueOf(requireNotNull(bundle.getString("kind"))), node(requireNotNull(bundle.getBundle("child"))), range)
            "B" -> BinaryExpression(BinaryOperator.valueOf(requireNotNull(bundle.getString("kind"))), node(requireNotNull(bundle.getBundle("left"))), node(requireNotNull(bundle.getBundle("right"))), range)
            "F" -> FunctionCall(requireNotNull(bundle.getString("name")), requireNotNull(bundle.getParcelableArrayList<Bundle>("args")).map(::node), range)
            "P" -> PostfixExpression(PostfixOperator.valueOf(requireNotNull(bundle.getString("kind"))), node(requireNotNull(bundle.getBundle("child"))), range)
            else -> throw IllegalArgumentException("Invalid expression AST node")
        }
    }
}
