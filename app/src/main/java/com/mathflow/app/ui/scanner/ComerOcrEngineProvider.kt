package com.mathflow.app.ui.scanner

import android.content.Context
import com.mathflow.app.engine.ComerOcrEngine
import com.mathflow.app.engine.ComerVocab

/** Builds the CoMER OCR pipeline from the ONNX models bundled in `assets/models/comer`. */
object ComerOcrEngineProvider {

    fun create(context: Context): ComerOcrEngine {
        val appContext = context.applicationContext
        val vocab = appContext.assets.open("models/comer/vocab.json").use { input ->
            ComerVocab.fromJson(input.readBytes().decodeToString())
        }
        return ComerOcrEngine(
            encoder = OrtComerSession(appContext, "encoder_int8.onnx"),
            decoder = OrtComerSession(appContext, "decoder_int8.onnx"),
            vocab = vocab,
            defaultBeamWidth = 3
        )
    }
}
