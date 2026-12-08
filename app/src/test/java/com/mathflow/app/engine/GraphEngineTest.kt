package com.mathflow.app.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class GraphEngineTest {
    @Test
    fun multiGraphCompilesSeveralFunctions() {
        val spec = GraphEngine.compile("sin(x); x^2")
        val multi = assertIs<CompiledGraphSpec.MultiFunction>(spec)
        assertEquals(2, multi.functions.size)
        assertEquals(2, multi.labels.size)
        val y = GraphEngine.evalSpecY(multi, 0.5, AngleMode.DEG)
        assertEquals(GraphEngine.evalSpecY(GraphEngine.compile("sin(x)")!!, 0.5, AngleMode.DEG), y, 1e-9)
    }

    @Test
    fun multiGraphKeyPointsComeFromAllCurves() {
        val spec = assertIs<CompiledGraphSpec.MultiFunction>(GraphEngine.compile("sin(x); x"))
        val points = GraphEngine.findKeyPoints(spec, -0.5, 2 * PI + 0.5, -2.0, 2.0, AngleMode.RAD)
        val xs = points.map { it.x }
        assertTrue(xs.any { abs(it) < 0.1 }, "корень x в окрестности нуля")
        assertTrue(xs.any { abs(it - PI) < 0.05 }, "корень sin(x) около pi")
    }

    @Test
    fun singleExpressionDoesNotBecomeMultiGraph() {
        val spec = GraphEngine.compile("sin(x)")
        assertTrue(spec !is CompiledGraphSpec.MultiFunction)
        val twoSemicolons = GraphEngine.compile("sin(x); ; x^2")
        if (twoSemicolons is CompiledGraphSpec.MultiFunction) {
            assertEquals(2, twoSemicolons.functions.size)
        }
    }

    @Test
    fun polarCurveCompilesFromREquals() {
        val spec = assertIs<CompiledGraphSpec.PolarCurve>(GraphEngine.compile("r = 1 + cos(θ)"))
        assertEquals("θ", spec.polarVariable)
        assertEquals(2.0, GraphEngine.evalWithParameter(spec.rExpression, 0.0, spec.polarVariable, AngleMode.RAD), 1e-9)
        assertEquals(0.0, GraphEngine.evalWithParameter(spec.rExpression, PI, spec.polarVariable, AngleMode.RAD), 1e-9)
    }

    @Test
    fun thetaExpressionWithoutEqualsIsPolar() {
        assertIs<CompiledGraphSpec.PolarCurve>(GraphEngine.compile("sin(θ)"))
        assertIs<CompiledGraphSpec.PolarCurve>(GraphEngine.compile("2 + 3cos(θ)"))
        val plain = GraphEngine.compile("sin(x)")
        assertTrue(plain !is CompiledGraphSpec.PolarCurve)
    }

    @Test
    fun parametricCurveCompilesFromXY() {
        val spec = assertIs<CompiledGraphSpec.ParametricCurve>(GraphEngine.compile("x = cos(t); y = sin(t)"))
        assertEquals("t", spec.parameter)
        assertEquals(1.0, GraphEngine.evalWithParameter(spec.xExpression, 0.0, "t", AngleMode.RAD), 1e-9)
        assertEquals(0.0, GraphEngine.evalWithParameter(spec.yExpression, 0.0, "t", AngleMode.RAD), 1e-9)
        assertEquals(0.0, GraphEngine.evalWithParameter(spec.xExpression, PI / 2, "t", AngleMode.RAD), 1e-9)
        assertEquals(1.0, GraphEngine.evalWithParameter(spec.yExpression, PI / 2, "t", AngleMode.RAD), 1e-9)
    }

    @Test
    fun parametricAndPolarKeyPointsHitAxes() {
        val param = assertIs<CompiledGraphSpec.ParametricCurve>(GraphEngine.compile("x = cos(t); y = sin(t)"))
        val pts = GraphEngine.findKeyPoints(param, -2.0, 2.0, -2.0, 2.0, AngleMode.RAD)
        assertTrue(pts.any { abs(it.x - 1.0) < 1e-6 && abs(it.y) < 1e-6 }, "точка (1, 0) при t = 0")
        assertTrue(pts.any { abs(it.x) < 1e-6 && abs(it.y - 1.0) < 1e-6 }, "точка (0, 1) при t = π/2")
        val polar = assertIs<CompiledGraphSpec.PolarCurve>(GraphEngine.compile("r = cos(θ)"))
        val ppts = GraphEngine.findKeyPoints(polar, -2.0, 2.0, -2.0, 2.0, AngleMode.RAD)
        assertTrue(ppts.any { abs(it.x) < 1e-6 && abs(it.y) < 1e-6 }, "полюс для r = cos(θ)")
    }

    @Test
    fun semicolonWithEquationFallsBackToRegularCompile() {
        val implicit = GraphEngine.compile("x = y^2")
        assertTrue(implicit is CompiledGraphSpec.ImplicitEquation)
        val mixed = GraphEngine.compile("sin(x); f(x) = x")
        assertTrue(mixed !is CompiledGraphSpec.MultiFunction)
    }

    @Test
    fun marchingSquaresGeneratesSidewaysParabolaSegmentsForXEqualsYSquared() {
        val spec = GraphEngine.compile("x = y^2")
        val implicit = assertIs<CompiledGraphSpec.ImplicitEquation>(spec)
        val segments = GraphEngine.traceImplicitSegments(
            spec = implicit,
            xMin = -1.0,
            xMax = 6.0,
            yMin = -3.5,
            yMax = 3.5
        )
        assertTrue(segments.isNotEmpty())
        assertTrue(hasSegmentNearPoint(segments, 4.0, 2.0, tolerance = 0.12))
        assertTrue(hasSegmentNearPoint(segments, 4.0, -2.0, tolerance = 0.12))
    }

    @Test
    fun marchingSquaresGeneratesCircleSegmentsForXSquaredPlusYSquaredEqualsNine() {
        val spec = GraphEngine.compile("x^2 + y^2 = 9")
        val implicit = assertIs<CompiledGraphSpec.ImplicitEquation>(spec)
        val segments = GraphEngine.traceImplicitSegments(
            spec = implicit,
            xMin = -4.0,
            xMax = 4.0,
            yMin = -4.0,
            yMax = 4.0
        )
        assertTrue(segments.isNotEmpty())
        assertTrue(hasSegmentNearPoint(segments, 3.0, 0.0, tolerance = 0.12))
        assertTrue(hasSegmentNearPoint(segments, 0.0, 3.0, tolerance = 0.12))

        val points = GraphEngine.findKeyPoints(implicit, -4.0, 4.0, -4.0, 4.0, AngleMode.RAD)
        assertTrue(points.any { kotlin.math.abs(it.x - 3.0) < 0.02 && kotlin.math.abs(it.y) < 0.02 })
        assertTrue(points.any { kotlin.math.abs(it.y - 3.0) < 0.02 && kotlin.math.abs(it.x) < 0.02 })
    }

    private fun hasSegmentNearPoint(segments: List<GraphSegment>, px: Double, py: Double, tolerance: Double): Boolean =
        segments.any { seg ->
            pointToSegmentDistance(px, py, seg.x1, seg.y1, seg.x2, seg.y2) <= tolerance
        }

    private fun pointToSegmentDistance(
        px: Double,
        py: Double,
        x1: Double,
        y1: Double,
        x2: Double,
        y2: Double
    ): Double {
        val vx = x2 - x1
        val vy = y2 - y1
        val lenSq = vx * vx + vy * vy
        if (lenSq < 1e-18) return hypot(px - x1, py - y1)
        val t = (((px - x1) * vx + (py - y1) * vy) / lenSq).coerceIn(0.0, 1.0)
        return hypot(px - (x1 + t * vx), py - (y1 + t * vy))
    }
}
