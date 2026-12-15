package com.mathflow.app.engine

import java.math.BigInteger

class Monomial private constructor(val powers: Map<String, Int>) : Comparable<Monomial> {
    val degree: Int get() = powers.values.sum()

    operator fun times(other: Monomial): Monomial = of((powers.keys + other.powers.keys).associateWith { key ->
        (powers[key] ?: 0) + (other.powers[key] ?: 0)
    })

    fun divideIfPossible(divisor: Monomial): Monomial? {
        if (divisor.powers.any { (name, exponent) -> (powers[name] ?: 0) < exponent }) return null
        return of(powers.mapValues { (name, exponent) -> exponent - (divisor.powers[name] ?: 0) })
    }

    override fun compareTo(other: Monomial): Int {
        if (degree != other.degree) return other.degree.compareTo(degree)
        return toString().compareTo(other.toString())
    }

    override fun toString(): String = powers.toSortedMap().entries.joinToString("*") { (name, exponent) ->
        if (exponent == 1) name else "$name^$exponent"
    }

    override fun equals(other: Any?): Boolean = other is Monomial && powers == other.powers
    override fun hashCode(): Int = powers.hashCode()

    companion object {
        val ONE = Monomial(emptyMap())
        fun variable(name: String): Monomial = of(mapOf(name to 1))
        fun of(powers: Map<String, Int>): Monomial {
            val cleaned = powers.filterValues { it != 0 }.toSortedMap()
            require(cleaned.values.all { it > 0 })
            return if (cleaned.isEmpty()) ONE else Monomial(cleaned)
        }
    }
}

/** Sparse multivariate polynomial with exact Rational coefficients and bounded growth. */
class Polynomial private constructor(terms: Map<Monomial, Rational>) {
    val terms: Map<Monomial, Rational> = terms.filterValues { it != Rational.ZERO }.toSortedMap()
    val degree: Int get() = terms.keys.maxOfOrNull { it.degree } ?: -1
    val variables: Set<String> get() = terms.keys.flatMapTo(sortedSetOf()) { it.powers.keys }
    val isZero: Boolean get() = terms.isEmpty()
    val isConstant: Boolean get() = terms.keys.all { it == Monomial.ONE }
    val constantValue: Rational? get() = if (isConstant) terms[Monomial.ONE] ?: Rational.ZERO else null

    operator fun unaryMinus(): Polynomial = create(terms.mapValues { -it.value })
    operator fun plus(other: Polynomial): Polynomial {
        val result = terms.toMutableMap()
        other.terms.forEach { (monomial, coefficient) -> result[monomial] = (result[monomial] ?: Rational.ZERO) + coefficient }
        return create(result)
    }
    operator fun minus(other: Polynomial): Polynomial = this + -other

    operator fun times(other: Polynomial): Polynomial {
        if (isZero || other.isZero) return ZERO
        if (terms.size.toLong() * other.terms.size > MAX_TERMS.toLong() * 4) {
            throw ExpressionTooComplex(
                EngineStrings.t(
                    "Умножение создаёт слишком много промежуточных членов",
                    "Multiplication creates too many intermediate terms"
                )
            )
        }
        val budget = CalculationBudgetScope.currentOrNull()
        val result = mutableMapOf<Monomial, Rational>()
        for ((leftMonomial, leftCoefficient) in terms) for ((rightMonomial, rightCoefficient) in other.terms) {
            budget?.check()
            val monomial = leftMonomial * rightMonomial
            if (monomial.degree > MAX_TOTAL_DEGREE) throw ExpressionTooComplex(
                EngineStrings.t(
                    "Степень многочлена превышает $MAX_TOTAL_DEGREE",
                    "Polynomial degree exceeds $MAX_TOTAL_DEGREE"
                )
            )
            result[monomial] = (result[monomial] ?: Rational.ZERO) + leftCoefficient * rightCoefficient
            if (result.size > MAX_TERMS) throw ExpressionTooComplex(
                EngineStrings.t(
                    "Многочлен содержит больше $MAX_TERMS членов",
                    "Polynomial contains more than $MAX_TERMS terms"
                )
            )
        }
        return create(result)
    }

    fun pow(exponent: Int): Polynomial {
        if (exponent !in 0..MAX_TOTAL_DEGREE) throw ExpressionTooComplex(
            EngineStrings.t(
                "Степень многочлена должна быть от 0 до $MAX_TOTAL_DEGREE",
                "Polynomial exponent must be between 0 and $MAX_TOTAL_DEGREE"
            )
        )
        val budget = CalculationBudgetScope.currentOrNull()
        var result = ONE
        var factor = this
        var remaining = exponent
        while (remaining > 0) {
            budget?.check()
            if (remaining and 1 == 1) result *= factor
            remaining = remaining ushr 1
            if (remaining > 0) factor *= factor
        }
        return result
    }

    fun coefficient(variable: String, exponent: Int): Rational {
        val monomial = if (exponent == 0) Monomial.ONE else Monomial.of(mapOf(variable to exponent))
        return terms[monomial] ?: Rational.ZERO
    }

    fun degreeIn(variable: String): Int =
        terms.keys.maxOfOrNull { it.powers[variable] ?: 0 } ?: -1

    fun splitByVariablePower(variable: String): Map<Int, Polynomial> {
        if (terms.isEmpty()) return emptyMap()
        val buckets = mutableMapOf<Int, MutableMap<Monomial, Rational>>()
        for ((monomial, coeff) in terms) {
            val power = monomial.powers[variable] ?: 0
            val reducedMonomial = if (power == 0) {
                monomial
            } else {
                Monomial.of(monomial.powers.filterKeys { it != variable })
            }
            val map = buckets.getOrPut(power) { mutableMapOf() }
            map[reducedMonomial] = (map[reducedMonomial] ?: Rational.ZERO) + coeff
        }
        return buckets.mapValues { create(it.value) }.filterValues { !it.isZero }
    }

    fun divideByRational(divisor: Rational): Polynomial {
        if (divisor == Rational.ZERO) throw DivisionByZero(ZERO_RANGE)
        return create(terms.mapValues { it.value / divisor })
    }

    fun evaluate(values: Map<String, Rational>): Rational? {
        if (variables.any { it !in values }) return null
        return terms.entries.fold(Rational.ZERO) { sum, (monomial, coefficient) ->
            val term = monomial.powers.entries.fold(coefficient) { product, (name, exponent) ->
                product * values.getValue(name).pow(exponent)
            }
            sum + term
        }
    }

    fun divideByMonomial(divisor: Monomial, coefficient: Rational): Polynomial {
        require(coefficient != Rational.ZERO)
        val result = mutableMapOf<Monomial, Rational>()
        terms.forEach { (monomial, value) ->
            val quotient = monomial.divideIfPossible(divisor) ?: throw IllegalArgumentException(
                EngineStrings.t("Моном не делится на общий множитель", "Monomial is not divisible by the common factor")
            )
            result[quotient] = value / coefficient
        }
        return create(result)
    }

    fun toAst(): ExpressionNode {
        if (isZero) return NumberLiteral(Rational.ZERO, "0", ZERO_RANGE)
        val sorted = terms.entries.sortedBy { it.key }
        fun term(monomial: Monomial, coefficient: Rational): ExpressionNode {
            val factors = mutableListOf<ExpressionNode>()
            if (coefficient.abs() != Rational.ONE || monomial == Monomial.ONE) factors += rationalAst(coefficient.abs())
            monomial.powers.toSortedMap().forEach { (name, exponent) ->
                val variable: ExpressionNode = Constant(name, ZERO_RANGE)
                factors += if (exponent == 1) variable else BinaryExpression(BinaryOperator.POWER, variable,
                    NumberLiteral(Rational.of(exponent.toLong()), exponent.toString(), ZERO_RANGE), ZERO_RANGE)
            }
            var value = factors.first()
            factors.drop(1).forEach { value = BinaryExpression(BinaryOperator.MULTIPLY, value, it, ZERO_RANGE) }
            return if (coefficient.numerator.signum() < 0) UnaryExpression(UnaryOperator.MINUS, value, ZERO_RANGE) else value
        }
        var result = term(sorted.first().key, sorted.first().value)
        sorted.drop(1).forEach { (monomial, coefficient) ->
            val signed = term(monomial, coefficient.abs())
            result = BinaryExpression(if (coefficient.numerator.signum() < 0) BinaryOperator.SUBTRACT else BinaryOperator.ADD,
                result, signed, ZERO_RANGE)
        }
        return result
    }

    override fun equals(other: Any?): Boolean = other is Polynomial && terms == other.terms
    override fun hashCode(): Int = terms.hashCode()
    override fun toString(): String {
        if (isZero) return "0"
        return terms.entries.sortedBy { it.key }.mapIndexed { index, (monomial, coefficient) ->
            val negative = coefficient.numerator.signum() < 0
            val absolute = coefficient.abs()
            val variables = monomial.toString()
            val body = when {
                variables.isEmpty() -> absolute.toString()
                absolute == Rational.ONE -> variables
                else -> "${absolute}*$variables"
            }
            when {
                index == 0 && negative -> "-$body"
                index == 0 -> body
                negative -> " - $body"
                else -> " + $body"
            }
        }.joinToString("")
    }

    companion object {
        const val MAX_TERMS = 512
        const val MAX_TOTAL_DEGREE = 64
        const val MAX_VARIABLES = 8
        private val ZERO_RANGE = SourceRange(0, 0)
        val ZERO = Polynomial(emptyMap())
        val ONE = constant(Rational.ONE)

        fun constant(value: Rational): Polynomial = if (value == Rational.ZERO) ZERO else Polynomial(mapOf(Monomial.ONE to value))
        fun variable(name: String): Polynomial = Polynomial(mapOf(Monomial.variable(name) to Rational.ONE))

        fun fromAst(node: ExpressionNode): Polynomial = convert(node)

        private fun convert(node: ExpressionNode): Polynomial = when (node) {
            is NumberLiteral -> constant(node.value)
            is Constant -> if (FunctionRegistry.isConstant(node.name) && node.name != "ans") {
                throw UnsupportedOperation(
                    EngineStrings.t(
                        "Константа ${node.name} не является полиномиальной переменной",
                        "Constant ${node.name} is not a polynomial variable"
                    ),
                    node.sourceRange
                )
            } else variable(node.name).also(::checkVariables)
            is GroupExpression -> convert(node.expression)
            is UnaryExpression -> when (node.operator) {
                UnaryOperator.PLUS -> convert(node.operand)
                UnaryOperator.MINUS -> -convert(node.operand)
                UnaryOperator.SQUARE_ROOT -> throw UnsupportedOperation(
                    EngineStrings.t("Корни не являются полиномиальными операциями", "Roots are not polynomial operations"),
                    node.sourceRange
                )
            }
            is BinaryExpression -> {
                val left = convert(node.left)
                val right = convert(node.right)
                when (node.operator) {
                    BinaryOperator.ADD -> left + right
                    BinaryOperator.SUBTRACT -> left - right
                    BinaryOperator.MULTIPLY -> left * right
                    BinaryOperator.DIVIDE -> {
                        val denominator = right.constantValue
                            ?: throw UnsupportedOperation(
                                EngineStrings.t(
                                    "Деление на переменную сохраняется без сокращения",
                                    "Division by a variable cannot be reduced as a polynomial"
                                ),
                                node.sourceRange
                            )
                        if (denominator == Rational.ZERO) throw DivisionByZero(node.sourceRange)
                        create(left.terms.mapValues { it.value / denominator })
                    }
                    BinaryOperator.POWER -> {
                        val exponent = right.constantValue
                        if (exponent == null || !exponent.isInteger()) throw UnsupportedOperation(
                            EngineStrings.t(
                                "Для полинома нужна целая неотрицательная степень",
                                "Polynomial requires a non-negative integer exponent"
                            ),
                            node.sourceRange
                        )
                        if (exponent.numerator.bitLength() > 31) throw ExpressionTooComplex(
                            EngineStrings.t("Слишком большая степень", "Exponent is too large"),
                            node.sourceRange
                        )
                        left.pow(exponent.numerator.toInt())
                    }
                }
            }
            is FunctionCall -> throw UnsupportedOperation(
                EngineStrings.t(
                    "Функция ${node.name} не является полиномиальной операцией",
                    "Function ${node.name} is not a polynomial operation"
                ),
                node.sourceRange
            )
            is PostfixExpression -> throw UnsupportedOperation(
                EngineStrings.t(
                    "Постфиксная операция не поддерживается для многочленов",
                    "Postfix operation is not supported for polynomials"
                ),
                node.sourceRange
            )
        }

        private fun create(terms: Map<Monomial, Rational>): Polynomial {
            val result = Polynomial(terms)
            if (result.terms.size > MAX_TERMS) throw ExpressionTooComplex(
                EngineStrings.t("Многочлен содержит больше $MAX_TERMS членов", "Polynomial contains more than $MAX_TERMS terms")
            )
            if (result.variables.size > MAX_VARIABLES) throw ExpressionTooComplex(
                EngineStrings.t("Многочлен содержит больше $MAX_VARIABLES переменных", "Polynomial contains more than $MAX_VARIABLES variables")
            )
            if (result.degree > MAX_TOTAL_DEGREE) throw ExpressionTooComplex(
                EngineStrings.t("Степень многочлена превышает $MAX_TOTAL_DEGREE", "Polynomial degree exceeds $MAX_TOTAL_DEGREE")
            )
            return result
        }

        private fun checkVariables(polynomial: Polynomial) {
            if (polynomial.variables.size > MAX_VARIABLES) throw ExpressionTooComplex(
                EngineStrings.t("Многочлен содержит больше $MAX_VARIABLES переменных", "Polynomial contains more than $MAX_VARIABLES variables")
            )
        }

        private fun rationalAst(value: Rational): ExpressionNode {
            val numerator = NumberLiteral(Rational.of(value.numerator), value.numerator.toString(), ZERO_RANGE)
            if (value.denominator == BigInteger.ONE) return numerator
            val denominator = NumberLiteral(Rational.of(value.denominator), value.denominator.toString(), ZERO_RANGE)
            return BinaryExpression(BinaryOperator.DIVIDE, numerator, denominator, ZERO_RANGE)
        }
    }
}
