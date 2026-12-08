package com.mathflow.app.engine

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

class ComerOcrEngineTest {

    private class FakeSession(
        private val handler: (Map<String, ComerTensor>) -> Map<String, ComerTensor>
    ) : ComerSession {
        var calls = 0
        var closed = false
        override fun run(inputs: Map<String, ComerTensor>): Map<String, ComerTensor> {
            calls++
            return handler(inputs)
        }
        override fun close() {
            closed = true
        }
    }

    private fun testVocab(): ComerVocab {
        val words = mapOf(
            0 to "<pad>",
            1 to "<sos>",
            2 to "<eos>",
            3 to "\\frac",
            4 to "{",
            5 to "}",
            6 to "5",
            7 to "1",
            8 to "2",
            9 to "-",
            10 to "+",
            11 to "x",
            12 to "^"
        )
        return ComerVocab(words, padId = 0, sosId = 1, eosId = 2, vocabSize = 13)
    }

    private fun sampleInkImage(): GrayImage {
        val w = 160
        val h = 80
        val px = IntArray(w * h) { 255 }
        for (y in 24..54) {
            for (x in 30..130) {
                if (y in 38..41 || x in 50..56 || x in 100..106) {
                    px[y * w + x] = 20
                }
            }
        }
        return GrayImage(w, h, px)
    }

    @Test
    fun bundledVocabJsonParsesAll113Tokens() {
        val candidates = listOf(
            File("src/main/assets/models/comer/vocab.json"),
            File("app/src/main/assets/models/comer/vocab.json")
        )
        val vocabFile = candidates.firstOrNull { it.exists() }
        assertNotNull(vocabFile, "Bundled vocab.json must exist in assets/models/comer/")
        val vocab = ComerVocab.fromJson(vocabFile.readText())
        assertEquals(113, vocab.vocabSize)
        assertEquals(0, vocab.padId)
        assertEquals(1, vocab.sosId)
        assertEquals(2, vocab.eosId)
        assertEquals("\\frac", vocab.idxToWord[53])
        assertEquals("\\log", vocab.idxToWord[64])
        assertEquals("\\sqrt", vocab.idxToWord[74])
    }

    @Test
    fun preprocessorProducesValidCrohmeLayoutAndPaddingMask() {
        val input = ComerPreprocessor.prepare(sampleInkImage())
        assertNotNull(input)
        assertEquals(ComerPreprocessor.MODEL_HEIGHT, input.height)
        assertEquals(0, input.width % ComerPreprocessor.WIDTH_ALIGN)
        assertTrue(input.width in ComerPreprocessor.MIN_WIDTH..ComerPreprocessor.MAX_WIDTH)
        assertEquals(input.height * input.width, input.pixels.size)
        assertEquals(input.height * input.width, input.mask.size)
        // Inside content rectangle mask must be false (not padded); below contentHeight must be true
        assertEquals(false, input.mask[0])
        assertEquals(true, input.mask[(ComerPreprocessor.MODEL_HEIGHT - 1) * input.width])
        assertTrue(input.pixels.any { it > 0.5f }, "White ink strokes must appear on black canvas")
    }

    @Test
    fun preprocessorReturnsNullForBlankPaper() {
        val blank = GrayImage(64, 64, IntArray(64 * 64) { 255 })
        assertNull(ComerPreprocessor.prepare(blank))
    }

    @Test
    fun comerEngineDecodesFractionSubtractionWithGreedyAndBeamSearch() = runBlocking {
        val vocab = testVocab()
        // Target token sequence: \frac { 5 } { 1 2 } - \frac { 1 } { 1 2 } <eos>
        val targetSeq = listOf(3, 4, 6, 5, 4, 7, 8, 5, 9, 3, 4, 7, 5, 4, 7, 8, 5, 2)

        val encoder = FakeSession { inputs ->
            val pv = inputs["pixel_values"]!!
            assertEquals(4, pv.shape.size)
            assertEquals(1, pv.shape[0])
            assertEquals(1, pv.shape[1])
            mapOf(
                "encoder_features" to ComerTensor(intArrayOf(1, 4, 8), FloatArray(32)),
                "encoder_mask" to ComerTensor(intArrayOf(1, 4), BooleanArray(4) { false })
            )
        }
        val decoder = FakeSession { inputs ->
            val ids = inputs["input_ids"]!!.longArray()
            val seqLen = ids.size
            val logits = FloatArray(seqLen * vocab.vocabSize) { -5.0f }
            val nextIdx = targetSeq.getOrElse(seqLen - 1) { vocab.eosId }
            logits[(seqLen - 1) * vocab.vocabSize + nextIdx] = 10.0f
            mapOf("logits" to ComerTensor(intArrayOf(1, seqLen, vocab.vocabSize), logits))
        }

        val engine = ComerOcrEngine(encoder, decoder, vocab, maxDecodeSteps = 32, defaultBeamWidth = 2)
        val greedy = engine.recognize(sampleInkImage(), beamWidth = 1)
        assertNotNull(greedy)
        assertTrue(greedy.parsed.isValid, "Expected valid parsed result: ${greedy.parsed}")
        assertEquals("5/12 - 1/12", greedy.reconstructedExpression)
        assertTrue("\\frac" in greedy.latex)

        val beam = engine.recognize(sampleInkImage(), beamWidth = 2)
        assertNotNull(beam)
        assertEquals("5/12 - 1/12", beam.reconstructedExpression)

        engine.close()
        assertTrue(encoder.closed && decoder.closed)
    }
}
