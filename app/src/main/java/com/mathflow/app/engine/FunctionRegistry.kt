package com.mathflow.app.engine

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
    internal val keyboardLabelProvider: () -> String = { name }
) {
    constructor(
        name: String,
        arities: Set<Int>,
        aliases: Set<String> = emptySet(),
        insertionTemplate: String = "$name()",
        initialCursorOffset: Int = name.length + 1,
        tokenType: ExpressionTokenType = ExpressionTokenType.FUNCTION,
        supportedByNumericEngine: Boolean = true,
        variadic: Boolean = false,
        showOnKeyboard: Boolean = false,
        keyboardLabel: String
    ) : this(
        name = name,
        arities = arities,
        aliases = aliases,
        insertionTemplate = insertionTemplate,
        initialCursorOffset = initialCursorOffset,
        tokenType = tokenType,
        supportedByNumericEngine = supportedByNumericEngine,
        variadic = variadic,
        showOnKeyboard = showOnKeyboard,
        keyboardLabelProvider = { keyboardLabel }
    )

    val keyboardLabel: String
        get() = keyboardLabelProvider()
}

data class ConstantSpec(
    val name: String,
    val aliases: Set<String> = emptySet(),
    val tokenType: ExpressionTokenType = ExpressionTokenType.CONSTANT,
    val showOnKeyboard: Boolean = false,
    val keyboardLabel: String = name,
    val insertionTemplate: String = name,
    val caseSensitive: Boolean = false
)

object FunctionRegistry {
    val functions: List<FunctionSpec> = listOf(
        // 6 circular trig functions (angle-mode dependent)
        FunctionSpec("sin", setOf(1), showOnKeyboard = true),
        FunctionSpec("cos", setOf(1), showOnKeyboard = true),
        FunctionSpec("tan", setOf(1), aliases = setOf("tg"), showOnKeyboard = true),
        FunctionSpec("cot", setOf(1), aliases = setOf("ctg"), showOnKeyboard = true),
        FunctionSpec("sec", setOf(1), showOnKeyboard = true),
        FunctionSpec("csc", setOf(1), aliases = setOf("cosec"), showOnKeyboard = true),
        // 6 inverse circular trig functions (angle-mode dependent)
        FunctionSpec("asin", setOf(1), aliases = setOf("arcsin"), keyboardLabel = "arcsin"),
        FunctionSpec("acos", setOf(1), aliases = setOf("arccos"), keyboardLabel = "arccos"),
        FunctionSpec("atan", setOf(1), aliases = setOf("arctan", "arctg", "atg"), keyboardLabel = "arctan"),
        FunctionSpec("acot", setOf(1), aliases = setOf("arccot", "arccotg", "arcctg", "actg"), keyboardLabel = "arccot"),
        FunctionSpec("asec", setOf(1), aliases = setOf("arcsec"), keyboardLabel = "arcsec"),
        FunctionSpec("acsc", setOf(1), aliases = setOf("arccsc", "arccosec"), keyboardLabel = "arccsc"),
        // 6 hyperbolic functions (always real, angle-mode independent)
        FunctionSpec("sinh", setOf(1), aliases = setOf("sh")),
        FunctionSpec("cosh", setOf(1), aliases = setOf("ch")),
        FunctionSpec("tanh", setOf(1), aliases = setOf("th")),
        FunctionSpec("coth", setOf(1), aliases = setOf("cth")),
        FunctionSpec("sech", setOf(1)),
        FunctionSpec("csch", setOf(1)),
        // 6 inverse hyperbolic functions (always real, angle-mode independent)
        FunctionSpec("arsinh", setOf(1), aliases = setOf("asinh", "arsh"), keyboardLabel = "arsinh"),
        FunctionSpec("arcosh", setOf(1), aliases = setOf("acosh", "arch"), keyboardLabel = "arcosh"),
        FunctionSpec("artanh", setOf(1), aliases = setOf("atanh", "arth"), keyboardLabel = "artanh"),
        FunctionSpec("arcoth", setOf(1), aliases = setOf("acoth", "arcth"), keyboardLabel = "arcoth"),
        FunctionSpec("arsech", setOf(1), aliases = setOf("asech"), keyboardLabel = "arsech"),
        FunctionSpec("arcsch", setOf(1), aliases = setOf("acsch"), keyboardLabel = "arcsch"),
        // Algebra & numeric primitives
        FunctionSpec("sqrt", setOf(1), aliases = setOf("√"), showOnKeyboard = true, keyboardLabel = "√"),
        FunctionSpec("cbrt", setOf(1), aliases = setOf("∛"), keyboardLabel = "∛"),
        FunctionSpec("root", setOf(2), aliases = setOf("nroot"), showOnKeyboard = true, keyboardLabel = "ⁿ√"),
        FunctionSpec("abs", setOf(1), showOnKeyboard = true), FunctionSpec("ln", setOf(1), showOnKeyboard = true),
        FunctionSpec("log", setOf(1, 2), showOnKeyboard = true), FunctionSpec("log10", setOf(1)),
        FunctionSpec("log2", setOf(1), aliases = setOf("lb", "lg2"), keyboardLabel = "log₂"),
        FunctionSpec("exp", setOf(1)), FunctionSpec("floor", setOf(1)),
        FunctionSpec("ceil", setOf(1)), FunctionSpec("round", setOf(1)),
        FunctionSpec("sign", setOf(1), aliases = setOf("sgn"), keyboardLabel = "sgn"),
        FunctionSpec("fact", setOf(1), aliases = setOf("factorial"), keyboardLabel = "n!"),
        FunctionSpec("gamma", setOf(1), aliases = setOf("Γ"), keyboardLabel = "Γ(x)"),
        FunctionSpec("normpdf", setOf(1, 3), aliases = setOf("normPdf"), keyboardLabel = "normPdf"),
        FunctionSpec("normcdf", setOf(1, 3), aliases = setOf("normCdf"), keyboardLabel = "normCdf"),
        FunctionSpec("invnorm", setOf(1, 3), aliases = setOf("invNorm"), keyboardLabel = "invNorm"),
        FunctionSpec("binompdf", setOf(3), aliases = setOf("binomPdf"), keyboardLabel = "binomPdf"),
        FunctionSpec("poissonpdf", setOf(2), aliases = setOf("poissonPdf"), keyboardLabel = "poissonPdf"),
        FunctionSpec("ncr", setOf(2), aliases = setOf("comb", "choose"), keyboardLabel = "nCr"),
        FunctionSpec("npr", setOf(2), aliases = setOf("perm"), keyboardLabel = "nPr"),
        FunctionSpec("gcd", setOf(2), aliases = setOf("hcf", "нод"), variadic = true, keyboardLabelProvider = { EngineStrings.t("НОД", "GCD") }),
        FunctionSpec("lcm", setOf(2), aliases = setOf("нок"), variadic = true, keyboardLabelProvider = { EngineStrings.t("НОК", "LCM") }),
        FunctionSpec("mod", setOf(2), aliases = setOf("rem"), keyboardLabel = "mod"),
        FunctionSpec("hypot", setOf(2), keyboardLabel = "hypot"),
        FunctionSpec("deg", setOf(1), aliases = setOf("todeg"), keyboardLabel = "deg"),
        FunctionSpec("rad", setOf(1), aliases = setOf("torad"), keyboardLabel = "rad"),
        FunctionSpec("clamp", setOf(3), keyboardLabel = "clamp"),
        FunctionSpec("lerp", setOf(3), keyboardLabel = "lerp"),
        FunctionSpec("bitand", setOf(2), aliases = setOf("band"), keyboardLabel = "AND"),
        FunctionSpec("bitor", setOf(2), aliases = setOf("bor"), keyboardLabel = "OR"),
        FunctionSpec("bitxor", setOf(2), aliases = setOf("bxor", "xor"), keyboardLabel = "XOR"),
        FunctionSpec("bitnot", setOf(1), aliases = setOf("bnot"), keyboardLabel = "NOT"),
        FunctionSpec("shl", setOf(2), aliases = setOf("lshift"), keyboardLabel = "<<"),
        FunctionSpec("shr", setOf(2), aliases = setOf("rshift"), keyboardLabel = ">>"),
        FunctionSpec("min", setOf(1), variadic = true), FunctionSpec("max", setOf(1), variadic = true),
        FunctionSpec("pow", setOf(2)),
        FunctionSpec("conj", setOf(1)),
        FunctionSpec("arg", setOf(1)),
        FunctionSpec("polar", setOf(2)),
        FunctionSpec("diff", setOf(2, 3), showOnKeyboard = true, keyboardLabel = "d/dx"),
        FunctionSpec("pdiff", setOf(2), keyboardLabel = "∂/∂x"),
        FunctionSpec("grad", setOf(1, 2, 3, 4), keyboardLabel = "∇f"),
        FunctionSpec("diffn", setOf(3, 4), showOnKeyboard = true, keyboardLabel = "dⁿ/dxⁿ"),
        FunctionSpec("int", setOf(2), showOnKeyboard = true, keyboardLabel = "∫dx"),
        FunctionSpec("defint", setOf(4), showOnKeyboard = true, keyboardLabel = "∫ₐᵇ"),
        FunctionSpec("limit", setOf(3, 4), aliases = setOf("lim"), showOnKeyboard = true, keyboardLabel = "lim"),
        FunctionSpec("sum", setOf(4), showOnKeyboard = true, keyboardLabel = "∑"),
        FunctionSpec("prod", setOf(4), showOnKeyboard = true, keyboardLabel = "∏"),
        FunctionSpec("__list__", (1..16).toSet(), variadic = true),
        FunctionSpec("det", setOf(1), showOnKeyboard = true, keyboardLabel = "det"),
        FunctionSpec("inv", setOf(1), showOnKeyboard = true, keyboardLabel = "A⁻¹"),
        FunctionSpec("trans", setOf(1), aliases = setOf("transpose"), showOnKeyboard = true, keyboardLabel = "Aᵀ"),
        FunctionSpec("rank", setOf(1), showOnKeyboard = true, keyboardLabel = "rank"),
        FunctionSpec("rref", setOf(1), showOnKeyboard = true, keyboardLabel = "rref"),
        FunctionSpec("trace", setOf(1), aliases = setOf("tr"), showOnKeyboard = true, keyboardLabel = "trace"),
        FunctionSpec("vec", setOf(2, 3), showOnKeyboard = true, keyboardLabel = "vec"),
        FunctionSpec("norm", setOf(1), showOnKeyboard = true, keyboardLabel = "|v|"),
        FunctionSpec("dot", setOf(2), showOnKeyboard = true, keyboardLabel = "u·v"),
        FunctionSpec("cross", setOf(2), showOnKeyboard = true, keyboardLabel = "u×v"),
        FunctionSpec("angle", setOf(2), showOnKeyboard = true, keyboardLabel = "∠(u,v)")
    )

    val constants: List<ConstantSpec> = listOf(
        ConstantSpec("pi", aliases = setOf("π"), showOnKeyboard = true, keyboardLabel = "π", insertionTemplate = "π"),
        ConstantSpec("e", showOnKeyboard = true),
        ConstantSpec("i", showOnKeyboard = true, caseSensitive = true),
        ConstantSpec("∞", aliases = setOf("inf"), showOnKeyboard = true, keyboardLabel = "∞", insertionTemplate = "∞"),
        ConstantSpec("Ans", aliases = setOf("ans"))
    )

    private val functionLookup by lazy(LazyThreadSafetyMode.NONE) {
        buildMap {
            functions.forEach { spec ->
                put(spec.name.lowercase(), spec)
                spec.aliases.forEach { put(it.lowercase(), spec) }
            }
        }
    }
    private val exactConstantLookup by lazy(LazyThreadSafetyMode.NONE) {
        buildMap {
            constants.forEach { spec ->
                if (spec.caseSensitive) {
                    put(spec.name, spec)
                    spec.aliases.forEach { put(it, spec) }
                }
            }
        }
    }
    private val constantLookup by lazy(LazyThreadSafetyMode.NONE) {
        buildMap {
            constants.forEach { spec ->
                if (!spec.caseSensitive) {
                    put(spec.name.lowercase(), spec)
                    spec.aliases.forEach { put(it.lowercase(), spec) }
                }
            }
        }
    }

    val alphanumericFunctionNames: List<String> by lazy(LazyThreadSafetyMode.NONE) {
        functions
            .flatMap { listOf(it.name) + it.aliases }
            .filter { name -> name.any { it in '0'..'9' } }
            .distinct()
            .sortedByDescending { it.length }
    }

    fun function(name: String): FunctionSpec? = functionLookup[name.lowercase()]
    fun constant(name: String): ConstantSpec? = exactConstantLookup[name] ?: constantLookup[name.lowercase()]
    fun canonicalFunctionName(name: String): String? = function(name)?.name
    fun canonicalConstantName(name: String): String? {
        val spec = constant(name) ?: return null
        return if (spec.caseSensitive) spec.name else spec.name.lowercase()
    }
    fun isFunction(name: String): Boolean = function(name) != null
    fun isConstant(name: String): Boolean = constant(name) != null
    fun isKnownIdentifier(name: String): Boolean = isFunction(name) || isConstant(name)
}
