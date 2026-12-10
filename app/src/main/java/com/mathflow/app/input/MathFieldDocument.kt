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
import java.math.BigDecimal
import java.math.RoundingMode

data class ScrubReplacementResult(
    val document: MathFieldDocument,
    val spanStart: Int,
    val spanEndExclusive: Int,
    val formattedToken: String
)

/**
 * Adjusts a numeric literal by [deltaSteps] * [multiplier], strictly preserving the original number
 * of decimal places fixed at scrub start (integers remain integers, e.g. 60 -> 61 -> 75).
 * Formats decimals using [decimalSeparator] when provided, or preserves the token's separator.
 */
fun scrubNumericToken(
    raw: String,
    deltaSteps: Int,
    multiplier: Int = 1,
    decimalSeparator: Char? = null
): String {
    val effectiveDelta = deltaSteps.toLong() * multiplier.coerceAtLeast(1).toLong()
    if (effectiveDelta == 0L) return formatScrubTokenSeparator(raw, decimalSeparator)
    val sep = decimalSeparator ?: if (',' in raw) ',' else '.'
    val usesUnicodeMinus = '−' in raw || '-' in raw
    val norm = raw.trim().replace(',', '.').replace('−', '-')
    val parsed = norm.toBigDecimalOrNull() ?: return raw
    val pointIdx = norm.indexOf('.')
    val origFracDigits = if (pointIdx >= 0) (norm.length - pointIdx - 1).coerceAtMost(8) else 0
    val unitStep = BigDecimal.ONE.movePointLeft(origFracDigits)
    val next = parsed.add(unitStep.multiply(BigDecimal.valueOf(effectiveDelta)))
    var out = next.setScale(origFracDigits, RoundingMode.HALF_UP).toPlainString()
    if (origFracDigits > 0 && sep == ',') {
        out = out.replace('.', ',')
    }
    if (out.startsWith("-") && (usesUnicodeMinus || '-' in raw || raw.trim().startsWith('−') || !raw.startsWith('-'))) {
        out = "−" + out.substring(1)
    }
    return out
}

fun formatScrubTokenSeparator(raw: String, decimalSeparator: Char?): String {
    val sep = decimalSeparator ?: return raw
    return if (sep == ',') raw.replace('.', ',') else raw.replace(',', '.')
}

/**
 * Computes natural acceleration multiplier (1, 2, 5, 10) from finger speed (dp/sec)
 * and cumulative horizontal displacement (dp) so slow adjustments step by x1 while
 * confident sweeps cover +100 smoothly without adding extra decimal places.
 */
fun computeScrubAcceleration(absVelocityDpPerSec: Float, absTotalDisplacementDp: Float): Int = when {
    absVelocityDpPerSec >= 900f || absTotalDisplacementDp >= 140f -> 10
    absVelocityDpPerSec >= 480f || absTotalDisplacementDp >= 85f -> 5
    absVelocityDpPerSec >= 220f || absTotalDisplacementDp >= 45f -> 2
    else -> 1
}

sealed interface MathFieldNode
data class MathSequence(val children: List<MathFieldNode>) : MathFieldNode
data class MathNumber(val text: String) : MathFieldNode
data class MathVariable(val name: String) : MathFieldNode
data class MathOperator(val symbol: String) : MathFieldNode
data class MathGroup(val body: MathSequence) : MathFieldNode
data class MathFraction(val numerator: MathSequence, val denominator: MathSequence) : MathFieldNode
data class MathSuperscript(val base: MathSequence, val exponent: MathSequence) : MathFieldNode
data class MathRoot(val radicand: MathSequence, val index: MathSequence? = null) : MathFieldNode
data class MathFunctionCall(val name: String, val arguments: List<MathSequence>) : MathFieldNode
data class MathSystem(val rows: List<MathSequence>) : MathFieldNode
data class MathDerivative(
    val body: MathSequence,
    val variable: String = "x",
    val order: Int = 1,
    val variableSeq: MathSequence? = null,
    val orderSeq: MathSequence? = null
) : MathFieldNode
data class MathIntegral(
    val body: MathSequence,
    val lower: MathSequence? = null,
    val upper: MathSequence? = null,
    val variable: String = "x",
    val variableSeq: MathSequence? = null
) : MathFieldNode
data class MathLimit(
    val body: MathSequence,
    val target: MathSequence,
    val variable: String = "x",
    val direction: LimitDirection = LimitDirection.BOTH,
    val variableSeq: MathSequence? = null
) : MathFieldNode
data class MathSum(
    val body: MathSequence,
    val lower: MathSequence,
    val upper: MathSequence,
    val variable: String = "k",
    val variableSeq: MathSequence? = MathSequence(listOf(MathVariable("k")))
) : MathFieldNode
data class MathProduct(
    val body: MathSequence,
    val lower: MathSequence,
    val upper: MathSequence,
    val variable: String = "k",
    val variableSeq: MathSequence? = MathSequence(listOf(MathVariable("k")))
) : MathFieldNode
data class MathMatrix(val rows: Int, val cols: Int, val cells: List<MathSequence>) : MathFieldNode
data class MathPlaceholder(val hint: String = "") : MathFieldNode

enum class MathFieldSlot {
    ROOT, NUMERATOR, DENOMINATOR, BASE, EXPONENT, RADICAND, INDEX, BODY, ARGUMENT, ROW, LOWER, UPPER, TARGET, CELL, VARIABLE, ORDER
}

data class MathSlotRef(
    val nodeIndex: Int,
    val slot: MathFieldSlot,
    val argumentIndex: Int = 0
)

data class MathFieldCursor(
    val path: List<MathSlotRef> = emptyList(),
    val offset: Int = 0
) {
    val slot: MathFieldSlot get() = path.lastOrNull()?.slot ?: MathFieldSlot.ROOT
    val ownerIndex: Int? get() = path.lastOrNull()?.nodeIndex
}

data class MathFieldDocument(
    val root: MathSequence = MathSequence(emptyList()),
    val cursor: MathFieldCursor = MathFieldCursor()
) {
    private fun canNestDeeper(): Boolean = cursor.path.size < MAX_NESTING_DEPTH

    fun currentSequence(): MathSequence = sequenceAt(cursor.path) ?: root

    fun hasPlaceholders(): Boolean = sequenceHasPlaceholders(root)

    fun containsFractionOrCalculus(): Boolean = sequenceContainsFractionOrCalculus(root)

    private fun sequenceContainsFractionOrCalculus(sequence: MathSequence): Boolean = sequence.children.any { node ->
        when (node) {
            is MathFraction, is MathIntegral, is MathDerivative, is MathLimit, is MathSum, is MathProduct, is MathMatrix -> true
            is MathGroup -> sequenceContainsFractionOrCalculus(node.body)
            is MathSuperscript -> sequenceContainsFractionOrCalculus(node.base) || sequenceContainsFractionOrCalculus(node.exponent)
            is MathRoot -> sequenceContainsFractionOrCalculus(node.radicand) || (node.index?.let(::sequenceContainsFractionOrCalculus) == true)
            is MathFunctionCall -> node.arguments.any(::sequenceContainsFractionOrCalculus)
            is MathSystem -> node.rows.any(::sequenceContainsFractionOrCalculus)
            else -> false
        }
    }

    private fun sequenceHasPlaceholders(sequence: MathSequence): Boolean = sequence.children.any { node ->
        when (node) {
            is MathPlaceholder -> true
            is MathFraction -> sequenceHasPlaceholders(node.numerator) || sequenceHasPlaceholders(node.denominator)
            is MathSuperscript -> sequenceHasPlaceholders(node.base) || sequenceHasPlaceholders(node.exponent)
            is MathRoot -> sequenceHasPlaceholders(node.radicand) || (node.index?.let(::sequenceHasPlaceholders) == true)
            is MathGroup -> sequenceHasPlaceholders(node.body)
            is MathFunctionCall -> node.arguments.any(::sequenceHasPlaceholders)
            is MathSystem -> node.rows.any(::sequenceHasPlaceholders)
            is MathDerivative -> sequenceHasPlaceholders(node.body) ||
                (node.variableSeq?.let(::sequenceHasPlaceholders) == true) ||
                (node.orderSeq?.let(::sequenceHasPlaceholders) == true)
            is MathIntegral -> sequenceHasPlaceholders(node.body) ||
                (node.lower?.let(::sequenceHasPlaceholders) == true) ||
                (node.upper?.let(::sequenceHasPlaceholders) == true) ||
                (node.variableSeq?.let(::sequenceHasPlaceholders) == true)
            is MathLimit -> sequenceHasPlaceholders(node.body) ||
                sequenceHasPlaceholders(node.target) ||
                (node.variableSeq?.let(::sequenceHasPlaceholders) == true)
            is MathSum -> sequenceHasPlaceholders(node.body) ||
                sequenceHasPlaceholders(node.lower) ||
                sequenceHasPlaceholders(node.upper) ||
                (node.variableSeq?.let(::sequenceHasPlaceholders) == true)
            is MathProduct -> sequenceHasPlaceholders(node.body) ||
                sequenceHasPlaceholders(node.lower) ||
                sequenceHasPlaceholders(node.upper) ||
                (node.variableSeq?.let(::sequenceHasPlaceholders) == true)
            is MathMatrix -> node.cells.any(::sequenceHasPlaceholders)
            else -> false
        }
    }

    fun insertText(text: String): MathFieldDocument {
        if (text.isEmpty()) return this
        if (text.equals("Ans", ignoreCase = true)) return insertAtom(MathVariable("Ans"))
        if (text == "(" || text == ")") {
            return if (text == "(") insertParenthesisPair() else moveRight()
        }
        if (text == "," || text == ".") {
            return insertDecimalSeparator(text)
        }
        var current = this
        for (ch in text) {
            current = current.insertChar(ch.toString())
        }
        return current
    }

    /** Closes any trailing unmatched raw `(` / `[` operators inside sequences without inventing new placeholders. */
    fun closeUnclosedParentheses(): MathFieldDocument {
        val balancedRoot = balanceSequenceParens(root)
        return if (balancedRoot == root) this
        else copy(root = balancedRoot, cursor = MathFieldCursor(offset = balancedRoot.children.size))
    }

    private fun balanceSequenceParens(seq: MathSequence): MathSequence {
        val openStack = ArrayDeque<String>()
        val updatedChildren = seq.children.map { child ->
            when (child) {
                is MathGroup -> child.copy(body = balanceSequenceParens(child.body))
                is MathFraction -> child.copy(
                    numerator = balanceSequenceParens(child.numerator),
                    denominator = balanceSequenceParens(child.denominator)
                )
                is MathSuperscript -> child.copy(
                    base = balanceSequenceParens(child.base),
                    exponent = balanceSequenceParens(child.exponent)
                )
                is MathRoot -> child.copy(
                    radicand = balanceSequenceParens(child.radicand),
                    index = child.index?.let(::balanceSequenceParens)
                )
                is MathFunctionCall -> child.copy(arguments = child.arguments.map(::balanceSequenceParens))
                is MathSystem -> child.copy(rows = child.rows.map(::balanceSequenceParens))
                is MathDerivative -> child.copy(body = balanceSequenceParens(child.body))
                is MathIntegral -> child.copy(
                    body = balanceSequenceParens(child.body),
                    lower = child.lower?.let(::balanceSequenceParens),
                    upper = child.upper?.let(::balanceSequenceParens)
                )
                is MathLimit -> child.copy(
                    body = balanceSequenceParens(child.body),
                    target = balanceSequenceParens(child.target)
                )
                is MathMatrix -> child.copy(cells = child.cells.map(::balanceSequenceParens))
                is MathSequence -> balanceSequenceParens(child)
                is MathOperator -> {
                    when (child.symbol) {
                        "(", "（" -> openStack.addLast(")")
                        "[" -> openStack.addLast("]")
                        ")", "）" -> if (openStack.lastOrNull() == ")") openStack.removeLast()
                        "]" -> if (openStack.lastOrNull() == "]") openStack.removeLast()
                    }
                    child
                }
                else -> child
            }
        }.toMutableList()
        while (openStack.isNotEmpty()) {
            updatedChildren.add(MathOperator(openStack.removeLast()))
        }
        return if (updatedChildren == seq.children) seq else MathSequence(updatedChildren)
    }

    private fun insertAtom(node: MathFieldNode): MathFieldDocument {
        val seq = currentSequence()
        val items = realChildren(seq)
        val pos = cursor.offset.coerceIn(0, items.size)
        val updated = items.toMutableList().apply { add(pos, node) }
        return replaceSequenceAt(cursor.path, updated, pos + 1)
    }

    private fun insertChar(symbol: String): MathFieldDocument {
        if (symbol == "^") return insertSuperscriptAtCursor(liftPrecedingTerm = true)
        if (symbol == "," || symbol == ".") return insertDecimalSeparator(symbol)
        val seq = currentSequence()
        val items = realChildren(seq)
        val pos = cursor.offset.coerceIn(0, items.size)

        if (symbol.length == 1 && symbol[0] in RELATIONAL_OPERATORS) {
            val inSystemRow = cursor.path.size == 1 &&
                realChildren(root).getOrNull(cursor.path[0].nodeIndex) is MathSystem &&
                cursor.path[0].slot == MathFieldSlot.ROW
            if (cursor.path.isNotEmpty() && !inSystemRow) {
                return this
            }
            val alreadyHasRelational = items.any {
                it is MathOperator && it.symbol.length == 1 && it.symbol[0] in RELATIONAL_OPERATORS
            }
            if (alreadyHasRelational) {
                return this
            }
        }

        if (symbol.length == 1 && symbol[0] in BINARY_OPERATORS && pos > 0) {
            val ch = symbol[0]
            val prev = items[pos - 1]
            if (prev is MathOperator && prev.symbol.length == 1 && prev.symbol[0] in BINARY_OPERATORS) {
                val prevCh = prev.symbol[0]
                if (!isMinusSign(ch)) {
                    val prevIsUnaryMinus = isMinusSign(prevCh) && isUnarySlotPosition(items, pos - 1)
                    if (prevIsUnaryMinus && pos >= 2) {
                        val beforePrev = items[pos - 2]
                        if (beforePrev is MathOperator && beforePrev.symbol.length == 1 && beforePrev.symbol[0] in BINARY_OPERATORS) {
                            val updated = items.toMutableList().apply { set(pos - 2, MathOperator(symbol)) }
                            return replaceSequenceAt(cursor.path, updated, pos)
                        }
                    }
                    if (prevIsUnaryMinus) return this
                    val updated = items.toMutableList().apply { set(pos - 1, MathOperator(symbol)) }
                    return replaceSequenceAt(cursor.path, updated, pos)
                } else {
                    if (isMinusSign(prevCh)) return this
                    if (prevCh == '+') {
                        val updated = items.toMutableList().apply { set(pos - 1, MathOperator(symbol)) }
                        return replaceSequenceAt(cursor.path, updated, pos)
                    }
                }
            }
        }

        val node: MathFieldNode = when {
            symbol.length == 1 && (symbol[0] in '0'..'9' || symbol[0] == ',' || symbol[0] == '.') -> MathNumber(symbol)
            symbol.length == 1 && (symbol[0].isLetter() || symbol[0] in setOf('π', 'ε', 'μ', '₀', '_')) -> MathVariable(symbol)
            else -> MathOperator(symbol)
        }
        val updated = items.toMutableList().apply { add(pos, node) }
        return replaceSequenceAt(cursor.path, updated, pos + 1)
    }

    fun insertFractionAtCursor(liftPrecedingTerm: Boolean = true): MathFieldDocument {
        if (!canNestDeeper()) return this
        val seq = currentSequence()
        val items = realChildren(seq)
        val pos = cursor.offset.coerceIn(0, items.size)
        val liftStart = if (liftPrecedingTerm) precedingTermStart(items, pos) else pos
        val lifted = if (liftStart < pos) items.subList(liftStart, pos).toList() else emptyList()
        val numerator = MathSequence(lifted.ifEmpty { listOf(MathPlaceholder("числитель")) })
        val denominator = MathSequence(listOf(MathPlaceholder("знаменатель")))
        val fraction = MathFraction(numerator, denominator)
        val updated = items.toMutableList().apply {
            if (liftStart < pos) subList(liftStart, pos).clear()
            add(liftStart, fraction)
        }
        val targetSlot = if (lifted.isEmpty()) MathFieldSlot.NUMERATOR else MathFieldSlot.DENOMINATOR
        val nextPath = cursor.path + MathSlotRef(liftStart, targetSlot)
        val nextDoc = replaceSequenceAt(cursor.path, updated, liftStart)
        return nextDoc.copy(cursor = MathFieldCursor(nextPath, 0))
    }

    fun insertFraction(index: Int, selection: IntRange? = null): MathFieldDocument {
        val items = realChildren(root)
        val selected = selection?.let { range -> items.subList(range.first, range.last + 1).toList() }.orEmpty()
        val start = selection?.first ?: index.coerceIn(0, items.size)
        val end = selection?.last?.plus(1) ?: start
        val numerator = MathSequence(selected.ifEmpty { listOf(MathPlaceholder("числитель")) })
        val fraction = MathFraction(numerator, MathSequence(listOf(MathPlaceholder("знаменатель"))))
        val updated = items.toMutableList().apply { subList(start, end).clear(); add(start, fraction) }
        val nextPath = listOf(MathSlotRef(start, MathFieldSlot.NUMERATOR))
        return copy(
            root = MathSequence(updated),
            cursor = MathFieldCursor(nextPath, if (selected.isEmpty()) 0 else selected.size)
        )
    }

    fun insertSuperscriptAtCursor(liftPrecedingTerm: Boolean = true): MathFieldDocument {
        if (!canNestDeeper()) return this
        val seq = currentSequence()
        val items = realChildren(seq)
        val lastRef = cursor.path.lastOrNull()
        if ((lastRef?.slot == MathFieldSlot.EXPONENT || lastRef?.slot == MathFieldSlot.BASE) && items.isEmpty()) {
            return this
        }
        val pos = cursor.offset.coerceIn(0, items.size)
        val liftStart = if (liftPrecedingTerm) precedingTermStart(items, pos) else pos
        val lifted = if (liftStart < pos) items.subList(liftStart, pos).toList() else emptyList()
        val base = MathSequence(lifted.ifEmpty { listOf(MathPlaceholder("основание")) })
        val exponent = MathSequence(listOf(MathPlaceholder("показатель")))
        val power = MathSuperscript(base, exponent)
        val updated = items.toMutableList().apply {
            if (liftStart < pos) subList(liftStart, pos).clear()
            add(liftStart, power)
        }
        val targetSlot = if (lifted.isEmpty()) MathFieldSlot.BASE else MathFieldSlot.EXPONENT
        val nextPath = cursor.path + MathSlotRef(liftStart, targetSlot)
        val nextDoc = replaceSequenceAt(cursor.path, updated, liftStart)
        return nextDoc.copy(cursor = MathFieldCursor(nextPath, 0))
    }

    fun insertSuperscript(index: Int, selection: IntRange? = null): MathFieldDocument {
        val items = realChildren(root)
        val selected = selection?.let { range -> items.subList(range.first, range.last + 1).toList() }.orEmpty()
        val start = selection?.first ?: index.coerceIn(0, items.size)
        val end = selection?.last?.plus(1) ?: start
        val power = MathSuperscript(
            MathSequence(selected.ifEmpty { listOf(MathPlaceholder("основание")) }),
            MathSequence(listOf(MathPlaceholder("показатель")))
        )
        val updated = items.toMutableList().apply { subList(start, end).clear(); add(start, power) }
        return copy(
            root = MathSequence(updated),
            cursor = MathFieldCursor(listOf(MathSlotRef(start, MathFieldSlot.EXPONENT)), 0)
        )
    }

    fun insertRootAtCursor(): MathFieldDocument {
        if (!canNestDeeper()) return this
        val seq = currentSequence()
        val items = realChildren(seq)
        val pos = cursor.offset.coerceIn(0, items.size)
        val rootNode = MathRoot(MathSequence(listOf(MathPlaceholder("подкоренное выражение"))))
        val updated = items.toMutableList().apply { add(pos, rootNode) }
        val nextPath = cursor.path + MathSlotRef(pos, MathFieldSlot.RADICAND)
        return replaceSequenceAt(cursor.path, updated, pos).copy(cursor = MathFieldCursor(nextPath, 0))
    }

    fun insertDerivativeAtCursor(
        order: Int = 1,
        editableVar: Boolean = false,
        editableOrder: Boolean = false
    ): MathFieldDocument {
        if (!canNestDeeper()) return this
        val seq = currentSequence()
        val items = realChildren(seq)
        val pos = cursor.offset.coerceIn(0, items.size)
        val varSeq = if (editableVar) MathSequence(listOf(MathPlaceholder("t"))) else null
        val ordSeq = if (editableOrder) MathSequence(listOf(MathPlaceholder("n"))) else null
        val deriv = MathDerivative(
            body = MathSequence(listOf(MathPlaceholder("выражение"))),
            order = order.coerceIn(1, 5),
            variableSeq = varSeq,
            orderSeq = ordSeq
        )
        val updated = items.toMutableList().apply { add(pos, deriv) }
        val startSlot = when {
            editableOrder -> MathFieldSlot.ORDER
            editableVar -> MathFieldSlot.VARIABLE
            else -> MathFieldSlot.BODY
        }
        val nextPath = cursor.path + MathSlotRef(pos, startSlot)
        return replaceSequenceAt(cursor.path, updated, pos).copy(cursor = MathFieldCursor(nextPath, 0))
    }

    fun insertIndefiniteIntegralAtCursor(editableVar: Boolean = false): MathFieldDocument {
        if (!canNestDeeper()) return this
        val seq = currentSequence()
        val items = realChildren(seq)
        val pos = cursor.offset.coerceIn(0, items.size)
        val varSeq = if (editableVar) MathSequence(listOf(MathPlaceholder("t"))) else null
        val integral = MathIntegral(
            body = MathSequence(listOf(MathPlaceholder("подынтегральное"))),
            variableSeq = varSeq
        )
        val updated = items.toMutableList().apply { add(pos, integral) }
        val nextPath = cursor.path + MathSlotRef(pos, MathFieldSlot.BODY)
        return replaceSequenceAt(cursor.path, updated, pos).copy(cursor = MathFieldCursor(nextPath, 0))
    }

    fun insertDefiniteIntegralAtCursor(editableVar: Boolean = false): MathFieldDocument {
        if (!canNestDeeper()) return this
        val seq = currentSequence()
        val items = realChildren(seq)
        val pos = cursor.offset.coerceIn(0, items.size)
        val varSeq = if (editableVar) MathSequence(listOf(MathPlaceholder("t"))) else null
        val integral = MathIntegral(
            body = MathSequence(listOf(MathPlaceholder("выражение"))),
            lower = MathSequence(listOf(MathPlaceholder("a"))),
            upper = MathSequence(listOf(MathPlaceholder("b"))),
            variableSeq = varSeq
        )
        val updated = items.toMutableList().apply { add(pos, integral) }
        val nextPath = cursor.path + MathSlotRef(pos, MathFieldSlot.LOWER)
        return replaceSequenceAt(cursor.path, updated, pos).copy(cursor = MathFieldCursor(nextPath, 0))
    }

    fun insertLimitAtCursor(
        direction: LimitDirection = LimitDirection.BOTH,
        editableVar: Boolean = false
    ): MathFieldDocument {
        if (!canNestDeeper()) return this
        val seq = currentSequence()
        val items = realChildren(seq)
        val pos = cursor.offset.coerceIn(0, items.size)
        val varSeq = if (editableVar) MathSequence(listOf(MathVariable("x"))) else null
        val lim = MathLimit(
            body = MathSequence(listOf(MathPlaceholder("выражение"))),
            target = MathSequence(listOf(MathPlaceholder("a"))),
            direction = direction,
            variableSeq = varSeq
        )
        val updated = items.toMutableList().apply { add(pos, lim) }
        val nextPath = cursor.path + MathSlotRef(pos, MathFieldSlot.TARGET)
        return replaceSequenceAt(cursor.path, updated, pos).copy(cursor = MathFieldCursor(nextPath, 0))
    }

    fun insertSumAtCursor(): MathFieldDocument {
        if (!canNestDeeper()) return this
        val seq = currentSequence()
        val items = realChildren(seq)
        val pos = cursor.offset.coerceIn(0, items.size)
        val sumNode = MathSum(
            body = MathSequence(listOf(MathPlaceholder("выражение"))),
            lower = MathSequence(listOf(MathPlaceholder("a"))),
            upper = MathSequence(listOf(MathPlaceholder("b")))
        )
        val updated = items.toMutableList().apply { add(pos, sumNode) }
        val nextPath = cursor.path + MathSlotRef(pos, MathFieldSlot.LOWER)
        return replaceSequenceAt(cursor.path, updated, pos).copy(cursor = MathFieldCursor(nextPath, 0))
    }

    fun insertProductAtCursor(): MathFieldDocument {
        if (!canNestDeeper()) return this
        val seq = currentSequence()
        val items = realChildren(seq)
        val pos = cursor.offset.coerceIn(0, items.size)
        val prodNode = MathProduct(
            body = MathSequence(listOf(MathPlaceholder("выражение"))),
            lower = MathSequence(listOf(MathPlaceholder("a"))),
            upper = MathSequence(listOf(MathPlaceholder("b")))
        )
        val updated = items.toMutableList().apply { add(pos, prodNode) }
        val nextPath = cursor.path + MathSlotRef(pos, MathFieldSlot.LOWER)
        return replaceSequenceAt(cursor.path, updated, pos).copy(cursor = MathFieldCursor(nextPath, 0))
    }

    fun insertSystemAtCursor(): MathFieldDocument {
        // If root already contains an equation and no system exists, wrap it as row 0
        val rootItems = realChildren(root)
        if (rootItems.isNotEmpty() && rootItems.none { it is MathSystem }) {
            val sys = MathSystem(
                listOf(
                    MathSequence(rootItems),
                    MathSequence(listOf(MathPlaceholder("уравнение 2")))
                )
            )
            return copy(
                root = MathSequence(listOf(sys)),
                cursor = MathFieldCursor(listOf(MathSlotRef(0, MathFieldSlot.ROW, 1)), 0)
            )
        }
        // If already inside a MathSystem, append a row up to 3 rows
        val sysStepIdx = cursor.path.indexOfLast { it.slot == MathFieldSlot.ROW }
        if (sysStepIdx >= 0) {
            return addSystemRow(sysStepIdx)
        }
        val seq = currentSequence()
        val items = realChildren(seq)
        val pos = cursor.offset.coerceIn(0, items.size)
        val sys = MathSystem(
            listOf(
                MathSequence(listOf(MathPlaceholder("уравнение 1"))),
                MathSequence(listOf(MathPlaceholder("уравнение 2")))
            )
        )
        val updated = items.toMutableList().apply { add(pos, sys) }
        val nextPath = cursor.path + MathSlotRef(pos, MathFieldSlot.ROW, 0)
        return replaceSequenceAt(cursor.path, updated, pos).copy(cursor = MathFieldCursor(nextPath, 0))
    }

    fun addSystemRowAt(parentPath: List<MathSlotRef>, nodeIndex: Int): MathFieldDocument {
        val parentSeq = sequenceAt(parentPath) ?: return this
        val items = realChildren(parentSeq)
        val sys = items.getOrNull(nodeIndex) as? MathSystem ?: return this
        if (sys.rows.size >= 6) return this
        val newIndex = sys.rows.size
        val updatedRows = sys.rows + MathSequence(listOf(MathPlaceholder("уравнение ${newIndex + 1}")))
        val updatedItems = items.toMutableList().apply { set(nodeIndex, sys.copy(rows = updatedRows)) }
        val updatedRoot = updateSequence(root, parentPath, 0, MathSequence(updatedItems))
        return copy(
            root = updatedRoot,
            cursor = MathFieldCursor(parentPath + MathSlotRef(nodeIndex, MathFieldSlot.ROW, newIndex), 0)
        )
    }

    fun addSystemRow(sysStepIndex: Int = cursor.path.indexOfLast { it.slot == MathFieldSlot.ROW }): MathFieldDocument {
        if (sysStepIndex < 0) return insertSystemAtCursor()
        val parentPath = cursor.path.take(sysStepIndex)
        val sysRef = cursor.path[sysStepIndex]
        val parentSeq = sequenceAt(parentPath) ?: return this
        val items = realChildren(parentSeq)
        val sys = items.getOrNull(sysRef.nodeIndex) as? MathSystem ?: return this
        if (sys.rows.size >= 6) return this
        val newIndex = (sysRef.argumentIndex + 1).coerceIn(0, sys.rows.size)
        val updatedRows = sys.rows.toMutableList().apply {
            add(newIndex, MathSequence(listOf(MathPlaceholder("уравнение ${sys.rows.size + 1}"))))
        }
        val updatedItems = items.toMutableList().apply { set(sysRef.nodeIndex, sys.copy(rows = updatedRows)) }
        val updatedRoot = updateSequence(root, parentPath, 0, MathSequence(updatedItems))
        return copy(
            root = updatedRoot,
            cursor = MathFieldCursor(parentPath + MathSlotRef(sysRef.nodeIndex, MathFieldSlot.ROW, newIndex), 0)
        )
    }

    fun removeSystemRow(sysPath: List<MathSlotRef>, nodeIndex: Int, rowIndex: Int): MathFieldDocument {
        val parentSeq = sequenceAt(sysPath) ?: return this
        val items = realChildren(parentSeq)
        val sys = items.getOrNull(nodeIndex) as? MathSystem ?: return this
        if (rowIndex !in sys.rows.indices) return this
        if (sys.rows.size <= 2) {
            val remainingIdx = if (rowIndex == 0) 1 else 0
            val kept = realChildren(sys.rows[remainingIdx])
            val updated = items.toMutableList().apply {
                removeAt(nodeIndex)
                addAll(nodeIndex, kept)
            }
            return replaceSequenceAt(sysPath, updated, nodeIndex + kept.size)
        }
        val updatedRows = sys.rows.toMutableList().apply { removeAt(rowIndex) }
        val updatedItems = items.toMutableList().apply { set(nodeIndex, sys.copy(rows = updatedRows)) }
        val updatedRoot = updateSequence(root, sysPath, 0, MathSequence(updatedItems))
        val targetRow = (rowIndex - 1).coerceAtLeast(0)
        val targetLen = realChildren(updatedRows[targetRow]).size
        return copy(
            root = updatedRoot,
            cursor = MathFieldCursor(sysPath + MathSlotRef(nodeIndex, MathFieldSlot.ROW, targetRow), targetLen)
        )
    }

    fun insertVectorAtCursor(dimensions: Int = 2): MathFieldDocument {
        if (!canNestDeeper()) return this
        val dim = dimensions.coerceIn(2, 3)
        val seq = currentSequence()
        val items = realChildren(seq)
        val pos = cursor.offset.coerceIn(0, items.size)
        val call = MathFunctionCall("vec", List(dim) { MathSequence(listOf(MathPlaceholder())) })
        val updated = items.toMutableList().apply { add(pos, call) }
        val nextPath = cursor.path + MathSlotRef(pos, MathFieldSlot.ARGUMENT, 0)
        return replaceSequenceAt(cursor.path, updated, pos).copy(cursor = MathFieldCursor(nextPath, 0))
    }

    fun insertMatrixAtCursor(rows: Int = 2, cols: Int = 2): MathFieldDocument {
        if (!canNestDeeper()) return this
        val r = rows.coerceIn(1, 4)
        val c = cols.coerceIn(1, 4)
        val seq = currentSequence()
        val items = realChildren(seq)
        val pos = cursor.offset.coerceIn(0, items.size)
        val matrix = MathMatrix(r, c, List(r * c) { MathSequence(listOf(MathPlaceholder())) })
        val updated = items.toMutableList().apply { add(pos, matrix) }
        val nextPath = cursor.path + MathSlotRef(pos, MathFieldSlot.CELL, 0)
        return replaceSequenceAt(cursor.path, updated, pos).copy(cursor = MathFieldCursor(nextPath, 0))
    }

    fun addMatrixRowAt(parentPath: List<MathSlotRef>, nodeIndex: Int): MathFieldDocument {
        val parentSeq = sequenceAt(parentPath) ?: return this
        val items = realChildren(parentSeq)
        val mat = items.getOrNull(nodeIndex) as? MathMatrix ?: return this
        if (mat.rows >= 6) return this
        val newCells = mat.cells + List(mat.cols) { MathSequence(listOf(MathPlaceholder())) }
        val updatedItems = items.toMutableList().apply { set(nodeIndex, mat.copy(rows = mat.rows + 1, cells = newCells)) }
        val updatedRoot = updateSequence(root, parentPath, 0, MathSequence(updatedItems))
        val targetIdx = mat.rows * mat.cols
        return copy(root = updatedRoot, cursor = MathFieldCursor(parentPath + MathSlotRef(nodeIndex, MathFieldSlot.CELL, targetIdx), 0))
    }

    fun removeMatrixRowAt(parentPath: List<MathSlotRef>, nodeIndex: Int): MathFieldDocument {
        val parentSeq = sequenceAt(parentPath) ?: return this
        val items = realChildren(parentSeq)
        val mat = items.getOrNull(nodeIndex) as? MathMatrix ?: return this
        if (mat.rows <= 1) return this
        val curCell = cursor.path.getOrNull(parentPath.size)?.takeIf { it.nodeIndex == nodeIndex && it.slot == MathFieldSlot.CELL }?.argumentIndex ?: (mat.cells.lastIndex)
        val dropRow = (curCell / mat.cols).coerceIn(0, mat.rows - 1)
        val curCol = curCell % mat.cols
        val newCells = buildList {
            for (r in 0 until mat.rows) if (r != dropRow) {
                for (c in 0 until mat.cols) add(mat.cells[r * mat.cols + c])
            }
        }
        val updatedMat = mat.copy(rows = mat.rows - 1, cells = newCells)
        val updatedItems = items.toMutableList().apply { set(nodeIndex, updatedMat) }
        val updatedRoot = updateSequence(root, parentPath, 0, MathSequence(updatedItems))
        val nextRow = dropRow.coerceAtMost(updatedMat.rows - 1)
        val nextCell = nextRow * updatedMat.cols + curCol.coerceAtMost(updatedMat.cols - 1)
        val nextLen = realChildren(newCells[nextCell]).size
        return copy(root = updatedRoot, cursor = MathFieldCursor(parentPath + MathSlotRef(nodeIndex, MathFieldSlot.CELL, nextCell), nextLen))
    }

    fun addMatrixColAt(parentPath: List<MathSlotRef>, nodeIndex: Int): MathFieldDocument {
        val parentSeq = sequenceAt(parentPath) ?: return this
        val items = realChildren(parentSeq)
        val mat = items.getOrNull(nodeIndex) as? MathMatrix ?: return this
        if (mat.cols >= 6) return this
        val curCell = cursor.path.getOrNull(parentPath.size)?.takeIf { it.nodeIndex == nodeIndex && it.slot == MathFieldSlot.CELL }?.argumentIndex ?: 0
        val curRow = (curCell / mat.cols).coerceIn(0, mat.rows - 1)
        val newCols = mat.cols + 1
        val newCells = buildList {
            for (r in 0 until mat.rows) {
                for (c in 0 until mat.cols) add(mat.cells[r * mat.cols + c])
                add(MathSequence(listOf(MathPlaceholder())))
            }
        }
        val updatedItems = items.toMutableList().apply { set(nodeIndex, mat.copy(cols = newCols, cells = newCells)) }
        val updatedRoot = updateSequence(root, parentPath, 0, MathSequence(updatedItems))
        val targetCell = curRow * newCols + (newCols - 1)
        return copy(root = updatedRoot, cursor = MathFieldCursor(parentPath + MathSlotRef(nodeIndex, MathFieldSlot.CELL, targetCell), 0))
    }

    fun removeMatrixColAt(parentPath: List<MathSlotRef>, nodeIndex: Int): MathFieldDocument {
        val parentSeq = sequenceAt(parentPath) ?: return this
        val items = realChildren(parentSeq)
        val mat = items.getOrNull(nodeIndex) as? MathMatrix ?: return this
        if (mat.cols <= 1) return this
        val curCell = cursor.path.getOrNull(parentPath.size)?.takeIf { it.nodeIndex == nodeIndex && it.slot == MathFieldSlot.CELL }?.argumentIndex ?: (mat.cells.lastIndex)
        val curRow = (curCell / mat.cols).coerceIn(0, mat.rows - 1)
        val dropCol = (curCell % mat.cols).coerceIn(0, mat.cols - 1)
        val newCols = mat.cols - 1
        val newCells = buildList {
            for (r in 0 until mat.rows) {
                for (c in 0 until mat.cols) if (c != dropCol) add(mat.cells[r * mat.cols + c])
            }
        }
        val updatedMat = mat.copy(cols = newCols, cells = newCells)
        val updatedItems = items.toMutableList().apply { set(nodeIndex, updatedMat) }
        val updatedRoot = updateSequence(root, parentPath, 0, MathSequence(updatedItems))
        val nextCol = dropCol.coerceAtMost(newCols - 1)
        val nextCell = curRow * newCols + nextCol
        val nextLen = realChildren(newCells[nextCell]).size
        return copy(root = updatedRoot, cursor = MathFieldCursor(parentPath + MathSlotRef(nodeIndex, MathFieldSlot.CELL, nextCell), nextLen))
    }

    fun insertNthRootAtCursor(): MathFieldDocument {
        if (!canNestDeeper()) return this
        val seq = currentSequence()
        val items = realChildren(seq)
        val pos = cursor.offset.coerceIn(0, items.size)
        val rootNode = MathRoot(
            radicand = MathSequence(listOf(MathPlaceholder("подкоренное выражение"))),
            index = MathSequence(listOf(MathPlaceholder("степень")))
        )
        val updated = items.toMutableList().apply { add(pos, rootNode) }
        val nextPath = cursor.path + MathSlotRef(pos, MathFieldSlot.INDEX)
        return replaceSequenceAt(cursor.path, updated, pos).copy(cursor = MathFieldCursor(nextPath, 0))
    }

    fun insertLogBaseAtCursor(): MathFieldDocument {
        if (!canNestDeeper()) return this
        val seq = currentSequence()
        val items = realChildren(seq)
        val pos = cursor.offset.coerceIn(0, items.size)
        val call = MathFunctionCall(
            name = "log",
            arguments = listOf(
                MathSequence(listOf(MathPlaceholder("основание"))),
                MathSequence(listOf(MathPlaceholder("аргумент")))
            )
        )
        val updated = items.toMutableList().apply { add(pos, call) }
        val nextPath = cursor.path + MathSlotRef(pos, MathFieldSlot.ARGUMENT, 0)
        return replaceSequenceAt(cursor.path, updated, pos).copy(cursor = MathFieldCursor(nextPath, 0))
    }

    fun insertCubeRootAtCursor(): MathFieldDocument {
        if (!canNestDeeper()) return this
        val seq = currentSequence()
        val items = realChildren(seq)
        val pos = cursor.offset.coerceIn(0, items.size)
        val rootNode = MathRoot(
            radicand = MathSequence(listOf(MathPlaceholder("подкоренное выражение"))),
            index = MathSequence(listOf(MathNumber("3")))
        )
        val updated = items.toMutableList().apply { add(pos, rootNode) }
        val nextPath = cursor.path + MathSlotRef(pos, MathFieldSlot.RADICAND)
        return replaceSequenceAt(cursor.path, updated, pos).copy(cursor = MathFieldCursor(nextPath, 0))
    }

    fun insertSquareAtCursor(): MathFieldDocument {
        if (!canNestDeeper()) return this
        val seq = currentSequence()
        val items = realChildren(seq)
        val lastRef = cursor.path.lastOrNull()
        if ((lastRef?.slot == MathFieldSlot.EXPONENT || lastRef?.slot == MathFieldSlot.BASE) && items.isEmpty()) {
            return this
        }
        val pos = cursor.offset.coerceIn(0, items.size)
        val liftStart = precedingTermStart(items, pos)
        val lifted = if (liftStart < pos) items.subList(liftStart, pos).toList() else emptyList()
        val base = MathSequence(lifted.ifEmpty { listOf(MathPlaceholder("основание")) })
        val exponent = MathSequence(listOf(MathNumber("2")))
        val power = MathSuperscript(base, exponent)
        val updated = items.toMutableList().apply {
            if (liftStart < pos) subList(liftStart, pos).clear()
            add(liftStart, power)
        }
        if (lifted.isEmpty()) {
            val nextPath = cursor.path + MathSlotRef(liftStart, MathFieldSlot.BASE)
            return replaceSequenceAt(cursor.path, updated, liftStart).copy(cursor = MathFieldCursor(nextPath, 0))
        }
        return replaceSequenceAt(cursor.path, updated, liftStart + 1)
    }

    fun insertRoot(index: Int): MathFieldDocument {
        val items = realChildren(root)
        val pos = index.coerceIn(0, items.size)
        val updated = items.toMutableList().apply {
            add(pos, MathRoot(MathSequence(listOf(MathPlaceholder("подкоренное выражение")))))
        }
        return copy(
            root = MathSequence(updated),
            cursor = MathFieldCursor(listOf(MathSlotRef(pos, MathFieldSlot.RADICAND)), 0)
        )
    }

    fun insertDecimalSeparator(separator: String = ","): MathFieldDocument {
        val seq = currentSequence()
        val items = realChildren(seq)
        val pos = cursor.offset.coerceIn(0, items.size)
        var left = pos
        while (left > 0 && items[left - 1] is MathNumber) left--
        var right = pos
        while (right < items.size && items[right] is MathNumber) right++
        val hasDecimalAlready = (left until right).any { idx ->
            val t = (items[idx] as MathNumber).text
            t == "," || t == "."
        }
        if (hasDecimalAlready) return this
        val hasLeadingDigit = pos > 0 && (items[pos - 1] as? MathNumber)?.text?.firstOrNull()?.isDigit() == true
        val updated = items.toMutableList()
        return if (hasLeadingDigit) {
            updated.add(pos, MathNumber(separator))
            replaceSequenceAt(cursor.path, updated, pos + 1)
        } else {
            updated.add(pos, MathNumber("0"))
            updated.add(pos + 1, MathNumber(separator))
            replaceSequenceAt(cursor.path, updated, pos + 2)
        }
    }

    fun insertSmartParenthesis(): MathFieldDocument {
        if (cursor.path.isNotEmpty()) {
            val ref = cursor.path.last()
            val parentPath = cursor.path.dropLast(1)
            val owner = sequenceAt(parentPath)?.let { realChildren(it).getOrNull(ref.nodeIndex) }
            if (owner is MathGroup && ref.slot == MathFieldSlot.BODY) {
                val items = realChildren(currentSequence())
                val pos = cursor.offset.coerceIn(0, items.size)
                val endsWithOperator = pos == 0 || items[pos - 1].let {
                    it is MathOperator && it.symbol.length == 1 && it.symbol[0] in BINARY_OPERATORS
                }
                if (!endsWithOperator) {
                    return copy(cursor = MathFieldCursor(parentPath, ref.nodeIndex + 1))
                }
            }
        }
        return insertParenthesisPair()
    }

    /** Вставляет одиночную скобку «(» или «)» без автопарной группы — для расширенной панели редактирования. */
    fun insertParenthesisSymbol(symbol: String): MathFieldDocument {
        if (symbol != "(" && symbol != ")") return this
        return insertChar(symbol)
    }

    fun insertParenthesisPair(): MathFieldDocument {
        val seq = currentSequence()
        val items = realChildren(seq)
        val pos = cursor.offset.coerceIn(0, items.size)
        val group = MathGroup(MathSequence(listOf(MathPlaceholder("выражение"))))
        val updated = items.toMutableList().apply { add(pos, group) }
        val nextPath = cursor.path + MathSlotRef(pos, MathFieldSlot.BODY)
        return replaceSequenceAt(cursor.path, updated, pos).copy(cursor = MathFieldCursor(nextPath, 0))
    }

    fun insertFunctionAtCursor(name: String): MathFieldDocument {
        if (!canNestDeeper()) return this
        val spec = FunctionRegistry.function(name) ?: return this
        if (spec.name == "sqrt") return insertRootAtCursor()
        val arity = spec.arities.minOrNull() ?: return this
        val seq = currentSequence()
        val items = realChildren(seq)
        val pos = cursor.offset.coerceIn(0, items.size)
        val call = MathFunctionCall(spec.name, List(arity) { MathSequence(listOf(MathPlaceholder("аргумент"))) })
        val updated = items.toMutableList().apply { add(pos, call) }
        val nextPath = cursor.path + MathSlotRef(pos, MathFieldSlot.ARGUMENT, 0)
        return replaceSequenceAt(cursor.path, updated, pos).copy(cursor = MathFieldCursor(nextPath, 0))
    }

    fun insertFunction(name: String, index: Int): MathFieldDocument {
        val spec = FunctionRegistry.function(name) ?: return this
        val arity = spec.arities.minOrNull() ?: return this
        val items = realChildren(root)
        val pos = index.coerceIn(0, items.size)
        val call = MathFunctionCall(spec.name, List(arity) { MathSequence(listOf(MathPlaceholder("аргумент"))) })
        val updated = items.toMutableList().apply { add(pos, call) }
        return copy(
            root = MathSequence(updated),
            cursor = MathFieldCursor(listOf(MathSlotRef(pos, MathFieldSlot.ARGUMENT, 0)), 0)
        )
    }

    fun backspace(): MathFieldDocument {
        val seq = currentSequence()
        val items = realChildren(seq)
        val pos = cursor.offset.coerceIn(0, items.size)
        if (pos > 0) {
            val target = items[pos - 1]
            if (hasChildSlots(target) && !allSlotsEmpty(target)) {
                val lastRef = lastSlotRef(pos - 1, target)
                if (lastRef != null) {
                    val slotSeq = slotSequence(target, lastRef)
                    val endOffset = realChildren(slotSeq).size
                    return copy(cursor = MathFieldCursor(cursor.path + lastRef, endOffset))
                }
            }
            val updated = items.toMutableList().apply { removeAt(pos - 1) }
            return replaceSequenceAt(cursor.path, updated, pos - 1)
        }
        if (cursor.path.isEmpty()) return this
        val parentPath = cursor.path.dropLast(1)
        val ref = cursor.path.last()
        val parentSeq = sequenceAt(parentPath) ?: return this
        val parentItems = realChildren(parentSeq)
        val owner = parentItems.getOrNull(ref.nodeIndex) ?: return this
        if (allSlotsEmpty(owner)) {
            val updated = parentItems.toMutableList().apply { removeAt(ref.nodeIndex) }
            return replaceSequenceAt(parentPath, updated, ref.nodeIndex)
        }
        if (owner is MathFraction && ref.slot == MathFieldSlot.DENOMINATOR) {
            val numeratorItems = realChildren(owner.numerator)
            val denominatorItems = items
            val updated = parentItems.toMutableList().apply {
                removeAt(ref.nodeIndex)
                addAll(ref.nodeIndex, numeratorItems + denominatorItems)
            }
            return replaceSequenceAt(parentPath, updated, ref.nodeIndex + numeratorItems.size)
        }
        if (owner is MathRoot && ref.slot == MathFieldSlot.RADICAND && items.isEmpty()) {
            val updated = parentItems.toMutableList().apply { removeAt(ref.nodeIndex) }
            return replaceSequenceAt(parentPath, updated, ref.nodeIndex)
        }
        if (owner is MathRoot && ref.slot == MathFieldSlot.INDEX && items.isEmpty()) {
            val updated = parentItems.toMutableList().apply { removeAt(ref.nodeIndex) }
            return replaceSequenceAt(parentPath, updated, ref.nodeIndex)
        }
        if (owner is MathSuperscript && ref.slot == MathFieldSlot.EXPONENT && items.isEmpty()) {
            val kept = realChildren(owner.base)
            val updated = parentItems.toMutableList().apply {
                removeAt(ref.nodeIndex)
                addAll(ref.nodeIndex, kept)
            }
            return replaceSequenceAt(parentPath, updated, ref.nodeIndex + kept.size)
        }
        if (owner is MathGroup && ref.slot == MathFieldSlot.BODY) {
            val kept = items
            val updated = parentItems.toMutableList().apply {
                removeAt(ref.nodeIndex)
                addAll(ref.nodeIndex, kept)
            }
            return replaceSequenceAt(parentPath, updated, ref.nodeIndex)
        }
        if ((owner is MathDerivative || owner is MathIntegral || owner is MathLimit || owner is MathSum || owner is MathProduct) &&
            items.isEmpty() &&
            (ref.slot == MathFieldSlot.BODY || allSlotsEmpty(owner))
        ) {
            val updated = parentItems.toMutableList().apply { removeAt(ref.nodeIndex) }
            return replaceSequenceAt(parentPath, updated, ref.nodeIndex)
        }
        if (owner is MathMatrix && ref.slot == MathFieldSlot.CELL && items.isEmpty() && allSlotsEmpty(owner)) {
            val updated = parentItems.toMutableList().apply { removeAt(ref.nodeIndex) }
            return replaceSequenceAt(parentPath, updated, ref.nodeIndex)
        }
        if (owner is MathFunctionCall && ref.slot == MathFieldSlot.ARGUMENT && items.isEmpty()) {
            val updated = parentItems.toMutableList().apply { removeAt(ref.nodeIndex) }
            return replaceSequenceAt(parentPath, updated, ref.nodeIndex)
        }
        if (owner is MathSystem && ref.slot == MathFieldSlot.ROW && items.isEmpty()) {
            if (owner.rows.size > 2) {
                return removeSystemRow(parentPath, ref.nodeIndex, ref.argumentIndex)
            }
            if (ref.argumentIndex == 1) {
                val kept = realChildren(owner.rows[0])
                val updated = parentItems.toMutableList().apply {
                    removeAt(ref.nodeIndex)
                    addAll(ref.nodeIndex, kept)
                }
                return replaceSequenceAt(parentPath, updated, ref.nodeIndex + kept.size)
            }
            val updated = parentItems.toMutableList().apply { removeAt(ref.nodeIndex) }
            return replaceSequenceAt(parentPath, updated, ref.nodeIndex)
        }
        return moveLeft()
    }

    fun toggleSign(): MathFieldDocument {
        val seq = currentSequence()
        val items = realChildren(seq)
        val pos = cursor.offset.coerceIn(0, items.size)
        if (items.isEmpty()) {
            return replaceSequenceAt(cursor.path, listOf(MathOperator("−")), 1)
        }
        val termStart = precedingTermStart(items, pos)
        val updated = items.toMutableList()
        if (termStart == pos) {
            // No operand immediately before cursor: flip trailing + / − safely or insert unary −
            if (pos > 0) {
                val prev = items[pos - 1]
                if (prev is MathOperator && prev.symbol == "+") {
                    updated[pos - 1] = MathOperator("−")
                    return replaceSequenceAt(cursor.path, updated, pos)
                }
                if (prev is MathOperator && isMinusSign(prev.symbol.firstOrNull() ?: ' ')) {
                    if (isUnarySlotPosition(items, pos - 1)) {
                        updated.removeAt(pos - 1)
                        return replaceSequenceAt(cursor.path, updated, pos - 1)
                    }
                    updated[pos - 1] = MathOperator("+")
                    return replaceSequenceAt(cursor.path, updated, pos)
                }
            }
            updated.add(pos, MathOperator("−"))
            return replaceSequenceAt(cursor.path, updated, pos + 1)
        }
        if (termStart == 0) {
            updated.add(0, MathOperator("−"))
            return replaceSequenceAt(cursor.path, updated, pos + 1)
        }
        val before = items[termStart - 1]
        if (before is MathOperator && isMinusSign(before.symbol.firstOrNull() ?: ' ')) {
            return if (isUnarySlotPosition(items, termStart - 1)) {
                updated.removeAt(termStart - 1)
                replaceSequenceAt(cursor.path, updated, (pos - 1).coerceAtLeast(0))
            } else {
                updated[termStart - 1] = MathOperator("+")
                replaceSequenceAt(cursor.path, updated, pos)
            }
        }
        if (before is MathOperator && before.symbol == "+") {
            updated[termStart - 1] = MathOperator("−")
            return replaceSequenceAt(cursor.path, updated, pos)
        }
        updated.add(termStart, MathOperator("−"))
        return replaceSequenceAt(cursor.path, updated, pos + 1)
    }

    fun moveLeft(): MathFieldDocument {
        val seq = currentSequence()
        val items = realChildren(seq)
        val pos = cursor.offset.coerceIn(0, items.size)
        if (pos > 0) {
            val prev = items[pos - 1]
            val childRef = lastSlotRef(pos - 1, prev)
            if (childRef != null) {
                val childSeq = slotSequence(prev, childRef)
                return copy(cursor = MathFieldCursor(cursor.path + childRef, realChildren(childSeq).size))
            }
            return copy(cursor = cursor.copy(offset = pos - 1))
        }
        if (cursor.path.isEmpty()) return this
        val parentPath = cursor.path.dropLast(1)
        val ref = cursor.path.last()
        val owner = sequenceAt(parentPath)?.let { realChildren(it).getOrNull(ref.nodeIndex) }
            ?: return copy(cursor = MathFieldCursor(parentPath, ref.nodeIndex))
        val prevSibling = prevSiblingSlot(owner, ref)
        if (prevSibling != null) {
            val siblingSeq = slotSequence(owner, prevSibling)
            return copy(cursor = MathFieldCursor(parentPath + prevSibling, realChildren(siblingSeq).size))
        }
        return copy(cursor = MathFieldCursor(parentPath, ref.nodeIndex))
    }

    fun moveRight(): MathFieldDocument {
        val seq = currentSequence()
        val items = realChildren(seq)
        val pos = cursor.offset.coerceIn(0, items.size)
        if (pos < items.size) {
            val next = items[pos]
            val childRef = firstSlotRef(pos, next)
            if (childRef != null) {
                return copy(cursor = MathFieldCursor(cursor.path + childRef, 0))
            }
            return copy(cursor = cursor.copy(offset = pos + 1))
        }
        if (cursor.path.isEmpty()) return this
        val parentPath = cursor.path.dropLast(1)
        val ref = cursor.path.last()
        val owner = sequenceAt(parentPath)?.let { realChildren(it).getOrNull(ref.nodeIndex) }
            ?: return copy(cursor = MathFieldCursor(parentPath, ref.nodeIndex + 1))
        val nextSibling = nextSiblingSlot(owner, ref)
        if (nextSibling != null) {
            return copy(cursor = MathFieldCursor(parentPath + nextSibling, 0))
        }
        return copy(cursor = MathFieldCursor(parentPath, ref.nodeIndex + 1))
    }

    fun moveDown(): MathFieldDocument {
        for (idx in cursor.path.indices.reversed()) {
            val ref = cursor.path[idx]
            val prefix = cursor.path.take(idx)
            val owner = sequenceAt(prefix)?.let { realChildren(it).getOrNull(ref.nodeIndex) } ?: continue
            val targetSlot = when {
                owner is MathFraction && ref.slot == MathFieldSlot.NUMERATOR -> MathFieldSlot.DENOMINATOR
                owner is MathSuperscript && ref.slot == MathFieldSlot.EXPONENT -> MathFieldSlot.BASE
                owner is MathIntegral && ref.slot == MathFieldSlot.UPPER && owner.lower != null -> MathFieldSlot.LOWER
                (owner is MathSum || owner is MathProduct) && ref.slot == MathFieldSlot.UPPER -> MathFieldSlot.LOWER
                owner is MathDerivative && ref.slot == MathFieldSlot.ORDER && owner.variableSeq != null -> MathFieldSlot.VARIABLE
                owner is MathSystem && ref.slot == MathFieldSlot.ROW && ref.argumentIndex + 1 < owner.rows.size -> {
                    val targetRef = ref.copy(argumentIndex = ref.argumentIndex + 1)
                    val targetSeq = slotSequence(owner, targetRef)
                    val targetOffset = cursor.offset.coerceIn(0, realChildren(targetSeq).size)
                    return copy(cursor = MathFieldCursor(prefix + targetRef, targetOffset))
                }
                owner is MathMatrix && ref.slot == MathFieldSlot.CELL && (ref.argumentIndex + owner.cols) < owner.cells.size -> {
                    val targetRef = ref.copy(argumentIndex = ref.argumentIndex + owner.cols)
                    val targetSeq = slotSequence(owner, targetRef)
                    val targetOffset = cursor.offset.coerceIn(0, realChildren(targetSeq).size)
                    return copy(cursor = MathFieldCursor(prefix + targetRef, targetOffset))
                }
                else -> null
            }
            if (targetSlot != null) {
                val targetRef = ref.copy(slot = targetSlot)
                val targetSeq = slotSequence(owner, targetRef)
                val targetOffset = cursor.offset.coerceIn(0, realChildren(targetSeq).size)
                return copy(cursor = MathFieldCursor(prefix + targetRef, targetOffset))
            }
        }
        return this
    }

    fun moveUp(): MathFieldDocument {
        for (idx in cursor.path.indices.reversed()) {
            val ref = cursor.path[idx]
            val prefix = cursor.path.take(idx)
            val owner = sequenceAt(prefix)?.let { realChildren(it).getOrNull(ref.nodeIndex) } ?: continue
            val targetSlot = when {
                owner is MathFraction && ref.slot == MathFieldSlot.DENOMINATOR -> MathFieldSlot.NUMERATOR
                owner is MathSuperscript && ref.slot == MathFieldSlot.BASE -> MathFieldSlot.EXPONENT
                owner is MathIntegral && ref.slot == MathFieldSlot.LOWER && owner.upper != null -> MathFieldSlot.UPPER
                (owner is MathSum || owner is MathProduct) && ref.slot == MathFieldSlot.LOWER -> MathFieldSlot.UPPER
                owner is MathDerivative && ref.slot == MathFieldSlot.VARIABLE && owner.orderSeq != null -> MathFieldSlot.ORDER
                owner is MathSystem && ref.slot == MathFieldSlot.ROW && ref.argumentIndex > 0 -> {
                    val targetRef = ref.copy(argumentIndex = ref.argumentIndex - 1)
                    val targetSeq = slotSequence(owner, targetRef)
                    val targetOffset = cursor.offset.coerceIn(0, realChildren(targetSeq).size)
                    return copy(cursor = MathFieldCursor(prefix + targetRef, targetOffset))
                }
                owner is MathMatrix && ref.slot == MathFieldSlot.CELL && ref.argumentIndex >= owner.cols -> {
                    val targetRef = ref.copy(argumentIndex = ref.argumentIndex - owner.cols)
                    val targetSeq = slotSequence(owner, targetRef)
                    val targetOffset = cursor.offset.coerceIn(0, realChildren(targetSeq).size)
                    return copy(cursor = MathFieldCursor(prefix + targetRef, targetOffset))
                }
                else -> null
            }
            if (targetSlot != null) {
                val targetRef = ref.copy(slot = targetSlot)
                val targetSeq = slotSequence(owner, targetRef)
                val targetOffset = cursor.offset.coerceIn(0, realChildren(targetSeq).size)
                return copy(cursor = MathFieldCursor(prefix + targetRef, targetOffset))
            }
        }
        return this
    }

    fun moveTo(path: List<MathSlotRef>, offset: Int): MathFieldDocument {
        val seq = sequenceAt(path) ?: return this
        val clamped = offset.coerceIn(0, realChildren(seq).size)
        return copy(cursor = MathFieldCursor(path, clamped))
    }

    fun replaceNumberSpanForScrub(
        path: List<MathSlotRef>,
        spanStart: Int,
        spanEndExclusive: Int,
        newRaw: String
    ): ScrubReplacementResult? {
        val seq = sequenceAt(path) ?: return null
        val items = realChildren(seq)
        if (spanStart !in 0..items.size || spanEndExclusive !in spanStart..items.size || spanStart == spanEndExclusive) {
            return null
        }
        val clean = newRaw.trim()
        if (clean.isEmpty()) return null
        val replacementNodes = buildList<MathFieldNode> {
            clean.forEachIndexed { idx, ch ->
                when {
                    idx == 0 && (ch == '−' || ch == '-') -> add(MathOperator("−"))
                    ch in '0'..'9' || ch == ',' || ch == '.' -> add(MathNumber(ch.toString()))
                    else -> return null
                }
            }
        }
        if (replacementNodes.isEmpty()) return null
        val updated = items.toMutableList().apply {
            subList(spanStart, spanEndExclusive).clear()
            addAll(spanStart, replacementNodes)
        }
        val nextDoc = replaceSequenceAt(path, updated, spanStart + replacementNodes.size)
        return ScrubReplacementResult(
            document = nextDoc,
            spanStart = spanStart,
            spanEndExclusive = spanStart + replacementNodes.size,
            formattedToken = clean
        )
    }

    fun sequenceAt(path: List<MathSlotRef>): MathSequence? {
        var current = root
        for (ref in path) {
            val node = realChildren(current).getOrNull(ref.nodeIndex) ?: return null
            current = slotSequenceOrNull(node, ref) ?: return null
        }
        return current
    }

    private fun replaceSequenceAt(path: List<MathSlotRef>, newItems: List<MathFieldNode>, nextOffset: Int): MathFieldDocument {
        val finalChildren = if (path.isEmpty()) {
            newItems.filterNot { it is MathPlaceholder }
        } else {
            val cleaned = newItems.filterNot { it is MathPlaceholder }
            cleaned.ifEmpty { listOf(MathPlaceholder()) }
        }
        val clampedOffset = if (finalChildren.singleOrNull() is MathPlaceholder) 0 else nextOffset.coerceIn(0, finalChildren.size)
        val updatedRoot = updateSequence(root, path, 0, MathSequence(finalChildren))
        return copy(root = updatedRoot, cursor = MathFieldCursor(path, clampedOffset))
    }

    private fun updateSequence(seq: MathSequence, path: List<MathSlotRef>, depth: Int, replacement: MathSequence): MathSequence {
        if (depth == path.size) return replacement
        val ref = path[depth]
        val items = seq.children.toMutableList()
        val target = items.getOrNull(ref.nodeIndex) ?: return seq
        val updatedNode = when (target) {
            is MathFraction -> when (ref.slot) {
                MathFieldSlot.NUMERATOR -> target.copy(numerator = updateSequence(target.numerator, path, depth + 1, replacement))
                MathFieldSlot.DENOMINATOR -> target.copy(denominator = updateSequence(target.denominator, path, depth + 1, replacement))
                else -> target
            }
            is MathSuperscript -> when (ref.slot) {
                MathFieldSlot.BASE -> target.copy(base = updateSequence(target.base, path, depth + 1, replacement))
                MathFieldSlot.EXPONENT -> target.copy(exponent = updateSequence(target.exponent, path, depth + 1, replacement))
                else -> target
            }
            is MathRoot -> when (ref.slot) {
                MathFieldSlot.INDEX -> target.copy(
                    index = updateSequence(target.index ?: MathSequence(emptyList()), path, depth + 1, replacement)
                )
                MathFieldSlot.RADICAND -> target.copy(radicand = updateSequence(target.radicand, path, depth + 1, replacement))
                else -> target
            }
            is MathGroup -> target.copy(body = updateSequence(target.body, path, depth + 1, replacement))
            is MathFunctionCall -> {
                val args = target.arguments.toMutableList()
                if (ref.argumentIndex in args.indices) {
                    args[ref.argumentIndex] = updateSequence(args[ref.argumentIndex], path, depth + 1, replacement)
                }
                target.copy(arguments = args)
            }
            is MathSystem -> {
                val rows = target.rows.toMutableList()
                if (ref.argumentIndex in rows.indices) {
                    rows[ref.argumentIndex] = updateSequence(rows[ref.argumentIndex], path, depth + 1, replacement)
                }
                target.copy(rows = rows)
            }
            is MathDerivative -> when (ref.slot) {
                MathFieldSlot.BODY -> target.copy(body = updateSequence(target.body, path, depth + 1, replacement))
                MathFieldSlot.VARIABLE -> target.copy(variableSeq = updateSequence(target.variableSeq ?: MathSequence(emptyList()), path, depth + 1, replacement))
                MathFieldSlot.ORDER -> target.copy(orderSeq = updateSequence(target.orderSeq ?: MathSequence(emptyList()), path, depth + 1, replacement))
                else -> target
            }
            is MathIntegral -> when (ref.slot) {
                MathFieldSlot.LOWER -> target.copy(lower = updateSequence(target.lower ?: MathSequence(emptyList()), path, depth + 1, replacement))
                MathFieldSlot.UPPER -> target.copy(upper = updateSequence(target.upper ?: MathSequence(emptyList()), path, depth + 1, replacement))
                MathFieldSlot.BODY -> target.copy(body = updateSequence(target.body, path, depth + 1, replacement))
                MathFieldSlot.VARIABLE -> target.copy(variableSeq = updateSequence(target.variableSeq ?: MathSequence(emptyList()), path, depth + 1, replacement))
                else -> target
            }
            is MathLimit -> when (ref.slot) {
                MathFieldSlot.TARGET -> target.copy(target = updateSequence(target.target, path, depth + 1, replacement))
                MathFieldSlot.BODY -> target.copy(body = updateSequence(target.body, path, depth + 1, replacement))
                MathFieldSlot.VARIABLE -> target.copy(variableSeq = updateSequence(target.variableSeq ?: MathSequence(emptyList()), path, depth + 1, replacement))
                else -> target
            }
            is MathSum -> when (ref.slot) {
                MathFieldSlot.LOWER -> target.copy(lower = updateSequence(target.lower, path, depth + 1, replacement))
                MathFieldSlot.UPPER -> target.copy(upper = updateSequence(target.upper, path, depth + 1, replacement))
                MathFieldSlot.BODY -> target.copy(body = updateSequence(target.body, path, depth + 1, replacement))
                MathFieldSlot.VARIABLE -> target.copy(variableSeq = updateSequence(target.variableSeq ?: MathSequence(emptyList()), path, depth + 1, replacement))
                else -> target
            }
            is MathProduct -> when (ref.slot) {
                MathFieldSlot.LOWER -> target.copy(lower = updateSequence(target.lower, path, depth + 1, replacement))
                MathFieldSlot.UPPER -> target.copy(upper = updateSequence(target.upper, path, depth + 1, replacement))
                MathFieldSlot.BODY -> target.copy(body = updateSequence(target.body, path, depth + 1, replacement))
                MathFieldSlot.VARIABLE -> target.copy(variableSeq = updateSequence(target.variableSeq ?: MathSequence(emptyList()), path, depth + 1, replacement))
                else -> target
            }
            is MathMatrix -> if (ref.slot == MathFieldSlot.CELL) {
                val cells = target.cells.toMutableList()
                if (ref.argumentIndex in cells.indices) {
                    cells[ref.argumentIndex] = updateSequence(cells[ref.argumentIndex], path, depth + 1, replacement)
                }
                target.copy(cells = cells)
            } else target
            else -> target
        }
        items[ref.nodeIndex] = updatedNode
        return MathSequence(items)
    }

    private fun realChildren(seq: MathSequence): List<MathFieldNode> =
        if (seq.children.singleOrNull() is MathPlaceholder) emptyList() else seq.children

    private fun hasChildSlots(node: MathFieldNode): Boolean = when (node) {
        is MathFraction, is MathSuperscript, is MathRoot, is MathGroup, is MathFunctionCall, is MathSystem,
        is MathDerivative, is MathIntegral, is MathLimit, is MathSum, is MathProduct, is MathMatrix -> true
        else -> false
    }

    private fun allSlotsEmpty(node: MathFieldNode): Boolean = when (node) {
        is MathFraction -> realChildren(node.numerator).isEmpty() && realChildren(node.denominator).isEmpty()
        is MathSuperscript -> realChildren(node.base).isEmpty() && realChildren(node.exponent).isEmpty()
        is MathRoot -> realChildren(node.radicand).isEmpty() && (node.index == null || realChildren(node.index).isEmpty())
        is MathGroup -> realChildren(node.body).isEmpty()
        is MathFunctionCall -> node.arguments.all { realChildren(it).isEmpty() }
        is MathSystem -> node.rows.all { realChildren(it).isEmpty() }
        is MathDerivative -> realChildren(node.body).isEmpty() &&
            (node.variableSeq == null || realChildren(node.variableSeq).isEmpty()) &&
            (node.orderSeq == null || realChildren(node.orderSeq).isEmpty())
        is MathIntegral -> realChildren(node.body).isEmpty() &&
            (node.lower == null || realChildren(node.lower).isEmpty()) &&
            (node.upper == null || realChildren(node.upper).isEmpty()) &&
            (node.variableSeq == null || realChildren(node.variableSeq).isEmpty())
        is MathLimit -> realChildren(node.body).isEmpty() && realChildren(node.target).isEmpty()
        is MathSum -> realChildren(node.body).isEmpty() && realChildren(node.lower).isEmpty() && realChildren(node.upper).isEmpty()
        is MathProduct -> realChildren(node.body).isEmpty() && realChildren(node.lower).isEmpty() && realChildren(node.upper).isEmpty()
        is MathMatrix -> node.cells.all { realChildren(it).isEmpty() }
        else -> false
    }

    private fun firstSlotRef(nodeIndex: Int, node: MathFieldNode): MathSlotRef? = when (node) {
        is MathFraction -> MathSlotRef(nodeIndex, MathFieldSlot.NUMERATOR)
        is MathSuperscript -> MathSlotRef(nodeIndex, MathFieldSlot.BASE)
        is MathRoot -> if (node.index != null) MathSlotRef(nodeIndex, MathFieldSlot.INDEX) else MathSlotRef(nodeIndex, MathFieldSlot.RADICAND)
        is MathGroup -> MathSlotRef(nodeIndex, MathFieldSlot.BODY)
        is MathFunctionCall -> if (node.arguments.isNotEmpty()) MathSlotRef(nodeIndex, MathFieldSlot.ARGUMENT, 0) else null
        is MathSystem -> if (node.rows.isNotEmpty()) MathSlotRef(nodeIndex, MathFieldSlot.ROW, 0) else null
        is MathDerivative -> when {
            node.orderSeq != null -> MathSlotRef(nodeIndex, MathFieldSlot.ORDER)
            node.variableSeq != null -> MathSlotRef(nodeIndex, MathFieldSlot.VARIABLE)
            else -> MathSlotRef(nodeIndex, MathFieldSlot.BODY)
        }
        is MathIntegral -> if (node.lower != null) MathSlotRef(nodeIndex, MathFieldSlot.LOWER) else MathSlotRef(nodeIndex, MathFieldSlot.BODY)
        is MathLimit -> if (node.variableSeq != null) MathSlotRef(nodeIndex, MathFieldSlot.VARIABLE) else MathSlotRef(nodeIndex, MathFieldSlot.TARGET)
        is MathSum -> if (node.variableSeq != null) MathSlotRef(nodeIndex, MathFieldSlot.VARIABLE) else MathSlotRef(nodeIndex, MathFieldSlot.LOWER)
        is MathProduct -> if (node.variableSeq != null) MathSlotRef(nodeIndex, MathFieldSlot.VARIABLE) else MathSlotRef(nodeIndex, MathFieldSlot.LOWER)
        is MathMatrix -> if (node.cells.isNotEmpty()) MathSlotRef(nodeIndex, MathFieldSlot.CELL, 0) else null
        else -> null
    }

    private fun lastSlotRef(nodeIndex: Int, node: MathFieldNode): MathSlotRef? = when (node) {
        is MathFraction -> MathSlotRef(nodeIndex, MathFieldSlot.DENOMINATOR)
        is MathSuperscript -> MathSlotRef(nodeIndex, MathFieldSlot.EXPONENT)
        is MathRoot -> if (node.index != null) MathSlotRef(nodeIndex, MathFieldSlot.INDEX) else MathSlotRef(nodeIndex, MathFieldSlot.RADICAND)
        is MathGroup -> MathSlotRef(nodeIndex, MathFieldSlot.BODY)
        is MathFunctionCall -> if (node.arguments.isNotEmpty()) MathSlotRef(nodeIndex, MathFieldSlot.ARGUMENT, node.arguments.lastIndex) else null
        is MathSystem -> if (node.rows.isNotEmpty()) MathSlotRef(nodeIndex, MathFieldSlot.ROW, node.rows.lastIndex) else null
        is MathDerivative -> MathSlotRef(nodeIndex, MathFieldSlot.BODY)
        is MathIntegral -> if (node.variableSeq != null) MathSlotRef(nodeIndex, MathFieldSlot.VARIABLE) else MathSlotRef(nodeIndex, MathFieldSlot.BODY)
        is MathLimit -> MathSlotRef(nodeIndex, MathFieldSlot.BODY)
        is MathSum -> MathSlotRef(nodeIndex, MathFieldSlot.BODY)
        is MathProduct -> MathSlotRef(nodeIndex, MathFieldSlot.BODY)
        is MathMatrix -> if (node.cells.isNotEmpty()) MathSlotRef(nodeIndex, MathFieldSlot.CELL, node.cells.lastIndex) else null
        else -> null
    }

    private fun prevSiblingSlot(owner: MathFieldNode, current: MathSlotRef): MathSlotRef? = when (owner) {
        is MathFraction -> if (current.slot == MathFieldSlot.DENOMINATOR) current.copy(slot = MathFieldSlot.NUMERATOR) else null
        is MathSuperscript -> if (current.slot == MathFieldSlot.EXPONENT) current.copy(slot = MathFieldSlot.BASE) else null
        is MathFunctionCall -> if (current.argumentIndex > 0) current.copy(argumentIndex = current.argumentIndex - 1) else null
        is MathSystem -> if (current.argumentIndex > 0) current.copy(argumentIndex = current.argumentIndex - 1) else null
        is MathMatrix -> if (current.slot == MathFieldSlot.CELL && current.argumentIndex > 0) current.copy(argumentIndex = current.argumentIndex - 1) else null
        is MathRoot -> if (current.slot == MathFieldSlot.RADICAND && owner.index != null) current.copy(slot = MathFieldSlot.INDEX) else null
        is MathDerivative -> when {
            current.slot == MathFieldSlot.BODY && owner.variableSeq != null -> current.copy(slot = MathFieldSlot.VARIABLE)
            current.slot == MathFieldSlot.BODY && owner.orderSeq != null -> current.copy(slot = MathFieldSlot.ORDER)
            current.slot == MathFieldSlot.VARIABLE && owner.orderSeq != null -> current.copy(slot = MathFieldSlot.ORDER)
            else -> null
        }
        is MathIntegral -> when {
            current.slot == MathFieldSlot.VARIABLE -> current.copy(slot = MathFieldSlot.BODY)
            current.slot == MathFieldSlot.BODY && owner.upper != null -> current.copy(slot = MathFieldSlot.UPPER)
            current.slot == MathFieldSlot.UPPER && owner.lower != null -> current.copy(slot = MathFieldSlot.LOWER)
            else -> null
        }
        is MathLimit -> when {
            current.slot == MathFieldSlot.BODY -> current.copy(slot = MathFieldSlot.TARGET)
            current.slot == MathFieldSlot.TARGET && owner.variableSeq != null -> current.copy(slot = MathFieldSlot.VARIABLE)
            else -> null
        }
        is MathSum -> when {
            current.slot == MathFieldSlot.BODY -> current.copy(slot = MathFieldSlot.UPPER)
            current.slot == MathFieldSlot.UPPER -> current.copy(slot = MathFieldSlot.LOWER)
            current.slot == MathFieldSlot.LOWER && owner.variableSeq != null -> current.copy(slot = MathFieldSlot.VARIABLE)
            else -> null
        }
        is MathProduct -> when {
            current.slot == MathFieldSlot.BODY -> current.copy(slot = MathFieldSlot.UPPER)
            current.slot == MathFieldSlot.UPPER -> current.copy(slot = MathFieldSlot.LOWER)
            current.slot == MathFieldSlot.LOWER && owner.variableSeq != null -> current.copy(slot = MathFieldSlot.VARIABLE)
            else -> null
        }
        else -> null
    }

    private fun nextSiblingSlot(owner: MathFieldNode, current: MathSlotRef): MathSlotRef? = when (owner) {
        is MathFraction -> if (current.slot == MathFieldSlot.NUMERATOR) current.copy(slot = MathFieldSlot.DENOMINATOR) else null
        is MathSuperscript -> if (current.slot == MathFieldSlot.BASE) current.copy(slot = MathFieldSlot.EXPONENT) else null
        is MathFunctionCall -> if (current.argumentIndex + 1 < owner.arguments.size) current.copy(argumentIndex = current.argumentIndex + 1) else null
        is MathSystem -> if (current.argumentIndex + 1 < owner.rows.size) current.copy(argumentIndex = current.argumentIndex + 1) else null
        is MathMatrix -> if (current.slot == MathFieldSlot.CELL && current.argumentIndex + 1 < owner.cells.size) current.copy(argumentIndex = current.argumentIndex + 1) else null
        is MathRoot -> if (current.slot == MathFieldSlot.INDEX) current.copy(slot = MathFieldSlot.RADICAND) else null
        is MathDerivative -> when {
            current.slot == MathFieldSlot.ORDER && owner.variableSeq != null -> current.copy(slot = MathFieldSlot.VARIABLE)
            current.slot == MathFieldSlot.ORDER -> current.copy(slot = MathFieldSlot.BODY)
            current.slot == MathFieldSlot.VARIABLE -> current.copy(slot = MathFieldSlot.BODY)
            else -> null
        }
        is MathIntegral -> when {
            current.slot == MathFieldSlot.LOWER && owner.upper != null -> current.copy(slot = MathFieldSlot.UPPER)
            current.slot == MathFieldSlot.UPPER -> current.copy(slot = MathFieldSlot.BODY)
            current.slot == MathFieldSlot.BODY && owner.variableSeq != null -> current.copy(slot = MathFieldSlot.VARIABLE)
            else -> null
        }
        is MathLimit -> when {
            current.slot == MathFieldSlot.VARIABLE -> current.copy(slot = MathFieldSlot.TARGET)
            current.slot == MathFieldSlot.TARGET -> current.copy(slot = MathFieldSlot.BODY)
            else -> null
        }
        is MathSum -> when {
            current.slot == MathFieldSlot.VARIABLE -> current.copy(slot = MathFieldSlot.LOWER)
            current.slot == MathFieldSlot.LOWER -> current.copy(slot = MathFieldSlot.UPPER)
            current.slot == MathFieldSlot.UPPER -> current.copy(slot = MathFieldSlot.BODY)
            else -> null
        }
        is MathProduct -> when {
            current.slot == MathFieldSlot.VARIABLE -> current.copy(slot = MathFieldSlot.LOWER)
            current.slot == MathFieldSlot.LOWER -> current.copy(slot = MathFieldSlot.UPPER)
            current.slot == MathFieldSlot.UPPER -> current.copy(slot = MathFieldSlot.BODY)
            else -> null
        }
        else -> null
    }

    private fun slotSequence(node: MathFieldNode, ref: MathSlotRef): MathSequence =
        slotSequenceOrNull(node, ref) ?: MathSequence(emptyList())

    private fun slotSequenceOrNull(node: MathFieldNode, ref: MathSlotRef): MathSequence? = when (node) {
        is MathFraction -> when (ref.slot) {
            MathFieldSlot.NUMERATOR -> node.numerator
            MathFieldSlot.DENOMINATOR -> node.denominator
            else -> null
        }
        is MathSuperscript -> when (ref.slot) {
            MathFieldSlot.BASE -> node.base
            MathFieldSlot.EXPONENT -> node.exponent
            else -> null
        }
        is MathRoot -> when (ref.slot) {
            MathFieldSlot.RADICAND -> node.radicand
            MathFieldSlot.INDEX -> node.index
            else -> null
        }
        is MathGroup -> if (ref.slot == MathFieldSlot.BODY) node.body else null
        is MathFunctionCall -> if (ref.slot == MathFieldSlot.ARGUMENT) node.arguments.getOrNull(ref.argumentIndex) else null
        is MathSystem -> if (ref.slot == MathFieldSlot.ROW) node.rows.getOrNull(ref.argumentIndex) else null
        is MathDerivative -> when (ref.slot) {
            MathFieldSlot.BODY -> node.body
            MathFieldSlot.VARIABLE -> node.variableSeq
            MathFieldSlot.ORDER -> node.orderSeq
            else -> null
        }
        is MathIntegral -> when (ref.slot) {
            MathFieldSlot.LOWER -> node.lower
            MathFieldSlot.UPPER -> node.upper
            MathFieldSlot.BODY -> node.body
            MathFieldSlot.VARIABLE -> node.variableSeq
            else -> null
        }
        is MathLimit -> when (ref.slot) {
            MathFieldSlot.TARGET -> node.target
            MathFieldSlot.BODY -> node.body
            MathFieldSlot.VARIABLE -> node.variableSeq
            else -> null
        }
        is MathSum -> when (ref.slot) {
            MathFieldSlot.LOWER -> node.lower
            MathFieldSlot.UPPER -> node.upper
            MathFieldSlot.BODY -> node.body
            MathFieldSlot.VARIABLE -> node.variableSeq
            else -> null
        }
        is MathProduct -> when (ref.slot) {
            MathFieldSlot.LOWER -> node.lower
            MathFieldSlot.UPPER -> node.upper
            MathFieldSlot.BODY -> node.body
            MathFieldSlot.VARIABLE -> node.variableSeq
            else -> null
        }
        is MathMatrix -> if (ref.slot == MathFieldSlot.CELL) node.cells.getOrNull(ref.argumentIndex) else null
        else -> null
    }

    private fun precedingTermStart(items: List<MathFieldNode>, pos: Int): Int {
        var start = pos
        while (start > 0) {
            val prev = items[start - 1]
            val isTermAtom = prev is MathNumber || prev is MathVariable || prev is MathGroup ||
                prev is MathFraction || prev is MathSuperscript || prev is MathRoot || prev is MathFunctionCall ||
                prev is MathMatrix ||
                (prev is MathOperator && (prev.symbol == "%" || prev.symbol == "!"))
            if (!isTermAtom) break
            start--
        }
        return start
    }

    private fun isUnarySlotPosition(items: List<MathFieldNode>, index: Int): Boolean {
        if (index == 0) return true
        val prev = items[index - 1]
        return prev is MathOperator && prev.symbol.length == 1 && prev.symbol[0] in "$BINARY_OPERATORS(;,"
    }

    private fun isMinusSign(c: Char): Boolean = c == '-' || c == '−'

    companion object {
        const val MAX_NESTING_DEPTH = 5
        private const val BINARY_OPERATORS = "+−-*/÷×^∠"
        private const val RELATIONAL_OPERATORS = "=<>≤≥"
    }
}

class MathFieldController(
    initialDocument: MathFieldDocument = MathFieldDocument(),
    private val historyLimit: Int = 100
) {
    var document: MathFieldDocument = initialDocument
        private set
    private val undoStack = ArrayDeque<MathFieldDocument>()
    private val redoStack = ArrayDeque<MathFieldDocument>()
    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    fun serialized(showPlaceholders: Boolean = false): String =
        MathFieldSerializer.serialize(document, showPlaceholders)

    fun mutate(recordUndo: Boolean = true, transform: (MathFieldDocument) -> MathFieldDocument): MathFieldDocument {
        val before = document
        val next = transform(before)
        if (next != before) {
            if (recordUndo) {
                undoStack.addLast(before)
                while (undoStack.size > historyLimit) undoStack.removeFirst()
                redoStack.clear()
            }
            document = next
        }
        return document
    }

    fun pushUndoCheckpoint(before: MathFieldDocument) {
        if (document != before) {
            undoStack.addLast(before)
            while (undoStack.size > historyLimit) undoStack.removeFirst()
            redoStack.clear()
        }
    }

    fun moveTo(path: List<MathSlotRef>, offset: Int): MathFieldDocument {
        document = document.moveTo(path, offset)
        return document
    }

    fun moveLeft(): MathFieldDocument {
        document = document.moveLeft()
        return document
    }

    fun moveRight(): MathFieldDocument {
        document = document.moveRight()
        return document
    }

    fun moveUp(): MathFieldDocument {
        document = document.moveUp()
        return document
    }

    fun moveDown(): MathFieldDocument {
        document = document.moveDown()
        return document
    }

    fun undo(): MathFieldDocument {
        if (undoStack.isNotEmpty()) {
            redoStack.addLast(document)
            document = undoStack.removeLast()
        }
        return document
    }

    fun redo(): MathFieldDocument {
        if (redoStack.isNotEmpty()) {
            undoStack.addLast(document)
            document = redoStack.removeLast()
        }
        return document
    }

    fun loadFromText(source: String): MathFieldDocument =
        mutate { MathFieldSerializer.fromTextOrPlain(source) }
}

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
