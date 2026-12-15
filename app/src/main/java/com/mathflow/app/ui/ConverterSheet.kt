package com.mathflow.app.ui

import android.os.Build
import com.mathflow.app.ui.components.CopyFeedbackController
import com.mathflow.app.ui.theme.currentLiquidPalette
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mathflow.app.R
import com.mathflow.app.engine.ConversionUnit
import com.mathflow.app.engine.MathDisplayFormatter
import com.mathflow.app.engine.NumericExpressionEngine
import com.mathflow.app.engine.NumericValue
import com.mathflow.app.engine.StatsRegressionEngine
import com.mathflow.app.engine.UnitCategory
import com.mathflow.app.engine.UnitConverter
import com.mathflow.app.ui.components.LiquidScrollableTabRibbon
import com.mathflow.app.ui.theme.liquidGlassBorderBrush
import com.mathflow.app.ui.theme.liquidGlassSurfaceColor
import kotlinx.coroutines.delay

private enum class ConverterSlot { TOP, BOTTOM }

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ConverterScreen(
    precision: Int,
    decimalSeparator: Char,
    initialCategory: UnitCategory = UnitCategory.LENGTH,
    onCategoryChanged: (UnitCategory) -> Unit = {},
    onClose: () -> Unit,
    onInsertResult: (String) -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val colorScheme = MaterialTheme.colorScheme
    val liquid = currentLiquidPalette()
    val isDark = liquid.isDark
    val isAmoled = liquid.isAmoled

    var searchOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    val filteredCategories = remember(searchQuery) { UnitConverter.filterCategories(searchQuery) }
    var category by remember { mutableStateOf(initialCategory) }
    LaunchedEffect(category) {
        onCategoryChanged(category)
    }
    val units = remember(category) { UnitConverter.unitsFor(category) }

    var fromUnit by remember(category) { mutableStateOf(UnitConverter.defaultPairFor(category).first) }
    var toUnit by remember(category) { mutableStateOf(UnitConverter.defaultPairFor(category).second) }
    var activeSlot by remember(category) { mutableStateOf(ConverterSlot.TOP) }

    fun evaluateExpressionDouble(raw: String): Double? {
        val clean = raw.trim()
        if (clean.isEmpty()) return null
        StatsRegressionEngine.parseNumber(clean)?.let { return it }
        val normalized = clean.replace(',', '.').replace('−', '-')
        val trimmedOp = normalized.trimEnd { it in setOf('+', '-', '*', '/', '×', '÷', ' ') }
        if (trimmedOp.isEmpty()) return null
        return runCatching {
            when (val res = NumericExpressionEngine.evaluateValue(trimmedOp)) {
                is NumericValue.Exact -> res.value.toDoubleChecked()
                is NumericValue.Approximate -> res.value
            }
        }.getOrNull()?.takeIf { it.isFinite() }
    }

    fun convertRawText(
        raw: String,
        src: ConversionUnit,
        dst: ConversionUnit
    ): String {
        if (category == UnitCategory.NUMBER_BASE) {
            return UnitConverter.convertNumberBase(raw, src.radix ?: 10, dst.radix ?: 10, groupDigits = true) ?: ""
        }
        val parsed = evaluateExpressionDouble(raw) ?: return ""
        return UnitConverter.formatValue(
            UnitConverter.convertClean(category, parsed, src, dst),
            precision,
            decimalSeparator
        )
    }

    var topText by remember(category) { mutableStateOf(UnitConverter.defaultSeedText(category)) }
    var bottomText by remember(category) {
        val seed = UnitConverter.defaultSeedText(category)
        val pair = UnitConverter.defaultPairFor(category)
        mutableStateOf(convertRawText(seed, pair.first, pair.second))
    }

    var swapTurns by remember { mutableIntStateOf(0) }
    val swapRotation by animateFloatAsState(
        targetValue = swapTurns * 180f,
        animationSpec = tween(durationMillis = 240),
        label = "converter_swap_rot"
    )
    var showAllUnits by remember { mutableStateOf(false) }
    var copiedSlot by remember { mutableStateOf<ConverterSlot?>(null) }

    LaunchedEffect(copiedSlot) {
        if (copiedSlot != null) {
            delay(1100L)
            copiedSlot = null
        }
    }

    fun updateFromTop(next: String) {
        topText = next
        bottomText = convertRawText(next, fromUnit, toUnit)
    }

    fun updateFromBottom(next: String) {
        bottomText = next
        topText = convertRawText(next, toUnit, fromUnit)
    }

    fun updateActive(next: String) {
        if (activeSlot == ConverterSlot.TOP) updateFromTop(next) else updateFromBottom(next)
    }

    fun activeRawText(): String = if (activeSlot == ConverterSlot.TOP) topText else bottomText
    fun activeUnit(): ConversionUnit = if (activeSlot == ConverterSlot.TOP) fromUnit else toUnit

    fun copyCleanText(value: String, slot: ConverterSlot? = null) {
        val clean = value.trim()
        if (clean.isEmpty() || clean == "—") return
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        CopyFeedbackController.copyToClipboard(context, "MathFlow", clean)
        if (slot != null && Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            copiedSlot = slot
        }
    }

    fun handleNumpadAction(token: String) {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        val current = activeRawText()
        val isNumBase = category == UnitCategory.NUMBER_BASE
        when (token) {
            "AC" -> updateActive("")
            "⌫" -> if (current.isNotEmpty()) updateActive(current.dropLast(1))
            "↑↓" -> {
                activeSlot = if (activeSlot == ConverterSlot.TOP) ConverterSlot.BOTTOM else ConverterSlot.TOP
            }
            "±" -> {
                val toggled = when {
                    current.isEmpty() -> "−"
                    current.startsWith("−") -> current.drop(1)
                    current.startsWith("-") -> current.drop(1)
                    else -> "−$current"
                }
                updateActive(toggled)
            }
            "−0,5", "+0,5" -> {
                if (category == UnitCategory.SHOE_SIZE) {
                    val delta = if (token.startsWith("+")) 0.5 else -0.5
                    val currVal = evaluateExpressionDouble(current) ?: 0.0
                    val nextVal = currVal + delta
                    val formatted = UnitConverter.formatValue(nextVal, 2, decimalSeparator)
                    if (formatted != "—") updateActive(formatted)
                }
            }
            "+", "−", "×", "÷" -> {
                if (isNumBase) return
                if (current.isEmpty() || current == "−") return
                val ops = setOf('+', '−', '-', '×', '*', '÷', '/')
                val last = current.last()
                val next = if (last in ops) current.dropLast(1) + token else current + token
                updateActive(next)
            }
            else -> {
                if (token == decimalSeparator.toString()) {
                    if (isNumBase) return
                    val lastToken = current.split('+', '−', '-', '×', '*', '÷', '/').lastOrNull().orEmpty()
                    if (decimalSeparator in lastToken || '.' in lastToken || ',' in lastToken) return
                    val toAppend = if (lastToken.isEmpty()) "0$decimalSeparator" else "$decimalSeparator"
                    updateActive(current + toAppend)
                } else {
                    val cleanInitial = if (current == "0" && token in "0".."9") token else current + token
                    updateActive(cleanInitial)
                }
            }
        }
    }

    val isNumberBase = category == UnitCategory.NUMBER_BASE
    val activeRadix = activeUnit().radix ?: 10
    val topEval = remember(topText, category) { if (isNumberBase) null else evaluateExpressionDouble(topText) }
    val bottomEval = remember(bottomText, category) { if (isNumberBase) null else evaluateExpressionDouble(bottomText) }

    val topHasExpr = !isNumberBase && topText.any { it in setOf('+', '−', '×', '÷', '*', '/') && topText.indexOf(it) > 0 }
    val bottomHasExpr = !isNumberBase && bottomText.any { it in setOf('+', '−', '×', '÷', '*', '/') && bottomText.indexOf(it) > 0 }

    val paceKmLabel = stringResource(R.string.conv_pace_km)
    val paceMiLabel = stringResource(R.string.conv_pace_mi)
    val topPaceHint = remember(category, fromUnit, topEval, paceKmLabel, paceMiLabel) {
        if (category == UnitCategory.RUNNING_PACE && fromUnit.id in setOf("min_km", "min_mi") && topEval != null) {
            UnitConverter.formatPaceMmSs(topEval)?.let { "$it /${if (fromUnit.id == "min_km") paceKmLabel else paceMiLabel}" }
        } else null
    }
    val bottomPaceHint = remember(category, toUnit, bottomEval, paceKmLabel, paceMiLabel) {
        if (category == UnitCategory.RUNNING_PACE && toUnit.id in setOf("min_km", "min_mi") && bottomEval != null) {
            UnitConverter.formatPaceMmSs(bottomEval)?.let { "$it /${if (toUnit.id == "min_km") paceKmLabel else paceMiLabel}" }
        } else null
    }
    val shoeHint = remember(category, activeSlot, topEval, bottomEval, fromUnit, toUnit, decimalSeparator) {
        if (category != UnitCategory.SHOE_SIZE) null
        else if (activeSlot == ConverterSlot.TOP) {
            UnitConverter.shoeOutOfRangeHint(topEval, fromUnit.id, decimalSeparator)
        } else {
            UnitConverter.shoeOutOfRangeHint(bottomEval, toUnit.id, decimalSeparator)
        }
    }

    val insertCandidate = remember(category, topText, bottomText, fromUnit, toUnit, activeSlot, decimalSeparator) {
        if (category == UnitCategory.NUMBER_BASE) {
            val decTarget = if (toUnit.radix == 10) {
                bottomText.replace(" ", "")
            } else {
                UnitConverter.numberBaseToDecimal(topText, fromUnit.radix ?: 10)
            }
            decTarget.orEmpty()
        } else {
            val targetRaw = if (activeSlot == ConverterSlot.TOP) bottomText else topText
            val trimmed = targetRaw.trim()
            if (trimmed.isBlank() || trimmed == "—") {
                val fallback = evaluateExpressionDouble(activeRawText())
                fallback?.let { UnitConverter.formatValue(it, precision, decimalSeparator) }.orEmpty()
            } else {
                MathDisplayFormatter.format(trimmed, decimalSeparator)
            }
        }
    }

    val allPreviewSource = if (activeSlot == ConverterSlot.TOP) topText else bottomText
    val allPreviewUnit = if (activeSlot == ConverterSlot.TOP) fromUnit else toUnit
    val allUnitsPreview = remember(category, allPreviewSource, allPreviewUnit, precision, decimalSeparator) {
        units.filter { it.id != allPreviewUnit.id }.map { target ->
            target to convertRawText(allPreviewSource, allPreviewUnit, target).ifBlank { "—" }
        }
    }

    val glassSurface = remember(colorScheme, isDark, isAmoled) {
        liquidGlassSurfaceColor(colorScheme, isDark, isAmoled, alpha = if (isDark) 0.78f else 0.92f)
    }
    val glassBorder = remember(isDark) { liquidGlassBorderBrush(isDark) }

    Surface(modifier = Modifier.fillMaxSize(), color = colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Minimalist One UI header: Back, Title, optional search toggle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        keyboardController?.hide()
                        onClose()
                    },
                    modifier = Modifier.size(44.dp)
                ) {
                    Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.conv_back))
                }
                Text(
                    text = stringResource(R.string.conv_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = {
                        searchOpen = !searchOpen
                        if (!searchOpen) {
                            searchQuery = ""
                            keyboardController?.hide()
                        }
                    },
                    modifier = Modifier.size(42.dp)
                ) {
                    Icon(
                        painterResource(if (searchOpen) R.drawable.ic_close else R.drawable.ic_search),
                        contentDescription = stringResource(if (searchOpen) R.string.conv_close_search else R.string.conv_search_category)
                    )
                }
            }

            AnimatedVisibility(visible = searchOpen) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { q ->
                        searchQuery = q
                        val matches = UnitConverter.filterCategories(q)
                        if (matches.isNotEmpty() && category !in matches) {
                            category = matches.first()
                        }
                    },
                    placeholder = {
                        Text(
                            stringResource(R.string.conv_search_placeholder),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    leadingIcon = {
                        Icon(
                            painterResource(R.drawable.ic_search),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(
                                    painterResource(R.drawable.ic_close),
                                    contentDescription = stringResource(R.string.conv_clear_search),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 4.dp)
                )
            }

            // Horizontally scrollable Liquid Glass category ribbon with sliding capsule
            LiquidScrollableTabRibbon(
                options = filteredCategories,
                selected = category,
                label = { it.title },
                onSelect = { category = it },
                horizontalPadding = 14.dp,
                height = 36.dp,
                fontSize = 12.sp
            )

            val copiedLabel = stringResource(R.string.conv_copied)
            val swapUnitsDesc = stringResource(R.string.conv_swap_units)

            // Upper section: two Liquid Glass cards + circular swap + collapsible "All units"
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        LiquidConverterCard(
                            units = units,
                            selected = fromUnit,
                            displayText = topText.ifEmpty { "0" },
                            isPlaceholderZero = topText.isEmpty(),
                            isActive = activeSlot == ConverterSlot.TOP,
                            subHint = buildList {
                                if (topHasExpr && topEval != null) {
                                    add("= ${UnitConverter.formatValue(topEval, precision, decimalSeparator)}")
                                }
                                topPaceHint?.let { add(it) }
                                if (activeSlot == ConverterSlot.TOP && shoeHint != null) add(shoeHint)
                                if (copiedSlot == ConverterSlot.TOP) add(copiedLabel)
                            }.joinToString(" · "),
                            surfaceColor = glassSurface,
                            glassBorder = glassBorder,
                            onActivate = { activeSlot = ConverterSlot.TOP },
                            onSelectUnit = { u ->
                                fromUnit = u
                                if (activeSlot == ConverterSlot.TOP) updateFromTop(topText)
                                else updateFromBottom(bottomText)
                            },
                            onLongCopy = { copyCleanText(topText, ConverterSlot.TOP) }
                        )

                        LiquidConverterCard(
                            units = units,
                            selected = toUnit,
                            displayText = bottomText.ifEmpty { "—" },
                            isPlaceholderZero = bottomText.isEmpty(),
                            isActive = activeSlot == ConverterSlot.BOTTOM,
                            subHint = buildList {
                                if (bottomHasExpr && bottomEval != null) {
                                    add("= ${UnitConverter.formatValue(bottomEval, precision, decimalSeparator)}")
                                }
                                bottomPaceHint?.let { add(it) }
                                if (activeSlot == ConverterSlot.BOTTOM && shoeHint != null) add(shoeHint)
                                if (copiedSlot == ConverterSlot.BOTTOM) add(copiedLabel)
                            }.joinToString(" · "),
                            surfaceColor = glassSurface,
                            glassBorder = glassBorder,
                            onActivate = { activeSlot = ConverterSlot.BOTTOM },
                            onSelectUnit = { u ->
                                toUnit = u
                                if (activeSlot == ConverterSlot.TOP) updateFromTop(topText)
                                else updateFromBottom(bottomText)
                            },
                            onLongCopy = { copyCleanText(bottomText, ConverterSlot.BOTTOM) }
                        )
                    }

                    // Circular floating swap button centered cleanly between the two cards
                    Surface(
                        onClick = {
                            val oldFrom = fromUnit
                            fromUnit = toUnit
                            toUnit = oldFrom
                            swapTurns += 1
                            if (activeSlot == ConverterSlot.TOP) {
                                updateFromTop(topText)
                            } else {
                                updateFromBottom(bottomText)
                            }
                        },
                        shape = CircleShape,
                        color = colorScheme.primaryContainer,
                        contentColor = colorScheme.onPrimaryContainer,
                        border = BorderStroke(1.dp, glassBorder),
                        shadowElevation = 2.dp,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(40.dp)
                            .semantics { contentDescription = swapUnitsDesc }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "⇅",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.graphicsLayer { rotationZ = swapRotation }
                            )
                        }
                    }
                }

                // Compact collapsible "Все единицы категории ▾" (collapsed by default)
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = glassSurface),
                    border = BorderStroke(1.dp, glassBorder),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { showAllUnits = !showAllUnits }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.conv_all_units_count, allUnitsPreview.size),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Medium,
                                color = colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = if (showAllUnits) "▴" else "▾",
                                style = MaterialTheme.typography.labelLarge,
                                color = colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        AnimatedVisibility(visible = showAllUnits) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Spacer(Modifier.height(6.dp))
                                allUnitsPreview.forEachIndexed { idx, (unit, formattedVal) ->
                                    val otherUnit = if (activeSlot == ConverterSlot.TOP) toUnit else fromUnit
                                    val isCurrentTarget = unit.id == otherUnit.id
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (isCurrentTarget) {
                                            colorScheme.primaryContainer.copy(alpha = 0.45f)
                                        } else {
                                            Color.Transparent
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .combinedClickable(
                                                onClick = {
                                                    if (activeSlot == ConverterSlot.TOP) {
                                                        toUnit = unit
                                                        updateFromTop(topText)
                                                    } else {
                                                        fromUnit = unit
                                                        updateFromBottom(bottomText)
                                                    }
                                                },
                                                onLongClick = { copyCleanText(formattedVal) }
                                            )
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 8.dp, vertical = 7.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = unit.label,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = colorScheme.onSurfaceVariant,
                                                modifier = Modifier.weight(1f),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = formattedVal,
                                                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (isCurrentTarget) colorScheme.primary else colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    if (idx < allUnitsPreview.lastIndex) {
                                        HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.25f))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Contextual helper strip for HEX (A..F) or Shoe Size (-0.5 / +0.5)
            if (isNumberBase && activeRadix == 16) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 3.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    listOf("A", "B", "C", "D", "E", "F").forEach { hex ->
                        ConverterPadButton(
                            label = hex,
                            role = ConverterPadRole.UTILITY,
                            height = 34.dp,
                            modifier = Modifier.weight(1f),
                            onClick = { handleNumpadAction(hex) }
                        )
                    }
                }
            } else if (category == UnitCategory.SHOE_SIZE) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 3.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ConverterPadButton(
                        label = "−0${decimalSeparator}5",
                        role = ConverterPadRole.UTILITY,
                        height = 34.dp,
                        modifier = Modifier.weight(1f),
                        onClick = { handleNumpadAction("−0,5") }
                    )
                    ConverterPadButton(
                        label = "+0${decimalSeparator}5",
                        role = ConverterPadRole.UTILITY,
                        height = 34.dp,
                        modifier = Modifier.weight(1f),
                        onClick = { handleNumpadAction("+0,5") }
                    )
                }
            }

            // Built-in One UI Numpad (never pops Gboard)
            ConverterNumpadGrid(
                decimalSeparator = decimalSeparator,
                isNumberBase = isNumberBase,
                activeRadix = activeRadix,
                canInsert = insertCandidate.isNotBlank() && insertCandidate != "—",
                onKey = ::handleNumpadAction,
                onInsert = {
                    if (insertCandidate.isNotBlank() && insertCandidate != "—") {
                        onInsertResult(insertCandidate)
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, top = 2.dp, bottom = 10.dp)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LiquidConverterCard(
    units: List<ConversionUnit>,
    selected: ConversionUnit,
    displayText: String,
    isPlaceholderZero: Boolean,
    isActive: Boolean,
    subHint: String,
    surfaceColor: Color,
    glassBorder: androidx.compose.ui.graphics.Brush,
    onActivate: () -> Unit,
    onSelectUnit: (ConversionUnit) -> Unit,
    onLongCopy: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    var menuExpanded by remember { mutableStateOf(false) }

    val dynamicFontSize = when {
        displayText.length > 20 -> 19.sp
        displayText.length > 13 -> 24.sp
        displayText.length > 9 -> 28.sp
        else -> 32.sp
    }

    val cardBorder = if (isActive) {
        BorderStroke(1.6.dp, colorScheme.primary.copy(alpha = 0.85f))
    } else {
        BorderStroke(1.dp, glassBorder)
    }

    val copyValueLabel = stringResource(R.string.conv_copy_value)

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = surfaceColor,
        border = cardBorder,
        shadowElevation = 0.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .combinedClickable(
                onClick = onActivate,
                onLongClickLabel = copyValueLabel,
                onLongClick = onLongCopy
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box {
                    Surface(
                        onClick = { menuExpanded = true },
                        shape = RoundedCornerShape(999.dp),
                        color = if (isActive) colorScheme.primaryContainer else colorScheme.surfaceVariant,
                        contentColor = if (isActive) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant
                    ) {
                        Text(
                            text = "${selected.label} ▾",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                        )
                    }
                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                        units.forEach { u ->
                            DropdownMenuItem(
                                text = { Text(u.label) },
                                onClick = {
                                    menuExpanded = false
                                    onSelectUnit(u)
                                }
                            )
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                if (subHint.isNotBlank()) {
                    Text(
                        text = subHint,
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.primary,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
            }

            Text(
                text = displayText,
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontSize = dynamicFontSize,
                    lineHeight = dynamicFontSize * 1.15f,
                    fontFeatureSettings = "tnum"
                ),
                fontWeight = if (isActive) FontWeight.Bold else FontWeight.SemiBold,
                color = when {
                    isPlaceholderZero -> colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                    isActive -> colorScheme.primary
                    else -> colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private enum class ConverterPadRole { DIGIT, UTILITY, OPERATOR, PRIMARY }

@Composable
private fun ConverterNumpadGrid(
    decimalSeparator: Char,
    isNumberBase: Boolean,
    activeRadix: Int,
    canInsert: Boolean,
    onKey: (String) -> Unit,
    onInsert: () -> Unit,
    modifier: Modifier = Modifier
) {
    val keyHeight = 42.dp
    val gap = 5.dp
    val sep = decimalSeparator.toString()

    fun digitEnabled(digit: Int): Boolean =
        !isNumberBase || digit < activeRadix

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(gap)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
            ConverterPadButton("AC", ConverterPadRole.UTILITY, keyHeight, Modifier.weight(1f), textColorOverride = MaterialTheme.colorScheme.error) { onKey("AC") }
            ConverterPadButton("⌫", ConverterPadRole.UTILITY, keyHeight, Modifier.weight(1f), iconRes = R.drawable.ic_backspace) { onKey("⌫") }
            ConverterPadButton("↑↓", ConverterPadRole.UTILITY, keyHeight, Modifier.weight(1f)) { onKey("↑↓") }
            ConverterPadButton("÷", ConverterPadRole.OPERATOR, keyHeight, Modifier.weight(1f), enabled = !isNumberBase) { onKey("÷") }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
            ConverterPadButton("7", ConverterPadRole.DIGIT, keyHeight, Modifier.weight(1f), enabled = digitEnabled(7)) { onKey("7") }
            ConverterPadButton("8", ConverterPadRole.DIGIT, keyHeight, Modifier.weight(1f), enabled = digitEnabled(8)) { onKey("8") }
            ConverterPadButton("9", ConverterPadRole.DIGIT, keyHeight, Modifier.weight(1f), enabled = digitEnabled(9)) { onKey("9") }
            ConverterPadButton("×", ConverterPadRole.OPERATOR, keyHeight, Modifier.weight(1f), enabled = !isNumberBase) { onKey("×") }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
            ConverterPadButton("4", ConverterPadRole.DIGIT, keyHeight, Modifier.weight(1f), enabled = digitEnabled(4)) { onKey("4") }
            ConverterPadButton("5", ConverterPadRole.DIGIT, keyHeight, Modifier.weight(1f), enabled = digitEnabled(5)) { onKey("5") }
            ConverterPadButton("6", ConverterPadRole.DIGIT, keyHeight, Modifier.weight(1f), enabled = digitEnabled(6)) { onKey("6") }
            ConverterPadButton("−", ConverterPadRole.OPERATOR, keyHeight, Modifier.weight(1f), enabled = !isNumberBase) { onKey("−") }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
            ConverterPadButton("1", ConverterPadRole.DIGIT, keyHeight, Modifier.weight(1f), enabled = digitEnabled(1)) { onKey("1") }
            ConverterPadButton("2", ConverterPadRole.DIGIT, keyHeight, Modifier.weight(1f), enabled = digitEnabled(2)) { onKey("2") }
            ConverterPadButton("3", ConverterPadRole.DIGIT, keyHeight, Modifier.weight(1f), enabled = digitEnabled(3)) { onKey("3") }
            ConverterPadButton("+", ConverterPadRole.OPERATOR, keyHeight, Modifier.weight(1f), enabled = !isNumberBase) { onKey("+") }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
            ConverterPadButton("±", ConverterPadRole.DIGIT, keyHeight, Modifier.weight(1f)) { onKey("±") }
            ConverterPadButton("0", ConverterPadRole.DIGIT, keyHeight, Modifier.weight(1f), enabled = digitEnabled(0)) { onKey("0") }
            ConverterPadButton(sep, ConverterPadRole.DIGIT, keyHeight, Modifier.weight(1f), enabled = !isNumberBase) { onKey(sep) }
            ConverterPadButton(stringResource(R.string.conv_to_calc_short), ConverterPadRole.PRIMARY, keyHeight, Modifier.weight(1f), enabled = canInsert, onClick = onInsert)
        }
    }
}

@Composable
private fun ConverterPadButton(
    label: String,
    role: ConverterPadRole,
    height: Dp,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    @DrawableRes iconRes: Int? = null,
    textColorOverride: Color? = null,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = currentLiquidPalette().isDark
    val bg = when (role) {
        ConverterPadRole.DIGIT -> if (isDark) colorScheme.surfaceContainerHigh else colorScheme.surfaceContainerLow
        ConverterPadRole.UTILITY -> colorScheme.surfaceVariant
        ConverterPadRole.OPERATOR -> colorScheme.primaryContainer.copy(alpha = if (isDark) 0.72f else 0.85f)
            .compositeOver(colorScheme.surface)
        ConverterPadRole.PRIMARY -> colorScheme.primary
    }
    val fg = textColorOverride ?: when (role) {
        ConverterPadRole.PRIMARY -> colorScheme.onPrimary
        ConverterPadRole.OPERATOR -> colorScheme.onPrimaryContainer
        ConverterPadRole.UTILITY -> colorScheme.onSurfaceVariant
        ConverterPadRole.DIGIT -> colorScheme.onSurface
    }
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(16.dp),
        color = if (enabled) bg else bg.copy(alpha = 0.42f),
        contentColor = if (enabled) fg else fg.copy(alpha = 0.30f),
        modifier = modifier.height(height)
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (iconRes != null) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = label,
                    modifier = Modifier.size(20.dp)
                )
            } else {
                Text(
                    text = label,
                    style = if (role == ConverterPadRole.PRIMARY) {
                        MaterialTheme.typography.labelMedium
                    } else {
                        MaterialTheme.typography.titleMedium
                    },
                    fontWeight = if (role == ConverterPadRole.PRIMARY || role == ConverterPadRole.OPERATOR) {
                        FontWeight.SemiBold
                    } else {
                        FontWeight.Medium
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
