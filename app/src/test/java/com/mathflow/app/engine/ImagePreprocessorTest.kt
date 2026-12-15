package com.mathflow.app.engine

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ImagePreprocessorTest {

    @Test
    fun grayscaleConvertsRgbUsingBt601Luminance() {
        val red = 0xFFFF0000.toInt()
        val green = 0xFF00FF00.toInt()
        val blue = 0xFF0000FF.toInt()
        val white = 0xFFFFFFFF.toInt()
        val gray = ImagePreprocessor.toGrayscale(intArrayOf(red, green, blue, white), 2, 2)
        assertTrue(gray.get(0, 0) in 70..82, "red luminance ~76")
        assertTrue(gray.get(1, 0) in 145..155, "green luminance ~150")
        assertTrue(gray.get(0, 1) in 25..34, "blue luminance ~29")
        assertTrue(gray.get(1, 1) >= 254, "white luminance ~255")
    }

    @Test
    fun otsuThresholdSeparatesBimodalTextAndPaper() {
        val w = 40
        val h = 40
        val pixels = IntArray(w * h) { i -> if (i % 5 == 0) 30 else 230 }
        val threshold = ImagePreprocessor.computeOtsuThreshold(GrayImage(w, h, pixels))
        assertTrue(threshold in 31..229, "Otsu threshold=$threshold should fall strictly between dark and light peaks")
    }

    @Test
    fun adaptiveBinarizeSurvivesStrongNotebookShadowGradient() {
        val w = 80
        val h = 40
        // Left half bright (235), right half shadowed (120), with dark horizontal text stroke across both
        val pixels = IntArray(w * h) { idx ->
            val x = idx % w
            val y = idx / w
            val bg = if (x < 40) 235 else 120
            val isInk = y in 18..21 && x in 10..70
            if (isInk) bg - 85 else bg
        }
        val bin = ImagePreprocessor.adaptiveBinarize(GrayImage(w, h, pixels), windowRadius = 10, k = 0.14)
        // Ink pixels in both bright and shadowed halves must be black (0)
        assertEquals(0, bin.get(20, 19))
        assertEquals(0, bin.get(60, 19))
        // Background pixels in both halves must be white (255)
        assertEquals(255, bin.get(20, 5))
        assertEquals(255, bin.get(60, 5))
    }

    @Test
    fun darkBackgroundIsInvertedAutomatically() {
        val w = 32
        val h = 32
        // Blackboard / dark screen (bg=20) with bright white stroke (240)
        val pixels = IntArray(w * h) { idx ->
            val x = idx % w
            val y = idx / w
            if (y in 14..17 && x in 8..24) 240 else 20
        }
        val normalized = ImagePreprocessor.invertIfDarkBackground(GrayImage(w, h, pixels))
        assertTrue(normalized.get(0, 0) > 220, "background should become light")
        assertTrue(normalized.get(16, 15) < 30, "ink should become dark")
    }

    @Test
    fun skewEstimationDetectsTiltedTextLine() {
        val w = 140
        val h = 80
        val base = IntArray(w * h) { idx ->
            val x = idx % w
            val y = idx / w
            if ((y in 28..31 || y in 46..49) && x in 20..120) 25 else 240
        }
        val tilted = ImagePreprocessor.rotate(GrayImage(w, h, base), degrees = 5.0, fillValue = 240)
        val estimated = ImagePreprocessor.estimateSkewDegrees(tilted, maxDegrees = 8.0, stepDegrees = 0.5)
        assertTrue(abs(estimated - 5.0) <= 1.5, "Expected skew near +5 deg, got $estimated")
    }

    @Test
    fun perspectiveTransformMapsCornersToRectangle() {
        val w = 60
        val h = 60
        val pixels = IntArray(w * h) { idx ->
            val x = idx % w
            val y = idx / w
            if (x in 15..45 && y in 15..45) 30 else 240
        }
        val src = GrayImage(w, h, pixels)
        val corners = listOf(
            ImagePoint(15f, 15f),
            ImagePoint(45f, 15f),
            ImagePoint(45f, 45f),
            ImagePoint(15f, 45f)
        )
        val warped = ImagePreprocessor.perspectiveTransform(src, corners, outWidth = 30, outHeight = 30)
        assertEquals(30, warped.width)
        assertEquals(30, warped.height)
        assertTrue(warped.get(15, 15) < 60, "Center of cropped dark square should stay dark")
    }

    @Test
    fun fullPreprocessPipelineProducesValidGrayscaleImage() {
        val w = 64
        val h = 48
        val pixels = IntArray(w * h) { idx ->
            val x = idx % w
            val y = idx / w
            if (y in 22..25 && x in 12..52) 40 else 220
        }
        val processed = ImagePreprocessor.preprocessForOcr(GrayImage(w, h, pixels), binarize = true)
        assertEquals(w, processed.width)
        assertEquals(h, processed.height)
        assertTrue(processed.pixels.all { it == 0 || it == 255 })
    }

    @Test
    fun extractConnectedComponentsFindsSeparateInkBlobs() {
        val w = 40
        val h = 20
        val pixels = IntArray(w * h) { 255 }
        for (y in 4..10) {
            for (x in 3..8) pixels[y * w + x] = 0
            for (x in 22..29) pixels[y * w + x] = 0
        }
        val components = ImagePreprocessor.extractConnectedComponents(GrayImage(w, h, pixels))
        assertEquals(2, components.size)
        val sorted = components.sortedBy { it.rect.left }
        assertEquals(3, sorted[0].rect.left)
        assertEquals(9, sorted[0].rect.right)
        assertEquals(22, sorted[1].rect.left)
        assertEquals(30, sorted[1].rect.right)
    }
}
