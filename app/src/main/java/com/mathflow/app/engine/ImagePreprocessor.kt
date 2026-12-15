package com.mathflow.app.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

data class GrayImage(
    val width: Int,
    val height: Int,
    val pixels: IntArray
) {
    init {
        require(width > 0 && height > 0) { "Image dimensions must be positive: ${width}x${height}" }
        require(pixels.size == width * height) { "Pixel array size ${pixels.size} != ${width * height}" }
    }

    fun get(x: Int, y: Int): Int = pixels[y * width + x]

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is GrayImage) return false
        return width == other.width && height == other.height && pixels.contentEquals(other.pixels)
    }

    override fun hashCode(): Int {
        var result = width
        result = 31 * result + height
        result = 31 * result + pixels.contentHashCode()
        return result
    }
}

data class ImagePoint(val x: Float, val y: Float)

/**
 * 100% офлайн-предобработка изображений математических формул (чистый Kotlin, без Android-зависимостей):
 * оттенки серого, автоинверсия тёмных экранов/досок, выравнивание освещённости (тени тетради),
 * оценка и коррекция наклона (deskew), проективное выравнивание перспективы и адаптивная бинаризация.
 */
object ImagePreprocessor {

    fun toGrayscale(argb: IntArray, width: Int, height: Int): GrayImage {
        require(argb.size == width * height) { "ARGB buffer size mismatch" }
        val out = IntArray(width * height)
        for (i in argb.indices) {
            val c = argb[i]
            val r = (c ushr 16) and 0xFF
            val g = (c ushr 8) and 0xFF
            val b = c and 0xFF
            out[i] = ((77 * r + 150 * g + 29 * b) ushr 8).coerceIn(0, 255)
        }
        return GrayImage(width, height, out)
    }

    fun toArgbPixels(img: GrayImage): IntArray {
        val out = IntArray(img.pixels.size)
        for (i in img.pixels.indices) {
            val v = img.pixels[i].coerceIn(0, 255)
            out[i] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }
        return out
    }

    /** Если фото сделано с тёмной доски или экрана в тёмной теме — инвертируем в тёмный текст на светлом фоне. */
    fun invertIfDarkBackground(img: GrayImage): GrayImage {
        val w = img.width
        val h = img.height
        var sum = 0L
        var count = 0
        val stepX = max(1, w / 32)
        val stepY = max(1, h / 32)
        // Проверяем периметр кадра (фон вокруг формулы)
        var x = 0
        while (x < w) {
            sum += img.get(x, 0) + img.get(x, h - 1)
            count += 2
            x += stepX
        }
        var y = 0
        while (y < h) {
            sum += img.get(0, y) + img.get(w - 1, y)
            count += 2
            y += stepY
        }
        val borderMean = if (count > 0) sum.toDouble() / count else 255.0
        // Также проверяем медиану яркости кадра (помогает, если тёмный экран снят со светлой рамкой вокруг)
        val hist = IntArray(256)
        for (p in img.pixels) hist[p.coerceIn(0, 255)]++
        val half = img.pixels.size / 2
        var acc = 0
        var median = 255
        for (i in 0..255) {
            acc += hist[i]
            if (acc >= half) {
                median = i
                break
            }
        }
        if (borderMean >= 110.0 && median >= 115) return img
        val inverted = IntArray(img.pixels.size) { 255 - img.pixels[it].coerceIn(0, 255) }
        return GrayImage(w, h, inverted)
    }

    /** Порог Отсу (максимизация межклассовой дисперсии). */
    fun computeOtsuThreshold(img: GrayImage): Int {
        val hist = IntArray(256)
        for (p in img.pixels) hist[p.coerceIn(0, 255)]++
        val total = img.pixels.size.toDouble()
        var sumAll = 0.0
        for (i in 0..255) sumAll += i * hist[i]

        var sumB = 0.0
        var wB = 0.0
        var maxVar = -1.0
        var bestFirst = 128
        var bestLast = 128

        for (t in 0..255) {
            wB += hist[t]
            if (wB <= 0.0) continue
            val wF = total - wB
            if (wF <= 0.0) break
            sumB += t * hist[t]
            val mB = sumB / wB
            val mF = (sumAll - sumB) / wF
            val diff = mB - mF
            val betweenVar = wB * wF * diff * diff
            if (betweenVar > maxVar + 1e-6) {
                maxVar = betweenVar
                bestFirst = t
                bestLast = t
            } else if (abs(betweenVar - maxVar) <= 1e-6) {
                bestLast = t
            }
        }
        return (bestFirst + bestLast) / 2
    }

    /**
     * Адаптивная локальная бинаризация на основе интегрального изображения O(W*H).
     * Устойчива к теням от телефона и неравномерному освещению тетради.
     */
    fun adaptiveBinarize(
        img: GrayImage,
        windowRadius: Int = 15,
        k: Double = 0.14
    ): GrayImage {
        val w = img.width
        val h = img.height
        val radius = windowRadius.coerceIn(2, max(2, min(w, h) / 2))
        val integral = buildIntegralImage(img)
        val out = IntArray(w * h)
        val factor = (1.0 - k).coerceIn(0.5, 0.99)
        for (y in 0 until h) {
            val y1 = max(0, y - radius)
            val y2 = min(h - 1, y + radius)
            val rowOffset = y * w
            for (x in 0 until w) {
                val x1 = max(0, x - radius)
                val x2 = min(w - 1, x + radius)
                val area = (x2 - x1 + 1) * (y2 - y1 + 1)
                val sum = queryIntegral(integral, w, x1, y1, x2, y2)
                val localMean = sum.toDouble() / area
                val px = img.pixels[rowOffset + x]
                out[rowOffset + x] = if (px < localMean * factor && localMean - px > 8.0) 0 else 255
            }
        }
        return GrayImage(w, h, out)
    }

    /**
     * Выравнивание неравномерного освещения (тени на бумаге) с сохранением полутоновых краёв букв для нейросетевого OCR.
     */
    fun flattenIllumination(img: GrayImage, windowRadius: Int = 24): GrayImage {
        val w = img.width
        val h = img.height
        if (w < 8 || h < 8) return img
        val radius = windowRadius.coerceIn(4, max(4, min(w, h) / 3))
        val integral = buildIntegralImage(img)
        val out = IntArray(w * h)
        for (y in 0 until h) {
            val y1 = max(0, y - radius)
            val y2 = min(h - 1, y + radius)
            val rowOffset = y * w
            for (x in 0 until w) {
                val x1 = max(0, x - radius)
                val x2 = min(w - 1, x + radius)
                val area = (x2 - x1 + 1) * (y2 - y1 + 1)
                val localMean = (queryIntegral(integral, w, x1, y1, x2, y2).toDouble() / area).coerceAtLeast(24.0)
                val normalized = (img.pixels[rowOffset + x] * 240.0 / localMean).roundToInt()
                out[rowOffset + x] = normalized.coerceIn(0, 255)
            }
        }
        return GrayImage(w, h, out)
    }

    /** Перцентильное растяжение контраста (2%..98%) для усиления бледного карандаша или ручки. */
    fun stretchContrast(img: GrayImage): GrayImage {
        val hist = IntArray(256)
        for (p in img.pixels) hist[p.coerceIn(0, 255)]++
        val total = img.pixels.size
        val lowTarget = (total * 0.02).toInt()
        val highTarget = (total * 0.98).toInt()

        var acc = 0
        var low = 0
        for (i in 0..255) {
            acc += hist[i]
            if (acc >= lowTarget) {
                low = i
                break
            }
        }
        acc = 0
        var high = 255
        for (i in 0..255) {
            acc += hist[i]
            if (acc >= highTarget) {
                high = i
                break
            }
        }
        if (high - low < 12) return img
        val scale = 255.0 / (high - low)
        val out = IntArray(total) { idx ->
            val v = ((img.pixels[idx] - low) * scale).roundToInt()
            v.coerceIn(0, 255)
        }
        return GrayImage(img.width, img.height, out)
    }

    /**
     * Оценка угла наклона строки формулы в диапазоне [-maxDegrees, +maxDegrees]
     * по дисперсии горизонтального профиля проекции тёмных пикселей.
     */
    fun estimateSkewDegrees(
        img: GrayImage,
        maxDegrees: Double = 8.0,
        stepDegrees: Double = 0.5
    ): Double {
        val bin = adaptiveBinarize(img, windowRadius = max(6, min(img.width, img.height) / 14), k = 0.12)
        val w = bin.width
        val h = bin.height
        val strideX = max(1, w / 160)
        val strideY = max(1, h / 120)
        val cx = w * 0.5
        val cy = h * 0.5

        // Собираем координаты тёмных пикселей для сверхбыстрого перебора углов
        val xs = ArrayList<Float>(1024)
        val ys = ArrayList<Float>(1024)
        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                if (bin.get(x, y) < 128) {
                    xs += (x - cx).toFloat()
                    ys += (y - cy).toFloat()
                }
                x += strideX
            }
            y += strideY
        }
        if (xs.size < 12) return 0.0

        val projSize = h + 40
        val offset = projSize / 2
        val proj = IntArray(projSize)
        var bestAngle = 0.0
        var bestScore = -1.0

        var angle = -maxDegrees
        while (angle <= maxDegrees + 1e-6) {
            val rad = -angle * PI / 180.0
            val sinA = sin(rad).toFloat()
            val cosA = cos(rad).toFloat()
            proj.fill(0)
            for (i in xs.indices) {
                val ry = (xs[i] * sinA + ys[i] * cosA).roundToInt() + offset
                if (ry in 0 until projSize) proj[ry]++
            }
            var score = 0.0
            for (v in proj) {
                score += v.toDouble() * v.toDouble()
            }
            if (score > bestScore) {
                bestScore = score
                bestAngle = angle
            }
            angle += stepDegrees
        }
        return bestAngle
    }

    /** Поворот изображения на degrees градусов (по часовой стрелке, билинейная интерполяция). */
    fun rotate(img: GrayImage, degrees: Double, fillValue: Int = 255): GrayImage {
        if (abs(degrees) < 1e-3) return img
        val w = img.width
        val h = img.height
        val cx = (w - 1) * 0.5
        val cy = (h - 1) * 0.5
        val rad = -degrees * PI / 180.0
        val cosA = cos(rad)
        val sinA = sin(rad)
        val out = IntArray(w * h)
        for (y in 0 until h) {
            val dy = y - cy
            val rowOffset = y * w
            for (x in 0 until w) {
                val dx = x - cx
                val srcX = dx * cosA - dy * sinA + cx
                val srcY = dx * sinA + dy * cosA + cy
                out[rowOffset + x] = sampleBilinear(img, srcX, srcY, fillValue)
            }
        }
        return GrayImage(w, h, out)
    }

    /**
     * Проективное преобразование перспективы по 4 углам (topLeft, topRight, bottomRight, bottomLeft)
     * в прямоугольник outWidth × outHeight.
     */
    fun perspectiveTransform(
        img: GrayImage,
        corners: List<ImagePoint>,
        outWidth: Int,
        outHeight: Int
    ): GrayImage {
        require(corners.size == 4) { "Expected 4 corners for perspective transform" }
        require(outWidth > 0 && outHeight > 0) { "Output dimensions must be positive" }

        val dst = listOf(
            ImagePoint(0f, 0f),
            ImagePoint((outWidth - 1).toFloat(), 0f),
            ImagePoint((outWidth - 1).toFloat(), (outHeight - 1).toFloat()),
            ImagePoint(0f, (outHeight - 1).toFloat())
        )
        // Ищем гомографию H: dst -> src для обратного сэмплирования без дырок
        val hMatrix = solveHomography(dst, corners) ?: return img
        val out = IntArray(outWidth * outHeight)
        for (y in 0 until outHeight) {
            val rowOffset = y * outWidth
            for (x in 0 until outWidth) {
                val denom = hMatrix[6] * x + hMatrix[7] * y + 1.0
                if (abs(denom) < 1e-9) {
                    out[rowOffset + x] = 255
                } else {
                    val sx = (hMatrix[0] * x + hMatrix[1] * y + hMatrix[2]) / denom
                    val sy = (hMatrix[3] * x + hMatrix[4] * y + hMatrix[5]) / denom
                    out[rowOffset + x] = sampleBilinear(img, sx, sy, 255)
                }
            }
        }
        return GrayImage(outWidth, outHeight, out)
    }

    /**
     * Сглаживание муара и пиксельной сетки мониторов/экранов (разделимый фильтр Гаусса 3x3 [1, 2, 1]).
     * Убирает высокочастотную решётку LCD-субпикселей, сохраняя контуры цифр и дробных черт.
     */
    fun descreenMonitorMoire(img: GrayImage): GrayImage {
        val w = img.width
        val h = img.height
        if (w < 6 || h < 6) return img
        val horiz = IntArray(w * h)
        for (y in 0 until h) {
            val row = y * w
            horiz[row] = (img.pixels[row] * 3 + img.pixels[row + 1]) shr 2
            for (x in 1 until w - 1) {
                horiz[row + x] = (img.pixels[row + x - 1] + (img.pixels[row + x] shl 1) + img.pixels[row + x + 1]) shr 2
            }
            horiz[row + w - 1] = (img.pixels[row + w - 2] + img.pixels[row + w - 1] * 3) shr 2
        }
        val out = IntArray(w * h)
        for (x in 0 until w) {
            out[x] = (horiz[x] * 3 + horiz[w + x]) shr 2
            for (y in 1 until h - 1) {
                val idx = y * w + x
                out[idx] = (horiz[idx - w] + (horiz[idx] shl 1) + horiz[idx + w]) shr 2
            }
            val bot = (h - 1) * w + x
            out[bot] = (horiz[bot - w] + horiz[bot] * 3) shr 2
        }
        return GrayImage(w, h, out)
    }

    /**
     * Вырезает под-область (например, числитель или знаменатель дроби), масштабирует мелкие символы
     * до комфортной для OCR высоты [minTargetHeight] и добавляет чистое белое поле [margin] вокруг.
     */
    fun extractSubImagePadded(
        img: GrayImage,
        rect: IntRect,
        margin: Int = 22,
        minTargetHeight: Int = 84
    ): GrayImage {
        val x0 = rect.left.coerceIn(0, img.width - 1)
        val y0 = rect.top.coerceIn(0, img.height - 1)
        val x1 = rect.right.coerceIn(x0 + 1, img.width)
        val y1 = rect.bottom.coerceIn(y0 + 1, img.height)
        val cw = x1 - x0
        val ch = y1 - y0

        val scale = if (ch < minTargetHeight) {
            (minTargetHeight.toDouble() / ch.toDouble()).coerceAtMost(3.2)
        } else {
            1.0
        }
        val scaledW = (cw * scale).roundToInt().coerceAtLeast(1)
        val scaledH = (ch * scale).roundToInt().coerceAtLeast(1)
        val outW = scaledW + margin * 2
        val outH = scaledH + margin * 2
        val out = IntArray(outW * outH) { 255 }

        for (dy in 0 until scaledH) {
            val srcY = y0 + (dy / scale)
            val rowOff = (dy + margin) * outW + margin
            for (dx in 0 until scaledW) {
                val srcX = x0 + (dx / scale)
                out[rowOff + dx] = sampleBilinear(img, srcX, srcY, 255)
            }
        }
        return GrayImage(outW, outH, out)
    }

    /**
     * Оценка резкости кадра по дисперсии 4-связного лапласиана (0 аллокаций, O(W*H)).
     * Высокие значения (>= 32) означают чёткий фокус на формуле, низкие (< 18) — смаз или расфокус.
     */
    fun estimateSharpness(img: GrayImage): Float {
        val w = img.width
        val h = img.height
        if (w < 6 || h < 6) return 0f
        val step = max(1, min(w, h) / 64)
        var sum = 0.0
        var sumSq = 0.0
        var count = 0
        var y = 1
        while (y < h - 1) {
            val row = y * w
            var x = 1
            while (x < w - 1) {
                val center = img.pixels[row + x]
                val lap = (img.pixels[row + x - 1] + img.pixels[row + x + 1] +
                    img.pixels[row - w + x] + img.pixels[row + w + x] - (center shl 2)).toDouble()
                sum += lap
                sumSq += lap * lap
                count++
                x += step
            }
            y += step
        }
        if (count < 8) return 0f
        val mean = sum / count
        val variance = (sumSq / count) - mean * mean
        return sqrt(variance.coerceAtLeast(0.0)).toFloat()
    }

    /** Полный пайплайн подготовки фото формулы к офлайн-OCR. */
    fun preprocessForOcr(
        img: GrayImage,
        corners: List<ImagePoint>? = null,
        binarize: Boolean = false
    ): GrayImage {
        var cur = if (corners != null && corners.size == 4) {
            perspectiveTransform(img, corners, img.width, img.height)
        } else {
            img
        }
        cur = invertIfDarkBackground(cur)
        cur = descreenMonitorMoire(cur)
        val skew = estimateSkewDegrees(cur)
        if (abs(skew) >= 0.75) {
            cur = rotate(cur, -skew, fillValue = 255)
        }
        cur = flattenIllumination(cur, windowRadius = max(24, min(cur.width, cur.height) / 3))
        cur = stretchContrast(cur)
        if (binarize) {
            cur = adaptiveBinarize(cur, windowRadius = max(8, min(cur.width, cur.height) / 14))
        }
        return cur
    }

    private fun buildIntegralImage(img: GrayImage): LongArray {
        val w = img.width
        val h = img.height
        val stride = w + 1
        val integral = LongArray((h + 1) * stride)
        for (y in 0 until h) {
            var rowSum = 0L
            val imgRow = y * w
            val curRow = (y + 1) * stride
            val prevRow = y * stride
            for (x in 0 until w) {
                rowSum += img.pixels[imgRow + x]
                integral[curRow + x + 1] = integral[prevRow + x + 1] + rowSum
            }
        }
        return integral
    }

    private fun queryIntegral(integral: LongArray, width: Int, x1: Int, y1: Int, x2: Int, y2: Int): Long {
        val stride = width + 1
        return integral[(y2 + 1) * stride + (x2 + 1)] -
            integral[y1 * stride + (x2 + 1)] -
            integral[(y2 + 1) * stride + x1] +
            integral[y1 * stride + x1]
    }

    private fun sampleBilinear(img: GrayImage, x: Double, y: Double, fillValue: Int): Int {
        val w = img.width
        val h = img.height
        if (x < 0.0 || y < 0.0 || x > w - 1 || y > h - 1) return fillValue
        val x0 = floor(x).toInt().coerceIn(0, w - 1)
        val y0 = floor(y).toInt().coerceIn(0, h - 1)
        val x1 = (x0 + 1).coerceAtMost(w - 1)
        val y1 = (y0 + 1).coerceAtMost(h - 1)
        val fx = x - x0
        val fy = y - y0
        val p00 = img.get(x0, y0)
        val p10 = img.get(x1, y0)
        val p01 = img.get(x0, y1)
        val p11 = img.get(x1, y1)
        val top = p00 + (p10 - p00) * fx
        val bot = p01 + (p11 - p01) * fx
        return (top + (bot - top) * fy).roundToInt().coerceIn(0, 255)
    }

    private fun solveHomography(src: List<ImagePoint>, dst: List<ImagePoint>): DoubleArray? {
        val a = Array(8) { DoubleArray(9) }
        for (i in 0 until 4) {
            val sx = src[i].x.toDouble()
            val sy = src[i].y.toDouble()
            val dx = dst[i].x.toDouble()
            val dy = dst[i].y.toDouble()
            val r0 = i * 2
            a[r0][0] = sx; a[r0][1] = sy; a[r0][2] = 1.0
            a[r0][6] = -dx * sx; a[r0][7] = -dx * sy; a[r0][8] = dx
            val r1 = r0 + 1
            a[r1][3] = sx; a[r1][4] = sy; a[r1][5] = 1.0
            a[r1][6] = -dy * sx; a[r1][7] = -dy * sy; a[r1][8] = dy
        }
        // Метод Гаусса с выбором главного элемента
        for (col in 0 until 8) {
            var pivot = col
            var best = abs(a[col][col])
            for (row in col + 1 until 8) {
                val cand = abs(a[row][col])
                if (cand > best) {
                    best = cand
                    pivot = row
                }
            }
            if (best < 1e-10) return null
            if (pivot != col) {
                val tmp = a[col]
                a[col] = a[pivot]
                a[pivot] = tmp
            }
            val diag = a[col][col]
            for (c in col..8) a[col][c] /= diag
            for (row in 0 until 8) {
                if (row == col) continue
                val factor = a[row][col]
                if (abs(factor) < 1e-15) continue
                for (c in col..8) a[row][c] -= factor * a[col][c]
            }
        }
        return DoubleArray(8) { a[it][8] }
    }

    /** Extracts 8-connected dark ink components from a binary grayscale image (O(W*H)). */
    fun extractConnectedComponents(binary: GrayImage): List<InkComponent> {
        val w = binary.width
        val h = binary.height
        val visited = BooleanArray(w * h)
        val queueX = IntArray(w * h)
        val queueY = IntArray(w * h)
        val minPixels = max(5, (w * h) / 14_000)
        val components = ArrayList<InkComponent>()
        var nextId = 0

        for (sy in 0 until h) {
            val rowOff = sy * w
            for (sx in 0 until w) {
                val startIdx = rowOff + sx
                if (visited[startIdx] || binary.pixels[startIdx] >= 128) continue

                var head = 0
                var tail = 0
                queueX[tail] = sx
                queueY[tail] = sy
                tail++
                visited[startIdx] = true

                var minX = sx
                var maxX = sx
                var minY = sy
                var maxY = sy

                while (head < tail) {
                    val cx = queueX[head]
                    val cy = queueY[head]
                    head++

                    if (cx < minX) minX = cx
                    if (cx > maxX) maxX = cx
                    if (cy < minY) minY = cy
                    if (cy > maxY) maxY = cy

                    val y0 = max(0, cy - 1)
                    val y1 = min(h - 1, cy + 1)
                    val x0 = max(0, cx - 1)
                    val x1 = min(w - 1, cx + 1)
                    for (ny in y0..y1) {
                        val nRow = ny * w
                        for (nx in x0..x1) {
                            val nIdx = nRow + nx
                            if (!visited[nIdx] && binary.pixels[nIdx] < 128) {
                                visited[nIdx] = true
                                queueX[tail] = nx
                                queueY[tail] = ny
                                tail++
                            }
                        }
                    }
                }

                val count = tail
                val bw = maxX - minX + 1
                val bh = maxY - minY + 1
                val touchesFrameBorder = (minX == 0 && bw > w * 0.75) || (minY == 0 && bh > h * 0.75)
                if (count >= minPixels && !touchesFrameBorder && bw < w * 0.96 && bh < h * 0.96) {
                    components += InkComponent(
                        id = nextId++,
                        rect = IntRect(minX, minY, maxX + 1, maxY + 1),
                        pixelCount = count
                    )
                }
            }
        }
        return components
    }
}

data class IntRect(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
) {
    val width: Int get() = (right - left).coerceAtLeast(1)
    val height: Int get() = (bottom - top).coerceAtLeast(1)
    val centerX: Float get() = (left + right) * 0.5f
    val centerY: Float get() = (top + bottom) * 0.5f
    val area: Int get() = width * height
    fun union(other: IntRect): IntRect = IntRect(
        left = min(left, other.left),
        top = min(top, other.top),
        right = max(right, other.right),
        bottom = max(bottom, other.bottom)
    )
}

data class InkComponent(
    val id: Int,
    val rect: IntRect,
    val pixelCount: Int
)
