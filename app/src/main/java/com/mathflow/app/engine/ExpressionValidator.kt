package com.mathflow.app.engine

/** Editing-aware validation shared by numeric and symbolic calculator modes. */
enum class ValidationMode { NUMERIC, ALGEBRA }

enum class ExpressionStatus {
    EMPTY, EDITING, INCOMPLETE, VALID_EXPRESSION, VALID_SYMBOLIC, VALID_EQUATION,
    VALID_INEQUALITY, VALID_SYSTEM, INVALID_SYNTAX, UNSUPPORTED, DOMAIN_ERROR, COMPUTING, SUCCESS
}

data class ExpressionValidation(
    val status: ExpressionStatus,
    val message: String? = null,
    val normalized: String? = null,
    val errorRange: SourceRange? = null
) {
    val canEvaluate: Boolean get() = status in setOf(
        ExpressionStatus.VALID_EXPRESSION,
        ExpressionStatus.VALID_SYMBOLIC,
        ExpressionStatus.VALID_EQUATION,
        ExpressionStatus.VALID_INEQUALITY,
        ExpressionStatus.VALID_SYSTEM
    )
}

data class ValidatedPlan(
    val validation: ExpressionValidation,
    val expressionTree: ExpressionNode? = null,
    val leftPolynomial: Polynomial? = null,
    val rightPolynomial: Polynomial? = null
)

object ExpressionValidator {
    private val functionCall by lazy(LazyThreadSafetyMode.NONE) { Regex("([\\p{L}π][\\p{L}\\p{N}π]*)\\s*\\(") }
    private val trailingOperator by lazy(LazyThreadSafetyMode.NONE) { Regex("[+−\\-*/÷×^√]\\s*$") }
    private val trailingDecimalOnly by lazy(LazyThreadSafetyMode.NONE) { Regex("(^|[^0-9])[.,]\\s*$") }

    fun validate(
        source: String,
        mode: ValidationMode = ValidationMode.NUMERIC,
        checkNumericDomain: Boolean = true,
        hasAns: Boolean = true,
        userVariables: Map<String, UserVariable> = emptyMap(),
        implicitMultHigherPrecedence: Boolean = false
    ): ExpressionValidation = validatePlan(source, mode, checkNumericDomain, hasAns, userVariables, implicitMultHigherPrecedence).validation

    fun validatePlan(
        source: String,
        mode: ValidationMode = ValidationMode.NUMERIC,
        checkNumericDomain: Boolean = true,
        hasAns: Boolean = true,
        userVariables: Map<String, UserVariable> = emptyMap(),
        implicitMultHigherPrecedence: Boolean = false
    ): ValidatedPlan {
        val text = source.trim()
        if (text.isEmpty()) return ValidatedPlan(ExpressionValidation(ExpressionStatus.EMPTY))
        if (text.length > ExpressionTokenizer.MAX_SOURCE_LENGTH) {
            return ValidatedPlan(ExpressionValidation(ExpressionStatus.UNSUPPORTED, EngineStrings.t("Выражение слишком длинное", "Expression is too long")))
        }
        if (text.contains('\n')) {
            if (mode == ValidationMode.NUMERIC) {
                return ValidatedPlan(ExpressionValidation(ExpressionStatus.UNSUPPORTED, EngineStrings.t("Системы уравнений доступны в режиме «Алгебра»", "Systems of equations are available in Algebra mode")))
            }
            val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
            if (lines.size < 2) {
                return ValidatedPlan(ExpressionValidation(ExpressionStatus.INCOMPLETE, EngineStrings.t("Продолжите ввод", "Continue typing")))
            }
            if (lines.size > 6) {
                return ValidatedPlan(ExpressionValidation(ExpressionStatus.UNSUPPORTED, EngineStrings.t("Поддерживаются системы до 6×6", "Systems up to 6×6 are supported")))
            }
            for (line in lines) {
                val b = parenthesisBalance(line)
                if (b < 0) return ValidatedPlan(ExpressionValidation(ExpressionStatus.INVALID_SYNTAX, EngineStrings.t("Лишняя закрывающая скобка", "Extra closing parenthesis")))
                if (b > 0 || trailingOperator.containsMatchIn(line) || trailingDecimalOnly.containsMatchIn(line) || line.endsWith("=")) {
                    return ValidatedPlan(ExpressionValidation(ExpressionStatus.INCOMPLETE, EngineStrings.t("Продолжите ввод", "Continue typing")))
                }
                if (line.count { it == '=' } != 1) {
                    return ValidatedPlan(ExpressionValidation(ExpressionStatus.INCOMPLETE, EngineStrings.t("Каждая строка системы должна содержать =", "Each line of a system must contain =")))
                }
            }
            return try {
                if (LinearSystemSolver.canValidate(lines)) {
                    ValidatedPlan(ExpressionValidation(ExpressionStatus.VALID_SYSTEM))
                } else {
                    LinearSystemSolver.solveEquations(lines)
                    ValidatedPlan(ExpressionValidation(ExpressionStatus.VALID_SYSTEM))
                }
            } catch (error: UnsupportedOperation) {
                ValidatedPlan(ExpressionValidation(ExpressionStatus.UNSUPPORTED, error.message ?: EngineStrings.t("Система не поддерживается", "System is not supported")))
            } catch (error: MathEngineError) {
                ValidatedPlan(ExpressionValidation(ExpressionStatus.INVALID_SYNTAX, error.message ?: EngineStrings.t("Проверьте систему", "Check the system")))
            }
        }
        if (hasTopLevelSeparator(text)) {
            return ValidatedPlan(ExpressionValidation(ExpressionStatus.UNSUPPORTED, EngineStrings.t("Системы уравнений вводятся построчно", "Enter systems of equations one per line")))
        }
        if (text.contains("**+") || text.contains("**−") || text.contains("**-")) {
            return ValidatedPlan(ExpressionValidation(ExpressionStatus.INVALID_SYNTAX, EngineStrings.t("Проверьте оператор", "Check the operator")))
        }

        val equalCount = text.count { it == '=' }
        if (equalCount > 1) {
            val secondEq = text.indexOf('=', text.indexOf('=') + 1).coerceAtLeast(0)
            return ValidatedPlan(
                ExpressionValidation(
                    ExpressionStatus.INVALID_SYNTAX,
                    EngineStrings.t("В уравнении должен быть один знак =", "An equation must contain only one = sign"),
                    errorRange = SourceRange(secondEq, (secondEq + 1).coerceAtMost(text.length))
                )
            )
        }
        val balance = parenthesisBalance(text)
        if (balance < 0) {
            val badIdx = firstUnmatchedCloseParenIndex(text)
            val range = badIdx?.let { SourceRange(it, (it + 1).coerceAtMost(text.length)) }
            return ValidatedPlan(ExpressionValidation(ExpressionStatus.INVALID_SYNTAX, EngineStrings.t("Лишняя закрывающая скобка", "Extra closing parenthesis"), errorRange = range))
        }
        if (balance > 0) return ValidatedPlan(ExpressionValidation(ExpressionStatus.INCOMPLETE, EngineStrings.t("Продолжите ввод", "Continue typing")))
        if (trailingOperator.containsMatchIn(text) || trailingDecimalOnly.containsMatchIn(text) ||
            text.endsWith("=") || text.endsWith("<") || text.endsWith(">") || text.endsWith("≤") || text.endsWith("≥")
        ) {
            return ValidatedPlan(ExpressionValidation(ExpressionStatus.INCOMPLETE, EngineStrings.t("Продолжите ввод", "Continue typing")))
        }
        if (hasUnknownFunction(text)) return ValidatedPlan(ExpressionValidation(ExpressionStatus.UNSUPPORTED, EngineStrings.t("Неизвестная функция", "Unknown function")))

        val hasInequality = text.any { it in setOf('<', '>', '≤', '≥') }
        if (hasInequality) {
            if (equalCount > 0 && !text.contains("<=") && !text.contains(">=")) {
                return ValidatedPlan(ExpressionValidation(ExpressionStatus.INVALID_SYNTAX, EngineStrings.t("Проверьте знак сравнения", "Check the comparison operator")))
            }
            if (mode == ValidationMode.NUMERIC) {
                return ValidatedPlan(ExpressionValidation(ExpressionStatus.UNSUPPORTED, EngineStrings.t("Переключитесь в режим «Алгебра»", "Switch to Algebra mode")))
            }
            return try {
                if (InequalitySolver.canValidate(text)) {
                    ValidatedPlan(ExpressionValidation(ExpressionStatus.VALID_INEQUALITY))
                } else {
                    InequalitySolver.solve(text)
                    ValidatedPlan(ExpressionValidation(ExpressionStatus.VALID_INEQUALITY))
                }
            } catch (error: UnsupportedOperation) {
                ValidatedPlan(ExpressionValidation(ExpressionStatus.UNSUPPORTED, error.message ?: EngineStrings.t("Эта операция пока не поддерживается", "This operation is not supported yet")))
            } catch (error: DivisionByZero) {
                ValidatedPlan(ExpressionValidation(ExpressionStatus.DOMAIN_ERROR, EngineStrings.t("На ноль делить нельзя", "Cannot divide by zero")))
            } catch (error: MathEngineError) {
                ValidatedPlan(ExpressionValidation(ExpressionStatus.INVALID_SYNTAX, error.message ?: EngineStrings.t("Проверьте неравенство", "Check the inequality")))
            }
        }

        return try {
            if (equalCount == 1) {
                if (mode == ValidationMode.NUMERIC) {
                    val assignment = UserVariableManager.parseAssignmentCandidate(text)
                    if (assignment != null) {
                        val (assignVar, rhsText) = assignment
                        val rhsPlan = validatePlan(
                            source = rhsText,
                            mode = ValidationMode.NUMERIC,
                            checkNumericDomain = false,
                            hasAns = hasAns,
                            userVariables = userVariables.filterKeys { !it.equals(assignVar, ignoreCase = true) }
                        )
                        if (rhsPlan.validation.canEvaluate) {
                            return ValidatedPlan(
                                validation = ExpressionValidation(ExpressionStatus.VALID_EXPRESSION),
                                expressionTree = rhsPlan.expressionTree
                            )
                        }
                        if (rhsPlan.validation.status == ExpressionStatus.INCOMPLETE) {
                            return ValidatedPlan(rhsPlan.validation)
                        }
                    }
                    return ValidatedPlan(ExpressionValidation(ExpressionStatus.UNSUPPORTED, EngineStrings.t("Переключитесь в режим «Алгебра»", "Switch to Algebra mode")))
                }
                val parsed = EquationParser.parse(text)
                val variables = collectVariables(parsed.left) + collectVariables(parsed.right)
                val variable = variables.singleOrNull()
                val left = runCatching { Polynomial.fromAst(parsed.left) }.getOrNull()
                val right = runCatching { Polynomial.fromAst(parsed.right) }.getOrNull()
                if (left != null && right != null) {
                    val normalized = left - right
                    if (variables.size > 1) {
                        if (!EquationSolver.canValidateAsEquation(parsed, null)) {
                            return ValidatedPlan(ExpressionValidation(ExpressionStatus.UNSUPPORTED, EngineStrings.t("Степень уравнения слишком велика для символьного решения", "Equation degree is too high for symbolic solving")))
                        }
                    } else if (normalized.degree > 8) {
                        return ValidatedPlan(ExpressionValidation(ExpressionStatus.UNSUPPORTED, EngineStrings.t("Степень уравнения превышает допустимый предел", "Equation degree exceeds the supported limit")))
                    }
                    ValidatedPlan(
                        validation = ExpressionValidation(ExpressionStatus.VALID_EQUATION, normalized = "$normalized = 0"),
                        leftPolynomial = left,
                        rightPolynomial = right
                    )
                } else if (EquationSolver.canValidateAsEquation(parsed, variable)) {
                    ValidatedPlan(validation = ExpressionValidation(ExpressionStatus.VALID_EQUATION))
                } else {
                    // Preserve explicit error mapping for x/x=1 and unsupported equations
                    Polynomial.fromAst(parsed.left)
                    Polynomial.fromAst(parsed.right)
                    ValidatedPlan(ExpressionValidation(ExpressionStatus.UNSUPPORTED, EngineStrings.t("Эта операция пока не поддерживается", "This operation is not supported yet")))
                }
            } else {
                val tree = ExpressionParser(text, userVariables.keys, implicitMultHigherPrecedence).parse()
                val functionIssue = functionSupportIssue(tree, mode)
                if (functionIssue != null) return ValidatedPlan(ExpressionValidation(ExpressionStatus.UNSUPPORTED, functionIssue))
                if (mode == ValidationMode.NUMERIC) {
                    val identifier = firstVariable(tree, boundVars = emptySet(), userVariables = userVariables)
                    if (identifier != null) {
                        return ValidatedPlan(
                            ExpressionValidation(ExpressionStatus.UNSUPPORTED, EngineStrings.t("Переменная «$identifier» доступна в режиме «Алгебра»", "Variable \"$identifier\" is available in Algebra mode"))
                        )
                    }
                    if (!hasAns && containsAns(tree)) {
                        return ValidatedPlan(
                            ExpressionValidation(ExpressionStatus.DOMAIN_ERROR, EngineStrings.t("Нет предыдущего результата Ans", "No previous Ans result"))
                        )
                    }
                    if (!checkNumericDomain) {
                        return ValidatedPlan(ExpressionValidation(ExpressionStatus.VALID_EXPRESSION), expressionTree = tree)
                    }
                    if (UserVariableManager.usesComplexSemantics(tree, userVariables) ||
                        MatrixExpressionEngine.usesMatrixSemantics(tree) ||
                        VectorEngine.usesVectorSemantics(tree) ||
                        isCalculusCallTree(tree)
                    ) {
                        return ValidatedPlan(ExpressionValidation(ExpressionStatus.VALID_EXPRESSION), expressionTree = tree)
                    }
                    when (val result = NumericExpressionEngine.evaluateTree(
                        tree,
                        NumericRequest(
                            text,
                            variables = userVariables,
                            implicitMultHigherPrecedence = implicitMultHigherPrecedence
                        )
                    )) {
                        is MathResult.Failure -> {
                            val validation = if (isDomainFailure(result.message)) {
                                ExpressionValidation(ExpressionStatus.DOMAIN_ERROR, result.message, errorRange = result.sourceRange)
                            } else ExpressionValidation(ExpressionStatus.VALID_EXPRESSION)
                            ValidatedPlan(validation, expressionTree = tree)
                        }
                        is MathResult.Undefined -> ValidatedPlan(ExpressionValidation(ExpressionStatus.DOMAIN_ERROR, result.reason))
                        is MathResult.Unsupported -> ValidatedPlan(ExpressionValidation(ExpressionStatus.UNSUPPORTED, EngineStrings.t("Эта операция пока не поддерживается", "This operation is not supported yet")))
                        else -> ValidatedPlan(ExpressionValidation(ExpressionStatus.VALID_EXPRESSION), expressionTree = tree)
                    }
                } else {
                    ValidatedPlan(ExpressionValidation(ExpressionStatus.VALID_SYMBOLIC), expressionTree = tree)
                }
            }
        } catch (error: UnsupportedOperation) {
            ValidatedPlan(ExpressionValidation(ExpressionStatus.UNSUPPORTED, error.message ?: EngineStrings.t("Эта операция пока не поддерживается", "This operation is not supported yet"), errorRange = error.sourceRange))
        } catch (error: DivisionByZero) {
            ValidatedPlan(ExpressionValidation(ExpressionStatus.DOMAIN_ERROR, EngineStrings.t("На ноль делить нельзя", "Cannot divide by zero"), errorRange = error.sourceRange))
        } catch (error: NumericOverflow) {
            ValidatedPlan(ExpressionValidation(ExpressionStatus.DOMAIN_ERROR, error.message ?: EngineStrings.t("Число вне допустимого диапазона", "Number out of valid range"), errorRange = error.sourceRange))
        } catch (error: ExpressionTooComplex) {
            ValidatedPlan(ExpressionValidation(ExpressionStatus.UNSUPPORTED, error.message ?: EngineStrings.t("Слишком сложное выражение", "Expression is too complex"), errorRange = error.sourceRange))
        } catch (error: MathEngineError) {
            val validation = if (isIncompleteError(text, error)) {
                ExpressionValidation(ExpressionStatus.INCOMPLETE, EngineStrings.t("Продолжите ввод", "Continue typing"), errorRange = error.sourceRange)
            } else {
                ExpressionValidation(
                    ExpressionStatus.INVALID_SYNTAX,
                    error.message?.takeIf { it.isNotBlank() } ?: EngineStrings.t("Проверьте выражение", "Check the expression"),
                    errorRange = error.sourceRange
                )
            }
            ValidatedPlan(validation)
        } catch (_: IllegalArgumentException) {
            ValidatedPlan(ExpressionValidation(ExpressionStatus.INVALID_SYNTAX, EngineStrings.t("Проверьте выражение", "Check the expression")))
        }
    }

    private fun hasUnknownFunction(text: String): Boolean = functionCall.findAll(text).any { match ->
        val name = match.groupValues[1]
        FunctionRegistry.function(name) == null
    }

    private fun functionSupportIssue(node: ExpressionNode, mode: ValidationMode): String? {
        return when (node) {
            is FunctionCall -> {
                val spec = FunctionRegistry.function(node.name) ?: return EngineStrings.t("Неизвестная функция", "Unknown function")
                if (mode == ValidationMode.NUMERIC && !spec.supportedByNumericEngine) {
                    return EngineStrings.t("Функция «${spec.name}» пока не поддерживается", "Function \"${spec.name}\" is not supported yet")
                }
                val minimum = spec.arities.minOrNull() ?: 1
                if (node.arguments.size < minimum || (!spec.variadic && node.arguments.size !in spec.arities)) {
                    return EngineStrings.t("Проверьте количество аргументов", "Check the number of arguments")
                }
                node.arguments.firstNotNullOfOrNull { functionSupportIssue(it, mode) }
            }
            is UnaryExpression -> functionSupportIssue(node.operand, mode)
            is PostfixExpression -> functionSupportIssue(node.operand, mode)
            is BinaryExpression -> functionSupportIssue(node.left, mode) ?: functionSupportIssue(node.right, mode)
            is GroupExpression -> functionSupportIssue(node.expression, mode)
            else -> null
        }
    }

    fun containsFreeVariable(node: ExpressionNode, userVariables: Map<String, UserVariable> = emptyMap()): Boolean =
        firstVariable(node, boundVars = emptySet(), userVariables = userVariables) != null

    private fun firstVariable(
        node: ExpressionNode,
        boundVars: Set<String> = emptySet(),
        userVariables: Map<String, UserVariable> = emptyMap()
    ): String? {
        return when (node) {
        is Constant -> node.name.takeUnless {
            FunctionRegistry.isConstant(it) ||
                PhysicalConstants.isPhysicalConstant(it) ||
                UserVariableManager.containsVariable(userVariables, it) ||
                it.lowercase() in boundVars
        }
        is UnaryExpression -> firstVariable(node.operand, boundVars, userVariables)
        is PostfixExpression -> firstVariable(node.operand, boundVars, userVariables)
        is BinaryExpression -> firstVariable(node.left, boundVars, userVariables) ?: firstVariable(node.right, boundVars, userVariables)
        is FunctionCall -> {
            if (node.name in CALCULUS_CALL_NAMES && node.arguments.size >= 2) {
                val varArg = unwrapGroupNode(node.arguments[1]) as? Constant
                val nextBound = if (varArg != null && !FunctionRegistry.isConstant(varArg.name)) {
                    boundVars + varArg.name.lowercase()
                } else boundVars
                val bodyBound = firstVariable(node.arguments[0], nextBound, userVariables)
                if (bodyBound != null) return bodyBound
                node.arguments.drop(2).withIndex().firstNotNullOfOrNull { (idx, arg) ->
                    val argIndex = idx + 2
                    if (node.name == "limit" && argIndex == 3 && isLimitDirectionToken(arg)) {
                        null
                    } else {
                        firstVariable(arg, boundVars, userVariables)
                    }
                }
            } else {
                node.arguments.firstNotNullOfOrNull { firstVariable(it, boundVars, userVariables) }
            }
        }
        is GroupExpression -> firstVariable(node.expression, boundVars, userVariables)
        else -> null
        }
    }

    private fun isLimitDirectionToken(node: ExpressionNode): Boolean {
        val u = unwrapGroupNode(node) as? Constant ?: return false
        return u.name.lowercase() in setOf("left", "right", "both")
    }

    private fun unwrapGroupNode(node: ExpressionNode): ExpressionNode =
        if (node is GroupExpression) unwrapGroupNode(node.expression) else node

    private fun isCalculusCallTree(node: ExpressionNode): Boolean {
        val unwrapped = unwrapGroupNode(node)
        return unwrapped is FunctionCall && unwrapped.name in CALCULUS_CALL_NAMES
    }

    private val CALCULUS_CALL_NAMES = setOf("diff", "diffn", "int", "defint", "limit", "sum", "prod")

    private fun containsAns(node: ExpressionNode): Boolean = when (node) {
        is Constant -> node.name.equals("ans", ignoreCase = true)
        is UnaryExpression -> containsAns(node.operand)
        is PostfixExpression -> containsAns(node.operand)
        is BinaryExpression -> containsAns(node.left) || containsAns(node.right)
        is FunctionCall -> node.arguments.any(::containsAns)
        is GroupExpression -> containsAns(node.expression)
        else -> false
    }

    private fun collectVariables(node: ExpressionNode): Set<String> = when (node) {
        is Constant -> if (FunctionRegistry.isConstant(node.name)) emptySet() else setOf(node.name.lowercase())
        is UnaryExpression -> collectVariables(node.operand)
        is PostfixExpression -> collectVariables(node.operand)
        is BinaryExpression -> collectVariables(node.left) + collectVariables(node.right)
        is FunctionCall -> node.arguments.flatMapTo(linkedSetOf(), ::collectVariables)
        is GroupExpression -> collectVariables(node.expression)
        else -> emptySet()
    }

    internal fun parenthesisBalance(text: String): Int {
        var balance = 0
        var bracketBalance = 0
        for (char in text) when (char) {
            '(', '（' -> balance++
            ')', '）' -> if (--balance < 0) return -1
            '[' -> bracketBalance++
            ']' -> if (--bracketBalance < 0) return -1
        }
        return balance + bracketBalance
    }

    private fun firstUnmatchedCloseParenIndex(text: String): Int? {
        var balance = 0
        var bracketBalance = 0
        text.forEachIndexed { idx, char ->
            when (char) {
                '(', '（' -> balance++
                ')', '）' -> if (--balance < 0) return idx
                '[' -> bracketBalance++
                ']' -> if (--bracketBalance < 0) return idx
            }
        }
        return null
    }

    fun autoCloseParentheses(source: String): String {
        val trimmed = source.trim()
        if (trimmed.isEmpty()) return source
        val openStack = ArrayDeque<Char>()
        for (char in trimmed) {
            when (char) {
                '(', '（' -> openStack.addLast(')')
                '[' -> openStack.addLast(']')
                ')', '）' -> {
                    if (openStack.lastOrNull() == ')') openStack.removeLast() else return source
                }
                ']' -> {
                    if (openStack.lastOrNull() == ']') openStack.removeLast() else return source
                }
            }
        }
        if (openStack.isEmpty()) return source
        return buildString(trimmed.length + openStack.size) {
            append(trimmed)
            while (openStack.isNotEmpty()) append(openStack.removeLast())
        }
    }

    private fun hasTopLevelSeparator(text: String): Boolean {
        var depth = 0
        for (char in text) when (char) {
            '(', '（', '[' -> depth++
            ')', '）', ']' -> depth--
            ';' -> if (depth == 0) return true
        }
        return false
    }

    private fun isDomainFailure(message: String): Boolean = listOf(
        // Russian domain-error keywords
        "деление на ноль", "на ноль делить", "не определён", "не определена", "не определено",
        "не существует", "определён только для чисел больше", "нет вещественного корня",
        "должен быть больше", "должен быть от", "не сходится",
        "корень из отрицательного", "факториал определён только", "дробная степень отрицательного",
        "вырождена", "несовместимые размеры", "квадратной матрицы", "3d-векторов",
        "нулевого вектора", "размерности векторов", "не может быть пустой",
        // English domain-error keywords
        "division by zero", "divide by zero", "undefined", "not defined",
        "does not exist", "defined only for", "no real root",
        "must be greater", "must be >", "must be between", "must be in", "must satisfy",
        "must be ≥", "must be a positive", "must be a non-zero", "does not converge", "diverges",
        "root of a negative", "factorial is not defined", "factorial is defined only",
        "fractional power of a negative", "singular", "incompatible dimensions",
        "square matrix", "3d vectors", "zero vector", "vector dimensions", "cannot be empty"
    ).any { message.contains(it, ignoreCase = true) }

    private fun isIncompleteError(text: String, error: MathEngineError): Boolean {
        val msg = error.message.orEmpty()
        return text.endsWith('(') || text.endsWith('[') || text.endsWith(';') ||
            msg.contains("Не закрыта") || msg.contains("Unclosed", ignoreCase = true)
    }
}
