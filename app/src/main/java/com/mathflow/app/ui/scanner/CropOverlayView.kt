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
internal fun CropOverlayView(
    boundCamera: Camera?,
    previewViewRef: PreviewView?,
    liveSharpness: Float,
    boxLeftFrac: Float,
    boxRightFrac: Float,
    boxHalfHeightFracState: MutableFloatState,
    zoomRatioState: MutableFloatState,
    focusIndicatorOffsetState: MutableState<Offset?>
) {
    var boxHalfHeightFrac by boxHalfHeightFracState
    var zoomRatio by zoomRatioState
    var focusIndicatorOffset by focusIndicatorOffsetState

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
}

@Composable
internal fun ScannerPermissionView(
    permissionRequested: Boolean,
    onRequestCamera: () -> Unit,
    onPickGallery: () -> Unit,
    onClose: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = currentLiquidPalette().isDark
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
                Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.scan_back))
            }
            Text(
                text = stringResource(R.string.scan_formula_scanner_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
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
                        text = stringResource(R.string.scan_offline_recognition_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = stringResource(R.string.scan_camera_permission_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    if (permissionRequested) {
                        Text(
                            text = stringResource(R.string.scan_camera_permission_denied),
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
                        Text(stringResource(R.string.scan_allow_camera), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = onPickGallery,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text(stringResource(R.string.scan_pick_from_gallery), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}