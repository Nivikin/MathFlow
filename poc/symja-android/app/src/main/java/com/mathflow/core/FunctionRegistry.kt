package com.mathflow.core

/** Shared, UI-free metadata for functions, constants, and atomic input tokens. */
enum class ExpressionTokenType { FUNCTION, CONSTANT }

data class FunctionSpec(
    val name: String,
    val arities: Set<Int>,
    val aliases: Set<String> = emptySet(),
    val insertionTemplate: String = "$name()",
    val initialCursorOffset: Int = name.length + 1,
    val tokenType: ExpressionTokenType = ExpressionTokenType.FUNCTION,
    val supportedByNumericEngine: Boolean = true,
    val variadic: Boolean = false,
    val showOnKeyboard: Boolean = false,
    val keyboardLabel: String = name
)

data class ConstantSpec(
    val name: String,
    val aliases: Set<String> = emptySet(),
    val tokenType: ExpressionTokenType = ExpressionTokenType.CONSTANT,
    val showOnKeyboard: Boolean = false,
    val keyboardLabel: String = name,
    val insertionTemplate: String = name
)

object FunctionRegistry {
    val functions: List<FunctionSpec> = listOf(
        FunctionSpec("sin", setOf(1), showOnKeyboard = true), FunctionSpec("cos", setOf(1), showOnKeyboard = true),
        FunctionSpec("tan", setOf(1), aliases = setOf("tg"), showOnKeyboard = true),
        FunctionSpec("cot", setOf(1), supportedByNumericEngine = false, showOnKeyboard = true),
        FunctionSpec("asin", setOf(1), aliases = setOf("arcsin")),
        FunctionSpec("acos", setOf(1), aliases = setOf("arccos")),
        FunctionSpec("atan", setOf(1), aliases = setOf("arctan")),
        FunctionSpec("sqrt", setOf(1), aliases = setOf("√"), showOnKeyboard = true, keyboardLabel = "√"),
        FunctionSpec("abs", setOf(1), showOnKeyboard = true), FunctionSpec("ln", setOf(1), showOnKeyboard = true),
        FunctionSpec("log", setOf(1), showOnKeyboard = true), FunctionSpec("log10", setOf(1)),
        FunctionSpec("exp", setOf(1)), FunctionSpec("floor", setOf(1)),
        FunctionSpec("ceil", setOf(1)), FunctionSpec("round", setOf(1)),
        FunctionSpec("min", setOf(1), variadic = true), FunctionSpec("max", setOf(1), variadic = true),
        FunctionSpec("pow", setOf(2))
    )

    val constants: List<ConstantSpec> = listOf(
        ConstantSpec("pi", aliases = setOf("π"), showOnKeyboard = true, keyboardLabel = "π", insertionTemplate = "π"),
        ConstantSpec("e", showOnKeyboard = true),
        ConstantSpec("Ans", aliases = setOf("ans"), showOnKeyboard = true)
    )

    private val functionLookup = buildMap {
        functions.forEach { spec ->
            put(spec.name.lowercase(), spec)
            spec.aliases.forEach { put(it.lowercase(), spec) }
        }
    }
    private val constantLookup = buildMap {
        constants.forEach { spec ->
            put(spec.name.lowercase(), spec)
            spec.aliases.forEach { put(it.lowercase(), spec) }
        }
    }

    fun function(name: String): FunctionSpec? = functionLookup[name.lowercase()]
    fun constant(name: String): ConstantSpec? = constantLookup[name.lowercase()]
    fun canonicalFunctionName(name: String): String? = function(name)?.name
    fun canonicalConstantName(name: String): String? = constant(name)?.name?.lowercase()
    fun isFunction(name: String): Boolean = function(name) != null
    fun isConstant(name: String): Boolean = constant(name) != null
    fun isKnownIdentifier(name: String): Boolean = isFunction(name) || isConstant(name)
}

