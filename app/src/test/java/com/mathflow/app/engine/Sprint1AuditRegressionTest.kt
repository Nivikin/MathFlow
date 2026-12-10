package com.mathflow.app.engine

import com.mathflow.app.input.MathFieldDocument
import com.mathflow.app.input.MathFieldSerializer
import com.mathflow.app.input.MathNumber
import com.mathflow.app.input.MathOperator
import com.mathflow.app.ui.CalculatorKeyboardMode
import com.mathflow.app.ui.CalculatorViewModel
import com.mathflow.app.ui.accessibleSymbolName
import com.mathflow.app.ui.findFlatParenHighlights
import java.math.BigDecimal
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class Sprint1AuditRegressionTest {

    private fun evalPreview(
        expr: String,
        angleMode: String = "DEG",
        precision: Int = 8,
        decSep: Char = ','
    ) = CalculatorViewModel.validateAndEvaluate(
        expression = expr,
        angleMode = angleMode,
        precision = precision,
        decimalSeparator = decSep,
        mode = CalculatorKeyboardMode.BASIC,
        validationMode = ValidationMode.NUMERIC
    )

    // --- P0-1: Small & Large Number Formatting ---

    @Test fun smallApproximateNumbersFormatInScientificNotationInsteadOfZero() {
        val piTiny = evalPreview("1e-10 * pi")
        assertTrue(piTiny.validation.canEvaluate)
        assertNotEquals("0", piTiny.primary)
        assertTrue("× 10⁻¹⁰" in piTiny.primary, "Expected scientific notation for 1e-10*pi, got: ${piTiny.primary}")
        assertTrue("3.14159" in piTiny.primary || "3,14159" in piTiny.primary)

        val expNeg = evalPreview("exp(-30)")
        assertTrue(expNeg.validation.canEvaluate)
        assertNotEquals("0", expNeg.primary)
        assertTrue("× 10⁻¹⁴" in expNeg.primary, "Expected scientific notation for exp(-30), got: ${expNeg.primary}")

        val sinTiny = evalPreview("sin(1e-9)", angleMode = "RAD")
        assertTrue(sinTiny.validation.canEvaluate)
        assertNotEquals("0", sinTiny.primary)
        assertTrue("× 10⁻⁹" in sinTiny.primary, "Expected scientific notation for sin(1e-9), got: ${sinTiny.primary}")
    }

    @Test fun physicalConstantsFormatCleanlyWithoutZeroOrHugeDenominator() {
        val hPrev = evalPreview("h")
        assertTrue(hPrev.validation.canEvaluate)
        assertTrue("6,62607015" in hPrev.primary && "× 10⁻³⁴" in hPrev.primary, "h primary: ${hPrev.primary}")
        assertFalse("/" in hPrev.primary, "h should not display 42-digit fraction as primary: ${hPrev.primary}")
        assertNotEquals("≈ 0", hPrev.secondary)

        val photon = evalPreview("c * h / 500e-9")
        assertTrue(photon.validation.canEvaluate)
        assertTrue("3,97289171" in photon.primary && "× 10⁻¹⁹" in photon.primary, "photon primary: ${photon.primary}")
        assertNotEquals("≈ 0", photon.secondary)
    }

    @Test fun engineeringSiNeverReturnsZeroPicoAndHandlesFullRange() {
        val hEng = MathDisplayFormatter.formatEngineeringSi(6.62607015e-34, ',')
        assertNotNull(hEng)
        assertFalse(hEng.startsWith("0"), "ENG must never return '0 п', got: $hEng")
        assertTrue("662,607" in hEng && "× 10⁻³⁶" in hEng, "Unexpected ENG for h: $hEng")

        assertEquals("1 ф", MathDisplayFormatter.formatEngineeringSi(1e-15, ','))
        assertEquals("1 а", MathDisplayFormatter.formatEngineeringSi(1e-18, ','))
        assertEquals("1 з", MathDisplayFormatter.formatEngineeringSi(1e-21, ','))
        assertEquals("1 и", MathDisplayFormatter.formatEngineeringSi(1e-24, ','))
        assertEquals("1 П", MathDisplayFormatter.formatEngineeringSi(1e15, ','))
        assertEquals("1 Э", MathDisplayFormatter.formatEngineeringSi(1e18, ','))
        assertEquals("1 И", MathDisplayFormatter.formatEngineeringSi(1e24, ','))
        assertEquals("1 × 10³⁰", MathDisplayFormatter.formatEngineeringSi(BigDecimal("1e30"), ','))
    }

    @Test fun hugeExactScalarsFormatViaBigDecimalWithoutDoubleOverflow() {
        val fact171 = evalPreview("171!")
        assertTrue(fact171.validation.canEvaluate)
        assertTrue("1,24101807" in fact171.primary && "× 10³⁰⁹" in fact171.primary, "171! primary: ${fact171.primary}")
        val fact171Eng = CalculatorViewModel.formatEngineeringForResult(fact171.result, ',')
        assertNotNull(fact171Eng)
        assertTrue("× 10³⁰⁹" in fact171Eng, "171! ENG: $fact171Eng")

        val pow309 = evalPreview("10^308 * 10")
        assertTrue(pow309.validation.canEvaluate)
        assertEquals("1 × 10³⁰⁹", pow309.primary)
        val pow309Eng = CalculatorViewModel.formatEngineeringForResult(pow309.result, ',')
        assertEquals("1 × 10³⁰⁹", pow309Eng)
    }

    @Test fun rationalDisplayRoundedDecimalFallsBackToScientificInsteadOfZero() {
        val rounded = RationalDisplay.roundedDecimalFor("1/10000000000", ',', 6)
        assertNotNull(rounded)
        assertNotEquals("≈ 0", rounded)
        assertTrue("× 10⁻¹⁰" in rounded, "Expected scientific fallback, got: $rounded")
    }

    @Test fun ansParsesScientificDisplayNotationCleanly() {
        val parsed = NumericExpressionEngine.parseAnsValue("≈ 6,62607015 × 10⁻³⁴")
        assertNotNull(parsed)
        val asDouble = when (parsed) {
            is NumericValue.Exact -> parsed.value.toDoubleChecked()
            is NumericValue.Approximate -> parsed.value
        }
        assertTrue(abs(asDouble - 6.62607015e-34) < 1e-41)
    }

    // --- P0-4: Physical Constant Aliases, Degree Operator, Honest Errors & Highlights ---

    @Test fun physicalConstantAliasesEps0AndMu0ParseAndEvaluate() {
        for (sym in listOf("eps0", "ε0", "ε₀")) {
            val prev = evalPreview(sym)
            assertTrue(prev.validation.canEvaluate, "Failed to evaluate $sym: ${prev.validation.message}")
            assertTrue("8.85418" in prev.primary || "8,85418" in prev.primary, "$sym primary: ${prev.primary}")
            assertTrue("× 10⁻¹²" in prev.primary, "$sym primary: ${prev.primary}")
        }
        for (sym in listOf("mu0", "μ0", "μ₀")) {
            val prev = evalPreview(sym)
            assertTrue(prev.validation.canEvaluate, "Failed to evaluate $sym: ${prev.validation.message}")
            assertTrue("1.25663" in prev.primary || "1,25663" in prev.primary, "$sym primary: ${prev.primary}")
            assertTrue("× 10⁻⁶" in prev.primary, "$sym primary: ${prev.primary}")
        }
    }

    @Test fun degreeOperatorWorksInBothDegAndRadModes() {
        for (mode in listOf("DEG", "RAD")) {
            assertEquals("0", evalPreview("sin(180°)", angleMode = mode).primary, "sin(180°) in $mode")
            assertEquals("0", evalPreview("cos(90°)", angleMode = mode).primary, "cos(90°) in $mode")
            assertEquals("1/2", evalPreview("sin(30°)", angleMode = mode).primary, "sin(30°) in $mode")
            assertEquals("1", evalPreview("sin(30°) + cos(60°)", angleMode = mode).primary, "sin(30°)+cos(60°) in $mode")
            assertEquals("1", evalPreview("tan(45°)", angleMode = mode).primary, "tan(45°) in $mode")
            val tan90 = evalPreview("tan(90°)", angleMode = mode)
            assertEquals(ExpressionStatus.DOMAIN_ERROR, tan90.validation.status, "tan(90°) in $mode")
        }
    }

    @Test fun expressionValidatorPreservesSpecificErrorMessageAndSourceRange() {
        val badChar = ExpressionValidator.validatePlan("2 + @", ValidationMode.NUMERIC)
        assertEquals(ExpressionStatus.INVALID_SYNTAX, badChar.validation.status)
        assertTrue(badChar.validation.message.orEmpty().contains("@"), "Expected '@' in message, got: ${badChar.validation.message}")
        assertNotEquals("Проверьте оператор", badChar.validation.message)
        assertEquals(SourceRange(4, 5), badChar.validation.errorRange)

        val deep = "(".repeat(70) + "1+1" + ")".repeat(70)
        val deepPlan = ExpressionValidator.validatePlan(deep, ValidationMode.NUMERIC)
        assertEquals(ExpressionStatus.UNSUPPORTED, deepPlan.validation.status)
        assertTrue(deepPlan.validation.message.orEmpty().contains("64"), "Expected depth message, got: ${deepPlan.validation.message}")
        assertNotNull(deepPlan.validation.errorRange)

        val extraClose = ExpressionValidator.validatePlan("(2+3))", ValidationMode.NUMERIC)
        assertEquals(ExpressionStatus.INVALID_SYNTAX, extraClose.validation.status)
        assertEquals(SourceRange(5, 6), extraClose.validation.errorRange)
    }

    @Test fun mathFieldSerializerPinpointsErrorNodesAndFlatParenHighlights() {
        val doc = MathFieldDocument()
            .insertText("2")
            .insertText("+")
            .insertText("@")
        val plan = ExpressionValidator.validatePlan(MathFieldSerializer.serialize(doc), ValidationMode.NUMERIC)
        val errorNodes = MathFieldSerializer.matchingErrorNodes(doc, plan.validation.errorRange)
        assertTrue(errorNodes.isNotEmpty())
        assertTrue((emptyList<com.mathflow.app.input.MathSlotRef>() to 2) in errorNodes)

        val matchedNodes = listOf(MathOperator("("), MathNumber("2"), MathOperator("+"), MathNumber("3"), MathOperator(")"))
        val pair = findFlatParenHighlights(matchedNodes, cursorOffset = 1)
        assertEquals(mapOf(0 to true, 4 to true), pair)

        val unmatchedNodes = listOf(MathOperator("("), MathNumber("2"), MathOperator("+"), MathNumber("3"))
        val lone = findFlatParenHighlights(unmatchedNodes, cursorOffset = 1)
        assertEquals(mapOf(0 to false), lone)
    }

    // --- P0-5: Decimal Separator Sync ---

    @Test fun decimalSeparatorDotAndCommaInputAndAccessibilityAreConsistent() {
        val docDot = MathFieldDocument().insertText("1").insertText(".").insertText("5").insertText(".").insertText("2")
        assertEquals("1.52", MathFieldSerializer.serialize(docDot))
        val docComma = MathFieldDocument().insertText("1").insertText(",").insertText("5").insertText(",").insertText("2")
        assertEquals("1,52", MathFieldSerializer.serialize(docComma))

        assertEquals("2", evalPreview("${MathFieldSerializer.serialize(docDot)}+0.48", decSep = '.').primary)
        assertEquals("2", evalPreview("${MathFieldSerializer.serialize(docComma)}+0,48", decSep = ',').primary)

        assertEquals("десятичная точка", accessibleSymbolName("."))
        assertEquals("десятичная запятая", accessibleSymbolName(","))
    }

    // --- Task 5: Main Thread Offloading ---

    @Test fun cursorMovementDoesNotSynchronouslyReencodeDocument() {
        val vm = CalculatorViewModel()
        vm.mutate { it.insertText("12345") }
        val encodedBeforeMove = vm.encodedDocument
        vm.moveLeft()
        vm.moveLeft()
        assertEquals(encodedBeforeMove, vm.encodedDocument, "Cursor moves must not synchronously re-encode document")
        vm.flushEncodedDocumentNow()
        assertNotEquals(encodedBeforeMove, vm.encodedDocument, "flushEncodedDocumentNow must reflect updated cursor")
    }
}
