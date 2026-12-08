package com.mathflow.app.engine

import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Preprocessed CoMER input: 1×1×256×width tensor plus the 256×width padding mask. */
data class ComerInput(
    val pixels: FloatArray,
    val mask: BooleanArray,
    val height: Int,
    val width: Int,
    val contentWidth: Int,
    val contentHeight: Int
)

/**
 * Converts a camera/scanner [GrayImage] into the exact input layout used by CoMER/ink-on:
 * white ink on a black canvas, content scaled to 128 px height, canvas height 256 px,
 * width aligned to 64 px, and mask = 1 for everything outside the content rectangle.
 *
 * The source photo is first normalised with [ImagePreprocessor] (illumination, skew,
 * adaptive binarization), then cropped to the ink bounding box with a small margin.
 */
object ComerPreprocessor {

    const val MODEL_HEIGHT = 256
    const val TARGET_CONTENT_HEIGHT = 128
    const val MAX_WIDTH = 1024
    const val MIN_WIDTH = 128
    const val WIDTH_ALIGN = 64
    const val PADDING = 16

    fun prepare(image: GrayImage): ComerInput? {
        val prepared = ImagePreprocessor.preprocessForOcr(image, binarize = true)
        val bounds = inkBounds(prepared) ?: return null
        if (bounds.right - bounds.left < 2 || bounds.bottom - bounds.top < 2) return null

        // Exactly match ink-on preprocessing: the source canvas is the ink bounding box
        // expanded by 16 px on every side (clamped to the image), then scaled so its height
        // is at most 128 px and its width at most 1024 px.
        val cropLeft = (bounds.left - PADDING).coerceAtLeast(0)
        val cropTop = (bounds.top - PADDING).coerceAtLeast(0)
        val cropRight = (bounds.right + PADDING).coerceAtMost(prepared.width)
        val cropBottom = (bounds.bottom + PADDING).coerceAtMost(prepared.height)
        val cropWidth = (cropRight - cropLeft).coerceAtLeast(1)
        val cropHeight = (cropBottom - cropTop).coerceAtLeast(1)

        val scale = min(
            TARGET_CONTENT_HEIGHT.toDouble() / cropHeight,
            MAX_WIDTH.toDouble() / cropWidth
        )
        val contentWidth = (cropWidth * scale).roundToInt().coerceIn(1, MAX_WIDTH)
        val contentHeight = (cropHeight * scale).roundToInt()
            .coerceIn(1, TARGET_CONTENT_HEIGHT)

        // ink-on adds another 16 px of horizontal headroom before aligning to 64 px.
        val canvasWidth = min(
            MAX_WIDTH,
            max(
                MIN_WIDTH,
                ((contentWidth + PADDING + WIDTH_ALIGN - 1) / WIDTH_ALIGN) * WIDTH_ALIGN
            )
        )

        val pixels = FloatArray(canvasWidth * MODEL_HEIGHT)
        val downsampleStep = if (scale < 0.65) (0.5 / scale).coerceAtMost(2.5) else 0.0
        for (y in 0 until contentHeight) {
            val sourceY = cropTop + (y / scale)
            val row = y * canvasWidth
            for (x in 0 until contentWidth) {
                val sourceX = cropLeft + (x / scale)
                var gray = sampleBilinear(prepared, sourceX, sourceY)
                // При сильном уменьшении фото тонкие штрихи (черта дроби, минус, индексы)
                // размываются билинейной фильтрацией; лёгкий min-сэмплинг сохраняет их контраст для CoMER.
                if (downsampleStep > 0.0 && gray > 40) {
                    val g1 = sampleBilinear(prepared, sourceX - downsampleStep, sourceY)
                    val g2 = sampleBilinear(prepared, sourceX + downsampleStep, sourceY)
                    val g3 = sampleBilinear(prepared, sourceX, sourceY - downsampleStep)
                    val g4 = sampleBilinear(prepared, sourceX, sourceY + downsampleStep)
                    val darkest = min(min(g1, g2), min(g3, g4))
                    if (darkest < gray) {
                        gray = ((gray + darkest * 2) / 3)
                    }
                }
                // prepared image: dark ink on white paper -> model: white ink on black canvas
                val rawInk = ((255 - gray).coerceIn(0, 255)) / 255.0f
                pixels[row + x] = if (rawInk > 0.06f) min(1.0f, sqrt(rawInk)) else 0.0f
            }
        }

        // CoMER uses 1 for padded positions (outside the content rectangle).
        val mask = BooleanArray(pixels.size) { true }
        for (y in 0 until contentHeight) {
            val row = y * canvasWidth
            for (x in 0 until contentWidth) {
                mask[row + x] = false
            }
        }

        return ComerInput(
            pixels = pixels,
            mask = mask,
            height = MODEL_HEIGHT,
            width = canvasWidth,
            contentWidth = contentWidth,
            contentHeight = contentHeight
        )
    }

    private data class Bounds(val left: Int, val top: Int, val right: Int, val bottom: Int)

    private fun inkBounds(image: GrayImage): Bounds? {
        // Фильтруем случайные тёмные шумовые точки и тени по краям через связные компоненты
        val components = MathStructureDetector.extractComponents(image)
        if (components.isNotEmpty()) {
            val union = components.map { it.rect }.reduce(IntRect::union)
            return Bounds(union.left, union.top, union.right, union.bottom)
        }
        var left = image.width
        var top = image.height
        var right = -1
        var bottom = -1
        for (y in 0 until image.height) {
            val row = y * image.width
            for (x in 0 until image.width) {
                if (image.pixels[row + x] < INK_THRESHOLD) {
                    if (x < left) left = x
                    if (x > right) right = x
                    if (y < top) top = y
                    if (y > bottom) bottom = y
                }
            }
        }
        if (right < left || bottom < top) return null
        return Bounds(left, top, right + 1, bottom + 1)
    }

    private fun sampleBilinear(image: GrayImage, x: Double, y: Double): Int {
        val x0 = floor(x).toInt().coerceIn(0, image.width - 1)
        val y0 = floor(y).toInt().coerceIn(0, image.height - 1)
        val x1 = (x0 + 1).coerceAtMost(image.width - 1)
        val y1 = (y0 + 1).coerceAtMost(image.height - 1)
        val fx = (x - x0).coerceIn(0.0, 1.0)
        val fy = (y - y0).coerceIn(0.0, 1.0)
        val top = image.get(x0, y0) * (1.0 - fx) + image.get(x1, y0) * fx
        val bottom = image.get(x0, y1) * (1.0 - fx) + image.get(x1, y1) * fx
        return (top * (1.0 - fy) + bottom * fy).roundToInt().coerceIn(0, 255)
    }

    private const val INK_THRESHOLD = 128
}
