package com.mathflow.app.input

import com.mathflow.app.engine.FunctionRegistry
import com.mathflow.app.engine.LimitDirection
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

    fun backspace(): MathFieldDocument = backspaceImpl()

    fun toggleSign(): MathFieldDocument = toggleSignImpl()

    fun moveLeft(): MathFieldDocument = moveLeftImpl()

    fun moveRight(): MathFieldDocument = moveRightImpl()

    fun moveDown(): MathFieldDocument = moveDownImpl()

    fun moveUp(): MathFieldDocument = moveUpImpl()

    fun moveTo(path: List<MathSlotRef>, offset: Int): MathFieldDocument = moveToImpl(path, offset)

    fun replaceNumberSpanForScrub(
        path: List<MathSlotRef>,
        spanStart: Int,
        spanEndExclusive: Int,
        newRaw: String
    ): ScrubReplacementResult? = replaceNumberSpanForScrubImpl(path, spanStart, spanEndExclusive, newRaw)

    fun sequenceAt(path: List<MathSlotRef>): MathSequence? {
        var current = root
        for (ref in path) {
            val node = realChildren(current).getOrNull(ref.nodeIndex) ?: return null
            current = slotSequenceOrNull(node, ref) ?: return null
        }
        return current
    }

    internal fun replaceSequenceAt(path: List<MathSlotRef>, newItems: List<MathFieldNode>, nextOffset: Int): MathFieldDocument {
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

    companion object {
        const val MAX_NESTING_DEPTH = 5
        internal const val BINARY_OPERATORS = "+−-*/÷×^∠"
        internal const val RELATIONAL_OPERATORS = "=<>≤≥"
    }
}
