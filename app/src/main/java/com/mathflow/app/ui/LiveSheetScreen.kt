package com.mathflow.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mathflow.app.engine.AngleMode
import com.mathflow.app.engine.GraphEngine
import com.mathflow.app.engine.LiveSheetEngine
import com.mathflow.app.engine.LiveSheetLineInput
import com.mathflow.app.engine.LiveSheetPreset
import com.mathflow.app.engine.NumericExpressionEngine
import com.mathflow.app.engine.UserVariable
import com.mathflow.app.ui.components.CopyFeedbackBanner
import com.mathflow.app.ui.components.LiquidHeaderActionPill
import com.mathflow.app.ui.components.LiquidPanelCard
import com.mathflow.app.ui.components.LiquidScrollableTabRibbon
import com.mathflow.app.ui.components.MathFlowTopBar
import com.mathflow.app.ui.components.rememberCopyController
import com.mathflow.app.ui.export.MathCardExporter
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val SIMPLE_ASSIGN_NUMBER = Regex("""^\s*([a-zA-Z_][a-zA-Z0-9_]*)\s*=\s*([+-]?\d+(?:[.,]\d+)?)\s*$""")

@Composable
fun LiveSheetScreen(
    angleMode: String,
    precision: Int,
    decimalSeparator: Char,
    userVariables: Map<String, UserVariable>,
    initialSavedLines: List<String>? = null,
    onSaveLines: (List<String>) -> Unit = {},
    onOpenGraph: (String) -> Unit = {},
    onInsertResult: (String) -> Unit = {},
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val colorScheme = MaterialTheme.colorScheme
    val copyController = rememberCopyController("MathFlow Лист")
    val angle = if (angleMode == "RAD") AngleMode.RAD else AngleMode.DEG

    var nextId by remember { mutableLongStateOf(100L) }
    var initializedFromSaved by remember { mutableStateOf(false) }
    var lines by remember {
        mutableStateOf(
            (initialSavedLines?.takeIf { it.isNotEmpty() } ?: LiveSheetEngine.BUILT_IN_PRESETS.first().lines)
                .mapIndexed { idx, txt -> LiveSheetLineInput(idx + 1L, txt) }
        )
    }
    var activePreset by remember {
        val seed = initialSavedLines?.takeIf { it.isNotEmpty() } ?: LiveSheetEngine.BUILT_IN_PRESETS.first().lines
        mutableStateOf(LiveSheetEngine.BUILT_IN_PRESETS.firstOrNull { it.lines == seed })
    }
    var focusedLineId by remember { mutableLongStateOf(lines.lastOrNull()?.id ?: 1L) }

    LaunchedEffect(initialSavedLines) {
        if (!initializedFromSaved && !initialSavedLines.isNullOrEmpty()) {
            initializedFromSaved = true
            lines = initialSavedLines.mapIndexed { idx, txt -> LiveSheetLineInput(idx + 1L, txt) }
            activePreset = LiveSheetEngine.BUILT_IN_PRESETS.firstOrNull { it.lines == initialSavedLines }
            focusedLineId = lines.lastOrNull()?.id ?: 1L
        }
    }

    LaunchedEffect(lines) {
        delay(350L)
        onSaveLines(lines.map { it.text })
    }

    fun copyText(text: String) = copyController.copy(text)

    val evaluated by produceState(
        initialValue = remember {
            LiveSheetEngine.evaluateSheet(lines, angle, precision, decimalSeparator, userVariables)
        },
        lines, angle, precision, decimalSeparator, userVariables
    ) {
        value = withContext(Dispatchers.Default) {
            LiveSheetEngine.evaluateSheet(lines, angle, precision, decimalSeparator, userVariables)
        }
    }

    val lastValidResult = remember(evaluated) {
        evaluated.lastOrNull { !it.isError && it.displayResult.isNotBlank() }?.displayResult
    }

    Surface(modifier = Modifier.fillMaxSize(), color = colorScheme.background) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                MathFlowTopBar(
                    title = "Живой лист",
                    onBack = onClose,
                    actions = {
                        if (lastValidResult != null) {
                            LiquidHeaderActionPill(
                                text = "В калькулятор",
                                emphasized = true,
                                onClick = {
                                    val scalar = evaluated.lastOrNull { !it.isError && it.numericValue != null }
                                        ?.numericValue
                                        ?.let { NumericExpressionEngine.formatApproximation(it, precision) }
                                        ?: lastValidResult.replace('−', '-')
                                    onInsertResult(scalar)
                                }
                            )
                        }
                        LiquidHeaderActionPill(
                            text = "PNG",
                            onClick = {
                                val cardLines = evaluated
                                    .filter { it.text.isNotBlank() }
                                    .map { r -> if (r.displayResult.isBlank() || r.isError) r.text else "${r.text}  =  ${r.displayResult}" }
                                MathCardExporter.shareResultCard(
                                    context = context,
                                    title = activePreset?.title ?: "Живой лист",
                                    lines = cardLines,
                                    highlightFooter = lastValidResult?.let { "Итого: $it" }
                                )
                            }
                        )
                        LiquidHeaderActionPill(
                            text = "Копир.",
                            onClick = { copyText(LiveSheetEngine.exportPlainText(evaluated)) }
                        )
                    }
                )

                // Unified Liquid Glass scrollable preset ribbon (matches 3D-геометрия)
                LiquidScrollableTabRibbon(
                    options = LiveSheetEngine.BUILT_IN_PRESETS,
                    selected = activePreset,
                    label = { it.title },
                    onSelect = { preset: LiveSheetPreset ->
                        activePreset = preset
                        lines = preset.lines.map { txt ->
                            val id = nextId++
                            LiveSheetLineInput(id, txt)
                        }
                        focusedLineId = lines.lastOrNull()?.id ?: 1L
                    },
                    horizontalPadding = 14.dp,
                    height = 36.dp,
                    fontSize = 12.sp,
                    allowReselect = true
                )

                // Quick math symbol bar for focused/last row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(" = ", " + ", " - ", " * ", " / ", "^", "hypot(", "sqrt(", "%", "; ", "(", ")", "π", "e").forEach { tok ->
                        Surface(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                val targetId = if (lines.any { it.id == focusedLineId }) focusedLineId else lines.lastOrNull()?.id
                                if (targetId != null) {
                                    lines = lines.map { if (it.id == targetId) it.copy(text = it.text + tok) else it }
                                }
                            },
                            shape = RoundedCornerShape(10.dp),
                            color = colorScheme.secondaryContainer.copy(alpha = 0.65f),
                            contentColor = colorScheme.onSecondaryContainer,
                            modifier = Modifier.semantics { contentDescription = "Вставить $tok в строку" }
                        ) {
                            Text(
                                text = tok.trim(),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }

                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    itemsIndexed(evaluated, key = { _, item -> item.id }) { index, row ->
                        val assignMatch = remember(row.text) { SIMPLE_ASSIGN_NUMBER.matchEntire(row.text) }
                        LiquidPanelCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "${index + 1}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colorScheme.onSurfaceVariant
                                    )
                                    OutlinedTextField(
                                        value = row.text,
                                        onValueChange = { updated ->
                                            focusedLineId = row.id
                                            val next = lines.map { if (it.id == row.id) it.copy(text = updated) else it }
                                            lines = next
                                            activePreset = LiveSheetEngine.BUILT_IN_PRESETS.firstOrNull { preset ->
                                                preset.lines.size == next.size &&
                                                    preset.lines.zip(next).all { (p, l) -> p == l.text }
                                            }
                                        },
                                        singleLine = true,
                                        placeholder = { Text("Например: x = 10 или a + b") },
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (lines.size > 1) {
                                        IconButton(
                                            onClick = {
                                                val next = lines.filterNot { it.id == row.id }
                                                lines = next
                                                activePreset = LiveSheetEngine.BUILT_IN_PRESETS.firstOrNull { preset ->
                                                    preset.lines == next.map { it.text }
                                                }
                                            },
                                            modifier = Modifier.size(44.dp)
                                        ) {
                                            Text("✕", fontSize = 14.sp, color = colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    // Live drag-scrub bar for numeric variable lines (`a = 12`)
                                    if (assignMatch != null) {
                                        val varName = assignMatch.groupValues[1]
                                        val baseVal = assignMatch.groupValues[2].replace(',', '.').toDoubleOrNull() ?: 0.0
                                        val stepSize = remember(baseVal) {
                                            when {
                                                abs(baseVal) >= 1000.0 -> 50.0
                                                abs(baseVal) >= 100.0 -> 5.0
                                                abs(baseVal) >= 10.0 -> 1.0
                                                else -> 0.5
                                            }
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = colorScheme.secondaryContainer.copy(alpha = 0.72f),
                                            contentColor = colorScheme.onSecondaryContainer,
                                            modifier = Modifier
                                                .semantics { contentDescription = "Потяните влево или вправо, чтобы менять значение $varName" }
                                                .pointerInput(row.id, varName, baseVal, stepSize) {
                                                    var dragAccum = 0f
                                                    var curVal = baseVal
                                                    detectHorizontalDragGestures(
                                                        onDragStart = {
                                                            dragAccum = 0f
                                                            curVal = baseVal
                                                        },
                                                        onHorizontalDrag = { change, dragAmount ->
                                                            change.consume()
                                                            dragAccum += dragAmount
                                                            val stepPx = 18.dp.toPx().coerceAtLeast(12f)
                                                            val ticks = (dragAccum / stepPx).toInt()
                                                            if (ticks != 0) {
                                                                dragAccum -= ticks * stepPx
                                                                curVal += ticks * stepSize
                                                                val rounded = (curVal * 100.0).roundToInt() / 100.0
                                                                val fmtNum = NumericExpressionEngine.formatApproximation(rounded, 2)
                                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                                lines = lines.map {
                                                                    if (it.id == row.id) it.copy(text = "$varName = $fmtNum") else it
                                                                }
                                                            }
                                                        }
                                                    )
                                                }
                                        ) {
                                            Text(
                                                text = "⇄ тяните $varName",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp)
                                            )
                                        }
                                    } else {
                                        Box(modifier = Modifier.size(1.dp))
                                    }

                                    val graphCandidate = remember(row.text) {
                                        val clean = row.text.trim()
                                        if ('x' !in clean.lowercase()) null
                                        else if (runCatching { GraphEngine.compile(clean) != null }.getOrDefault(false)) clean
                                        else null
                                    }

                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (graphCandidate != null) {
                                            LiquidHeaderActionPill(
                                                text = "График →",
                                                height = 30.dp,
                                                onClick = { onOpenGraph(graphCandidate) }
                                            )
                                        }
                                        if (row.displayResult.isNotBlank()) {
                                            Surface(
                                                onClick = { if (!row.isError) copyText(row.displayResult) },
                                                shape = RoundedCornerShape(12.dp),
                                                color = if (row.isError) colorScheme.errorContainer else colorScheme.primaryContainer.copy(alpha = 0.72f),
                                                contentColor = if (row.isError) colorScheme.onErrorContainer else colorScheme.primary
                                            ) {
                                                Text(
                                                    text = if (row.isError) row.displayResult else "= ${row.displayResult}",
                                                    style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item(key = "add_row_btn") {
                        Button(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                val id = nextId++
                                lines = lines + LiveSheetLineInput(id, "")
                                activePreset = null
                                focusedLineId = id
                            },
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 12.dp)
                                .height(48.dp)
                        ) {
                            Text("+ Добавить строку", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            CopyFeedbackBanner(
                controller = copyController,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp)
            )
        }
    }
}
