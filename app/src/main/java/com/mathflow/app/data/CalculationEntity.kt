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
    val encodedDocument: String? = null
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
    val encodedDocument: String? = null
)
