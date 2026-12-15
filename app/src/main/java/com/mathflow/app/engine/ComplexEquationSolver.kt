package com.mathflow.app.engine

import java.math.BigInteger
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sqrt
internal fun EquationSolver.containsImaginaryUnit(node: ExpressionNode): Boolean = when (node) {
    is Constant -> node.name.equals("i", ignoreCase = true)
    is GroupExpression -> containsImaginaryUnit(node.expression)
    is UnaryExpression -> containsImaginaryUnit(node.operand)
    is PostfixExpression -> containsImaginaryUnit(node.operand)
    is BinaryExpression -> containsImaginaryUnit(node.left) || containsImaginaryUnit(node.right)
    is FunctionCall -> node.arguments.any(::containsImaginaryUnit)
    else -> false
}

private data class ComplexLinearForm(
    val coeffs: Map<String, ComplexRational>,
    val constant: ComplexRational
) {
    val isConstant: Boolean get() = coeffs.isEmpty()

    operator fun unaryMinus() = ComplexLinearForm(
        coeffs = coeffs.mapValues { -it.value },
        constant = -constant
    )

    operator fun plus(other: ComplexLinearForm): ComplexLinearForm {
        val merged = coeffs.toMutableMap()
        other.coeffs.forEach { (k, v) ->
            val sum = (merged[k] ?: ComplexRational.ZERO) + v
            if (sum == ComplexRational.ZERO) merged.remove(k) else merged[k] = sum
        }
        return ComplexLinearForm(merged, constant + other.constant)
    }

    operator fun minus(other: ComplexLinearForm) = this + (-other)

    fun scale(factor: ComplexRational): ComplexLinearForm =
        if (factor == ComplexRational.ZERO) ComplexLinearForm(emptyMap(), ComplexRational.ZERO)
        else ComplexLinearForm(
            coeffs = coeffs.mapValues { it.value * factor }.filterValues { it != ComplexRational.ZERO },
            constant = constant * factor
        )

    fun divide(divisor: ComplexRational): ComplexLinearForm =
        ComplexLinearForm(
            coeffs = coeffs.mapValues { it.value / divisor }.filterValues { it != ComplexRational.ZERO },
            constant = constant / divisor
        )
}

private fun EquationSolver.toComplexLinear(node: ExpressionNode): ComplexLinearForm = when (node) {
    is NumberLiteral -> ComplexLinearForm(emptyMap(), ComplexRational(node.value, Rational.ZERO))
    is Constant -> when {
        node.name.equals("i", ignoreCase = true) -> ComplexLinearForm(emptyMap(), ComplexRational.I)
        FunctionRegistry.isConstant(node.name) ->
            throw UnsupportedOperation(
                EngineStrings.t(
                    "Константа ${node.name} в символьном уравнении с i не поддерживается",
                    "Constant ${node.name} is not supported in a symbolic equation with i"
                ),
                node.sourceRange
            )
        else -> ComplexLinearForm(mapOf(node.name.lowercase() to ComplexRational.ONE), ComplexRational.ZERO)
    }
    is GroupExpression -> toComplexLinear(node.expression)
    is UnaryExpression -> when (node.operator) {
        UnaryOperator.PLUS -> toComplexLinear(node.operand)
        UnaryOperator.MINUS -> -toComplexLinear(node.operand)
        UnaryOperator.SQUARE_ROOT -> throw UnsupportedOperation(
            EngineStrings.t("Радикалы в комплексном линейном уравнении", "Radicals in a complex linear equation are not supported"),
            node.sourceRange
        )
    }
    is BinaryExpression -> {
        val l = toComplexLinear(node.left)
        val r = toComplexLinear(node.right)
        when (node.operator) {
            BinaryOperator.ADD -> l + r
            BinaryOperator.SUBTRACT -> l - r
            BinaryOperator.MULTIPLY -> when {
                l.isConstant -> r.scale(l.constant)
                r.isConstant -> l.scale(r.constant)
                else -> throw UnsupportedOperation(
                    EngineStrings.t("Нелинейное произведение переменных в уравнении с i", "Nonlinear product of variables in an equation with i"),
                    node.sourceRange
                )
            }
            BinaryOperator.DIVIDE -> {
                if (!r.isConstant || r.constant == ComplexRational.ZERO) {
                    throw UnsupportedOperation(
                        EngineStrings.t("Деление на переменную в уравнении с i не поддерживается", "Division by a variable in an equation with i is not supported"),
                        node.sourceRange
                    )
                }
                l.divide(r.constant)
            }
            BinaryOperator.POWER -> {
                if (!l.isConstant || !r.isConstant || r.constant.im != Rational.ZERO || !r.constant.re.isInteger()) {
                    throw UnsupportedOperation(
                        EngineStrings.t("Нелинейная степень в уравнении с i", "Nonlinear power in an equation with i"),
                        node.sourceRange
                    )
                }
                ComplexLinearForm(emptyMap(), l.constant.pow(r.constant.re.numerator.toInt()))
            }
        }
    }
    else -> throw UnsupportedOperation(EngineStrings.t("Операция в уравнении с i не поддерживается", "Operation in an equation with i is not supported"))
}

internal fun EquationSolver.canValidateComplexEquation(parsed: ParsedEquation, variableHint: String?): Boolean {
    val linearOk = runCatching {
        val l = toComplexLinear(parsed.left)
        val r = toComplexLinear(parsed.right)
        val diff = l - r
        val vars = orderedVariables(diff.coeffs.keys)
        vars.isNotEmpty() && (variableHint == null || variableHint.lowercase() in vars)
    }.getOrDefault(false)
    if (linearOk) return true
    return solveDirectComplexIsolation(parsed.original, parsed.left, parsed.right, variableHint) != null
}

internal fun EquationSolver.trySolveComplexEquation(
    source: String,
    left: ExpressionNode,
    right: ExpressionNode,
    preferredHint: String?
): EquationSolveResult? {
    val linearAttempt = runCatching {
        val diff = toComplexLinear(left) - toComplexLinear(right)
        val vars = orderedVariables(diff.coeffs.keys)
        if (vars.isEmpty()) {
            return EquationSolveResult(
                original = source,
                variable = preferredHint,
                normalizedPolynomial = null,
                solutions = if (diff.constant == ComplexRational.ZERO) {
                    EquationSolutionSet.InfiniteSolutions(preferredHint)
                } else {
                    EquationSolutionSet.NoSolutions
                }
            )
        }
        val target = preferredHint ?: vars.first()
        val cTarget = diff.coeffs[target] ?: return null
        val summary = formatComplexLinearEquation(target, diff, cTarget, vars)
        val alternates = linkedMapOf<String, String>()
        for (altVar in vars) {
            if (altVar == target) continue
            val cAlt = diff.coeffs[altVar] ?: continue
            alternates[altVar] = formatComplexLinearEquation(altVar, diff, cAlt, vars)
        }
        EquationSolveResult(
            original = source,
            variable = target,
            normalizedPolynomial = null,
            solutions = EquationSolutionSet.Roots(
                variable = target,
                roots = emptyList(),
                formattedSummary = summary
            ),
            availableVariables = vars,
            alternateVariableSolutions = alternates
        )
    }.getOrNull()
    if (linearAttempt != null) return linearAttempt

    return solveDirectComplexIsolation(source, left, right, preferredHint)
}

private fun EquationSolver.solveDirectComplexIsolation(
    source: String,
    left: ExpressionNode,
    right: ExpressionNode,
    preferredHint: String?
): EquationSolveResult? {
    val lUnwrapped = unwrapGroup(left)
    val rUnwrapped = unwrapGroup(right)
    val (varSide, exprSide) = when {
        lUnwrapped is Constant && !FunctionRegistry.isConstant(lUnwrapped.name) && collectVariables(rUnwrapped).isEmpty() ->
            lUnwrapped.name.lowercase() to rUnwrapped
        rUnwrapped is Constant && !FunctionRegistry.isConstant(rUnwrapped.name) && collectVariables(lUnwrapped).isEmpty() ->
            rUnwrapped.name.lowercase() to lUnwrapped
        else -> return null
    }
    if (preferredHint != null && preferredHint != varSide) return null
    val eval = ComplexExpressionEngine.evaluate(exprSide, AngleMode.RAD)
    val valueText = when (eval) {
        is MathResult.ComplexResult -> eval.algebraic
        is MathResult.ExactScalar -> eval.value
        is MathResult.ApproximateScalar -> eval.formatted
        else -> return null
    }
    return EquationSolveResult(
        original = source,
        variable = varSide,
        normalizedPolynomial = null,
        solutions = EquationSolutionSet.Roots(
            variable = varSide,
            roots = emptyList(),
            formattedSummary = "$varSide = $valueText"
        ),
        availableVariables = listOf(varSide)
    )
}

private fun EquationSolver.formatComplexLinearEquation(
    target: String,
    diff: ComplexLinearForm,
    targetCoeff: ComplexRational,
    orderedVars: List<String>
): String {
    val parts = mutableListOf<Pair<Boolean, String>>()
    for (v in orderedVars) {
        if (v == target) continue
        val raw = diff.coeffs[v] ?: continue
        val k = (-raw) / targetCoeff
        if (k == ComplexRational.ZERO) continue
        parts += formatComplexCoeffTerm(k, v)
    }
    val constVal = (-diff.constant) / targetCoeff
    if (constVal != ComplexRational.ZERO || parts.isEmpty()) {
        val constText = constVal.format()
        if (parts.isEmpty()) {
            return "$target = $constText"
        }
        if (constVal.re.numerator.signum() < 0 && constVal.im == Rational.ZERO) {
            parts += true to constVal.re.abs().toString()
        } else if (constVal.re == Rational.ZERO && constVal.im.numerator.signum() < 0) {
            parts += true to (-constVal).format()
        } else {
            parts += false to constText
        }
    }
    val rhs = buildString {
        parts.forEachIndexed { idx, (isNeg, body) ->
            when {
                idx == 0 && isNeg -> append("−").append(body)
                idx == 0 -> append(body)
                isNeg -> append(" − ").append(body)
                else -> append(" + ").append(body)
            }
        }
    }
    return "$target = $rhs"
}

private fun EquationSolver.formatComplexCoeffTerm(k: ComplexRational, varName: String): Pair<Boolean, String> {
    if (k.im == Rational.ZERO) {
        val neg = k.re.numerator.signum() < 0
        val absR = k.re.abs()
        val text = when {
            absR == Rational.ONE -> varName
            !absR.isInteger() -> "$absR·$varName"
            else -> "$absR$varName"
        }
        return neg to text
    }
    if (k.re == Rational.ZERO) {
        val neg = k.im.numerator.signum() < 0
        val absIm = k.im.abs()
        val text = when {
            absIm == Rational.ONE -> "i$varName"
            !absIm.isInteger() -> "($absIm)i·$varName"
            else -> "${absIm}i$varName"
        }
        return neg to text
    }
    return false to "(${k.format()})$varName"
}

internal fun EquationSolver.fmtRat(r: Rational): String = r.toString().replace('-', '−')

internal fun EquationSolver.fmtRatParen(r: Rational): String {
    val text = fmtRat(r)
    return if (r.numerator.signum() < 0 || !r.isInteger()) "($text)" else text
}

