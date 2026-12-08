package com.mathflow.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mathflow.app.R
import com.mathflow.app.ui.components.LiquidSegmentedSlider
import com.mathflow.app.ui.theme.liquidGlassBorderBrush
import com.mathflow.app.ui.theme.liquidGlassSurfaceColor
import kotlinx.coroutines.delay

private enum class BitWidthMode(val label: String, val bits: Int) {
    B8("8 бит", 8),
    B16("16 бит", 16),
    B32("32 бит", 32)
}

@Composable
fun BitwiseCalculatorScreen(
    onInsertResult: (String) -> Unit,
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

    var widthMode by remember { mutableStateOf(BitWidthMode.B16) }
    var rawBits by remember { mutableLongStateOf(0x00A5L) }
    var operandBText by remember { mutableStateOf("255") }
    var signedView by remember { mutableStateOf(false) }
    var copiedNonce by remember { mutableIntStateOf(0) }

    LaunchedEffect(copiedNonce) {
        if (copiedNonce > 0) {
            delay(1200L)
            copiedNonce = 0
        }
    }

    val mask = (1L shl widthMode.bits) - 1L
    val masked = rawBits and mask
    val signBit = 1L shl (widthMode.bits - 1)
    val displayDec = if (signedView && (masked and signBit) != 0L) {
        masked - (1L shl widthMode.bits)
    } else {
        masked
    }
    val hexStr = "0x" + masked.toString(16).uppercase().padStart(widthMode.bits / 4, '0')
    val octStr = "0o" + masked.toString(8)
    val binStr = masked.toString(2).padStart(widthMode.bits, '0')
        .chunked(4).joinToString(" ")

    fun copyText(text: String) {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("MathFlow Bitwise", text))
        copiedNonce += 1
    }

    fun parseOperandB(): Long {
        val t = operandBText.trim()
        return when {
            t.startsWith("0x", ignoreCase = true) -> t.drop(2).toLongOrNull(16) ?: 0L
            t.startsWith("0b", ignoreCase = true) -> t.drop(2).toLongOrNull(2) ?: 0L
            else -> t.toLongOrNull() ?: 0L
        } and mask
    }

    Surface(modifier = Modifier.fillMaxSize(), color = colorScheme.background) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onClose, modifier = Modifier.size(44.dp)) {
                        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Назад")
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Битовый калькулятор",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Нажимайте прямо по битам · DEC / HEX / OCT / BIN",
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                    Surface(
                        onClick = { signedView = !signedView },
                        shape = RoundedCornerShape(999.dp),
                        color = if (signedView) colorScheme.primaryContainer else colorScheme.surfaceVariant,
                        contentColor = if (signedView) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant
                    ) {
                        Text(
                            text = if (signedView) "INT" else "UINT",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }

                LiquidSegmentedSlider(
                    options = BitWidthMode.entries,
                    selected = widthMode,
                    label = { it.label },
                    onSelect = { widthMode = it },
                    height = 34.dp,
                    cornerRadius = 15.dp,
                    fontSize = 11.5.sp
                )

                // Live representations card
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = glassSurface,
                    border = BorderStroke(1.dp, glassBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            BaseTile("DEC", displayDec.toString(), colorScheme.primary, { copyText(displayDec.toString()) }, Modifier.weight(1f))
                            BaseTile("HEX", hexStr, colorScheme.tertiary, { copyText(hexStr) }, Modifier.weight(1f))
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            BaseTile("OCT", octStr, colorScheme.secondary, { copyText(octStr) }, Modifier.weight(0.75f))
                            BaseTile("BIN", binStr, colorScheme.onSurface, { copyText("0b" + masked.toString(2)) }, Modifier.weight(1.25f))
                        }
                    }
                }

                // Interactive clickable bit matrix (8 bits per row, grouped by nibbles)
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = glassSurface,
                    border = BorderStroke(1.dp, glassBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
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
                                        Surface(
                                            onClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                rawBits = masked xor (1L shl bit)
                                            },
                                            shape = RoundedCornerShape(10.dp),
                                            color = if (isSet) colorScheme.primary else colorScheme.surfaceVariant.copy(alpha = 0.65f),
                                            contentColor = if (isSet) colorScheme.onPrimary else colorScheme.onSurfaceVariant,
                                            modifier = Modifier
                                                .weight(1f)
                                                .semantics { contentDescription = "Бит $bit: ${if (isSet) "1" else "0"}" }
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

                // Shift & unary controls
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        "<< 1" to { rawBits = (masked shl 1) and mask },
                        ">> 1" to { rawBits = (masked ushr 1) and mask },
                        "NOT ~" to { rawBits = masked.inv() and mask },
                        "0" to { rawBits = 0L },
                        "MAX" to { rawBits = mask }
                    ).forEach { (lbl, action) ->
                        OutlinedButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                action()
                            },
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(lbl, fontSize = 11.5.sp, maxLines = 1)
                        }
                    }
                }

                // Binary bitwise operations with operand B
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = glassSurface,
                    border = BorderStroke(1.dp, glassBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = operandBText,
                            onValueChange = { operandBText = it },
                            label = { Text("Маска / операнд B (DEC, 0xHEX или 0bBIN)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(
                                "AND &" to { rawBits = (masked and parseOperandB()) and mask },
                                "OR |" to { rawBits = (masked or parseOperandB()) and mask },
                                "XOR ⊕" to { rawBits = (masked xor parseOperandB()) and mask }
                            ).forEach { (lbl, op) ->
                                Button(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        op()
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(lbl, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }

                Button(
                    onClick = { onInsertResult(displayDec.toString()) },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
                ) {
                    Text("Вставить $displayDec в калькулятор")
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
                color = accent
            )
        }
    }
}
