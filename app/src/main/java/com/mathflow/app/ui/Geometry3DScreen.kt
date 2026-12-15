package com.mathflow.app.ui

import android.os.Build
import com.mathflow.app.ui.components.CopyFeedbackController
import com.mathflow.app.ui.theme.currentLiquidPalette
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.mathflow.app.R
import com.mathflow.app.engine.AngleMode
import com.mathflow.app.engine.Geometry3DEngine
import com.mathflow.app.engine.Geometry3DOutcome
import com.mathflow.app.engine.Geometry3DResult
import com.mathflow.app.engine.GeometryGivenMode
import com.mathflow.app.engine.GeometryMetric
import com.mathflow.app.engine.GeometryModelDimensions
import com.mathflow.app.engine.GeometryShape
import com.mathflow.app.ui.components.LiquidScrollableTabRibbon
import com.mathflow.app.ui.components.LiquidSegmentedSlider
import com.mathflow.app.ui.components.MathFlowTopBar
import com.mathflow.app.ui.theme.liquidGlassBorderBrush
import com.mathflow.app.ui.theme.liquidGlassSurfaceColor
import kotlinx.coroutines.delay

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Geometry3DScreen(
    angleMode: String,
    precision: Int,
    decimalSeparator: Char,
    onClose: () -> Unit,
    onInsertResult: (String) -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val colorScheme = MaterialTheme.colorScheme
    val liquid = currentLiquidPalette()
    val isDark = liquid.isDark
    val isAmoled = liquid.isAmoled

    var selectedShape by remember { mutableStateOf(GeometryShape.CONE) }
    val availableModes = remember(selectedShape) { GeometryGivenMode.modesFor(selectedShape) }
    var selectedMode by remember(selectedShape) { mutableStateOf(availableModes.first()) }
    var sidesCount by remember(selectedShape) {
        mutableIntStateOf(if (selectedShape == GeometryShape.PRISM) 6 else 4)
    }

    val fieldInputs = remember(selectedShape) {
        mutableStateMapOf<String, String>().apply {
            putAll(Geometry3DEngine.resolveModeSwitchInputs(availableModes.first(), null, decimalSeparator))
        }
    }
    LaunchedEffect(decimalSeparator) {
        fieldInputs.keys.toList().forEach { k ->
            val v = fieldInputs[k].orEmpty()
            val normalized = if (decimalSeparator == '.') v.replace(',', '.') else v.replace('.', decimalSeparator)
            if (normalized != v) fieldInputs[k] = normalized
        }
    }

    var copiedLabel by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(copiedLabel) {
        if (copiedLabel != null) {
            delay(1100L)
            copiedLabel = null
        }
    }

    fun copyMetricValue(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        CopyFeedbackController.copyToClipboard(context, "MathFlow 3D", clean)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            copiedLabel = clean
        }
    }

    val parsedInputs = selectedMode.fields.associate { f ->
        f.key to (Geometry3DEngine.parsePositive(fieldInputs[f.key].orEmpty()) ?: Double.NaN)
    }
    val engineAngleMode = AngleMode.fromCode(angleMode)
    val outcome = remember(selectedMode, parsedInputs.toMap(), sidesCount, engineAngleMode, decimalSeparator, precision) {
        Geometry3DEngine.calculate(
            mode = selectedMode,
            inputs = parsedInputs,
            sidesCount = sidesCount,
            angleMode = engineAngleMode,
            decimalSeparator = decimalSeparator,
            precision = precision
        )
    }

    var lastValidResult by remember(selectedShape) { mutableStateOf<Geometry3DResult?>(null) }
    if (outcome is Geometry3DOutcome.Success) {
        lastValidResult = outcome.result
    }
    val switchGivenMode: (GeometryGivenMode) -> Unit = { targetMode ->
        if (targetMode != selectedMode) {
            val nextFields = Geometry3DEngine.resolveModeSwitchInputs(targetMode, lastValidResult, decimalSeparator)
            selectedMode = targetMode
            nextFields.forEach { (k, v) -> fieldInputs[k] = v }
        }
    }
    val modelDimensions = (outcome as? Geometry3DOutcome.Success)?.result?.dimensions
        ?: lastValidResult?.dimensions
        ?: GeometryModelDimensions(shape = selectedShape, sidesCount = sidesCount)

    val glassSurface = remember(colorScheme, isDark, isAmoled) {
        liquidGlassSurfaceColor(colorScheme, isDark, isAmoled, alpha = if (isDark) 0.78f else 0.90f)
    }
    val glassBorder = remember(isDark) { liquidGlassBorderBrush(isDark) }

    Surface(modifier = Modifier.fillMaxSize(), color = colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Unified Top Bar
            MathFlowTopBar(
                title = stringResource(R.string.g3d_title),
                onBack = onClose,
                actions = {
                    if (copiedLabel != null) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = colorScheme.primaryContainer
                        ) {
                            Text(
                                text = stringResource(R.string.g3d_copied),
                                style = MaterialTheme.typography.labelSmall,
                                color = colorScheme.onPrimaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            )

            // 10-shape Liquid Glass scrollable ribbon with sliding capsule
            LiquidScrollableTabRibbon(
                options = GeometryShape.entries,
                selected = selectedShape,
                label = { it.title },
                onSelect = { selectedShape = it },
                horizontalPadding = 14.dp,
                height = 36.dp,
                fontSize = 12.sp
            )

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Interactive 3D Canvas Viewport
                item(key = "viewer_3d") {
                    Geometry3DViewer(dimensions = modelDimensions)
                }

                // Parameters ("Дано" + fields + side count for Pyramid/Prism)
                item(key = "inputs_card") {
                    Card(
                        shape = RoundedCornerShape(22.dp),
                        colors = CardDefaults.cardColors(containerColor = glassSurface),
                        border = BorderStroke(1.dp, glassBorder),
                        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.g3d_given_label),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colorScheme.onSurfaceVariant
                                )
                                if (availableModes.size in 2..4) {
                                    LiquidSegmentedSlider(
                                        options = availableModes,
                                        selected = selectedMode,
                                        label = { it.title },
                                        onSelect = switchGivenMode,
                                        modifier = Modifier.weight(1f),
                                        height = 34.dp,
                                        cornerRadius = 14.dp,
                                        fontSize = if (availableModes.size >= 4) 10.5.sp else 11.5.sp,
                                        horizontalItemPadding = 2.dp
                                    )
                                } else {
                                    Row(
                                        modifier = Modifier
                                            .weight(1f)
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        availableModes.forEach { mode ->
                                            val isModeSelected = mode == selectedMode
                                            Surface(
                                                onClick = { switchGivenMode(mode) },
                                                shape = RoundedCornerShape(999.dp),
                                                color = if (isModeSelected) colorScheme.primaryContainer else colorScheme.surfaceVariant,
                                                contentColor = if (isModeSelected) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant
                                            ) {
                                                Text(
                                                    text = mode.title,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            val sideOpts = Geometry3DEngine.sidesOptionsFor(selectedShape)
                            if (sideOpts.isNotEmpty()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.g3d_base_label),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colorScheme.onSurfaceVariant
                                    )
                                    LiquidSegmentedSlider(
                                        options = sideOpts,
                                        selected = sidesCount,
                                        label = { "n = $it" },
                                        onSelect = { sidesCount = it },
                                        modifier = Modifier.weight(1f),
                                        height = 34.dp,
                                        cornerRadius = 14.dp,
                                        fontSize = 11.5.sp
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                selectedMode.fields.forEach { field ->
                                    OutlinedTextField(
                                        value = fieldInputs[field.key].orEmpty(),
                                        onValueChange = { fieldInputs[field.key] = it },
                                        label = {
                                            Text(field.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }

                when (outcome) {
                    is Geometry3DOutcome.Error -> {
                        item(key = "error_card") {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = colorScheme.errorContainer.copy(alpha = 0.65f),
                                border = BorderStroke(1.dp, colorScheme.error.copy(alpha = 0.35f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = outcome.message,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colorScheme.error,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(14.dp)
                                )
                            }
                        }
                    }

                    is Geometry3DOutcome.Success -> {
                        val res = outcome.result
                        item(key = "primary_kpi") {
                            Card(
                                shape = RoundedCornerShape(22.dp),
                                colors = CardDefaults.cardColors(containerColor = colorScheme.surfaceContainer),
                                border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.25f))
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        HeroGeometryKpi(
                                            metric = res.volume,
                                            title = stringResource(R.string.g3d_kpi_volume),
                                            modifier = Modifier.weight(1f),
                                            onLongCopy = { copyMetricValue(res.volume.exactForm ?: res.volume.decimalValue) }
                                        )
                                        HeroGeometryKpi(
                                            metric = res.surfaceArea,
                                            title = stringResource(R.string.g3d_kpi_surface_area),
                                            modifier = Modifier.weight(1f),
                                            onLongCopy = { copyMetricValue(res.surfaceArea.exactForm ?: res.surfaceArea.decimalValue) }
                                        )
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedButton(
                                            onClick = { onInsertResult(res.volume.decimalValue) },
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(14.dp),
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 9.dp)
                                        ) {
                                            Text(stringResource(R.string.g3d_insert_volume), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        Button(
                                            onClick = { onInsertResult(res.surfaceArea.decimalValue) },
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(14.dp),
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 9.dp)
                                        ) {
                                            Text(stringResource(R.string.g3d_insert_area), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }
                        }

                        item(key = "all_metrics") {
                            Card(
                                shape = RoundedCornerShape(22.dp),
                                colors = CardDefaults.cardColors(containerColor = glassSurface),
                                border = BorderStroke(1.dp, glassBorder),
                                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                            ) {
                                Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                                    val copyActionLabel = stringResource(R.string.g3d_action_copy)
                                    Text(
                                        text = stringResource(R.string.g3d_all_metrics),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                                    )
                                    res.metrics.forEachIndexed { idx, m ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(10.dp))
                                                .combinedClickable(
                                                    onClickLabel = copyActionLabel,
                                                    onClick = { copyMetricValue(m.exactForm ?: m.decimalValue) },
                                                    onLongClickLabel = copyActionLabel,
                                                    onLongClick = { copyMetricValue(m.exactForm ?: m.decimalValue) }
                                                )
                                                .padding(horizontal = 6.dp, vertical = 8.dp),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "${m.label} (${m.symbol})",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = colorScheme.onSurfaceVariant,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Text(
                                                text = m.displayText,
                                                style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                                                fontWeight = FontWeight.SemiBold,
                                                textAlign = TextAlign.End
                                            )
                                        }
                                        if (idx < res.metrics.lastIndex) {
                                            HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.30f))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                item(key = "bottom_pad") {
                    Spacer(Modifier.height(16.dp))
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HeroGeometryKpi(
    metric: GeometryMetric,
    title: String,
    modifier: Modifier = Modifier,
    onLongCopy: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val copyActionLabel = stringResource(R.string.g3d_action_copy)
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colorScheme.primaryContainer.copy(alpha = 0.42f),
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(
                onClickLabel = copyActionLabel,
                onClick = onLongCopy,
                onLongClickLabel = copyActionLabel,
                onLongClick = onLongCopy
            )
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val primaryText = metric.exactForm ?: metric.decimalValue
            val textMeasurer = rememberTextMeasurer()
            val density = LocalDensity.current
            val baseStyle = MaterialTheme.typography.titleLarge.copy(
                fontWeight = FontWeight.Bold,
                fontFeatureSettings = "tnum"
            )
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val maxWidthPx = with(density) { maxWidth.toPx() }
                val fittedFontSize = remember(primaryText, maxWidthPx) {
                    val candidates = listOf(22f, 18f, 15f, 13.5f)
                    candidates.firstOrNull { spVal ->
                        textMeasurer.measure(
                            text = primaryText,
                            style = baseStyle.copy(fontSize = spVal.sp),
                            maxLines = 1,
                            softWrap = false
                        ).size.width <= maxWidthPx
                    }?.sp ?: 12.5.sp
                }
                Text(
                    text = primaryText,
                    style = baseStyle.copy(fontSize = fittedFontSize),
                    color = colorScheme.primary,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (!metric.exactForm.isNullOrBlank()) {
                Text(
                    text = "≈ ${metric.decimalValue}",
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
