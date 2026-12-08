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
    CAMERA("Камера"),
    DRAW("Рисовать")
}

private val QUICK_FIX_TOKENS = listOf("x", "y", "^", "/", "√(", "log(", ";", "=", "(", ")", "+", "-", "*")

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
        // Фоновый прогрев ONNX-моделей CoMER при открытии камеры (первый снимок срабатывает без задержки)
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

    // Живой предпросмотр формулы прямо в видоискателе (до нажатия кнопки затвора)
    var livePreviewExpr by remember { mutableStateOf("") }
    var livePreviewKind by remember { mutableStateOf(ScannedMathKind.INVALID) }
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

    // Регулируемая высота рамки захвата (0.08..0.32 от высоты видоискателя)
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
                    ?: "Не удалось загрузить офлайн-модель распознавания"
                isProcessing = false
                return@launch
            }
            val result = runCatching {
                val gray = withContext(Dispatchers.Default) {
                    ScannerImageUtils.bitmapToGrayImage(bmp, maxDimension = 1100)
                }
                ocrEngine.recognize(gray)
            }.onFailure { err ->
                statusError = "Ошибка распознавания: ${err.localizedMessage ?: "попробуйте ещё раз"}"
            }.getOrNull()
            ocrResult = result
            editableLatex = result?.latex.orEmpty()
            val recognized = result?.reconstructedExpression.orEmpty()
            // Если live-сканер за мгновение до снимка уже поймал валидную формулу, а кадр при нажатии смазался — подстраховываем
            editableFormula = if (recognized.isNotBlank() && result?.parsed?.isValid == true) {
                recognized
            } else if (recognized.isBlank() && livePreviewExpr.isNotBlank()) {
                livePreviewExpr
            } else {
                recognized
            }
            if (editableFormula.isBlank()) {
                statusError = "Формула не распознана. Поднесите камеру ближе или введите вручную ниже."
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
                    statusError = "Не удалось открыть выбранное изображение"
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
                        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Назад")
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
                                            scope.launch {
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
                                cameraError = err.localizedMessage ?: "Камера недоступна на этом устройстве"
                            }
                        }, ContextCompat.getMainExecutor(ctx))
                        previewView
                    }
                )

                // Darkened overlay with crisp EvenOdd scan window + Tap-to-Focus + Pinch-to-Zoom + vertical resize
                val accentColor = MaterialTheme.colorScheme.primary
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
                    drawLine(accentColor, Offset(l, t + cornerLen), Offset(l, t), strokeW, StrokeCap.Round)
                    drawLine(accentColor, Offset(l, t), Offset(l + cornerLen, t), strokeW, StrokeCap.Round)
                    drawLine(accentColor, Offset(r - cornerLen, t), Offset(r, t), strokeW, StrokeCap.Round)
                    drawLine(accentColor, Offset(r, t), Offset(r, t + cornerLen), strokeW, StrokeCap.Round)
                    drawLine(accentColor, Offset(l, b - cornerLen), Offset(l, b), strokeW, StrokeCap.Round)
                    drawLine(accentColor, Offset(l, b), Offset(l + cornerLen, b), strokeW, StrokeCap.Round)
                    drawLine(accentColor, Offset(r - cornerLen, b), Offset(r, b), strokeW, StrokeCap.Round)
                    drawLine(accentColor, Offset(r, b), Offset(r, b - cornerLen), strokeW, StrokeCap.Round)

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

                // Top controls (Mode switcher Камера | Рисовать + clean vector flash icon)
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
                                Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Назад")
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
                                        contentDescription = if (torchEnabled) "Выключить вспышку" else "Включить вспышку",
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
                            text = "Тап — фокус · Щипок — зум · Потяните рамку",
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
                                    text = String.format(Locale.ROOT, "%.1f×", zoomRatio),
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
                            Text("Камера недоступна", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                            Button(onClick = { galleryLauncher.launch("image/*") }) {
                                Text("Выбрать фото из галереи")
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
                                        text = "Предпросмотр · нажмите для решения",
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
                                        text = "Решить",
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
                                text = "Галерея",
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
                                                        statusError = "Не удалось получить кадр с камеры"
                                                    }
                                                }
                                            }

                                            override fun onError(exception: ImageCaptureException) {
                                                isProcessing = false
                                                statusError = exception.localizedMessage ?: "Ошибка съёмки"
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

                        // Симметричный пустой спейсер вместо ненужной плашки "100% офлайн"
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
                Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Назад")
            }
            Text(
                text = "Сканер формул",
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
                        text = "Распознавание формул офлайн",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "Камера используется только для съёмки формул. " +
                            "Распознавание дробей, степеней, логарифмов, уравнений и систем выполняется локально на устройстве без интернета.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    if (permissionRequested) {
                        Text(
                            text = "Доступ к камере не выдан. Вы можете разрешить его в настройках или выбрать фото из галереи.",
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
                        Text("Разрешить камеру")
                    }
                    OutlinedButton(
                        onClick = onPickGallery,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text("Выбрать фото из галереи")
                    }
                }
            }
        }
    }
}

@Composable
private fun ScanReviewContent(
    bitmap: Bitmap,
    @Suppress("UNUSED_PARAMETER") ocrResult: OcrResult?,
    editableFormula: String,
    onFormulaChange: (String) -> Unit,
    latexText: String,
    onLatexChange: (String) -> Unit,
    isProcessing: Boolean,
    statusError: String?,
    angleMode: String,
    precision: Int,
    decimalSeparator: Char,
    onRetake: () -> Unit,
    onCropAndRescan: (leftFrac: Float, topFrac: Float, rightFrac: Float, bottomFrac: Float) -> Unit,
    onRotateAndRescan: () -> Unit,
    onInvertAndRescan: () -> Unit,
    onPickGallery: () -> Unit,
    onClose: () -> Unit,
    onSendToCalculator: (expression: String, algebraMode: Boolean) -> Unit,
    onOpenGraph: (expression: String) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme

    val parsed = remember(editableFormula) {
        ScannedExpressionParser.parseAndValidate(editableFormula)
    }
    val latexParse = remember(latexText) {
        if (latexText.isBlank()) null else LatexMathParser.parse(latexText)
    }
    val cleanedExpr = parsed.cleanedExpression
    val isAlgebra = parsed.kind == ScannedMathKind.EQUATION ||
        parsed.kind == ScannedMathKind.LINEAR_SYSTEM ||
        Regex("""(?<![a-zA-Z])[xy](?![a-zA-Z0-9])""").containsMatchIn(cleanedExpr)

    val livePreview = remember(cleanedExpr, angleMode, precision, decimalSeparator, isAlgebra) {
        if (cleanedExpr.isBlank() || !parsed.isValid) null
        else CalculatorViewModel.validateAndEvaluate(
            expression = cleanedExpr,
            angleMode = angleMode,
            precision = precision,
            decimalSeparator = decimalSeparator,
            mode = if (isAlgebra) CalculatorKeyboardMode.ALGEBRA else CalculatorKeyboardMode.BASIC,
            validationMode = if (isAlgebra) ValidationMode.ALGEBRA else ValidationMode.NUMERIC
        )
    }

    val previewDoc = remember(cleanedExpr) {
        if (cleanedExpr.isBlank() || '\n' in cleanedExpr) null
        else runCatching { MathFieldSerializer.fromTextForDisplay(cleanedExpr) }.getOrNull()
    }
    val canGraph = remember(cleanedExpr, parsed.isValid) {
        parsed.isValid && cleanedExpr.isNotBlank() && '\n' !in cleanedExpr && GraphEngine.compile(cleanedExpr) != null
    }

    Column(modifier = Modifier.fillMaxSize()) {
        MathFlowTopBar(
            title = "Проверка",
            onBack = onClose,
            actions = {
                LiquidHeaderActionPill(text = "Переснять", onClick = onRetake)
                LiquidHeaderActionPill(text = "Фото", onClick = onPickGallery)
            }
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            var cropMode by remember(bitmap) { mutableStateOf(false) }
            var cropL by remember(bitmap) { mutableFloatStateOf(0.06f) }
            var cropR by remember(bitmap) { mutableFloatStateOf(0.94f) }
            var cropT by remember(bitmap) { mutableFloatStateOf(0.06f) }
            var cropB by remember(bitmap) { mutableFloatStateOf(0.94f) }
            val cropMaskPath = remember { Path().apply { fillType = PathFillType.EvenOdd } }
            val cropDensity = androidx.compose.ui.platform.LocalDensity.current
            val cropBorderStroke = remember(cropDensity) { Stroke(width = with(cropDensity) { 2.2.dp.toPx() }) }
            val bmpAspect = remember(bitmap) {
                (bitmap.width.toFloat() / bitmap.height.toFloat().coerceAtLeast(1f)).coerceIn(1.25f, 3.4f)
            }

            // Aspect-matched image preview with direct touch-drag crop handles (1:1 pixel accuracy)
            LiquidPanelCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(bmpAspect)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.Black.copy(alpha = 0.08f))
                    ) {
                        val imgBitmap = remember(bitmap) { bitmap.asImageBitmap() }
                        Image(
                            bitmap = imgBitmap,
                            contentDescription = "Снимок формулы",
                            contentScale = ContentScale.FillBounds,
                            modifier = Modifier.fillMaxSize()
                        )
                        if (cropMode && !isProcessing) {
                            Canvas(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .pointerInput(bitmap) {
                                        var activeEdge = 0 // 1=L,2=R,3=T,4=B,5=TL,6=TR,7=BL,8=BR,9=MOVE
                                        detectDragGestures(
                                            onDragStart = { pos ->
                                                val fx = (pos.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                                                val fy = (pos.y / size.height.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                                                val nearL = kotlin.math.abs(fx - cropL) < 0.14f
                                                val nearR = kotlin.math.abs(fx - cropR) < 0.14f
                                                val nearT = kotlin.math.abs(fy - cropT) < 0.18f
                                                val nearB = kotlin.math.abs(fy - cropB) < 0.18f
                                                activeEdge = when {
                                                    nearL && nearT -> 5
                                                    nearR && nearT -> 6
                                                    nearL && nearB -> 7
                                                    nearR && nearB -> 8
                                                    nearL -> 1
                                                    nearR -> 2
                                                    nearT -> 3
                                                    nearB -> 4
                                                    fx in cropL..cropR && fy in cropT..cropB -> 9
                                                    else -> 0
                                                }
                                            },
                                            onDrag = { change, drag ->
                                                change.consume()
                                                val dx = drag.x / size.width.toFloat().coerceAtLeast(1f)
                                                val dy = drag.y / size.height.toFloat().coerceAtLeast(1f)
                                                when (activeEdge) {
                                                    1 -> cropL = (cropL + dx).coerceIn(0f, cropR - 0.14f)
                                                    2 -> cropR = (cropR + dx).coerceIn(cropL + 0.14f, 1f)
                                                    3 -> cropT = (cropT + dy).coerceIn(0f, cropB - 0.16f)
                                                    4 -> cropB = (cropB + dy).coerceIn(cropT + 0.16f, 1f)
                                                    5 -> {
                                                        cropL = (cropL + dx).coerceIn(0f, cropR - 0.14f)
                                                        cropT = (cropT + dy).coerceIn(0f, cropB - 0.16f)
                                                    }
                                                    6 -> {
                                                        cropR = (cropR + dx).coerceIn(cropL + 0.14f, 1f)
                                                        cropT = (cropT + dy).coerceIn(0f, cropB - 0.16f)
                                                    }
                                                    7 -> {
                                                        cropL = (cropL + dx).coerceIn(0f, cropR - 0.14f)
                                                        cropB = (cropB + dy).coerceIn(cropT + 0.16f, 1f)
                                                    }
                                                    8 -> {
                                                        cropR = (cropR + dx).coerceIn(cropL + 0.14f, 1f)
                                                        cropB = (cropB + dy).coerceIn(cropT + 0.16f, 1f)
                                                    }
                                                    9 -> {
                                                        val w = cropR - cropL
                                                        val h = cropB - cropT
                                                        val nl = (cropL + dx).coerceIn(0f, 1f - w)
                                                        val nt = (cropT + dy).coerceIn(0f, 1f - h)
                                                        cropL = nl; cropR = nl + w
                                                        cropT = nt; cropB = nt + h
                                                    }
                                                }
                                            }
                                        )
                                    }
                            ) {
                                val l = size.width * cropL
                                val r = size.width * cropR
                                val t = size.height * cropT
                                val b = size.height * cropB
                                cropMaskPath.reset()
                                cropMaskPath.addRect(Rect(0f, 0f, size.width, size.height))
                                cropMaskPath.addRect(Rect(l, t, r, b))
                                drawPath(cropMaskPath, Color.Black.copy(alpha = 0.56f))
                                drawRect(
                                    color = colorScheme.primary,
                                    topLeft = Offset(l, t),
                                    size = androidx.compose.ui.geometry.Size((r - l).coerceAtLeast(1f), (b - t).coerceAtLeast(1f)),
                                    style = cropBorderStroke
                                )
                                val handleR = 6.dp.toPx()
                                listOf(Offset(l, t), Offset(r, t), Offset(l, b), Offset(r, b)).forEach { pt ->
                                    drawCircle(Color.White, radius = handleR + 1.5.dp.toPx(), center = pt)
                                    drawCircle(colorScheme.primary, radius = handleR, center = pt)
                                }
                            }
                        }
                        if (isProcessing) {
                            Box(
                                modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.42f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp)
                                    Text("Распознаю формулу…", color = Color.White, style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }

                    // Compact image tools row (direct touch-crop, rotate 90°, invert dark/light)
                    if (!isProcessing) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (cropMode) {
                                LiquidHeaderActionPill(
                                    text = "Применить кроп",
                                    emphasized = true,
                                    onClick = {
                                        cropMode = false
                                        onCropAndRescan(cropL, cropT, cropR, cropB)
                                    }
                                )
                                LiquidHeaderActionPill(
                                    text = "Отмена",
                                    onClick = { cropMode = false }
                                )
                            } else {
                                LiquidHeaderActionPill(
                                    text = "Обрезать",
                                    onClick = { cropMode = true }
                                )
                                LiquidHeaderActionPill(
                                    text = "Повернуть 90°",
                                    onClick = onRotateAndRescan
                                )
                                LiquidHeaderActionPill(
                                    text = "Инверсия",
                                    onClick = onInvertAndRescan
                                )
                            }
                        }
                        if (cropMode) {
                            Text(
                                text = "Потяните углы или рамку прямо на фото, затем нажмите «Применить кроп»",
                                style = MaterialTheme.typography.labelSmall,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            LiquidPanelCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    var showLatexEditor by remember(bitmap) { mutableStateOf(false) }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = when (parsed.kind) {
                                ScannedMathKind.LINEAR_SYSTEM -> "Система уравнений"
                                ScannedMathKind.EQUATION -> "Уравнение"
                                ScannedMathKind.EXPRESSION -> "Выражение"
                                ScannedMathKind.INVALID -> "Проверьте формулу"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = if (parsed.isValid) colorScheme.primary else colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (latexText.isNotBlank()) {
                            LiquidHeaderActionPill(
                                text = if (showLatexEditor) "Скрыть LaTeX" else "LaTeX",
                                emphasized = showLatexEditor,
                                height = 28.dp,
                                onClick = { showLatexEditor = !showLatexEditor }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = editableFormula,
                        onValueChange = onFormulaChange,
                        modifier = Modifier.fillMaxWidth(),
                        maxLines = 4,
                        label = { Text("Формула (можно поправить)") },
                        shape = RoundedCornerShape(14.dp)
                    )

                    if (showLatexEditor) {
                        OutlinedTextField(
                            value = latexText,
                            onValueChange = onLatexChange,
                            modifier = Modifier.fillMaxWidth(),
                            maxLines = 3,
                            textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp),
                            label = { Text("LaTeX (CoMER)") },
                            supportingText = latexParse?.error?.let { err -> { Text(err) } },
                            shape = RoundedCornerShape(14.dp)
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        QUICK_FIX_TOKENS.forEach { token ->
                            Surface(
                                onClick = { onFormulaChange(editableFormula + token) },
                                shape = RoundedCornerShape(10.dp),
                                color = colorScheme.secondaryContainer.copy(alpha = 0.65f),
                                contentColor = colorScheme.onSecondaryContainer
                            ) {
                                Text(
                                    text = token,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }

            if (cleanedExpr.isNotBlank()) {
                LiquidPanelCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Предпросмотр и быстрый ответ",
                            style = MaterialTheme.typography.labelMedium,
                            color = colorScheme.onSurfaceVariant
                        )
                        if (previewDoc != null) {
                            MathFieldView(
                                document = previewDoc,
                                serializedText = cleanedExpr,
                                compact = true,
                                onMoveCursor = { _, _ -> },
                                modifier = Modifier.fillMaxWidth(),
                                readOnly = true,
                                textSize = 22.sp,
                                textColor = colorScheme.onSurface
                            )
                        } else {
                            Text(
                                text = MathDisplayFormatter.format(cleanedExpr, decimalSeparator),
                                style = MaterialTheme.typography.titleMedium,
                                color = colorScheme.onSurface
                            )
                        }

                        val answerText = livePreview?.primary?.takeIf { it.isNotBlank() }
                        if (answerText != null) {
                            Text(
                                text = "= ${MathDisplayFormatter.format(answerText, decimalSeparator)}",
                                style = MaterialTheme.typography.titleLarge,
                                color = colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                        } else if (!parsed.isValid) {
                            Text(
                                text = statusError ?: parsed.errorMessage ?: "Поправьте запись формулы выше",
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.error
                            )
                        }
                    }
                }
            } else if (statusError != null) {
                Text(
                    text = statusError,
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.error,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        if (cleanedExpr.isNotBlank()) {
                            onSendToCalculator(cleanedExpr, isAlgebra)
                        }
                    },
                    enabled = cleanedExpr.isNotBlank() && !isProcessing,
                    modifier = Modifier.weight(1f).height(48.dp),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Text("Решить в калькуляторе", maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                }
                if (canGraph) {
                    OutlinedButton(
                        onClick = { onOpenGraph(cleanedExpr) },
                        enabled = !isProcessing,
                        modifier = Modifier.height(48.dp),
                        shape = RoundedCornerShape(18.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp)
                    ) {
                        Text("График")
                    }
                }
            }
        }
    }
}

/**
 * Прямое извлечение GrayImage из Y-плоскости кадра CameraX ImageAnalysis с учётом поворота
 * и центрального кропа FILL_CENTER (0 промежуточных Bitmap-аллокаций).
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
