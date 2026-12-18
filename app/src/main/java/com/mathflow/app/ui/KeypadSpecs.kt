package com.mathflow.app.ui

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Immutable
import com.mathflow.app.R
import com.mathflow.app.engine.EngineStrings

enum class KeypadKeyRole {
    DIGIT,
    OPERATOR,
    CLEAR,
    UTILITY,
    PRIMARY_GLASS
}

enum class ExpandedKeyboardTab(private val labelRu: String, private val labelEn: String) {
    ANALYSIS("Анализ", "Analysis"),
    TRIG("Триг.", "Trig"),
    MATRICES("Матрицы", "Matrices"),
    SYMBOLS("Символы", "Symbols");

    val label: String
        get() = EngineStrings.t(labelRu, labelEn)
}

internal enum class TrigSubTab(private val labelRu: String, private val labelEn: String) {
    TRIG("Триг. / Обр.", "Trig / Inv"),
    HYP("Гиперб.", "Hyperbolic");

    val label: String
        get() = EngineStrings.t(labelRu, labelEn)
}

internal enum class AnalysisSubTab(private val labelRu: String, private val labelEn: String) {
    CALCULUS("Матан", "Calculus"),
    DISCRETE("Числа", "Number"),
    PROB("Вероятн.", "Prob");

    val label: String
        get() = EngineStrings.t(labelRu, labelEn)
}

internal enum class SymbolsSubTab(private val labelRu: String, private val labelEn: String) {
    LETTERS("abc / αβγ", "abc / αβγ"),
    CONSTANTS("Конст.", "Const");

    val label: String
        get() = EngineStrings.t(labelRu, labelEn)
}

@Immutable
data class KeypadSlotSpec(
    val id: String,
    private val rawLabel: String,
    val secondaryLabel: String? = null,
    val longId: String? = null,
    val isComparisonMenu: Boolean = false,
    @param:DrawableRes val iconRes: Int? = null,
    private val enLabel: String? = null
) {
    val label: String
        get() = if (enLabel != null) EngineStrings.t(rawLabel, enLabel) else rawLabel
}

internal val EDITING_ROW_KEYS = listOf(
    KeypadSlotSpec(id = "←", rawLabel = "←", iconRes = R.drawable.ic_arrow_left),
    KeypadSlotSpec(id = "→", rawLabel = "→", iconRes = R.drawable.ic_arrow_right),
    KeypadSlotSpec(id = "(", rawLabel = "(", secondaryLabel = "()", longId = "()"),
    KeypadSlotSpec(id = ")", rawLabel = ")", secondaryLabel = ";", longId = ";"),
    KeypadSlotSpec(id = "a/b", rawLabel = "a/b"),
    KeypadSlotSpec(id = "^", rawLabel = "^", secondaryLabel = "x²", longId = "x²"),
    KeypadSlotSpec(id = "⌫", rawLabel = "⌫", iconRes = R.drawable.ic_backspace)
)

internal val MAIN_KEYPAD_ROWS = listOf(
    listOf("AC", "()", "%", "÷"),
    listOf("7", "8", "9", "×"),
    listOf("4", "5", "6", "−"),
    listOf("1", "2", "3", "+"),
    listOf("±", "0", ",", "=")
)

internal val EXPANDED_ANALYSIS_ROWS = listOf(
    listOf(
        KeypadSlotSpec("limit", "lim"),
        KeypadSlotSpec("limit_plus", "lim⁺"),
        KeypadSlotSpec("limit_minus", "lim⁻"),
        KeypadSlotSpec("∞", "∞")
    ),
    listOf(
        KeypadSlotSpec("diff", "d/dx"),
        KeypadSlotSpec("diffn", "dⁿ/dxⁿ"),
        KeypadSlotSpec("diff_var", "d/d□"),
        KeypadSlotSpec("int", "∫ dx")
    ),
    listOf(
        KeypadSlotSpec("defint", "∫ₐᵇ"),
        KeypadSlotSpec("sum", "∑"),
        KeypadSlotSpec("prod", "∏"),
        KeypadSlotSpec("int_var", "∫ d□")
    )
)

internal val EXPANDED_DISCRETE_ROWS = listOf(
    listOf(
        KeypadSlotSpec("ncr", "nCr"),
        KeypadSlotSpec("npr", "nPr"),
        KeypadSlotSpec("gcd", "НОД", enLabel = "GCD"),
        KeypadSlotSpec("lcm", "НОК", enLabel = "LCM")
    ),
    listOf(
        KeypadSlotSpec("mod", "mod"),
        KeypadSlotSpec("log2", "log₂"),
        KeypadSlotSpec("hypot", "hypot"),
        KeypadSlotSpec("sign", "sgn")
    ),
    listOf(
        KeypadSlotSpec("floor", "⌊x⌋"),
        KeypadSlotSpec("ceil", "⌈x⌉"),
        KeypadSlotSpec("round", "round"),
        KeypadSlotSpec("deg", "deg", secondaryLabel = "rad", longId = "rad")
    )
)

internal val EXPANDED_PROB_ROWS = listOf(
    listOf(
        KeypadSlotSpec("gamma", "Γ(x)"),
        KeypadSlotSpec("normpdf", "normPdf"),
        KeypadSlotSpec("normcdf", "normCdf"),
        KeypadSlotSpec("invnorm", "invNorm")
    ),
    listOf(
        KeypadSlotSpec("binompdf", "binom"),
        KeypadSlotSpec("poissonpdf", "poisson"),
        KeypadSlotSpec("ncr", "nCr"),
        KeypadSlotSpec("npr", "nPr")
    ),
    listOf(
        KeypadSlotSpec("fact", "n!"),
        KeypadSlotSpec("exp", "eˣ"),
        KeypadSlotSpec("ln", "ln"),
        KeypadSlotSpec("abs", "|x|")
    )
)

internal val EXPANDED_TRIG_STD_ROWS = listOf(
    listOf(
        KeypadSlotSpec("sin", "sin"),
        KeypadSlotSpec("cos", "cos"),
        KeypadSlotSpec("tan", "tan"),
        KeypadSlotSpec("cot", "cot")
    ),
    listOf(
        KeypadSlotSpec("sec", "sec"),
        KeypadSlotSpec("csc", "csc"),
        KeypadSlotSpec("asin", "arcsin"),
        KeypadSlotSpec("acos", "arccos")
    ),
    listOf(
        KeypadSlotSpec("atan", "arctan"),
        KeypadSlotSpec("acot", "arccot"),
        KeypadSlotSpec("asec", "arcsec"),
        KeypadSlotSpec("acsc", "arccsc")
    )
)

internal val EXPANDED_TRIG_HYP_ROWS = listOf(
    listOf(
        KeypadSlotSpec("sinh", "sinh"),
        KeypadSlotSpec("cosh", "cosh"),
        KeypadSlotSpec("tanh", "tanh"),
        KeypadSlotSpec("coth", "coth")
    ),
    listOf(
        KeypadSlotSpec("sech", "sech"),
        KeypadSlotSpec("csch", "csch"),
        KeypadSlotSpec("asinh", "arsinh"),
        KeypadSlotSpec("acosh", "arcosh")
    ),
    listOf(
        KeypadSlotSpec("atanh", "artanh"),
        KeypadSlotSpec("acoth", "arcoth"),
        KeypadSlotSpec("asech", "arsech"),
        KeypadSlotSpec("acsch", "arcsch")
    )
)

internal val EXPANDED_SYMBOL_ROWS = listOf(
    listOf(
        KeypadSlotSpec("e", "e", secondaryLabel = "eˣ", longId = "exp"),
        KeypadSlotSpec("π", "π", secondaryLabel = "∞", longId = "∞"),
        KeypadSlotSpec("i", "i", secondaryLabel = "∠", longId = "∠"),
        KeypadSlotSpec("t", "t", secondaryLabel = "z", longId = "z")
    ),
    listOf(
        KeypadSlotSpec("a", "a"),
        KeypadSlotSpec("b", "b"),
        KeypadSlotSpec("c", "c"),
        KeypadSlotSpec("k", "k", secondaryLabel = "n", longId = "n")
    ),
    listOf(
        KeypadSlotSpec("α", "α"),
        KeypadSlotSpec("β", "β"),
        KeypadSlotSpec("θ", "θ"),
        KeypadSlotSpec("φ", "φ")
    )
)

internal val EXPANDED_MATRIX_ROWS = listOf(
    listOf(
        KeypadSlotSpec("matrix", "Матрица", enLabel = "Matrix"),
        KeypadSlotSpec("vec2", "vec₂", secondaryLabel = "vec₃", longId = "vec3"),
        KeypadSlotSpec("rref", "rref"),
        KeypadSlotSpec("det", "det")
    ),
    listOf(
        KeypadSlotSpec("inv", "A⁻¹"),
        KeypadSlotSpec("trans", "Aᵀ"),
        KeypadSlotSpec("rank", "rank"),
        KeypadSlotSpec("trace", "tr")
    ),
    listOf(
        KeypadSlotSpec("norm", "|v|"),
        KeypadSlotSpec("dot", "u·v"),
        KeypadSlotSpec("cross", "u×v"),
        KeypadSlotSpec("angle", "∠(u,v)")
    )
)

internal fun contextKeysForMode(mode: CalculatorKeyboardMode): List<KeypadSlotSpec> = when (mode) {
    CalculatorKeyboardMode.BASIC -> listOf(
        KeypadSlotSpec("sin", "sin", secondaryLabel = "sin⁻¹", longId = "asin"),
        KeypadSlotSpec("cos", "cos", secondaryLabel = "cos⁻¹", longId = "acos"),
        KeypadSlotSpec("tan", "tan", secondaryLabel = "tan⁻¹", longId = "atan"),
        KeypadSlotSpec("sqrt", "√", secondaryLabel = "∛", longId = "cbrt")
    )
    CalculatorKeyboardMode.ALGEBRA -> listOf(
        KeypadSlotSpec("x", "x"),
        KeypadSlotSpec("y", "y", secondaryLabel = "i", longId = "i"),
        KeypadSlotSpec("=", "=", secondaryLabel = "≤ ≥", isComparisonMenu = true),
        KeypadSlotSpec("{}", "{ }")
    )
    CalculatorKeyboardMode.TRIGONOMETRY -> listOf(
        KeypadSlotSpec("asin", "asin"),
        KeypadSlotSpec("acos", "acos"),
        KeypadSlotSpec("atan", "atan"),
        KeypadSlotSpec("π", "π", secondaryLabel = "e", longId = "e")
    )
    CalculatorKeyboardMode.ANALYSIS -> listOf(
        KeypadSlotSpec("diff", "d/dx", secondaryLabel = "lim", longId = "limit"),
        KeypadSlotSpec("int", "∫dx", secondaryLabel = "∫ₐᵇ", longId = "defint"),
        KeypadSlotSpec("ln", "ln", secondaryLabel = "logₐ", longId = "log_base"),
        KeypadSlotSpec("abs", "|x|", secondaryLabel = "ⁿ√", longId = "root")
    )
}

