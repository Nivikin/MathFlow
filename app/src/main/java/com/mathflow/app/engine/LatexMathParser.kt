package com.mathflow.app.engine

/**
 * Result of converting CoMER LaTeX output into the MathFlow expression language.
 * [ast] is filled for plain expressions; equations are validated through [EquationParser].
 */
data class LatexParseResult(
    val mathFlow: String,
    val ast: ExpressionNode? = null,
    val error: String? = null
)

/**
 * Converts the space-separated LaTeX token stream produced by CoMER into the MathFlow
 * expression syntax. The parser intentionally supports the CROHME vocabulary (fractions,
 * roots, powers, trig/log functions, sums, integrals, limits and basic relations) instead
 * of implementing the full TeX language.
 */
object LatexMathParser {

    fun parse(latex: String): LatexParseResult {
        if (latex.isBlank()) {
            return LatexParseResult("", error = EngineStrings.t("Пустой LaTeX", "Empty LaTeX"))
        }
        // Homework/exam expressions frequently end with trailing '=' or duplicated '= =' from OCR.
        val cleanedLatex = latex.trim().replace(Regex("""(?:\s*=\s*)+$"""), "").trim()
        if (cleanedLatex.isBlank()) {
            return LatexParseResult("", error = EngineStrings.t("Пустой LaTeX", "Empty LaTeX"))
        }
        val parser = Parser(tokenize(cleanedLatex))
        val text = parser.parse().trim().replace(Regex("""(?:\s*=\s*)+$"""), "").trim()
        val parserError = parser.error
        if (text.isBlank()) {
            return LatexParseResult(
                "",
                error = parserError ?: EngineStrings.t("Не удалось разобрать LaTeX", "Failed to parse LaTeX")
            )
        }
        if (text.any { it == '=' || it == '<' || it == '>' }) {
            val equation = runCatching { EquationParser.parse(text) }
            return LatexParseResult(
                mathFlow = text,
                error = parserError ?: equation.exceptionOrNull()?.message
            )
        }
        val expression = runCatching { ExpressionParser(text).parse() }
        return LatexParseResult(
            mathFlow = text,
            ast = expression.getOrNull(),
            error = parserError ?: expression.exceptionOrNull()?.message
        )
    }

    private fun tokenize(input: String): List<Tok> {
        val tokens = ArrayList<Tok>(input.length)
        var index = 0
        while (index < input.length) {
            val ch = input[index]
            when {
                ch.isWhitespace() -> index++
                ch == '\\' -> {
                    index++
                    if (index >= input.length) break
                    val next = input[index]
                    if (next.isLetter()) {
                        val start = index
                        while (index < input.length && input[index].isLetter()) index++
                        val name = input.substring(start, index)
                        if (name !in IGNORED_COMMANDS) tokens += Tok.Cmd(name)
                    } else {
                        index++
                        when (next) {
                            '{', '}', '|' -> tokens += Tok.Sym(next)
                            '\\' -> Unit
                            else -> if (next.toString() !in IGNORED_COMMANDS) {
                                tokens += Tok.Cmd(next.toString())
                            }
                        }
                    }
                }
                else -> {
                    tokens += Tok.Sym(ch)
                    index++
                }
            }
        }
        return tokens
    }

    private sealed interface Tok {
        data class Cmd(val name: String) : Tok
        data class Sym(val ch: Char) : Tok
    }

    private data class Node(val text: String, val precedence: Int)

    private class Parser(private val tokens: List<Tok>) {

        private var index = 0
        var error: String? = null
            private set

        fun parse(): String = parseRelation().text

        fun parseNode(): Node = parseRelation()

        private fun peek(offset: Int = 0): Tok? = tokens.getOrNull(index + offset)

        private fun next(): Tok? = tokens.getOrNull(index).also { if (it != null) index++ }

        private fun matchSym(ch: Char): Boolean {
            val token = peek()
            if (token is Tok.Sym && token.ch == ch) {
                index++
                return true
            }
            return false
        }

        private fun matchCommand(name: String): Boolean {
            val token = peek()
            if (token is Tok.Cmd && token.name == name) {
                index++
                return true
            }
            return false
        }

        private fun fail(message: String) {
            if (error == null) error = message
        }

        private fun parseRelation(): Node {
            var left = parseAdd()
            while (true) {
                val operator = readRelationOperator() ?: break
                val right = parseAdd()
                left = Node(
                    "${wrap(left, 1)} $operator ${wrap(right, 1)}",
                    PRECEDENCE_RELATION
                )
            }
            return left
        }

        private fun readRelationOperator(): String? {
            val token = peek() ?: return null
            if (token is Tok.Sym) {
                when (token.ch) {
                    '=' -> {
                        index++
                        return "="
                    }
                    '<' -> {
                        index++
                        return if (matchSym('=')) "<=" else "<"
                    }
                    '>' -> {
                        index++
                        return if (matchSym('=')) ">=" else ">"
                    }
                    '!' -> {
                        if (peek(1) is Tok.Sym && (peek(1) as Tok.Sym).ch == '=') {
                            index += 2
                            return "!="
                        }
                    }
                }
            }
            if (token is Tok.Cmd) {
                val operator = when (token.name) {
                    "leq", "le" -> "<="
                    "geq", "ge" -> ">="
                    "neq", "ne" -> "!="
                    "approx" -> "="
                    else -> null
                }
                if (operator != null) {
                    index++
                    return operator
                }
            }
            return null
        }

        private fun parseAdd(): Node {
            var left = parseMul()
            while (true) {
                val operator = when {
                    matchSym('+') -> "+"
                    matchSym('-') -> "-"
                    else -> null
                } ?: break
                val right = parseMul()
                val precedence = PRECEDENCE_ADD
                left = Node(
                    if (operator == "+") {
                        "${wrap(left, precedence)} + ${wrap(right, precedence + 1)}"
                    } else {
                        "${wrap(left, precedence)} - ${wrap(right, precedence + 1)}"
                    },
                    precedence
                )
            }
            return left
        }

        private fun parseMul(): Node {
            var left = parseUnary()
            while (true) {
                when {
                    matchSym('*') || matchSym('·') || matchSym('⋅') || matchSym('∙') || matchSym('×') ||
                        matchCommand("cdot") || matchCommand("times") || matchCommand("ast") || matchCommand("bullet") -> {
                        left = multiply(left, parseUnary())
                    }
                    matchSym('/') || matchCommand("div") -> {
                        left = divide(left, parseUnary())
                    }
                    startsValue(peek()) -> {
                        left = multiply(left, parseUnary())
                    }
                    else -> break
                }
            }
            return left
        }

        private fun parseUnary(): Node {
            if (matchSym('+')) return parseUnary()
            if (matchSym('-')) {
                val operand = parseUnary()
                return Node("-${wrap(operand, PRECEDENCE_UNARY)}", PRECEDENCE_UNARY)
            }
            return parsePower()
        }

        private fun parsePower(): Node {
            var base = parseAtom()
            while (true) {
                when {
                    matchSym('^') -> {
                        val exponent = parseScriptArgument()
                        base = Node(
                            "${wrap(base, PRECEDENCE_POWER + 1)}^${wrap(exponent, PRECEDENCE_POWER)}",
                            PRECEDENCE_POWER
                        )
                    }
                    matchSym('_') -> {
                        val subscript = parseScriptArgument()
                        base = Node("${wrap(base, PRECEDENCE_ATOM)}_${subscript.text}", PRECEDENCE_ATOM)
                    }
                    matchSym('!') -> {
                        base = Node("${wrap(base, 40)}!", 40)
                    }
                    else -> break
                }
            }
            return base
        }

        private fun parseAtom(): Node {
            val token = next()
                ?: return Node("", PRECEDENCE_ATOM).also {
                    fail(EngineStrings.t("Неожиданный конец формулы", "Unexpected end of formula"))
                }
            return when (token) {
                is Tok.Sym -> when {
                    token.ch.isDigit() || token.ch == '.' -> parseNumber(token.ch)
                    token.ch.isLetter() -> Node(token.ch.toString(), PRECEDENCE_ATOM)
                    token.ch == '(' -> parseParenthesized()
                    token.ch == '[' -> parseBracketed()
                    token.ch == '{' -> parseGroupBody('{', '}')
                    token.ch == '|' -> parseAbsolute()
                    token.ch == ',' -> Node(";", PRECEDENCE_ATOM)
                    else -> {
                        fail(EngineStrings.t("Неизвестный символ '${token.ch}'", "Unknown symbol '${token.ch}'"))
                        Node("", PRECEDENCE_ATOM)
                    }
                }
                is Tok.Cmd -> parseCommand(token.name)
            }
        }

        private fun parseNumber(first: Char): Node {
            val text = StringBuilder()
            text.append(first)
            var hasDot = first == '.'
            while (true) {
                val token = peek()
                if (token !is Tok.Sym) break
                when {
                    token.ch.isDigit() -> {
                        text.append(token.ch)
                        index++
                    }
                    token.ch == '.' && !hasDot -> {
                        hasDot = true
                        text.append('.')
                        index++
                    }
                    else -> break
                }
            }
            if (text.length == 1 && first == '.') {
                fail(EngineStrings.t("Некорректная десятичная запись", "Invalid decimal number"))
            }
            return Node(text.toString(), PRECEDENCE_ATOM)
        }

        private fun parseParenthesized(): Node {
            val inner = Parser(consumeGroupBody('(', ')')).parseNode()
            return Node("(${inner.text})", PRECEDENCE_ATOM)
        }

        private fun parseBracketed(): Node {
            val body = consumeGroupBody('[', ']')
            val parts = splitTopLevel(body, ',')
            if (parts.isEmpty()) return Node("[]", PRECEDENCE_ATOM)
            val rendered = parts.map { Parser(it).parse().trim() }
            return Node("[${rendered.joinToString("; ")}]", PRECEDENCE_ATOM)
        }

        private fun parseAbsolute(): Node {
            val body = consumeUntilSymbol('|')
            val inner = Parser(body).parse().trim()
            return Node("abs($inner)", PRECEDENCE_ATOM)
        }

        private fun parseGroupBody(open: Char, close: Char): Node {
            val body = consumeGroupBody(open, close)
            return Parser(body).parseNode()
        }

        private fun parseCommand(name: String): Node = when (name) {
            "frac" -> parseFraction()
            "sqrt" -> parseSquareRoot()
            "sin", "cos", "tan", "cot", "sec", "csc", "ln", "exp", "abs",
            "sinh", "cosh", "tanh", "coth", "sech", "csch" -> parseFunction(name)
            "tg" -> parseFunction("tan")
            "ctg" -> parseFunction("cot")
            "arcsin" -> parseFunction("asin")
            "arccos" -> parseFunction("acos")
            "arctan" -> parseFunction("atan")
            "lg" -> parseFunction("log10")
            "log" -> parseLog()
            "lim" -> parseLimit()
            "sum", "prod" -> parseSeries(if (name == "sum") "sum" else "prod")
            "int" -> parseIntegral()
            "pi" -> Node("pi", PRECEDENCE_ATOM)
            "theta" -> Node("theta", PRECEDENCE_ATOM)
            "alpha" -> Node("alpha", PRECEDENCE_ATOM)
            "beta" -> Node("beta", PRECEDENCE_ATOM)
            "gamma" -> Node("gamma", PRECEDENCE_ATOM)
            "lambda" -> Node("lambda", PRECEDENCE_ATOM)
            "mu" -> Node("mu", PRECEDENCE_ATOM)
            "phi" -> Node("phi", PRECEDENCE_ATOM)
            "sigma" -> Node("sigma", PRECEDENCE_ATOM)
            "Delta" -> Node("Delta", PRECEDENCE_ATOM)
            "Pi" -> Node("Pi", PRECEDENCE_ATOM)
            "infty" -> Node("∞", PRECEDENCE_ATOM)
            "pm", "mp" -> {
                fail(EngineStrings.t("Знак ± пока не поддерживается", "The ± sign is not supported yet"))
                Node("", PRECEDENCE_ATOM)
            }
            "in", "exists", "forall" -> {
                fail(EngineStrings.t("Логические символы пока не поддерживаются", "Logical symbols are not supported yet"))
                Node("", PRECEDENCE_ATOM)
            }
            "rightarrow", "to" -> {
                fail(EngineStrings.t("Стрелка допустима только в пределе или сумме", "Arrow is only allowed in a limit or series"))
                Node("", PRECEDENCE_ATOM)
            }
            else -> {
                fail(EngineStrings.t("Неизвестная LaTeX-команда \\$name", "Unknown LaTeX command \\$name"))
                Node("", PRECEDENCE_ATOM)
            }
        }

        private fun parseFraction(): Node {
            val numerator = parseTexSingleArgument()
            val denominator = parseTexSingleArgument()
            return Node(
                "${wrap(numerator, PRECEDENCE_MUL)}/${wrap(denominator, PRECEDENCE_MUL + 1)}",
                PRECEDENCE_MUL
            )
        }

        private fun parseSquareRoot(): Node {
            var rootIndex: Node? = null
            if (matchSym('[')) {
                index-- // consumeGroup expects the opening bracket to be current
                rootIndex = Parser(consumeGroup('[', ']')).parseNode()
            } else if (matchSym('_') || matchSym('^')) {
                rootIndex = parseScriptArgument()
            }
            val radicand = parseTexSingleArgument()
            return if (rootIndex == null) {
                Node("sqrt(${radicand.text})", PRECEDENCE_ATOM)
            } else {
                Node(
                    "root(${rootIndex.text}; ${radicand.text})",
                    PRECEDENCE_ATOM
                )
            }
        }

        private fun parseFunction(name: String): Node {
            val exponent = if (matchSym('^')) parseScriptArgument() else null
            if (matchSym('_')) parseScriptArgument() // subscripts on functions carry no meaning here
            val argument = parseArgument()
            val call = Node("$name(${argument.text})", PRECEDENCE_ATOM)
            return if (exponent == null) {
                call
            } else {
                Node(
                    "${wrap(call, PRECEDENCE_POWER + 1)}^${wrap(exponent, PRECEDENCE_POWER)}",
                    PRECEDENCE_POWER
                )
            }
        }

        private fun parseLog(): Node {
            val base = if (matchSym('_')) parseScriptArgument() else null
            val exponent = if (matchSym('^')) parseScriptArgument() else null
            val argument = parseArgument()
            val call = if (base == null) {
                Node("log(${argument.text})", PRECEDENCE_ATOM)
            } else {
                Node("log(${wrap(base, PRECEDENCE_ATOM)}; ${argument.text})", PRECEDENCE_ATOM)
            }
            return if (exponent == null) {
                call
            } else {
                Node(
                    "${wrap(call, PRECEDENCE_POWER + 1)}^${wrap(exponent, PRECEDENCE_POWER)}",
                    PRECEDENCE_POWER
                )
            }
        }

        private fun parseLimit(): Node {
            val spec = if (matchSym('_')) consumeScriptTokens() else emptyList()
            val arrow = splitOnArrow(spec)
            if (arrow == null) {
                fail(EngineStrings.t("Не удалось разобрать предел", "Failed to parse limit"))
                return Node("", PRECEDENCE_ATOM)
            }
            val variable = Parser(arrow.first).parse().trim()
            val target = Parser(arrow.second).parse().trim()
            val body = parseRelation()
            return Node("limit(${body.text}; $variable; $target)", PRECEDENCE_ATOM)
        }

        private fun parseSeries(name: String): Node {
            var lowerTokens: List<Tok>? = null
            var upperTokens: List<Tok>? = null
            repeat(2) {
                if (matchSym('_')) lowerTokens = consumeScriptTokens()
                if (matchSym('^')) upperTokens = consumeScriptTokens()
            }
            val bounds = lowerTokens?.let { splitOnRelation(it, '=') }
            if (bounds == null) {
                fail(EngineStrings.t("У суммы/произведения не указан индекс", "Missing index for sum/product"))
                return Node("", PRECEDENCE_ATOM)
            }
            val variable = Parser(bounds.first).parse().trim()
            val from = Parser(bounds.second).parse().trim()
            val to = upperTokens?.let { Parser(it).parse().trim() }
            val body = parseRelation()
            return if (to == null) {
                Node("$name(${body.text}; $variable; $from)", PRECEDENCE_ATOM)
            } else {
                Node("$name(${body.text}; $variable; $from; $to)", PRECEDENCE_ATOM)
            }
        }

        private fun parseIntegral(): Node {
            var lowerTokens: List<Tok>? = null
            var upperTokens: List<Tok>? = null
            repeat(2) {
                if (matchSym('_')) lowerTokens = consumeScriptTokens()
                if (matchSym('^')) upperTokens = consumeScriptTokens()
            }
            val remaining = tokens.subList(index, tokens.size).toList()
            index = tokens.size
            val differential = findDifferential(remaining)
            val integrandTokens = if (differential == null) remaining else remaining.dropLast(2)
            val variable = differential ?: "x"
            val integrand = Parser(integrandTokens).parse().trim()
            if (integrand.isBlank()) {
                fail(EngineStrings.t("Не удалось разобрать подынтегральное выражение", "Failed to parse integrand"))
                return Node("", PRECEDENCE_ATOM)
            }
            val lower = lowerTokens?.let { Parser(it).parse().trim() }
            val upper = upperTokens?.let { Parser(it).parse().trim() }
            return if (lower != null && upper != null) {
                Node("defint($integrand; $variable; $lower; $upper)", PRECEDENCE_ATOM)
            } else {
                Node("int($integrand; $variable)", PRECEDENCE_ATOM)
            }
        }

        private fun parseTexSingleArgument(): Node {
            val token = peek()
            return when {
                token is Tok.Sym && token.ch == '{' -> Parser(consumeGroup('{', '}')).parseNode()
                token is Tok.Sym && token.ch == '(' -> Parser(consumeGroup('(', ')')).parseNode()
                token is Tok.Sym && (token.ch.isDigit() || token.ch.isLetter()) -> {
                    index++
                    Node(token.ch.toString(), PRECEDENCE_ATOM)
                }
                else -> parsePower()
            }
        }

        private fun parseArgument(): Node {
            val token = peek()
            return if (token is Tok.Sym && (token.ch == '{' || token.ch == '(')) {
                val open = token.ch
                val close = if (open == '{') '}' else ')'
                Parser(consumeGroup(open, close)).parseNode()
            } else {
                parsePower()
            }
        }

        private fun parseScriptArgument(): Node {
            val token = peek()
            return when {
                token is Tok.Sym && token.ch == '{' -> Parser(consumeGroup('{', '}')).parseNode()
                token is Tok.Sym && (token.ch.isDigit() || token.ch.isLetter()) -> {
                    index++
                    Node(token.ch.toString(), PRECEDENCE_ATOM)
                }
                else -> parseUnary()
            }
        }

        private fun consumeScriptTokens(): List<Tok> {
            val token = peek() ?: return emptyList()
            return if (token is Tok.Sym && token.ch == '{') {
                consumeGroup('{', '}')
            } else {
                listOfNotNull(next())
            }
        }

        private fun consumeGroup(open: Char, close: Char): List<Tok> {
            if (!matchSym(open)) {
                fail(EngineStrings.t("Ожидалась '$open'", "Expected '$open'"))
                return emptyList()
            }
            return consumeGroupBody(open, close)
        }

        private fun consumeGroupBody(open: Char, close: Char): List<Tok> {
            val body = ArrayList<Tok>()
            var depth = 1
            while (index < tokens.size) {
                val token = tokens[index++]
                if (token is Tok.Sym) {
                    when (token.ch) {
                        open -> depth++
                        close -> {
                            depth--
                            if (depth == 0) return body
                        }
                    }
                }
                body += token
            }
            fail(EngineStrings.t("Не закрыта скобка '$open'", "Unclosed bracket '$open'"))
            return body
        }

        private fun consumeUntilSymbol(symbol: Char): List<Tok> {
            val body = ArrayList<Tok>()
            while (index < tokens.size) {
                val token = tokens[index++]
                if (token is Tok.Sym && token.ch == symbol) return body
                body += token
            }
            fail(EngineStrings.t("Не закрыт разделитель '$symbol'", "Unclosed delimiter '$symbol'"))
            return body
        }

        private fun multiply(left: Node, right: Node): Node {
            if (left.text.isBlank()) return right
            if (right.text.isBlank()) return left
            return Node(
                "${wrap(left, PRECEDENCE_MUL)}*${wrap(right, PRECEDENCE_MUL + 1)}",
                PRECEDENCE_MUL
            )
        }

        private fun divide(left: Node, right: Node): Node {
            if (left.text.isBlank()) return right
            if (right.text.isBlank()) return left
            return Node(
                "${wrap(left, PRECEDENCE_MUL)}/${wrap(right, PRECEDENCE_MUL + 1)}",
                PRECEDENCE_MUL
            )
        }

        private fun wrap(node: Node, minimumPrecedence: Int): String =
            if (node.text.isEmpty() || node.precedence >= minimumPrecedence) {
                node.text
            } else {
                "(${node.text})"
            }

        private fun startsValue(token: Tok?): Boolean = when (token) {
            null -> false
            is Tok.Sym -> token.ch.isLetterOrDigit() ||
                token.ch == '(' || token.ch == '[' || token.ch == '{' ||
                token.ch == '|' || token.ch == '.'
            is Tok.Cmd -> token.name !in NON_VALUE_COMMANDS
        }

        private fun splitOnArrow(tokens: List<Tok>): Pair<List<Tok>, List<Tok>>? {
            tokens.forEachIndexed { at, token ->
                if (token is Tok.Cmd && (token.name == "rightarrow" || token.name == "to")) {
                    return tokens.subList(0, at) to tokens.subList(at + 1, tokens.size)
                }
            }
            return null
        }

        private fun splitOnRelation(tokens: List<Tok>, symbol: Char): Pair<List<Tok>, List<Tok>>? {
            tokens.forEachIndexed { at, token ->
                if (token is Tok.Sym && token.ch == symbol) {
                    return tokens.subList(0, at) to tokens.subList(at + 1, tokens.size)
                }
            }
            return null
        }

        private fun splitTopLevel(tokens: List<Tok>, symbol: Char): List<List<Tok>> {
            val parts = ArrayList<List<Tok>>()
            var current = ArrayList<Tok>()
            var depth = 0
            for (token in tokens) {
                if (token is Tok.Sym) {
                    when (token.ch) {
                        '{', '(', '[' -> depth++
                        '}', ')', ']' -> depth--
                        symbol -> if (depth == 0) {
                            parts += current
                            current = ArrayList()
                            continue
                        }
                    }
                }
                current += token
            }
            parts += current
            return parts.filter { it.isNotEmpty() }
        }

        private fun findDifferential(tokens: List<Tok>): String? {
            if (tokens.size < 2) return null
            val variableToken = tokens.last()
            val dToken = tokens[tokens.size - 2]
            if (dToken is Tok.Sym && dToken.ch == 'd' && variableToken is Tok.Sym &&
                variableToken.ch.isLetter()
            ) {
                return variableToken.ch.toString()
            }
            return null
        }

        private companion object {
            const val PRECEDENCE_RELATION = 0
            const val PRECEDENCE_ADD = 10
            const val PRECEDENCE_MUL = 20
            const val PRECEDENCE_UNARY = 25
            const val PRECEDENCE_POWER = 30
            const val PRECEDENCE_ATOM = 100
        }
    }

    private val IGNORED_COMMANDS = setOf(
        "left", "right", "limits", "displaystyle", "textstyle", "scriptstyle",
        "quad", "qquad", "prime", "cdots", "ldots",
        ",", "!", ";", ":", " "
    )

    private val NON_VALUE_COMMANDS = setOf(
        "cdot", "times", "div", "pm", "mp", "leq", "le", "geq", "ge", "neq", "ne",
        "approx", "rightarrow", "to"
    )
}
