package com.mathflow.app.ui.scanner

import ai.onnxruntime.OnnxJavaType
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import com.mathflow.app.engine.ComerSession
import com.mathflow.app.engine.ComerTensor
import com.mathflow.app.engine.EngineStrings
import java.io.File
import java.nio.ByteBuffer
import java.nio.FloatBuffer
import java.nio.LongBuffer

/**
 * ONNX Runtime implementation of [ComerSession]. Models are loaded lazily from the APK assets
 * on the first inference call, so creating the scanner screen stays cheap.
 */
class OrtComerSession(
    private val context: Context,
    private val assetName: String
) : ComerSession {

    private val lock = Any()
    private var session: OrtSession? = null
    @Volatile
    private var closed = false
    private val environment: OrtEnvironment by lazy { OrtEnvironment.getEnvironment() }

    override fun warmUp() {
        synchronized(lock) {
            if (closed) return
            session()
        }
    }

    override fun run(inputs: Map<String, ComerTensor>): Map<String, ComerTensor> = synchronized(lock) {
        if (closed) throw IllegalStateException(
            EngineStrings.t("ONNX-сессия уже закрыта", "ONNX session is already closed")
        )
        val ortSession = session()
        val created = LinkedHashMap<String, OnnxTensor>(inputs.size)
        try {
            for ((name, tensor) in inputs) {
                created[name] = tensor.toOnnxTensor()
            }
            ortSession.run(created).use { result ->
                val outputs = LinkedHashMap<String, ComerTensor>()
                for (name in ortSession.outputNames) {
                    val value = result.get(name).orElse(null) ?: continue
                    if (value is OnnxTensor) {
                        outputs[name] = value.toComerTensor()
                    }
                }
                outputs
            }
        } finally {
            created.values.forEach { runCatching { it.close() } }
        }
    }

    private fun session(): OrtSession {
        return session ?: createSession().also { session = it }
    }

    private fun createSession(): OrtSession {
        // Copy asset once to cacheDir so ONNX Runtime can mmap the model file without doubling Java heap.
        val modelDir = File(context.cacheDir, "comer").apply { mkdirs() }
        val modelFile = File(modelDir, assetName)
        val assetPath = "models/comer/$assetName"
        val expectedBytes = runCatching { context.assets.openFd(assetPath).use { it.length } }.getOrDefault(-1L)
        if (!modelFile.exists() || (expectedBytes > 0L && modelFile.length() != expectedBytes) || modelFile.length() == 0L) {
            context.assets.open(assetPath).use { input ->
                modelFile.outputStream().use { output -> input.copyTo(output) }
            }
        }
        val options = OrtSession.SessionOptions()
        return try {
            options.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            options.setIntraOpNumThreads(2)
            options.setInterOpNumThreads(1)
            environment.createSession(modelFile.absolutePath, options)
        } finally {
            options.close()
        }
    }

    private fun ComerTensor.toOnnxTensor(): OnnxTensor {
        val longShape = LongArray(shape.size) { shape[it].toLong() }
        return when (val payload = data) {
            is FloatArray -> OnnxTensor.createTensor(environment, FloatBuffer.wrap(payload), longShape)
            is LongArray -> OnnxTensor.createTensor(environment, LongBuffer.wrap(payload), longShape)
            is BooleanArray -> {
                val buffer = ByteBuffer.allocateDirect(payload.size).apply {
                    for (value in payload) put(if (value) 1 else 0)
                    rewind()
                }
                OnnxTensor.createTensor(environment, buffer, longShape, OnnxJavaType.BOOL)
            }
            else -> error(
                EngineStrings.t(
                    "Неподдерживаемый входной тензор: ${payload::class.simpleName}",
                    "Unsupported input tensor: ${payload::class.simpleName}"
                )
            )
        }
    }

    private fun OnnxTensor.toComerTensor(): ComerTensor {
        val tensorInfo = this.info
        val tensorShape = IntArray(tensorInfo.shape.size) { tensorInfo.shape[it].toInt() }
        return when (tensorInfo.type) {
            OnnxJavaType.FLOAT -> {
                val buffer = floatBuffer
                val payload = FloatArray(buffer.remaining())
                buffer.get(payload)
                ComerTensor(tensorShape, payload)
            }
            OnnxJavaType.INT64 -> {
                val buffer = longBuffer
                val payload = LongArray(buffer.remaining())
                buffer.get(payload)
                ComerTensor(tensorShape, payload)
            }
            OnnxJavaType.BOOL -> {
                val buffer = byteBuffer
                val payload = BooleanArray(buffer.remaining()) { buffer.get(it) != 0.toByte() }
                ComerTensor(tensorShape, payload)
            }
            else -> error(
                EngineStrings.t(
                    "Неподдерживаемый выходной тип ONNX: ${tensorInfo.type}",
                    "Unsupported ONNX output type: ${tensorInfo.type}"
                )
            )
        }
    }

    override fun close() {
        synchronized(lock) {
            closed = true
            runCatching { session?.close() }
            session = null
        }
    }
}
