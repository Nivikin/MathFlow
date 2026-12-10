package com.mathflow.app.ui.scanner

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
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

private enum class ScannerInputMode(val label: String) {
    CAMERA("РљР°РјРµСЂР°"),
    DRAW("Р РёСЃРѕРІР°С‚СЊ")
}

private val QUICK_FIX_TOKENS = listOf("x", "y", "^", "/", "в€љ(", "log(", ";", "=", "(", ")", "+", "-", "*")

private fun reticleTopBottom(halfH: Float): Pair<Float, Float> {
    val top = (0.44f - halfH).coerceAtLeast(0.14f)
    val bottom = (0.44f + halfH).coerceAtMost(0.74f).coerceAtLeast(top + 0.12f)
    return top to bottom
}

private fun rotateBitmap90(src: Bitmap): Bitmap {
    val matrix = Matrix().apply { postRotate(90f) }
    return Bitmap.createBitmap(src, 0, 0, src.width, src.height, matrix, true)
}

private fun invertBitmapColors(src: Bitmap): Bitmap {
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

@Composable
fun CameraScanScreen(
    angleMode: String,
    precision: Int,
    decimalSeparator: Char,
    onClose: () -> Unit,
    onSendToCalculator: (expression: String, algebraMode: Boolean) -> Unit,
    onOpenGraph: (expression: String) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    val ocrEngineLoad = remember { runCatching { ComerOcrEngineProvider.create(context) } }
    val ocrEngine = ocrEngineLoad.getOrNull()
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    LaunchedEffect(ocrEngine) {
        // Р¤РѕРЅРѕРІС‹Р№ РїСЂРѕРіСЂРµРІ ONNX-РјРѕРґРµР»РµР№ CoMER РїСЂРё РѕС‚РєСЂС‹С‚РёРё РєР°РјРµСЂС‹ (РїРµСЂРІС‹Р№ СЃРЅРёРјРѕРє СЃСЂР°Р±Р°С‚С‹РІР°РµС‚ Р±РµР· Р·Р°РґРµСЂР¶РєРё)
        runCatching { ocrEngine?.warmUp() }
    }
    DisposableEffect(ocrEngine) {
        onDispose {
            analysisExecutor.shutdownNow()
            runCatching { ocrEngine?.close() }
        }
    }

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    var permissionRequested by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        permissionRequested = true
    }

    var capturedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var ocrResult by remember { mutableStateOf<OcrResult?>(null) }
    var editableFormula by remember { mutableStateOf("") }
    var editableLatex by remember { mutableStateOf("") }
    var isProcessing by remember { mutableStateOf(false) }
    var statusError by remember { mutableStateOf<String?>(null) }

    // Р–РёРІРѕР№ РїСЂРµРґРїСЂРѕСЃРјРѕС‚СЂ С„РѕСЂРјСѓР»С‹ Рё РёРЅРґРёРєР°С‚РѕСЂ СЂРµР·РєРѕСЃС‚Рё РїСЂСЏРјРѕ РІ РІРёРґРѕРёСЃРєР°С‚РµР»Рµ
    var livePreviewExpr by remember { mutableStateOf("") }
    var livePreviewKind by remember { mutableStateOf(ScannedMathKind.INVALID) }
    var liveSharpness by remember { mutableFloatStateOf(40f) }
    val liveBusy = remember { AtomicBoolean(false) }
    var lastLiveScanMs by remember { mutableStateOf(0L) }

    // CameraX state
    var scannerMode by remember { mutableStateOf(ScannerInputMode.CAMERA) }
    var torchEnabled by remember { mutableStateOf(false) }
    var hasFlashUnit by remember { mutableStateOf(false) }
    var cameraError by remember { mutableStateOf<String?>(null) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var previewViewRef by remember { mutableStateOf<PreviewView?>(null) }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var previewWidthPx by remember { mutableIntStateOf(0) }
    var previewHeightPx by remember { mutableIntStateOf(0) }
    var zoomRatio by remember { mutableFloatStateOf(1f) }
    var focusIndicatorOffset by remember { mutableStateOf<Offset?>(null) }

    LaunchedEffect(focusIndicatorOffset) {
        if (focusIndicatorOffset != null) {
            delay(1050L)
            focusIndicatorOffset = null
        }
    }

    // Р РµРіСѓР»РёСЂСѓРµРјР°СЏ РІС‹СЃРѕС‚Р° СЂР°РјРєРё Р·Р°С…РІР°С‚Р° (0.08..0.32 РѕС‚ РІС‹СЃРѕС‚С‹ РІРёРґРѕРёСЃРєР°С‚РµР»СЏ)
    var boxHalfHeightFrac by remember { mutableFloatStateOf(0.14f) }
    val boxLeftFrac = 0.07f
    val boxRightFrac = 0.93f

    val latestHalfH by rememberUpdatedState(boxHalfHeightFrac)
    val latestViewW by rememberUpdatedState(previewWidthPx)
    val latestViewH by rememberUpdatedState(previewHeightPx)
    val latestCapturing by rememberUpdatedState(isProcessing || capturedBitmap != null)

    fun processBitmapForOcr(bmp: Bitmap) {
        scope.launch {
            isProcessing = true
            statusError = null
            val previous = capturedBitmap
            capturedBitmap = bmp
            if (previous != null && previous !== bmp && !previous.isRecycled) {
                previous.recycle()
            }
            if (ocrEngine == null) {
                statusError = ocrEngineLoad.exceptionOrNull()?.localizedMessage
                    ?: "РќРµ СѓРґР°Р»РѕСЃСЊ Р·Р°РіСЂСѓР·РёС‚СЊ РѕС„Р»Р°Р№РЅ-РјРѕРґРµР»СЊ СЂР°СЃРїРѕР·РЅР°РІР°РЅРёСЏ"
                isProcessing = false
                return@launch
            }
            val result = runCatching {
                val gray = withContext(Dispatchers.Default) {
                    ScannerImageUtils.bitmapToGrayImage(bmp, maxDimension = 1100)
                }
                ocrEngine.recognize(gray)
            }.onFailure { err ->
                statusError = "РћС€РёР±РєР° СЂР°СЃРїРѕР·РЅР°РІР°РЅРёСЏ: ${err.localizedMessage ?: "РїРѕРїСЂРѕР±СѓР№С‚Рµ РµС‰С‘ СЂР°Р·"}"
            }.getOrNull()
            ocrResult = result
            editableLatex = result?.latex.orEmpty()
            val recognized = result?.reconstructedExpression.orEmpty()
            // Р•СЃР»Рё live-СЃРєР°РЅРµСЂ Р·Р° РјРіРЅРѕРІРµРЅРёРµ РґРѕ СЃРЅРёРјРєР° СѓР¶Рµ РїРѕР№РјР°Р» РІР°Р»РёРґРЅСѓСЋ С„РѕСЂРјСѓР»Сѓ, Р° РєР°РґСЂ РїСЂРё РЅР°Р¶Р°С‚РёРё СЃРјР°Р·Р°Р»СЃСЏ вЂ” РїРѕРґСЃС‚СЂР°С…РѕРІС‹РІР°РµРј
            editableFormula = if (recognized.isNotBlank() && result?.parsed?.isValid == true) {
                recognized
            } else if (recognized.isBlank() && livePreviewExpr.isNotBlank()) {
                livePreviewExpr
            } else {
                recognized
            }
            if (editableFormula.isBlank()) {
                statusError = "Р¤РѕСЂРјСѓР»Р° РЅРµ СЂР°СЃРїРѕР·РЅР°РЅР°. РџРѕРґРЅРµСЃРёС‚Рµ РєР°РјРµСЂСѓ Р±Р»РёР¶Рµ РёР»Рё РІРІРµРґРёС‚Рµ РІСЂСѓС‡РЅСѓСЋ РЅРёР¶Рµ."
            }
            isProcessing = false
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                isProcessing = true
                statusError = null
                val decoded = withContext(Dispatchers.IO) { decodeSampledBitmap(context, uri, maxDim = 1500) }
                if (decoded != null) {
                    processBitmapForOcr(decoded)
                } else {
                    isProcessing = false
                    statusError = "РќРµ СѓРґР°Р»РѕСЃСЊ РѕС‚РєСЂС‹С‚СЊ РІС‹Р±СЂР°РЅРЅРѕРµ РёР·РѕР±СЂР°Р¶РµРЅРёРµ"
                }
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            capturedBitmap?.let { if (!it.isRecycled) it.recycle() }
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        if (capturedBitmap != null) {
            ScanReviewContent(
                bitmap = capturedBitmap!!,
                ocrResult = ocrResult,
                editableFormula = editableFormula,
                onFormulaChange = { editableFormula = it },
                latexText = editableLatex,
                onLatexChange = { value ->
                    editableLatex = value
                    val parsedLatex = LatexMathParser.parse(value)
                    if (parsedLatex.mathFlow.isNotBlank()) {
                        editableFormula = parsedLatex.mathFlow
                    }
                },
                isProcessing = isProcessing,
                statusError = statusError,
                angleMode = angleMode,
                precision = precision,
                decimalSeparator = decimalSeparator,
                onRetake = {
                    val old = capturedBitmap
                    capturedBitmap = null
                    ocrResult = null
                    editableFormula = ""
                    editableLatex = ""
                    statusError = null
                    if (old != null && !old.isRecycled) old.recycle()
                },
                onCropAndRescan = { leftF, topF, rightF, bottomF ->
                    val src = capturedBitmap
                    if (src != null && !src.isRecycled) {
                        val x0 = (src.width * leftF).roundToInt().coerceIn(0, src.width - 2)
                        val y0 = (src.height * topF).roundToInt().coerceIn(0, src.height - 2)
                        val x1 = (src.width * rightF).roundToInt().coerceIn(x0 + 2, src.width)
                        val y1 = (src.height * bottomF).roundToInt().coerceIn(y0 + 2, src.height)
                        val cropped = Bitmap.createBitmap(src, x0, y0, x1 - x0, y1 - y0)
                        processBitmapForOcr(cropped)
                    }
                },
                onRotateAndRescan = {
                    val src = capturedBitmap
                    if (src != null && !src.isRecycled) {
                        scope.launch {
                            val rotated = withContext(Dispatchers.Default) { rotateBitmap90(src) }
                            processBitmapForOcr(rotated)
                        }
                    }
                },
                onInvertAndRescan = {
                    val src = capturedBitmap
                    if (src != null && !src.isRecycled) {
                        scope.launch {
                            val inverted = withContext(Dispatchers.Default) { invertBitmapColors(src) }
                            processBitmapForOcr(inverted)
                        }
                    }
                },
                onPickGallery = { galleryLauncher.launch("image/*") },
                onClose = onClose,
                onSendToCalculator = onSendToCalculator,
                onOpenGraph = onOpenGraph
            )
        } else if (scannerMode == ScannerInputMode.DRAW) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(onClick = onClose, modifier = Modifier.size(42.dp)) {
                        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "РќР°Р·Р°Рґ")
                    }
                    LiquidSegmentedSlider(
                        options = ScannerInputMode.entries,
                        selected = scannerMode,
                        label = { it.label },
                        onSelect = { scannerMode = it },
                        modifier = Modifier.weight(1f),
                        height = 36.dp,
                        cornerRadius = 16.dp,
                        fontSize = 12.sp
                    )
                    Spacer(modifier = Modifier.size(42.dp))
                }
                HandwritingMathPad(
                    ocrEngine = ocrEngine,
                    angleMode = angleMode,
                    precision = precision,
                    decimalSeparator = decimalSeparator,
                    onSendToCalculator = onSendToCalculator,
                    onOpenGraph = onOpenGraph,
                    modifier = Modifier.weight(1f)
                )
            }
        } else if (!hasCameraPermission) {
            ScannerPermissionView(
                permissionRequested = permissionRequested,
                onRequestCamera = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                onPickGallery = { galleryLauncher.launch("image/*") },
                onClose = onClose
            )
        } else {
            // Live CameraX viewfinder with real-time formula preview
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .onSizeChanged { sz ->
                        previewWidthPx = sz.width
                        previewHeightPx = sz.height
                    }
            ) {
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
                                cameraError = err.localizedMessage ?: "РљР°РјРµСЂР° РЅРµРґРѕСЃС‚СѓРїРЅР° РЅР° СЌС‚РѕРј СѓСЃС‚СЂРѕР№СЃС‚РІРµ"
                            }
                        }, ContextCompat.getMainExecutor(ctx))
                        previewView
                    }
                )

                // Darkened overlay with crisp EvenOdd scan window + sharpness-colored focus corners
                val accentColor = MaterialTheme.colorScheme.primary
                val reticleColor = when {
                    liveSharpness >= 32f -> Color(0xFF34D399) // Crisp focus (emerald)
                    liveSharpness < 16f -> Color(0xFFFBBF24)  // Blurry / out-of-focus (amber)
                    else -> accentColor
                }
                val maskPath = remember { Path() }
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(boundCamera, previewViewRef) {
                            detectTapGestures { tapOffset ->
                                focusIndicatorOffset = tapOffset
                                val pv = previewViewRef ?: return@detectTapGestures
                                val cam = boundCamera ?: return@detectTapGestures
                                runCatching {
                                    val pt = pv.meteringPointFactory.createPoint(tapOffset.x, tapOffset.y)
                                    val action = FocusMeteringAction.Builder(pt)
                                        .setAutoCancelDuration(3, TimeUnit.SECONDS)
                                        .build()
                                    cam.cameraControl.startFocusAndMetering(action)
                                }
                            }
                        }
                        .pointerInput(boundCamera) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                if (kotlin.math.abs(zoom - 1f) > 0.01f) {
                                    val cam = boundCamera
                                    val state = cam?.cameraInfo?.zoomState?.value
                                    val minZ = state?.minZoomRatio ?: 1f
                                    val maxZ = (state?.maxZoomRatio ?: 4f).coerceAtMost(5f)
                                    val nextZ = (zoomRatio * zoom).coerceIn(minZ, maxZ)
                                    zoomRatio = nextZ
                                    runCatching { cam?.cameraControl?.setZoomRatio(nextZ) }
                                } else if (kotlin.math.abs(pan.y) > kotlin.math.abs(pan.x)) {
                                    val delta = pan.y / size.height.toFloat().coerceAtLeast(1f)
                                    boxHalfHeightFrac = (boxHalfHeightFrac + delta * 0.65f).coerceIn(0.08f, 0.30f)
                                }
                            }
                        }
                ) {
                    val l = size.width * boxLeftFrac
                    val r = size.width * boxRightFrac
                    val (topF, botF) = reticleTopBottom(boxHalfHeightFrac)
                    val t = size.height * topF
                    val b = size.height * botF
                    val radius = 18.dp.toPx()

                    maskPath.reset()
                    maskPath.fillType = PathFillType.EvenOdd
                    maskPath.addRect(Rect(0f, 0f, size.width, size.height))
                    maskPath.addRoundRect(RoundRect(l, t, r, b, CornerRadius(radius, radius)))
                    drawPath(maskPath, Color.Black.copy(alpha = 0.56f))

                    val strokeW = 3.2.dp.toPx()
                    val cornerLen = 24.dp.toPx()
                    drawLine(reticleColor, Offset(l, t + cornerLen), Offset(l, t), strokeW, StrokeCap.Round)
                    drawLine(reticleColor, Offset(l, t), Offset(l + cornerLen, t), strokeW, StrokeCap.Round)
                    drawLine(reticleColor, Offset(r - cornerLen, t), Offset(r, t), strokeW, StrokeCap.Round)
                    drawLine(reticleColor, Offset(r, t), Offset(r, t + cornerLen), strokeW, StrokeCap.Round)
                    drawLine(reticleColor, Offset(l, b - cornerLen), Offset(l, b), strokeW, StrokeCap.Round)
                    drawLine(reticleColor, Offset(l, b), Offset(l + cornerLen, b), strokeW, StrokeCap.Round)
                    drawLine(reticleColor, Offset(r - cornerLen, b), Offset(r, b), strokeW, StrokeCap.Round)
                    drawLine(reticleColor, Offset(r, b), Offset(r, b - cornerLen), strokeW, StrokeCap.Round)

                    focusIndicatorOffset?.let { pt ->
                        drawCircle(
                            color = accentColor,
                            radius = 28.dp.toPx(),
                            center = pt,
                            style = Stroke(width = 2.dp.toPx())
                        )
                        drawCircle(
                            color = Color.White.copy(alpha = 0.85f),
                            radius = 4.dp.toPx(),
                            center = pt
                        )
                    }
                }

                // Top controls (Mode switcher РљР°РјРµСЂР° | Р РёСЃРѕРІР°С‚СЊ + clean vector flash icon)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            onClick = onClose,
                            shape = CircleShape,
                            color = Color.Black.copy(alpha = 0.50f),
                            contentColor = Color.White,
                            modifier = Modifier.size(42.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "РќР°Р·Р°Рґ")
                            }
                        }
                        LiquidSegmentedSlider(
                            options = ScannerInputMode.entries,
                            selected = scannerMode,
                            label = { it.label },
                            onSelect = { scannerMode = it },
                            modifier = Modifier.weight(1f),
                            height = 36.dp,
                            cornerRadius = 16.dp,
                            fontSize = 12.sp
                        )
                        if (hasFlashUnit) {
                            Surface(
                                onClick = {
                                    val next = !torchEnabled
                                    torchEnabled = next
                                    boundCamera?.cameraControl?.enableTorch(next)
                                },
                                shape = CircleShape,
                                color = if (torchEnabled) accentColor else Color.Black.copy(alpha = 0.50f),
                                contentColor = Color.White,
                                modifier = Modifier.size(42.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        painter = painterResource(if (torchEnabled) R.drawable.ic_flash_on else R.drawable.ic_flash_off),
                                        contentDescription = if (torchEnabled) "Р’С‹РєР»СЋС‡РёС‚СЊ РІСЃРїС‹С€РєСѓ" else "Р’РєР»СЋС‡РёС‚СЊ РІСЃРїС‹С€РєСѓ",
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        } else {
                            Spacer(modifier = Modifier.size(42.dp))
                        }
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "РўР°Рї вЂ” С„РѕРєСѓСЃ В· Р©РёРїРѕРє вЂ” Р·СѓРј В· РџРѕС‚СЏРЅРёС‚Рµ СЂР°РјРєСѓ",
                            color = Color.White.copy(alpha = 0.80f),
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (zoomRatio > 1.06f) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = Color.Black.copy(alpha = 0.55f),
                                contentColor = Color.White
                            ) {
                                Text(
                                    text = String.format(Locale.ROOT, "%.1fГ—", zoomRatio),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }

                cameraError?.let { err ->
                    Surface(
                        modifier = Modifier.align(Alignment.Center).padding(24.dp),
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text("РљР°РјРµСЂР° РЅРµРґРѕСЃС‚СѓРїРЅР°", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                            Button(onClick = { galleryLauncher.launch("image/*") }) {
                                Text("Р’С‹Р±СЂР°С‚СЊ С„РѕС‚Рѕ РёР· РіР°Р»РµСЂРµРё")
                            }
                        }
                    }
                }

                // Bottom area: Live real-time 2D formula preview pill + clean Shutter Bar
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    if (livePreviewExpr.isNotBlank()) {
                        val isLiveAlgebra = livePreviewKind == ScannedMathKind.EQUATION ||
                            livePreviewKind == ScannedMathKind.LINEAR_SYSTEM ||
                            Regex("""(?<![a-zA-Z])[xy](?![a-zA-Z0-9])""").containsMatchIn(livePreviewExpr)
                        val liveEval = remember(livePreviewExpr, angleMode, precision, decimalSeparator, isLiveAlgebra) {
                            CalculatorViewModel.validateAndEvaluate(
                                expression = livePreviewExpr,
                                angleMode = angleMode,
                                precision = precision,
                                decimalSeparator = decimalSeparator,
                                mode = if (isLiveAlgebra) CalculatorKeyboardMode.ALGEBRA else CalculatorKeyboardMode.BASIC,
                                validationMode = if (isLiveAlgebra) ValidationMode.ALGEBRA else ValidationMode.NUMERIC
                            )
                        }
                        val liveDoc = remember(livePreviewExpr) {
                            if ('\n' in livePreviewExpr) null
                            else runCatching { MathFieldSerializer.fromTextForDisplay(livePreviewExpr) }.getOrNull()
                        }
                        Surface(
                            onClick = { onSendToCalculator(livePreviewExpr, isLiveAlgebra) },
                            shape = RoundedCornerShape(20.dp),
                            color = Color(0xE6161B26),
                            contentColor = Color.White,
                            border = BorderStroke(1.dp, accentColor.copy(alpha = 0.55f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "РџСЂРµРґРїСЂРѕСЃРјРѕС‚СЂ В· РЅР°Р¶РјРёС‚Рµ РґР»СЏ СЂРµС€РµРЅРёСЏ",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White.copy(alpha = 0.72f)
                                    )
                                    if (liveDoc != null) {
                                        MathFieldView(
                                            document = liveDoc,
                                            serializedText = livePreviewExpr,
                                            compact = true,
                                            onMoveCursor = { _, _ -> },
                                            modifier = Modifier.fillMaxWidth(),
                                            readOnly = true,
                                            textSize = 18.sp,
                                            textColor = Color.White
                                        )
                                    } else {
                                        Text(
                                            text = MathDisplayFormatter.format(livePreviewExpr, decimalSeparator),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = Color.White,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    val ans = liveEval.primary.takeIf { it.isNotBlank() }
                                    if (ans != null) {
                                        Text(
                                            text = "= ${MathDisplayFormatter.format(ans, decimalSeparator)}",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = accentColor,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = accentColor,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                ) {
                                    Text(
                                        text = "Р РµС€РёС‚СЊ",
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }

                    // Bottom capture bar (Gallery on left, clean dual-ring Shutter centered, balanced spacer on right)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            onClick = { galleryLauncher.launch("image/*") },
                            shape = RoundedCornerShape(16.dp),
                            color = Color.Black.copy(alpha = 0.58f),
                            contentColor = Color.White,
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)),
                            modifier = Modifier.width(88.dp)
                        ) {
                            Text(
                                text = "Р“Р°Р»РµСЂРµСЏ",
                                modifier = Modifier.padding(vertical = 10.dp),
                                style = MaterialTheme.typography.labelLarge,
                                textAlign = TextAlign.Center
                            )
                        }

                        // Classic clean dual-ring camera shutter button
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(74.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.20f))
                                .clickable(enabled = !isProcessing) {
                                    val capture = imageCapture ?: return@clickable
                                    isProcessing = true
                                    val viewW = previewWidthPx
                                    val viewH = previewHeightPx
                                    val halfH = boxHalfHeightFrac
                                    val executor = ContextCompat.getMainExecutor(context)
                                    capture.takePicture(
                                        executor,
                                        object : ImageCapture.OnImageCapturedCallback() {
                                            override fun onCaptureSuccess(image: ImageProxy) {
                                                val rotation = image.imageInfo.rotationDegrees
                                                scope.launch {
                                                    val cropped = withContext(Dispatchers.Default) {
                                                        val rawBmp = imageProxyToBitmap(image)
                                                        image.close()
                                                        if (rawBmp == null) null
                                                        else {
                                                            val (topF, botF) = reticleTopBottom(halfH)
                                                            val res = ScannerImageUtils.rotateAndCropViewportReticle(
                                                                source = rawBmp,
                                                                rotationDegrees = rotation,
                                                                previewViewWidth = viewW,
                                                                previewViewHeight = viewH,
                                                                leftFrac = boxLeftFrac,
                                                                topFrac = topF,
                                                                rightFrac = boxRightFrac,
                                                                bottomFrac = botF
                                                            )
                                                            if (res !== rawBmp) rawBmp.recycle()
                                                            res
                                                        }
                                                    }
                                                    if (cropped != null) {
                                                        processBitmapForOcr(cropped)
                                                    } else {
                                                        isProcessing = false
                                                        statusError = "РќРµ СѓРґР°Р»РѕСЃСЊ РїРѕР»СѓС‡РёС‚СЊ РєР°РґСЂ СЃ РєР°РјРµСЂС‹"
                                                    }
                                                }
                                            }

                                            override fun onError(exception: ImageCaptureException) {
                                                isProcessing = false
                                                statusError = exception.localizedMessage ?: "РћС€РёР±РєР° СЃСЉС‘РјРєРё"
                                            }
                                        }
                                    )
                                }
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = Color.Transparent,
                                border = BorderStroke(3.dp, Color.White),
                                modifier = Modifier.size(70.dp)
                            ) {}
                            Surface(
                                shape = CircleShape,
                                color = Color.White,
                                modifier = Modifier.size(56.dp)
                            ) {
                                if (isProcessing) {
                                    Box(contentAlignment = Alignment.Center) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(26.dp),
                                            strokeWidth = 2.8.dp,
                                            color = accentColor
                                        )
                                    }
                                }
                            }
                        }

                        // РЎРёРјРјРµС‚СЂРёС‡РЅС‹Р№ РїСѓСЃС‚РѕР№ СЃРїРµР№СЃРµСЂ РІРјРµСЃС‚Рѕ РЅРµРЅСѓР¶РЅРѕР№ РїР»Р°С€РєРё "100% РѕС„Р»Р°Р№РЅ"
                        Spacer(modifier = Modifier.width(88.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun ScannerPermissionView(
    permissionRequested: Boolean,
    onRequestCamera: () -> Unit,
    onPickGallery: () -> Unit,
    onClose: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.background.red < 0.5f && colorScheme.background.green < 0.5f
    val isAmoled = colorScheme.background == Color.Black
    val cardSurface = remember(colorScheme, isDark, isAmoled) {
        liquidGlassSurfaceColor(colorScheme, isDark, isAmoled, alpha = if (isDark) 0.78f else 0.92f)
    }
    val cardBorder = remember(isDark) { liquidGlassBorderBrush(isDark) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose, modifier = Modifier.size(44.dp)) {
                Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "РќР°Р·Р°Рґ")
            }
            Text(
                text = "РЎРєР°РЅРµСЂ С„РѕСЂРјСѓР»",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 6.dp)
            )
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = cardSurface,
                border = BorderStroke(1.dp, cardBorder)
            ) {
                Column(
                    modifier = Modifier.padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = colorScheme.primary.copy(alpha = 0.14f),
                        modifier = Modifier.size(64.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painterResource(R.drawable.ic_camera_scan),
                                contentDescription = null,
                                tint = colorScheme.primary,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    }
                    Text(
                        text = "Р Р°СЃРїРѕР·РЅР°РІР°РЅРёРµ С„РѕСЂРјСѓР» РѕС„Р»Р°Р№РЅ",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "РљР°РјРµСЂР° РёСЃРїРѕР»СЊР·СѓРµС‚СЃСЏ С‚РѕР»СЊРєРѕ РґР»СЏ СЃСЉС‘РјРєРё С„РѕСЂРјСѓР». " +
                            "Р Р°СЃРїРѕР·РЅР°РІР°РЅРёРµ РґСЂРѕР±РµР№, СЃС‚РµРїРµРЅРµР№, Р»РѕРіР°СЂРёС„РјРѕРІ, СѓСЂР°РІРЅРµРЅРёР№ Рё СЃРёСЃС‚РµРј РІС‹РїРѕР»РЅСЏРµС‚СЃСЏ Р»РѕРєР°Р»СЊРЅРѕ РЅР° СѓСЃС‚СЂРѕР№СЃС‚РІРµ Р±РµР· РёРЅС‚РµСЂРЅРµС‚Р°.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    if (permissionRequested) {
                        Text(
                            text = "Р”РѕСЃС‚СѓРї Рє РєР°РјРµСЂРµ РЅРµ РІС‹РґР°РЅ. Р’С‹ РјРѕР¶РµС‚Рµ СЂР°Р·СЂРµС€РёС‚СЊ РµРіРѕ РІ РЅР°СЃС‚СЂРѕР№РєР°С… РёР»Рё РІС‹Р±СЂР°С‚СЊ С„РѕС‚Рѕ РёР· РіР°Р»РµСЂРµРё.",
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.error,
                            textAlign = TextAlign.Center
                        )
                    }
                    Button(
                        onClick = onRequestCamera,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text("Р Р°Р·СЂРµС€РёС‚СЊ РєР°РјРµСЂСѓ")
                    }
                    OutlinedButton(
                        onClick = onPickGallery,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text("Р’С‹Р±СЂР°С‚СЊ С„РѕС‚Рѕ РёР· РіР°Р»РµСЂРµРё")
                    }
                }
            }
        }
    }
}

/**
 * РџСЂСЏРјРѕРµ РёР·РІР»РµС‡РµРЅРёРµ GrayImage РёР· Y-РїР»РѕСЃРєРѕСЃС‚Рё РєР°РґСЂР° CameraX ImageAnalysis СЃ СѓС‡С‘С‚РѕРј РїРѕРІРѕСЂРѕС‚Р°
 * Рё С†РµРЅС‚СЂР°Р»СЊРЅРѕРіРѕ РєСЂРѕРїР° FILL_CENTER (0 РїСЂРѕРјРµР¶СѓС‚РѕС‡РЅС‹С… Bitmap-Р°Р»Р»РѕРєР°С†РёР№).
 */
private fun extractYuvReticleGrayImage(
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

private fun decodeSampledBitmap(context: Context, uri: Uri, maxDim: Int): Bitmap? = runCatching {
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

private fun imageProxyToBitmap(image: ImageProxy): Bitmap? = runCatching {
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
