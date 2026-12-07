package com.mathflow.app.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.cbrt
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.cosh
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sinh
import kotlin.math.sqrt
import kotlin.math.tan
import kotlin.math.tanh

enum class GraphKeyPointKind { ROOT, Y_INTERCEPT, INTERSECTION, MIN, MAX }

data class GraphKeyPoint(
    val x: Double,
    val y: Double,
    val kind: GraphKeyPointKind,
    val label: String
)

data class GraphSegment(
    val x1: Double,
    val y1: Double,
    val x2: Double,
    val y2: Double
)

class ImplicitGridScratch(val gridSize: Int = 96) {
    val field = DoubleArray((gridSize + 1) * (gridSize + 1))
    val segments = DoubleArray(gridSize * gridSize * 8)
}

sealed interface CompiledGraphSpec {
    val source: String
    data class SingleFunction(override val source: String, val body: ExpressionNode) : CompiledGraphSpec
    data class EquationComparison(override val source: String, val left: ExpressionNode, val right: ExpressionNode) : CompiledGraphSpec
    data class ImplicitEquation(override val source: String, val left: ExpressionNode, val right: ExpressionNode) : CompiledGraphSpec
    data class DerivativeComparison(override val source: String, val original: ExpressionNode, val derivative: ExpressionNode) : CompiledGraphSpec
    data class RegressionPlot(
        override val source: String,
        val curve: ExpressionNode,
        val points: List<Pair<Double, Double>>,
        val equationLabel: String,
        val rSquaredText: String
    ) : CompiledGraphSpec
}

object GraphEngine {
    fun compile(source: String): CompiledGraphSpec? = runCatching {
        val trimmed = source.trim()
        if (trimmed.isEmpty()) return null
        if ('=' in trimmed) {
            val eq = EquationParser.parse(trimmed)
            val vars = collectVars(eq.left) + collectVars(eq.right)
            if ("y" in vars) {
                CompiledGraphSpec.ImplicitEquation(trimmed, eq.left, eq.right)
            } else {
                CompiledGraphSpec.EquationComparison(trimmed, eq.left, eq.right)
            }
        } else {
            val parsed = ExpressionParser(trimmed).parse()
            val unwrapped = if (parsed is GroupExpression) parsed.expression else parsed
            if (unwrapped is FunctionCall && unwrapped.name == "diff" && unwrapped.arguments.size >= 2) {
                val varNode = unwrapped.arguments[1] as? Constant
                val varName = varNode?.name?.lowercase() ?: "x"
                val deriv = CalculusEngine.diffAst(unwrapped.arguments[0], varName)
                CompiledGraphSpec.DerivativeComparison(trimmed, unwrapped.arguments[0], deriv)
            } else {
                CompiledGraphSpec.SingleFunction(trimmed, parsed)
            }
        }
    }.getOrNull()

    private fun collectVars(node: ExpressionNode): Set<String> = when (node) {
        is Constant -> if (FunctionRegistry.isConstant(node.name)) emptySet() else setOf(node.name.lowercase())
        is GroupExpression -> collectVars(node.expression)
        is UnaryExpression -> collectVars(node.operand)
        is PostfixExpression -> collectVars(node.operand)
        is BinaryExpression -> collectVars(node.left) + collectVars(node.right)
        is FunctionCall -> node.arguments.flatMapTo(linkedSetOf(), ::collectVars)
        else -> emptySet()
    }

    fun evalFast(node: ExpressionNode, x: Double, angleMode: AngleMode): Double =
        evalImplicitFast(node, x, Double.NaN, angleMode)

    fun evalImplicitFast(node: ExpressionNode, x: Double, y: Double, angleMode: AngleMode): Double = when (node) {
        is NumberLiteral -> node.value.toDoubleCheckedSafe()
        is Constant -> when (node.name.lowercase()) {
            "x" -> x
            "y" -> y
            "pi", "π" -> PI
            "e" -> kotlin.math.E
            else -> Double.NaN
        }
        is GroupExpression -> evalImplicitFast(node.expression, x, y, angleMode)
        is UnaryExpression -> {
            val v = evalImplicitFast(node.operand, x, y, angleMode)
            when (node.operator) {
                UnaryOperator.PLUS -> v
                UnaryOperator.MINUS -> -v
                UnaryOperator.SQUARE_ROOT -> if (v < 0.0) Double.NaN else sqrt(v)
            }
        }
        is BinaryExpression -> {
            val l = evalImplicitFast(node.left, x, y, angleMode)
            val r = evalImplicitFast(node.right, x, y, angleMode)
            when (node.operator) {
                BinaryOperator.ADD -> l + r
                BinaryOperator.SUBTRACT -> l - r
                BinaryOperator.MULTIPLY -> l * r
                BinaryOperator.DIVIDE -> if (abs(r) < 1e-12) Double.NaN else l / r
                BinaryOperator.POWER -> l.pow(r)
            }
        }
        is PostfixExpression -> {
            val v = evalImplicitFast(node.operand, x, y, angleMode)
            when (node.operator) {
                PostfixOperator.PERCENT -> v / 100.0
                PostfixOperator.FACTORIAL -> Double.NaN
            }
        }
        is FunctionCall -> {
            val args = DoubleArray(node.arguments.size) { evalImplicitFast(node.arguments[it], x, y, angleMode) }
            if (args.isEmpty()) Double.NaN else evalFuncFast(node.name, args, angleMode)
        }
    }

    internal fun evalFuncFast(name: String, args: DoubleArray, angleMode: AngleMode): Double {
        val a0 = args[0]
        fun toRad(v: Double) = if (angleMode == AngleMode.DEG) v * PI / 180.0 else v
        fun fromRad(v: Double) = if (angleMode == AngleMode.DEG) v * 180.0 / PI else v
        return when (name) {
            "sin" -> sin(toRad(a0))
            "cos" -> cos(toRad(a0))
            "tan" -> {
                val r = toRad(a0)
                if (abs(cos(r)) < 1e-6) Double.NaN else tan(r)
            }
            "cot" -> {
                val r = toRad(a0)
                val s = sin(r)
                if (abs(s) < 1e-6) Double.NaN else cos(r) / s
            }
            "sec" -> {
                val r = toRad(a0)
                val c = cos(r)
                if (abs(c) < 1e-6) Double.NaN else 1.0 / c
            }
            "csc" -> {
                val r = toRad(a0)
                val s = sin(r)
                if (abs(s) < 1e-6) Double.NaN else 1.0 / s
            }
            "asin" -> if (a0 in -1.0..1.0) fromRad(asin(a0)) else Double.NaN
            "acos" -> if (a0 in -1.0..1.0) fromRad(acos(a0)) else Double.NaN
            "atan" -> fromRad(atan(a0))
            "acot" -> fromRad(PI / 2.0 - atan(a0))
            "asec" -> if (abs(a0) >= 1.0) fromRad(acos(1.0 / a0)) else Double.NaN
            "acsc" -> if (abs(a0) >= 1.0) fromRad(asin(1.0 / a0)) else Double.NaN
            "sinh" -> sinh(a0)
            "cosh" -> cosh(a0)
            "tanh" -> tanh(a0)
            "coth" -> if (abs(a0) < 1e-6) Double.NaN else 1.0 / tanh(a0)
            "sech" -> if (abs(a0) > 709.0) 0.0 else 1.0 / cosh(a0)
            "csch" -> if (abs(a0) < 1e-6) Double.NaN else if (abs(a0) > 709.0) 0.0 else 1.0 / sinh(a0)
            "arsinh" -> when {
                a0 == 0.0 -> 0.0
                a0 < 0.0 -> -ln(-a0 + hypot(a0, 1.0))
                else -> ln(a0 + hypot(a0, 1.0))
            }
            "arcosh" -> if (a0 < 1.0) Double.NaN else ln(a0 + sqrt(a0 - 1.0) * sqrt(a0 + 1.0))
            "artanh" -> if (abs(a0) >= 1.0) Double.NaN else 0.5 * ln((1.0 + a0) / (1.0 - a0))
            "arcoth" -> if (abs(a0) <= 1.0) Double.NaN else 0.5 * ln((a0 + 1.0) / (a0 - 1.0))
            "arsech" -> if (a0 <= 0.0 || a0 > 1.0) Double.NaN else ln((1.0 + sqrt(1.0 - a0 * a0)) / a0)
            "arcsch" -> if (abs(a0) < 1e-12) Double.NaN else {
                val ax = abs(a0)
                val res = ln(1.0 / ax + hypot(1.0 / ax, 1.0))
                if (a0 < 0.0) -res else res
            }
            "sqrt" -> if (a0 < 0.0) Double.NaN else sqrt(a0)
            "cbrt" -> cbrt(a0)
            "root" -> if (args.size == 2) {
                val n = args[0].roundToLong().toInt()
                val v = args[1]
                when {
                    n <= 0 -> Double.NaN
                    v < 0.0 && n % 2 == 0 -> Double.NaN
                    v < 0.0 -> -(-v).pow(1.0 / n)
                    else -> v.pow(1.0 / n)
                }
            } else Double.NaN
            "abs" -> abs(a0)
            "ln" -> if (a0 <= 0.0) Double.NaN else ln(a0)
            "log" -> if (args.size == 2) {
                val base = args[0]
                val v = args[1]
                if (base <= 0.0 || base == 1.0 || v <= 0.0) Double.NaN else ln(v) / ln(base)
            } else {
                if (a0 <= 0.0) Double.NaN else log10(a0)
            }
            "log10" -> if (a0 <= 0.0) Double.NaN else log10(a0)
            "exp" -> exp(a0)
            "floor" -> floor(a0)
            "ceil" -> ceil(a0)
            "round" -> kotlin.math.round(a0)
            "min" -> args.min()
            "max" -> args.max()
            "pow" -> if (args.size == 2) args[0].pow(args[1]) else Double.NaN
            else -> Double.NaN
        }
    }

    fun shouldBreakCurve(prevY: Double, curY: Double, yMin: Double, yMax: Double): Boolean {
        if (!prevY.isFinite() || !curY.isFinite()) return true
        val span = (yMax - yMin).coerceAtLeast(1e-6)
        // Jump larger than visible span with sign flip indicates vertical asymptote (e.g., 1/x, tan(x))
        if (abs(curY - prevY) > span * 1.4 && (prevY * curY < 0.0 || (abs(prevY) > abs(yMax) * 3.0 && abs(curY) > abs(yMin) * 3.0))) {
            return true
        }
        if ((prevY > yMax + span && curY < yMin - span) || (prevY < yMin - span && curY > yMax + span)) {
            return true
        }
        return false
    }

    fun computeImplicitSegments(
        left: ExpressionNode,
        right: ExpressionNode,
        xMin: Double,
        xMax: Double,
        yMin: Double,
        yMax: Double,
        angleMode: AngleMode,
        scratch: ImplicitGridScratch = ImplicitGridScratch()
    ): Int {
        val n = scratch.gridSize
        val stride = n + 1
        val field = scratch.field
        val dx = (xMax - xMin) / n
        val dy = (yMax - yMin) / n

        for (iy in 0..n) {
            val wy = yMin + iy * dy
            val rowOffset = iy * stride
            for (ix in 0..n) {
                val wx = xMin + ix * dx
                field[rowOffset + ix] = evalImplicitFast(left, wx, wy, angleMode) -
                    evalImplicitFast(right, wx, wy, angleMode)
            }
        }

        val out = scratch.segments
        var segCount = 0
        val maxSeg = out.size / 4

        fun edgeX(edge: Int, x0: Double, x1: Double, v0: Double, v1: Double, v2: Double, v3: Double): Double = when (edge) {
            0 -> {
                val d = v0 - v1
                val t = if (abs(d) < 1e-15) 0.5 else (v0 / d).coerceIn(0.0, 1.0)
                x0 + t * dx
            }
            1 -> x1
            2 -> {
                val d = v3 - v2
                val t = if (abs(d) < 1e-15) 0.5 else (v3 / d).coerceIn(0.0, 1.0)
                x0 + t * dx
            }
            else -> x0
        }

        fun edgeY(edge: Int, y0: Double, y1: Double, v0: Double, v1: Double, v2: Double, v3: Double): Double = when (edge) {
            0 -> y0
            1 -> {
                val d = v1 - v2
                val t = if (abs(d) < 1e-15) 0.5 else (v1 / d).coerceIn(0.0, 1.0)
                y0 + t * dy
            }
            2 -> y1
            else -> {
                val d = v0 - v3
                val t = if (abs(d) < 1e-15) 0.5 else (v0 / d).coerceIn(0.0, 1.0)
                y0 + t * dy
            }
        }

        fun emit(eA: Int, eB: Int, x0: Double, x1: Double, y0: Double, y1: Double, v0: Double, v1: Double, v2: Double, v3: Double) {
            if (segCount >= maxSeg) return
            val base = segCount * 4
            out[base] = edgeX(eA, x0, x1, v0, v1, v2, v3)
            out[base + 1] = edgeY(eA, y0, y1, v0, v1, v2, v3)
            out[base + 2] = edgeX(eB, x0, x1, v0, v1, v2, v3)
            out[base + 3] = edgeY(eB, y0, y1, v0, v1, v2, v3)
            segCount++
        }

        for (iy in 0 until n) {
            val y0 = yMin + iy * dy
            val y1 = y0 + dy
            val r0 = iy * stride
            val r1 = r0 + stride
            for (ix in 0 until n) {
                val v0 = field[r0 + ix]
                val v1 = field[r0 + ix + 1]
                val v2 = field[r1 + ix + 1]
                val v3 = field[r1 + ix]
                if (!v0.isFinite() || !v1.isFinite() || !v2.isFinite() || !v3.isFinite()) continue
                if (abs(v0) > 1e9 || abs(v1) > 1e9 || abs(v2) > 1e9 || abs(v3) > 1e9) continue

                var mask = 0
                if (v0 >= 0.0) mask = mask or 1
                if (v1 >= 0.0) mask = mask or 2
                if (v2 >= 0.0) mask = mask or 4
                if (v3 >= 0.0) mask = mask or 8
                if (mask == 0 || mask == 15) continue

                val x0 = xMin + ix * dx
                val x1 = x0 + dx
                when (mask) {
                    1, 14 -> emit(3, 0, x0, x1, y0, y1, v0, v1, v2, v3)
                    2, 13 -> emit(0, 1, x0, x1, y0, y1, v0, v1, v2, v3)
                    3, 12 -> emit(3, 1, x0, x1, y0, y1, v0, v1, v2, v3)
                    4, 11 -> emit(1, 2, x0, x1, y0, y1, v0, v1, v2, v3)
                    5 -> {
                        val vc = evalImplicitFast(left, 0.5 * (x0 + x1), 0.5 * (y0 + y1), angleMode) -
                            evalImplicitFast(right, 0.5 * (x0 + x1), 0.5 * (y0 + y1), angleMode)
                        if (vc.isFinite() && vc >= 0.0) {
                            emit(0, 1, x0, x1, y0, y1, v0, v1, v2, v3)
                            emit(3, 2, x0, x1, y0, y1, v0, v1, v2, v3)
                        } else if (vc.isFinite()) {
                            emit(3, 0, x0, x1, y0, y1, v0, v1, v2, v3)
                            emit(1, 2, x0, x1, y0, y1, v0, v1, v2, v3)
                        }
                    }
                    6, 9 -> emit(0, 2, x0, x1, y0, y1, v0, v1, v2, v3)
                    7, 8 -> emit(3, 2, x0, x1, y0, y1, v0, v1, v2, v3)
                    10 -> {
                        val vc = evalImplicitFast(left, 0.5 * (x0 + x1), 0.5 * (y0 + y1), angleMode) -
                            evalImplicitFast(right, 0.5 * (x0 + x1), 0.5 * (y0 + y1), angleMode)
                        if (vc.isFinite() && vc >= 0.0) {
                            emit(3, 0, x0, x1, y0, y1, v0, v1, v2, v3)
                            emit(1, 2, x0, x1, y0, y1, v0, v1, v2, v3)
                        } else if (vc.isFinite()) {
                            emit(0, 1, x0, x1, y0, y1, v0, v1, v2, v3)
                            emit(3, 2, x0, x1, y0, y1, v0, v1, v2, v3)
                        }
                    }
                }
            }
        }
        return segCount
    }

    fun traceImplicitSegments(
        spec: CompiledGraphSpec.ImplicitEquation,
        xMin: Double,
        xMax: Double,
        yMin: Double,
        yMax: Double,
        angleMode: AngleMode = AngleMode.RAD,
        gridSize: Int = 96
    ): List<GraphSegment> {
        val scratch = ImplicitGridScratch(gridSize)
        val count = computeImplicitSegments(spec.left, spec.right, xMin, xMax, yMin, yMax, angleMode, scratch)
        return List(count) { i ->
            val b = i * 4
            GraphSegment(scratch.segments[b], scratch.segments[b + 1], scratch.segments[b + 2], scratch.segments[b + 3])
        }
    }

    fun findKeyPoints(
        spec: CompiledGraphSpec,
        xMin: Double,
        xMax: Double,
        yMin: Double,
        yMax: Double,
        angleMode: AngleMode
    ): List<GraphKeyPoint> {
        if (spec is CompiledGraphSpec.ImplicitEquation) {
            return findImplicitIntercepts(spec, xMin, xMax, yMin, yMax, angleMode)
        }
        val points = mutableListOf<GraphKeyPoint>()
        val targetNode: (Double) -> Double = when (spec) {
            is CompiledGraphSpec.SingleFunction -> { x -> evalFast(spec.body, x, angleMode) }
            is CompiledGraphSpec.EquationComparison -> { x -> evalFast(spec.left, x, angleMode) - evalFast(spec.right, x, angleMode) }
            is CompiledGraphSpec.DerivativeComparison -> { x -> evalFast(spec.original, x, angleMode) }
            is CompiledGraphSpec.RegressionPlot -> { x -> evalFast(spec.curve, x, angleMode) }
            is CompiledGraphSpec.ImplicitEquation -> error("Handled above")
        }
        val kindForZeros = when (spec) {
            is CompiledGraphSpec.SingleFunction, is CompiledGraphSpec.DerivativeComparison, is CompiledGraphSpec.RegressionPlot -> GraphKeyPointKind.ROOT
            is CompiledGraphSpec.EquationComparison -> GraphKeyPointKind.INTERSECTION
            is CompiledGraphSpec.ImplicitEquation -> GraphKeyPointKind.INTERSECTION
        }

        // Y-intercept at x = 0 for single function / derivative / regression curve
        val interceptBody = when (spec) {
            is CompiledGraphSpec.SingleFunction -> spec.body
            is CompiledGraphSpec.DerivativeComparison -> spec.original
            is CompiledGraphSpec.RegressionPlot -> spec.curve
            is CompiledGraphSpec.EquationComparison, is CompiledGraphSpec.ImplicitEquation -> null
        }
        if (interceptBody != null && 0.0 in xMin..xMax) {
            val y0 = evalFast(interceptBody, 0.0, angleMode)
            if (y0.isFinite() && y0 in (yMin - (yMax - yMin) * 0.25)..(yMax + (yMax - yMin) * 0.25)) {
                points += GraphKeyPoint(0.0, y0, GraphKeyPointKind.Y_INTERCEPT, formatCoord(0.0, y0))
            }
        }

        val steps = 180
        val dx = (xMax - xMin) / steps
        var prevX = xMin
        var prevY = targetNode(prevX)
        val viewSpan = (yMax - yMin).coerceAtLeast(1.0)
        val foundRootsX = mutableListOf<Double>()

        for (i in 1..steps) {
            val curX = xMin + i * dx
            val curY = targetNode(curX)
            if (prevY.isFinite() && curY.isFinite()) {
                if (abs(curY) < 1e-9) {
                    foundRootsX += curX
                } else if (prevY * curY < 0.0 && abs(curY - prevY) < viewSpan * 2.5) {
                    val refined = bisectRoot(targetNode, prevX, curX)
                    if (refined != null) foundRootsX += refined
                } else if (abs(curY) < dx * 0.6 && i < steps) {
                    // Check tangent minimum (e.g. x^2 = 0)
                    val nextX = curX + dx
                    val nextY = targetNode(nextX)
                    if (nextY.isFinite() && ((curY <= prevY && curY <= nextY && curY >= -1e-5) || (curY >= prevY && curY >= nextY && curY <= 1e-5))) {
                        val refined = minimizeAbs(targetNode, prevX, nextX)
                        if (refined != null && abs(targetNode(refined)) < 1e-5) foundRootsX += refined
                    }
                }
            }
            prevX = curX
            prevY = curY
        }

        val tol = (xMax - xMin) * 0.015
        for (rx in foundRootsX) {
            if (points.any { it.kind == kindForZeros && abs(it.x - rx) < tol }) continue
            val cleanX = if (abs(rx) < 1e-7) 0.0 else rx
            val yCoord = when (spec) {
                is CompiledGraphSpec.SingleFunction, is CompiledGraphSpec.DerivativeComparison, is CompiledGraphSpec.RegressionPlot -> 0.0
                is CompiledGraphSpec.EquationComparison -> evalFast(spec.left, cleanX, angleMode)
                is CompiledGraphSpec.ImplicitEquation -> 0.0
            }
            if (yCoord.isFinite()) {
                points += GraphKeyPoint(cleanX, yCoord, kindForZeros, formatCoord(cleanX, yCoord))
            }
        }

        // Local minima and maxima for single/derivative/regression curves
        val extremaBody = when (spec) {
            is CompiledGraphSpec.SingleFunction -> spec.body
            is CompiledGraphSpec.DerivativeComparison -> spec.original
            is CompiledGraphSpec.RegressionPlot -> spec.curve
            else -> null
        }
        if (extremaBody != null) {
            val fEx: (Double) -> Double = { x -> evalFast(extremaBody, x, angleMode) }
            val slopeSamples = 140
            val dxs = (xMax - xMin) / slopeSamples
            var px = xMin
            var py = fEx(px)
            var prevSlope = Double.NaN
            for (i in 1..slopeSamples) {
                val cx = xMin + i * dxs
                val cy = fEx(cx)
                val slope = if (py.isFinite() && cy.isFinite()) (cy - py) / dxs else Double.NaN
                if (prevSlope.isFinite() && slope.isFinite() && prevSlope != 0.0 && prevSlope * slope <= 0.0) {
                    val isMin = prevSlope < 0.0 && slope >= 0.0
                    val refinedX = refineExtremum(fEx, px - dxs, cx, isMin = isMin)
                    val refinedY = refinedX?.let(fEx) ?: Double.NaN
                    if (refinedX != null && refinedY.isFinite() &&
                        refinedY in (yMin - viewSpan * 0.25)..(yMax + viewSpan * 0.25)
                    ) {
                        val cleanX = if (abs(refinedX) < 1e-6) 0.0 else refinedX
                        val cleanY = if (abs(refinedY) < 1e-6) 0.0 else refinedY
                        val kind = if (isMin) GraphKeyPointKind.MIN else GraphKeyPointKind.MAX
                        if (points.none { abs(it.x - cleanX) < tol && abs(it.y - cleanY) < tol }) {
                            points += GraphKeyPoint(cleanX, cleanY, kind, formatCoord(cleanX, cleanY))
                        }
                    }
                }
                px = cx
                py = cy
                prevSlope = slope
            }
        }
        return points.take(14)
    }

    private fun refineExtremum(f: (Double) -> Double, a0: Double, b0: Double, isMin: Boolean): Double? {
        var lo = min(a0, b0)
        var hi = max(a0, b0)
        repeat(28) {
            val m1 = lo + (hi - lo) / 3.0
            val m2 = hi - (hi - lo) / 3.0
            val f1 = f(m1)
            val f2 = f(m2)
            if (!f1.isFinite() || !f2.isFinite()) return null
            val goLeft = if (isMin) f1 < f2 else f1 > f2
            if (goLeft) hi = m2 else lo = m1
        }
        return 0.5 * (lo + hi)
    }

    fun evalSpecY(spec: CompiledGraphSpec, x: Double, angleMode: AngleMode): Double = when (spec) {
        is CompiledGraphSpec.SingleFunction -> evalFast(spec.body, x, angleMode)
        is CompiledGraphSpec.EquationComparison -> evalFast(spec.left, x, angleMode)
        is CompiledGraphSpec.DerivativeComparison -> evalFast(spec.original, x, angleMode)
        is CompiledGraphSpec.RegressionPlot -> evalFast(spec.curve, x, angleMode)
        is CompiledGraphSpec.ImplicitEquation -> Double.NaN
    }

    fun buildValueTable(
        spec: CompiledGraphSpec,
        centerX: Double,
        step: Double,
        halfCount: Int = 12,
        angleMode: AngleMode = AngleMode.DEG
    ): List<Pair<Double, Double>> {
        val safeStep = step.coerceAtLeast(0.1)
        val anchor = (centerX / safeStep).roundToLong() * safeStep
        return (-halfCount..halfCount).map { k ->
            val rawX = anchor + k * safeStep
            val cleanX = if (abs(rawX) < 1e-9) 0.0 else (rawX * 1000.0).roundToLong() / 1000.0
            val y = evalSpecY(spec, cleanX, angleMode)
            cleanX to (if (y.isFinite() && abs(y) < 1e-11) 0.0 else y)
        }
    }

    fun findMagneticSnapPoint(
        pointerPxX: Float,
        xMin: Double,
        xMax: Double,
        canvasWidthPx: Float,
        snapThresholdPx: Float,
        candidates: List<GraphKeyPoint>
    ): GraphKeyPoint? {
        if (canvasWidthPx <= 1f || xMax <= xMin) return null
        return candidates
            .asSequence()
            .filter { it.x in xMin..xMax }
            .map { pt ->
                val sx = ((pt.x - xMin) / (xMax - xMin) * canvasWidthPx).toFloat()
                pt to abs(sx - pointerPxX)
            }
            .filter { it.second <= snapThresholdPx }
            .minByOrNull { it.second }
            ?.first
    }

    private fun findImplicitIntercepts(
        spec: CompiledGraphSpec.ImplicitEquation,
        xMin: Double,
        xMax: Double,
        yMin: Double,
        yMax: Double,
        angleMode: AngleMode
    ): List<GraphKeyPoint> {
        val out = mutableListOf<GraphKeyPoint>()
        val steps = 160
        fun collect1D(
            lo: Double,
            hi: Double,
            evalAt: (Double) -> Double,
            toPoint: (Double) -> GraphKeyPoint
        ) {
            val dt = (hi - lo) / steps
            var prevT = lo
            var prevV = evalAt(prevT)
            val span = (hi - lo).coerceAtLeast(1.0) * 50.0
            val tol = (hi - lo) * 0.015
            for (i in 1..steps) {
                val curT = lo + i * dt
                val curV = evalAt(curT)
                if (prevV.isFinite() && curV.isFinite()) {
                    val rootT = when {
                        abs(curV) < 1e-9 -> curT
                        prevV * curV < 0.0 && abs(curV - prevV) < span -> bisectRoot(evalAt, prevT, curT)
                        abs(curV) < dt * 0.5 && i < steps -> {
                            val nextV = evalAt(curT + dt)
                            if (nextV.isFinite() && ((curV <= prevV && curV <= nextV && curV >= -1e-4) || (curV >= prevV && curV >= nextV && curV <= 1e-4))) {
                                minimizeAbs(evalAt, prevT, curT + dt)?.takeIf { abs(evalAt(it)) < 1e-4 }
                            } else null
                        }
                        else -> null
                    }
                    if (rootT != null) {
                        val cleanT = if (abs(rootT) < 1e-7) 0.0 else rootT
                        val pt = toPoint(cleanT)
                        if (out.none { abs(it.x - pt.x) < tol && abs(it.y - pt.y) < tol }) {
                            out += pt
                        }
                    }
                }
                prevT = curT
                prevV = curV
            }
        }

        if (0.0 in yMin..yMax) {
            collect1D(xMin, xMax, { x ->
                evalImplicitFast(spec.left, x, 0.0, angleMode) - evalImplicitFast(spec.right, x, 0.0, angleMode)
            }) { rx ->
                GraphKeyPoint(rx, 0.0, GraphKeyPointKind.ROOT, formatCoord(rx, 0.0))
            }
        }
        if (0.0 in xMin..xMax) {
            collect1D(yMin, yMax, { y ->
                evalImplicitFast(spec.left, 0.0, y, angleMode) - evalImplicitFast(spec.right, 0.0, y, angleMode)
            }) { ry ->
                GraphKeyPoint(0.0, ry, GraphKeyPointKind.Y_INTERCEPT, formatCoord(0.0, ry))
            }
        }
        return out.take(12)
    }

    private fun bisectRoot(f: (Double) -> Double, a0: Double, b0: Double): Double? {
        var a = a0
        var b = b0
        var fa = f(a)
        repeat(28) {
            val mid = 0.5 * (a + b)
            val fm = f(mid)
            if (!fm.isFinite()) return null
            if (abs(fm) < 1e-11) return mid
            if (fa * fm <= 0.0) {
                b = mid
            } else {
                a = mid
                fa = fm
            }
        }
        val res = 0.5 * (a + b)
        val fRes = f(res)
        return if (fRes.isFinite() && abs(fRes) < 0.05) res else null
    }

    private fun minimizeAbs(f: (Double) -> Double, left0: Double, right0: Double): Double? {
        var lo = left0
        var hi = right0
        repeat(28) {
            val m1 = lo + (hi - lo) / 3.0
            val m2 = hi - (hi - lo) / 3.0
            val f1 = abs(f(m1))
            val f2 = abs(f(m2))
            if (!f1.isFinite() || !f2.isFinite()) return null
            if (f1 < f2) hi = m2 else lo = m1
        }
        return 0.5 * (lo + hi)
    }

    fun formatCoord(x: Double, y: Double): String = "(${formatAxisNumber(x)}; ${formatAxisNumber(y)})"

    fun formatAxisNumber(v: Double): String {
        val clean = if (abs(v) < 1e-9) 0.0 else v
        val rounded = clean.roundToLong()
        if (abs(clean - rounded.toDouble()) < 1e-5) {
            return rounded.toString().replace('-', '−')
        }
        val formatted = NumericExpressionEngine.formatApproximation(clean, 2)
        return formatted.replace('.', ',').replace('-', '−')
    }

    private fun Rational.toDoubleCheckedSafe(): Double = runCatching { toDoubleChecked() }.getOrElse { Double.NaN }
}
