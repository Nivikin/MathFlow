package com.mathflow.app.engine

import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.test.assertTrue

class GraphEngineTest {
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
