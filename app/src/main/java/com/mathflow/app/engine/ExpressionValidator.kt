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
    val normalized: String? = null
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
        hasAns: Boolean = true
    ): ExpressionValidation = validatePlan(source, mode, checkNumericDomain, hasAns).validation

    fun validatePlan(
        source: String,
        mode: ValidationMode = ValidationMode.NUMERIC,
        checkNumericDomain: Boolean = true,
        hasAns: Boolean = true
    ): ValidatedPlan {
        val text = source.trim()
        if (text.isEmpty()) return ValidatedPlan(ExpressionValidation(ExpressionStatus.EMPTY))
        if (text.length > ExpressionTokenizer.MAX_SOURCE_LENGTH) {
            return ValidatedPlan(ExpressionValidation(ExpressionStatus.UNSUPPORTED, "Выражение слишком длинное"))
        }
        if (text.contains('\n')) {
            if (mode == ValidationMode.NUMERIC) {
                return ValidatedPlan(ExpressionValidation(ExpressionStatus.UNSUPPORTED, "Системы уравнений доступны в режиме «Алгебра»"))
            }
            val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
            if (lines.size < 2) {
                return ValidatedPlan(ExpressionValidation(ExpressionStatus.INCOMPLETE, "Продолжите ввод"))
            }
            if (lines.size > 3) {
                return ValidatedPlan(ExpressionValidation(ExpressionStatus.UNSUPPORTED, "Поддерживаются системы 2×2 и 3×3"))
            }
            for (line in lines) {
                val b = parenthesisBalance(line)
                if (b < 0) return ValidatedPlan(ExpressionValidation(ExpressionStatus.INVALID_SYNTAX, "Лишняя закрывающая скобка"))
                if (b > 0 || trailingOperator.containsMatchIn(line) || trailingDecimalOnly.containsMatchIn(line) || line.endsWith("=")) {
                    return ValidatedPlan(ExpressionValidation(ExpressionStatus.INCOMPLETE, "Продолжите ввод"))
                }
                if (line.count { it == '=' } != 1) {
                    return ValidatedPlan(ExpressionValidation(ExpressionStatus.INCOMPLETE, "Каждая строка системы должна содержать ="))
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
                ValidatedPlan(ExpressionValidation(ExpressionStatus.UNSUPPORTED, error.message ?: "Система не поддерживается"))
            } catch (error: MathEngineError) {
                ValidatedPlan(ExpressionValidation(ExpressionStatus.INVALID_SYNTAX, error.message ?: "Проверьте систему"))
            }
        }
        if (hasTopLevelSeparator(text)) {
            return ValidatedPlan(ExpressionValidation(ExpressionStatus.UNSUPPORTED, "Системы уравнений вводятся построчно"))
        }
        if (text.contains("**+") || text.contains("**−") || text.contains("**-")) {
            return ValidatedPlan(ExpressionValidation(ExpressionStatus.INVALID_SYNTAX, "Проверьте оператор"))
        }

        val equalCount = text.count { it == '=' }
        if (equalCount > 1) return ValidatedPlan(ExpressionValidation(ExpressionStatus.INVALID_SYNTAX, "В уравнении должен быть один знак ="))
        val balance = parenthesisBalance(text)
        if (balance < 0) return ValidatedPlan(ExpressionValidation(ExpressionStatus.INVALID_SYNTAX, "Лишняя закрывающая скобка"))
        if (balance > 0) return ValidatedPlan(ExpressionValidation(ExpressionStatus.INCOMPLETE, "Продолжите ввод"))
        if (trailingOperator.containsMatchIn(text) || trailingDecimalOnly.containsMatchIn(text) ||
            text.endsWith("=") || text.endsWith("<") || text.endsWith(">") || text.endsWith("≤") || text.endsWith("≥")
        ) {
            return ValidatedPlan(ExpressionValidation(ExpressionStatus.INCOMPLETE, "Продолжите ввод"))
        }
        if (hasUnknownFunction(text)) return ValidatedPlan(ExpressionValidation(ExpressionStatus.UNSUPPORTED, "Неизвестная функция"))

        val hasInequality = text.any { it in setOf('<', '>', '≤', '≥') }
        if (hasInequality) {
            if (equalCount > 0 && !text.contains("<=") && !text.contains(">=")) {
                return ValidatedPlan(ExpressionValidation(ExpressionStatus.INVALID_SYNTAX, "Проверьте знак сравнения"))
            }
            if (mode == ValidationMode.NUMERIC) {
                return ValidatedPlan(ExpressionValidation(ExpressionStatus.UNSUPPORTED, "Переключитесь в режим «Алгебра»"))
            }
            return try {
                if (InequalitySolver.canValidate(text)) {
                    ValidatedPlan(ExpressionValidation(ExpressionStatus.VALID_INEQUALITY))
                } else {
                    InequalitySolver.solve(text)
                    ValidatedPlan(ExpressionValidation(ExpressionStatus.VALID_INEQUALITY))
                }
            } catch (error: UnsupportedOperation) {
                ValidatedPlan(ExpressionValidation(ExpressionStatus.UNSUPPORTED, error.message ?: "Эта операция пока не поддерживается"))
            } catch (error: DivisionByZero) {
                ValidatedPlan(ExpressionValidation(ExpressionStatus.DOMAIN_ERROR, "Деление на ноль"))
            } catch (error: MathEngineError) {
                ValidatedPlan(ExpressionValidation(ExpressionStatus.INVALID_SYNTAX, error.message ?: "Проверьте неравенство"))
            }
        }

        return try {
            if (equalCount == 1) {
                if (mode == ValidationMode.NUMERIC) {
                    return ValidatedPlan(ExpressionValidation(ExpressionStatus.UNSUPPORTED, "Переключитесь в режим «Алгебра»"))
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
                            return ValidatedPlan(ExpressionValidation(ExpressionStatus.UNSUPPORTED, "Степень уравнения слишком велика для символьного решения"))
                        }
                    } else {
                        val isBiquadratic = normalized.degree == 4 && variable != null &&
                            normalized.coefficient(variable, 3) == Rational.ZERO &&
                            normalized.coefficient(variable, 1) == Rational.ZERO
                        if (normalized.degree > 2 && !isBiquadratic) {
                            return ValidatedPlan(ExpressionValidation(ExpressionStatus.UNSUPPORTED, "Поддерживаются линейные, квадратные и биквадратные уравнения"))
                        }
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
                    ValidatedPlan(ExpressionValidation(ExpressionStatus.UNSUPPORTED, "Эта операция пока не поддерживается"))
                }
            } else {
                val tree = ExpressionParser(text).parse()
                val functionIssue = functionSupportIssue(tree, mode)
                if (functionIssue != null) return ValidatedPlan(ExpressionValidation(ExpressionStatus.UNSUPPORTED, functionIssue))
                if (mode == ValidationMode.NUMERIC) {
                    val identifier = firstVariable(tree, boundVars = emptySet())
                    if (identifier != null) {
                        return ValidatedPlan(
                            ExpressionValidation(ExpressionStatus.UNSUPPORTED, "Переменная «$identifier» доступна в режиме «Алгебра»")
                        )
                    }
                    if (!hasAns && containsAns(tree)) {
                        return ValidatedPlan(
                            ExpressionValidation(ExpressionStatus.DOMAIN_ERROR, "Нет предыдущего результата Ans")
                        )
                    }
                    if (!checkNumericDomain) {
                        return ValidatedPlan(ExpressionValidation(ExpressionStatus.VALID_EXPRESSION), expressionTree = tree)
                    }
                    if (ComplexExpressionEngine.usesComplexSemantics(tree) ||
                        MatrixExpressionEngine.usesMatrixSemantics(tree) ||
                        VectorEngine.usesVectorSemantics(tree) ||
                        isCalculusCallTree(tree)
                    ) {
                        return ValidatedPlan(ExpressionValidation(ExpressionStatus.VALID_EXPRESSION), expressionTree = tree)
                    }
                    when (val result = NumericExpressionEngine.evaluateTree(tree, NumericRequest(text))) {
                        is MathResult.Failure -> {
                            val validation = if (isDomainFailure(result.message)) {
                                ExpressionValidation(ExpressionStatus.DOMAIN_ERROR, result.message)
                            } else ExpressionValidation(ExpressionStatus.VALID_EXPRESSION)
                            ValidatedPlan(validation, expressionTree = tree)
                        }
                        is MathResult.Undefined -> ValidatedPlan(ExpressionValidation(ExpressionStatus.DOMAIN_ERROR, result.reason))
                        is MathResult.Unsupported -> ValidatedPlan(ExpressionValidation(ExpressionStatus.UNSUPPORTED, "Эта операция пока не поддерживается"))
                        else -> ValidatedPlan(ExpressionValidation(ExpressionStatus.VALID_EXPRESSION), expressionTree = tree)
                    }
                } else {
                    ValidatedPlan(ExpressionValidation(ExpressionStatus.VALID_SYMBOLIC), expressionTree = tree)
                }
            }
        } catch (error: UnsupportedOperation) {
            ValidatedPlan(ExpressionValidation(ExpressionStatus.UNSUPPORTED, error.message ?: "Эта операция пока не поддерживается"))
        } catch (error: DivisionByZero) {
            ValidatedPlan(ExpressionValidation(ExpressionStatus.DOMAIN_ERROR, "Деление на ноль"))
        } catch (error: MathEngineError) {
            val validation = if (isIncompleteError(text, error)) ExpressionValidation(ExpressionStatus.INCOMPLETE, "Продолжите ввод")
            else ExpressionValidation(ExpressionStatus.INVALID_SYNTAX, "Проверьте оператор")
            ValidatedPlan(validation)
        } catch (_: IllegalArgumentException) {
            ValidatedPlan(ExpressionValidation(ExpressionStatus.INVALID_SYNTAX, "Проверьте выражение"))
        }
    }

    private fun hasUnknownFunction(text: String): Boolean = functionCall.findAll(text).any { match ->
        val name = match.groupValues[1]
        FunctionRegistry.function(name) == null
    }

    private fun functionSupportIssue(node: ExpressionNode, mode: ValidationMode): String? {
        return when (node) {
            is FunctionCall -> {
                val spec = FunctionRegistry.function(node.name) ?: return "Неизвестная функция"
                if (mode == ValidationMode.NUMERIC && !spec.supportedByNumericEngine) {
                    return "Функция «${spec.name}» пока не поддерживается"
                }
                val minimum = spec.arities.minOrNull() ?: 1
                if (node.arguments.size < minimum || (!spec.variadic && node.arguments.size !in spec.arities)) {
                    return "Проверьте количество аргументов"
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

    fun containsFreeVariable(node: ExpressionNode): Boolean = firstVariable(node) != null

    private fun firstVariable(node: ExpressionNode, boundVars: Set<String> = emptySet()): String? = when (node) {
        is Constant -> node.name.takeUnless {
            FunctionRegistry.isConstant(it) ||
                PhysicalConstants.isPhysicalConstant(it) ||
                it.lowercase() in boundVars
        }
        is UnaryExpression -> firstVariable(node.operand, boundVars)
        is PostfixExpression -> firstVariable(node.operand, boundVars)
        is BinaryExpression -> firstVariable(node.left, boundVars) ?: firstVariable(node.right, boundVars)
        is FunctionCall -> {
            if (node.name in setOf("diff", "int", "defint", "limit") && node.arguments.size >= 2) {
                val varArg = unwrapGroupNode(node.arguments[1]) as? Constant
                val nextBound = if (varArg != null && !FunctionRegistry.isConstant(varArg.name)) {
                    boundVars + varArg.name.lowercase()
                } else boundVars
                firstVariable(node.arguments[0], nextBound) ?: node.arguments.drop(2).firstNotNullOfOrNull {
                    firstVariable(it, boundVars)
                }
            } else {
                node.arguments.firstNotNullOfOrNull { firstVariable(it, boundVars) }
            }
        }
        is GroupExpression -> firstVariable(node.expression, boundVars)
        else -> null
    }

    private fun unwrapGroupNode(node: ExpressionNode): ExpressionNode =
        if (node is GroupExpression) unwrapGroupNode(node.expression) else node

    private fun isCalculusCallTree(node: ExpressionNode): Boolean {
        val unwrapped = unwrapGroupNode(node)
        return unwrapped is FunctionCall && unwrapped.name in setOf("diff", "int", "defint", "limit")
    }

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

    private fun parenthesisBalance(text: String): Int {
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
        "деление на ноль", "не определён", "не определена", "должен быть больше", "должен быть от",
        "корень из отрицательного", "факториал определён только", "дробная степень отрицательного",
        "вырождена", "несовместимые размеры", "квадратной матрицы", "3d-векторов",
        "нулевого вектора", "размерности векторов", "не может быть пустой"
    ).any { message.contains(it, ignoreCase = true) }

    private fun isIncompleteError(text: String, error: MathEngineError): Boolean =
        text.endsWith('(') || text.endsWith('[') || text.endsWith(';') || error.message.orEmpty().contains("Не закрыта")
}
