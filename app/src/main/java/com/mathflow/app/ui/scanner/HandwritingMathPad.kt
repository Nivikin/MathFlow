package com.mathflow.app.ui.scanner

import com.mathflow.app.ui.theme.currentLiquidPalette

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mathflow.app.R
import com.mathflow.app.engine.ComerOcrEngine
import com.mathflow.app.engine.ComerPreprocessor
import com.mathflow.app.engine.GraphEngine
import com.mathflow.app.engine.MathDisplayFormatter
import com.mathflow.app.engine.ScannedMathKind
import com.mathflow.app.engine.ValidationMode
import com.mathflow.app.input.MathFieldSerializer
import com.mathflow.app.ui.CalculatorKeyboardMode
import com.mathflow.app.ui.CalculatorViewModel
import com.mathflow.app.ui.MathFieldView
import com.mathflow.app.ui.theme.liquidGlassBorderBrush
import com.mathflow.app.ui.theme.liquidGlassSurfaceColor
import kotlinx.coroutines.delay

/**
 * Direct finger/stylus handwriting pad powered by our bundled offline CoMER ONNX engine.
 * Because strokes are rasterized straight into CROHME's native white-on-black layout,
 * recognition accuracy is dramatically higher than noisy camera captures.
 */
@Composable
fun HandwritingMathPad(
    ocrEngine: ComerOcrEngine?,
    angleMode: String,
    precision: Int,
    decimalSeparator: Char,
    onSendToCalculator: (expression: String, algebraMode: Boolean) -> Unit,
    onOpenGraph: (expression: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val isDark = currentLiquidPalette().isDark
    val isAmoled = colorScheme.background == Color.Black
    val glassSurface = remember(colorScheme, isDark, isAmoled) {
        liquidGlassSurfaceColor(colorScheme, isDark, isAmoled, alpha = if (isDark) 0.78f else 0.92f)
    }
    val glassBorder = remember(isDark) { liquidGlassBorderBrush(isDark) }

    val strokes = remember { mutableStateListOf<List<Pair<Float, Float>>>() }
    val activeStroke = remember { mutableStateListOf<Pair<Float, Float>>() }
    var strokeRevision by remember { mutableIntStateOf(0) }
    var isRecognizing by remember { mutableStateOf(false) }
    var recognizedExpr by remember { mutableStateOf("") }
    var recognizedLatex by remember { mutableStateOf("") }
    var recognizedKind by remember { mutableStateOf(ScannedMathKind.INVALID) }

    LaunchedEffect(strokeRevision, ocrEngine) {
        if (strokes.isEmpty() || ocrEngine == null) {
            recognizedExpr = ""
            recognizedLatex = ""
            recognizedKind = ScannedMathKind.INVALID
            isRecognizing = false
            return@LaunchedEffect
        }
        delay(520L)
        isRecognizing = true
        val snapshot = strokes.map { it.toList() }
        val input = ComerPreprocessor.fromStrokes(snapshot)
        if (input != null) {
            val result = runCatching { ocrEngine.recognizePreprocessed(input, beamWidth = 2) }.getOrNull()
            if (result != null) {
                recognizedLatex = result.latex.orEmpty()
                recognizedExpr = result.reconstructedExpression
                recognizedKind = result.parsed.kind
            }
        }
        isRecognizing = false
    }

    val isAlgebra = recognizedKind == ScannedMathKind.EQUATION ||
        recognizedKind == ScannedMathKind.LINEAR_SYSTEM ||
        Regex("""(?<![a-zA-Z])[xy](?![a-zA-Z0-9])""").containsMatchIn(recognizedExpr)
    val evalPreview = remember(recognizedExpr, angleMode, precision, decimalSeparator, isAlgebra) {
        if (recognizedExpr.isBlank()) null
        else CalculatorViewModel.validateAndEvaluate(
            expression = recognizedExpr,
            angleMode = angleMode,
            precision = precision,
            decimalSeparator = decimalSeparator,
            mode = if (isAlgebra) CalculatorKeyboardMode.ALGEBRA else CalculatorKeyboardMode.BASIC,
            validationMode = if (isAlgebra) ValidationMode.ALGEBRA else ValidationMode.NUMERIC
        )
    }
    val previewDoc = remember(recognizedExpr) {
        if (recognizedExpr.isBlank() || '\n' in recognizedExpr) null
        else runCatching { MathFieldSerializer.fromTextForDisplay(recognizedExpr) }.getOrNull()
    }
    val canGraph = remember(recognizedExpr) {
        recognizedExpr.isNotBlank() && runCatching { GraphEngine.compile(recognizedExpr) != null }.getOrDefault(false)
    }

    val density = LocalDensity.current
    val inkStroke = remember(density) {
        Stroke(width = with(density) { 4.2.dp.toPx() }, cap = StrokeCap.Round, join = StrokeJoin.Round)
    }
    val scratchPath = remember { Path() }
    val inkColor = colorScheme.onSurface
    val dotColor = colorScheme.onSurfaceVariant.copy(alpha = if (isDark) 0.22f else 0.18f)

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Live 2D recognition preview card
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = glassSurface,
            border = BorderStroke(1.dp, glassBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(
                            if (isRecognizing) R.string.scan_recognizing_formula else R.string.scan_handwriting_title
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (isRecognizing) {
                        CircularProgressIndicator(
                            modifier = Modifier.height(16.dp),
                            strokeWidth = 2.dp
                        )
                    } else if (recognizedLatex.isNotBlank()) {
                        Text(
                            text = recognizedLatex,
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 8.dp)
                        )
                    }
                }

                if (recognizedExpr.isBlank()) {
                    Text(
                        text = stringResource(R.string.scan_handwriting_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant
                    )
                } else {
                    if (previewDoc != null) {
                        MathFieldView(
                            document = previewDoc,
                            serializedText = recognizedExpr,
                            compact = true,
                            onMoveCursor = { _, _ -> },
                            modifier = Modifier.fillMaxWidth(),
                            readOnly = true,
                            textSize = 21.sp,
                            textColor = colorScheme.onSurface
                        )
                    } else {
                        Text(
                            text = MathDisplayFormatter.format(recognizedExpr, decimalSeparator),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = colorScheme.onSurface
                        )
                    }
                    val answer = evalPreview?.primary?.takeIf { it.isNotBlank() }
                    if (answer != null) {
                        Text(
                            text = "= ${MathDisplayFormatter.format(answer, decimalSeparator)}",
                            style = MaterialTheme.typography.titleMedium,
                            color = colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Interactive 120 FPS drawing surface
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = colorScheme.surface,
            border = BorderStroke(1.2.dp, colorScheme.primary.copy(alpha = 0.28f)),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            val canvasContentDescription = stringResource(R.string.scan_handwriting_canvas_desc)
            Box(modifier = Modifier.fillMaxSize()) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(22.dp))
                        .background(colorScheme.surface)
                        .semantics { contentDescription = canvasContentDescription }
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { offset ->
                                    activeStroke.clear()
                                    activeStroke.add(offset.x to offset.y)
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    val p = change.position
                                    val prev = activeStroke.lastOrNull()
                                    if (prev == null || (p.x - prev.first) * (p.x - prev.first) + (p.y - prev.second) * (p.y - prev.second) >= 9f) {
                                        activeStroke.add(p.x to p.y)
                                    }
                                },
                                onDragEnd = {
                                    if (activeStroke.isNotEmpty()) {
                                        strokes.add(activeStroke.toList())
                                        activeStroke.clear()
                                        strokeRevision += 1
                                    }
                                },
                                onDragCancel = {
                                    activeStroke.clear()
                                }
                            )
                        }
                ) {
                    // Subtle dotted math paper grid
                    val step = 26.dp.toPx()
                    var y = step
                    while (y < size.height) {
                        var x = step
                        while (x < size.width) {
                            drawCircle(dotColor, radius = 1.2.dp.toPx(), center = Offset(x, y))
                            x += step
                        }
                        y += step
                    }

                    fun drawSmoothStroke(pts: List<Pair<Float, Float>>) {
                        if (pts.isEmpty()) return
                        if (pts.size == 1) {
                            drawCircle(inkColor, radius = 2.4.dp.toPx(), center = Offset(pts[0].first, pts[0].second))
                            return
                        }
                        scratchPath.reset()
                        scratchPath.moveTo(pts[0].first, pts[0].second)
                        for (i in 1 until pts.size) {
                            val prev = pts[i - 1]
                            val cur = pts[i]
                            val midX = (prev.first + cur.first) * 0.5f
                            val midY = (prev.second + cur.second) * 0.5f
                            scratchPath.quadraticTo(prev.first, prev.second, midX, midY)
                        }
                        val last = pts.last()
                        scratchPath.lineTo(last.first, last.second)
                        drawPath(scratchPath, color = inkColor, style = inkStroke)
                    }

                    strokes.forEach(::drawSmoothStroke)
                    if (activeStroke.isNotEmpty()) {
                        drawSmoothStroke(activeStroke)
                    }
                }

                if (strokes.isEmpty() && activeStroke.isEmpty()) {
                    Text(
                        text = stringResource(R.string.scan_handwriting_placeholder),
                        style = MaterialTheme.typography.titleMedium,
                        color = colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier.align(Alignment.Center)
                    )
                }
            }
        }

        // Action controls
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(
                onClick = {
                    if (strokes.isNotEmpty()) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        strokes.removeAt(strokes.lastIndex)
                        strokeRevision += 1
                    }
                },
                enabled = strokes.isNotEmpty(),
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Text(stringResource(R.string.scan_undo), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            OutlinedButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    strokes.clear()
                    activeStroke.clear()
                    recognizedExpr = ""
                    recognizedLatex = ""
                    strokeRevision += 1
                },
                enabled = strokes.isNotEmpty(),
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Text(stringResource(R.string.scan_clear), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Button(
                onClick = {
                    if (recognizedExpr.isNotBlank()) {
                        onSendToCalculator(recognizedExpr, isAlgebra)
                    }
                },
                enabled = recognizedExpr.isNotBlank(),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(stringResource(R.string.scan_solve), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (canGraph) {
                OutlinedButton(
                    onClick = { onOpenGraph(recognizedExpr) },
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Text(stringResource(R.string.scan_graph), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
