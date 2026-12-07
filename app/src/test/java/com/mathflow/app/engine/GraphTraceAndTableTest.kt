package com.mathflow.app.engine

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GraphTraceAndTableTest {
    @Test fun detectsRootsAndExtremaAndSnapsMagneticallyWithinThreshold() {
        val spec = GraphEngine.compile("x^2 - 4")
        assertNotNull(spec)
        val keyPoints = GraphEngine.findKeyPoints(spec, -5.0, 5.0, -6.0, 6.0, AngleMode.DEG)

        assertTrue(keyPoints.any { it.kind == GraphKeyPointKind.ROOT && abs(it.x - 2.0) < 0.05 })
        assertTrue(keyPoints.any { it.kind == GraphKeyPointKind.ROOT && abs(it.x + 2.0) < 0.05 })
        assertTrue(
            keyPoints.any { (it.kind == GraphKeyPointKind.MIN || it.kind == GraphKeyPointKind.Y_INTERCEPT) && abs(it.x) < 0.05 && abs(it.y + 4.0) < 0.05 },
            "Expected vertex minimum at (0; -4) in $keyPoints"
        )

        val sinSpec = GraphEngine.compile("sin(x)")
        assertNotNull(sinSpec)
        val sinKeys = GraphEngine.findKeyPoints(sinSpec, -180.0, 180.0, -2.0, 2.0, AngleMode.DEG)
        assertTrue(sinKeys.any { it.kind == GraphKeyPointKind.MAX && abs(it.x - 90.0) < 2.0 })
        assertTrue(sinKeys.any { it.kind == GraphKeyPointKind.MIN && abs(it.x + 90.0) < 2.0 })

        // Magnetic snap threshold: x = 2 on [-5, 5] across 1000px sits at 700px
        val snapped = GraphEngine.findMagneticSnapPoint(
            pointerPxX = 710f,
            xMin = -5.0,
            xMax = 5.0,
            canvasWidthPx = 1000f,
            snapThresholdPx = 16f,
            candidates = keyPoints
        )
        assertNotNull(snapped)
        assertTrue(abs(snapped.x - 2.0) < 0.05)

        val missed = GraphEngine.findMagneticSnapPoint(
            pointerPxX = 650f,
            xMin = -5.0,
            xMax = 5.0,
            canvasWidthPx = 1000f,
            snapThresholdPx = 16f,
            candidates = keyPoints
        )
        assertNull(missed)
    }

    @Test fun buildsValueTableAndMarksPolesOrOutOfDomainAsNonFinite() {
        val recipSpec = GraphEngine.compile("1/x")!!
        val recipTable = GraphEngine.buildValueTable(recipSpec, centerX = 0.0, step = 1.0, halfCount = 2)
        assertEquals(5, recipTable.size)
        val atZero = recipTable.first { abs(it.first) < 1e-6 }
        assertTrue(!atZero.second.isFinite(), "1/x at x=0 must be non-finite so table shows '—'")
        val atTwo = recipTable.first { abs(it.first - 2.0) < 1e-6 }
        assertEquals(0.5, atTwo.second, 1e-9)

        val logSpec = GraphEngine.compile("ln(x)")!!
        val logTable = GraphEngine.buildValueTable(logSpec, centerX = 0.0, step = 0.5, halfCount = 2)
        val negRow = logTable.first { it.first < 0.0 }
        assertTrue(!negRow.second.isFinite())
    }
}
