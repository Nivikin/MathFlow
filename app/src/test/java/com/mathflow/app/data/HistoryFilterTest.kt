package com.mathflow.app.data

import kotlin.test.Test
import kotlin.test.assertEquals

class HistoryFilterTest {
    private val sample = listOf(
        CalculationEntity(id = 1, expression = "15/25", result = "3/5", decimalResult = "0,6", isFavorite = true),
        CalculationEntity(id = 2, expression = "sin(30)", result = "0.5", decimalResult = null, isFavorite = false),
        CalculationEntity(id = 3, expression = "2x+5=15", result = "x = 5", decimalResult = "Нормальная форма: 2*x - 10 = 0", isFavorite = true)
    )

    @Test fun filtersByQueryAcrossExpressionResultAndSecondary() {
        assertEquals(listOf(1L), HistoryFilter.filter(sample, "0,6", favoritesOnly = false).map { it.id })
        assertEquals(listOf(2L), HistoryFilter.filter(sample, "SIN", favoritesOnly = false).map { it.id })
        assertEquals(listOf(3L), HistoryFilter.filter(sample, "нормальная", favoritesOnly = false).map { it.id })
    }

    @Test fun filtersByFavoritesCombinedWithQuery() {
        assertEquals(listOf(1L, 3L), HistoryFilter.filter(sample, "", favoritesOnly = true).map { it.id })
        assertEquals(listOf(3L), HistoryFilter.filter(sample, "x = 5", favoritesOnly = true).map { it.id })
    }
}
