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
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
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
import com.mathflow.app.engine.EngineStrings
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

private enum class ScannerInputMode {
    CAMERA,
    DRAW;

    val label: String
        get() = when (this) {
            CAMERA -> EngineStrings.t("Камера", "Camera")
            DRAW -> EngineStrings.t("Рисовать", "Draw")
        }
}

private val QUICK_FIX_TOKENS = listOf("x", "y", "^", "/", "√(", "log(", ";", "=", "(", ")", "+", "-", "*")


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
    val resources = LocalResources.current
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

    // Живой предпросмотр формулы и индикатор резкости прямо в видоискателе
    val livePreviewExprState = remember { mutableStateOf("") }
    var livePreviewExpr by livePreviewExprState
    val livePreviewKindState = remember { mutableStateOf(ScannedMathKind.INVALID) }
    var livePreviewKind by livePreviewKindState
    val liveSharpnessState = remember { mutableFloatStateOf(40f) }
    var liveSharpness by liveSharpnessState
    val liveBusy = remember { AtomicBoolean(false) }
    val lastLiveScanMsState = remember { mutableLongStateOf(0L) }
    var lastLiveScanMs by lastLiveScanMsState

    // CameraX state
    var scannerMode by remember { mutableStateOf(ScannerInputMode.CAMERA) }
    var torchEnabled by remember { mutableStateOf(false) }
    val hasFlashUnitState = remember { mutableStateOf(false) }
    var hasFlashUnit by hasFlashUnitState
    val cameraErrorState = remember { mutableStateOf<String?>(null) }
    var cameraError by cameraErrorState
    val boundCameraState = remember { mutableStateOf<Camera?>(null) }
    var boundCamera by boundCameraState
    val previewViewRefState = remember { mutableStateOf<PreviewView?>(null) }
    var previewViewRef by previewViewRefState
    val imageCaptureState = remember { mutableStateOf<ImageCapture?>(null) }
    var imageCapture by imageCaptureState
    var previewWidthPx by remember { mutableIntStateOf(0) }
    var previewHeightPx by remember { mutableIntStateOf(0) }
    val zoomRatioState = remember { mutableFloatStateOf(1f) }
    var zoomRatio by zoomRatioState
    val focusIndicatorOffsetState = remember { mutableStateOf<Offset?>(null) }
    var focusIndicatorOffset by focusIndicatorOffsetState

    LaunchedEffect(focusIndicatorOffset) {
        if (focusIndicatorOffset != null) {
            delay(1050L)
            focusIndicatorOffset = null
        }
    }

    // Регулируемая высота рамки захвата (0.08..0.32 от высоты видоискателя)
    val boxHalfHeightFracState = remember { mutableFloatStateOf(0.14f) }
    var boxHalfHeightFrac by boxHalfHeightFracState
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
                    ?: resources.getString(R.string.scan_error_model_load)
                isProcessing = false
                return@launch
            }
            val result = runCatching {
                val gray = withContext(Dispatchers.Default) {
                    ScannerImageUtils.bitmapToGrayImage(bmp, maxDimension = 1100)
                }
                ocrEngine.recognize(gray)
            }.onFailure { err ->
                statusError = resources.getString(
                    R.string.scan_error_recognition,
                    err.localizedMessage ?: resources.getString(R.string.scan_error_try_again)
                )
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
                statusError = resources.getString(R.string.scan_error_not_recognized)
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
                    statusError = resources.getString(R.string.scan_error_open_image)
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
                        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.scan_back))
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
                val accentColor = MaterialTheme.colorScheme.primary
                CameraPreviewBinder(
                    lifecycleOwner = lifecycleOwner,
                    analysisExecutor = analysisExecutor,
                    scope = scope,
                    ocrEngine = ocrEngine,
                    boxLeftFrac = boxLeftFrac,
                    boxRightFrac = boxRightFrac,
                    latestHalfH = latestHalfH,
                    latestViewW = latestViewW,
                    latestViewH = latestViewH,
                    latestCapturing = latestCapturing,
                    liveBusy = liveBusy,
                    lastLiveScanMsState = lastLiveScanMsState,
                    liveSharpnessState = liveSharpnessState,
                    livePreviewExprState = livePreviewExprState,
                    livePreviewKindState = livePreviewKindState,
                    previewViewRefState = previewViewRefState,
                    boundCameraState = boundCameraState,
                    imageCaptureState = imageCaptureState,
                    hasFlashUnitState = hasFlashUnitState,
                    cameraErrorState = cameraErrorState
                )
                CropOverlayView(
                    boundCamera = boundCamera,
                    previewViewRef = previewViewRef,
                    liveSharpness = liveSharpness,
                    boxLeftFrac = boxLeftFrac,
                    boxRightFrac = boxRightFrac,
                    boxHalfHeightFracState = boxHalfHeightFracState,
                    zoomRatioState = zoomRatioState,
                    focusIndicatorOffsetState = focusIndicatorOffsetState
                )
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
                                Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.scan_back))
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
                                        contentDescription = stringResource(if (torchEnabled) R.string.scan_flash_off else R.string.scan_flash_on),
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
                            text = stringResource(R.string.scan_camera_hint),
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
                            Text(stringResource(R.string.scan_camera_unavailable_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                            Button(onClick = { galleryLauncher.launch("image/*") }) {
                                Text(stringResource(R.string.scan_pick_from_gallery), maxLines = 1, overflow = TextOverflow.Ellipsis)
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
                                        text = stringResource(R.string.scan_live_preview_hint),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White.copy(alpha = 0.72f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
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
                                        text = stringResource(R.string.scan_solve),
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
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
                                text = stringResource(R.string.scan_gallery),
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
                                style = MaterialTheme.typography.labelLarge,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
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
                                                        statusError = resources.getString(R.string.scan_error_capture_frame)
                                                    }
                                                }
                                            }

                                            override fun onError(exception: ImageCaptureException) {
                                                isProcessing = false
                                                statusError = exception.localizedMessage ?: resources.getString(R.string.scan_error_capture)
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

