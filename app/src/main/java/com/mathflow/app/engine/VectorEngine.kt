package com.mathflow.app.engine

import java.math.BigInteger
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.sqrt

/** Exact and numeric 2D/3D vector algebra engine supporting vec(), norm(), dot(), cross(), and angle(). */
object VectorEngine {
    private val VECTOR_FUNCTIONS = setOf("vec", "norm", "dot", "cross", "angle")

    fun usesVectorSemantics(node: ExpressionNode): Boolean = when (node) {
        is GroupExpression -> usesVectorSemantics(node.expression)
        is UnaryExpression -> usesVectorSemantics(node.operand)
        is PostfixExpression -> usesVectorSemantics(node.operand)
        is BinaryExpression -> usesVectorSemantics(node.left) || usesVectorSemantics(node.right)
        is FunctionCall -> node.name in VECTOR_FUNCTIONS || node.arguments.any(::usesVectorSemantics)
        else -> false
    }

    fun evaluate(
        node: ExpressionNode,
        angleMode: AngleMode,
        precision: Int,
        ansValue: NumericValue?
    ): MathResult = when (val v = evalValue(node, angleMode, ansValue)) {
        is VecValue.ExactVec -> toVectorResult(v.coords, precision)
        is VecValue.ApproxVec -> toApproxVectorResult(v.coords, precision)
        is VecValue.ExactScalar -> MathResult.ExactScalar(v.value.toString())
        is VecValue.SymbolicScalar -> MathResult.ExactScalar(v.display)
        is VecValue.ApproxScalar -> MathResult.ApproximateScalar(
            v.value,
            NumericExpressionEngine.formatApproximation(v.value, precision),
            precision
        )
    }

    private sealed interface VecValue {
        data class ExactVec(val coords: List<Rational>) : VecValue
        data class ApproxVec(val coords: List<Double>) : VecValue
        data class ExactScalar(val value: Rational) : VecValue
        data class SymbolicScalar(val display: String, val approx: Double? = null) : VecValue
        data class ApproxScalar(val value: Double) : VecValue
    }

    private fun evalValue(node: ExpressionNode, angleMode: AngleMode, ansValue: NumericValue?): VecValue = when (node) {
        is GroupExpression -> evalValue(node.expression, angleMode, ansValue)
        is NumberLiteral -> VecValue.ExactScalar(node.value)
        is FunctionCall -> when (node.name) {
            "vec" -> evalVecConstructor(node.arguments, node.sourceRange, angleMode, ansValue)
            "__list__" -> evalListAsVector(node, angleMode, ansValue)
            "norm" -> evalNorm(node, angleMode, ansValue)
            "dot" -> evalDot(node, angleMode, ansValue)
            "cross" -> evalCross(node, angleMode, ansValue)
            "angle" -> evalAngle(node, angleMode, ansValue)
            else -> evalScalarNode(node, angleMode, ansValue)
        }
        is UnaryExpression -> {
            val op = evalValue(node.operand, angleMode, ansValue)
            when (node.operator) {
                UnaryOperator.PLUS -> op
                UnaryOperator.MINUS -> when (op) {
                    is VecValue.ExactVec -> VecValue.ExactVec(op.coords.map { -it })
                    is VecValue.ApproxVec -> VecValue.ApproxVec(op.coords.map { -it })
                    is VecValue.ExactScalar -> VecValue.ExactScalar(-op.value)
                    is VecValue.ApproxScalar -> VecValue.ApproxScalar(-op.value)
                    is VecValue.SymbolicScalar -> evalScalarNode(node, angleMode, ansValue)
                }
                UnaryOperator.SQUARE_ROOT -> evalScalarNode(node, angleMode, ansValue)
            }
        }
        is BinaryExpression -> evalBinary(node, angleMode, ansValue)
        else -> evalScalarNode(node, angleMode, ansValue)
    }

    private fun evalVecConstructor(
        args: List<ExpressionNode>,
        range: SourceRange,
        angleMode: AngleMode,
        ansValue: NumericValue?
    ): VecValue {
        if (args.size !in 2..3) {
            throw DomainError(
                EngineStrings.t(
                    "Поддерживаются только 2D и 3D векторы",
                    "Only 2D and 3D vectors are supported"
                ),
                range
            )
        }
        var allExact = true
        val evaluated = args.map { arg ->
            val v = NumericExpressionEngine.evaluateTreeValue(arg, angleMode, ansValue)
            if (v !is NumericValue.Exact) allExact = false
            v
        }
        return if (allExact) {
            VecValue.ExactVec(evaluated.map { (it as NumericValue.Exact).value })
        } else {
            VecValue.ApproxVec(evaluated.map {
                when (it) {
                    is NumericValue.Exact -> it.value.toDoubleChecked()
                    is NumericValue.Approximate -> it.value
                }
            })
        }
    }

    private fun evalListAsVector(call: FunctionCall, angleMode: AngleMode, ansValue: NumericValue?): VecValue {
        val mat = MatrixExpressionEngine.parseExactMatrixNodeOrNull(call, angleMode, ansValue)
        if (mat != null) {
            val coords = when {
                mat.rows == 1 && mat.cols in 2..3 -> mat.cells[0]
                mat.cols == 1 && mat.rows in 2..3 -> mat.cells.map { it[0] }
                else -> throw DomainError(
                    EngineStrings.t(
                        "Матрица ${mat.rows}×${mat.cols} не является 2D/3D вектором",
                        "Matrix ${mat.rows}×${mat.cols} is not a 2D/3D vector"
                    ),
                    call.sourceRange
                )
            }
            return VecValue.ExactVec(coords)
        }
        return evalVecConstructor(call.arguments, call.sourceRange, angleMode, ansValue)
    }

    private fun expectVector(node: ExpressionNode, angleMode: AngleMode, ansValue: NumericValue?): VecValue {
        val v = evalValue(node, angleMode, ansValue)
        if (v !is VecValue.ExactVec && v !is VecValue.ApproxVec) {
            throw DomainError(
                EngineStrings.t("Ожидался вектор 2D или 3D", "Expected a 2D or 3D vector"),
                node.sourceRange
            )
        }
        return v
    }

    private fun evalNorm(call: FunctionCall, angleMode: AngleMode, ansValue: NumericValue?): VecValue {
        if (call.arguments.size != 1) throw SyntaxError(
            EngineStrings.t("norm принимает 1 аргумент", "norm takes 1 argument"),
            call.sourceRange
        )
        return when (val v = expectVector(call.arguments.single(), angleMode, ansValue)) {
            is VecValue.ExactVec -> {
                val sumSq = v.coords.fold(Rational.ZERO) { acc, c -> acc + c * c }
                val radical = RadicalMath.simplifySquareRootOfRational(sumSq, allowImaginary = false)
                if (radical.radicand.toIntOrNullSafe() == 0 || radical.radicand.toIntOrNullSafe() == 1) {
                    VecValue.ExactScalar(radical.coefficient)
                } else {
                    VecValue.SymbolicScalar(radical.format(), radical.toDoubleApprox())
                }
            }
            is VecValue.ApproxVec -> {
                val sumSq = v.coords.sumOf { it * it }
                VecValue.ApproxScalar(sqrt(sumSq))
            }
            else -> error("Unreachable")
        }
    }

    private fun evalDot(call: FunctionCall, angleMode: AngleMode, ansValue: NumericValue?): VecValue {
        if (call.arguments.size != 2) throw SyntaxError(
            EngineStrings.t("dot принимает 2 вектора", "dot takes 2 vectors"),
            call.sourceRange
        )
        val u = expectVector(call.arguments[0], angleMode, ansValue)
        val v = expectVector(call.arguments[1], angleMode, ansValue)
        return if (u is VecValue.ExactVec && v is VecValue.ExactVec) {
            if (u.coords.size != v.coords.size) {
                throw DomainError(
                    EngineStrings.t(
                        "Размерности векторов должны совпадать (${u.coords.size}D и ${v.coords.size}D)",
                        "Vector dimensions must match (${u.coords.size}D and ${v.coords.size}D)"
                    ),
                    call.sourceRange
                )
            }
            val dot = u.coords.indices.fold(Rational.ZERO) { acc, i -> acc + u.coords[i] * v.coords[i] }
            VecValue.ExactScalar(dot)
        } else {
            val uc = u.asDoubles()
            val vc = v.asDoubles()
            if (uc.size != vc.size) {
                throw DomainError(
                    EngineStrings.t(
                        "Размерности векторов должны совпадать (${uc.size}D и ${vc.size}D)",
                        "Vector dimensions must match (${uc.size}D and ${vc.size}D)"
                    ),
                    call.sourceRange
                )
            }
            VecValue.ApproxScalar(uc.indices.sumOf { uc[it] * vc[it] })
        }
    }

    private fun evalCross(call: FunctionCall, angleMode: AngleMode, ansValue: NumericValue?): VecValue {
        if (call.arguments.size != 2) throw SyntaxError(
            EngineStrings.t("cross принимает 2 вектора", "cross takes 2 vectors"),
            call.sourceRange
        )
        val u = expectVector(call.arguments[0], angleMode, ansValue)
        val v = expectVector(call.arguments[1], angleMode, ansValue)
        return if (u is VecValue.ExactVec && v is VecValue.ExactVec) {
            if (u.coords.size != 3 || v.coords.size != 3) {
                throw DomainError(
                    EngineStrings.t(
                        "Векторное произведение определено только для 3D-векторов",
                        "Cross product is only defined for 3D vectors"
                    ),
                    call.sourceRange
                )
            }
            val (u1, u2, u3) = u.coords
            val (v1, v2, v3) = v.coords
            VecValue.ExactVec(listOf(u2 * v3 - u3 * v2, u3 * v1 - u1 * v3, u1 * v2 - u2 * v1))
        } else {
            val uc = u.asDoubles()
            val vc = v.asDoubles()
            if (uc.size != 3 || vc.size != 3) {
                throw DomainError(
                    EngineStrings.t(
                        "Векторное произведение определено только для 3D-векторов",
                        "Cross product is only defined for 3D vectors"
                    ),
                    call.sourceRange
                )
            }
            VecValue.ApproxVec(
                listOf(
                    uc[1] * vc[2] - uc[2] * vc[1],
                    uc[2] * vc[0] - uc[0] * vc[2],
                    uc[0] * vc[1] - uc[1] * vc[0]
                )
            )
        }
    }

    private fun evalAngle(call: FunctionCall, angleMode: AngleMode, ansValue: NumericValue?): VecValue {
        if (call.arguments.size != 2) throw SyntaxError(
            EngineStrings.t("angle принимает 2 вектора", "angle takes 2 vectors"),
            call.sourceRange
        )
        val u = expectVector(call.arguments[0], angleMode, ansValue)
        val v = expectVector(call.arguments[1], angleMode, ansValue)

        if (u is VecValue.ExactVec && v is VecValue.ExactVec) {
            if (u.coords.size != v.coords.size) {
                throw DomainError(
                    EngineStrings.t(
                        "Размерности векторов должны совпадать (${u.coords.size}D и ${v.coords.size}D)",
                        "Vector dimensions must match (${u.coords.size}D and ${v.coords.size}D)"
                    ),
                    call.sourceRange
                )
            }
            val nu2 = u.coords.fold(Rational.ZERO) { acc, c -> acc + c * c }
            val nv2 = v.coords.fold(Rational.ZERO) { acc, c -> acc + c * c }
            if (nu2 == Rational.ZERO || nv2 == Rational.ZERO) {
                throw DomainError(
                    EngineStrings.t(
                        "Угол не определён для нулевого вектора",
                        "Angle is undefined for the zero vector"
                    ),
                    call.sourceRange
                )
            }
            val dot = u.coords.indices.fold(Rational.ZERO) { acc, i -> acc + u.coords[i] * v.coords[i] }
            if (dot == Rational.ZERO) {
                return if (angleMode == AngleMode.DEG) VecValue.SymbolicScalar("90°", 90.0)
                else VecValue.SymbolicScalar("π/2", PI / 2.0)
            }
            val cos2 = (dot * dot) / (nu2 * nv2)
            val sign = dot.numerator.signum()
            val exactKnown = when (cos2) {
                Rational.ONE -> if (sign > 0) ("0" + (if (angleMode == AngleMode.DEG) "°" else "") to 0.0)
                else (if (angleMode == AngleMode.DEG) "180°" to 180.0 else "π" to PI)
                Rational.of(BigInteger.valueOf(3), BigInteger.valueOf(4)) -> if (sign > 0) (if (angleMode == AngleMode.DEG) "30°" to 30.0 else "π/6" to PI / 6.0)
                else (if (angleMode == AngleMode.DEG) "150°" to 150.0 else "5π/6" to 5.0 * PI / 6.0)
                Rational.of(BigInteger.valueOf(1), BigInteger.valueOf(2)) -> if (sign > 0) (if (angleMode == AngleMode.DEG) "45°" to 45.0 else "π/4" to PI / 4.0)
                else (if (angleMode == AngleMode.DEG) "135°" to 135.0 else "3π/4" to 3.0 * PI / 4.0)
                Rational.of(BigInteger.valueOf(1), BigInteger.valueOf(4)) -> if (sign > 0) (if (angleMode == AngleMode.DEG) "60°" to 60.0 else "π/3" to PI / 3.0)
                else (if (angleMode == AngleMode.DEG) "120°" to 120.0 else "2π/3" to 2.0 * PI / 3.0)
                else -> null
            }
            if (exactKnown != null) {
                return VecValue.SymbolicScalar(exactKnown.first, exactKnown.second)
            }
        }

        val uc = u.asDoubles()
        val vc = v.asDoubles()
        if (uc.size != vc.size) {
            throw DomainError(
                EngineStrings.t(
                    "Размерности векторов должны совпадать (${uc.size}D и ${vc.size}D)",
                    "Vector dimensions must match (${uc.size}D and ${vc.size}D)"
                ),
                call.sourceRange
            )
        }
        val normU = sqrt(uc.sumOf { it * it })
        val normV = sqrt(vc.sumOf { it * it })
        if (normU < 1e-14 || normV < 1e-14) {
            throw DomainError(
                EngineStrings.t(
                    "Угол не определён для нулевого вектора",
                    "Angle is undefined for the zero vector"
                ),
                call.sourceRange
            )
        }
        val dotVal = uc.indices.sumOf { uc[it] * vc[it] }
        val cosVal = (dotVal / (normU * normV)).coerceIn(-1.0, 1.0)
        val rad = acos(cosVal)
        return VecValue.ApproxScalar(if (angleMode == AngleMode.DEG) rad * 180.0 / PI else rad)
    }

    private fun evalBinary(node: BinaryExpression, angleMode: AngleMode, ansValue: NumericValue?): VecValue {
        val left = evalValue(node.left, angleMode, ansValue)
        val right = evalValue(node.right, angleMode, ansValue)
        return when (node.operator) {
            BinaryOperator.ADD -> when {
                left is VecValue.ExactVec && right is VecValue.ExactVec -> {
                    checkSameDim(left.coords.size, right.coords.size, node.sourceRange)
                    VecValue.ExactVec(left.coords.indices.map { left.coords[it] + right.coords[it] })
                }
                left.isVector() && right.isVector() -> {
                    val l = left.asDoubles(); val r = right.asDoubles()
                    checkSameDim(l.size, r.size, node.sourceRange)
                    VecValue.ApproxVec(l.indices.map { l[it] + r[it] })
                }
                left.isScalar() && right.isScalar() -> combineScalars(BinaryOperator.ADD, left, right, node.sourceRange)
                else -> throw DomainError(
                    EngineStrings.t("Нельзя сложить вектор и число", "Cannot add a vector and a scalar"),
                    node.sourceRange
                )
            }
            BinaryOperator.SUBTRACT -> when {
                left is VecValue.ExactVec && right is VecValue.ExactVec -> {
                    checkSameDim(left.coords.size, right.coords.size, node.sourceRange)
                    VecValue.ExactVec(left.coords.indices.map { left.coords[it] - right.coords[it] })
                }
                left.isVector() && right.isVector() -> {
                    val l = left.asDoubles(); val r = right.asDoubles()
                    checkSameDim(l.size, r.size, node.sourceRange)
                    VecValue.ApproxVec(l.indices.map { l[it] - r[it] })
                }
                left.isScalar() && right.isScalar() -> combineScalars(BinaryOperator.SUBTRACT, left, right, node.sourceRange)
                else -> throw DomainError(
                    EngineStrings.t("Нельзя вычесть вектор и число", "Cannot subtract a vector and a scalar"),
                    node.sourceRange
                )
            }
            BinaryOperator.MULTIPLY -> when {
                left is VecValue.ExactVec && right is VecValue.ExactScalar -> VecValue.ExactVec(left.coords.map { it * right.value })
                left is VecValue.ExactScalar && right is VecValue.ExactVec -> VecValue.ExactVec(right.coords.map { it * left.value })
                left.isVector() && right.isScalar() -> VecValue.ApproxVec(left.asDoubles().map { it * right.asDouble() })
                left.isScalar() && right.isVector() -> VecValue.ApproxVec(right.asDoubles().map { it * left.asDouble() })
                left.isScalar() && right.isScalar() -> combineScalars(BinaryOperator.MULTIPLY, left, right, node.sourceRange)
                else -> throw DomainError(
                    EngineStrings.t(
                        "Для умножения векторов используйте dot(u; v) или cross(u; v)",
                        "To multiply vectors, use dot(u; v) or cross(u; v)"
                    ),
                    node.sourceRange
                )
            }
            BinaryOperator.DIVIDE -> when {
                left is VecValue.ExactVec && right is VecValue.ExactScalar -> {
                    if (right.value == Rational.ZERO) throw DivisionByZero(node.sourceRange)
                    VecValue.ExactVec(left.coords.map { it / right.value })
                }
                left.isVector() && right.isScalar() -> {
                    val d = right.asDouble()
                    if (abs(d) < 1e-15) throw DivisionByZero(node.sourceRange)
                    VecValue.ApproxVec(left.asDoubles().map { it / d })
                }
                left.isScalar() && right.isScalar() -> combineScalars(BinaryOperator.DIVIDE, left, right, node.sourceRange)
                else -> throw DomainError(
                    EngineStrings.t("Деление на вектор не определено", "Division by a vector is undefined"),
                    node.sourceRange
                )
            }
            BinaryOperator.POWER -> {
                if (left.isScalar() && right.isScalar()) combineScalars(BinaryOperator.POWER, left, right, node.sourceRange)
                else throw DomainError(
                    EngineStrings.t(
                        "Возведение вектора в степень не поддерживается",
                        "Raising a vector to a power is not supported"
                    ),
                    node.sourceRange
                )
            }
        }
    }

    private fun evalScalarNode(node: ExpressionNode, angleMode: AngleMode, ansValue: NumericValue?): VecValue =
        when (val v = NumericExpressionEngine.evaluateTreeValue(node, angleMode, ansValue)) {
            is NumericValue.Exact -> VecValue.ExactScalar(v.value)
            is NumericValue.Approximate -> VecValue.ApproxScalar(v.value)
        }

    private fun checkSameDim(a: Int, b: Int, range: SourceRange) {
        if (a != b) throw DomainError(
            EngineStrings.t(
                "Размерности векторов должны совпадать (${a}D и ${b}D)",
                "Vector dimensions must match (${a}D and ${b}D)"
            ),
            range
        )
    }

    private fun VecValue.isVector() = this is VecValue.ExactVec || this is VecValue.ApproxVec
    private fun VecValue.isScalar() = this is VecValue.ExactScalar || this is VecValue.ApproxScalar || this is VecValue.SymbolicScalar
    private fun VecValue.asDoubles(): List<Double> = when (this) {
        is VecValue.ExactVec -> coords.map { it.toDoubleChecked() }
        is VecValue.ApproxVec -> coords
        else -> error("Not a vector")
    }
    private fun VecValue.asDouble(): Double = when (this) {
        is VecValue.ExactScalar -> value.toDoubleChecked()
        is VecValue.ApproxScalar -> value
        is VecValue.SymbolicScalar -> approx ?: throw NumericOverflow(
            EngineStrings.t("Нечисловой скаляр", "Non-numeric scalar")
        )
        else -> error("Not a scalar")
    }

    private fun combineScalars(op: BinaryOperator, left: VecValue, right: VecValue, range: SourceRange): VecValue {
        if (left is VecValue.ExactScalar && right is VecValue.ExactScalar) {
            return when (op) {
                BinaryOperator.ADD -> VecValue.ExactScalar(left.value + right.value)
                BinaryOperator.SUBTRACT -> VecValue.ExactScalar(left.value - right.value)
                BinaryOperator.MULTIPLY -> VecValue.ExactScalar(left.value * right.value)
                BinaryOperator.DIVIDE -> if (right.value == Rational.ZERO) throw DivisionByZero(range) else VecValue.ExactScalar(left.value / right.value)
                BinaryOperator.POWER -> {
                    val exact = RadicalMath.exactRationalPower(left.value, right.value)
                    if (exact != null) VecValue.ExactScalar(exact)
                    else VecValue.ApproxScalar(Math.pow(left.value.toDoubleChecked(), right.value.toDoubleChecked()))
                }
            }
        }
        val l = left.asDouble()
        val r = right.asDouble()
        return when (op) {
            BinaryOperator.ADD -> VecValue.ApproxScalar(l + r)
            BinaryOperator.SUBTRACT -> VecValue.ApproxScalar(l - r)
            BinaryOperator.MULTIPLY -> VecValue.ApproxScalar(l * r)
            BinaryOperator.DIVIDE -> if (abs(r) < 1e-15) throw DivisionByZero(range) else VecValue.ApproxScalar(l / r)
            BinaryOperator.POWER -> VecValue.ApproxScalar(Math.pow(l, r))
        }
    }

    private fun toVectorResult(coords: List<Rational>, precision: Int): MathResult.Vector {
        val exact = coords.map { it.toString() }
        val decimal = coords.map { r ->
            if (r.isInteger()) r.numerator.toString()
            else NumericExpressionEngine.formatApproximation(r.toDoubleChecked(), precision)
        }
        val sumSq = coords.fold(Rational.ZERO) { acc, c -> acc + c * c }
        val rad = RadicalMath.simplifySquareRootOfRational(sumSq, allowImaginary = false)
        val normStr = rad.format()
        val normDec = NumericExpressionEngine.formatApproximation(rad.toDoubleApprox(), precision)
        return MathResult.Vector(exact, decimal, normStr, normDec)
    }

    private fun toApproxVectorResult(coords: List<Double>, precision: Int): MathResult.Vector {
        val formatted = coords.map { NumericExpressionEngine.formatApproximation(it, precision) }
        val normVal = sqrt(coords.sumOf { it * it })
        val normDec = NumericExpressionEngine.formatApproximation(normVal, precision)
        return MathResult.Vector(formatted, formatted, normDec, normDec)
    }

    private fun java.math.BigInteger.toIntOrNullSafe(): Int? =
        if (bitLength() < 31) toInt() else null
}
