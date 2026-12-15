package com.mathflow.app.input

import com.mathflow.app.engine.LimitDirection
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
