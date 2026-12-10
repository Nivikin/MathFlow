package com.mathflow.app.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Surface3DEngineTest {

    @Test
    fun trigSurfacesRenderFullAmplitudeInDefaultRadMode() {
        val wave = Surface3DEngine.sampleSurface("sin(sqrt(x^2 + y^2))", bound = 5.0)
        assertTrue("Wave amplitude must span full [-1, 1], got [${wave.zMin}; ${wave.zMax}]", wave.zMax - wave.zMin > 1.7)

        val hills = Surface3DEngine.sampleSurface("cos(x) * sin(y)", bound = 5.0)
        assertTrue("Hills amplitude must span full [-1, 1], got [${hills.zMin}; ${hills.zMax}]", hills.zMax - hills.zMin > 1.7)
    }

    @Test
    fun normalizesRussianCommasUnicodeMinusAndFunctionPrefixes() {
        val g1 = Surface3DEngine.sampleSurface("f(x, y) = 0,5 * x² − 0,25 * y²", bound = 4.0)
        assertTrue(g1.zMax > g1.zMin)

        val g2 = Surface3DEngine.sampleSurface("z(x, y) = √(16 − x² − y²)", bound = 5.0)
        assertTrue(g2.zMax > 3.5)
        assertTrue(g2.zMin >= -0.01)
    }

    @Test
    fun oddFractionalPowerOfNegativeBaseEvaluatesRealSurface() {
        val grid = Surface3DEngine.sampleSurface("(x - y)^(1/3)", bound = 5.0)
        // Must have both negative and positive z values symmetrically
        assertTrue("Expected negative z values for (x-y)^(1/3), zMin=${grid.zMin}", grid.zMin < -1.5)
        assertTrue("Expected positive z values for (x-y)^(1/3), zMax=${grid.zMax}", grid.zMax > 1.5)
    }

    @Test
    fun asymptotesAndPolesCullDiscontinuousQuadsWithoutCrushingRelief() {
        val scratch = Surface3DRenderScratch(maxN = 32)
        val grid = Surface3DEngine.sampleSurface("1 / (x - y)", bound = 5.0, gridSize = 24)
        val totalPossibleQuads = (grid.n - 1) * (grid.n - 1)
        val drawn = Surface3DEngine.projectAndSort(grid, -38f, 28f, 1f, 800f, 800f, scratch)
        assertTrue("Expected discontinuous quads across x=y to be culled (drawn=$drawn / $totalPossibleQuads)", drawn in 100 until totalPossibleQuads)
    }

    @Test
    fun detectsFreeParametersAndAppliesOverrides() {
        val g1 = Surface3DEngine.sampleSurface("a * x^2 + b * y", bound = 3.0, params = mapOf("a" to 1.0, "b" to 0.0))
        assertEquals(listOf("a", "b"), g1.detectedParams)
        val g2 = Surface3DEngine.sampleSurface("a * x^2 + b * y", bound = 3.0, params = mapOf("a" to 3.0, "b" to 0.0))
        assertTrue("Changing parameter a from 1 to 3 must triple zMax", g2.zMax > g1.zMax * 2.5)
    }

    @Test
    fun projectAndSortProducesMonotonicBackToFrontOrderAndValidLighting() {
        val scratch = Surface3DRenderScratch(maxN = 32)
        val grid = Surface3DEngine.sampleSurface("3 * exp(-(x^2 + y^2) / 6)", bound = 5.0, gridSize = 24)
        val count = Surface3DEngine.projectAndSort(grid, -38f, 28f, 1f, 800f, 800f, scratch)
        assertTrue(count > 400)
        for (k in 0 until count - 1) {
            val d0 = scratch.quadDepth[scratch.quadOrder[k]]
            val d1 = scratch.quadDepth[scratch.quadOrder[k + 1]]
            assertTrue("Depth sort violated at $k: $d0 > $d1", d0 <= d1 + 1e-5f)
            val shade = scratch.quadShade[scratch.quadOrder[k]]
            assertTrue("Shade out of bounds: $shade", shade in 0.45f..1.05f)
        }

        // Marching Squares contour segments at mid-height z = 1.5
        val segs = Surface3DEngine.extractContourSegments(grid, 1.5, scratch)
        assertTrue("Expected closed circular contour segments on Gaussian at z=1.5, got $segs", segs >= 16)
    }
}
