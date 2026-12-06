package com.mathflow.app.input

import com.mathflow.app.engine.SyntaxError
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ExpressionInputControllerTest {
    @Test fun functionsAndPairsPutCursorInsideAndSkipExistingClose() {
        val editor = ExpressionInputController()
        editor.apply(ExpressionInputAction.InsertFunction("tan"))
        assertEquals("tan()", editor.state.text)
        assertEquals(4, editor.state.cursor)
        val skipped = editor.apply(ExpressionInputAction.InsertCloseParenthesis)
        assertTrue(skipped.skippedOverClosingParenthesis)
        assertEquals(5, editor.state.cursor)
        val pair = ExpressionInputController(ExpressionEditorState("2+", 2))
        pair.apply(ExpressionInputAction.InsertOpenParenthesis)
        assertEquals("2+()", pair.state.text)
        assertEquals(3, pair.state.cursor)
        val typed = ExpressionInputController(ExpressionEditorState("tan", 3))
        typed.apply(ExpressionInputAction.InsertOpenParenthesis)
        assertEquals("tan()", typed.state.text)
        assertEquals(4, typed.state.cursor)

        val pairAction = ExpressionInputController(ExpressionEditorState("x+", 2))
        pairAction.apply(ExpressionInputAction.InsertParenthesisPair)
        assertEquals("x+()", pairAction.state.text)
        assertEquals(3, pairAction.state.cursor)
        val closingAction = ExpressionInputController(ExpressionEditorState("(x", 2))
        closingAction.apply(ExpressionInputAction.InsertParenthesisPair)
        assertEquals("(x)", closingAction.state.text)
    }

    @Test fun selectionWrapAndFunctionInsertionAreAtomic() {
        val editor = ExpressionInputController(ExpressionEditorState("x + 2", 0, 5))
        editor.apply(ExpressionInputAction.InsertOpenParenthesis)
        assertEquals("(x + 2)", editor.state.text)
        assertEquals(6, editor.state.cursor)
        editor.apply(ExpressionInputAction.SetSelection(1, 6))
        editor.apply(ExpressionInputAction.InsertFunction("tan"))
        assertEquals("(tan(x + 2))", editor.state.text)
        assertEquals(10, editor.state.cursor)
        editor.apply(ExpressionInputAction.Undo)
        assertEquals("(x + 2)", editor.state.text)
        editor.apply(ExpressionInputAction.Redo)
        assertEquals("(tan(x + 2))", editor.state.text)
    }

    @Test fun smartBackspaceRemovesFunctionWrapperAndKeepsArgument() {
        val empty = ExpressionInputController(ExpressionEditorState("tan()", 4))
        empty.apply(ExpressionInputAction.Backspace)
        assertEquals("", empty.state.text)

        val unclosed = ExpressionInputController(ExpressionEditorState("tan(", 4))
        unclosed.apply(ExpressionInputAction.Backspace)
        assertEquals("", unclosed.state.text)

        val withArgument = ExpressionInputController(ExpressionEditorState("tan(x + 1)", 4))
        withArgument.apply(ExpressionInputAction.Backspace)
        assertEquals("x + 1", withArgument.state.text)
        withArgument.apply(ExpressionInputAction.Undo)
        assertEquals("tan(x + 1)", withArgument.state.text)

        val afterName = ExpressionInputController(ExpressionEditorState("tan(x)", 3))
        afterName.apply(ExpressionInputAction.Backspace)
        assertEquals("x", afterName.state.text)
    }

    @Test fun atomsSelectionsAndCursorMovementUseUtf16Boundaries() {
        val pi = ExpressionInputController(ExpressionEditorState("pi", 2))
        pi.apply(ExpressionInputAction.Backspace)
        assertEquals("", pi.state.text)
        val ans = ExpressionInputController(ExpressionEditorState("Ans", 3))
        ans.apply(ExpressionInputAction.Backspace)
        assertEquals("", ans.state.text)
        val pair = ExpressionInputController(ExpressionEditorState("()", 1))
        pair.apply(ExpressionInputAction.Backspace)
        assertEquals("", pair.state.text)
        val token = ExpressionInputController(ExpressionEditorState("sin(1)", 2, 4))
        token.apply(ExpressionInputAction.Backspace)
        assertEquals("", token.state.text)
        val cursor = ExpressionInputController(ExpressionEditorState("sin(1)+sin(2)", 1))
        assertEquals(0, cursor.nearestTokenBoundary(1, false))
        assertEquals(3, cursor.nearestTokenBoundary(1, true))
        assertEquals(7, cursor.nearestTokenBoundary(8, false))
        assertEquals(10, cursor.nearestTokenBoundary(8, true))
        val middle = ExpressionInputController(ExpressionEditorState("12+34", 2))
        middle.apply(ExpressionInputAction.InsertText("x"))
        assertEquals("12x+34", middle.state.text)
        assertEquals(3, middle.state.cursor)
    }

    @Test fun operatorsKeepUnaryMinusAndReplaceDuplicateBinaryOperator() {
        val replacement = ExpressionInputController(ExpressionEditorState("2+", 2))
        replacement.apply(ExpressionInputAction.InsertText("*"))
        assertEquals("2*", replacement.state.text)

        val unary = ExpressionInputController(ExpressionEditorState("2*-", 3))
        unary.apply(ExpressionInputAction.InsertText("3"))
        assertEquals("2*-3", unary.state.text)

        val replacementBeforeUnary = ExpressionInputController(ExpressionEditorState("2+-", 3))
        replacementBeforeUnary.apply(ExpressionInputAction.InsertText("*"))
        assertEquals("2*-", replacementBeforeUnary.state.text)

        val unicodeUnary = ExpressionInputController(ExpressionEditorState("2×", 2))
        unicodeUnary.apply(ExpressionInputAction.InsertText("−"))
        unicodeUnary.apply(ExpressionInputAction.InsertText("3"))
        assertEquals("2×−3", unicodeUnary.state.text)

        val replaceBeforeUnicodeUnary = ExpressionInputController(ExpressionEditorState("2×−", 3))
        replaceBeforeUnicodeUnary.apply(ExpressionInputAction.InsertText("+"))
        assertEquals("2+−", replaceBeforeUnicodeUnary.state.text)
    }

    @Test fun evaluationClosesOnlyUnambiguousParenthesesWithoutChangingEditorText() {
        val editor = ExpressionInputController(ExpressionEditorState("sin(30", 6))
        val prepared = editor.prepareForEvaluation().getOrThrow()
        assertEquals("sin(30", prepared.source)
        assertEquals("sin(30)", prepared.evaluationText)
        assertEquals(1, prepared.appendedClosingParentheses)
        assertEquals("sin(30", editor.state.text)
        val incomplete = ExpressionInputController(ExpressionEditorState("2+", 2)).prepareForEvaluation()
        assertIs<SyntaxError>(incomplete.exceptionOrNull())
        val extra = ExpressionInputController(ExpressionEditorState("2)", 2)).prepareForEvaluation()
        assertIs<SyntaxError>(extra.exceptionOrNull())
        val ambiguous = ExpressionInputController(ExpressionEditorState("foo(2", 5)).prepareForEvaluation()
        assertIs<SyntaxError>(ambiguous.exceptionOrNull())
    }

    @Test fun undoRedoRestoreCaretAndHistoryIsBounded() {
        val editor = ExpressionInputController(historyLimit = 2)
        editor.apply(ExpressionInputAction.InsertText("2"))
        editor.apply(ExpressionInputAction.InsertText("+"))
        editor.apply(ExpressionInputAction.InsertText("3"))
        editor.apply(ExpressionInputAction.Undo)
        assertEquals("2+", editor.state.text)
        assertEquals(2, editor.state.cursor)
        editor.apply(ExpressionInputAction.Redo)
        assertEquals("2+3", editor.state.text)
        editor.apply(ExpressionInputAction.Undo)
        editor.apply(ExpressionInputAction.Undo)
        assertFalse(editor.state.text.isEmpty())
    }
}
