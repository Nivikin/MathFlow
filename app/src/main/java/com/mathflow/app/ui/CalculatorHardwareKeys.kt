package com.mathflow.app.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import com.mathflow.app.engine.MathDisplayFormatter

internal fun Modifier.calculatorHardwareKeys(
    vm: CalculatorViewModel,
    decSep: Char,
    hasResult: Boolean,
    displayResultText: String,
    onMainKey: (String) -> Unit,
    onEditAction: (String) -> Unit,
    onLongPressCopy: (String) -> Unit,
    performSmartPaste: () -> Unit
): Modifier = this.onPreviewKeyEvent { ev ->
    if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
    if (ev.isCtrlPressed) {
        when (ev.key) {
            Key.C -> {
                val cleanCopy = MathDisplayFormatter.stripGroupingSpaces(displayResultText)
                    .trim().removePrefix("≈").trim()
                if (hasResult && cleanCopy.isNotBlank()) onLongPressCopy(cleanCopy)
                return@onPreviewKeyEvent true
            }
            Key.V -> {
                performSmartPaste()
                return@onPreviewKeyEvent true
            }
            Key.Z -> {
                if (ev.isShiftPressed) vm.redo() else vm.undo()
                return@onPreviewKeyEvent true
            }
            Key.Y -> {
                vm.redo()
                return@onPreviewKeyEvent true
            }
            else -> Unit
        }
    }
    when (ev.key) {
        Key.Enter, Key.NumPadEnter -> {
            onMainKey("=")
            return@onPreviewKeyEvent true
        }
        Key.Backspace -> {
            onEditAction("⌫")
            return@onPreviewKeyEvent true
        }
        Key.Escape, Key.Delete -> {
            onMainKey("AC")
            return@onPreviewKeyEvent true
        }
        Key.DirectionLeft -> {
            onEditAction("←")
            return@onPreviewKeyEvent true
        }
        Key.DirectionRight -> {
            onEditAction("→")
            return@onPreviewKeyEvent true
        }
        else -> Unit
    }
    val ch = ev.utf16CodePoint.takeIf { it > 0 }?.toChar() ?: return@onPreviewKeyEvent false
    when (ch) {
        in '0'..'9' -> { onMainKey(ch.toString()); true }
        '.', ',' -> { onMainKey(decSep.toString()); true }
        '+' -> { onMainKey("+"); true }
        '-', '−' -> { onMainKey("−"); true }
        '*', '×' -> { onMainKey("×"); true }
        '/', '÷' -> { onMainKey("÷"); true }
        '^' -> { onEditAction("^"); true }
        '(' -> { onEditAction("("); true }
        ')' -> { onEditAction(")"); true }
        '%' -> { onMainKey("%"); true }
        '!' -> { vm.applyBinaryOperatorInput { it.insertText("!") }; true }
        '=' -> { onMainKey("="); true }
        else -> false
    }
}