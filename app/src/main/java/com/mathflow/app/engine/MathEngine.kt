package com.mathflow.app.engine

/** Stable application-facing contract. Concrete CAS libraries stay behind this interface. */
interface MathEngine {
    suspend fun evaluate(request: NumericRequest): MathResult
    suspend fun simplify(request: SymbolicRequest): MathResult
    suspend fun solve(request: SolveRequest): MathResult
    suspend fun differentiate(request: CalculusRequest): MathResult
    suspend fun integrate(request: CalculusRequest): MathResult
    suspend fun calculateLimit(request: LimitRequest): MathResult
}

data class NumericRequest(
    val expression: String,
    val angleMode: AngleMode = AngleMode.DEG,
    val precision: Int = 10,
    val lastAnswer: String? = null,
    val variables: Map<String, UserVariable> = emptyMap(),
    val numberFormatMode: NumberFormatMode = NumberFormatMode.NORM,
    val implicitMultHigherPrecedence: Boolean = false
)

data class SymbolicRequest(val expression: String)

data class SolveRequest(
    val equations: List<String>,
    val variable: String? = null
)

data class CalculusRequest(
    val expression: String,
    val variable: String = "x",
    val order: Int = 1
)

data class LimitRequest(
    val expression: String,
    val variable: String = "x",
    val approaches: String,
    val direction: LimitDirection = LimitDirection.BOTH
)

enum class AngleMode {
    DEG, RAD, GRAD;

    fun toRadians(value: Double): Double = when (this) {
        DEG -> value * kotlin.math.PI / 180.0
        RAD -> value
        GRAD -> value * kotlin.math.PI / 200.0
    }

    fun fromRadians(radians: Double): Double = when (this) {
        DEG -> radians * 180.0 / kotlin.math.PI
        RAD -> radians
        GRAD -> radians * 200.0 / kotlin.math.PI
    }

    fun degreeToCurrentFactor(): Double = when (this) {
        DEG -> 1.0
        RAD -> kotlin.math.PI / 180.0
        GRAD -> 10.0 / 9.0
    }

    fun fullTurn(): Double = when (this) {
        DEG -> 360.0
        RAD -> 2.0 * kotlin.math.PI
        GRAD -> 400.0
    }

    fun unitSuffix(): String = when (this) {
        DEG -> "°"
        RAD -> EngineStrings.t(" рад", " rad")
        GRAD -> " grad"
    }

    companion object {
        fun fromCode(code: String?): AngleMode = when (code?.uppercase()) {
            "RAD" -> RAD
            "GRAD" -> GRAD
            else -> DEG
        }
    }
}

enum class NumberFormatMode {
    NORM, FIX, SCI, ENG;

    companion object {
        fun fromCode(code: String?): NumberFormatMode = when (code?.uppercase()) {
            "FIX" -> FIX
            "SCI" -> SCI
            "ENG" -> ENG
            else -> NORM
        }
    }
}
enum class LimitDirection { LEFT, RIGHT, BOTH }

enum class EngineCapability {
    NUMERIC_EVALUATION,
    EXACT_RATIONAL_ARITHMETIC,
    SYMBOLIC_SIMPLIFICATION,
    EQUATION_SOLVING,
    INEQUALITY_SOLVING,
    SYSTEM_SOLVING,
    DIFFERENTIATION,
    INTEGRATION,
    LIMITS,
    MATRIX_OPERATIONS,
    COMPLEX_NUMBERS,
    GRAPHING,
    STATISTICS
}

data class SolutionStep(
    val title: String,
    val formula: String,
    val explanation: String? = null
)

sealed interface MathResult {
    data class ExactScalar(
        val value: String,
        val latex: String? = null,
        val steps: List<SolutionStep> = emptyList()
    ) : MathResult
    data class ApproximateScalar(
        val value: Double,
        val formatted: String,
        val precision: Int,
        val exactDisplay: String? = null,
        val isExactDecimal: Boolean = false,
        val steps: List<SolutionStep> = emptyList(),
        // Independent of the selected display mode and its rounding precision.
        val exactAnswer: String? = exactDisplay
    ) : MathResult
    data class Expression(
        val canonical: String,
        val display: String,
        val steps: List<SolutionStep> = emptyList()
    ) : MathResult
    data class Solutions(val variable: String?, val values: List<String>, val conditions: List<String> = emptyList()) : MathResult
    data class Equation(
        val summary: String,
        val variable: String?,
        val normalizedEquation: String?,
        val discriminant: String?,
        val roots: List<EquationAnswer>,
        val factorizedForm: String?,
        val status: EquationStatus,
        val domainRestrictions: List<String> = emptyList(),
        val availableVariables: List<String> = listOfNotNull(variable),
        val alternateVariableSolutions: Map<String, String> = emptyMap(),
        val steps: List<SolutionStep> = emptyList()
    ) : MathResult
    data class Inequality(
        val summary: String,
        val inequalityForm: String,
        val variable: String,
        val normalizedExpression: String?,
        val domainRestrictions: List<String> = emptyList(),
        val steps: List<SolutionStep> = emptyList()
    ) : MathResult
    data class LinearSystem(
        val summary: String,
        val values: Map<String, String>,
        val parametricHint: String?,
        val equationCount: Int,
        val steps: List<SolutionStep> = emptyList()
    ) : MathResult
    data class CalculusResult(
        val operation: String,
        val display: String,
        val sourceFunction: String? = null,
        val derivativeFunction: String? = null,
        val approximateValue: String? = null,
        val steps: List<SolutionStep> = emptyList()
    ) : MathResult
    data class ComplexResult(
        val algebraic: String,
        val modulus: String,
        val polar: String,
        val conjugate: String,
        val exponential: String = "",
        val preferPolarPrimary: Boolean = false,
        val steps: List<SolutionStep> = emptyList()
    ) : MathResult
    data class Matrix(
        val rows: List<List<String>>,
        val decimalRows: List<List<String>>? = null,
        val determinant: String? = null,
        val determinantDecimal: String? = null,
        val rank: Int? = null,
        val trace: String? = null,
        val traceDecimal: String? = null,
        val steps: List<SolutionStep> = emptyList()
    ) : MathResult
    data class Vector(
        val components: List<String>,
        val decimalComponents: List<String>,
        val norm: String? = null,
        val normDecimal: String? = null
    ) : MathResult
    data class Undefined(val reason: String) : MathResult
    data class Unsupported(val reason: String) : MathResult
    data class Failure(val message: String, val position: Int? = null, val sourceRange: SourceRange? = null) : MathResult
}

fun MathResult.solutionSteps(): List<SolutionStep> = when (this) {
    is MathResult.ExactScalar -> steps
    is MathResult.ApproximateScalar -> steps
    is MathResult.Equation -> steps
    is MathResult.Inequality -> steps
    is MathResult.LinearSystem -> steps
    is MathResult.CalculusResult -> steps
    is MathResult.ComplexResult -> steps
    is MathResult.Matrix -> steps
    is MathResult.Expression -> steps
    is MathResult.Solutions,
    is MathResult.Vector,
    is MathResult.Undefined,
    is MathResult.Unsupported,
    is MathResult.Failure -> emptyList()
}

data class EquationAnswer(val exactValue: String?, val approximateValue: Double?, val exactForm: String?, val multiplicity: Int)
enum class EquationStatus { ROOTS, INFINITE_SOLUTIONS, NO_SOLUTIONS, NO_REAL_SOLUTIONS }
