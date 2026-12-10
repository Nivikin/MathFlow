package com.mathflow.app.engine

import com.mathflow.app.ui.navigation.OverlayBackStack
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class V32ArchitectureAndOcrTest {

    @Test
    fun overlayBackStackSupportsNestedMultiHopFlows() {
        val stack = OverlayBackStack<String>()
        assertTrue(stack.isEmpty)
        assertNull(stack.current)

        assertTrue(stack.push("LiveSheet"))
        assertFalse("Consecutive duplicate push must be ignored", stack.push("LiveSheet"))
        assertTrue(stack.push("Graph"))
        assertTrue(stack.push("Steps"))

        assertEquals(3, stack.depth)
        assertEquals("Steps", stack.current)
        assertEquals("Graph", stack.previous)

        assertEquals("Steps", stack.pop())
        assertEquals("Graph", stack.current)
        assertEquals("Graph", stack.pop())
        assertEquals("LiveSheet", stack.current)
        assertEquals("LiveSheet", stack.pop())
        assertTrue(stack.isEmpty)

        stack.push("Scanner")
        stack.replaceAll("Settings")
        assertEquals(1, stack.depth)
        assertEquals("Settings", stack.current)
        stack.clear()
        assertTrue(stack.isEmpty)
    }

    @Test
    fun laplacianSharpnessDistinguishesSharpEdgesFromBlurryFrame() {
        val w = 96
        val h = 64
        val flat = GrayImage(w, h, IntArray(w * h) { 180 })
        val sharpPx = IntArray(w * h) { 245 }
        for (y in 20..44) {
            for (x in 20..76) {
                if ((x / 4 + y / 4) % 2 == 0) sharpPx[y * w + x] = 20
            }
        }
        val sharp = GrayImage(w, h, sharpPx)
        val flatScore = ImagePreprocessor.estimateSharpness(flat)
        val sharpScore = ImagePreprocessor.estimateSharpness(sharp)
        assertTrue("Flat frame sharpness should be near 0, got $flatScore", flatScore < 5f)
        assertTrue("Sharp high-contrast frame should score > 40, got $sharpScore", sharpScore > 40f)
    }

    @Test
    fun comerBeamSearchSurfacesRunnerUpValidAlternativeExpression() = runBlocking {
        val vocab = ComerVocab(
            idxToWord = mapOf(
                0 to "<pad>",
                1 to "<sos>",
                2 to "<eos>",
                3 to "2",
                4 to "3",
                5 to "+",
                6 to "1"
            ),
            padId = 0,
            sosId = 1,
            eosId = 2,
            vocabSize = 7
        )
        val encoder = object : ComerSession {
            override fun run(inputs: Map<String, ComerTensor>): Map<String, ComerTensor> = mapOf(
                "encoder_features" to ComerTensor(intArrayOf(1, 2, 4), FloatArray(8)),
                "encoder_mask" to ComerTensor(intArrayOf(1, 2), BooleanArray(2) { false })
            )
            override fun close() {}
        }
        // Step 1: close logits between '2' (idx 3) and '3' (idx 4), then '+' (5), '1' (6), <eos> (2)
        val decoder = object : ComerSession {
            override fun run(inputs: Map<String, ComerTensor>): Map<String, ComerTensor> {
                val ids = inputs["input_ids"]!!.longArray()
                val seqLen = ids.size
                val logits = FloatArray(seqLen * vocab.vocabSize) { -8f }
                val base = (seqLen - 1) * vocab.vocabSize
                when (seqLen) {
                    1 -> {
                        logits[base + 3] = 5.0f // '2'
                        logits[base + 4] = 4.6f // '3' (close runner-up)
                    }
                    2 -> logits[base + 5] = 8.0f // '+'
                    3 -> logits[base + 6] = 8.0f // '1'
                    else -> logits[base + 2] = 8.0f // <eos>
                }
                return mapOf("logits" to ComerTensor(intArrayOf(1, seqLen, vocab.vocabSize), logits))
            }
            override fun close() {}
        }

        val w = 120
        val h = 60
        val px = IntArray(w * h) { 255 }
        for (y in 20..40) for (x in 30..90) if (y in 28..32) px[y * w + x] = 20
        val engine = ComerOcrEngine(encoder, decoder, vocab, maxDecodeSteps = 12, defaultBeamWidth = 2)
        val result = engine.recognize(GrayImage(w, h, px), beamWidth = 2)
        assertNotNull(result)
        assertEquals("2 + 1", result!!.reconstructedExpression)
        assertTrue(
            "Expected runner-up candidate '3 + 1' in ${result.alternativeExpressions}",
            "3 + 1" in result.alternativeExpressions
        )
    }
}
