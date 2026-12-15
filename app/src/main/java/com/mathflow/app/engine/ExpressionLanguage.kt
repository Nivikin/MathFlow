package com.mathflow.app.engine

data class SourceRange(val start: Int, val endExclusive: Int) {
    init { require(start >= 0 && endExclusive >= start) }
}

sealed class MathEngineError(message: String, open val sourceRange: SourceRange? = null) : IllegalArgumentException(message)
class SyntaxError(message: String, override val sourceRange: SourceRange) : MathEngineError(message, sourceRange)
class DivisionByZero(override val sourceRange: SourceRange) : MathEngineError(EngineStrings.t("На ноль делить нельзя", "Cannot divide by zero"), sourceRange)
class DomainError(message: String, override val sourceRange: SourceRange) : MathEngineError(message, sourceRange)
class UnsupportedOperation(message: String, override val sourceRange: SourceRange? = null) : MathEngineError(message, sourceRange)
class ExpressionTooComplex(message: String, override val sourceRange: SourceRange? = null) : MathEngineError(message, sourceRange)
class NumericOverflow(message: String, override val sourceRange: SourceRange? = null) : MathEngineError(message, sourceRange)

enum class TokenKind {
    NUMBER, IDENTIFIER, PLUS, MINUS, MULTIPLY, DIVIDE, POWER, ANGLE,
    LEFT_PAREN, RIGHT_PAREN, LEFT_BRACKET, RIGHT_BRACKET, ARGUMENT_SEPARATOR, PERCENT, FACTORIAL, DEGREE, SQUARE_ROOT, EOF
}

data class Token(
    val kind: TokenKind,
    val text: String,
    val sourceRange: SourceRange,
    val isImplicit: Boolean = false
)

object ExpressionTokenizer {
    const val MAX_SOURCE_LENGTH = 512
    const val MAX_TOKENS = 512
    fun tokenize(source: String, knownVariables: Set<String> = emptySet()): List<Token> {
        if (source.length > MAX_SOURCE_LENGTH) throw ExpressionTooComplex(EngineStrings.t("Выражение длиннее $MAX_SOURCE_LENGTH символов", "Expression exceeds $MAX_SOURCE_LENGTH characters"))
        val raw = mutableListOf<Token>()
        var index = 0
        while (index < source.length) {
            val c = source[index]
            when {
                c.isWhitespace() -> index++
                isAsciiDigit(c) || c == '.' || c == ',' -> {
                    val start = index
                    var decimalSeparator: Char? = null
                    if (c == '.' || c == ',') decimalSeparator = c.also { index++ }
                    while (index < source.length && isAsciiDigit(source[index])) index++
                    if (index < source.length && (source[index] == '.' || source[index] == ',')) {
                        if (decimalSeparator != null) syntax(EngineStrings.t("В числе больше одного десятичного разделителя", "Number has more than one decimal separator"), index, index + 1)
                        decimalSeparator = source[index++]
                        while (index < source.length && isAsciiDigit(source[index])) index++
                    }
                    if (index == start || ((c == '.' || c == ',') && index == start + 1 && (index >= source.length || !isAsciiDigit(source[index - 1])))) {
                        syntax(EngineStrings.t("Некорректное число", "Invalid number"), start, (start + 1).coerceAtMost(source.length))
                    }
                    if (index < source.length && (source[index] == 'e' || source[index] == 'E')) {
                        val marker = index
                        var cursor = index + 1
                        if (cursor < source.length && (source[cursor] == '+' || source[cursor] == '-' || source[cursor] == '−')) cursor++
                        val digitsStart = cursor
                        while (cursor < source.length && isAsciiDigit(source[cursor])) cursor++
                        if (cursor > digitsStart) index = cursor else if (cursor > marker + 1) syntax(EngineStrings.t("Неполный показатель степени", "Incomplete exponent"), marker, cursor)
                    }
                    val spelling = source.substring(start, index).replace(',', '.').replace('−', '-')
                    raw += Token(TokenKind.NUMBER, spelling, SourceRange(start, index))
                }
                c == '∞' -> {
                    val start = index++
                    raw += Token(TokenKind.IDENTIFIER, "∞", SourceRange(start, index))
                }
                c.isLetter() || c in "ππεμħασλΦΩ" -> {
                    val start = index++
                    while (index < source.length && (source[index].isLetter() || source[index] in "ππεμħασλΦΩ_" || source[index] in '₀'..'₉')) index++
                    val alphanumericEnd = matchingAlphanumericFunctionEnd(source, start, index)
                        ?: matchingPhysicalConstantEnd(source, start, index)
                        ?: matchingKnownVariableEnd(source, start, index, knownVariables)
                    if (alphanumericEnd != null) index = alphanumericEnd
                    raw += Token(TokenKind.IDENTIFIER, source.substring(start, index), SourceRange(start, index))
                }
                else -> {
                    val start = index
                    val pairPower = c == '*' && index + 1 < source.length && source[index + 1] == '*'
                    val kind = when (c) {
                        '+', '＋' -> TokenKind.PLUS
                        '-', '−', '﹣', '－' -> TokenKind.MINUS
                        '*', '×', '·', '⋅', '∙', '∗' -> TokenKind.MULTIPLY
                        '/' , '÷', '∕' -> TokenKind.DIVIDE
                        '^' -> TokenKind.POWER
                        '∠' -> TokenKind.ANGLE
                        '(' , '（' -> TokenKind.LEFT_PAREN
                        ')', '）' -> TokenKind.RIGHT_PAREN
                        '[' -> TokenKind.LEFT_BRACKET
                        ']' -> TokenKind.RIGHT_BRACKET
                        ';' -> TokenKind.ARGUMENT_SEPARATOR
                        '%' -> TokenKind.PERCENT
                        '!' -> TokenKind.FACTORIAL
                        '°' -> TokenKind.DEGREE
                        '√' -> TokenKind.SQUARE_ROOT
                        else -> syntax(EngineStrings.t("Недопустимый символ: $c", "Invalid character: $c"), start, start + 1)
                    }
                    index += if (pairPower) 2 else 1
                    raw += Token(if (pairPower) TokenKind.POWER else kind, if (pairPower) "**" else source.substring(start, index), SourceRange(start, index))
                }
            }
            if (raw.size > MAX_TOKENS) throw ExpressionTooComplex(EngineStrings.t("В выражении больше $MAX_TOKENS токенов", "Expression exceeds $MAX_TOKENS tokens"))
        }

        val expanded = ArrayList<Token>(raw.size * 2 + 1)
        raw.forEach { current ->
            val previous = expanded.lastOrNull()
            if (previous != null && previous.kind != TokenKind.MULTIPLY && previous.kind != TokenKind.DIVIDE &&
                previous.kind != TokenKind.PLUS && previous.kind != TokenKind.MINUS && previous.kind != TokenKind.POWER &&
                previous.kind != TokenKind.ANGLE &&
                previous.kind != TokenKind.LEFT_PAREN && previous.kind != TokenKind.LEFT_BRACKET && previous.kind != TokenKind.ARGUMENT_SEPARATOR &&
                current.kind != TokenKind.ANGLE) {
                val previousEndsValue = previous.kind in setOf(TokenKind.NUMBER, TokenKind.RIGHT_PAREN, TokenKind.RIGHT_BRACKET, TokenKind.FACTORIAL, TokenKind.PERCENT, TokenKind.DEGREE) ||
                    (previous.kind == TokenKind.IDENTIFIER && !FunctionRegistry.isFunction(previous.text))
                val currentStartsValue = current.kind in setOf(TokenKind.NUMBER, TokenKind.IDENTIFIER, TokenKind.LEFT_PAREN, TokenKind.LEFT_BRACKET, TokenKind.SQUARE_ROOT)
                val isFunctionCall = previous.kind == TokenKind.IDENTIFIER && FunctionRegistry.isFunction(previous.text) && current.kind == TokenKind.LEFT_PAREN
                val isIdentifierFollowedByNumber = previous.kind == TokenKind.IDENTIFIER && current.kind == TokenKind.NUMBER
                if (previousEndsValue && currentStartsValue && !isFunctionCall && !isIdentifierFollowedByNumber) {
                    val at = current.sourceRange.start
                    expanded += Token(TokenKind.MULTIPLY, "*", SourceRange(at, at), isImplicit = true)
                }
            }
            expanded += current
        }
        val eofAt = source.length
        expanded += Token(TokenKind.EOF, "", SourceRange(eofAt, eofAt))
        if (expanded.size > MAX_TOKENS + 1) throw ExpressionTooComplex(EngineStrings.t("В выражении больше $MAX_TOKENS токенов", "Expression exceeds $MAX_TOKENS tokens"))
        return expanded
    }

    private fun isAsciiDigit(c: Char): Boolean = c in '0'..'9'

    private fun matchingAlphanumericFunctionEnd(source: String, start: Int, letterEnd: Int): Int? {
        if (letterEnd >= source.length || !isAsciiDigit(source[letterEnd])) return null
        for (candidate in FunctionRegistry.alphanumericFunctionNames) {
            val end = start + candidate.length
            if (end <= source.length &&
                source.regionMatches(start, candidate, 0, candidate.length, ignoreCase = true) &&
                (end == source.length || (!source[end].isLetterOrDigit() && source[end] != 'π'))
            ) {
                return end
            }
        }
        return null
    }

    private fun matchingPhysicalConstantEnd(source: String, start: Int, letterEnd: Int): Int? {
        if (letterEnd >= source.length || !isAsciiDigit(source[letterEnd])) return null
        for (candidate in PhysicalConstants.alphanumericNames) {
            val end = start + candidate.length
            if (end <= source.length &&
                source.regionMatches(start, candidate, 0, candidate.length, ignoreCase = true) &&
                (end == source.length || (!source[end].isLetterOrDigit() && source[end] != 'π' && source[end] != '_'))
            ) {
                return end
            }
        }
        return null
    }

    private fun matchingKnownVariableEnd(
        source: String,
        start: Int,
        letterEnd: Int,
        knownVariables: Set<String>
    ): Int? {
        if (knownVariables.isEmpty() || letterEnd >= source.length || !isAsciiDigit(source[letterEnd])) return null
        val sortedCandidates = knownVariables.sortedByDescending { it.length }
        for (candidate in sortedCandidates) {
            if (candidate.length <= letterEnd - start) continue
            val end = start + candidate.length
            if (end <= source.length &&
                source.regionMatches(start, candidate, 0, candidate.length, ignoreCase = true) &&
                (end == source.length || (!source[end].isLetterOrDigit() && source[end] != 'π' && source[end] != '_'))
            ) {
                return end
            }
        }
        return null
    }

    private fun syntax(message: String, start: Int, end: Int): Nothing = throw SyntaxError(message, SourceRange(start, end))
}

sealed interface ExpressionNode { val sourceRange: SourceRange }
data class NumberLiteral(val value: Rational, val lexeme: String, override val sourceRange: SourceRange) : ExpressionNode
data class Constant(val name: String, override val sourceRange: SourceRange) : ExpressionNode
data class UnaryExpression(val operator: UnaryOperator, val operand: ExpressionNode, override val sourceRange: SourceRange) : ExpressionNode
data class BinaryExpression(val operator: BinaryOperator, val left: ExpressionNode, val right: ExpressionNode, override val sourceRange: SourceRange) : ExpressionNode
data class FunctionCall(val name: String, val arguments: List<ExpressionNode>, override val sourceRange: SourceRange) : ExpressionNode
data class PostfixExpression(val operator: PostfixOperator, val operand: ExpressionNode, override val sourceRange: SourceRange) : ExpressionNode
data class GroupExpression(val expression: ExpressionNode, override val sourceRange: SourceRange) : ExpressionNode

enum class UnaryOperator { PLUS, MINUS, SQUARE_ROOT }
enum class BinaryOperator { ADD, SUBTRACT, MULTIPLY, DIVIDE, POWER }
enum class PostfixOperator { PERCENT, FACTORIAL, DEGREE }

class ExpressionParser(
    private val source: String,
    private val tokens: List<Token> = ExpressionTokenizer.tokenize(source),
    private val implicitMultHigherPrecedence: Boolean = false
) {
    constructor(
        source: String,
        knownVariables: Set<String>,
        implicitMultHigherPrecedence: Boolean = false
    ) : this(
        source = source,
        tokens = ExpressionTokenizer.tokenize(source, knownVariables),
        implicitMultHigherPrecedence = implicitMultHigherPrecedence
    )
    private var position = 0
    private var depth = 0

    fun parse(): ExpressionNode {
        if (peek().kind == TokenKind.EOF) throw SyntaxError(EngineStrings.t("Введите выражение", "Enter an expression"), peek().sourceRange)
        val result = expression(0)
        if (peek().kind != TokenKind.EOF) throw SyntaxError(EngineStrings.t("Лишний символ: ${peek().text}", "Unexpected token: ${peek().text}"), peek().sourceRange)
        return result
    }

    private fun expression(minBindingPower: Int): ExpressionNode = nested {
        var left = prefix()
        while (true) {
            val token = peek()
            if (token.kind == TokenKind.PERCENT || token.kind == TokenKind.FACTORIAL || token.kind == TokenKind.DEGREE) {
                if (40 < minBindingPower) break
                advance()
                val op = when (token.kind) {
                    TokenKind.PERCENT -> PostfixOperator.PERCENT
                    TokenKind.FACTORIAL -> PostfixOperator.FACTORIAL
                    else -> PostfixOperator.DEGREE
                }
                left = PostfixExpression(
                    op,
                    left,
                    SourceRange(left.sourceRange.start, token.sourceRange.endExclusive)
                )
                continue
            }
            if (token.kind == TokenKind.ANGLE) {
                if (28 < minBindingPower) break
                advance()
                val right = expression(29)
                left = FunctionCall(
                    "polar",
                    listOf(left, right),
                    SourceRange(left.sourceRange.start, right.sourceRange.endExclusive)
                )
                continue
            }
            val (leftPower, rightPower, operator) = when (token.kind) {
                TokenKind.PLUS -> Triple(10, 11, BinaryOperator.ADD)
                TokenKind.MINUS -> Triple(10, 11, BinaryOperator.SUBTRACT)
                TokenKind.MULTIPLY -> if (token.isImplicit && implicitMultHigherPrecedence) {
                    Triple(23, 24, BinaryOperator.MULTIPLY)
                } else {
                    Triple(20, 21, BinaryOperator.MULTIPLY)
                }
                TokenKind.DIVIDE -> Triple(20, 21, BinaryOperator.DIVIDE)
                TokenKind.POWER -> Triple(30, 30, BinaryOperator.POWER)
                else -> break
            }
            if (leftPower < minBindingPower) break
            advance()
            val right = expression(rightPower)
            left = BinaryExpression(operator, left, right, SourceRange(left.sourceRange.start, right.sourceRange.endExclusive))
        }
        left
    }

    private fun prefix(): ExpressionNode {
        val token = advance()
        return when (token.kind) {
            TokenKind.NUMBER -> {
                val value = try { Rational.fromDecimalLiteral(token.text) } catch (error: MathEngineError) {
                    when (error) {
                        is NumericOverflow -> throw NumericOverflow(error.message ?: EngineStrings.t("Число вне диапазона", "Number out of range"), token.sourceRange)
                        is ExpressionTooComplex -> throw ExpressionTooComplex(error.message ?: EngineStrings.t("Литерал слишком сложен", "Literal is too complex"), token.sourceRange)
                        else -> throw error
                    }
                }
                NumberLiteral(value, token.text, token.sourceRange)
            }
            TokenKind.PLUS, TokenKind.MINUS, TokenKind.SQUARE_ROOT -> {
                val operand = expression(25)
                val operator = when (token.kind) {
                    TokenKind.PLUS -> UnaryOperator.PLUS
                    TokenKind.MINUS -> UnaryOperator.MINUS
                    else -> UnaryOperator.SQUARE_ROOT
                }
                UnaryExpression(operator, operand, SourceRange(token.sourceRange.start, operand.sourceRange.endExclusive))
            }
            TokenKind.LEFT_PAREN -> {
                val inner = expression(0)
                val close = expect(TokenKind.RIGHT_PAREN, EngineStrings.t("Не закрыта скобка", "Unclosed parenthesis"))
                GroupExpression(inner, SourceRange(token.sourceRange.start, close.sourceRange.endExclusive))
            }
            TokenKind.LEFT_BRACKET -> {
                val elements = mutableListOf<ExpressionNode>()
                if (peek().kind != TokenKind.RIGHT_BRACKET) {
                    elements += expression(0)
                    while (peek().kind == TokenKind.ARGUMENT_SEPARATOR) {
                        advance()
                        elements += expression(0)
                    }
                }
                val close = expect(TokenKind.RIGHT_BRACKET, EngineStrings.t("Не закрыта квадратная скобка", "Unclosed square bracket"))
                FunctionCall("__list__", elements, SourceRange(token.sourceRange.start, close.sourceRange.endExclusive))
            }
            TokenKind.IDENTIFIER -> identifier(token)
            else -> throw SyntaxError(
                EngineStrings.t(
                    "Неожиданный символ: ${token.text.ifEmpty { "конец выражения" }}",
                    "Unexpected token: ${token.text.ifEmpty { "end of expression" }}"
                ),
                token.sourceRange
            )
        }
    }

    private fun identifier(token: Token): ExpressionNode {
        val functionName = FunctionRegistry.canonicalFunctionName(token.text)
        if (peek().kind == TokenKind.LEFT_PAREN && functionName != null) {
            advance()
            val args = mutableListOf<ExpressionNode>()
            if (peek().kind != TokenKind.RIGHT_PAREN) {
                args += expression(0)
                while (peek().kind == TokenKind.ARGUMENT_SEPARATOR) {
                    advance()
                    args += expression(0)
                }
            }
            val close = expect(TokenKind.RIGHT_PAREN, EngineStrings.t("Не закрыта скобка функции", "Unclosed function parenthesis"))
            return FunctionCall(functionName, args, SourceRange(token.sourceRange.start, close.sourceRange.endExclusive))
        }
        val constantName = FunctionRegistry.canonicalConstantName(token.text)
            ?: if (token.text == "I") "I" else PhysicalConstants.preserveCaseIfNeeded(token.text)
        return Constant(constantName, token.sourceRange)
    }

    private fun expect(kind: TokenKind, message: String): Token {
        if (peek().kind != kind) throw SyntaxError(message, peek().sourceRange)
        return advance()
    }

    private fun peek(): Token = tokens[position]
    private fun advance(): Token = tokens[position++]

    private inline fun <T> nested(block: () -> T): T {
        depth++
        if (depth > MAX_PARSE_DEPTH) {
            depth--
            throw ExpressionTooComplex(EngineStrings.t("Вложенность выражения превышает $MAX_PARSE_DEPTH уровней", "Expression nesting exceeds $MAX_PARSE_DEPTH levels"), peek().sourceRange)
        }
        try { return block() } finally { depth-- }
    }

    companion object { const val MAX_PARSE_DEPTH = 64 }
}
