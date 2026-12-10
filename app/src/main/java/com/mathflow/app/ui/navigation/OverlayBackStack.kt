package com.mathflow.app.ui.navigation

/**
 * Pure-Kotlin overlay navigation stack for multi-hop studio flows
 * (e.g. LiveSheet -> Graph -> Back -> LiveSheet, Geometry2D -> Steps -> Back -> Geometry2D).
 */
class OverlayBackStack<T : Any> {
    private val stack = ArrayList<T>()

    val current: T? get() = stack.lastOrNull()
    val previous: T? get() = if (stack.size >= 2) stack[stack.size - 2] else null
    val depth: Int get() = stack.size
    val isEmpty: Boolean get() = stack.isEmpty()

    fun push(overlay: T): Boolean {
        if (stack.lastOrNull() == overlay) return false
        stack.add(overlay)
        return true
    }

    fun pop(): T? = if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) else null

    fun replaceAll(overlay: T) {
        stack.clear()
        stack.add(overlay)
    }

    fun clear() {
        stack.clear()
    }

    fun snapshot(): List<T> = stack.toList()
}
