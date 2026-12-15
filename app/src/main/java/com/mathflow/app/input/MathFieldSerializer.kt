package com.mathflow.app.input

import com.mathflow.app.engine.BinaryExpression
import com.mathflow.app.engine.BinaryOperator
import com.mathflow.app.engine.Constant
import com.mathflow.app.engine.ExpressionNode
import com.mathflow.app.engine.ExpressionParser
import com.mathflow.app.engine.FunctionCall as ParsedFunctionCall
import com.mathflow.app.engine.FunctionRegistry
import com.mathflow.app.engine.GroupExpression
import com.mathflow.app.engine.LimitDirection
import com.mathflow.app.engine.NumberLiteral
import com.mathflow.app.engine.PostfixExpression
import com.mathflow.app.engine.PostfixOperator
import com.mathflow.app.engine.UnaryExpression
import com.mathflow.app.engine.UnaryOperator
object MathFieldSerializer {
    fun fromText(source: String): MathFieldDocument {
        val seq = convert(ExpressionParser(source).parse())
        return MathFieldDocument(seq, MathFieldCursor(offset = seq.children.size))
    }

    fun fromTextForDisplay(source: String): MathFieldDocument? = runCatching {
        val seq = convertForDisplay(ExpressionParser(source).parse())
        MathFieldDocument(seq, MathFieldCursor(offset = 0))
    }.getOrNull()

    fun fromMatrixRows(rows: List<List<String>>): MathFieldDocument? {
        if (rows.isEmpty() || rows.first().isEmpty()) return null
        val colCount = rows.first().size
        val cells = rows.flatMap { row ->
            row.map { cell ->
                fromTextForDisplay(cell)?.root ?: fromTextOrPlain(cell).root
            }
        }
        return MathFieldDocument(
            root = MathSequence(listOf(MathMatrix(rows.size, colCount, cells))),
            cursor = MathFieldCursor(offset = 0)
        )
    }

    fun fromTextOrPlain(source: String): MathFieldDocument {
        if (source.isBlank()) return MathFieldDocument()
        if ('\n' in source) {
            val rows = source.lines().map { it.trim() }.filter { it.isNotEmpty() }.map { line ->
                fromTextOrPlain(line).root.let { if (it.children.isEmpty()) MathSequence(listOf(MathPlaceholder())) else it }
            }
            if (rows.size >= 2) {
                return MathFieldDocument(
                    root = MathSequence(listOf(MathSystem(rows))),
                    cursor = MathFieldCursor(listOf(MathSlotRef(0, MathFieldSlot.ROW, rows.lastIndex)), 0)
                )
            }
        }
        return runCatching { fromText(source) }.getOrElse {
            var doc = MathFieldDocument()
            for (ch in source) {
                doc = when (ch) {
                    '(' -> doc.insertText("(")
                    else -> doc.insertText(ch.toString())
                }
            }
            doc
        }
    }

    fun serialize(document: MathFieldDocument, showPlaceholders: Boolean = false): String =
        render(document.root, showPlaceholders)

    /**
     * Maps every child node `(slotPath, nodeIndex)` in [document] to its exact character [SourceRange]
     * in [serialize], enabling precise error highlighting in [com.mathflow.app.ui.MathFieldView].
     */
    fun computeNodeRanges(document: MathFieldDocument): Map<Pair<List<MathSlotRef>, Int>, com.mathflow.app.engine.SourceRange> {
        val out = LinkedHashMap<Pair<List<MathSlotRef>, Int>, com.mathflow.app.engine.SourceRange>()
        val sb = StringBuilder()
        renderTrackedSequence(document.root, emptyList(), sb, out)
        return out
    }

    /**
     * Returns the set of leaf/minimal `(slotPath, nodeIndex)` keys whose serialized span overlaps [errorRange].
     */
    fun matchingErrorNodes(
        document: MathFieldDocument,
        errorRange: com.mathflow.app.engine.SourceRange?
    ): Set<Pair<List<MathSlotRef>, Int>> {
        if (errorRange == null) return emptySet()
        val ranges = computeNodeRanges(document)
        if (ranges.isEmpty()) return emptySet()
        val start = errorRange.start
        val end = errorRange.endExclusive
        val matching = LinkedHashSet<Pair<List<MathSlotRef>, Int>>()
        for ((key, span) in ranges) {
            val overlaps = if (start == end) {
                start in span.start..span.endExclusive && span.endExclusive > span.start
            } else {
                span.start < end && span.endExclusive > start
            }
            if (overlaps) matching += key
        }
        if (matching.isEmpty()) {
            // Fallback to the closest non-empty node near the error index (e.g. EOF)
            val fallback = ranges.entries
                .filter { it.value.endExclusive > it.value.start }
                .minByOrNull { (_, span) ->
                    minOf(kotlin.math.abs(span.start - start), kotlin.math.abs(span.endExclusive - start))
                }
            if (fallback != null) matching += fallback.key
        }
        // Prefer leaf nodes over ancestor containers when both match so underlines stay surgical
        val matchedPaths = matching.map { it.first }.toSet()
        val refined = matching.filterTo(LinkedHashSet()) { (path, idx) ->
            val hasMatchedChild = matchedPaths.any { childPath ->
                childPath.size > path.size &&
                    childPath.subList(0, path.size) == path &&
                    childPath[path.size].nodeIndex == idx
            }
            !hasMatchedChild
        }
        return refined.ifEmpty { matching }
    }

    private fun renderTrackedSequence(
        seq: MathSequence,
        path: List<MathSlotRef>,
        sb: StringBuilder,
        out: MutableMap<Pair<List<MathSlotRef>, Int>, com.mathflow.app.engine.SourceRange>
    ) {
        seq.children.forEachIndexed { idx, child ->
            val start = sb.length
            renderTrackedNode(child, path, idx, sb, out)
            val end = sb.length
            out[path to idx] = com.mathflow.app.engine.SourceRange(start, end)
        }
    }

    private fun renderTrackedNode(
        node: MathFieldNode,
        path: List<MathSlotRef>,
        nodeIndex: Int,
        sb: StringBuilder,
        out: MutableMap<Pair<List<MathSlotRef>, Int>, com.mathflow.app.engine.SourceRange>
    ) {
        when (node) {
            is MathSequence -> renderTrackedSequence(node, path, sb, out)
            is MathNumber -> sb.append(node.text)
            is MathVariable -> sb.append(node.name)
            is MathOperator -> sb.append(node.symbol)
            is MathPlaceholder -> Unit
            is MathGroup -> {
                sb.append('(')
                renderTrackedSequence(node.body, path + MathSlotRef(nodeIndex, MathFieldSlot.BODY), sb, out)
                sb.append(')')
            }
            is MathFraction -> {
                sb.append('(')
                renderTrackedSequence(node.numerator, path + MathSlotRef(nodeIndex, MathFieldSlot.NUMERATOR), sb, out)
                sb.append(")/(")
                renderTrackedSequence(node.denominator, path + MathSlotRef(nodeIndex, MathFieldSlot.DENOMINATOR), sb, out)
                sb.append(')')
            }
            is MathSuperscript -> {
                val needsBaseParens = node.base.children.count { it !is MathPlaceholder } > 1 &&
                    !node.base.children.all { it is MathNumber }
                if (needsBaseParens) sb.append('(')
                renderTrackedSequence(node.base, path + MathSlotRef(nodeIndex, MathFieldSlot.BASE), sb, out)
                if (needsBaseParens) sb.append(')')
                sb.append("^(")
                renderTrackedSequence(node.exponent, path + MathSlotRef(nodeIndex, MathFieldSlot.EXPONENT), sb, out)
                sb.append(')')
            }
            is MathRoot -> {
                if (node.index == null) {
                    sb.append("sqrt(")
                    renderTrackedSequence(node.radicand, path + MathSlotRef(nodeIndex, MathFieldSlot.RADICAND), sb, out)
                    sb.append(')')
                } else if (render(node.index, false) == "3") {
                    sb.append("cbrt(")
                    renderTrackedSequence(node.radicand, path + MathSlotRef(nodeIndex, MathFieldSlot.RADICAND), sb, out)
                    sb.append(')')
                } else {
                    sb.append("root(")
                    renderTrackedSequence(node.index, path + MathSlotRef(nodeIndex, MathFieldSlot.INDEX), sb, out)
                    sb.append(';')
                    renderTrackedSequence(node.radicand, path + MathSlotRef(nodeIndex, MathFieldSlot.RADICAND), sb, out)
                    sb.append(')')
                }
            }
            is MathFunctionCall -> {
                sb.append(node.name).append('(')
                node.arguments.forEachIndexed { argIdx, argSeq ->
                    if (argIdx > 0) sb.append(';')
                    renderTrackedSequence(argSeq, path + MathSlotRef(nodeIndex, MathFieldSlot.ARGUMENT, argIdx), sb, out)
                }
                sb.append(')')
            }
            is MathSystem -> {
                node.rows.forEachIndexed { rIdx, rowSeq ->
                    if (rIdx > 0) sb.append('\n')
                    renderTrackedSequence(rowSeq, path + MathSlotRef(nodeIndex, MathFieldSlot.ROW, rIdx), sb, out)
                }
            }
            else -> sb.append(render(node, false))
        }
    }

    private fun convert(node: ExpressionNode): MathSequence = when (node) {
        is NumberLiteral -> MathSequence(node.lexeme.map { MathNumber(it.toString()) })
        is Constant -> MathSequence(listOf(MathVariable(if (node.name == "ans") "Ans" else node.name)))
        is GroupExpression -> MathSequence(listOf(MathGroup(convert(node.expression))))
        is UnaryExpression -> MathSequence(
            listOf(
                MathOperator(
                    when (node.operator) {
                        UnaryOperator.PLUS -> "+"
                        UnaryOperator.MINUS -> "-"
                        UnaryOperator.SQUARE_ROOT -> "√"
                    }
                )
            ) + convert(node.operand).children
        )
        is BinaryExpression -> when {
            node.operator == BinaryOperator.DIVIDE && node.left is GroupExpression && node.right is GroupExpression ->
                MathSequence(listOf(MathFraction(convert(node.left.expression), convert(node.right.expression))))
            node.operator == BinaryOperator.POWER && node.right is GroupExpression -> {
                val baseSeq = if (node.left is GroupExpression) convert(node.left.expression) else convert(node.left)
                MathSequence(listOf(MathSuperscript(baseSeq, convert(node.right.expression))))
            }
            else -> MathSequence(
                convert(node.left).children + MathOperator(
                    when (node.operator) {
                        BinaryOperator.ADD -> "+"
                        BinaryOperator.SUBTRACT -> "-"
                        BinaryOperator.MULTIPLY -> "*"
                        BinaryOperator.DIVIDE -> "/"
                        BinaryOperator.POWER -> "^"
                    }
                ) + convert(node.right).children
            )
        }
        is ParsedFunctionCall -> when {
            node.name == "sqrt" && node.arguments.size == 1 ->
                MathSequence(listOf(MathRoot(convert(node.arguments.single()))))
            node.name == "cbrt" && node.arguments.size == 1 ->
                MathSequence(listOf(MathRoot(convert(node.arguments.single()), MathSequence(listOf(MathNumber("3"))))))
            node.name == "root" && node.arguments.size == 2 ->
                MathSequence(listOf(MathRoot(convert(node.arguments[1]), convert(node.arguments[0]))))
            node.name == "diff" && node.arguments.size == 2 ->
                MathSequence(listOf(MathDerivative(convert(node.arguments[0]), render(convert(node.arguments[1]), false).ifBlank { "x" })))
            node.name == "diffn" && node.arguments.size == 3 -> {
                val ord = render(convert(node.arguments[2]), false).toIntOrNull()?.coerceIn(1, 5) ?: 1
                MathSequence(listOf(MathDerivative(
                    body = convert(node.arguments[0]),
                    variable = render(convert(node.arguments[1]), false).ifBlank { "x" },
                    order = ord
                )))
            }
            node.name == "int" && node.arguments.size == 2 ->
                MathSequence(listOf(MathIntegral(convert(node.arguments[0]), variable = render(convert(node.arguments[1]), false).ifBlank { "x" })))
            node.name == "defint" && node.arguments.size == 4 ->
                MathSequence(listOf(MathIntegral(
                    body = convert(node.arguments[0]),
                    lower = convert(node.arguments[2]),
                    upper = convert(node.arguments[3]),
                    variable = render(convert(node.arguments[1]), false).ifBlank { "x" }
                )))
            node.name == "limit" && node.arguments.size in 3..4 -> {
                val dirText = node.arguments.getOrNull(3)?.let { render(convert(it), false).lowercase() }
                val dir = when (dirText) {
                    "left", "-1" -> LimitDirection.LEFT
                    "right", "1" -> LimitDirection.RIGHT
                    else -> LimitDirection.BOTH
                }
                MathSequence(listOf(MathLimit(
                    body = convert(node.arguments[0]),
                    target = convert(node.arguments[2]),
                    variable = render(convert(node.arguments[1]), false).ifBlank { "x" },
                    direction = dir
                )))
            }
            node.name == "sum" && node.arguments.size == 4 -> {
                val v = render(convert(node.arguments[1]), false).ifBlank { "k" }
                MathSequence(listOf(MathSum(
                    body = convert(node.arguments[0]),
                    lower = convert(node.arguments[2]),
                    upper = convert(node.arguments[3]),
                    variable = v,
                    variableSeq = convert(node.arguments[1])
                )))
            }
            node.name == "prod" && node.arguments.size == 4 -> {
                val v = render(convert(node.arguments[1]), false).ifBlank { "k" }
                MathSequence(listOf(MathProduct(
                    body = convert(node.arguments[0]),
                    lower = convert(node.arguments[2]),
                    upper = convert(node.arguments[3]),
                    variable = v,
                    variableSeq = convert(node.arguments[1])
                )))
            }
            node.name == "polar" && node.arguments.size == 2 ->
                MathSequence(convert(node.arguments[0]).children + MathOperator("∠") + convert(node.arguments[1]).children)
            node.name == "__list__" -> convertListNode(node, ::convert)
            else -> MathSequence(listOf(MathFunctionCall(node.name, node.arguments.map(::convert))))
        }
        is PostfixExpression -> MathSequence(
            convert(node.operand).children + MathOperator(
                when (node.operator) {
                    PostfixOperator.PERCENT -> "%"
                    PostfixOperator.FACTORIAL -> "!"
                    PostfixOperator.DEGREE -> "°"
                }
            )
        )
    }

    private fun convertForDisplay(node: ExpressionNode): MathSequence = when (node) {
        is NumberLiteral -> MathSequence(node.lexeme.replace('.', ',').map { MathNumber(it.toString()) })
        is Constant -> MathSequence(listOf(MathVariable(if (node.name == "pi") "π" else if (node.name == "ans") "Ans" else node.name)))
        is GroupExpression -> MathSequence(listOf(MathGroup(convertForDisplay(node.expression))))
        is UnaryExpression -> when (node.operator) {
            UnaryOperator.PLUS -> MathSequence(listOf(MathOperator("+")) + convertForDisplay(node.operand).children)
            UnaryOperator.MINUS -> MathSequence(listOf(MathOperator("−")) + convertForDisplay(node.operand).children)
            UnaryOperator.SQUARE_ROOT -> MathSequence(listOf(MathRoot(convertForDisplay(node.operand))))
        }
        is BinaryExpression -> when (node.operator) {
            BinaryOperator.DIVIDE -> {
                val left = unwrapGroup(node.left)
                val right = unwrapGroup(node.right)
                MathSequence(listOf(MathFraction(convertForDisplay(left), convertForDisplay(right))))
            }
            BinaryOperator.POWER -> {
                val baseSeq = convertForDisplay(unwrapGroup(node.left))
                val expSeq = convertForDisplay(unwrapGroup(node.right))
                MathSequence(listOf(MathSuperscript(baseSeq, expSeq)))
            }
            BinaryOperator.MULTIPLY -> {
                val rightBase = if (node.right is BinaryExpression && node.right.operator == BinaryOperator.POWER) node.right.left else node.right
                val omitStar = (node.left is NumberLiteral || node.left is GroupExpression) &&
                    (rightBase is Constant || rightBase is GroupExpression || rightBase is ParsedFunctionCall ||
                        (rightBase is UnaryExpression && rightBase.operator == UnaryOperator.SQUARE_ROOT))
                val middle = if (omitStar) emptyList() else listOf(MathOperator("×"))
                MathSequence(convertForDisplay(node.left).children + middle + convertForDisplay(node.right).children)
            }
            BinaryOperator.ADD -> MathSequence(convertForDisplay(node.left).children + MathOperator("+") + convertForDisplay(node.right).children)
            BinaryOperator.SUBTRACT -> MathSequence(convertForDisplay(node.left).children + MathOperator("−") + convertForDisplay(node.right).children)
        }
        is ParsedFunctionCall -> when {
            node.name == "sqrt" && node.arguments.size == 1 ->
                MathSequence(listOf(MathRoot(convertForDisplay(node.arguments.single()))))
            node.name == "cbrt" && node.arguments.size == 1 ->
                MathSequence(listOf(MathRoot(convertForDisplay(node.arguments.single()), MathSequence(listOf(MathNumber("3"))))))
            node.name == "root" && node.arguments.size == 2 ->
                MathSequence(listOf(MathRoot(convertForDisplay(node.arguments[1]), convertForDisplay(node.arguments[0]))))
            node.name == "polar" && node.arguments.size == 2 ->
                MathSequence(convertForDisplay(node.arguments[0]).children + MathOperator("∠") + convertForDisplay(node.arguments[1]).children)
            node.name == "__list__" -> convertListNode(node, ::convertForDisplay)
            else -> MathSequence(listOf(MathFunctionCall(node.name, node.arguments.map(::convertForDisplay))))
        }
        is PostfixExpression -> MathSequence(
            convertForDisplay(node.operand).children + MathOperator(
                when (node.operator) {
                    PostfixOperator.PERCENT -> "%"
                    PostfixOperator.FACTORIAL -> "!"
                    PostfixOperator.DEGREE -> "°"
                }
            )
        )
    }

    private fun convertListNode(node: ParsedFunctionCall, conv: (ExpressionNode) -> MathSequence): MathSequence {
        val args = node.arguments
        if (args.isNotEmpty() && args.all { it is ParsedFunctionCall && it.name == "__list__" }) {
            val rowArgs = args.map { (it as ParsedFunctionCall).arguments }
            val cols = rowArgs.first().size
            if (cols > 0 && rowArgs.all { it.size == cols }) {
                return MathSequence(listOf(MathMatrix(rowArgs.size, cols, rowArgs.flatten().map(conv))))
            }
        }
        return MathSequence(listOf(MathMatrix(1, args.size.coerceAtLeast(1), args.map(conv).ifEmpty { listOf(MathSequence(emptyList())) })))
    }

    private fun unwrapGroup(node: ExpressionNode): ExpressionNode =
        if (node is GroupExpression) node.expression else node

    private fun render(node: MathFieldNode, showPlaceholders: Boolean): String = when (node) {
        is MathSequence -> node.children.joinToString("") { render(it, showPlaceholders) }
        is MathNumber -> node.text
        is MathVariable -> node.name
        is MathOperator -> node.symbol
        is MathGroup -> "(${render(node.body, showPlaceholders)})"
        is MathFraction -> "(${render(node.numerator, showPlaceholders)})/(${render(node.denominator, showPlaceholders)})"
        is MathSuperscript -> {
            val baseText = render(node.base, showPlaceholders)
            val expText = render(node.exponent, showPlaceholders)
            val needsBaseParens = node.base.children.count { it !is MathPlaceholder } > 1 &&
                !node.base.children.all { it is MathNumber }
            val formattedBase = if (needsBaseParens) "($baseText)" else baseText
            "$formattedBase^($expText)"
        }
        is MathRoot -> if (node.index == null) {
            "sqrt(${render(node.radicand, showPlaceholders)})"
        } else if (render(node.index, showPlaceholders) == "3") {
            "cbrt(${render(node.radicand, showPlaceholders)})"
        } else {
            "root(${render(node.index, showPlaceholders)};${render(node.radicand, showPlaceholders)})"
        }
        is MathFunctionCall -> "${node.name}(${node.arguments.joinToString(";", transform = { render(it, showPlaceholders) })})"
        is MathSystem -> node.rows.joinToString("\n") { render(it, showPlaceholders) }
        is MathDerivative -> {
            val varName = (node.variableSeq?.let { render(it, showPlaceholders) } ?: node.variable)
            val ordStr = node.orderSeq?.let { render(it, showPlaceholders) }
            val ordInt = ordStr?.toIntOrNull()
            when {
                node.orderSeq != null -> {
                    val ordArg = ordStr?.ifEmpty { if (showPlaceholders) "□" else "" } ?: node.order.toString()
                    "diffn(${render(node.body, showPlaceholders)};$varName;$ordArg)"
                }
                node.order > 1 -> "diffn(${render(node.body, showPlaceholders)};$varName;${node.order})"
                else -> "diff(${render(node.body, showPlaceholders)};$varName)"
            }
        }
        is MathIntegral -> {
            val varName = node.variableSeq?.let { render(it, showPlaceholders) } ?: node.variable
            if (node.lower != null && node.upper != null) {
                "defint(${render(node.body, showPlaceholders)};$varName;${render(node.lower, showPlaceholders)};${render(node.upper, showPlaceholders)})"
            } else {
                "int(${render(node.body, showPlaceholders)};$varName)"
            }
        }
        is MathLimit -> {
            val varName = node.variableSeq?.let { render(it, showPlaceholders) } ?: node.variable
            val baseArgs = "${render(node.body, showPlaceholders)};$varName;${render(node.target, showPlaceholders)}"
            when (node.direction) {
                LimitDirection.BOTH -> "limit($baseArgs)"
                LimitDirection.LEFT -> "limit($baseArgs;left)"
                LimitDirection.RIGHT -> "limit($baseArgs;right)"
            }
        }
        is MathSum -> {
            val varName = node.variableSeq?.let { render(it, showPlaceholders) } ?: node.variable
            "sum(${render(node.body, showPlaceholders)};$varName;${render(node.lower, showPlaceholders)};${render(node.upper, showPlaceholders)})"
        }
        is MathProduct -> {
            val varName = node.variableSeq?.let { render(it, showPlaceholders) } ?: node.variable
            "prod(${render(node.body, showPlaceholders)};$varName;${render(node.lower, showPlaceholders)};${render(node.upper, showPlaceholders)})"
        }
        is MathMatrix -> buildString {
            append('[')
            for (r in 0 until node.rows) {
                if (r > 0) append(';')
                append('[')
                for (c in 0 until node.cols) {
                    if (c > 0) append(';')
                    append(render(node.cells[r * node.cols + c], showPlaceholders))
                }
                append(']')
            }
            append(']')
        }
        is MathPlaceholder -> if (showPlaceholders) "□" else ""
    }
}

/** Lossless compact codec for preserving nested math structures and cursor across state restoration. */
object MathFieldDocumentCodec {
    fun encode(doc: MathFieldDocument): String = buildString {
        append(doc.cursor.path.joinToString(",") { "${it.nodeIndex}:${it.slot.name}:${it.argumentIndex}" })
        append('@')
        append(doc.cursor.offset)
        append('#')
        encodeSeq(doc.root, this)
    }

    fun decode(encoded: String): MathFieldDocument? = runCatching {
        val at = encoded.indexOf('@')
        val hash = encoded.indexOf('#', at + 1)
        if (at < 0 || hash < 0) return null
        val pathPart = encoded.substring(0, at)
        val offset = encoded.substring(at + 1, hash).toInt()
        val path = if (pathPart.isEmpty()) emptyList() else pathPart.split(',').map { step ->
            val parts = step.split(':')
            MathSlotRef(parts[0].toInt(), MathFieldSlot.valueOf(parts[1]), parts[2].toInt())
        }
        val reader = Reader(encoded, hash + 1)
        val root = decodeSeq(reader)
        val doc = MathFieldDocument(root)
        val clamped = doc.moveTo(path, offset)
        clamped
    }.getOrNull()

    private fun encodeSeq(seq: MathSequence, out: StringBuilder) {
        out.append('[').append(seq.children.size).append(':')
        seq.children.forEach { node ->
            when (node) {
                is MathNumber -> encodeAtom('N', node.text, out)
                is MathVariable -> encodeAtom('V', node.name, out)
                is MathOperator -> encodeAtom('O', node.symbol, out)
                is MathPlaceholder -> encodeAtom('P', node.hint, out)
                is MathGroup -> { out.append('G'); encodeSeq(node.body, out) }
                is MathFraction -> { out.append('F'); encodeSeq(node.numerator, out); encodeSeq(node.denominator, out) }
                is MathSuperscript -> { out.append('S'); encodeSeq(node.base, out); encodeSeq(node.exponent, out) }
                is MathRoot -> {
                    out.append('R')
                    if (node.index != null) {
                        out.append('1')
                        encodeSeq(node.index, out)
                    } else {
                        out.append('0')
                    }
                    encodeSeq(node.radicand, out)
                }
                is MathFunctionCall -> {
                    out.append('C')
                    encodeString(node.name, out)
                    out.append(node.arguments.size).append(':')
                    node.arguments.forEach { encodeSeq(it, out) }
                }
                is MathSystem -> {
                    out.append('M')
                    out.append(node.rows.size).append(':')
                    node.rows.forEach { encodeSeq(it, out) }
                }
                is MathDerivative -> {
                    out.append('d')
                    encodeString(node.variable, out)
                    out.append(node.order).append(':')
                    if (node.variableSeq != null) {
                        out.append('1')
                        encodeSeq(node.variableSeq, out)
                    } else {
                        out.append('0')
                    }
                    if (node.orderSeq != null) {
                        out.append('1')
                        encodeSeq(node.orderSeq, out)
                    } else {
                        out.append('0')
                    }
                    encodeSeq(node.body, out)
                }
                is MathIntegral -> {
                    out.append('i')
                    encodeString(node.variable, out)
                    if (node.variableSeq != null) {
                        out.append('1')
                        encodeSeq(node.variableSeq, out)
                    } else {
                        out.append('0')
                    }
                    if (node.lower != null && node.upper != null) {
                        out.append('1')
                        encodeSeq(node.lower, out)
                        encodeSeq(node.upper, out)
                    } else {
                        out.append('0')
                    }
                    encodeSeq(node.body, out)
                }
                is MathLimit -> {
                    out.append('l')
                    encodeString(node.variable, out)
                    encodeString(node.direction.name, out)
                    if (node.variableSeq != null) {
                        out.append('1')
                        encodeSeq(node.variableSeq, out)
                    } else {
                        out.append('0')
                    }
                    encodeSeq(node.target, out)
                    encodeSeq(node.body, out)
                }
                is MathSum -> {
                    out.append('Y')
                    encodeString(node.variable, out)
                    if (node.variableSeq != null) {
                        out.append('1')
                        encodeSeq(node.variableSeq, out)
                    } else {
                        out.append('0')
                    }
                    encodeSeq(node.lower, out)
                    encodeSeq(node.upper, out)
                    encodeSeq(node.body, out)
                }
                is MathProduct -> {
                    out.append('Z')
                    encodeString(node.variable, out)
                    if (node.variableSeq != null) {
                        out.append('1')
                        encodeSeq(node.variableSeq, out)
                    } else {
                        out.append('0')
                    }
                    encodeSeq(node.lower, out)
                    encodeSeq(node.upper, out)
                    encodeSeq(node.body, out)
                }
                is MathMatrix -> {
                    out.append('X')
                    out.append(node.rows).append(':').append(node.cols).append(':')
                    node.cells.forEach { encodeSeq(it, out) }
                }
                is MathSequence -> { out.append('Q'); encodeSeq(node, out) }
            }
        }
    }

    private fun encodeAtom(tag: Char, text: String, out: StringBuilder) {
        out.append(tag)
        encodeString(text, out)
    }

    private fun encodeString(text: String, out: StringBuilder) {
        out.append(text.length).append(':').append(text)
    }

    private class Reader(val source: String, var pos: Int) {
        fun readChar(): Char = source[pos++]
        fun readIntUntil(delim: Char): Int {
            val idx = source.indexOf(delim, pos)
            val v = source.substring(pos, idx).toInt()
            pos = idx + 1
            return v
        }
        fun readString(): String {
            val len = readIntUntil(':')
            val s = source.substring(pos, pos + len)
            pos += len
            return s
        }
    }

    private fun decodeSeq(r: Reader): MathSequence {
        check(r.readChar() == '[')
        val count = r.readIntUntil(':')
        val children = ArrayList<MathFieldNode>(count)
        repeat(count) {
            children += when (r.readChar()) {
                'N' -> MathNumber(r.readString())
                'V' -> MathVariable(r.readString())
                'O' -> MathOperator(r.readString())
                'P' -> MathPlaceholder(r.readString())
                'G' -> MathGroup(decodeSeq(r))
                'F' -> MathFraction(decodeSeq(r), decodeSeq(r))
                'S' -> MathSuperscript(decodeSeq(r), decodeSeq(r))
                'R' -> {
                    val hasIndex = r.readChar() == '1'
                    val indexSeq = if (hasIndex) decodeSeq(r) else null
                    MathRoot(decodeSeq(r), indexSeq)
                }
                'C' -> {
                    val name = r.readString()
                    val argCount = r.readIntUntil(':')
                    MathFunctionCall(name, List(argCount) { decodeSeq(r) })
                }
                'M' -> {
                    val rowCount = r.readIntUntil(':')
                    MathSystem(List(rowCount) { decodeSeq(r) })
                }
                'D' -> {
                    val variable = r.readString()
                    MathDerivative(decodeSeq(r), variable)
                }
                'd' -> {
                    val variable = r.readString()
                    val order = r.readIntUntil(':')
                    val varSeq = if (r.readChar() == '1') decodeSeq(r) else null
                    val ordSeq = if (r.readChar() == '1') decodeSeq(r) else null
                    MathDerivative(decodeSeq(r), variable, order, varSeq, ordSeq)
                }
                'I' -> {
                    val variable = r.readString()
                    val hasBounds = r.readChar() == '1'
                    val low = if (hasBounds) decodeSeq(r) else null
                    val high = if (hasBounds) decodeSeq(r) else null
                    MathIntegral(decodeSeq(r), low, high, variable)
                }
                'i' -> {
                    val variable = r.readString()
                    val varSeq = if (r.readChar() == '1') decodeSeq(r) else null
                    val hasBounds = r.readChar() == '1'
                    val low = if (hasBounds) decodeSeq(r) else null
                    val high = if (hasBounds) decodeSeq(r) else null
                    MathIntegral(decodeSeq(r), low, high, variable, varSeq)
                }
                'L' -> {
                    val variable = r.readString()
                    val target = decodeSeq(r)
                    MathLimit(decodeSeq(r), target, variable)
                }
                'l' -> {
                    val variable = r.readString()
                    val dir = runCatching { LimitDirection.valueOf(r.readString()) }.getOrDefault(LimitDirection.BOTH)
                    val varSeq = if (r.readChar() == '1') decodeSeq(r) else null
                    val target = decodeSeq(r)
                    MathLimit(decodeSeq(r), target, variable, dir, varSeq)
                }
                'Y' -> {
                    val variable = r.readString()
                    val varSeq = if (r.readChar() == '1') decodeSeq(r) else null
                    val low = decodeSeq(r)
                    val high = decodeSeq(r)
                    MathSum(decodeSeq(r), low, high, variable, varSeq)
                }
                'Z' -> {
                    val variable = r.readString()
                    val varSeq = if (r.readChar() == '1') decodeSeq(r) else null
                    val low = decodeSeq(r)
                    val high = decodeSeq(r)
                    MathProduct(decodeSeq(r), low, high, variable, varSeq)
                }
                'X' -> {
                    val rows = r.readIntUntil(':')
                    val cols = r.readIntUntil(':')
                    MathMatrix(rows, cols, List(rows * cols) { decodeSeq(r) })
                }
                'Q' -> decodeSeq(r)
                else -> error("Unknown math node tag")
            }
        }
        return MathSequence(children)
    }
}
