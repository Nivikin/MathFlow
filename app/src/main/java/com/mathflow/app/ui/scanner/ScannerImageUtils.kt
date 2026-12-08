package com.mathflow.app.ui.scanner

import android.graphics.Bitmap
import android.graphics.Matrix
import com.mathflow.app.engine.GrayImage
import com.mathflow.app.engine.ImagePreprocessor
import kotlin.math.max
import kotlin.math.roundToInt

/** Android bitmap helpers shared by the camera scanner and the CoMER preprocessor. */
object ScannerImageUtils {

    fun bitmapToGrayImage(source: Bitmap, maxDimension: Int = 1100): GrayImage {
        val maxSide = max(source.width, source.height)
        val scaled = if (maxSide > maxDimension) {
            val scale = maxDimension.toFloat() / maxSide.toFloat()
            Bitmap.createScaledBitmap(
                source,
                (source.width * scale).roundToInt().coerceAtLeast(1),
                (source.height * scale).roundToInt().coerceAtLeast(1),
                true
            )
        } else {
            source
        }
        return try {
            val w = scaled.width
            val h = scaled.height
            val argb = IntArray(w * h)
            scaled.getPixels(argb, 0, w, 0, 0, w, h)
            // Подавляем голубую/синюю клетку школьной тетради до перевода в ч/б:
            // светло-голубые линии сетки имеют высокий B и умеренный R/G, тогда как чернила темнее по всем каналам.
            val gray = IntArray(w * h)
            for (i in argb.indices) {
                val c = argb[i]
                val r = (c ushr 16) and 0xFF
                val g = (c ushr 8) and 0xFF
                val b = c and 0xFF
                val isLightNotebookGrid = (b - r >= 16) && b >= 148 && g >= 132 && r >= 102
                gray[i] = if (isLightNotebookGrid) {
                    max(b, 232)
                } else {
                    ((77 * r + 150 * g + 29 * b) ushr 8).coerceIn(0, 255)
                }
            }
            GrayImage(w, h, gray)
        } finally {
            if (scaled !== source) scaled.recycle()
        }
    }

    /**
     * Точный кроп области рамки видоискателя с учётом центрального кропа PreviewView (FILL_CENTER).
     * Устраняет смещение координат между экраном 20:9 и матрицей камеры 4:3, из-за которого
     * в кадр раньше попадал соседний текст за пределами рамки.
     */
    fun rotateAndCropViewportReticle(
        source: Bitmap,
        rotationDegrees: Int,
        previewViewWidth: Int,
        previewViewHeight: Int,
        leftFrac: Float,
        topFrac: Float,
        rightFrac: Float,
        bottomFrac: Float
    ): Bitmap {
        val upright = if (rotationDegrees % 360 != 0) {
            val matrix = Matrix().apply { postRotate(rotationDegrees.toFloat()) }
            Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
        } else {
            source
        }
        return try {
            val bw = upright.width.toFloat()
            val bh = upright.height.toFloat()
            // Рассчитываем видимое окно FILL_CENTER на матрице камеры
            val (visLeft, visTop, visWidth, visHeight) = if (previewViewWidth > 0 && previewViewHeight > 0) {
                val viewAspect = previewViewWidth.toFloat() / previewViewHeight.toFloat()
                val bmpAspect = bw / bh
                if (bmpAspect > viewAspect) {
                    // Матрица шире экрана (типичный случай 3:4 матрица на 9:20 экране) — обрезаны левый и правый края
                    val visibleW = bh * viewAspect
                    val offsetX = (bw - visibleW) * 0.5f
                    floatArrayOf(offsetX, 0f, visibleW, bh)
                } else {
                    // Матрица выше экрана — обрезаны верх и низ
                    val visibleH = bw / viewAspect
                    val offsetY = (bh - visibleH) * 0.5f
                    floatArrayOf(0f, offsetY, bw, visibleH)
                }
            } else {
                floatArrayOf(0f, 0f, bw, bh)
            }

            val l = (visLeft + visWidth * leftFrac.coerceIn(0f, 0.9f)).roundToInt().coerceIn(0, upright.width - 1)
            val t = (visTop + visHeight * topFrac.coerceIn(0f, 0.9f)).roundToInt().coerceIn(0, upright.height - 1)
            val r = (visLeft + visWidth * rightFrac.coerceIn(leftFrac + 0.08f, 1f)).roundToInt().coerceIn(l + 1, upright.width)
            val b = (visTop + visHeight * bottomFrac.coerceIn(topFrac + 0.08f, 1f)).roundToInt().coerceIn(t + 1, upright.height)
            Bitmap.createBitmap(upright, l, t, r - l, b - t)
        } finally {
            if (upright !== source) upright.recycle()
        }
    }
}
