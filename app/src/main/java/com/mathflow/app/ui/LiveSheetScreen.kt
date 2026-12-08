package com.mathflow.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mathflow.app.R
import com.mathflow.app.engine.AngleMode
import com.mathflow.app.engine.LiveSheetEngine
import com.mathflow.app.engine.LiveSheetLineInput
import com.mathflow.app.engine.NumericExpressionEngine
import com.mathflow.app.engine.UserVariable
import com.mathflow.app.ui.theme.liquidGlassBorderBrush
import com.mathflow.app.ui.theme.liquidGlassSurfaceColor
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

private val SHEET_PRESETS: List<Pair<String, List<String>>> = listOf(
    "Треугольник" to listOf("a = 12", "b = 5", "c = hypot(a; b)", "S = a * b / 2", "P = a + b + c"),
    "Закон Ома" to listOf("U = 220", "R = 44", "I = U / R", "P = U * I"),
    "Смета + НДС" to listOf("price = 4800", "qty = 3", "sum = price * qty", "tax = sum * 20%", "sum + tax"),
    "Кинематика" to listOf("v0 = 15", "a = 2.5", "t = 6", "v = v0 + a * t", "S = v0 * t + a * t^2 / 2")
)

private val SIMPLE_ASSIGN_NUMBER = Regex("""^\s*([a-zA-Z_][a-zA-Z0-9_]*)\s*=\s*([+-]?\d+(?:[.,]\d+)?)\s*$""")

@Composable
fun LiveSheetScreen(
    angleMode: String,
    precision: Int,
    decimalSeparator: Char,
    userVariables: Map<String, UserVariable>,
    initialSavedLines: List<String>? = null,
    onSaveLines: (List<String>) -> Unit = {},
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.background.red < 0.5f && colorScheme.background.green < 0.5f
    val isAmoled = colorScheme.background == Color.Black
    val glassSurface = remember(colorScheme, isDark, isAmoled) {
        liquidGlassSurfaceColor(colorScheme, isDark, isAmoled, alpha = if (isDark) 0.78f else 0.90f)
    }
    val glassBorder = remember(isDark) { liquidGlassBorderBrush(isDark) }
    val angle = if (angleMode == "RAD") AngleMode.RAD else AngleMode.DEG

    var nextId by remember { mutableLongStateOf(100L) }
    var initializedFromSaved by remember { mutableStateOf(false) }
    var lines by remember {
        mutableStateOf(
            (initialSavedLines?.takeIf { it.isNotEmpty() } ?: SHEET_PRESETS.first().second)
                .mapIndexed { idx, txt -> LiveSheetLineInput(idx + 1L, txt) }
        )
    }
    var focusedLineId by remember { mutableLongStateOf(lines.lastOrNull()?.id ?: 1L) }
    var copiedNonce by remember { mutableIntStateOf(0) }

    LaunchedEffect(initialSavedLines) {
        if (!initializedFromSaved && !initialSavedLines.isNullOrEmpty()) {
            initializedFromSaved = true
            lines = initialSavedLines.mapIndexed { idx, txt -> LiveSheetLineInput(idx + 1L, txt) }
            focusedLineId = lines.lastOrNull()?.id ?: 1L
        }
    }

    LaunchedEffect(lines) {
        delay(350L)
        onSaveLines(lines.map { it.text })
    }

    LaunchedEffect(copiedNonce) {
        if (copiedNonce > 0) {
            delay(1300L)
            copiedNonce = 0
        }
    }

    fun copyText(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("MathFlow Лист", clean))
        copiedNonce += 1
    }

    val evaluated = remember(lines, angle, precision, decimalSeparator, userVariables) {
        LiveSheetEngine.evaluateSheet(lines, angle, precision, decimalSeparator, userVariables)
    }

    Surface(modifier = Modifier.fillMaxSize(), color = colorScheme.background) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onClose, modifier = Modifier.size(44.dp)) {
                        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Назад")
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Живой лист",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Свяжите строки переменными · тяните число для пересчёта",
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    OutlinedButton(
                        onClick = { copyText(LiveSheetEngine.exportPlainText(evaluated)) },
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text("Копировать", fontSize = 11.5.sp)
                    }
                }

                // Quick sheet templates
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SHEET_PRESETS.forEach { (title, presetLines) ->
                        Surface(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                lines = presetLines.map { txt ->
                                    val id = nextId++
                                    LiveSheetLineInput(id, txt)
                                }
                                focusedLineId = lines.lastOrNull()?.id ?: 1L
                            },
                            shape = RoundedCornerShape(999.dp),
                            color = colorScheme.surfaceVariant,
                            contentColor = colorScheme.onSurfaceVariant
                        ) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                // Quick math symbol bar for focused/last row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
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
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                            )
                        }
                    }
                }

                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(evaluated, key = { _, item -> item.id }) { index, row ->
                        val assignMatch = remember(row.text) { SIMPLE_ASSIGN_NUMBER.matchEntire(row.text) }
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = glassSurface,
                            border = BorderStroke(1.dp, glassBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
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
                                            lines = lines.map { if (it.id == row.id) it.copy(text = updated) else it }
                                        },
                                        singleLine = true,
                                        placeholder = { Text("Например: x = 10 или a + b") },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (lines.size > 1) {
                                        IconButton(
                                            onClick = { lines = lines.filterNot { it.id == row.id } },
                                            modifier = Modifier.size(30.dp)
                                        ) {
                                            Text("✕", fontSize = 13.sp, color = colorScheme.onSurfaceVariant)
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
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                            )
                                        }
                                    } else {
                                        Box(modifier = Modifier.size(1.dp))
                                    }

                                    if (row.displayResult.isNotBlank()) {
                                        Surface(
                                            onClick = { if (!row.isError) copyText(row.displayResult) },
                                            shape = RoundedCornerShape(10.dp),
                                            color = if (row.isError) colorScheme.errorContainer else colorScheme.primaryContainer.copy(alpha = 0.65f),
                                            contentColor = if (row.isError) colorScheme.onErrorContainer else colorScheme.primary
                                        ) {
                                            Text(
                                                text = if (row.isError) row.displayResult else "= ${row.displayResult}",
                                                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                            )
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
                                focusedLineId = id
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
                        ) {
                            Text("+ Добавить строку")
                        }
                    }
                }
            }

            if (copiedNonce > 0) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = colorScheme.inverseSurface,
                    contentColor = colorScheme.inverseOnSurface,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp)
                ) {
                    Text(
                        text = "Скопировано",
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }
}
