package com.mathflow.app.engine

import com.mathflow.app.data.UserVariableRepository
import com.mathflow.app.ui.CalculatorKeyboardMode
import com.mathflow.app.ui.CalculatorViewModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UserVariablesTest {
    @Test
    fun validatesVariableNamesAndRejectsReservedKeywords() {
        assertTrue(UserVariableManager.isValidVariableName("a"))
        assertTrue(UserVariableManager.isValidVariableName("U"))
        assertTrue(UserVariableManager.isValidVariableName("R1"))
        assertTrue(UserVariableManager.isValidVariableName("U2"))
        assertTrue(UserVariableManager.isValidVariableName("X_L"))

        assertFalse(UserVariableManager.isValidVariableName("i"))
        assertFalse(UserVariableManager.isValidVariableName("e"))
        assertFalse(UserVariableManager.isValidVariableName("pi"))
        assertFalse(UserVariableManager.isValidVariableName("sin"))
        assertFalse(UserVariableManager.isValidVariableName("cos"))
        assertFalse(UserVariableManager.isValidVariableName("log10"))
        assertFalse(UserVariableManager.isValidVariableName("ans"))
        assertFalse(UserVariableManager.isValidVariableName("1R"))
        assertFalse(UserVariableManager.isValidVariableName("X_"))
    }

    @Test
    fun substitutesRealAndComplexUserVariablesInNumericMode() {
        val vars = mapOf(
            "U" to UserVariable("U", "220", "220", isComplex = false),
            "R" to UserVariable("R", "44", "44", isComplex = false),
            "Z" to UserVariable("Z", "3+4i", "3 + 4i", isComplex = true),
            "R1" to UserVariable("R1", "10", "10", isComplex = false)
        )

        val currentRes = NumericExpressionEngine.evaluate(
            NumericRequest("U / R", AngleMode.DEG, variables = vars)
        ) as MathResult.ExactScalar
        assertEquals("5", currentRes.value)

        val indexedRes = NumericExpressionEngine.evaluate(
            NumericRequest("U / (R + R1)", AngleMode.DEG, variables = vars)
        ) as MathResult.ExactScalar
        assertEquals("110/27", indexedRes.value)

        val complexRes = NumericExpressionEngine.evaluate(
            NumericRequest("U / Z", AngleMode.DEG, variables = vars)
        ) as MathResult.ComplexResult
        assertEquals("132/5 − (176/5)i", complexRes.algebraic)
        assertTrue(complexRes.steps.size >= 4)
    }

    @Test
    fun userVariablesTakePriorityOverPhysicalConstantsAndKeepCaseForG() {
        val vars = mapOf(
            "c" to UserVariable("c", "3", "3"),
            "g" to UserVariable("g", "10", "10")
        )
        assertNotNull(UserVariableManager.overridesPhysicalConstant("c"))
        assertNotNull(UserVariableManager.overridesPhysicalConstant("g"))
        assertNull(UserVariableManager.overridesPhysicalConstant("U"))

        val overrideC = NumericExpressionEngine.evaluate(
            NumericRequest("c * 2", variables = vars)
        ) as MathResult.ExactScalar
        assertEquals("6", overrideC.value)

        val overrideLittleG = NumericExpressionEngine.evaluate(
            NumericRequest("g * 2", variables = vars)
        ) as MathResult.ExactScalar
        assertEquals("20", overrideLittleG.value)

        // Capital 'G' must still resolve to CODATA gravitational constant rather than lowercase 'g'
        val bigG = NumericExpressionEngine.evaluate(
            NumericRequest("G", precision = 8, variables = vars)
        ) as MathResult.ExactScalar
        assertTrue(bigG.value != "10")
    }

    @Test
    fun blocksCyclicReferencesCleanly() {
        val cyclic = mapOf(
            "a" to UserVariable("a", "b + 1", "2"),
            "b" to UserVariable("b", "a + 1", "1")
        )
        val res = NumericExpressionEngine.evaluate(NumericRequest("a", variables = cyclic))
        assertTrue(res is MathResult.Failure)
    }

    @Test
    fun algebraEquationsIgnoreSavedVariablesAndShowRememberChip() {
        val savedX = mapOf("x" to UserVariable("x", "5", "5"))
        val eqPreview = CalculatorViewModel.validateAndEvaluate(
            expression = "2x + 4 = 10",
            angleMode = "DEG",
            mode = CalculatorKeyboardMode.ALGEBRA,
            validationMode = ValidationMode.ALGEBRA,
            userVariables = savedX
        )
        val eqResult = eqPreview.result as MathResult.Equation
        assertEquals("x = 3", eqResult.summary)

        val assignPreview = CalculatorViewModel.validateAndEvaluate(
            expression = "U = 220",
            angleMode = "DEG",
            mode = CalculatorKeyboardMode.ALGEBRA,
            validationMode = ValidationMode.ALGEBRA
        )
        val chips = CalculatorViewModel.buildAlternativeChips(
            result = assignPreview.result,
            rawPrimary = assignPreview.primary,
            rawSecondary = assignPreview.secondary,
            serializedExpression = "U = 220",
            decimalSeparator = ','
        )
        val saveChip = chips.firstOrNull { it.saveVariable != null }
        assertNotNull(saveChip)
        assertEquals("Запомнить U = 220", saveChip.label)
        assertEquals("U", saveChip.saveVariable!!.name)
        assertEquals("220", saveChip.saveVariable!!.expression)
    }

    @Test
    fun variableRepositoryRoundTripEncodesAndDecodes() {
        val original = mapOf(
            "U" to UserVariable("U", "220", "220", isComplex = false),
            "Z" to UserVariable("Z", "3+4i", "3 + 4i", isComplex = true),
            "X_L" to UserVariable("X_L", "2*pi*50", "314.15926536", isComplex = false)
        )
        val encoded = UserVariableRepository.encodeVariables(original)
        val decoded = UserVariableRepository.decodeVariables(encoded)
        assertEquals(original, decoded)
    }
}
