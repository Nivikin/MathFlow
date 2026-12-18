package com.mathflow.app.data

object HistoryFilter {
    fun filter(
        items: List<CalculationEntity>,
        query: String,
        favoritesOnly: Boolean
    ): List<CalculationEntity> {
        val trimmed = query.trim()
        if (trimmed.isEmpty() && !favoritesOnly) return items
        return items.filter { item ->
            (!favoritesOnly || item.isFavorite) && (
                trimmed.isEmpty() ||
                    item.expression.contains(trimmed, ignoreCase = true) ||
                    item.result.contains(trimmed, ignoreCase = true) ||
                    (item.decimalResult?.contains(trimmed, ignoreCase = true) == true)
                )
        }
    }
}
