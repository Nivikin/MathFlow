package com.mathflow.app.engine

import kotlin.math.exp
import kotlin.math.ln
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Minimal tensor abstraction over an ONNX Runtime session. Keeping the contract here (instead of
 * exposing ORT types) lets the whole CoMER pipeline run in JVM unit tests with fake sessions.
 */
class ComerTensor(val shape: IntArray, val data: Any) {
    init {
        require(shape.isNotEmpty()) { EngineStrings.t("Тензор без размерности", "Tensor has no dimensions") }
        require(shape.all { it > 0 }) {
            EngineStrings.t(
                ru = "Некорректная размерность тензора: ${shape.joinToString("x")}",
                en = "Invalid tensor shape: ${shape.joinToString("x")}"
            )
        }
    }

    val elementCount: Int get() = shape.fold(1) { acc, value -> acc * value }

    fun floatArray(): FloatArray =
        data as? FloatArray ?: error(
            EngineStrings.t(
                ru = "Ожидался float-тензор, получен ${data::class.simpleName}",
                en = "Expected float tensor, got ${data::class.simpleName}"
            )
        )

    fun longArray(): LongArray =
        data as? LongArray ?: error(
            EngineStrings.t(
                ru = "Ожидался int64-тензор, получен ${data::class.simpleName}",
                en = "Expected int64 tensor, got ${data::class.simpleName}"
            )
        )

    fun booleanArray(): BooleanArray =
        data as? BooleanArray ?: error(
            EngineStrings.t(
                ru = "Ожидался bool-тензор, получен ${data::class.simpleName}",
                en = "Expected bool tensor, got ${data::class.simpleName}"
            )
        )
}

/** A single encoder/decoder ONNX session. Implementations live in the Android UI layer. */
interface ComerSession : AutoCloseable {
    fun warmUp() {}
    fun run(inputs: Map<String, ComerTensor>): Map<String, ComerTensor>
}

/**
 * Vocabulary of the CoMER decoder. The model emits one LaTeX token per id; tokens are joined with
 * spaces (same convention as ink-on) before the LaTeX parser normalises them.
 */
data class ComerVocab(
    val idxToWord: Map<Int, String>,
    val padId: Int = 0,
    val sosId: Int = 1,
    val eosId: Int = 2,
    val vocabSize: Int = (idxToWord.keys.maxOrNull() ?: 0) + 1
) {
    fun decodeTokenIds(ids: List<Int>): String {
        val skip = setOf(padId, sosId, eosId)
        return ids.asSequence()
            .filterNot { it in skip }
            .mapNotNull { idxToWord[it] }
            .joinToString(" ")
    }

    companion object {
        fun fromJson(json: String): ComerVocab {
            val idxStart = json.indexOf("\"idx2word\"")
            require(idxStart >= 0) {
                EngineStrings.t("В vocab.json нет секции idx2word", "vocab.json is missing idx2word section")
            }
            val block = json.substring(idxStart)
            val entry = Regex("\"(\\d+)\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"")
            val words = entry.findAll(block).associate { match ->
                match.groupValues[1].toInt() to unescapeJson(match.groupValues[2])
            }
            require(words.isNotEmpty()) {
                EngineStrings.t("В vocab.json нет токенов", "vocab.json contains no tokens")
            }
            val pad = specialToken(json, "pad")
            val sos = specialToken(json, "sos")
            val eos = specialToken(json, "eos")
            val declaredSize = Regex("\"vocab_size\"\\s*:\\s*(\\d+)")
                .find(json)?.groupValues?.get(1)?.toIntOrNull()
            return ComerVocab(
                idxToWord = words,
                padId = pad,
                sosId = sos,
                eosId = eos,
                vocabSize = declaredSize ?: ((words.keys.maxOrNull() ?: 0) + 1)
            )
        }

        private fun specialToken(json: String, name: String): Int =
            Regex("\"$name\"\\s*:\\s*(\\d+)").find(json)?.groupValues?.get(1)?.toInt()
                ?: error(
                    EngineStrings.t(
                        ru = "В vocab.json нет special token '$name'",
                        en = "vocab.json is missing special token '$name'"
                    )
                )

        private fun unescapeJson(value: String): String {
            val out = StringBuilder(value.length)
            var index = 0
            while (index < value.length) {
                val ch = value[index]
                if (ch == '\\' && index + 1 < value.length) {
                    when (val next = value[index + 1]) {
                        '\\', '"', '/' -> {
                            out.append(next)
                            index += 2
                        }
                        'n' -> {
                            out.append('\n')
                            index += 2
                        }
                        't' -> {
                            out.append('\t')
                            index += 2
                        }
                        'u' -> {
                            val hex = value.substring(index + 2, (index + 6).coerceAtMost(value.length))
                            if (hex.length == 4) {
                                out.append(hex.toIntOrNull(16)?.toChar() ?: '?')
                                index += 6
                            } else {
                                out.append(ch)
                                index++
                            }
                        }
                        else -> {
                            out.append(next)
                            index += 2
                        }
                    }
                } else {
                    out.append(ch)
                    index++
                }
            }
            return out.toString()
        }
    }
}

/**
 * On-device handwritten formula recognizer based on CoMER (ONNX int8 encoder/decoder).
 *
 * The image is converted to the CROHME convention (white strokes on a black canvas, 256 px high,
 * width aligned to 64), the encoder builds 2D features and the decoder performs beam search over
 * LaTeX tokens. The decoded LaTeX is parsed into the MathFlow AST/expression for the rest of the app.
 */
class ComerOcrEngine(
    private val encoder: ComerSession,
    private val decoder: ComerSession,
    private val vocab: ComerVocab,
    private val maxDecodeSteps: Int = 50,
    private val defaultBeamWidth: Int = 3
) : MathOcrEngine, AutoCloseable {

    private val lock = Mutex()

    /** Preloads ONNX encoder & decoder sessions off the main thread so first scan is instant. */
    suspend fun warmUp() {
        lock.withLock {
            withContext(Dispatchers.IO) {
                runCatching { encoder.warmUp() }
                runCatching { decoder.warmUp() }
            }
        }
    }

    override suspend fun recognize(image: GrayImage): OcrResult? =
        recognize(image, defaultBeamWidth)

    /**
     * @param beamWidth beam-search width; use 2–3 for full quality and 1 for the lightweight live preview.
     */
    suspend fun recognize(image: GrayImage, beamWidth: Int): OcrResult? =
        lock.withLock {
            withContext(Dispatchers.Default) {
                val bw = beamWidth.coerceAtLeast(1)
                val primaryInput = ComerPreprocessor.prepare(image, noiseFloor = 0.36f, focusCenterLine = true)
                val primary = primaryInput?.let { recognizeInputLocked(it, bw) }
                if (primary != null && primary.parsed.isValid && primary.reconstructedExpression.isNotBlank()) {
                    return@withContext primary
                }
                // Adaptive second pass for high-quality captures (shutter / gallery) when Pass 1 fails
                if (bw >= 2) {
                    val cleanInput = ComerPreprocessor.prepare(image, noiseFloor = 0.46f, focusCenterLine = true)
                    val clean = cleanInput?.let { recognizeInputLocked(it, bw) }
                    if (clean != null && clean.parsed.isValid && clean.reconstructedExpression.isNotBlank()) {
                        return@withContext clean
                    }
                    val fullInput = ComerPreprocessor.prepare(image, noiseFloor = 0.38f, focusCenterLine = false)
                    val full = fullInput?.let { recognizeInputLocked(it, bw) }
                    if (full != null && full.parsed.isValid && full.reconstructedExpression.isNotBlank()) {
                        return@withContext full
                    }
                    return@withContext primary ?: clean ?: full
                }
                primary
            }
        }

    /**
     * Runs CoMER directly on a pre-rasterized [ComerInput] (e.g. from the on-screen handwriting pad)
     * without camera binarization overhead.
     */
    suspend fun recognizePreprocessed(input: ComerInput, beamWidth: Int = 2): OcrResult? =
        lock.withLock {
            withContext(Dispatchers.Default) {
                recognizeInputLocked(input, beamWidth.coerceAtLeast(1))
            }
        }

    private fun recognizeInputLocked(input: ComerInput, beamWidth: Int): OcrResult? {
        val encoderOutputs = runCatching {
            encoder.run(
                mapOf(
                    "pixel_values" to ComerTensor(
                        intArrayOf(1, 1, input.height, input.width),
                        input.pixels
                    ),
                    "pixel_mask" to ComerTensor(
                        intArrayOf(1, input.height, input.width),
                        input.mask
                    )
                )
            )
        }.getOrNull() ?: return null

        val features = encoderOutputs["encoder_features"] ?: return null
        val encoderMask = encoderOutputs["encoder_mask"] ?: return null
        val rankedIdLists = runCatching { decodeRanked(features, encoderMask, beamWidth) }.getOrNull() ?: return null
        val primaryIds = rankedIdLists.firstOrNull() ?: return null
        val latex = vocab.decodeTokenIds(primaryIds).trim()
        if (latex.isBlank()) return null

        val latexResult = LatexMathParser.parse(latex)
        val parsed = if (latexResult.mathFlow.isBlank()) {
            ScannedParseResult(
                rawInput = latex,
                cleanedExpression = "",
                kind = ScannedMathKind.INVALID,
                isValid = false,
                isGraphable = false,
                errorMessage = latexResult.error ?: EngineStrings.t("Не удалось разобрать LaTeX", "Failed to parse LaTeX")
            )
        } else {
            ScannedExpressionParser.parseAndValidate(latexResult.mathFlow).let { base ->
                if (!base.isValid && latexResult.error != null) {
                    base.copy(errorMessage = latexResult.error)
                } else {
                    base
                }
            }
        }
        val primaryExpr = parsed.cleanedExpression.ifBlank { latexResult.mathFlow }
        val alternatives = rankedIdLists.drop(1).mapNotNull { altIds ->
            val altLatex = vocab.decodeTokenIds(altIds).trim()
            if (altLatex.isBlank() || altLatex == latex) return@mapNotNull null
            val altParsed = LatexMathParser.parse(altLatex)
            val expr = altParsed.mathFlow.trim()
            if (expr.isBlank() || expr == primaryExpr) return@mapNotNull null
            val validated = ScannedExpressionParser.parseAndValidate(expr)
            if (validated.isValid) validated.cleanedExpression.ifBlank { expr } else null
        }.distinct().take(2)

        return OcrResult(
            rawText = latex,
            reconstructedExpression = primaryExpr,
            parsed = parsed,
            latex = latex,
            alternativeExpressions = alternatives
        )
    }

    private fun decodeRanked(
        features: ComerTensor,
        encoderMask: ComerTensor,
        beamWidth: Int
    ): List<List<Int>> {
        val encoderInputs = mapOf(
            "encoder_features" to features,
            "encoder_mask" to encoderMask
        )
        return if (beamWidth <= 1) {
            listOf(greedyDecode(encoderInputs))
        } else {
            beamDecodeRanked(encoderInputs, beamWidth)
        }
    }

    private fun greedyDecode(encoderInputs: Map<String, ComerTensor>): List<Int> {
        val ids = ArrayList<Int>()
        ids += vocab.sosId
        var lastToken = -1
        var repeatCount = 0
        repeat(maxDecodeSteps) {
            val row = lastLogits(encoderInputs, ids)
            var bestIndex = 0
            var bestValue = Double.NEGATIVE_INFINITY
            for (index in row.indices) {
                if (row[index] > bestValue) {
                    bestValue = row[index]
                    bestIndex = index
                }
            }
            if (bestIndex == vocab.eosId) return ids.drop(1)
            repeatCount = if (bestIndex == lastToken) repeatCount + 1 else 0
            if (repeatCount >= REPEAT_LIMIT) return ids.drop(1)
            lastToken = bestIndex
            ids += bestIndex
        }
        return ids.drop(1)
    }

    private fun beamDecodeRanked(encoderInputs: Map<String, ComerTensor>, beamWidth: Int): List<List<Int>> {
        data class Beam(val ids: List<Int>, val logProb: Double, val finished: Boolean)

        var beams = listOf(Beam(listOf(vocab.sosId), 0.0, false))
        for (step in 0 until maxDecodeSteps) {
            val candidates = ArrayList<Beam>(beams.size * beamWidth * 2)
            for (beam in beams) {
                if (beam.finished) {
                    candidates += beam
                    continue
                }
                val row = lastLogits(encoderInputs, beam.ids)
                val logProbs = logSoftmax(row)
                for (index in topK(logProbs, beamWidth * 2)) {
                    val nextLogProb = beam.logProb + logProbs[index]
                    if (index == vocab.eosId) {
                        candidates += Beam(beam.ids, nextLogProb, true)
                    } else {
                        var repeated = 0
                        var cursor = beam.ids.lastIndex
                        while (cursor >= 1 && beam.ids[cursor] == index) {
                            repeated++
                            cursor--
                        }
                        if (repeated >= REPEAT_LIMIT) {
                            candidates += Beam(beam.ids, nextLogProb, true)
                        } else {
                            candidates += Beam(beam.ids + index, nextLogProb, false)
                        }
                    }
                }
            }
            candidates.sortByDescending { it.logProb / it.ids.size.coerceAtLeast(1) }
            beams = candidates.take(beamWidth)
            if (beams.all { it.finished }) break
        }
        val completed = beams.filter { it.finished }
        val pool = completed.ifEmpty { beams }
        return pool
            .sortedByDescending { it.logProb / it.ids.size.coerceAtLeast(1) }
            .map { it.ids.drop(1) }
            .filter { it.isNotEmpty() }
    }

    private fun lastLogits(encoderInputs: Map<String, ComerTensor>, ids: List<Int>): DoubleArray {
        val inputTensor = ComerTensor(
            intArrayOf(1, ids.size),
            LongArray(ids.size) { ids[it].toLong() }
        )
        val outputs = decoder.run(encoderInputs + ("input_ids" to inputTensor))
        val logits = outputs["logits"]?.floatArray()
            ?: error(EngineStrings.t("Декодер CoMER не вернул logits", "CoMER decoder did not return logits"))
        val vocabSize = vocab.vocabSize
        val expected = ids.size * vocabSize
        require(logits.size >= expected) {
            EngineStrings.t(
                ru = "Неожиданный размер logits: ${logits.size}, ожидалось $expected",
                en = "Unexpected logits size: ${logits.size}, expected $expected"
            )
        }
        val offset = (ids.size - 1) * vocabSize
        return DoubleArray(vocabSize) { logits[offset + it].toDouble() }
    }

    private fun logSoftmax(logits: DoubleArray): DoubleArray {
        var max = Double.NEGATIVE_INFINITY
        for (value in logits) if (value > max) max = value
        var sum = 0.0
        for (value in logits) sum += exp(value - max)
        val logSum = ln(sum)
        return DoubleArray(logits.size) { logits[it] - max - logSum }
    }

    private fun topK(values: DoubleArray, k: Int): IntArray =
        values.indices.sortedByDescending { values[it] }.take(k).toIntArray()

    override fun close() {
        runCatching { encoder.close() }
        runCatching { decoder.close() }
    }

    companion object {
        private const val REPEAT_LIMIT = 3
    }
}
