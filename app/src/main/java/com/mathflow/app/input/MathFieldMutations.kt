package com.mathflow.app.input

internal fun MathFieldDocument.backspaceImpl(): MathFieldDocument {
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

internal fun MathFieldDocument.toggleSignImpl(): MathFieldDocument {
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

internal fun MathFieldDocument.moveLeftImpl(): MathFieldDocument {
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

internal fun MathFieldDocument.moveRightImpl(): MathFieldDocument {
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

internal fun MathFieldDocument.moveDownImpl(): MathFieldDocument {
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

internal fun MathFieldDocument.moveUpImpl(): MathFieldDocument {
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

internal fun MathFieldDocument.moveToImpl(path: List<MathSlotRef>, offset: Int): MathFieldDocument {
    val seq = sequenceAt(path) ?: return this
    val clamped = offset.coerceIn(0, realChildren(seq).size)
    return copy(cursor = MathFieldCursor(path, clamped))
}

internal fun MathFieldDocument.replaceNumberSpanForScrubImpl(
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

internal fun updateSequence(seq: MathSequence, path: List<MathSlotRef>, depth: Int, replacement: MathSequence): MathSequence {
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

internal fun realChildren(seq: MathSequence): List<MathFieldNode> =
    if (seq.children.singleOrNull() is MathPlaceholder) emptyList() else seq.children

internal fun hasChildSlots(node: MathFieldNode): Boolean = when (node) {
    is MathFraction, is MathSuperscript, is MathRoot, is MathGroup, is MathFunctionCall, is MathSystem,
    is MathDerivative, is MathIntegral, is MathLimit, is MathSum, is MathProduct, is MathMatrix -> true
    else -> false
}

internal fun allSlotsEmpty(node: MathFieldNode): Boolean = when (node) {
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

internal fun firstSlotRef(nodeIndex: Int, node: MathFieldNode): MathSlotRef? = when (node) {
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

internal fun lastSlotRef(nodeIndex: Int, node: MathFieldNode): MathSlotRef? = when (node) {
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

internal fun prevSiblingSlot(owner: MathFieldNode, current: MathSlotRef): MathSlotRef? = when (owner) {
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

internal fun nextSiblingSlot(owner: MathFieldNode, current: MathSlotRef): MathSlotRef? = when (owner) {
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

internal fun slotSequence(node: MathFieldNode, ref: MathSlotRef): MathSequence =
    slotSequenceOrNull(node, ref) ?: MathSequence(emptyList())

internal fun slotSequenceOrNull(node: MathFieldNode, ref: MathSlotRef): MathSequence? = when (node) {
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

internal fun precedingTermStart(items: List<MathFieldNode>, pos: Int): Int {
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

internal fun isUnarySlotPosition(items: List<MathFieldNode>, index: Int): Boolean {
    if (index == 0) return true
    val prev = items[index - 1]
    return prev is MathOperator && prev.symbol.length == 1 && prev.symbol[0] in "${MathFieldDocument.BINARY_OPERATORS}(;,"
}

internal fun isMinusSign(c: Char): Boolean = c == '-' || c == '−'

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