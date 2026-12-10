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

    /** Несколько функций одной строкой через «;» — рисуются вместе, каждая своим цветом. */
    data class MultiFunction(override val source: String, val functions: List<ExpressionNode>, val labels: List<String>) : CompiledGraphSpec

    /** Полярный график r = f(θ) — точка задаётся углом θ от 0 до полного оборота. */
    data class PolarCurve(override val source: String, val rExpression: ExpressionNode, val polarVariable: String) : CompiledGraphSpec

    /** Параметрическая кривая x = f(p); y = g(p) — точка задаётся общим параметром p. */
    data class ParametricCurve(override val source: String, val xExpression: ExpressionNode, val yExpression: ExpressionNode, val parameter: String) : CompiledGraphSpec
}

object GraphEngine {
    fun compile(source: String): CompiledGraphSpec? = runCatching {
        val trimmed = source.trim()
        if (trimmed.isEmpty()) return null
        compileMultiFunction(trimmed)?.let { return it }
        if ('=' in trimmed) {
            compileParametric(trimmed)?.let { return it }
            val eq = EquationParser.parse(trimmed)
            compilePolarFromEquation(trimmed, eq)?.let { return it }
            val lhsUnwrapped = if (eq.left is GroupExpression) eq.left.expression else eq.left
            val rightVars = collectVars(eq.right)
            if (lhsUnwrapped is Constant && lhsUnwrapped.name.equals("y", ignoreCase = true) && "y" !in rightVars) {
                return CompiledGraphSpec.SingleFunction(trimmed, eq.right)
            }
            val vars = collectVars(eq.left) + rightVars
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
                val polarVar = polarVariableOf(unwrapped)
                if (polarVar != null) {
                    CompiledGraphSpec.PolarCurve(trimmed, unwrapped, polarVar)
                } else {
                    CompiledGraphSpec.SingleFunction(trimmed, parsed)
                }
            }
        }
    }.getOrNull()

    private const val MAX_MULTI_GRAPHS = 6

    /** Истина, если в source есть «;» вне скобок — разделитель аргументов (diff/int) не считается. */
    private fun hasTopLevelSemicolon(source: String): Boolean {
        var depth = 0
        for (ch in source) {
            when (ch) {
                '(' -> depth++
                ')' -> if (depth > 0) depth--
                ';' -> if (depth == 0) return true
            }
        }
        return false
    }

    private fun compileMultiFunction(source: String): CompiledGraphSpec? {
        if (!hasTopLevelSemicolon(source)) return null
        val parts = source.split(';').map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.size < 2) return null
        if (parts.size > MAX_MULTI_GRAPHS) return null
        if (parts.any { '=' in it }) return null
        val functions = parts.map { part ->
            val parsed = ExpressionParser(part).parse()
            if (parsed is GroupExpression) parsed.expression else parsed
        }
        return CompiledGraphSpec.MultiFunction(source, functions, parts)
    }

    private val POLAR_VARS = setOf("θ", "theta")
    private val PREFERRED_PARAMETRIC_VARS = listOf("t", "θ", "theta", "u", "s")

    private fun polarVariableOf(node: ExpressionNode, allowExtraParams: Boolean = false): String? {
        val vars = collectVars(node)
        val polar = vars.firstOrNull { it in POLAR_VARS } ?: return null
        if (allowExtraParams) return polar
        return if ("x" !in vars && "y" !in vars) polar else null
    }

    private fun compilePolarFromEquation(source: String, eq: ParsedEquation): CompiledGraphSpec? {
        val left = eq.left
        val lhs = if (left is GroupExpression) left.expression else left
        val lhsConst = lhs as? Constant ?: return null
        if (lhsConst.name.lowercase() != "r") return null
        val polarVar = polarVariableOf(eq.right, allowExtraParams = true) ?: return null
        return CompiledGraphSpec.PolarCurve(source, eq.right, polarVar)
    }

    private fun compileParametric(source: String): CompiledGraphSpec? {
        if (!hasTopLevelSemicolon(source)) return null
        val parts = source.split(';').map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.size != 2) return null
        val equations = parts.map { part ->
            if ('=' !in part) return null
            runCatching { EquationParser.parse(part) }.getOrNull() ?: return null
        }
        val lhs = equations.map { eq ->
            val left = eq.left
            val unwrapped = if (left is GroupExpression) left.expression else left
            (unwrapped as? Constant)?.name?.lowercase() ?: return null
        }
        if (lhs[0] != "x" || lhs[1] != "y") return null
        val xExpr = equations[0].right
        val yExpr = equations[1].right
        val vars = collectVars(xExpr) + collectVars(yExpr)
        val parameter = PREFERRED_PARAMETRIC_VARS.firstOrNull { it in vars }
            ?: vars.firstOrNull { it != "x" && it != "y" }
            ?: return null
        return CompiledGraphSpec.ParametricCurve(source, xExpr, yExpr, parameter)
    }

    /** Извлекает свободные параметры (a, b, c, k...) для интерактивных слайдеров Desmos-уровня. */
    fun extractSliderParameters(spec: CompiledGraphSpec): List<String> {
        val allVars = linkedSetOf<String>()
        when (spec) {
            is CompiledGraphSpec.SingleFunction -> allVars += collectVars(spec.body)
            is CompiledGraphSpec.EquationComparison -> {
                allVars += collectVars(spec.left)
                allVars += collectVars(spec.right)
            }
            is CompiledGraphSpec.ImplicitEquation -> {
                allVars += collectVars(spec.left)
                allVars += collectVars(spec.right)
            }
            is CompiledGraphSpec.DerivativeComparison -> {
                allVars += collectVars(spec.original)
                allVars += collectVars(spec.derivative)
            }
            is CompiledGraphSpec.RegressionPlot -> return emptyList()
            is CompiledGraphSpec.MultiFunction -> spec.functions.forEach { allVars += collectVars(it) }
            is CompiledGraphSpec.PolarCurve -> allVars += collectVars(spec.rExpression)
            is CompiledGraphSpec.ParametricCurve -> {
                allVars += collectVars(spec.xExpression)
                allVars += collectVars(spec.yExpression)
            }
        }
        val reserved = mutableSetOf("x", "y", "pi", "π", "e", "i", "ans")
        if (spec is CompiledGraphSpec.PolarCurve) {
            reserved += spec.polarVariable.lowercase()
            reserved += POLAR_VARS
            reserved += "r"
        }
        if (spec is CompiledGraphSpec.ParametricCurve) {
            reserved += spec.parameter.lowercase()
        }
        return allVars
            .filter { it !in reserved && it.length <= 2 && it.firstOrNull()?.isLetter() == true }
            .sorted()
            .take(4)
    }

    fun evalWithParameter(
        node: ExpressionNode,
        value: Double,
        variable: String,
        angleMode: AngleMode,
        params: Map<String, Double> = emptyMap()
    ): Double = evalImplicitFast(node, Double.NaN, Double.NaN, angleMode, variable.lowercase() to value, params)

    private fun paramThetaMax(angleMode: AngleMode): Double = angleMode.fullTurn()

    private fun findPolarKeyPoints(
        spec: CompiledGraphSpec.PolarCurve,
        xMin: Double,
        xMax: Double,
        yMin: Double,
        yMax: Double,
        angleMode: AngleMode,
        params: Map<String, Double> = emptyMap(),
        decimalSeparator: Char = ','
    ): List<GraphKeyPoint> {
        val points = mutableListOf<GraphKeyPoint>()
        fun addPoint(x: Double, y: Double, kind: GraphKeyPointKind) {
            if (!x.isFinite() || !y.isFinite()) return
            if (x !in xMin..xMax || y !in yMin..yMax) return
            if (points.any { abs(it.x - x) < 1e-9 && abs(it.y - y) < 1e-9 }) return
            points += GraphKeyPoint(x, y, kind, formatCoord(x, y, decimalSeparator))
        }
        val thetaMax = paramThetaMax(angleMode)
        val r0 = evalWithParameter(spec.rExpression, 0.0, spec.polarVariable, angleMode, params)
        if (r0.isFinite() && abs(r0) > 1e-12) addPoint(r0, 0.0, GraphKeyPointKind.ROOT)
        val thetaQuarter = angleMode.fullTurn() * 0.25
        val rq = evalWithParameter(spec.rExpression, thetaQuarter, spec.polarVariable, angleMode, params)
        if (rq.isFinite() && abs(rq) > 1e-12) addPoint(0.0, rq, GraphKeyPointKind.Y_INTERCEPT)
        val samples = 720
        var prevT = 0.0
        var prevR = r0
        for (i in 1..samples) {
            val t = thetaMax * i / samples
            val cur = evalWithParameter(spec.rExpression, t, spec.polarVariable, angleMode, params)
            if (cur.isFinite() && abs(cur) < 1e-9) {
                addPoint(0.0, 0.0, GraphKeyPointKind.ROOT)
            } else if (prevR.isFinite() && cur.isFinite() && prevR * cur < 0.0) {
                var lo = prevT
                var hi = t
                repeat(40) {
                    val mid = (lo + hi) / 2.0
                    val vm = evalWithParameter(spec.rExpression, mid, spec.polarVariable, angleMode, params)
                    if (vm.isFinite() && vm * prevR < 0.0) hi = mid else lo = mid
                }
                addPoint(0.0, 0.0, GraphKeyPointKind.ROOT)
            }
            prevT = t
            prevR = cur
        }
        return points.take(14)
    }

    private fun findParametricKeyPoints(
        spec: CompiledGraphSpec.ParametricCurve,
        xMin: Double,
        xMax: Double,
        yMin: Double,
        yMax: Double,
        angleMode: AngleMode,
        params: Map<String, Double> = emptyMap(),
        decimalSeparator: Char = ','
    ): List<GraphKeyPoint> {
        val points = mutableListOf<GraphKeyPoint>()
        fun addPoint(x: Double, y: Double, kind: GraphKeyPointKind) {
            if (!x.isFinite() || !y.isFinite()) return
            if (x !in xMin..xMax || y !in yMin..yMax) return
            if (points.any { abs(it.x - x) < 1e-9 && abs(it.y - y) < 1e-9 }) return
            points += GraphKeyPoint(x, y, kind, formatCoord(x, y, decimalSeparator))
        }
        val param = spec.parameter.lowercase()
        val tMax = paramThetaMax(angleMode)
        fun zeroAt(axis: Char, t: Double, kind: GraphKeyPointKind) {
            val body = if (axis == 'y') spec.yExpression else spec.xExpression
            val value = evalWithParameter(body, t, param, angleMode, params)
            if (!value.isFinite() || abs(value) > 1e-9) return
            val other = if (axis == 'y') evalWithParameter(spec.xExpression, t, param, angleMode, params) else evalWithParameter(spec.yExpression, t, param, angleMode, params)
            if (axis == 'y') addPoint(other, 0.0, kind) else addPoint(0.0, other, kind)
        }
        zeroAt('y', 0.0, GraphKeyPointKind.ROOT)
        zeroAt('x', 0.0, GraphKeyPointKind.Y_INTERCEPT)
        val samples = 800
        var prevT = 0.0
        var prevX = evalWithParameter(spec.xExpression, 0.0, param, angleMode, params)
        var prevY = evalWithParameter(spec.yExpression, 0.0, param, angleMode, params)
        for (i in 1..samples) {
            val t = tMax * i / samples
            val curX = evalWithParameter(spec.xExpression, t, param, angleMode, params)
            val curY = evalWithParameter(spec.yExpression, t, param, angleMode, params)
            if (curY.isFinite() && abs(curY) < 1e-9) {
                zeroAt('y', t, GraphKeyPointKind.ROOT)
            } else if (prevY.isFinite() && curY.isFinite() && prevY * curY < 0.0) {
                var lo = prevT
                var hi = t
                repeat(40) {
                    val mid = (lo + hi) / 2.0
                    val vm = evalWithParameter(spec.yExpression, mid, param, angleMode, params)
                    if (vm.isFinite() && vm * prevY < 0.0) hi = mid else lo = mid
                }
                zeroAt('y', (lo + hi) / 2.0, GraphKeyPointKind.ROOT)
            }
            if (curX.isFinite() && abs(curX) < 1e-9) {
                zeroAt('x', t, GraphKeyPointKind.Y_INTERCEPT)
            } else if (prevX.isFinite() && curX.isFinite() && prevX * curX < 0.0) {
                var lo = prevT
                var hi = t
                repeat(40) {
                    val mid = (lo + hi) / 2.0
                    val vm = evalWithParameter(spec.xExpression, mid, param, angleMode, params)
                    if (vm.isFinite() && vm * prevX < 0.0) hi = mid else lo = mid
                }
                zeroAt('x', (lo + hi) / 2.0, GraphKeyPointKind.Y_INTERCEPT)
            }
            prevT = t
            prevX = curX
            prevY = curY
        }
        return points.take(14)
    }

    private fun collectVars(node: ExpressionNode): Set<String> = when (node) {
        is Constant -> if (FunctionRegistry.isConstant(node.name)) emptySet() else setOf(node.name.lowercase())
        is GroupExpression -> collectVars(node.expression)
        is UnaryExpression -> collectVars(node.operand)
        is PostfixExpression -> collectVars(node.operand)
        is BinaryExpression -> collectVars(node.left) + collectVars(node.right)
        is FunctionCall -> node.arguments.flatMapTo(linkedSetOf(), ::collectVars)
        else -> emptySet()
    }

    fun evalFast(
        node: ExpressionNode,
        x: Double,
        angleMode: AngleMode,
        params: Map<String, Double> = emptyMap()
    ): Double = evalImplicitFast(node, x, Double.NaN, angleMode, null, params)

    fun evalImplicitFast(
        node: ExpressionNode,
        x: Double,
        y: Double,
        angleMode: AngleMode,
        param: Pair<String, Double>? = null,
        params: Map<String, Double> = emptyMap()
    ): Double = when (node) {
        is NumberLiteral -> node.value.toDoubleCheckedSafe()
        is Constant -> {
            val lower = node.name.lowercase()
            if (param != null && lower == param.first) param.second
            else when (lower) {
                "x" -> x
                "y" -> y
                "pi", "π" -> PI
                "e" -> kotlin.math.E
                else -> params[lower] ?: Double.NaN
            }
        }
        is GroupExpression -> evalImplicitFast(node.expression, x, y, angleMode, param, params)
        is UnaryExpression -> {
            val v = evalImplicitFast(node.operand, x, y, angleMode, param, params)
            when (node.operator) {
                UnaryOperator.PLUS -> v
                UnaryOperator.MINUS -> -v
                UnaryOperator.SQUARE_ROOT -> if (v < 0.0) Double.NaN else sqrt(v)
            }
        }
        is BinaryExpression -> {
            val l = evalImplicitFast(node.left, x, y, angleMode, param, params)
            val r = evalImplicitFast(node.right, x, y, angleMode, param, params)
            when (node.operator) {
                BinaryOperator.ADD -> l + r
                BinaryOperator.SUBTRACT -> l - r
                BinaryOperator.MULTIPLY -> l * r
                BinaryOperator.DIVIDE -> if (abs(r) < 1e-12) Double.NaN else l / r
                BinaryOperator.POWER -> {
                    if (l < 0.0 && r.isFinite()) {
                        val inv = 1.0 / r
                        val roundedInv = inv.roundToLong()
                        if (abs(inv - roundedInv) < 1e-7 && roundedInv % 2L != 0L) {
                            -((-l).pow(r))
                        } else {
                            l.pow(r)
                        }
                    } else {
                        l.pow(r)
                    }
                }
            }
        }
        is PostfixExpression -> {
            val v = evalImplicitFast(node.operand, x, y, angleMode, param, params)
            when (node.operator) {
                PostfixOperator.PERCENT -> v / 100.0
                PostfixOperator.DEGREE -> v * angleMode.degreeToCurrentFactor()
                PostfixOperator.FACTORIAL -> SpecialMathFunctions.gammaSafe(v + 1.0)
            }
        }
        is FunctionCall -> {
            val args = DoubleArray(node.arguments.size) { evalImplicitFast(node.arguments[it], x, y, angleMode, param, params) }
            if (args.isEmpty()) Double.NaN else evalFuncFast(node.name, args, angleMode)
        }
    }

    internal fun evalFuncFast(name: String, args: DoubleArray, angleMode: AngleMode): Double {
        val a0 = args[0]
        fun toRad(v: Double) = angleMode.toRadians(v)
        fun fromRad(v: Double) = angleMode.fromRadians(v)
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
            "log2" -> if (a0 <= 0.0) Double.NaN else ln(a0) / ln(2.0)
            "exp" -> exp(a0)
            "floor" -> floor(a0)
            "ceil" -> ceil(a0)
            "round" -> kotlin.math.round(a0)
            "sign" -> when {
                a0 > 0.0 -> 1.0
                a0 < 0.0 -> -1.0
                a0 == 0.0 -> 0.0
                else -> Double.NaN
            }
            "mod" -> if (args.size == 2 && args[1] != 0.0) ((args[0] % args[1]) + abs(args[1])) % abs(args[1]) else Double.NaN
            "hypot" -> if (args.size == 2) kotlin.math.hypot(args[0], args[1]) else Double.NaN
            "deg" -> a0 * 180.0 / PI
            "rad" -> a0 * PI / 180.0
            "clamp" -> if (args.size == 3 && args[1] <= args[2]) args[0].coerceIn(args[1], args[2]) else Double.NaN
            "lerp" -> if (args.size == 3) args[0] + (args[1] - args[0]) * args[2] else Double.NaN
            "min" -> args.min()
            "max" -> args.max()
            "pow" -> if (args.size == 2) args[0].pow(args[1]) else Double.NaN
            "gamma" -> SpecialMathFunctions.gammaSafe(a0)
            "normpdf" -> when (args.size) {
                1 -> runCatching { SpecialMathFunctions.normPdf(a0) }.getOrElse { Double.NaN }
                3 -> runCatching { SpecialMathFunctions.normPdf(args[0], args[1], args[2]) }.getOrElse { Double.NaN }
                else -> Double.NaN
            }
            "normcdf" -> when (args.size) {
                1 -> runCatching { SpecialMathFunctions.normCdf(a0) }.getOrElse { Double.NaN }
                3 -> runCatching { SpecialMathFunctions.normCdf(args[0], args[1], args[2]) }.getOrElse { Double.NaN }
                else -> Double.NaN
            }
            "invnorm" -> when (args.size) {
                1 -> runCatching { SpecialMathFunctions.invNorm(a0) }.getOrElse { Double.NaN }
                3 -> runCatching { SpecialMathFunctions.invNorm(args[0], args[1], args[2]) }.getOrElse { Double.NaN }
                else -> Double.NaN
            }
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
        scratch: ImplicitGridScratch = ImplicitGridScratch(),
        params: Map<String, Double> = emptyMap()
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
                field[rowOffset + ix] = evalImplicitFast(left, wx, wy, angleMode, params = params) -
                    evalImplicitFast(right, wx, wy, angleMode, params = params)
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
                        val vc = evalImplicitFast(left, 0.5 * (x0 + x1), 0.5 * (y0 + y1), angleMode, params = params) -
                            evalImplicitFast(right, 0.5 * (x0 + x1), 0.5 * (y0 + y1), angleMode, params = params)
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
                        val vc = evalImplicitFast(left, 0.5 * (x0 + x1), 0.5 * (y0 + y1), angleMode, params = params) -
                            evalImplicitFast(right, 0.5 * (x0 + x1), 0.5 * (y0 + y1), angleMode, params = params)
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
        gridSize: Int = 96,
        params: Map<String, Double> = emptyMap()
    ): List<GraphSegment> {
        val scratch = ImplicitGridScratch(gridSize)
        val count = computeImplicitSegments(spec.left, spec.right, xMin, xMax, yMin, yMax, angleMode, scratch, params)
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
        angleMode: AngleMode,
        params: Map<String, Double> = emptyMap(),
        decimalSeparator: Char = ','
    ): List<GraphKeyPoint> {
        if (spec is CompiledGraphSpec.ImplicitEquation) {
            return findImplicitIntercepts(spec, xMin, xMax, yMin, yMax, angleMode, params, decimalSeparator)
        }
        if (spec is CompiledGraphSpec.MultiFunction) {
            return spec.functions.flatMapIndexed { index, body ->
                findKeyPoints(
                    CompiledGraphSpec.SingleFunction("${spec.source}#$index", body),
                    xMin, xMax, yMin, yMax, angleMode, params, decimalSeparator
                )
            }
        }
        if (spec is CompiledGraphSpec.PolarCurve) {
            return findPolarKeyPoints(spec, xMin, xMax, yMin, yMax, angleMode, params, decimalSeparator)
        }
        if (spec is CompiledGraphSpec.ParametricCurve) {
            return findParametricKeyPoints(spec, xMin, xMax, yMin, yMax, angleMode, params, decimalSeparator)
        }
        val points = mutableListOf<GraphKeyPoint>()
        val targetNode: (Double) -> Double = when (spec) {
            is CompiledGraphSpec.SingleFunction -> { x -> evalFast(spec.body, x, angleMode, params) }
            is CompiledGraphSpec.EquationComparison -> { x -> evalFast(spec.left, x, angleMode, params) - evalFast(spec.right, x, angleMode, params) }
            is CompiledGraphSpec.DerivativeComparison -> { x -> evalFast(spec.original, x, angleMode, params) }
            is CompiledGraphSpec.RegressionPlot -> { x -> evalFast(spec.curve, x, angleMode, params) }
            is CompiledGraphSpec.MultiFunction -> error("Handled above")
            is CompiledGraphSpec.PolarCurve, is CompiledGraphSpec.ParametricCurve -> error("Handled above")
            is CompiledGraphSpec.ImplicitEquation -> error("Handled above")
        }
        val kindForZeros = when (spec) {
            is CompiledGraphSpec.SingleFunction, is CompiledGraphSpec.DerivativeComparison, is CompiledGraphSpec.RegressionPlot -> GraphKeyPointKind.ROOT
            is CompiledGraphSpec.EquationComparison -> GraphKeyPointKind.INTERSECTION
            is CompiledGraphSpec.ImplicitEquation -> GraphKeyPointKind.INTERSECTION
            is CompiledGraphSpec.MultiFunction -> GraphKeyPointKind.ROOT
            is CompiledGraphSpec.PolarCurve, is CompiledGraphSpec.ParametricCurve -> GraphKeyPointKind.ROOT
        }

        // Y-intercept at x = 0 for single function / derivative / regression curve
        val interceptBody = when (spec) {
            is CompiledGraphSpec.SingleFunction -> spec.body
            is CompiledGraphSpec.DerivativeComparison -> spec.original
            is CompiledGraphSpec.RegressionPlot -> spec.curve
            is CompiledGraphSpec.MultiFunction -> spec.functions.first()
            is CompiledGraphSpec.EquationComparison, is CompiledGraphSpec.ImplicitEquation -> null
            is CompiledGraphSpec.PolarCurve, is CompiledGraphSpec.ParametricCurve -> null
        }
        if (interceptBody != null && 0.0 in xMin..xMax) {
            val y0 = evalFast(interceptBody, 0.0, angleMode, params)
            if (y0.isFinite() && y0 in (yMin - (yMax - yMin) * 0.25)..(yMax + (yMax - yMin) * 0.25)) {
                points += GraphKeyPoint(0.0, y0, GraphKeyPointKind.Y_INTERCEPT, formatCoord(0.0, y0, decimalSeparator))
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
                is CompiledGraphSpec.EquationComparison -> evalFast(spec.left, cleanX, angleMode, params)
                is CompiledGraphSpec.ImplicitEquation -> 0.0
                is CompiledGraphSpec.MultiFunction -> 0.0
                is CompiledGraphSpec.PolarCurve, is CompiledGraphSpec.ParametricCurve -> 0.0
            }
            if (yCoord.isFinite()) {
                points += GraphKeyPoint(cleanX, yCoord, kindForZeros, formatCoord(cleanX, yCoord, decimalSeparator))
            }
        }

        // Local minima and maxima for single/derivative/regression curves
        val extremaBody = when (spec) {
            is CompiledGraphSpec.SingleFunction -> spec.body
            is CompiledGraphSpec.DerivativeComparison -> spec.original
            is CompiledGraphSpec.RegressionPlot -> spec.curve
            is CompiledGraphSpec.MultiFunction -> spec.functions.first()
            else -> null
        }
        if (extremaBody != null) {
            val fEx: (Double) -> Double = { x -> evalFast(extremaBody, x, angleMode, params) }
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
                            points += GraphKeyPoint(cleanX, cleanY, kind, formatCoord(cleanX, cleanY, decimalSeparator))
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

    fun evalSpecY(
        spec: CompiledGraphSpec,
        x: Double,
        angleMode: AngleMode,
        params: Map<String, Double> = emptyMap()
    ): Double = when (spec) {
        is CompiledGraphSpec.SingleFunction -> evalFast(spec.body, x, angleMode, params)
        is CompiledGraphSpec.EquationComparison -> evalFast(spec.left, x, angleMode, params)
        is CompiledGraphSpec.DerivativeComparison -> evalFast(spec.original, x, angleMode, params)
        is CompiledGraphSpec.RegressionPlot -> evalFast(spec.curve, x, angleMode, params)
        is CompiledGraphSpec.ImplicitEquation -> Double.NaN
        is CompiledGraphSpec.MultiFunction -> evalFast(spec.functions.first(), x, angleMode, params)
        is CompiledGraphSpec.PolarCurve -> Double.NaN
        is CompiledGraphSpec.ParametricCurve -> Double.NaN
    }

    data class GraphTableRow(val x: Double, val y: Double, val dy: Double)

    fun buildValueTableRange(
        spec: CompiledGraphSpec,
        start: Double,
        end: Double,
        step: Double,
        angleMode: AngleMode = AngleMode.DEG,
        params: Map<String, Double> = emptyMap(),
        maxRows: Int = 200
    ): List<GraphTableRow> {
        val safeStep = abs(step).coerceAtLeast(1e-4)
        val lo = minOf(start, end)
        val hi = maxOf(start, end)
        val out = ArrayList<GraphTableRow>()
        val h = (safeStep * 1e-4).coerceIn(1e-7, 1e-3)
        var i = 0
        while (i < maxRows) {
            val xRaw = lo + i * safeStep
            if (xRaw > hi + safeStep * 1e-6) break
            val x = if (abs(xRaw) < 1e-11) 0.0 else xRaw
            val y = evalSpecY(spec, x, angleMode, params)
            val dy = if (y.isFinite()) {
                val yPlus = evalSpecY(spec, x + h, angleMode, params)
                val yMinus = evalSpecY(spec, x - h, angleMode, params)
                if (yPlus.isFinite() && yMinus.isFinite()) (yPlus - yMinus) / (2.0 * h) else Double.NaN
            } else {
                Double.NaN
            }
            out += GraphTableRow(x, y, dy)
            i++
        }
        return out
    }

    fun buildValueTable(
        spec: CompiledGraphSpec,
        centerX: Double,
        step: Double,
        halfCount: Int = 12,
        angleMode: AngleMode = AngleMode.DEG,
        params: Map<String, Double> = emptyMap()
    ): List<Pair<Double, Double>> {
        val safeStep = step.coerceAtLeast(0.1)
        val anchor = (centerX / safeStep).roundToLong() * safeStep
        return (-halfCount..halfCount).map { k ->
            val rawX = anchor + k * safeStep
            val cleanX = if (abs(rawX) < 1e-9) 0.0 else (rawX * 1000.0).roundToLong() / 1000.0
            val y = evalSpecY(spec, cleanX, angleMode, params)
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
        angleMode: AngleMode,
        params: Map<String, Double> = emptyMap(),
        decimalSeparator: Char = ','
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
                evalImplicitFast(spec.left, x, 0.0, angleMode, params = params) - evalImplicitFast(spec.right, x, 0.0, angleMode, params = params)
            }) { rx ->
                GraphKeyPoint(rx, 0.0, GraphKeyPointKind.ROOT, formatCoord(rx, 0.0, decimalSeparator))
            }
        }
        if (0.0 in xMin..xMax) {
            collect1D(yMin, yMax, { y ->
                evalImplicitFast(spec.left, 0.0, y, angleMode, params = params) - evalImplicitFast(spec.right, 0.0, y, angleMode, params = params)
            }) { ry ->
                GraphKeyPoint(0.0, ry, GraphKeyPointKind.Y_INTERCEPT, formatCoord(0.0, ry, decimalSeparator))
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

    fun formatCoord(x: Double, y: Double, decimalSeparator: Char = ','): String =
        "(${formatAxisNumber(x, decimalSeparator)}; ${formatAxisNumber(y, decimalSeparator)})"

    fun formatAxisNumber(v: Double, decimalSeparator: Char = ','): String {
        val clean = if (abs(v) < 1e-9) 0.0 else v
        val rounded = clean.roundToLong()
        if (abs(clean - rounded.toDouble()) < 1e-5) {
            return rounded.toString().replace('-', '−')
        }
        val formatted = NumericExpressionEngine.formatApproximation(clean, 2)
        return formatted.replace('.', decimalSeparator).replace('-', '−')
    }

    private fun Rational.toDoubleCheckedSafe(): Double = runCatching { toDoubleChecked() }.getOrElse { Double.NaN }
}
