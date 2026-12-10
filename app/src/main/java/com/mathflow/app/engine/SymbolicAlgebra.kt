package com.mathflow.app.engine

sealed interface SymbolicExpression {
    data class Number(val value: Rational) : SymbolicExpression
    data class Variable(val name: String) : SymbolicExpression
    data class NamedConstant(val name: String) : SymbolicExpression
    data class Unary(val operator: UnaryOperator, val operand: SymbolicExpression) : SymbolicExpression
    data class Binary(val operator: BinaryOperator, val left: SymbolicExpression, val right: SymbolicExpression) : SymbolicExpression
    data class Function(val name: String, val arguments: List<SymbolicExpression>) : SymbolicExpression
    data class Postfix(val operator: PostfixOperator, val operand: SymbolicExpression) : SymbolicExpression
}

data class AlgebraTextResult(val expression: SymbolicExpression, val text: String, val status: AlgebraStatus = AlgebraStatus.SIMPLIFIED)
enum class AlgebraStatus { SIMPLIFIED, EXPANDED, FACTORED, UNCHANGED, UNSUPPORTED }

object SymbolicAlgebra {
    fun parse(source: String): SymbolicExpression = fromAst(ExpressionParser(source).parse())

    fun fromAst(node: ExpressionNode): SymbolicExpression = when (node) {
        is NumberLiteral -> SymbolicExpression.Number(node.value)
        is Constant -> if (FunctionRegistry.isConstant(node.name) && node.name != "ans") SymbolicExpression.NamedConstant(node.name)
        else SymbolicExpression.Variable(node.name)
        is GroupExpression -> fromAst(node.expression)
        is UnaryExpression -> SymbolicExpression.Unary(node.operator, fromAst(node.operand))
        is BinaryExpression -> SymbolicExpression.Binary(node.operator, fromAst(node.left), fromAst(node.right))
        is FunctionCall -> SymbolicExpression.Function(node.name, node.arguments.map(::fromAst))
        is PostfixExpression -> SymbolicExpression.Postfix(node.operator, fromAst(node.operand))
    }

    fun simplify(source: String): AlgebraTextResult = simplifyAst(ExpressionParser(source).parse())

    fun simplifyAst(ast: ExpressionNode): AlgebraTextResult {
        val polynomial = runCatching { Polynomial.fromAst(ast) }.getOrNull()
        if (polynomial != null) return AlgebraTextResult(fromPolynomial(polynomial), polynomial.toString())
        val simplified = simplifyTree(fromAst(ast))
        return AlgebraTextResult(simplified, render(simplified))
    }

    fun expand(source: String): AlgebraTextResult {
        val polynomial = Polynomial.fromAst(ExpressionParser(source).parse())
        return AlgebraTextResult(fromPolynomial(polynomial), polynomial.toString(), AlgebraStatus.EXPANDED)
    }

    fun render(expression: SymbolicExpression): String = when (expression) {
        is SymbolicExpression.Number -> expression.value.toString()
        is SymbolicExpression.Variable -> expression.name
        is SymbolicExpression.NamedConstant -> if (expression.name == "pi") "π" else expression.name
        is SymbolicExpression.Function -> if (expression.name == "polar" && expression.arguments.size == 2) {
            "${render(expression.arguments[0])} ∠ ${render(expression.arguments[1])}"
        } else {
            "${expression.name}(${expression.arguments.joinToString(";", transform = ::render)})"
        }
        is SymbolicExpression.Postfix -> renderWithParens(expression.operand) + when (expression.operator) {
            PostfixOperator.PERCENT -> "%"
            PostfixOperator.FACTORIAL -> "!"
            PostfixOperator.DEGREE -> "°"
        }
        is SymbolicExpression.Unary -> when (expression.operator) {
            UnaryOperator.PLUS -> "+${renderWithParens(expression.operand)}"
            UnaryOperator.MINUS -> "-${renderWithParens(expression.operand)}"
            UnaryOperator.SQUARE_ROOT -> "√${renderWithParens(expression.operand)}"
        }
        is SymbolicExpression.Binary -> {
            val operator = when (expression.operator) {
                BinaryOperator.ADD -> "+"; BinaryOperator.SUBTRACT -> "-"; BinaryOperator.MULTIPLY -> "*"
                BinaryOperator.DIVIDE -> "/"; BinaryOperator.POWER -> "^"
            }
            "${renderWithParens(expression.left, expression.operator, isRight = false)} $operator ${renderWithParens(expression.right, expression.operator, isRight = true)}"
        }
    }

    internal fun fromPolynomial(polynomial: Polynomial): SymbolicExpression {
        if (polynomial.isZero) return SymbolicExpression.Number(Rational.ZERO)
        val entries = polynomial.terms.entries.sortedBy { it.key }
        fun monomialTerm(monomial: Monomial, coefficient: Rational): SymbolicExpression {
            val factors = mutableListOf<SymbolicExpression>()
            if (coefficient.abs() != Rational.ONE || monomial == Monomial.ONE) factors += SymbolicExpression.Number(coefficient.abs())
            monomial.powers.toSortedMap().forEach { (name, exponent) ->
                val variable = SymbolicExpression.Variable(name)
                factors += if (exponent == 1) variable else SymbolicExpression.Binary(BinaryOperator.POWER, variable,
                    SymbolicExpression.Number(Rational.of(exponent.toLong())))
            }
            val product = factors.reduce { left, right -> SymbolicExpression.Binary(BinaryOperator.MULTIPLY, left, right) }
            return if (coefficient.numerator.signum() < 0) SymbolicExpression.Unary(UnaryOperator.MINUS, product) else product
        }
        var result = monomialTerm(entries.first().key, entries.first().value)
        entries.drop(1).forEach { (monomial, coefficient) ->
            result = SymbolicExpression.Binary(
                if (coefficient.numerator.signum() < 0) BinaryOperator.SUBTRACT else BinaryOperator.ADD,
                result, monomialTerm(monomial, coefficient.abs())
            )
        }
        return result
    }

    private fun simplifyTree(expression: SymbolicExpression): SymbolicExpression {
        return when (expression) {
        is SymbolicExpression.Number, is SymbolicExpression.Variable, is SymbolicExpression.NamedConstant -> expression
        is SymbolicExpression.Function -> {
            val args = expression.arguments.map(::simplifyTree)
            val updated = expression.copy(arguments = args)
            when (updated.name) {
                "sqrt" -> {
                    val number = (args.singleOrNull() as? SymbolicExpression.Number)?.value
                    if (number != null && number.numerator.signum() >= 0) {
                        RadicalMath.simplifySquareRootToAst(number)?.let { return it }
                    }
                    updated
                }
                "cbrt" -> {
                    val number = (args.singleOrNull() as? SymbolicExpression.Number)?.value
                    if (number != null) {
                        val numRoot = RadicalMath.exactIntegerNthRoot(number.numerator, 3)
                        val denRoot = RadicalMath.exactIntegerNthRoot(number.denominator, 3)
                        if (numRoot != null && denRoot != null) {
                            return SymbolicExpression.Number(Rational.of(numRoot, denRoot))
                        }
                    }
                    updated
                }
                else -> updated
            }
        }
        is SymbolicExpression.Postfix -> expression.copy(operand = simplifyTree(expression.operand))
        is SymbolicExpression.Unary -> {
            val operand = simplifyTree(expression.operand)
            when {
                expression.operator == UnaryOperator.PLUS -> operand
                expression.operator == UnaryOperator.MINUS && operand is SymbolicExpression.Number -> SymbolicExpression.Number(-operand.value)
                expression.operator == UnaryOperator.MINUS && operand is SymbolicExpression.Unary && operand.operator == UnaryOperator.MINUS -> operand.operand
                expression.operator == UnaryOperator.SQUARE_ROOT && operand is SymbolicExpression.Number && operand.value.numerator.signum() >= 0 ->
                    RadicalMath.simplifySquareRootToAst(operand.value) ?: expression.copy(operand = operand)
                else -> expression.copy(operand = operand)
            }
        }
        is SymbolicExpression.Binary -> {
            val left = simplifyTree(expression.left)
            val right = simplifyTree(expression.right)
            val zero = SymbolicExpression.Number(Rational.ZERO)
            val one = SymbolicExpression.Number(Rational.ONE)
            when (expression.operator) {
                BinaryOperator.ADD -> when { left == zero -> right; right == zero -> left; else -> expression.copy(left = left, right = right) }
                BinaryOperator.SUBTRACT -> when { right == zero -> left; else -> expression.copy(left = left, right = right) }
                BinaryOperator.MULTIPLY -> when {
                    left == zero && isTotal(right) || right == zero && isTotal(left) -> zero
                    left == one -> right
                    right == one -> left
                    left is SymbolicExpression.Number && right is SymbolicExpression.Number -> SymbolicExpression.Number(left.value * right.value)
                    left == right -> SymbolicExpression.Binary(BinaryOperator.POWER, left, SymbolicExpression.Number(Rational.of(2)))
                    else -> expression.copy(left = left, right = right)
                }
                BinaryOperator.DIVIDE -> when {
                    right is SymbolicExpression.Number && right.value == Rational.ZERO -> throw DivisionByZero(SourceRange(0, 0))
                    left == zero && right is SymbolicExpression.Number && right.value != Rational.ZERO -> zero
                    right == one -> left
                    left is SymbolicExpression.Number && right is SymbolicExpression.Number -> SymbolicExpression.Number(left.value / right.value)
                    else -> expression.copy(left = left, right = right)
                }
                BinaryOperator.POWER -> when {
                    right == zero -> one
                    right == one -> left
                    left is SymbolicExpression.Number && right is SymbolicExpression.Number && right.value.isInteger() && right.value.numerator.bitLength() < 31 ->
                        runCatching { SymbolicExpression.Number(left.value.pow(right.value.numerator.toInt())) }.getOrElse { expression.copy(left = left, right = right) }
                    else -> expression.copy(left = left, right = right)
                }
            }
        }
        }
    }

    private fun operatorPrecedence(op: BinaryOperator): Int = when (op) {
        BinaryOperator.ADD, BinaryOperator.SUBTRACT -> 1
        BinaryOperator.MULTIPLY, BinaryOperator.DIVIDE -> 2
        BinaryOperator.POWER -> 3
    }

    private fun renderWithParens(
        expression: SymbolicExpression,
        parentOp: BinaryOperator? = null,
        isRight: Boolean = false
    ): String = when (expression) {
        is SymbolicExpression.Binary -> {
            val needsParens = if (parentOp == null) {
                true
            } else if (parentOp == BinaryOperator.POWER) {
                true
            } else {
                val childPrec = operatorPrecedence(expression.operator)
                val parentPrec = operatorPrecedence(parentOp)
                childPrec < parentPrec ||
                    (isRight && childPrec <= parentPrec &&
                        (parentOp == BinaryOperator.SUBTRACT ||
                            parentOp == BinaryOperator.DIVIDE ||
                            (parentOp == BinaryOperator.MULTIPLY && expression.operator == BinaryOperator.DIVIDE)))
            }
            if (needsParens) "(${render(expression)})" else render(expression)
        }
        is SymbolicExpression.Unary -> {
            val needsParens = parentOp == BinaryOperator.POWER ||
                (isRight && parentOp != null && expression.operator != UnaryOperator.SQUARE_ROOT)
            if (needsParens) "(${render(expression)})" else render(expression)
        }
        is SymbolicExpression.Number -> if (!expression.value.isInteger() || expression.value.numerator.signum() < 0) "(${render(expression)})" else render(expression)
        else -> render(expression)
    }

    private fun isTotal(expression: SymbolicExpression): Boolean = when (expression) {
        is SymbolicExpression.Number, is SymbolicExpression.Variable, is SymbolicExpression.NamedConstant -> true
        is SymbolicExpression.Unary -> expression.operator != UnaryOperator.SQUARE_ROOT && isTotal(expression.operand)
        is SymbolicExpression.Binary -> when (expression.operator) {
            BinaryOperator.ADD, BinaryOperator.SUBTRACT, BinaryOperator.MULTIPLY -> isTotal(expression.left) && isTotal(expression.right)
            BinaryOperator.DIVIDE -> expression.right is SymbolicExpression.Number && expression.right.value != Rational.ZERO && isTotal(expression.left)
            BinaryOperator.POWER -> expression.right is SymbolicExpression.Number && expression.right.value.isInteger() &&
                expression.right.value.numerator.signum() >= 0 && isTotal(expression.left)
        }
        is SymbolicExpression.Function, is SymbolicExpression.Postfix -> false
    }
}
