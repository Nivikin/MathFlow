package com.mathflow.app.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ExpressionLanguageTest {
    @Test fun tokenizerPreservesPositionsAndNormalizesOperators() {
        val tokens = ExpressionTokenizer.tokenize("2 × π − 1,25e-2").filter { it.kind != TokenKind.EOF }
        assertEquals(listOf(TokenKind.NUMBER, TokenKind.MULTIPLY, TokenKind.IDENTIFIER, TokenKind.MINUS, TokenKind.NUMBER), tokens.map { it.kind })
        assertEquals(SourceRange(2, 3), tokens[1].sourceRange)
        assertEquals(SourceRange(4, 5), tokens[2].sourceRange)
        assertEquals("1.25e-2", tokens.last().text)
        assertEquals(SourceRange(8, 15), tokens.last().sourceRange)
    }

    @Test fun tokenizerAddsImplicitMultiplicationWithSyntheticPosition() {
        val tokens = ExpressionTokenizer.tokenize("2(3+4)")
        val multiply = tokens.single { it.kind == TokenKind.MULTIPLY }
        assertEquals(SourceRange(1, 1), multiply.sourceRange)
    }

    @Test fun tokenizerSupportsScientificNotationAndUnicodeOperators() {
        assertEquals("1e-3", ExpressionTokenizer.tokenize("1e−3").first().text)
        assertEquals(TokenKind.POWER, ExpressionTokenizer.tokenize("2**3").single { it.kind == TokenKind.POWER }.kind)
        assertEquals(TokenKind.SQUARE_ROOT, ExpressionTokenizer.tokenize("√9").first().kind)
    }

    @Test fun parserBuildsPositionedAstWithoutEvaluatingIt() {
        val root = NumericExpressionEngine.parse("2*(3+4)")
        assertIs<BinaryExpression>(root)
        assertEquals(BinaryOperator.MULTIPLY, root.operator)
        assertEquals(SourceRange(0, 7), root.sourceRange)
        assertIs<NumberLiteral>(root.left)
        val group = assertIs<GroupExpression>(root.right)
        assertEquals(SourceRange(2, 7), group.sourceRange)
        assertIs<BinaryExpression>(group.expression)
    }

    @Test fun parserKeepsPowerRightAssociativeAndUnaryMinusBelowPower() {
        val powers = assertIs<BinaryExpression>(NumericExpressionEngine.parse("2^3^2"))
        assertEquals(BinaryOperator.POWER, powers.operator)
        assertIs<BinaryExpression>(powers.right)
        val negative = assertIs<UnaryExpression>(NumericExpressionEngine.parse("-2^2"))
        assertEquals(UnaryOperator.MINUS, negative.operator)
        assertIs<BinaryExpression>(negative.operand)
    }

    @Test fun parserBuildsFunctionAndPostfixNodes() {
        val function = assertIs<FunctionCall>(NumericExpressionEngine.parse("min(2;3!)"))
        assertEquals("min", function.name)
        assertEquals(2, function.arguments.size)
        assertIs<PostfixExpression>(function.arguments[1])
    }

    @Test fun syntaxErrorsIncludeOffendingSourceRanges() {
        val error = assertFailsWith<SyntaxError> { NumericExpressionEngine.parse("2+*3") }
        assertEquals(SourceRange(2, 3), error.sourceRange)
        val unclosed = assertFailsWith<SyntaxError> { NumericExpressionEngine.parse("(2+3") }
        assertEquals(SourceRange(4, 4), unclosed.sourceRange)
    }

    @Test fun tokenizerAndParserEnforceResourceLimits() {
        assertFailsWith<ExpressionTooComplex> { ExpressionTokenizer.tokenize("1".repeat(ExpressionTokenizer.MAX_SOURCE_LENGTH + 1)) }
        assertFailsWith<ExpressionTooComplex> { NumericExpressionEngine.parse("(".repeat(70) + "1" + ")".repeat(70)) }
        assertTrue(ExpressionTokenizer.tokenize("1+2").size <= ExpressionTokenizer.MAX_TOKENS + 1)
    }

    @Test fun tokenizerRecognizesAlphanumericFunctionsOnBoundaries() {
        val tokens = ExpressionTokenizer.tokenize("log10(100)").filter { it.kind != TokenKind.EOF }
        assertEquals(listOf(TokenKind.IDENTIFIER, TokenKind.LEFT_PAREN, TokenKind.NUMBER, TokenKind.RIGHT_PAREN), tokens.map { it.kind })
        assertEquals("log10", tokens.first().text)
        val parsed = assertIs<FunctionCall>(NumericExpressionEngine.parse("log10(100)"))
        assertEquals("log10", parsed.name)

        val split = ExpressionTokenizer.tokenize("log100").filter { it.kind != TokenKind.EOF }
        assertEquals(listOf(TokenKind.IDENTIFIER, TokenKind.NUMBER), split.map { it.kind })
        assertEquals("log", split.first().text)
        assertFailsWith<SyntaxError> { NumericExpressionEngine.parse("log100") }
    }
}
