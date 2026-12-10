package com.mathflow.app.engine

/** Результат офлайн-распознавания математической формулы на устройстве. */
data class OcrResult(
    val rawText: String,
    val reconstructedExpression: String,
    val boxes: List<OcrTokenBox>,
    val parsed: ScannedParseResult,
    /** LaTeX, produced by the CoMER decoder, kept for display and manual correction. */
    val latex: String = "",
    /** Runner-up valid expression candidates from CoMER beam search for 1-tap correction. */
    val alternativeExpressions: List<String> = emptyList()
)

/** Контракт офлайн-OCR движка (позволяет тестировать пайплайн без Android-контекста). */
interface MathOcrEngine {
    suspend fun recognize(image: GrayImage): OcrResult?
}
