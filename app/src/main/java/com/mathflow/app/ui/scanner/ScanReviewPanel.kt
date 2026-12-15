package com.mathflow.app.ui.scanner

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mathflow.app.R
import com.mathflow.app.engine.AngleMode
import com.mathflow.app.engine.GraphEngine
import com.mathflow.app.engine.LatexMathParser
import com.mathflow.app.engine.MathDisplayFormatter
import com.mathflow.app.engine.MathResult
import com.mathflow.app.engine.NumericExpressionEngine
import com.mathflow.app.engine.NumericRequest
import com.mathflow.app.engine.OcrResult
import com.mathflow.app.engine.ScannedExpressionParser
import com.mathflow.app.engine.ScannedMathKind
import com.mathflow.app.engine.ValidationMode
import com.mathflow.app.input.MathFieldDocument
import com.mathflow.app.input.MathFieldSerializer
import com.mathflow.app.input.MathOperator
import com.mathflow.app.input.MathSequence
import com.mathflow.app.ui.CalculatorKeyboardMode
import com.mathflow.app.ui.CalculatorViewModel
import com.mathflow.app.ui.MathFieldView
import com.mathflow.app.ui.components.LiquidHeaderActionPill
import com.mathflow.app.ui.components.LiquidPanelCard
import com.mathflow.app.ui.components.MathFlowTopBar

private val REVIEW_QUICK_FIX_TOKENS = listOf("+", "-", "*", "=", "(", ")", "^", "/", "√(", "log(", ";", "x", "y")

private data class NumericEqualityCheck(
    val leftDisplay: String,
    val rightDisplay: String,
    val isEqual: Boolean
)

private fun evaluateNumericEqualityOrNull(
    expr: String,
    angleMode: String,
    precision: Int,
    decimalSeparator: Char
): NumericEqualityCheck? {
    if ('\n' in expr || expr.count { it == '=' } != 1) return null
    val parts = expr.split('=')
    if (parts.size != 2) return null
    val lhs = parts[0].trim()
    val rhs = parts[1].trim()
    if (lhs.isEmpty() || rhs.isEmpty()) return null
    val angle = AngleMode.fromCode(angleMode)
    val leftRes = NumericExpressionEngine.evaluate(NumericRequest(lhs, angle, precision))
    val rightRes = NumericExpressionEngine.evaluate(NumericRequest(rhs, angle, precision))
    fun extract(r: MathResult): Pair<Double, String>? = when (r) {
        is MathResult.ExactScalar -> {
            val d = com.mathflow.app.engine.RationalDisplay.toBigDecimalApprox(r.value)?.toDouble() ?: return null
            d to MathDisplayFormatter.format(r.value, decimalSeparator)
        }
        is MathResult.ApproximateScalar -> r.value to MathDisplayFormatter.format(r.exactDisplay ?: r.formatted, decimalSeparator)
        else -> null
    }
    val (lv, lText) = extract(leftRes) ?: return null
    val (rv, rText) = extract(rightRes) ?: return null
    val tol = kotlin.math.max(1e-7, kotlin.math.max(kotlin.math.abs(lv), kotlin.math.abs(rv)) * 1e-7)
    return NumericEqualityCheck(lText, rText, kotlin.math.abs(lv - rv) <= tol)
}

private fun buildReviewPreviewDocument(expr: String): MathFieldDocument? {
    if (expr.isBlank() || '\n' in expr) return null
    if (expr.count { it == '=' } == 1) {
        val parts = expr.split('=')
        val lhsDoc = runCatching { MathFieldSerializer.fromTextForDisplay(parts[0].trim()) }.getOrNull()
        val rhsDoc = runCatching { MathFieldSerializer.fromTextForDisplay(parts[1].trim()) }.getOrNull()
        if (lhsDoc != null && rhsDoc != null) {
            return MathFieldDocument(
                root = MathSequence(lhsDoc.root.children + MathOperator("=") + rhsDoc.root.children)
            )
        }
    }
    return runCatching { MathFieldSerializer.fromTextForDisplay(expr) }.getOrNull()
}

/**
 * Post-capture review & editing panel extracted from CameraScanScreen:
 * - Aspect-matched image preview with direct touch-drag crop handles (1:1 pixel coords)
 * - 1-tap Rotate 90°, Invert dark/light, and CoMER top-2 beam alternative chips
 * - Live 2D MathFieldView preview and direct Solve / Graph actions
 */
@Composable
internal fun ScanReviewContent(
    bitmap: Bitmap,
    ocrResult: OcrResult?,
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

    val numericEquality = remember(cleanedExpr, angleMode, precision, decimalSeparator, isAlgebra) {
        if (cleanedExpr.isBlank() || '=' !in cleanedExpr) null
        else evaluateNumericEqualityOrNull(cleanedExpr, angleMode, precision, decimalSeparator)
    }

    val livePreview = remember(cleanedExpr, angleMode, precision, decimalSeparator, isAlgebra, numericEquality) {
        if (cleanedExpr.isBlank() || !parsed.isValid || numericEquality != null) null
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
        buildReviewPreviewDocument(cleanedExpr)
    }
    val canGraph = remember(cleanedExpr, parsed.isValid) {
        parsed.isValid && cleanedExpr.isNotBlank() && '\n' !in cleanedExpr && GraphEngine.compile(cleanedExpr) != null
    }
    val alternatives = ocrResult?.alternativeExpressions.orEmpty().filter { it != editableFormula.trim() }

    Column(modifier = Modifier.fillMaxSize()) {
        MathFlowTopBar(
            title = stringResource(R.string.scan_review_title),
            onBack = onClose,
            actions = {
                LiquidHeaderActionPill(text = stringResource(R.string.scan_retake), onClick = onRetake)
                LiquidHeaderActionPill(text = stringResource(R.string.scan_photo), onClick = onPickGallery)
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
            val cropDensity = LocalDensity.current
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
                            contentDescription = stringResource(R.string.scan_captured_image_desc),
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
                                    size = Size((r - l).coerceAtLeast(1f), (b - t).coerceAtLeast(1f)),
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
                                    Text(stringResource(R.string.scan_recognizing_formula), color = Color.White, style = MaterialTheme.typography.labelMedium)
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
                                    text = stringResource(R.string.scan_apply_crop),
                                    emphasized = true,
                                    onClick = {
                                        cropMode = false
                                        onCropAndRescan(cropL, cropT, cropR, cropB)
                                    }
                                )
                                LiquidHeaderActionPill(
                                    text = stringResource(R.string.scan_cancel),
                                    onClick = { cropMode = false }
                                )
                            } else {
                                LiquidHeaderActionPill(text = stringResource(R.string.scan_crop), onClick = { cropMode = true })
                                LiquidHeaderActionPill(text = stringResource(R.string.scan_rotate_90), onClick = onRotateAndRescan)
                                LiquidHeaderActionPill(text = stringResource(R.string.scan_invert), onClick = onInvertAndRescan)
                            }
                        }
                        if (cropMode) {
                            Text(
                                text = stringResource(R.string.scan_crop_hint),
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
                            text = stringResource(
                                when (parsed.kind) {
                                    ScannedMathKind.LINEAR_SYSTEM -> R.string.scan_kind_linear_system
                                    ScannedMathKind.EQUATION -> R.string.scan_kind_equation
                                    ScannedMathKind.EXPRESSION -> R.string.scan_kind_expression
                                    ScannedMathKind.INVALID -> R.string.scan_kind_invalid
                                }
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            color = if (parsed.isValid) colorScheme.primary else colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (latexText.isNotBlank()) {
                            LiquidHeaderActionPill(
                                text = stringResource(if (showLatexEditor) R.string.scan_hide_latex else R.string.scan_latex),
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
                        label = { Text(stringResource(R.string.scan_formula_field_label)) },
                        shape = RoundedCornerShape(14.dp)
                    )

                    // 1-tap runner-up beam search candidates when CoMER sees a close alternative
                    if (alternatives.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.scan_alternatives_prefix),
                                style = MaterialTheme.typography.labelSmall,
                                color = colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.SemiBold
                            )
                            alternatives.forEach { alt ->
                                LiquidHeaderActionPill(
                                    text = MathDisplayFormatter.format(alt, decimalSeparator),
                                    height = 30.dp,
                                    onClick = { onFormulaChange(alt) }
                                )
                            }
                        }
                    }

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
                        REVIEW_QUICK_FIX_TOKENS.forEach { token ->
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
                            text = stringResource(R.string.scan_preview_quick_answer),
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
                        if (numericEquality != null) {
                            val eqSummary = if (numericEquality.isEqual) {
                                stringResource(
                                    R.string.scan_equality_true,
                                    numericEquality.leftDisplay,
                                    numericEquality.rightDisplay
                                )
                            } else {
                                stringResource(
                                    R.string.scan_equality_false,
                                    numericEquality.leftDisplay,
                                    numericEquality.rightDisplay
                                )
                            }
                            Text(
                                text = eqSummary,
                                style = MaterialTheme.typography.titleMedium,
                                color = if (numericEquality.isEqual) colorScheme.primary else colorScheme.error,
                                fontWeight = FontWeight.SemiBold
                            )
                        } else if (answerText != null) {
                            Text(
                                text = "= ${MathDisplayFormatter.format(answerText, decimalSeparator)}",
                                style = MaterialTheme.typography.titleLarge,
                                color = colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                        } else if (!parsed.isValid) {
                            Text(
                                text = statusError ?: parsed.errorMessage ?: stringResource(R.string.scan_fix_formula_above),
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
                    Text(stringResource(R.string.scan_solve_in_calculator), maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                }
                if (canGraph) {
                    OutlinedButton(
                        onClick = { onOpenGraph(cleanedExpr) },
                        enabled = !isProcessing,
                        modifier = Modifier.height(48.dp),
                        shape = RoundedCornerShape(18.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp)
                    ) {
                        Text(stringResource(R.string.scan_graph), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
