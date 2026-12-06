package com.mathflow.app.ui

/** Small saveable route stack for the app's two main destinations and nested settings. */
object AppRouteStack {
    const val CALCULATOR = "CALCULATOR"

    fun current(stack: String): String = stack.split('|').filter(String::isNotBlank).lastOrNull() ?: CALCULATOR
    fun depth(stack: String): Int = stack.split('|').count(String::isNotBlank).coerceAtLeast(1)

    fun navigate(stack: String, destination: String): String =
        if (current(stack) == destination) stack else "${stack.ifBlank { CALCULATOR }}|$destination"

    fun pop(stack: String): String {
        val routes = stack.split('|').filter(String::isNotBlank)
        return routes.dropLast(1).joinToString("|").ifBlank { CALCULATOR }
    }

    fun selectRoot(destination: String): String = destination
}
