package com.mathflow.app.ui

import com.mathflow.app.data.AppSettings
import com.mathflow.app.engine.ExpressionStatus
import com.mathflow.app.engine.LocalMathEngine
import com.mathflow.app.engine.MathDisplayFormatter
import com.mathflow.app.engine.MathResult
import com.mathflow.app.engine.NumericRequest
import com.mathflow.app.engine.RationalDisplay
import com.mathflow.app.engine.ValidationMode
import com.mathflow.app.input.MathFieldDocument
import com.mathflow.app.input.MathFieldSerializer
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CalculatorUxTest {

    @Test
    fun divisionShowsCleanDecimalPrimaryAndSmartFractionChipsWithoutPercent() = runBlocking {
        val vm = CalculatorViewModel()
        vm.mutate { it.insertText("6565÷57") }
        assertTrue(vm.showDecimalPrimary)
        vm.performCalculate {}

        val eval = vm.evaluated
        assertEquals("6565/57", eval.primary)
        assertEquals("≈ 115,1754386", eval.secondary)

        val activeDisplay = if (vm.showDecimalPrimary && eval.secondary.isNotBlank()) eval.secondary else eval.primary
        assertEquals("≈ 115,1754386", activeDisplay)
        assertEquals("≈ 115,1754386", MathDisplayFormatter.format(activeDisplay, ','))

        val chips = CalculatorViewModel.buildAlternativeChips(
            result = eval.result,
            rawPrimary = eval.primary,
            rawSecondary = eval.secondary,
            serializedExpression = vm.serializedExpression,
            decimalSeparator = ',',
            activePrimaryDisplay = activeDisplay
        )
        assertTrue(chips.any { it.label == "6565/57" && it.togglesFormat && !it.preferDecimal })
        assertTrue(chips.any { it.label == "115 10/57" })
        assertFalse(chips.any { '%' in it.label })
        assertFalse(chips.any { it.label == "≈ 115,1754386" })

        vm.selectDecimalFormat(false)
        assertFalse(vm.showDecimalPrimary)
        val afterToggleChips = CalculatorViewModel.buildAlternativeChips(
            result = eval.result,
            rawPrimary = eval.primary,
            rawSecondary = eval.secondary,
            serializedExpression = vm.serializedExpression,
            decimalSeparator = ',',
            activePrimaryDisplay = eval.primary
        )
        assertTrue(afterToggleChips.any { it.label == "≈ 115,1754386" && it.togglesFormat && it.preferDecimal })
        assertFalse(afterToggleChips.any { it.label == "6565/57" })
    }

    @Test
    fun canonicalComplexNumberShowsPolarPrimaryAndNoSelfEchoChips() = runBlocking {
        val vm = CalculatorViewModel()
        vm.mutate { it.insertText("2+5i") }
        vm.performCalculate {}

        val eval = vm.evaluated
        val complex = assertIs<MathResult.ComplexResult>(eval.result)
        assertTrue(complex.preferPolarPrimary)
        assertEquals(complex.polar, eval.primary)
        assertFalse(eval.primary.contains("2 + 5i"))

        val chips = CalculatorViewModel.buildAlternativeChips(
            result = eval.result,
            rawPrimary = eval.primary,
            rawSecondary = eval.secondary,
            serializedExpression = vm.serializedExpression,
            decimalSeparator = ',',
            activePrimaryDisplay = eval.primary
        )
        assertFalse(chips.any { it.label.replace(" ", "") == "2+5i" })
        assertTrue(chips.any { it.label.startsWith("|z| =") })
        assertTrue(chips.any { it.label.startsWith("z\u0304 =") })
        assertTrue(chips.any { "·e" in it.label && "ⁱ" in it.label })
        assertFalse(chips.any { "^(" in it.label })
        assertEquals(chips.size, chips.map { it.label }.toSet().size)
    }

    @Test
    fun trivialSingleLiteralEchoIsSuppressed() = runBlocking {
        val vmNum = CalculatorViewModel()
        vmNum.mutate { it.insertText("42") }
        vmNum.performCalculate {}
        assertEquals("", vmNum.evaluated.primary)
        assertNull(vmNum.evaluated.record)

        val vmNeg = CalculatorViewModel()
        vmNeg.mutate { it.insertText("−5") }
        vmNeg.performCalculate {}
        assertEquals("", vmNeg.evaluated.primary)

        val vmVar = CalculatorViewModel()
        vmVar.mutate { it.insertText("x") }
        vmVar.performCalculate {}
        assertEquals("", vmVar.evaluated.primary)
    }

    @Test
    fun smartParenthesisTogglesExitAndDoubleCommaIsBlocked() {
        val inside = MathFieldDocument()
            .insertSmartParenthesis()
            .insertText("2+3")
            .insertSmartParenthesis()
            .insertText("×4")
        assertEquals("(2+3)×4", MathFieldSerializer.serialize(inside))

        val dec = MathFieldDocument()
            .insertText(",5+1,2,3")
        assertEquals("0,5+1,23", MathFieldSerializer.serialize(dec))
    }

    @Test
    fun toggleSignOperatesCleanlyOnImmediateTermWithoutDoubleOperators() {
        val single = MathFieldDocument().insertText("5").toggleSign()
        assertEquals("−5", MathFieldSerializer.serialize(single))
        assertEquals("5", MathFieldSerializer.serialize(single.toggleSign()))

        val plusTerm = MathFieldDocument().insertText("2+5").toggleSign()
        assertEquals("2−5", MathFieldSerializer.serialize(plusTerm))
        assertEquals("2+5", MathFieldSerializer.serialize(plusTerm.toggleSign()))

        val multTerm = MathFieldDocument().insertText("2×5").toggleSign()
        assertEquals("2×−5", MathFieldSerializer.serialize(multTerm))
        assertEquals("2×5", MathFieldSerializer.serialize(multTerm.toggleSign()))
    }

    @Test
    fun contextualPercentageEvaluatesRelativeToBaseAndAfterEqualsWorkflowWorks() = runBlocking {
        val addPct = LocalMathEngine.evaluateImmediate(NumericRequest("200+15%")) as MathResult.ExactScalar
        assertEquals("230", addPct.value)
        val subPct = LocalMathEngine.evaluateImmediate(NumericRequest("200-15%")) as MathResult.ExactScalar
        assertEquals("170", subPct.value)

        val vm = CalculatorViewModel()
        vm.updateEnvironment(AppSettings(), null)
        vm.mutate { it.insertText("2+3") }
        vm.performCalculate {}
        assertTrue(vm.justCalculated)

        vm.applyInputAfterEquals(isBinaryOperator = true) { it.insertText("+") }
        vm.applyInputAfterEquals(isBinaryOperator = false) { it.insertText("4") }
        assertEquals("Ans+4", vm.serializedExpression)
        assertFalse(vm.justCalculated)

        vm.performCalculate {}
        assertTrue(vm.justCalculated)
        vm.applyInputAfterEquals(isBinaryOperator = false) { it.insertText("7") }
        assertEquals("7", vm.serializedExpression)
    }

    @Test
    fun cleanDecimalAndMixedFractionFormattingPreserveApproximationWithoutEllipsis() {
        assertEquals("≈ 115.175439", RationalDisplay.cleanDecimalFor("6565/57", '.', 6))
        assertEquals("0,(3)", RationalDisplay.decimalFor("1/3", ',', 6))
        assertEquals("1,75", RationalDisplay.decimalFor("7/4", ',', 6))
        assertNull(RationalDisplay.cleanDecimalFor("10/2", ',', 6))
        assertEquals("115 10/57", RationalDisplay.mixedFractionFor("6565/57"))
        assertNull(RationalDisplay.mixedFractionFor("3/5"))

        val sqrtPreview = CalculatorViewModel.validateAndEvaluate(
            expression = "√(2)",
            angleMode = "DEG",
            precision = 6,
            decimalSeparator = ',',
            mode = CalculatorKeyboardMode.BASIC,
            validationMode = ValidationMode.NUMERIC
        )
        assertTrue(sqrtPreview.primary.startsWith("≈ "), "Irrational sqrt(2) should display with ≈, got '${sqrtPreview.primary}'")

        val ansPeriodic = CalculatorViewModel.validateAndEvaluate(
            expression = "Ans×3",
            angleMode = "DEG",
            precision = 8,
            decimalSeparator = ',',
            mode = CalculatorKeyboardMode.BASIC,
            validationMode = ValidationMode.NUMERIC,
            lastAnswer = "0,(3)"
        )
        assertEquals("1", ansPeriodic.primary)
    }

    @Test
    fun liquidLensTargetResolutionAndNestedExponentChainGuardWork() {
        assertEquals(1, resolveLiquidLensTargetTab(fraction = 0.62f, velocityX = 0f, startTab = 0))
        assertEquals(0, resolveLiquidLensTargetTab(fraction = 0.35f, velocityX = 0f, startTab = 1))
        assertEquals(1, resolveLiquidLensTargetTab(fraction = 0.25f, velocityX = 600f, startTab = 0))
        assertEquals(0, resolveLiquidLensTargetTab(fraction = 0.78f, velocityX = -580f, startTab = 1))
        // 3-tab targets: 0 (Calc), 1 (Tools), 2 (History)
        assertEquals(1, resolveLiquidLensTargetTab(fraction = 1.40f, velocityX = 0f, startTab = 2))
        assertEquals(2, resolveLiquidLensTargetTab(fraction = 1.62f, velocityX = 0f, startTab = 1))
        assertEquals(2, resolveLiquidLensTargetTab(fraction = 1.25f, velocityX = 600f, startTab = 1))
        assertEquals(1, resolveLiquidLensTargetTab(fraction = 1.75f, velocityX = -580f, startTab = 2))

        val docWithEmptyExponent = MathFieldDocument()
            .insertText("2")
            .insertSuperscriptAtCursor(liftPrecedingTerm = true)
        val afterRepeatedPower = docWithEmptyExponent.insertSuperscriptAtCursor(liftPrecedingTerm = true)
        assertEquals(docWithEmptyExponent, afterRepeatedPower)

        var deeplyNested = MathFieldDocument()
        repeat(10) {
            deeplyNested = deeplyNested.insertFractionAtCursor(liftPrecedingTerm = false)
        }
        assertTrue(deeplyNested.cursor.path.size <= MathFieldDocument.MAX_NESTING_DEPTH)
    }

    @Test
    fun algebraDivisionShowsDecimalAndTrivialMonomialsDoNotSaveHistory() = runBlocking {
        val vm = CalculatorViewModel()
        vm.selectMode(CalculatorKeyboardMode.ALGEBRA)
        vm.mutate { it.insertText("4÷5") }
        assertTrue(vm.showDecimalPrimary)
        vm.performCalculate {}

        val scalar = assertIs<MathResult.ExactScalar>(vm.evaluated.result)
        assertEquals("4/5", scalar.value)
        assertEquals("0,8", vm.evaluated.secondary)

        vm.clearAll()
        vm.mutate { it.insertText("7x") }
        vm.performCalculate {}
        assertEquals("", vm.evaluated.primary)
        assertNull(vm.evaluated.record)

        vm.clearAll()
        vm.mutate { it.insertText("x1") }
        vm.performCalculate {}
        assertEquals(ExpressionStatus.INVALID_SYNTAX, vm.evaluated.validation.status)
        assertNull(vm.evaluated.record)

        vm.clearAll()
        vm.mutate { it.insertText("2x+3x") }
        vm.performCalculate {}
        assertEquals("5*x", vm.evaluated.primary)
        assertTrue(vm.evaluated.record != null)
    }

    @Test
    fun multivariableEquationsOfferTargetSwitchAndGraphChips() = runBlocking {
        val vm = CalculatorViewModel()
        vm.selectMode(CalculatorKeyboardMode.ALGEBRA)
        vm.mutate { it.insertText("x=y^2") }
        vm.performCalculate {}

        val eq = assertIs<MathResult.Equation>(vm.evaluated.result)
        assertEquals("y = ±√x", eq.summary)
        val initialChips = CalculatorViewModel.buildAlternativeChips(
            result = eq,
            rawPrimary = vm.evaluated.primary,
            rawSecondary = vm.evaluated.secondary,
            serializedExpression = vm.serializedExpression
        )
        assertTrue(initialChips.any { it.opensGraph && it.label == "График" })
        val forXChip = initialChips.firstOrNull { it.targetVariable == "x" }
        assertTrue(forXChip != null && "x = y²" in forXChip.label)

        vm.selectTargetVariable("x")
        vm.performCalculate {}
        assertEquals("x = y²", vm.evaluated.primary)
    }

    @Test
    fun leadingBinaryOperatorsRequireLastAnswerAndImaginaryEquationsWorkInAlgebra() = runBlocking {
        val vm = CalculatorViewModel()
        vm.updateEnvironment(AppSettings(), null)

        // Leading ÷, ×, +, ^ on empty field without Ans are ignored
        vm.applyBinaryOperatorInput { it.insertText("÷") }
        vm.applyBinaryOperatorInput { it.insertText("×") }
        vm.applyBinaryOperatorInput { it.insertText("+") }
        vm.applyBinaryOperatorInput { it.insertSuperscriptAtCursor(liftPrecedingTerm = true) }
        assertEquals("", vm.serializedExpression)

        // When previous answer exists, leading ÷ substitutes Ans÷
        vm.updateEnvironment(AppSettings(), "42")
        vm.applyBinaryOperatorInput { it.insertText("÷") }
        assertEquals("Ans÷", vm.serializedExpression)

        // Imaginary equations in Algebra
        vm.clearAll()
        vm.selectMode(CalculatorKeyboardMode.ALGEBRA)
        vm.mutate { it.insertText("y=i") }
        vm.performCalculate {}
        assertEquals(ExpressionStatus.VALID_EQUATION, vm.evaluated.validation.status)
        assertEquals("y = i", vm.evaluated.primary)

        val chipsYI = CalculatorViewModel.buildAlternativeChips(
            result = vm.evaluated.result,
            rawPrimary = vm.evaluated.primary,
            rawSecondary = vm.evaluated.secondary,
            serializedExpression = vm.serializedExpression
        )
        assertFalse(chipsYI.any { it.opensGraph })

        vm.clearAll()
        vm.mutate { it.insertText("y=x*i") }
        vm.performCalculate {}
        assertEquals(ExpressionStatus.VALID_EQUATION, vm.evaluated.validation.status)
        assertEquals("y = ix", vm.evaluated.primary)
        val chipsYXI = CalculatorViewModel.buildAlternativeChips(
            result = vm.evaluated.result,
            rawPrimary = vm.evaluated.primary,
            rawSecondary = vm.evaluated.secondary,
            serializedExpression = vm.serializedExpression
        )
        assertTrue(chipsYXI.any { it.targetVariable == "x" && "−iy" in it.label })
    }
}
