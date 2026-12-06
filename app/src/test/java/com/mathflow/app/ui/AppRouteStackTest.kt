package com.mathflow.app.ui

import kotlin.test.Test
import kotlin.test.assertEquals

class AppRouteStackTest {
    @Test fun settingsBackReturnsToTheScreenThatOpenedIt() {
        val calculatorSettings = AppRouteStack.navigate(AppRouteStack.CALCULATOR, "SETTINGS")
        assertEquals("SETTINGS", AppRouteStack.current(calculatorSettings))
        assertEquals("CALCULATOR", AppRouteStack.pop(calculatorSettings))

        val historySettings = AppRouteStack.navigate("HISTORY", "SETTINGS")
        assertEquals("HISTORY", AppRouteStack.pop(historySettings))
    }

    @Test fun repeatedRouteNavigationDoesNotDuplicateAndRootTabsResetStack() {
        val nested = AppRouteStack.navigate(AppRouteStack.CALCULATOR, "HISTORY")
        assertEquals(nested, AppRouteStack.navigate(nested, "HISTORY"))
        assertEquals("HISTORY", AppRouteStack.selectRoot("HISTORY"))
        assertEquals(1, AppRouteStack.depth(AppRouteStack.selectRoot("HISTORY")))

        val toolsToAlgebra = AppRouteStack.navigate(AppRouteStack.selectRoot("TOOLS"), "ALGEBRA")
        val algebraToSettings = AppRouteStack.navigate(toolsToAlgebra, "SETTINGS")
        assertEquals("ALGEBRA", AppRouteStack.current(AppRouteStack.pop(algebraToSettings)))
        assertEquals("TOOLS", AppRouteStack.current(AppRouteStack.pop(toolsToAlgebra)))
    }
}
