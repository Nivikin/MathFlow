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

    fun prepare(
        image: GrayImage,
        noiseFloor: Float = 0.36f,
        focusCenterLine: Boolean = true
    ): ComerInput? {
        // Use grayscale illumination-flattened + moiré-descreened pipeline (binarize = false)
        // so subtle monitor pixel grids and paper shadows don't explode into hard binary speckles.
        val prepared = ImagePreprocessor.preprocessForOcr(image, binarize = false)
        val w = prepared.width
        val h = prepared.height

        // Estimate paper/screen background (85th percentile) and ink darkness (2nd percentile)
        val hist = IntArray(256)
        for (p in prepared.pixels) hist[p.coerceIn(0, 255)]++
        val total = prepared.pixels.size
        val darkTarget = (total * 0.02).toInt().coerceAtLeast(1)
        val bgTarget = (total * 0.85).toInt().coerceAtLeast(1)
        var acc = 0
        var darkVal = 0
        var bgVal = 255
        var gotDark = false
        for (i in 0..255) {
            acc += hist[i]
            if (!gotDark && acc >= darkTarget) {
                darkVal = i
                gotDark = true
            }
            if (acc >= bgTarget) {
                bgVal = i
                break
            }
        }
        val contrastSpan = max(30.0f, (bgVal - darkVal).toFloat())
        val clampedFloor = noiseFloor.coerceIn(0.20f, 0.65f)
        val invActiveRange = 1.0f / (1.0f - clampedFloor)

        // Build clean anti-aliased soft-ink image (0 = background, 255 = crisp dark ink)
        val softInk = IntArray(total)
        val borderMargin = if (w > 24 && h > 24) 3 else 0
        for (y in borderMargin until (h - borderMargin)) {
            val rowOff = y * w
            for (x in borderMargin until (w - borderMargin)) {
                val raw = ((bgVal - prepared.pixels[rowOff + x]) / contrastSpan).coerceIn(0f, 1f)
                if (raw > clampedFloor) {
                    val clean = ((raw - clampedFloor) * invActiveRange).coerceIn(0f, 1f)
                    softInk[rowOff + x] = (clean * 255.0f).roundToInt().coerceIn(0, 255)
                }
            }
        }

        // Convert to dark-on-white GrayImage for inkBounds & component noise filtering
        val cleanWhiteBg = GrayImage(w, h, IntArray(total) { 255 - softInk[it] })
        val bounds = inkBounds(cleanWhiteBg, focusCenterLine = focusCenterLine) ?: return null
        if (bounds.right - bounds.left < 2 || bounds.bottom - bounds.top < 2) return null

        // Exactly match ink-on preprocessing: the source canvas is the ink bounding box
        // expanded by 12..16 px on every side (clamped to the image), then scaled so its height
        // is at most 128 px and its width at most 1024 px.
        val cropLeft = (bounds.left - PADDING).coerceAtLeast(0)
        val cropTop = (bounds.top - PADDING).coerceAtLeast(0)
        val cropRight = (bounds.right + PADDING).coerceAtMost(w)
        val cropBottom = (bounds.bottom + PADDING).coerceAtMost(h)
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
        // Preserve tiny isotropic dots (\cdot) instead of smearing them horizontally into '-' strokes
        val downsampleStep = if (scale < 0.60) (0.35 / scale).coerceAtMost(1.4) else 0.0
        for (y in 0 until contentHeight) {
            val sourceY = cropTop + (y / scale)
            val row = y * canvasWidth
            for (x in 0 until contentWidth) {
                val sourceX = cropLeft + (x / scale)
                var gray = sampleBilinear(cleanWhiteBg, sourceX, sourceY)
                if (downsampleStep > 0.0 && gray > 40) {
                    val g1 = sampleBilinear(cleanWhiteBg, sourceX - downsampleStep, sourceY)
                    val g2 = sampleBilinear(cleanWhiteBg, sourceX + downsampleStep, sourceY)
                    val g3 = sampleBilinear(cleanWhiteBg, sourceX, sourceY - downsampleStep)
                    val g4 = sampleBilinear(cleanWhiteBg, sourceX, sourceY + downsampleStep)
                    val darkest = min(min(g1, g2), min(g3, g4))
                    if (darkest < gray) {
                        gray = ((gray * 2 + darkest) / 3)
                    }
                }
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

    /**
     * Direct CROHME-native rasterizer for user finger/stylus strokes drawn on screen.
     * Bypasses camera binarization completely — produces clean anti-aliased white ink
     * on a black 256×W canvas matching the exact training domain of CoMER (`ink-on`).
     */
    fun fromStrokes(strokes: List<List<Pair<Float, Float>>>): ComerInput? {
        val nonEmpty = strokes.filter { it.isNotEmpty() }
        if (nonEmpty.isEmpty()) return null
        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        for (stroke in nonEmpty) {
            for ((x, y) in stroke) {
                if (x < minX) minX = x
                if (y < minY) minY = y
                if (x > maxX) maxX = x
                if (y > maxY) maxY = y
            }
        }
        val rawW = (maxX - minX).coerceAtLeast(12f)
        val rawH = (maxY - minY).coerceAtLeast(12f)
        val margin = max(12f, min(rawW, rawH) * 0.14f)
        val srcLeft = minX - margin
        val srcTop = minY - margin
        val srcW = rawW + margin * 2f
        val srcH = rawH + margin * 2f

        val scale = min(
            TARGET_CONTENT_HEIGHT.toDouble() / srcH.toDouble(),
            MAX_WIDTH.toDouble() / srcW.toDouble()
        )
        val contentWidth = (srcW * scale).roundToInt().coerceIn(24, MAX_WIDTH)
        val contentHeight = (srcH * scale).roundToInt().coerceIn(24, TARGET_CONTENT_HEIGHT)
        val canvasWidth = min(
            MAX_WIDTH,
            max(
                MIN_WIDTH,
                ((contentWidth + PADDING + WIDTH_ALIGN - 1) / WIDTH_ALIGN) * WIDTH_ALIGN
            )
        )

        val pixels = FloatArray(canvasWidth * MODEL_HEIGHT)
        val strokeRadius = (contentHeight / 42.0f).coerceIn(1.75f, 3.0f)

        fun splat(cx: Float, cy: Float) {
            val rCeil = (strokeRadius + 1.0f).toInt()
            val x0 = (floor(cx.toDouble()).toInt() - rCeil).coerceAtLeast(0)
            val x1 = (floor(cx.toDouble()).toInt() + rCeil).coerceAtMost(contentWidth - 1)
            val y0 = (floor(cy.toDouble()).toInt() - rCeil).coerceAtLeast(0)
            val y1 = (floor(cy.toDouble()).toInt() + rCeil).coerceAtMost(contentHeight - 1)
            for (py in y0..y1) {
                val dy = py + 0.5f - cy
                val rowOff = py * canvasWidth
                for (px in x0..x1) {
                    val dx = px + 0.5f - cx
                    val dist = sqrt(dx * dx + dy * dy)
                    if (dist <= strokeRadius + 0.85f) {
                        val alpha = ((strokeRadius + 0.85f - dist) / 1.15f).coerceIn(0f, 1f)
                        if (alpha > pixels[rowOff + px]) {
                            pixels[rowOff + px] = alpha
                        }
                    }
                }
            }
        }

        for (stroke in nonEmpty) {
            if (stroke.size == 1) {
                val (x, y) = stroke[0]
                splat(((x - srcLeft) * scale).toFloat(), ((y - srcTop) * scale).toFloat())
                continue
            }
            for (i in 0 until stroke.lastIndex) {
                val x0 = ((stroke[i].first - srcLeft) * scale).toFloat()
                val y0 = ((stroke[i].second - srcTop) * scale).toFloat()
                val x1 = ((stroke[i + 1].first - srcLeft) * scale).toFloat()
                val y1 = ((stroke[i + 1].second - srcTop) * scale).toFloat()
                val dist = sqrt((x1 - x0) * (x1 - x0) + (y1 - y0) * (y1 - y0))
                val steps = max(1, (dist / 0.85f).roundToInt())
                for (s in 0..steps) {
                    val t = s.toFloat() / steps.toFloat()
                    splat(x0 + (x1 - x0) * t, y0 + (y1 - y0) * t)
                }
            }
        }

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

    private fun inkBounds(image: GrayImage, focusCenterLine: Boolean = true): Bounds? {
        // Фильтруем случайные тёмные шумовые точки, обрезанные соседние строки и тени по краям
        val allComponents = ImagePreprocessor.extractConnectedComponents(image)
        if (allComponents.isNotEmpty()) {
            val w = image.width
            val h = image.height
            val interior = allComponents.filter { c ->
                val r = c.rect
                val touchesBorder = r.left <= 3 || r.top <= 3 || r.right >= w - 3 || r.bottom >= h - 3
                !touchesBorder
            }
            val pool = if (interior.isNotEmpty()) interior else allComponents

            val selected = if (focusCenterLine && pool.size >= 2) {
                selectCentralFormulaBand(pool, h)
            } else {
                pool
            }
            val union = selected.map { it.rect }.reduce(IntRect::union)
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

    /**
     * Groups ink components into vertically separated bands (preserving stacked fractions,
     * roots, and superscripts inside the same band) and picks the dominant formula band
     * closest to the vertical center of the scan window so stray adjacent textbook lines
     * never shrink or corrupt the recognized formula.
     */
    private fun selectCentralFormulaBand(components: List<InkComponent>, imageHeight: Int): List<InkComponent> {
        val heights = components.map { it.rect.height }.sorted()
        val medianH = heights[heights.size / 2].coerceAtLeast(8)
        // Generous merge gap keeps numerators, fraction bars, denominators, and exponents together
        val mergeGapY = max(14, (medianH * 0.72f).roundToInt())

        val sortedByTop = components.sortedBy { it.rect.top }
        val bands = ArrayList<MutableList<InkComponent>>()
        val bandTops = ArrayList<Int>()
        val bandBottoms = ArrayList<Int>()

        for (comp in sortedByTop) {
            if (bands.isEmpty()) {
                bands += mutableListOf(comp)
                bandTops += comp.rect.top
                bandBottoms += comp.rect.bottom
            } else {
                val lastIdx = bands.lastIndex
                if (comp.rect.top <= bandBottoms[lastIdx] + mergeGapY) {
                    bands[lastIdx] += comp
                    if (comp.rect.top < bandTops[lastIdx]) bandTops[lastIdx] = comp.rect.top
                    if (comp.rect.bottom > bandBottoms[lastIdx]) bandBottoms[lastIdx] = comp.rect.bottom
                } else {
                    bands += mutableListOf(comp)
                    bandTops += comp.rect.top
                    bandBottoms += comp.rect.bottom
                }
            }
        }
        if (bands.size <= 1) return components

        val centerY = imageHeight * 0.5f
        val maxInk = bands.maxOf { b -> b.sumOf { it.pixelCount } }.coerceAtLeast(1)
        var bestIdx = 0
        var bestScore = Float.NEGATIVE_INFINITY
        for (i in bands.indices) {
            val inkRatio = bands[i].sumOf { it.pixelCount }.toFloat() / maxInk.toFloat()
            val bandCenter = (bandTops[i] + bandBottoms[i]) * 0.5f
            val distNorm = kotlin.math.abs(bandCenter - centerY) / (imageHeight * 0.5f).coerceAtLeast(1f)
            // Favor bands near the scan reticle center with substantial ink mass
            val score = (1.0f - distNorm) * 1.45f + inkRatio * 0.85f
            if (score > bestScore) {
                bestScore = score
                bestIdx = i
            }
        }
        return bands[bestIdx]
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
