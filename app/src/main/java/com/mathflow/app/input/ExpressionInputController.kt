package com.mathflow.app.input

import com.mathflow.app.engine.ExpressionParser
import com.mathflow.app.engine.FunctionRegistry
import com.mathflow.app.engine.SyntaxError

/** UTF-16 based editor state, independent of Android and Compose. */
data class ExpressionEditorState(
    val text: String = "",
    val selectionStart: Int = text.length,
    val selectionEnd: Int = selectionStart
) {
    init {
        require(selectionStart in 0..text.length && selectionEnd in 0..text.length)
    }

    val cursor: Int get() = selectionEnd
    val hasSelection: Boolean get() = selectionStart != selectionEnd
    val normalizedSelectionStart: Int get() = minOf(selectionStart, selectionEnd)
    val normalizedSelectionEnd: Int get() = maxOf(selectionStart, selectionEnd)
    val selection: IntRange get() = normalizedSelectionStart until normalizedSelectionEnd
}

sealed interface ExpressionInputAction {
    data class InsertText(val text: String) : ExpressionInputAction
    data class InsertFunction(val name: String) : ExpressionInputAction
    data object InsertOpenParenthesis : ExpressionInputAction
    data object InsertCloseParenthesis : ExpressionInputAction
    data object InsertParenthesisPair : ExpressionInputAction
    data object Backspace : ExpressionInputAction
    data object DeleteForward : ExpressionInputAction
    data object Undo : ExpressionInputAction
    data object Redo : ExpressionInputAction
    data class SetSelection(val start: Int, val end: Int = start) : ExpressionInputAction
}

data class ExpressionInputResult(
    val state: ExpressionEditorState,
    val changed: Boolean,
    val skippedOverClosingParenthesis: Boolean = false
)

data class PreparedExpression(
    val source: String,
    val evaluationText: String,
    val appendedClosingParentheses: Int
)

/** Stateful, deterministic editor controller. One user action creates at most one undo record. */
class ExpressionInputController(
    initialState: ExpressionEditorState = ExpressionEditorState(),
    private val historyLimit: Int = 100
) {
    var state: ExpressionEditorState = initialState
        private set
    private val undoStack = ArrayDeque<ExpressionEditorState>()
    private val redoStack = ArrayDeque<ExpressionEditorState>()

    init { require(historyLimit > 0) }

    /** Synchronizes direct keyboard/IME edits into the controller as one logical history action. */
    fun synchronizeFromTextField(next: ExpressionEditorState) {
        require(next.selectionStart in 0..next.text.length && next.selectionEnd in 0..next.text.length)
        if (next.text != state.text) {
            pushUndo(state)
            redoStack.clear()
        }
        state = next
    }

    fun apply(action: ExpressionInputAction): ExpressionInputResult {
        val before = state
        var skipped = false
        when (action) {
            is ExpressionInputAction.SetSelection -> {
                require(action.start in 0..state.text.length && action.end in 0..state.text.length)
                state = state.copy(selectionStart = action.start, selectionEnd = action.end)
            }
            ExpressionInputAction.Undo -> {
                if (undoStack.isNotEmpty()) {
                    redoStack.addLast(state)
                    state = undoStack.removeLast()
                }
            }
            ExpressionInputAction.Redo -> {
                if (redoStack.isNotEmpty()) {
                    pushUndo(state)
                    state = redoStack.removeLast()
                }
            }
            ExpressionInputAction.Backspace -> state = deleteBackward(state)
            ExpressionInputAction.DeleteForward -> state = deleteForward(state)
            ExpressionInputAction.InsertOpenParenthesis -> state = insertOpen(state)
            ExpressionInputAction.InsertCloseParenthesis -> {
                if (!state.hasSelection && state.cursor < state.text.length && state.text[state.cursor] == ')') {
                    state = state.copy(selectionStart = state.cursor + 1, selectionEnd = state.cursor + 1)
                    skipped = true
                } else state = replaceSelection(state, ")", state.cursor + 1)
            }
            ExpressionInputAction.InsertParenthesisPair -> state = insertPair(state)
            is ExpressionInputAction.InsertFunction -> state = insertFunction(state, action.name)
            is ExpressionInputAction.InsertText -> state = insertText(state, action.text)
        }
        if (state != before && action !is ExpressionInputAction.SetSelection &&
            action !is ExpressionInputAction.Undo && action !is ExpressionInputAction.Redo) {
            pushUndo(before)
            redoStack.clear()
        }
        return ExpressionInputResult(state, state != before, skipped)
    }

    fun prepareForEvaluation(): Result<PreparedExpression> {
        val source = state.text
        val balance = parenthesisBalance(source) ?: return Result.failure(SyntaxError("Лишняя закрывающая скобка", com.mathflow.app.engine.SourceRange(0, source.length)))
        val ambiguousOpen = if (balance > 0) ambiguousOpenAfterIdentifier(source) else null
        if (ambiguousOpen != null) {
            return Result.failure(SyntaxError("Скобка после неизвестного имени неоднозначна", com.mathflow.app.engine.SourceRange(ambiguousOpen, ambiguousOpen + 1)))
        }
        val repaired = source + ")".repeat(balance)
        return try {
            ExpressionParser(repaired).parse()
            Result.success(PreparedExpression(source, repaired, balance))
        } catch (error: RuntimeException) {
            Result.failure(error)
        }
    }

    /** Returns the nearest legal edge when an arrow key would enter a registered token. */
    fun nearestTokenBoundary(offset: Int, forward: Boolean): Int {
        require(offset in 0..state.text.length)
        for (spec in FunctionRegistry.functions) {
            val candidates = setOf(spec.name) + spec.aliases
            for (token in candidates) {
                var start = state.text.indexOf(token)
                while (start >= 0) {
                    if (isTokenBoundary(state.text, start, start + token.length) && offset > start && offset < start + token.length)
                        return if (forward) start + token.length else start
                    start = state.text.indexOf(token, start + 1)
                }
            }
        }
        for (spec in FunctionRegistry.constants) {
            for (token in setOf(spec.name) + spec.aliases) {
                var start = state.text.indexOf(token, ignoreCase = true)
                while (start >= 0) {
                    if (isTokenBoundary(state.text, start, start + token.length) && offset > start && offset < start + token.length)
                        return if (forward) start + token.length else start
                    start = state.text.indexOf(token, start + 1, ignoreCase = true)
                }
            }
        }
        return offset
    }

    private fun insertText(current: ExpressionEditorState, insertion: String): ExpressionEditorState {
        if (insertion.isEmpty()) return current
        if (insertion.length == 1 && insertion[0] in BINARY_OPERATORS) return insertOperator(current, insertion)
        return replaceSelection(current, insertion, current.normalizedSelectionStart + insertion.length)
    }

    private fun insertOperator(current: ExpressionEditorState, insertion: String): ExpressionEditorState {
        if (current.hasSelection) return replaceSelection(current, insertion, current.normalizedSelectionStart + insertion.length)
        val cursor = current.cursor
        if (isMinusSign(insertion[0]) || cursor == 0) return replaceSelection(current, insertion, cursor + insertion.length)
        val previous = current.text[cursor - 1]
        if (previous !in BINARY_OPERATORS) return replaceSelection(current, insertion, cursor + insertion.length)
        val previousIsUnaryMinus = isMinusSign(previous) && isUnaryPosition(current.text, cursor - 1)
        if (previousIsUnaryMinus && cursor >= 2 && current.text[cursor - 2] in BINARY_OPERATORS) {
            val updated = current.text.substring(0, cursor - 2) + insertion + current.text.substring(cursor - 1)
            return ExpressionEditorState(updated, cursor, cursor)
        }
        if (previousIsUnaryMinus) return current
        val updated = current.text.substring(0, cursor - 1) + insertion + current.text.substring(cursor)
        return ExpressionEditorState(updated, cursor, cursor)
    }

    private fun insertFunction(current: ExpressionEditorState, rawName: String): ExpressionEditorState {
        val spec = FunctionRegistry.function(rawName) ?: return current
        val selected = if (current.hasSelection) current.text.substring(current.normalizedSelectionStart, current.normalizedSelectionEnd) else ""
        val template = if (selected.isNotEmpty()) "${spec.name}($selected)" else spec.insertionTemplate
        val start = if (current.hasSelection) current.normalizedSelectionStart else current.cursor
        val cursor = if (selected.isNotEmpty()) start + spec.name.length + 1 + selected.length else start + spec.initialCursorOffset
        return replaceSelection(current, template, cursor)
    }

    private fun insertOpen(current: ExpressionEditorState): ExpressionEditorState {
        if (current.hasSelection) {
            val range = current.selection
            val selected = current.text.substring(range.first, range.last + 1)
            return replaceSelection(current, "($selected)", range.first + selected.length + 1)
        }
        val cursor = current.cursor
        val functionName = FunctionRegistry.functions.flatMap { listOf(it.name) + it.aliases }
            .distinct().sortedByDescending { it.length }
            .firstOrNull { name -> cursor >= name.length && current.text.regionMatches(cursor - name.length, name, 0, name.length, ignoreCase = true) &&
                isTokenBoundary(current.text, cursor - name.length, cursor) }
        if (functionName != null) {
            val start = cursor - functionName.length
            val canonical = FunctionRegistry.canonicalFunctionName(functionName) ?: functionName
            val replacement = "$canonical()"
            val updated = current.text.substring(0, start) + replacement + current.text.substring(cursor)
            return ExpressionEditorState(updated, start + canonical.length + 1, start + canonical.length + 1)
        }
        val value = "()"
        return replaceSelection(current, value, cursor + 1)
    }

    private fun insertPair(current: ExpressionEditorState): ExpressionEditorState {
        if (current.hasSelection) return insertOpen(current)
        val cursor = current.cursor
        if (cursor > 0 && current.text[cursor - 1] !in BINARY_OPERATORS + "(" && unmatchedOpenCount(current.text.substring(0, cursor)) > 0) {
            return replaceSelection(current, ")", cursor + 1)
        }
        return replaceSelection(current, "()", cursor + 1)
    }

    private fun deleteBackward(current: ExpressionEditorState): ExpressionEditorState {
        if (current.hasSelection) {
            val range = expandSelectionToTokens(current.text, current.selection)
            val adjusted = ExpressionEditorState(current.text, range.first, range.last + 1)
            return replaceSelection(adjusted, "", range.first)
        }
        val cursor = current.cursor
        if (cursor == 0) return current
        val paired = functionAroundCursor(current.text, cursor)
        if (paired != null) {
            val (nameStart, open, close) = paired
            val empty = close != null && current.text.substring(open + 1, close).isBlank()
            val updated = if (empty) current.text.removeRange(nameStart, close!! + 1) else {
                val noFunction = current.text.removeRange(nameStart, open + 1)
                if (close != null) noFunction.removeRange(close - (open + 1), close - open) else noFunction
            }
            return ExpressionEditorState(updated, nameStart, nameStart)
        }
        if (current.text[cursor - 1] == '(' && cursor < current.text.length && current.text[cursor] == ')') {
            val updated = current.text.removeRange(cursor - 1, cursor + 1)
            return ExpressionEditorState(updated, cursor - 1, cursor - 1)
        }
        val tokenStart = atomicTokenStart(current.text, cursor)
        val updated = current.text.removeRange(tokenStart, cursor)
        return ExpressionEditorState(updated, tokenStart, tokenStart)
    }

    private fun deleteForward(current: ExpressionEditorState): ExpressionEditorState {
        if (current.hasSelection) return deleteBackward(current)
        val cursor = current.cursor
        if (cursor >= current.text.length) return current
        if (current.text[cursor] == '(' && cursor + 1 < current.text.length && current.text[cursor + 1] == ')') {
            val updated = current.text.removeRange(cursor, cursor + 2)
            return ExpressionEditorState(updated, cursor, cursor)
        }
        val end = atomicTokenEnd(current.text, cursor)
        val updated = current.text.removeRange(cursor, end)
        return ExpressionEditorState(updated, cursor, cursor)
    }

    private fun replaceSelection(current: ExpressionEditorState, insertion: String, cursor: Int): ExpressionEditorState {
        val start = current.normalizedSelectionStart
        val end = current.normalizedSelectionEnd
        val updated = current.text.substring(0, start) + insertion + current.text.substring(end)
        return ExpressionEditorState(updated, cursor, cursor)
    }

    private fun functionAroundCursor(text: String, cursor: Int): Triple<Int, Int, Int?>? {
        val candidates = FunctionRegistry.functions.flatMap { listOf(it.name) + it.aliases }.distinct().sortedByDescending { it.length }
        val tokenStart = candidates.firstNotNullOfOrNull { name ->
            val start = cursor - name.length - 1
            if (start >= 0 && text.regionMatches(start, name, 0, name.length, ignoreCase = true) &&
                isTokenBoundary(text, start, start + name.length) && text[start + name.length] == '(') start else null
        } ?: run {
            candidates.firstNotNullOfOrNull { name ->
                val start = cursor - name.length
                if (start >= 0 && text.regionMatches(start, name, 0, name.length, ignoreCase = true) &&
                    isTokenBoundary(text, start, cursor) && cursor < text.length && text[cursor] == '(') start else null
            }
        } ?: return null
        val open = tokenStart + text.substring(tokenStart).indexOf('(')
        val close = matchingClose(text, open)
        return Triple(tokenStart, open, close)
    }

    private fun matchingClose(text: String, open: Int): Int? {
        var depth = 0
        for (index in open until text.length) {
            when (text[index]) {
                '(' -> depth++
                ')' -> if (--depth == 0) return index
            }
        }
        return null
    }

    private fun parenthesisBalance(text: String): Int? {
        var open = 0
        for (char in text) when (char) {
            '(', '（' -> open++
            ')', '）' -> if (--open < 0) return null
        }
        return open
    }

    private fun ambiguousOpenAfterIdentifier(text: String): Int? {
        val stack = ArrayDeque<Int>()
        text.forEachIndexed { index, char -> when (char) {
            '(', '（' -> stack.addLast(index)
            ')', '）' -> if (stack.isNotEmpty()) stack.removeLast()
        } }
        return stack.firstOrNull { open ->
            var end = open
            while (end > 0 && text[end - 1].isWhitespace()) end--
            var start = end
            while (start > 0 && (text[start - 1].isLetter() || text[start - 1] == 'π')) start--
            start < end && !FunctionRegistry.isFunction(text.substring(start, end))
        }
    }

    private fun unmatchedOpenCount(text: String): Int = parenthesisBalance(text) ?: 0

    private fun atomicTokenStart(text: String, end: Int): Int {
        val candidates = (FunctionRegistry.functions.flatMap { listOf(it.name) + it.aliases } +
            FunctionRegistry.constants.flatMap { listOf(it.name) + it.aliases }).distinct().sortedByDescending { it.length }
        return candidates.firstNotNullOfOrNull { token ->
            val start = end - token.length
            if (start >= 0 && text.regionMatches(start, token, 0, token.length, ignoreCase = true) && isTokenBoundary(text, start, end)) start else null
        } ?: end - 1
    }

    private fun atomicTokenEnd(text: String, start: Int): Int {
        val candidates = (FunctionRegistry.functions.flatMap { listOf(it.name) + it.aliases } +
            FunctionRegistry.constants.flatMap { listOf(it.name) + it.aliases }).distinct().sortedByDescending { it.length }
        return candidates.firstNotNullOfOrNull { token ->
            val end = start + token.length
            if (end <= text.length && text.regionMatches(start, token, 0, token.length, ignoreCase = true) && isTokenBoundary(text, start, end)) end else null
        } ?: start + 1
    }

    private fun expandSelectionToTokens(text: String, selection: IntRange): IntRange {
        var start = selection.first
        var end = selection.last + 1
        for (spec in FunctionRegistry.functions) for (token in setOf(spec.name) + spec.aliases) {
            var tokenStart = text.indexOf(token, ignoreCase = true)
            while (tokenStart >= 0) {
                val tokenEnd = tokenStart + token.length
                if (start < tokenEnd && end > tokenStart && isTokenBoundary(text, tokenStart, tokenEnd)) {
                    start = minOf(start, tokenStart)
                    val open = tokenEnd.takeIf { it < text.length && text[it] == '(' }
                    val close = open?.let { matchingClose(text, it) }
                    end = maxOf(end, close?.plus(1) ?: open?.plus(1) ?: tokenEnd)
                }
                tokenStart = text.indexOf(token, tokenStart + 1, ignoreCase = true)
            }
        }
        for (token in FunctionRegistry.constants.flatMap { listOf(it.name) + it.aliases }.distinct()) {
            var tokenStart = text.indexOf(token, ignoreCase = true)
            while (tokenStart >= 0) {
                val tokenEnd = tokenStart + token.length
            if (start < tokenEnd && end > tokenStart && isTokenBoundary(text, tokenStart, tokenEnd)) {
                    start = minOf(start, tokenStart)
                    end = maxOf(end, tokenEnd)
                }
                tokenStart = text.indexOf(token, tokenStart + 1, ignoreCase = true)
            }
        }
        return start until end
    }

    private fun isMinusSign(c: Char): Boolean = c == '-' || c == '−'

    private fun isUnaryPosition(text: String, index: Int): Boolean =
        index == 0 || text[index - 1] in BINARY_OPERATORS + "(;,"

    private fun isTokenBoundary(text: String, start: Int, end: Int): Boolean =
        (start == 0 || !text[start - 1].isLetter()) && (end == text.length || !text[end].isLetter())

    private fun pushUndo(previous: ExpressionEditorState) {
        undoStack.addLast(previous)
        while (undoStack.size > historyLimit) undoStack.removeFirst()
    }

    companion object {
        private const val BINARY_OPERATORS = "+−-*/÷×^"
    }
}
