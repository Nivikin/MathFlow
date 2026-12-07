package com.mathflow.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mathflow.app.R
import com.mathflow.app.engine.MathDisplayFormatter
import com.mathflow.app.engine.SolutionStep
import com.mathflow.app.ui.theme.liquidGlassBorderBrush
import com.mathflow.app.ui.theme.liquidGlassSurfaceColor
import kotlinx.coroutines.delay

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SolutionStepsScreen(
    expression: String,
    result: String,
    steps: List<SolutionStep>,
    decimalSeparator: Char,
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

    var copiedFlag by remember { mutableStateOf(false) }
    LaunchedEffect(copiedFlag) {
        if (copiedFlag) {
            delay(1100L)
            copiedFlag = false
        }
    }

    fun copyFormulaQuietly(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("MathFlow", clean))
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            copiedFlag = true
        }
    }

    val formattedExpression = remember(expression, decimalSeparator) {
        MathDisplayFormatter.format(expression, decimalSeparator)
    }
    val formattedResult = remember(result, decimalSeparator) {
        MathDisplayFormatter.format(result, decimalSeparator)
    }

    Surface(modifier = Modifier.fillMaxSize(), color = colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClose, modifier = Modifier.size(42.dp)) {
                    Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Назад")
                }
                Text(
                    text = "Ход решения",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                if (copiedFlag) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = colorScheme.primaryContainer,
                        modifier = Modifier.padding(end = 8.dp)
                    ) {
                        Text(
                            text = "Скопировано",
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (formattedExpression.isNotBlank()) {
                    item(key = "source_expr") {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = glassSurface,
                            border = BorderStroke(1.dp, glassBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .combinedClickable(
                                    onClick = {},
                                    onLongClickLabel = "Скопировать выражение",
                                    onLongClick = { copyFormulaQuietly(formattedExpression) }
                                )
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Исходное выражение",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = formattedExpression,
                                    style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                                    fontWeight = FontWeight.Medium,
                                    color = colorScheme.onSurface
                                )
                            }
                        }
                    }
                }

                itemsIndexed(steps, key = { index, step -> "$index-${step.title}" }) { index, step ->
                    val formulaText = remember(step.formula, decimalSeparator) {
                        MathDisplayFormatter.format(step.formula, decimalSeparator)
                    }
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = glassSurface,
                        border = BorderStroke(1.dp, glassBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .combinedClickable(
                                onClick = {},
                                onLongClickLabel = "Скопировать шаг",
                                onLongClick = { copyFormulaQuietly(formulaText) }
                            )
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = colorScheme.primaryContainer,
                                    contentColor = colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(24.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = (index + 1).toString(),
                                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                                Text(
                                    text = step.title,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = formulaText,
                                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.SemiBold,
                                color = colorScheme.onSurface
                            )
                        }
                    }
                }

                if (formattedResult.isNotBlank()) {
                    item(key = "final_result") {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = colorScheme.primaryContainer.copy(alpha = if (isDark) 0.42f else 0.72f),
                            border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.28f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(22.dp))
                                .combinedClickable(
                                    onClick = {},
                                    onLongClickLabel = "Скопировать ответ",
                                    onLongClick = { copyFormulaQuietly(formattedResult) }
                                )
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 15.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Ответ",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colorScheme.primary
                                )
                                Text(
                                    text = formattedResult,
                                    style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"),
                                    fontWeight = FontWeight.Bold,
                                    color = colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
