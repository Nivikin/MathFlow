package com.mathflow.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mathflow.app.R
import com.mathflow.app.data.LiveSheetEntity
import com.mathflow.app.engine.AngleMode
import com.mathflow.app.engine.CompiledGraphSpec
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
import com.mathflow.app.ui.export.MathPdfExporter
import com.mathflow.app.ui.export.PdfSection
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
    sheets: List<LiveSheetEntity> = emptyList(),
    userTemplates: List<LiveSheetEntity> = emptyList(),
    initialSavedLines: List<String>? = null,
    onCreateSheet: (title: String, lines: List<String>) -> Unit = { _, _ -> },
    onUpdateSheetLines: (sheetId: Long, lines: List<String>) -> Unit = { _, _ -> },
    onRenameSheet: (sheetId: Long, newTitle: String) -> Unit = { _, _ -> },
    onDeleteSheet: (sheetId: Long) -> Unit = {},
    onSaveAsTemplate: (title: String, lines: List<String>) -> Unit = { _, _ -> },
    onSaveLines: (List<String>) -> Unit = {},
    onOpenGraph: (String) -> Unit = {},
    onInsertResult: (String) -> Unit = {},
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val haptic = LocalHapticFeedback.current
    val colorScheme = MaterialTheme.colorScheme
    val copyController = rememberCopyController(stringResource(R.string.sheet_clip_label))
    val angle = AngleMode.fromCode(angleMode)

    var nextId by remember { mutableLongStateOf(100L) }
    var activeSheetId by remember { mutableLongStateOf(sheets.firstOrNull()?.id ?: -1L) }
    var loadedSheetId by remember { mutableLongStateOf(-1L) }
    var initializedFromLegacy by remember { mutableStateOf(false) }

    var lines by remember {
        mutableStateOf(
            (sheets.firstOrNull()?.decodeLines()
                ?: initialSavedLines?.takeIf { it.isNotEmpty() }
                ?: LiveSheetEngine.BUILT_IN_PRESETS.first().lines)
                .mapIndexed { idx, txt -> LiveSheetLineInput(idx + 1L, txt) }
        )
    }
    var focusedLineId by remember { mutableLongStateOf(lines.lastOrNull()?.id ?: 1L) }
    var renameDialogOpen by remember { mutableStateOf(false) }
    var templateDialogOpen by remember { mutableStateOf(false) }
    var dialogTitleInput by remember { mutableStateOf("") }

    // Synchronize active sheet selection from Room list
    LaunchedEffect(sheets) {
        if (sheets.isEmpty()) return@LaunchedEffect
        val existing = sheets.firstOrNull { it.id == activeSheetId }
        val target = existing ?: sheets.first()
        activeSheetId = target.id
        if (loadedSheetId != target.id) {
            loadedSheetId = target.id
            val decoded = target.decodeLines().ifEmpty { listOf("") }
            lines = decoded.map { txt -> LiveSheetLineInput(nextId++, txt) }
            focusedLineId = lines.lastOrNull()?.id ?: 1L
        }
    }

    LaunchedEffect(initialSavedLines, sheets.isEmpty()) {
        if (sheets.isEmpty() && !initializedFromLegacy && !initialSavedLines.isNullOrEmpty()) {
            initializedFromLegacy = true
            lines = initialSavedLines.map { txt -> LiveSheetLineInput(nextId++, txt) }
            focusedLineId = lines.lastOrNull()?.id ?: 1L
        }
    }

    val activeSheet = remember(sheets, activeSheetId) {
        sheets.firstOrNull { it.id == activeSheetId }
    }
    val defaultSheetTitle = stringResource(R.string.sheet_title)
    val activeTitle = activeSheet?.title ?: defaultSheetTitle

    // Debounced persistence into Room (active sheet) or legacy fallback
    LaunchedEffect(lines, activeSheetId) {
        delay(350L)
        val rawList = lines.map { it.text }
        if (activeSheetId > 0L && sheets.any { it.id == activeSheetId }) {
            onUpdateSheetLines(activeSheetId, rawList)
        } else {
            onSaveLines(rawList)
        }
    }

    val allPresets = remember(userTemplates) {
        val custom = userTemplates.map { tpl ->
            LiveSheetPreset(title = "★ ${tpl.title}", lines = tpl.decodeLines())
        }
        LiveSheetEngine.BUILT_IN_PRESETS + custom
    }
    var activePreset by remember(allPresets, lines) {
        val currentRaw = lines.map { it.text }
        mutableStateOf(allPresets.firstOrNull { it.lines == currentRaw })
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
        evaluated.lastOrNull { !it.isError && it.displayResult.isNotBlank() && it.inlineGraphExpression == null }?.displayResult
    }

    Surface(modifier = Modifier.fillMaxSize(), color = colorScheme.background) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                MathFlowTopBar(
                    title = stringResource(R.string.sheet_title),
                    onBack = onClose,
                    actions = {
                        if (lastValidResult != null) {
                            LiquidHeaderActionPill(
                                text = stringResource(R.string.sheet_to_calc),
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
                            text = "PDF",
                            onClick = {
                                val sections = evaluated.mapIndexedNotNull { idx, row ->
                                    if (row.text.isBlank()) null
                                    else PdfSection(
                                        heading = resources.getString(R.string.sheet_pdf_row, idx + 1),
                                        body = if (row.displayResult.isBlank() || row.isError) row.text else "${row.text}  =  ${row.displayResult}",
                                        detail = if (row.isError) resources.getString(R.string.sheet_pdf_error, row.displayResult) else null
                                    )
                                }
                                MathPdfExporter.shareVectorPdf(
                                    context = context,
                                    fileName = "mathflow_sheet.pdf",
                                    title = activeTitle,
                                    subtitle = resources.getString(R.string.sheet_pdf_subtitle, angleMode),
                                    sections = sections,
                                    footer = lastValidResult?.let { resources.getString(R.string.sheet_pdf_footer, it) }
                                )
                            }
                        )
                        LiquidHeaderActionPill(
                            text = "PNG",
                            onClick = {
                                val cardLines = evaluated
                                    .filter { it.text.isNotBlank() }
                                    .map { r -> if (r.displayResult.isBlank() || r.isError) r.text else "${r.text}  =  ${r.displayResult}" }
                                MathCardExporter.shareResultCard(
                                    context = context,
                                    title = activeTitle,
                                    lines = cardLines,
                                    highlightFooter = lastValidResult?.let { resources.getString(R.string.sheet_card_total, it) }
                                )
                            }
                        )
                        LiquidHeaderActionPill(
                            text = stringResource(R.string.sheet_copy_short),
                            onClick = { copyText(LiveSheetEngine.exportPlainText(evaluated)) }
                        )
                    }
                )

                // Multi-sheet selector bar (Room-backed sheets + create / rename / save template)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    sheets.forEach { sheet ->
                        val selected = sheet.id == activeSheetId
                        Surface(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                if (selected) {
                                    dialogTitleInput = sheet.title
                                    renameDialogOpen = true
                                } else {
                                    activeSheetId = sheet.id
                                    loadedSheetId = sheet.id
                                    val decoded = sheet.decodeLines().ifEmpty { listOf("") }
                                    lines = decoded.map { txt -> LiveSheetLineInput(nextId++, txt) }
                                    focusedLineId = lines.lastOrNull()?.id ?: 1L
                                }
                            },
                            shape = RoundedCornerShape(999.dp),
                            color = if (selected) colorScheme.primary else colorScheme.surfaceVariant.copy(alpha = 0.65f),
                            contentColor = if (selected) colorScheme.onPrimary else colorScheme.onSurfaceVariant
                        ) {
                            Text(
                                text = if (selected) "${sheet.title} ✎" else sheet.title,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                    Surface(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            val num = sheets.size + 1
                            onCreateSheet(resources.getString(R.string.sheet_default_name_num, num), listOf("a = 10", "f(x) = a * sin(x)"))
                        },
                        shape = RoundedCornerShape(999.dp),
                        color = colorScheme.secondaryContainer,
                        contentColor = colorScheme.onSecondaryContainer
                    ) {
                        Text(
                            text = stringResource(R.string.sheet_new_btn),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
                        )
                    }
                    Surface(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            dialogTitleInput = activeTitle
                            templateDialogOpen = true
                        },
                        shape = RoundedCornerShape(999.dp),
                        color = colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        contentColor = colorScheme.onSurfaceVariant
                    ) {
                        Text(
                            text = stringResource(R.string.sheet_to_template_btn),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }

                // Built-in presets + user-saved templates ribbon
                LiquidScrollableTabRibbon(
                    options = allPresets,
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
                    listOf(" = ", " + ", " - ", " * ", " / ", "^", "f(x) = ", "sin(x)", "hypot(", "sqrt(", "%", "; ", "(", ")", "π", "e").forEach { tok ->
                        val insertTokDesc = stringResource(R.string.sheet_insert_token_cd, tok)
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
                            modifier = Modifier.semantics { contentDescription = insertTokDesc }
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
                                        },
                                        singleLine = true,
                                        placeholder = { Text(stringResource(R.string.sheet_row_placeholder), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (lines.size > 1) {
                                        IconButton(
                                            onClick = {
                                                lines = lines.filterNot { it.id == row.id }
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
                                        val dragDesc = stringResource(R.string.sheet_scrub_cd, varName)
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = colorScheme.secondaryContainer.copy(alpha = 0.72f),
                                            contentColor = colorScheme.onSecondaryContainer,
                                            modifier = Modifier
                                                .semantics { contentDescription = dragDesc }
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
                                                text = stringResource(R.string.sheet_drag_var, varName),
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp)
                                            )
                                        }
                                    } else {
                                        Box(modifier = Modifier.size(1.dp))
                                    }

                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (row.inlineGraphExpression != null) {
                                            LiquidHeaderActionPill(
                                                text = stringResource(R.string.sheet_open_2d),
                                                height = 30.dp,
                                                onClick = { onOpenGraph(row.inlineGraphExpression) }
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
                                                    text = if (row.isError || row.inlineGraphExpression != null) row.displayResult else "= ${row.displayResult}",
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

                                // Live inline interactive mini-graph card for expressions with free `x`!
                                if (row.inlineGraphExpression != null) {
                                    InlineLiveSheetMiniGraph(
                                        expression = row.inlineGraphExpression,
                                        params = row.inlineGraphParams,
                                        angleMode = angle,
                                        decimalSeparator = decimalSeparator
                                    )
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
                                focusedLineId = id
                            },
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 12.dp)
                                .height(48.dp)
                        ) {
                            Text(stringResource(R.string.sheet_add_row), fontWeight = FontWeight.SemiBold)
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

    if (renameDialogOpen && activeSheet != null) {
        AlertDialog(
            onDismissRequest = { renameDialogOpen = false },
            title = { Text(stringResource(R.string.sheet_settings_dialog_title)) },
            text = {
                OutlinedTextField(
                    value = dialogTitleInput,
                    onValueChange = { dialogTitleInput = it.take(48) },
                    label = { Text(stringResource(R.string.sheet_name_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    onRenameSheet(activeSheet.id, dialogTitleInput)
                    renameDialogOpen = false
                }) { Text(stringResource(R.string.common_save)) }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (sheets.size > 1) {
                        TextButton(onClick = {
                            onDeleteSheet(activeSheet.id)
                            renameDialogOpen = false
                        }) {
                            Text(stringResource(R.string.common_delete), color = colorScheme.error)
                        }
                    }
                    OutlinedButton(onClick = { renameDialogOpen = false }) { Text(stringResource(R.string.common_cancel)) }
                }
            }
        )
    }

    if (templateDialogOpen) {
        AlertDialog(
            onDismissRequest = { templateDialogOpen = false },
            title = { Text(stringResource(R.string.sheet_save_template_title)) },
            text = {
                OutlinedTextField(
                    value = dialogTitleInput,
                    onValueChange = { dialogTitleInput = it.take(48) },
                    label = { Text(stringResource(R.string.sheet_template_name_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    onSaveAsTemplate(dialogTitleInput, lines.map { it.text })
                    templateDialogOpen = false
                }) { Text(stringResource(R.string.common_save)) }
            },
            dismissButton = {
                OutlinedButton(onClick = { templateDialogOpen = false }) { Text(stringResource(R.string.common_cancel)) }
            }
        )
    }
}

@Composable
private fun InlineLiveSheetMiniGraph(
    expression: String,
    params: Map<String, Double>,
    angleMode: AngleMode,
    decimalSeparator: Char
) {
    val colorScheme = MaterialTheme.colorScheme
    val spec = remember(expression) { GraphEngine.compile(expression) as? CompiledGraphSpec.SingleFunction }
        ?: return
    val xMin = -6.0
    val xMax = 6.0
    val samples = remember(spec, params, angleMode) {
        val count = 120
        val xs = DoubleArray(count + 1)
        val ys = DoubleArray(count + 1)
        var minY = Double.POSITIVE_INFINITY
        var maxY = Double.NEGATIVE_INFINITY
        for (i in 0..count) {
            val x = xMin + (xMax - xMin) * i / count
            val y = GraphEngine.evalSpecY(spec, x, angleMode, params)
            xs[i] = x
            ys[i] = y
            if (y.isFinite() && abs(y) < 1e5) {
                if (y < minY) minY = y
                if (y > maxY) maxY = y
            }
        }
        if (!minY.isFinite() || !maxY.isFinite()) {
            minY = -4.0; maxY = 4.0
        } else if (abs(maxY - minY) < 1e-4) {
            minY -= 2.0; maxY += 2.0
        } else {
            val pad = (maxY - minY) * 0.14
            minY -= pad; maxY += pad
        }
        Triple(xs, ys, minY to maxY)
    }
    var traceX by remember(expression) { mutableStateOf<Double?>(null) }
    val traceY = remember(traceX, spec, params, angleMode) {
        traceX?.let { GraphEngine.evalSpecY(spec, it, angleMode, params) }
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colorScheme.surfaceVariant.copy(alpha = 0.42f),
        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "x ∈ [−6; 6]",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = colorScheme.onSurfaceVariant
                )
                val tx = traceX
                val ty = traceY
                if (tx != null && ty != null && ty.isFinite()) {
                    Text(
                        text = GraphEngine.formatCoord(tx, ty, decimalSeparator),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFeatureSettings = "tnum",
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = colorScheme.primary
                    )
                } else if (params.isNotEmpty()) {
                    val paramHint = params.entries.take(3).joinToString(" · ") { (k, v) ->
                        "$k=${GraphEngine.formatAxisNumber(v, decimalSeparator)}"
                    }
                    Text(
                        text = paramHint,
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            val axisColor = colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
            val curveColor = colorScheme.primary
            val dotColor = colorScheme.tertiary
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(116.dp)
                    .pointerInput(expression, params, angleMode) {
                        detectHorizontalDragGestures(
                            onDragEnd = { traceX = null },
                            onDragCancel = { traceX = null },
                            onHorizontalDrag = { change, _ ->
                                change.consume()
                                val frac = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                traceX = xMin + (xMax - xMin) * frac
                            }
                        )
                    }
            ) {
                val (xs, ys, yBounds) = samples
                val (yMin, yMax) = yBounds
                fun toScreenX(x: Double): Float = ((x - xMin) / (xMax - xMin) * size.width).toFloat()
                fun toScreenY(y: Double): Float = (size.height - (y - yMin) / (yMax - yMin) * size.height).toFloat()

                if (0.0 in yMin..yMax) {
                    val y0 = toScreenY(0.0)
                    drawLine(axisColor, Offset(0f, y0), Offset(size.width, y0), strokeWidth = 1.dp.toPx())
                }
                if (0.0 in xMin..xMax) {
                    val x0 = toScreenX(0.0)
                    drawLine(axisColor, Offset(x0, 0f), Offset(x0, size.height), strokeWidth = 1.dp.toPx())
                }

                val path = Path()
                var penDown = false
                for (i in xs.indices) {
                    val y = ys[i]
                    if (!y.isFinite() || abs(y) > 1e5 || (penDown && i > 0 && GraphEngine.shouldBreakCurve(ys[i - 1], y, yMin, yMax))) {
                        penDown = false
                        continue
                    }
                    val sx = toScreenX(xs[i])
                    val sy = toScreenY(y).coerceIn(-size.height, size.height * 2f)
                    if (!penDown) {
                        path.moveTo(sx, sy)
                        penDown = true
                    } else {
                        path.lineTo(sx, sy)
                    }
                }
                drawPath(
                    path = path,
                    color = curveColor,
                    style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )

                val tx = traceX
                val ty = traceY
                if (tx != null && ty != null && ty.isFinite()) {
                    val sx = toScreenX(tx)
                    val sy = toScreenY(ty).coerceIn(0f, size.height)
                    drawLine(dotColor.copy(alpha = 0.45f), Offset(sx, 0f), Offset(sx, size.height), strokeWidth = 1.dp.toPx())
                    drawCircle(color = dotColor, radius = 4.5.dp.toPx(), center = Offset(sx, sy))
                }
            }
        }
    }
}
