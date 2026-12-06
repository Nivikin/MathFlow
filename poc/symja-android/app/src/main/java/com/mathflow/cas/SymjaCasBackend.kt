package com.mathflow.cas

import com.mathflow.core.*
import org.matheclipse.core.eval.ExprEvaluator
import org.matheclipse.core.expression.F
import org.matheclipse.core.expression.S
import org.matheclipse.core.interfaces.IASTAppendable
import org.matheclipse.core.interfaces.IExpr
import java.math.BigInteger
import java.util.concurrent.TimeUnit

interface CasBackend { fun execute(request: CasRequest): CasResult; fun status(): CasBackendStatus }

/** A single-thread confined Symja adapter. No user-authored string is sent to ExprEvaluator. */
class SymjaCasBackend : CasBackend {
    private var evaluator: ExprEvaluator? = null
    private var initialized = false
    private var failure: String? = null

    override fun status() = CasBackendStatus(initialized, CasCapability.entries.toSet(), "Symja 3.2.0", failure)

    override fun execute(request: CasRequest): CasResult {
        val started = System.nanoTime()
        return try {
            val expression = when (request) {
                is CasRequest.Simplify -> lower(request.expression)
                is CasRequest.Differentiate -> {
                    val variable = symbol(request.variable)
                    require(request.order in 1..5) { "Derivative order must be 1..5" }
                    var result = lower(request.expression)
                    repeat(request.order) { result = call(S.D, result, variable) }
                    result
                }
                is CasRequest.Integrate -> call(S.Integrate, lower(request.expression), symbol(request.variable))
                is CasRequest.Solve -> solve(request)
                is CasRequest.Limit -> limit(request)
                is CasRequest.Matrix -> matrix(request)
                is CasRequest.Complex -> complex(request)
                is CasRequest.Polynomial -> polynomial(request)
            }
            val active = evaluator ?: ExprEvaluator(false, 100).also { evaluator = it; initialized = true }
            val result = active.eval(expression)
            CasResult.Success(result.toString(), request.operation, (System.nanoTime() - started) / 1_000_000, isExact(result))
        } catch (error: UnsupportedOperation) {
            CasResult.Unsupported(error.message ?: "Unsupported operation")
        } catch (error: ExpressionTooComplex) {
            CasResult.ComplexityLimit(error.message ?: "Expression exceeds complexity limits")
        } catch (error: MathEngineError) {
            CasResult.Failure(error.message ?: "Invalid MathFlow expression", error.sourceRange)
        } catch (error: IllegalArgumentException) {
            CasResult.Failure(error.message ?: "Invalid typed CAS request")
        } catch (error: RuntimeException) {
            failure = error.javaClass.simpleName
            CasResult.Failure("CAS operation failed")
        }
    }

    private fun solve(request: CasRequest.Solve): IExpr {
        require(request.equations.isNotEmpty()) { "At least one equation is required" }
        val equations = request.equations.map { call(S.Equal, lower(it.left), lower(it.right)) }
        val variables = request.variables.map(::symbol)
        if (variables.distinct().size != variables.size) throw UnsupportedOperation("Solve variable list contains duplicates")
        val equationsArg = call(S.List, *equations.toTypedArray())
        val variablesArg = call(S.List, *variables.toTypedArray())
        return call(S.Solve, equationsArg, variablesArg)
    }

    private fun limit(request: CasRequest.Limit): IExpr {
        val expression = lower(request.expression)
        val variable = symbol(request.variable)
        val point = when (val p = request.point) {
            is LimitPoint.Finite -> rational(p.value)
            LimitPoint.PositiveInfinity -> S.Infinity
            LimitPoint.NegativeInfinity -> F.Times(F.CN1, S.Infinity)
        }
        val substitution = call(S.Rule, variable, point)
        val args = when (request.direction) {
            CasLimitDirection.BOTH -> arrayOf(expression, substitution)
            // Symja 3.2 uses Direction -> 1 for the left-hand limit and -1 for right.
            CasLimitDirection.LEFT -> arrayOf(expression, substitution, call(S.Rule, S.Direction, F.C1))
            CasLimitDirection.RIGHT -> arrayOf(expression, substitution, call(S.Rule, S.Direction, F.CN1))
        }
        return call(S.Limit, *args)
    }

    private fun matrix(request: CasRequest.Matrix): IExpr {
        val left = matrixExpr(request.left)
        return when (request.kind) {
            MatrixOperationKind.DETERMINANT -> {
                require(request.left.rowCount == request.left.columnCount) { "Determinant requires a square matrix" }
                call(S.Det, left)
            }
            MatrixOperationKind.INVERSE -> {
                require(request.left.rowCount == request.left.columnCount) { "Inverse requires a square matrix" }
                call(S.Inverse, left)
            }
            MatrixOperationKind.TRANSPOSE -> call(S.Transpose, left)
            MatrixOperationKind.MULTIPLY -> {
                val right = request.right ?: throw UnsupportedOperation("Matrix multiplication requires a right operand")
                require(request.left.columnCount == right.rowCount) { "Matrix dimensions do not allow multiplication" }
                call(S.Dot, left, matrixExpr(right))
            }
        }
    }

    private fun complex(request: CasRequest.Complex): IExpr {
        val left = complexExpr(request.left)
        val right = complexExpr(request.right)
        return when (request.kind) {
            ComplexOperationKind.ADD -> F.Plus(left, right)
            ComplexOperationKind.SUBTRACT -> F.Plus(left, F.Times(F.CN1, right))
            ComplexOperationKind.MULTIPLY -> F.Times(left, right)
            ComplexOperationKind.DIVIDE -> F.Times(left, F.Power(right, F.CN1))
        }
    }

    private fun polynomial(request: CasRequest.Polynomial): IExpr {
        // Polynomial.fromAst is the MathFlow domain gate; reject functions and non-polynomial forms.
        Polynomial.fromAst(request.expression)
        val expression = lower(request.expression)
        return when (request.kind) {
            PolynomialOperationKind.FACTOR -> call(S.Factor, expression)
            PolynomialOperationKind.EXPAND -> call(S.Expand, expression)
        }
    }

    private fun matrixExpr(matrix: CasMatrix): IExpr = call(
        S.List,
        *matrix.rows.map { row -> call(S.List, *row.map(::rational).toTypedArray()) }.toTypedArray()
    )

    private fun complexExpr(value: ExactComplex): IExpr {
        val real = rational(value.real)
        val imaginary = rational(value.imaginary)
        return when {
            value.imaginary == Rational.ZERO -> real
            value.real == Rational.ZERO -> F.Times(imaginary, S.I)
            else -> F.Plus(real, F.Times(imaginary, S.I))
        }
    }

    /** Build native Symja AST nodes directly from MathFlow's AST. */
    private fun lower(node: ExpressionNode, percentBase: IExpr? = null): IExpr = when (node) {
        is NumberLiteral -> rational(node.value)
        is Constant -> when (FunctionRegistry.canonicalConstantName(node.name)) {
            "pi" -> S.Pi
            "e" -> S.E
            "ans" -> throw UnsupportedOperation("Ans is unavailable in the CAS POC")
            null -> symbol(node.name)
            else -> throw UnsupportedOperation("Unknown constant")
        }
        is GroupExpression -> lower(node.expression, percentBase)
        is UnaryExpression -> when (node.operator) {
            UnaryOperator.PLUS -> lower(node.operand, percentBase)
            UnaryOperator.MINUS -> F.Times(F.CN1, lower(node.operand, percentBase))
            UnaryOperator.SQUARE_ROOT -> call(S.Sqrt, lower(node.operand, percentBase))
        }
        is BinaryExpression -> {
            val left = lower(node.left)
            val right = lower(node.right, if ((node.operator == BinaryOperator.ADD || node.operator == BinaryOperator.SUBTRACT) && hasDirectPercent(node.right)) left else null)
            when (node.operator) {
                BinaryOperator.ADD -> F.Plus(left, right)
                BinaryOperator.SUBTRACT -> F.Plus(left, F.Times(F.CN1, right))
                BinaryOperator.MULTIPLY -> F.Times(left, right)
                BinaryOperator.DIVIDE -> F.Times(left, F.Power(right, F.CN1))
                BinaryOperator.POWER -> F.Power(left, right)
            }
        }
        is PostfixExpression -> when (node.operator) {
            PostfixOperator.PERCENT -> F.Times(percentBase ?: F.C1, lower(node.operand), F.QQ(1L, 100L))
            PostfixOperator.FACTORIAL -> call(S.Factorial, lower(node.operand))
        }
        is FunctionCall -> {
            val head = functionHead(FunctionRegistry.canonicalFunctionName(node.name) ?: node.name)
            call(head, *node.arguments.map(::lower).toTypedArray())
        }
    }

    private fun functionHead(name: String): IExpr = when (name) {
        "sin" -> S.Sin; "cos" -> S.Cos; "tan" -> S.Tan; "sqrt" -> S.Sqrt
        "abs" -> S.Abs; "ln" -> S.Log; "log", "log10" -> S.Log10; "exp" -> S.Exp
        "asin" -> S.ArcSin; "acos" -> S.ArcCos; "atan" -> S.ArcTan
        "min" -> S.Min; "max" -> S.Max; "pow" -> S.Power
        else -> throw UnsupportedOperation("Function '$name' is not mapped to Symja")
    }

    private fun symbol(name: String): IExpr {
        if (!name.matches(Regex("[A-Za-z][A-Za-z0-9]*")) || FunctionRegistry.isFunction(name) || FunctionRegistry.isConstant(name))
            throw UnsupportedOperation("Invalid symbol name")
        return F.symbol(name)
    }

    private fun rational(value: Rational): IExpr = if (value.denominator == BigInteger.ONE) F.ZZ(value.numerator) else F.QQ(value.numerator, value.denominator)

    private fun call(head: IExpr, vararg args: IExpr): IASTAppendable = F.ast(head, args.size).also { ast -> args.forEach(ast::append) }

    private fun hasDirectPercent(node: ExpressionNode): Boolean = when (node) {
        is GroupExpression -> hasDirectPercent(node.expression)
        is UnaryExpression -> hasDirectPercent(node.operand)
        is PostfixExpression -> node.operator == PostfixOperator.PERCENT
        else -> false
    }

    private fun isExact(result: IExpr): Boolean = !result.isInexactNumber
}
