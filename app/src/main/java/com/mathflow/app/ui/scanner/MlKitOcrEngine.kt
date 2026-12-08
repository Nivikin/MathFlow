package com.mathflow.app.ui.scanner

import android.graphics.Bitmap
import android.graphics.Matrix
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.mathflow.app.engine.Formula2DReconstructor
import com.mathflow.app.engine.GrayImage
import com.mathflow.app.engine.ImagePreprocessor
import com.mathflow.app.engine.IntRect
import com.mathflow.app.engine.MathHorizontalZone
import com.mathflow.app.engine.MathOcrEngine
import com.mathflow.app.engine.MathStructureDetector
import com.mathflow.app.engine.OcrResult
import com.mathflow.app.engine.OcrTokenBox
import com.mathflow.app.engine.ScannedExpressionParser
import java.io.Closeable
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/**
 * Гибридный 2D-движок офлайн-распознавания математических формул:
 * 1. Сглаживает муар монитора, выравнивает тени и контраст ([ImagePreprocessor]).
 * 2. Через связные компоненты пикселей ([MathStructureDetector]) находит дробные черты,
 *    числители, знаменатели и знаки операций (`-`, `+`, `=`, `·`), которые текстовый OCR игнорирует.
 * 3. Распознаёт каждую под-зону изолированно с белыми полями и топологической подстраховкой узких цифр (`1`, `0`, `8`),
 *    а для однострочных/индексных формул (`log₅ 15`, `x²`) реконструирует 2D-дерево через [Formula2DReconstructor].
 */
class MlKitOcrEngine : MathOcrEngine, Closeable {

    private val recognizer: TextRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    override suspend fun recognize(image: GrayImage): OcrResult? = withContext(Dispatchers.Default) {
        val enhanced = ImagePreprocessor.preprocessForOcr(image, binarize = false)

        // 1. Сначала пробуем структурную декомпозицию на дроби и операторы (идеально для 5/12 - 1/12, 3/5 + 5/8)
        val structuralZones = MathStructureDetector.analyzeZones(enhanced)
        if (structuralZones.any { it is MathHorizontalZone.Fraction }) {
            val zonedResult = recognizeStructuralZones(enhanced, structuralZones)
            if (zonedResult != null && zonedResult.parsed.isValid) {
                return@withContext zonedResult
            }
        }

        // 2. Однострочный / степенной / логарифмический проход (с увеличенным масштабом для мелких индексов log₅ 15)
        val upscaled = upscaleIfCompact(enhanced, targetMinHeight = 140)
        val firstPass = runSinglePass(upscaled)
        if (firstPass != null && firstPass.parsed.isValid) {
            return@withContext firstPass
        }

        // 3. Запасной проход по адаптивно-бинаризованному кадру (спасает сложные тени и рукописные штрихи)
        val binarized = ImagePreprocessor.adaptiveBinarize(
            upscaled,
            windowRadius = max(10, min(upscaled.width, upscaled.height) / 10),
            k = 0.13
        )
        val secondPass = runSinglePass(binarized)
        when {
            secondPass != null && secondPass.parsed.isValid -> secondPass
            firstPass != null && firstPass.reconstructedExpression.isNotBlank() -> firstPass
            secondPass != null && secondPass.reconstructedExpression.isNotBlank() -> secondPass
            else -> firstPass ?: secondPass
        }
    }

    private suspend fun recognizeStructuralZones(
        enhanced: GrayImage,
        zones: List<MathHorizontalZone>
    ): OcrResult? {
        val parts = ArrayList<String>(zones.size)
        val synthBoxes = ArrayList<OcrTokenBox>(zones.size * 2)

        for (zone in zones) {
            when (zone) {
                is MathHorizontalZone.Operator -> {
                    parts += zone.symbol
                    synthBoxes += zone.rect.toTokenBox(zone.symbol)
                }
                is MathHorizontalZone.Fraction -> {
                    val numText = recognizePatchText(enhanced, zone.numeratorRect)
                    val denText = recognizePatchText(enhanced, zone.denominatorRect)
                    if (numText.isBlank() || denText.isBlank()) return null
                    val wrappedNum = wrapAtomOrExpr(numText)
                    val wrappedDen = wrapAtomOrExpr(denText)
                    val fracStr = "$wrappedNum/$wrappedDen"
                    parts += fracStr
                    synthBoxes += zone.numeratorRect.toTokenBox(numText)
                    synthBoxes += zone.denominatorRect.toTokenBox(denText)
                }
                is MathHorizontalZone.InlineSpan -> {
                    val spanText = recognizePatchText(enhanced, zone.rect)
                    if (spanText.isNotBlank()) {
                        parts += spanText
                        synthBoxes += zone.rect.toTokenBox(spanText)
                    }
                }
            }
        }
        if (parts.isEmpty()) return null
        val assembled = parts.joinToString(" ")
        val parsed = ScannedExpressionParser.parseAndValidate(assembled)
        return OcrResult(
            rawText = assembled,
            reconstructedExpression = parsed.cleanedExpression.ifBlank { assembled },
            boxes = synthBoxes,
            parsed = parsed
        )
    }

    private suspend fun recognizePatchText(source: GrayImage, rect: IntRect): String {
        val patch = ImagePreprocessor.extractSubImagePadded(source, rect, margin = 26, minTargetHeight = 96)
        val pass1 = runPatchOcr(patch)
        val clean1 = ScannedExpressionParser.normalizeOcrText(pass1)
        if (clean1.isNotBlank()) return clean1

        val binPatch = ImagePreprocessor.adaptiveBinarize(patch, windowRadius = 14, k = 0.13)
        val pass2 = runPatchOcr(binPatch)
        val clean2 = ScannedExpressionParser.normalizeOcrText(pass2)
        if (clean2.isNotBlank()) return clean2

        // Топологическая подстраховка одиночных узких символов ('1', '0', '8', '+', '-'), которые ML Kit часто пропускает
        return MathStructureDetector.classifyIsolatedSingleGlyph(patch).orEmpty()
    }

    private suspend fun runPatchOcr(patch: GrayImage): String {
        val argb = ImagePreprocessor.toArgbPixels(patch)
        val bmp = Bitmap.createBitmap(argb, patch.width, patch.height, Bitmap.Config.ARGB_8888)
        return try {
            val visionText = awaitText(InputImage.fromBitmap(bmp, 0))
            val boxes = extractBoxes(visionText, patch.width, patch.height)
            if (boxes.isNotEmpty()) {
                Formula2DReconstructor.reconstruct(boxes)
            } else {
                visionText.text.trim()
            }
        } catch (_: Throwable) {
            ""
        } finally {
            bmp.recycle()
        }
    }

    private suspend fun runSinglePass(gray: GrayImage): OcrResult? {
        val argb = ImagePreprocessor.toArgbPixels(gray)
        val bitmap = Bitmap.createBitmap(argb, gray.width, gray.height, Bitmap.Config.ARGB_8888)
        return try {
            val input = InputImage.fromBitmap(bitmap, 0)
            val visionText = awaitText(input)
            val boxes = extractBoxes(visionText, gray.width, gray.height)
            val rawText = visionText.text.trim()
            val reconstructed = if (boxes.isNotEmpty()) {
                Formula2DReconstructor.reconstruct(boxes)
            } else {
                rawText
            }

            val parsed2D = ScannedExpressionParser.parseAndValidate(reconstructed)
            val parsedRaw = ScannedExpressionParser.parseAndValidate(rawText)
            val chosen = when {
                parsed2D.isValid -> parsed2D
                parsedRaw.isValid -> parsedRaw
                parsed2D.cleanedExpression.isNotBlank() -> parsed2D
                else -> parsedRaw
            }
            OcrResult(
                rawText = rawText,
                reconstructedExpression = chosen.cleanedExpression.ifBlank { reconstructed },
                boxes = boxes,
                parsed = chosen
            )
        } catch (_: Throwable) {
            null
        } finally {
            bitmap.recycle()
        }
    }

    private fun upscaleIfCompact(img: GrayImage, targetMinHeight: Int): GrayImage {
        if (img.height >= targetMinHeight) return img
        return ImagePreprocessor.extractSubImagePadded(
            img = img,
            rect = IntRect(0, 0, img.width, img.height),
            margin = 16,
            minTargetHeight = targetMinHeight
        )
    }

    private fun wrapAtomOrExpr(expr: String): String {
        val t = expr.trim()
        val isSimple = t.all { it.isLetterOrDigit() || it == '.' }
        return if (isSimple) t else "($t)"
    }

    private fun IntRect.toTokenBox(text: String) = OcrTokenBox(
        text = text,
        left = left.toFloat(),
        top = top.toFloat(),
        right = right.toFloat(),
        bottom = bottom.toFloat()
    )

    private suspend fun awaitText(input: InputImage): Text = suspendCancellableCoroutine { cont ->
        recognizer.process(input)
            .addOnSuccessListener { result ->
                if (cont.isActive) cont.resume(result)
            }
            .addOnFailureListener { err ->
                if (cont.isActive) cont.resumeWithException(err)
            }
    }

    private fun extractBoxes(visionText: Text, width: Int, height: Int): List<OcrTokenBox> {
        val w = width.toFloat().coerceAtLeast(1f)
        val h = height.toFloat().coerceAtLeast(1f)
        val out = mutableListOf<OcrTokenBox>()
        for (block in visionText.textBlocks) {
            for (line in block.lines) {
                if (line.elements.isNotEmpty()) {
                    for (el in line.elements) {
                        val rect = el.boundingBox ?: line.boundingBox ?: continue
                        val text = el.text.trim()
                        if (text.isEmpty()) continue
                        out += OcrTokenBox(
                            text = text,
                            left = rect.left.toFloat().coerceIn(0f, w),
                            top = rect.top.toFloat().coerceIn(0f, h),
                            right = rect.right.toFloat().coerceIn(0f, w),
                            bottom = rect.bottom.toFloat().coerceIn(0f, h)
                        )
                    }
                } else {
                    val rect = line.boundingBox ?: continue
                    val text = line.text.trim()
                    if (text.isEmpty()) continue
                    out += OcrTokenBox(
                        text = text,
                        left = rect.left.toFloat().coerceIn(0f, w),
                        top = rect.top.toFloat().coerceIn(0f, h),
                        right = rect.right.toFloat().coerceIn(0f, w),
                        bottom = rect.bottom.toFloat().coerceIn(0f, h)
                    )
                }
            }
        }
        return out
    }

    override fun close() {
        runCatching { recognizer.close() }
    }

    companion object {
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
                ImagePreprocessor.toGrayscale(argb, w, h)
            } finally {
                if (scaled !== source) scaled.recycle()
            }
        }

        /**
         * Точный кроп области рамки видоискателя с учётом центрального кропа PreviewView (FILL_CENTER)!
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
}
