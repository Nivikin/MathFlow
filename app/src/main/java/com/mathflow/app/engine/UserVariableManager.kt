package com.mathflow.app.engine

data class UserVariable(
    val name: String,
    val expression: String,
    val displayValue: String,
    val isComplex: Boolean = false
)

sealed interface UserVariableEvaluation {
    data class Valid(
        val displayValue: String,
        val isComplex: Boolean
    ) : UserVariableEvaluation

    data class Invalid(val message: String) : UserVariableEvaluation
}

object UserVariableManager {
    private const val MAX_EXPANSION_DEPTH = 16
    private val NAME_REGEX = Regex("^[A-Za-z][A-Za-z0-9_]{0,11}$")
    private val RESERVED_LOWERCASE = setOf(
        "i", "e", "pi", "ans", "inf", "infinity", "nan", "true", "false"
    )
    private val zeroRange = SourceRange(0, 0)

    fun isValidVariableName(rawName: String, allowUppercaseI: Boolean = false): Boolean {
        val name = rawName.trim()
        if (!NAME_REGEX.matches(name)) return false
        if (name.endsWith('_') || "__" in name) return false
        if (allowUppercaseI && name == "I") return true
        val lower = name.lowercase()
        if (lower in RESERVED_LOWERCASE) return false
        if (FunctionRegistry.isFunction(lower)) return false
        return true
    }

    fun overridesPhysicalConstant(name: String): PhysicalConstantSpec? {
        val trimmed = name.trim()
        val spec = PhysicalConstants.find(trimmed) ?: return null
        if (spec.caseSensitive && spec.symbol != trimmed) return null
        return spec
    }

    fun resolve(variables: Map<String, UserVariable>, name: String): UserVariable? {
        variables[name]?.let { return it }
        // Preserve strict case distinction between physical constants 'g'/'G' and imaginary 'i' vs variable 'I'.
        if (name == "g" || name == "G" || name == "i" || name == "I") {
            return variables[name]
        }
        return variables.values.firstOrNull { candidate ->
            candidate.name.equals(name, ignoreCase = true)
        }
    }

    fun containsVariable(variables: Map<String, UserVariable>, name: String): Boolean =
        resolve(variables, name) != null

    fun parseAssignmentCandidate(source: String, allowUppercaseI: Boolean = false): Pair<String, String>? {
        val text = source.trim()
        if (text.isEmpty() || '\n' in text) return null
        var depth = 0
        var eqIdx = -1
        for (i in text.indices) {
            when (val ch = text[i]) {
                '(' -> depth++
                ')' -> depth--
                '<', '>', '≤', '≥' -> if (depth == 0) return null
                '=' -> if (depth == 0) {
                    if (eqIdx >= 0) return null
                    val prev = text.getOrNull(i - 1)
                    if (prev == '<' || prev == '>') return null
                    eqIdx = i
                }
            }
            if (depth < 0) return null
        }
        if (depth != 0 || eqIdx <= 0) return null
        val lhs = text.substring(0, eqIdx).trim()
        val rhs = text.substring(eqIdx + 1).trim()
        if (rhs.isEmpty() || !isValidVariableName(lhs, allowUppercaseI)) return null
        return lhs to rhs
    }

    fun usesComplexSemantics(
        node: ExpressionNode,
        variables: Map<String, UserVariable>,
        visited: MutableSet<String> = hashSetOf(),
        boundVars: Set<String> = emptySet()
    ): Boolean {
        if (variables.isEmpty() && boundVars.isEmpty()) return ComplexExpressionEngine.usesComplexSemantics(node)
        return when (node) {
            is Constant -> {
                if (node.name.lowercase() in boundVars) return false
                if (node.name == "i") return true
                val resolved = resolve(variables, node.name) ?: return false
                val key = resolved.name.lowercase()
                if (!visited.add(key)) return false
                val isComplex = resolved.isComplex || runCatching {
                    val parsed = ExpressionParser(resolved.expression, variables.keys).parse()
                    usesComplexSemantics(parsed, variables, visited, emptySet())
                }.getOrDefault(false)
                visited.remove(key)
                isComplex
            }
            is GroupExpression -> usesComplexSemantics(node.expression, variables, visited, boundVars)
            is UnaryExpression -> usesComplexSemantics(node.operand, variables, visited, boundVars)
            is PostfixExpression -> usesComplexSemantics(node.operand, variables, visited, boundVars)
            is BinaryExpression ->
                usesComplexSemantics(node.left, variables, visited, boundVars) ||
                    usesComplexSemantics(node.right, variables, visited, boundVars)
            is FunctionCall -> {
                if (node.name in CALCULUS_BINDING_CALLS && node.arguments.size >= 2) {
                    val varArg = unwrapGroupNode(node.arguments[1]) as? Constant
                    val nextBound = if (varArg != null && !FunctionRegistry.isConstant(varArg.name)) {
                        boundVars + varArg.name.lowercase()
                    } else boundVars
                    usesComplexSemantics(node.arguments[0], variables, visited, nextBound) ||
                        node.arguments.drop(2).any { usesComplexSemantics(it, variables, visited, boundVars) }
                } else {
                    node.name in setOf("conj", "arg") ||
                        node.arguments.any { usesComplexSemantics(it, variables, visited, boundVars) }
                }
            }
            is NumberLiteral -> false
        }
    }

    fun expandTree(
        node: ExpressionNode,
        variables: Map<String, UserVariable>,
        boundVars: Set<String> = emptySet(),
        stack: MutableSet<String> = linkedSetOf(),
        depth: Int = 0
    ): ExpressionNode {
        if (variables.isEmpty()) return node
        if (depth > MAX_EXPANSION_DEPTH) {
            throw DomainError(EngineStrings.t("Слишком глубокая вложенность переменных", "Variable nesting is too deep"), node.sourceRange)
        }
        return when (node) {
            is NumberLiteral -> node
            is Constant -> {
                val lower = node.name.lowercase()
                if (lower in boundVars) return node
                val variable = resolve(variables, node.name) ?: return node
                val cycleKey = variable.name.lowercase()
                if (cycleKey in stack) {
                    throw DomainError(EngineStrings.t("Циклическая ссылка в переменной «${variable.name}»", "Circular reference in variable \"${variable.name}\""), node.sourceRange)
                }
                stack.add(cycleKey)
                val expanded = try {
                    val parsed = ExpressionParser(variable.expression, variables.keys).parse()
                    expandTree(parsed, variables, emptySet(), stack, depth + 1)
                } finally {
                    stack.remove(cycleKey)
                }
                GroupExpression(expanded, node.sourceRange)
            }
            is GroupExpression -> GroupExpression(
                expandTree(node.expression, variables, boundVars, stack, depth),
                node.sourceRange
            )
            is UnaryExpression -> node.copy(
                operand = expandTree(node.operand, variables, boundVars, stack, depth)
            )
            is PostfixExpression -> node.copy(
                operand = expandTree(node.operand, variables, boundVars, stack, depth)
            )
            is BinaryExpression -> node.copy(
                left = expandTree(node.left, variables, boundVars, stack, depth),
                right = expandTree(node.right, variables, boundVars, stack, depth)
            )
            is FunctionCall -> {
                if (node.name in CALCULUS_BINDING_CALLS && node.arguments.size >= 2) {
                    val varArg = unwrapGroupNode(node.arguments[1]) as? Constant
                    val nextBound = if (varArg != null && !FunctionRegistry.isConstant(varArg.name)) {
                        boundVars + varArg.name.lowercase()
                    } else boundVars
                    val mappedArgs = node.arguments.mapIndexed { idx, arg ->
                        when {
                            idx == 0 -> expandTree(arg, variables, nextBound, stack, depth)
                            idx == 1 -> arg
                            node.name == "limit" && idx == 3 -> arg
                            else -> expandTree(arg, variables, boundVars, stack, depth)
                        }
                    }
                    node.copy(arguments = mappedArgs)
                } else {
                    node.copy(arguments = node.arguments.map {
                        expandTree(it, variables, boundVars, stack, depth)
                    })
                }
            }
        }
    }

    private val CALCULUS_BINDING_CALLS = setOf("diff", "diffn", "int", "defint", "limit", "sum", "prod")

    fun evaluateDefinition(
        name: String,
        expression: String,
        existingVariables: Map<String, UserVariable>,
        angleMode: AngleMode = AngleMode.DEG,
        precision: Int = 8,
        lastAnswer: String? = null,
        allowUppercaseI: Boolean = false
    ): UserVariableEvaluation {
        val cleanName = name.trim()
        if (!isValidVariableName(cleanName, allowUppercaseI)) {
            return UserVariableEvaluation.Invalid(
                EngineStrings.t(
                    "Недопустимое имя: используйте буквы, цифры и _, без зарезервированных слов",
                    "Invalid name: use letters, digits, and _, avoiding reserved words"
                )
            )
        }
        val cleanExpr = expression.trim()
        if (cleanExpr.isEmpty()) {
            return UserVariableEvaluation.Invalid(EngineStrings.t("Введите число или выражение", "Enter a number or expression"))
        }
        val withoutSelf = existingVariables.filterKeys { key ->
            if (cleanName == "I" || cleanName == "i") key != cleanName
            else !key.equals(cleanName, ignoreCase = true)
        }
        val tree = try {
            ExpressionParser(cleanExpr, withoutSelf.keys).parse()
        } catch (error: MathEngineError) {
            return UserVariableEvaluation.Invalid(error.message ?: EngineStrings.t("Проверьте синтаксис", "Check the syntax"))
        }
        if (firstSelfReference(tree, cleanName) != null) {
            return UserVariableEvaluation.Invalid(EngineStrings.t("Переменная «$cleanName» не может ссылаться сама на себя", "Variable \"$cleanName\" cannot reference itself"))
        }
        val validation = ExpressionValidator.validatePlan(
            source = cleanExpr,
            mode = ValidationMode.NUMERIC,
            checkNumericDomain = false,
            hasAns = lastAnswer != null,
            userVariables = withoutSelf
        )
        if (!validation.validation.canEvaluate) {
            return UserVariableEvaluation.Invalid(validation.validation.message ?: EngineStrings.t("Проверьте выражение", "Check the expression"))
        }
        val result = NumericExpressionEngine.evaluate(
            NumericRequest(
                expression = cleanExpr,
                angleMode = angleMode,
                precision = precision,
                lastAnswer = lastAnswer,
                variables = withoutSelf
            )
        )
        return when (result) {
            is MathResult.ExactScalar -> UserVariableEvaluation.Valid(result.value, isComplex = false)
            is MathResult.ApproximateScalar -> UserVariableEvaluation.Valid(
                displayValue = result.exactDisplay ?: result.formatted,
                isComplex = false
            )
            is MathResult.ComplexResult -> UserVariableEvaluation.Valid(
                displayValue = result.algebraic,
                isComplex = true
            )
            is MathResult.Failure -> UserVariableEvaluation.Invalid(result.message)
            is MathResult.Undefined -> UserVariableEvaluation.Invalid(result.reason)
            is MathResult.Unsupported -> UserVariableEvaluation.Invalid(result.reason)
            else -> UserVariableEvaluation.Invalid(EngineStrings.t("Поддерживаются числовые и комплексные значения", "Numeric and complex values are supported"))
        }
    }

    private fun firstSelfReference(node: ExpressionNode, targetName: String): String? = when (node) {
        is Constant -> node.name.takeIf { it.equals(targetName, ignoreCase = true) }
        is GroupExpression -> firstSelfReference(node.expression, targetName)
        is UnaryExpression -> firstSelfReference(node.operand, targetName)
        is PostfixExpression -> firstSelfReference(node.operand, targetName)
        is BinaryExpression -> firstSelfReference(node.left, targetName) ?: firstSelfReference(node.right, targetName)
        is FunctionCall -> node.arguments.firstNotNullOfOrNull { firstSelfReference(it, targetName) }
        is NumberLiteral -> null
    }

    private fun unwrapGroupNode(node: ExpressionNode): ExpressionNode =
        if (node is GroupExpression) unwrapGroupNode(node.expression) else node
}
