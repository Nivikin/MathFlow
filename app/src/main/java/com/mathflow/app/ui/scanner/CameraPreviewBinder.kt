package com.mathflow.app.ui.scanner

import com.mathflow.app.ui.theme.currentLiquidPalette

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import android.net.Uri
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.mathflow.app.R
import com.mathflow.app.engine.ComerOcrEngine
import com.mathflow.app.engine.GraphEngine
import com.mathflow.app.engine.GrayImage
import com.mathflow.app.engine.ImagePreprocessor
import com.mathflow.app.engine.LatexMathParser
import com.mathflow.app.engine.MathDisplayFormatter
import com.mathflow.app.engine.OcrResult
import com.mathflow.app.engine.ScannedExpressionParser
import com.mathflow.app.engine.ScannedMathKind
import com.mathflow.app.engine.ValidationMode
import com.mathflow.app.input.MathFieldSerializer
import com.mathflow.app.ui.CalculatorKeyboardMode
import com.mathflow.app.ui.CalculatorViewModel
import com.mathflow.app.ui.MathFieldView
import com.mathflow.app.ui.components.LiquidHeaderActionPill
import com.mathflow.app.ui.components.LiquidPanelCard
import com.mathflow.app.ui.components.LiquidSegmentedSlider
import com.mathflow.app.ui.components.MathFlowChromeTokens
import com.mathflow.app.ui.components.MathFlowTopBar
import com.mathflow.app.ui.theme.liquidGlassBorderBrush
import com.mathflow.app.ui.theme.liquidGlassSurfaceColor
import java.nio.ByteBuffer
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.MutableState
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.CoroutineScope
import java.util.concurrent.ExecutorService

@Composable
internal fun CameraPreviewBinder(
    lifecycleOwner: LifecycleOwner,
    analysisExecutor: ExecutorService,
    scope: CoroutineScope,
    ocrEngine: ComerOcrEngine?,
    boxLeftFrac: Float,
    boxRightFrac: Float,
    latestHalfH: Float,
    latestViewW: Int,
    latestViewH: Int,
    latestCapturing: Boolean,
    liveBusy: AtomicBoolean,
    lastLiveScanMsState: MutableLongState,
    liveSharpnessState: MutableFloatState,
    livePreviewExprState: MutableState<String>,
    livePreviewKindState: MutableState<ScannedMathKind>,
    previewViewRefState: MutableState<PreviewView?>,
    boundCameraState: MutableState<Camera?>,
    imageCaptureState: MutableState<ImageCapture?>,
    hasFlashUnitState: MutableState<Boolean>,
    cameraErrorState: MutableState<String?>
) {
    var lastLiveScanMs by lastLiveScanMsState
    var liveSharpness by liveSharpnessState
    var livePreviewExpr by livePreviewExprState
    var livePreviewKind by livePreviewKindState
    var previewViewRef by previewViewRefState
    var boundCamera by boundCameraState
    var imageCapture by imageCaptureState
    var hasFlashUnit by hasFlashUnitState
    var cameraError by cameraErrorState

    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { ctx ->
            val previewView = PreviewView(ctx).apply {
                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                scaleType = PreviewView.ScaleType.FILL_CENTER
            }
            previewViewRef = previewView
            val providerFuture = ProcessCameraProvider.getInstance(ctx)
            providerFuture.addListener({
                runCatching {
                    val provider = providerFuture.get()
                    val preview = Preview.Builder().build().also {
                        it.surfaceProvider = previewView.surfaceProvider
                    }
                    val capture = ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                        .build()
                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                        .also { imageAnalysis ->
                            imageAnalysis.setAnalyzer(analysisExecutor) { proxy ->
                                val grayCrop = try {
                                    val now = SystemClock.elapsedRealtime()
                                    if (latestCapturing || now - lastLiveScanMs < 900L || !liveBusy.compareAndSet(false, true)) {
                                        null
                                    } else {
                                        lastLiveScanMs = now
                                        val (topF, botF) = reticleTopBottom(latestHalfH)
                                        extractYuvReticleGrayImage(
                                            image = proxy,
                                            previewViewWidth = latestViewW,
                                            previewViewHeight = latestViewH,
                                            leftFrac = boxLeftFrac,
                                            topFrac = topF,
                                            rightFrac = boxRightFrac,
                                            bottomFrac = botF
                                        )
                                    }
                                } catch (_: Throwable) {
                                    null
                                } finally {
                                    proxy.close()
                                }
                                if (grayCrop == null) {
                                    liveBusy.set(false)
                                    return@setAnalyzer
                                }
                                val sharpnessScore = ImagePreprocessor.estimateSharpness(grayCrop)
                                scope.launch {
                                    liveSharpness = sharpnessScore
                                    try {
                                        val res = runCatching { ocrEngine?.recognize(grayCrop, beamWidth = 1) }.getOrNull()
                                        if (res != null && res.parsed.isValid && res.parsed.cleanedExpression.isNotBlank()) {
                                            livePreviewExpr = res.parsed.cleanedExpression
                                            livePreviewKind = res.parsed.kind
                                        }
                                    } finally {
                                        liveBusy.set(false)
                                    }
                                }
                            }
                        }
                    val selector = if (provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) {
                        CameraSelector.DEFAULT_BACK_CAMERA
                    } else {
                        CameraSelector.DEFAULT_FRONT_CAMERA
                    }
                    provider.unbindAll()
                    val cam = provider.bindToLifecycle(lifecycleOwner, selector, preview, capture, analysis)
                    boundCamera = cam
                    imageCapture = capture
                    hasFlashUnit = cam.cameraInfo.hasFlashUnit()
                    cameraError = null
                    // Auto-focus immediately on the center of the formula scan window
                    previewView.post {
                        runCatching {
                            val cx = previewView.width * 0.5f
                            val cy = previewView.height * 0.44f
                            if (cx > 1f && cy > 1f) {
                                val pt = previewView.meteringPointFactory.createPoint(cx, cy)
                                val action = FocusMeteringAction.Builder(pt)
                                    .setAutoCancelDuration(3, TimeUnit.SECONDS)
                                    .build()
                                cam.cameraControl.startFocusAndMetering(action)
                            }
                        }
                    }
                }.onFailure { err ->
                    cameraError = err.localizedMessage ?: ctx.getString(R.string.scan_camera_unavailable_device)
                }
            }, ContextCompat.getMainExecutor(ctx))
            previewView
        }
    )
}

internal fun reticleTopBottom(halfH: Float): Pair<Float, Float> {
    val top = (0.44f - halfH).coerceAtLeast(0.14f)
    val bottom = (0.44f + halfH).coerceAtMost(0.74f).coerceAtLeast(top + 0.12f)
    return top to bottom
}

internal fun rotateBitmap90(src: Bitmap): Bitmap {
    val matrix = Matrix().apply { postRotate(90f) }
    return Bitmap.createBitmap(src, 0, 0, src.width, src.height, matrix, true)
}

internal fun invertBitmapColors(src: Bitmap): Bitmap {
    val w = src.width
    val h = src.height
    val pixels = IntArray(w * h)
    src.getPixels(pixels, 0, w, 0, 0, w, h)
    for (i in pixels.indices) {
        val c = pixels[i]
        val a = c and 0xFF000000.toInt()
        val r = 255 - ((c ushr 16) and 0xFF)
        val g = 255 - ((c ushr 8) and 0xFF)
        val b = 255 - (c and 0xFF)
        pixels[i] = a or (r shl 16) or (g shl 8) or b
    }
    return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
}

internal fun extractYuvReticleGrayImage(
    image: ImageProxy,
    previewViewWidth: Int,
    previewViewHeight: Int,
    leftFrac: Float,
    topFrac: Float,
    rightFrac: Float,
    bottomFrac: Float
): GrayImage? = runCatching {
    val planes = image.planes
    if (planes.isEmpty()) return null
    val yPlane = planes[0]
    val yBuf = yPlane.buffer
    val rowStride = yPlane.rowStride
    val pixelStride = yPlane.pixelStride
    val rawW = image.width
    val rawH = image.height
    val rot = ((image.imageInfo.rotationDegrees % 360) + 360) % 360

    val upW = if (rot == 90 || rot == 270) rawH else rawW
    val upH = if (rot == 90 || rot == 270) rawW else rawH

    val (visLeft, visTop, visW, visH) = if (previewViewWidth > 0 && previewViewHeight > 0) {
        val viewAspect = previewViewWidth.toFloat() / previewViewHeight.toFloat()
        val imgAspect = upW.toFloat() / upH.toFloat()
        if (imgAspect > viewAspect) {
            val vw = upH * viewAspect
            floatArrayOf((upW - vw) * 0.5f, 0f, vw, upH.toFloat())
        } else {
            val vh = upW / viewAspect
            floatArrayOf(0f, (upH - vh) * 0.5f, upW.toFloat(), vh)
        }
    } else {
        floatArrayOf(0f, 0f, upW.toFloat(), upH.toFloat())
    }

    val l = (visLeft + visW * leftFrac).roundToInt().coerceIn(0, upW - 2)
    val t = (visTop + visH * topFrac).roundToInt().coerceIn(0, upH - 2)
    val r = (visLeft + visW * rightFrac).roundToInt().coerceIn(l + 2, upW)
    val b = (visTop + visH * bottomFrac).roundToInt().coerceIn(t + 2, upH)
    val cropW = r - l
    val cropH = b - t
    val pixels = IntArray(cropW * cropH)

    val bufLimit = yBuf.limit()
    for (uy in 0 until cropH) {
        val py = t + uy
        val outOff = uy * cropW
        for (ux in 0 until cropW) {
            val px = l + ux
            val (sx, sy) = when (rot) {
                90 -> py to (rawH - 1 - px)
                180 -> (rawW - 1 - px) to (rawH - 1 - py)
                270 -> (rawW - 1 - py) to px
                else -> px to py
            }
            val bufIdx = sy * rowStride + sx * pixelStride
            pixels[outOff + ux] = if (bufIdx in 0 until bufLimit) yBuf.get(bufIdx).toInt() and 0xFF else 255
        }
    }
    GrayImage(cropW, cropH, pixels)
}.getOrNull()

internal fun decodeSampledBitmap(context: Context, uri: Uri, maxDim: Int): Bitmap? = runCatching {
    val orientation = context.contentResolver.openInputStream(uri)?.use { stream ->
        runCatching {
            ExifInterface(stream).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
    } ?: ExifInterface.ORIENTATION_NORMAL

    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (bounds.outWidth / sample > maxDim * 2 || bounds.outHeight / sample > maxDim * 2) {
        sample *= 2
    }
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    val decoded = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        ?: return null
    val rotDeg = when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> 90f
        ExifInterface.ORIENTATION_ROTATE_180 -> 180f
        ExifInterface.ORIENTATION_ROTATE_270 -> 270f
        else -> 0f
    }
    if (rotDeg == 0f) {
        decoded
    } else {
        val m = Matrix().apply { postRotate(rotDeg) }
        val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, m, true)
        if (rotated !== decoded) decoded.recycle()
        rotated
    }
}.getOrNull()

internal fun imageProxyToBitmap(image: ImageProxy): Bitmap? = runCatching {
    val planes = image.planes
    if (planes.size == 1) {
        val buffer: ByteBuffer = planes[0].buffer
        val bytes = ByteArray(buffer.remaining())
        buffer.get(bytes)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    } else {
        val yPlane = planes[0]
        val w = image.width
        val h = image.height
        val yBuf = yPlane.buffer
        val rowStride = yPlane.rowStride
        val pixelStride = yPlane.pixelStride
        val argb = IntArray(w * h)
        for (row in 0 until h) {
            val rowOff = row * rowStride
            val outOff = row * w
            for (col in 0 until w) {
                val lum = yBuf.get(rowOff + col * pixelStride).toInt() and 0xFF
                argb[outOff + col] = (0xFF shl 24) or (lum shl 16) or (lum shl 8) or lum
            }
        }
        Bitmap.createBitmap(argb, w, h, Bitmap.Config.ARGB_8888)
    }
}.getOrNull()