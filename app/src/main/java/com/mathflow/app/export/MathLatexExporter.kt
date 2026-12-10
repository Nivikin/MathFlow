package com.mathflow.app.export

import com.mathflow.app.engine.LimitDirection
import com.mathflow.app.input.MathDerivative
import com.mathflow.app.input.MathFieldDocument
import com.mathflow.app.input.MathFieldNode
import com.mathflow.app.input.MathFieldSerializer
import com.mathflow.app.input.MathFraction
import com.mathflow.app.input.MathFunctionCall
import com.mathflow.app.input.MathGroup
import com.mathflow.app.input.MathIntegral
import com.mathflow.app.input.MathLimit
import com.mathflow.app.input.MathMatrix
import com.mathflow.app.input.MathNumber
import com.mathflow.app.input.MathOperator
import com.mathflow.app.input.MathPlaceholder
import com.mathflow.app.input.MathProduct
import com.mathflow.app.input.MathRoot
import com.mathflow.app.input.MathSequence
import com.mathflow.app.input.MathSum
import com.mathflow.app.input.MathSuperscript
import com.mathflow.app.input.MathSystem
import com.mathflow.app.input.MathVariable

/**
 * Pure-Kotlin 100% offline serializer from 2D [MathFieldDocument] to clean LaTeX.
 */
object MathLatexExporter {

    private val STANDARD_LATEX_FUNCTIONS = setOf(
        "sin", "cos", "tan", "cot", "sec", "csc",
        "arcsin", "arccos", "arctan", "sinh", "cosh", "tanh", "coth",
        "ln", "log", "exp", "det", "min", "max", "gcd", "arg", "lim"
    )

    fun toLatex(document: MathFieldDocument): String = serializeSequence(document.root).trim()

    fun expressionToLatex(expression: String): String {
        val trimmed = expression.trim()
        if (trimmed.isEmpty()) return ""
        val doc = MathFieldSerializer.fromTextForDisplay(trimmed)
        if (doc != null) return toLatex(doc)
        return fallbackPlainToLatex(trimmed)
    }

    fun serializeSequence(sequence: MathSequence): String = buildString {
        for (node in sequence.children) {
            append(serializeNode(node))
        }
    }

    private fun serializeNode(node: MathFieldNode): String = when (node) {
        is MathSequence -> serializeSequence(node)
        is MathNumber -> node.text.replace(',', '.').replace('−', '-')
        is MathVariable -> formatSymbol(node.name)
        is MathOperator -> formatOperator(node.symbol)
        is MathPlaceholder -> "\\square"
        is MathGroup -> "\\left(${serializeSequence(node.body)}\\right)"
        is MathFraction -> "\\frac{${serializeSequence(node.numerator)}}{${serializeSequence(node.denominator)}}"
        is MathSuperscript -> {
            val base = serializeSequence(node.base)
            val exp = serializeSequence(node.exponent)
            val wrappedBase = if (node.base.children.size > 1) "{${base}}" else base
            "$wrappedBase^{$exp}"
        }
        is MathRoot -> {
            val rad = serializeSequence(node.radicand)
            val idx = node.index?.let { serializeSequence(it).trim() }.orEmpty()
            if (idx.isEmpty() || idx == "2") "\\sqrt{$rad}" else "\\sqrt[$idx]{$rad}"
        }
        is MathFunctionCall -> serializeFunctionCall(node)
        is MathDerivative -> {
            val varStr = node.variableSeq?.let { serializeSequence(it).ifBlank { node.variable } } ?: node.variable
            val orderStr = node.orderSeq?.let { serializeSequence(it).trim() }
                ?.takeIf { it.isNotEmpty() }
                ?: if (node.order > 1) node.order.toString() else ""
            val body = serializeSequence(node.body)
            if (orderStr.isEmpty() || orderStr == "1") {
                "\\frac{d}{d$varStr}\\left($body\\right)"
            } else {
                "\\frac{d^{$orderStr}}{d$varStr^{$orderStr}}\\left($body\\right)"
            }
        }
        is MathIntegral -> {
            val varStr = node.variableSeq?.let { serializeSequence(it).ifBlank { node.variable } } ?: node.variable
            val body = serializeSequence(node.body)
            val lo = node.lower?.let { serializeSequence(it).trim() }
            val hi = node.upper?.let { serializeSequence(it).trim() }
            if (!lo.isNullOrEmpty() && !hi.isNullOrEmpty()) {
                "\\int_{$lo}^{$hi} $body \\, d$varStr"
            } else {
                "\\int $body \\, d$varStr"
            }
        }
        is MathLimit -> {
            val varStr = node.variableSeq?.let { serializeSequence(it).ifBlank { node.variable } } ?: node.variable
            val target = serializeSequence(node.target)
            val dirSuffix = when (node.direction) {
                LimitDirection.RIGHT -> "^{+}"
                LimitDirection.LEFT -> "^{-}"
                LimitDirection.BOTH -> ""
            }
            val body = serializeSequence(node.body)
            "\\lim_{$varStr \\to $target$dirSuffix} $body"
        }
        is MathSum -> {
            val varStr = node.variableSeq?.let { serializeSequence(it).ifBlank { node.variable } } ?: node.variable
            val lo = serializeSequence(node.lower)
            val hi = serializeSequence(node.upper)
            val body = serializeSequence(node.body)
            "\\sum_{$varStr=$lo}^{$hi} $body"
        }
        is MathProduct -> {
            val varStr = node.variableSeq?.let { serializeSequence(it).ifBlank { node.variable } } ?: node.variable
            val lo = serializeSequence(node.lower)
            val hi = serializeSequence(node.upper)
            val body = serializeSequence(node.body)
            "\\prod_{$varStr=$lo}^{$hi} $body"
        }
        is MathMatrix -> {
            val rowsText = (0 until node.rows).joinToString(" \\\\ ") { r ->
                (0 until node.cols).joinToString(" & ") { c ->
                    serializeSequence(node.cells[r * node.cols + c])
                }
            }
            "\\begin{pmatrix} $rowsText \\end{pmatrix}"
        }
        is MathSystem -> {
            val rowsText = node.rows.joinToString(" \\\\ ") { serializeSequence(it) }
            "\\begin{cases} $rowsText \\end{cases}"
        }
    }

    private fun serializeFunctionCall(node: MathFunctionCall): String {
        val lower = node.name.lowercase()
        val renderedArgs = node.arguments.map(::serializeSequence)
        return when {
            lower == "log" && renderedArgs.size == 2 ->
                "\\log_{${renderedArgs[0]}}\\left(${renderedArgs[1]}\\right)"
            lower == "log2" && renderedArgs.size == 1 ->
                "\\log_{2}\\left(${renderedArgs[0]}\\right)"
            lower == "log10" && renderedArgs.size == 1 ->
                "\\log_{10}\\left(${renderedArgs[0]}\\right)"
            lower == "abs" && renderedArgs.size == 1 ->
                "\\left|${renderedArgs[0]}\\right|"
            lower == "floor" && renderedArgs.size == 1 ->
                "\\left\\lfloor ${renderedArgs[0]} \\right\\rfloor"
            lower == "ceil" && renderedArgs.size == 1 ->
                "\\left\\lceil ${renderedArgs[0]} \\right\\rceil"
            lower == "sqrt" && renderedArgs.size == 1 ->
                "\\sqrt{${renderedArgs[0]}}"
            lower == "cbrt" && renderedArgs.size == 1 ->
                "\\sqrt[3]{${renderedArgs[0]}}"
            lower == "root" && renderedArgs.size == 2 ->
                "\\sqrt[${renderedArgs[0]}]{${renderedArgs[1]}}"
            lower == "asin" && renderedArgs.size == 1 ->
                "\\arcsin\\left(${renderedArgs[0]}\\right)"
            lower == "acos" && renderedArgs.size == 1 ->
                "\\arccos\\left(${renderedArgs[0]}\\right)"
            lower == "atan" && renderedArgs.size == 1 ->
                "\\arctan\\left(${renderedArgs[0]}\\right)"
            lower == "gamma" && renderedArgs.size == 1 ->
                "\\Gamma\\left(${renderedArgs[0]}\\right)"
            lower in STANDARD_LATEX_FUNCTIONS ->
                "\\$lower\\left(${renderedArgs.joinToString(", ")}\\right)"
            else ->
                "\\operatorname{${node.name}}\\left(${renderedArgs.joinToString(", ")}\\right)"
        }
    }

    private fun formatSymbol(raw: String): String = when (raw) {
        "π", "pi" -> "\\pi"
        "∞", "inf" -> "\\infty"
        "α" -> "\\alpha"
        "β" -> "\\beta"
        "θ" -> "\\theta"
        "φ" -> "\\varphi"
        "ε₀" -> "\\varepsilon_{0}"
        "μ₀" -> "\\mu_{0}"
        "ħ" -> "\\hbar"
        "Φ₀" -> "\\Phi_{0}"
        else -> if ('_' in raw) {
            val idx = raw.indexOf('_')
            "${formatSymbol(raw.substring(0, idx))}_{${raw.substring(idx + 1)}}"
        } else {
            raw
        }
    }

    private fun formatOperator(sym: String): String = when (sym) {
        "×", "*", "·" -> " \\cdot "
        "÷", "/" -> " \\div "
        "−", "-" -> " - "
        "+" -> " + "
        "=" -> " = "
        "≤" -> " \\le "
        "≥" -> " \\ge "
        "≠" -> " \\ne "
        "±" -> " \\pm "
        "∠" -> " \\angle "
        "°" -> "^{\\circ}"
        "%" -> "\\%"
        "!" -> "!"
        ";" -> ", "
        else -> sym
    }

    private fun fallbackPlainToLatex(raw: String): String = raw
        .replace("π", "\\pi")
        .replace("∞", "\\infty")
        .replace("×", " \\cdot ")
        .replace("÷", " \\div ")
        .replace("−", "-")
        .replace("≤", " \\le ")
        .replace("≥", " \\ge ")
        .replace("±", " \\pm ")
        .replace("°", "^{\\circ}")
}
