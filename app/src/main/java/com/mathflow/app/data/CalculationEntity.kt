package com.mathflow.app.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

data class CalculationRecord(
    val expression: String,
    val result: String,
    val decimalResult: String?,
    val angleMode: String,
    val calculationType: String,
    val encodedDocument: String? = null,
    val scalarAnswer: String? = null
)

@Entity(
    tableName = "calculations",
    indices = [
        Index(value = ["createdAt"]),
        Index(value = ["expression", "result", "calculationType", "createdAt"])
    ]
)
data class CalculationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val expression: String,
    val result: String,
    val decimalResult: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val angleMode: String = "DEG",
    val calculationType: String = "NUMERIC",
    val isFavorite: Boolean = false,
    val encodedDocument: String? = null,
    val scalarAnswer: String? = null
)

// Earlier databases kept only display strings. Never interpret a matrix, equation or
// translated status as a scalar. Prefer the exact secondary value of a long integer.
private val legacyScalar = Regex("""(?:≈\s*)?[+−-]?\d+(?:/\d+|[.,]\d*(?:\(\d+\))?)?(?:[eE][+-]?\d+|\s*×\s*10[⁻⁺⁰¹²³⁴⁵⁶⁷⁸⁹]+)?""")
private val legacyRatio = Regex("""[+−-]?\d+(?:/\d+)?""")

data class AnswerCandidate(
    val id: Long,
    val createdAt: Long,
    val result: String,
    val decimalResult: String?,
    val calculationType: String,
    val scalarAnswer: String?
) {
    fun answer() = scalarAnswer ?: legacyAnswer(result, decimalResult, calculationType)
}

private fun legacyAnswer(result: String, decimalResult: String?, calculationType: String): String? {
    if (calculationType == "ALGEBRA") return null
    val primary = result.trim()
    if (!legacyScalar.matches(primary)) return null
    return decimalResult?.takeIf { '×' in primary && legacyRatio.matches(it) } ?: primary
}

fun List<CalculationEntity>.latestScalarAnswer(): String? = firstNotNullOfOrNull { entry ->
    entry.scalarAnswer ?: legacyAnswer(entry.result, entry.decimalResult, entry.calculationType)
}
