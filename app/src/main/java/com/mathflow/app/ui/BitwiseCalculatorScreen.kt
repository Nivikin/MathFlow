package com.mathflow.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mathflow.app.R
import com.mathflow.app.engine.EngineStrings
import com.mathflow.app.ui.components.CopyFeedbackBanner
import com.mathflow.app.ui.components.LiquidPanelCard
import com.mathflow.app.ui.components.LiquidSegmentedSlider
import com.mathflow.app.ui.components.LiquidTogglePill
import com.mathflow.app.ui.components.MathFlowChromeTokens
import com.mathflow.app.ui.components.MathFlowTopBar
import com.mathflow.app.ui.components.rememberCopyController

enum class BitWidthMode(private val labelRu: String, private val labelEn: String, val bits: Int) {
    B8("8", "8", 8),
    B16("16", "16", 16),
    B32("32", "32", 32),
    B64("64 бит", "64-bit", 64);

    val label: String
        get() = EngineStrings.t(labelRu, labelEn)
}

private enum class HexKeypadTarget(private val labelRu: String, private val labelEn: String) {
    REG_A("Ввод в A", "Input A"),
    REG_B("Ввод в B", "Input B");

    val label: String
        get() = EngineStrings.t(labelRu, labelEn)
}

/** Pure-Kotlin 8/16/32/64-bit unsigned/signed bitwise formatting & math helpers (safe for 64-bit). */
object BitwiseEngine {
    fun maskFor(bits: Int): Long = if (bits >= 64) -1L else (1L shl bits) - 1L

    fun applyMask(value: Long, bits: Int): Long = value and maskFor(bits)

    fun formatDecimal(raw: Long, bits: Int, signed: Boolean): String {
        val masked = applyMask(raw, bits)
        if (bits == 64) {
            return if (signed) masked.toString() else java.lang.Long.toUnsignedString(masked)
        }
        val signBit = 1L shl (bits - 1)
        val decVal = if (signed && (masked and signBit) != 0L) masked - (1L shl bits) else masked
        return decVal.toString()
    }

    fun formatHex(raw: Long, bits: Int): String {
        val masked = applyMask(raw, bits)
        val hexRaw = java.lang.Long.toHexString(masked).uppercase()
        return "0x" + hexRaw.padStart(bits / 4, '0')
    }

    fun formatOct(raw: Long, bits: Int): String {
        val masked = applyMask(raw, bits)
        return "0o" + java.lang.Long.toOctalString(masked)
    }

    fun formatBin(raw: Long, bits: Int): String {
        val masked = applyMask(raw, bits)
        return java.lang.Long.toBinaryString(masked)
            .padStart(bits, '0')
            .chunked(4)
            .joinToString(" ")
    }

    fun appendHexDigit(current: Long, hexChar: Char, bits: Int): Long {
        val nibble = Character.digit(hexChar, 16)
        if (nibble < 0) return current
        val masked = applyMask(current, bits)
        return applyMask((masked shl 4) or nibble.toLong(), bits)
    }

    fun backspaceHexDigit(current: Long, bits: Int): Long {
        val masked = applyMask(current, bits)
        return applyMask(masked ushr 4, bits)
    }

    fun parseUnsignedHexOrDec(text: String, bits: Int): Long {
        val t = text.trim()
        if (t.isEmpty()) return 0L
        val parsed = runCatching {
            when {
                t.startsWith("0x", ignoreCase = true) -> java.lang.Long.parseUnsignedLong(t.drop(2), 16)
                t.startsWith("0b", ignoreCase = true) -> java.lang.Long.parseUnsignedLong(t.drop(2), 2)
                t.any { it in 'A'..'F' || it in 'a'..'f' } -> java.lang.Long.parseUnsignedLong(t, 16)
                else -> java.lang.Long.parseUnsignedLong(t, 10)
            }
        }.getOrDefault(0L)
        return applyMask(parsed, bits)
    }
}

private val HEX_KEYPAD_ROWS = listOf(
    listOf("C", "D", "E", "F"),
    listOf("8", "9", "A", "B"),
    listOf("4", "5", "6", "7"),
    listOf("0", "1", "2", "3")
)

@Composable
fun BitwiseCalculatorScreen(
    onInsertResult: (String) -> Unit,
    onClose: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val colorScheme = MaterialTheme.colorScheme
    val copyController = rememberCopyController("MathFlow Bitwise")

    var widthMode by remember { mutableStateOf(BitWidthMode.B32) }
    var rawBits by remember { mutableLongStateOf(0x00A5L) }
    var operandBBits by remember { mutableLongStateOf(0x00FFL) }
    var activeTarget by remember { mutableStateOf(HexKeypadTarget.REG_A) }
    var signedView by remember { mutableStateOf(false) }

    val mask = BitwiseEngine.maskFor(widthMode.bits)
    val masked = BitwiseEngine.applyMask(rawBits, widthMode.bits)
    val maskedB = BitwiseEngine.applyMask(operandBBits, widthMode.bits)

    val displayDec = BitwiseEngine.formatDecimal(masked, widthMode.bits, signedView)
    val hexStr = BitwiseEngine.formatHex(masked, widthMode.bits)
    val octStr = BitwiseEngine.formatOct(masked, widthMode.bits)
    val binStr = BitwiseEngine.formatBin(masked, widthMode.bits)
    val hexStrB = BitwiseEngine.formatHex(maskedB, widthMode.bits)

    fun copyText(text: String) = copyController.copy(text)

    Surface(modifier = Modifier.fillMaxSize(), color = colorScheme.background) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                MathFlowTopBar(
                    title = stringResource(R.string.bit_title),
                    onBack = onClose,
                    actions = {
                        LiquidTogglePill(
                            options = listOf(false, true),
                            selected = signedView,
                            label = { if (it) "INT" else "UINT" },
                            onSelect = { signedView = it },
                            modifier = Modifier.width(120.dp),
                            height = MathFlowChromeTokens.HeaderActionHeight,
                            fontSize = 11.5.sp,
                            horizontalItemPadding = 8.dp
                        )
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
                    LiquidSegmentedSlider(
                        options = BitWidthMode.entries,
                        selected = widthMode,
                        label = { it.label },
                        onSelect = { widthMode = it },
                        height = MathFlowChromeTokens.SegmentedHeight,
                        cornerRadius = MathFlowChromeTokens.SegmentedCornerRadius,
                        fontSize = 12.sp
                    )

                    // Live representations card (DEC / HEX / OCT / BIN)
                    LiquidPanelCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                BaseTile("DEC", displayDec, colorScheme.primary, { copyText(displayDec) }, Modifier.weight(1f))
                                BaseTile("HEX", hexStr, colorScheme.tertiary, { copyText(hexStr) }, Modifier.weight(1f))
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                BaseTile("OCT", octStr, colorScheme.secondary, { copyText(octStr) }, Modifier.weight(0.75f))
                                BaseTile("BIN", binStr, colorScheme.onSurface, { copyText("0b" + java.lang.Long.toBinaryString(masked)) }, Modifier.weight(1.25f))
                            }
                        }
                    }

                    // Shift & unary controls
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        listOf(
                            "<< 1" to { rawBits = BitwiseEngine.applyMask(masked shl 1, widthMode.bits) },
                            ">> 1" to { rawBits = BitwiseEngine.applyMask(masked ushr 1, widthMode.bits) },
                            "NOT ~" to { rawBits = BitwiseEngine.applyMask(masked.inv(), widthMode.bits) },
                            "0" to { rawBits = 0L },
                            "MAX" to { rawBits = mask }
                        ).forEach { (lbl, action) ->
                            OutlinedButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    action()
                                },
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(lbl, fontSize = 11.5.sp, maxLines = 1)
                            }
                        }
                    }

                    // Binary bitwise ops + built-in HEX 0-9 A-F keypad (no system IME required!)
                    LiquidPanelCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                LiquidTogglePill(
                                    options = HexKeypadTarget.entries,
                                    selected = activeTarget,
                                    label = { it.label },
                                    onSelect = { activeTarget = it },
                                    height = 34.dp,
                                    fontSize = 11.5.sp,
                                    modifier = Modifier.weight(1f)
                                )
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                    modifier = Modifier.padding(vertical = 2.dp)
                                ) {
                                    Text(
                                        text = "B: $hexStrB",
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.SemiBold
                                        ),
                                        color = colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                                    )
                                }
                            }

                            // Built-in HEX 0-9 A-F keypad
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                HEX_KEYPAD_ROWS.forEach { row ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        row.forEach { hexKey ->
                                            val isLetter = hexKey[0] in 'A'..'F'
                                            Surface(
                                                onClick = {
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    if (activeTarget == HexKeypadTarget.REG_A) {
                                                        rawBits = BitwiseEngine.appendHexDigit(rawBits, hexKey[0], widthMode.bits)
                                                    } else {
                                                        operandBBits = BitwiseEngine.appendHexDigit(operandBBits, hexKey[0], widthMode.bits)
                                                    }
                                                },
                                                shape = RoundedCornerShape(12.dp),
                                                color = if (isLetter) colorScheme.secondaryContainer else colorScheme.surfaceVariant.copy(alpha = 0.72f),
                                                contentColor = if (isLetter) colorScheme.onSecondaryContainer else colorScheme.onSurface,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(44.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Text(
                                                        text = hexKey,
                                                        style = MaterialTheme.typography.titleMedium.copy(
                                                            fontFamily = FontFamily.Monospace,
                                                            fontWeight = FontWeight.SemiBold
                                                        )
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            if (activeTarget == HexKeypadTarget.REG_A) {
                                                rawBits = BitwiseEngine.backspaceHexDigit(rawBits, widthMode.bits)
                                            } else {
                                                operandBBits = BitwiseEngine.backspaceHexDigit(operandBBits, widthMode.bits)
                                            }
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.weight(1f).height(44.dp)
                                    ) {
                                        Text(stringResource(R.string.bit_erase), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            if (activeTarget == HexKeypadTarget.REG_A) rawBits = 0L else operandBBits = 0L
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.weight(1f).height(44.dp)
                                    ) {
                                        Text(
                                    stringResource(R.string.bit_clear_reg, if (activeTarget == HexKeypadTarget.REG_A) "A" else "B"),
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf(
                                    "AND &" to { rawBits = BitwiseEngine.applyMask(masked and maskedB, widthMode.bits) },
                                    "OR |" to { rawBits = BitwiseEngine.applyMask(masked or maskedB, widthMode.bits) },
                                    "XOR ⊕" to { rawBits = BitwiseEngine.applyMask(masked xor maskedB, widthMode.bits) }
                                ).forEach { (lbl, op) ->
                                    Button(
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            op()
                                        },
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.weight(1f).height(44.dp)
                                    ) {
                                        Text(lbl, fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }

                    // Interactive clickable bit matrix (8 bits per row, supports up to 64 bits)
                    LiquidPanelCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val rows = widthMode.bits / 8
                            for (r in rows - 1 downTo 0) {
                                val hiBit = r * 8 + 7
                                val loBit = r * 8
                                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text("bit $hiBit", style = MaterialTheme.typography.labelSmall, color = colorScheme.onSurfaceVariant, fontSize = 10.sp)
                                        Text("bit $loBit", style = MaterialTheme.typography.labelSmall, color = colorScheme.onSurfaceVariant, fontSize = 10.sp)
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        for (bit in hiBit downTo loBit) {
                                            val isSet = ((masked ushr bit) and 1L) != 0L
                                            val bitDesc = stringResource(R.string.bit_cell_desc, bit, if (isSet) "1" else "0")
                                            Surface(
                                                onClick = {
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    rawBits = BitwiseEngine.applyMask(masked xor (1L shl bit), widthMode.bits)
                                                },
                                                shape = RoundedCornerShape(10.dp),
                                                color = if (isSet) colorScheme.primary else colorScheme.surfaceVariant.copy(alpha = 0.65f),
                                                contentColor = if (isSet) colorScheme.onPrimary else colorScheme.onSurfaceVariant,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .semantics { contentDescription = bitDesc }
                                            ) {
                                                Text(
                                                    text = if (isSet) "1" else "0",
                                                    style = MaterialTheme.typography.titleSmall.copy(
                                                        fontFamily = FontFamily.Monospace,
                                                        fontWeight = FontWeight.Bold
                                                    ),
                                                    textAlign = TextAlign.Center,
                                                    modifier = Modifier.padding(vertical = 8.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Button(
                        onClick = { onInsertResult(displayDec) },
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp)
                            .height(48.dp)
                    ) {
                        Text(stringResource(R.string.bit_insert_calc, displayDec), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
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

@Composable
private fun BaseTile(
    label: String,
    value: String,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = colorScheme.surfaceVariant.copy(alpha = 0.55f),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = colorScheme.onSurfaceVariant)
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                ),
                color = accent,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
