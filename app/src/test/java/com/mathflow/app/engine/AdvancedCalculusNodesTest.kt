package com.mathflow.app.engine

import com.mathflow.app.input.MathDerivative
import com.mathflow.app.input.MathFieldDocument
import com.mathflow.app.input.MathFieldDocumentCodec
import com.mathflow.app.input.MathFieldSerializer
import com.mathflow.app.input.MathIntegral
import com.mathflow.app.input.MathLimit
import com.mathflow.app.input.MathProduct
import com.mathflow.app.input.MathSum
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class AdvancedCalculusNodesTest {
    @Test fun evaluatesOneSidedAndTwoSidedLimits() {
        val rightLim = LocalMathEngine.evaluateImmediate(NumericRequest("limit(1/x; x; 0; right)", AngleMode.RAD)) as MathResult.CalculusResult
        assertEquals("+∞", rightLim.display)

        val leftLim = LocalMathEngine.evaluateImmediate(NumericRequest("limit(1/x; x; 0; left)", AngleMode.RAD)) as MathResult.CalculusResult
        assertEquals("−∞", leftLim.display)

        val bothLim = LocalMathEngine.evaluateImmediate(NumericRequest("limit(1/x; x; 0)", AngleMode.RAD))
        assertIs<MathResult.Undefined>(bothLim)
        assertTrue(bothLim.reason.contains("Предел не существует"))

        val sqrtRight = LocalMathEngine.evaluateImmediate(NumericRequest("limit(sqrt(x); x; 0; right)", AngleMode.RAD)) as MathResult.ExactScalar
        assertEquals("0", sqrtRight.value)

        val sqrtLeft = LocalMathEngine.evaluateImmediate(NumericRequest("limit(sqrt(x); x; 0; left)", AngleMode.RAD))
        assertIs<MathResult.Undefined>(sqrtLeft)
    }

    @Test fun evaluatesNthDerivativesUpToOrderFive() {
        val d3 = LocalMathEngine.evaluateImmediate(NumericRequest("diffn(x^4; x; 3)", AngleMode.RAD)) as MathResult.CalculusResult
        assertEquals("24 * x", d3.display)

        val d4Sin = LocalMathEngine.evaluateImmediate(NumericRequest("diffn(sin(x); x; 4)", AngleMode.RAD)) as MathResult.CalculusResult
        assertEquals("sin(x)", d4Sin.display)

        val unsupportedOrder = LocalMathEngine.evaluateImmediate(NumericRequest("diffn(x^6; x; 6)", AngleMode.RAD))
        assertIs<MathResult.Unsupported>(unsupportedOrder)
    }

    @Test fun evaluatesFiniteSumsProductsAndEnforcesCaps() {
        val sum14 = LocalMathEngine.evaluateImmediate(NumericRequest("sum(k; k; 1; 4)", AngleMode.RAD)) as MathResult.ExactScalar
        assertEquals("10", sum14.value)

        val harmonic = LocalMathEngine.evaluateImmediate(NumericRequest("sum(1/k; k; 1; 4)", AngleMode.RAD)) as MathResult.ExactScalar
        assertEquals("25/12", harmonic.value)

        val factorialProd = LocalMathEngine.evaluateImmediate(NumericRequest("prod(k; k; 1; 5)", AngleMode.RAD)) as MathResult.ExactScalar
        assertEquals("120", factorialProd.value)

        val emptySum = LocalMathEngine.evaluateImmediate(NumericRequest("sum(k; k; 5; 1)", AngleMode.RAD)) as MathResult.ExactScalar
        assertEquals("0", emptySum.value)

        val emptyProd = LocalMathEngine.evaluateImmediate(NumericRequest("prod(k; k; 5; 1)", AngleMode.RAD)) as MathResult.ExactScalar
        assertEquals("1", emptyProd.value)

        val tooLarge = LocalMathEngine.evaluateImmediate(NumericRequest("sum(k; k; 1; 10001)", AngleMode.RAD))
        assertIs<MathResult.Unsupported>(tooLarge)
    }

    @Test fun boundVariablesShadowPhysicalConstantsAndUserVariables() {
        // Bound 'c' must NOT resolve to speed of light
        val sumC = LocalMathEngine.evaluateImmediate(NumericRequest("sum(c; c; 1; 4)", AngleMode.RAD)) as MathResult.ExactScalar
        assertEquals("10", sumC.value)

        val diffC = LocalMathEngine.evaluateImmediate(NumericRequest("diff(c^2; c)", AngleMode.RAD)) as MathResult.CalculusResult
        assertEquals("2 * c", diffC.display)

        val defintG = LocalMathEngine.evaluateImmediate(NumericRequest("defint(g; g; 0; 2)", AngleMode.RAD)) as MathResult.ExactScalar
        assertEquals("2", defintG.value)

        // Bound 'k' must shadow user variable k = 99
        val userVars = mapOf("k" to UserVariable("k", "99", "99"))
        val shadowed = LocalMathEngine.evaluateImmediate(
            NumericRequest("sum(k; k; 1; 3)", AngleMode.RAD, variables = userVars)
        ) as MathResult.ExactScalar
        assertEquals("6", shadowed.value)
    }

    @Test fun preservesV2NodesAndDecodesLegacyCodecTags() {
        val doc = MathFieldDocument()
            .insertSumAtCursor()
            .insertText("1").moveRight()
            .insertText("4").moveRight()
            .insertText("k")
        assertIs<MathSum>(doc.root.children.single())
        assertEquals("sum(k;k;1;4)", MathFieldSerializer.serialize(doc))
        assertEquals(doc, MathFieldDocumentCodec.decode(MathFieldDocumentCodec.encode(doc)))

        val prodDoc = MathFieldDocument()
            .insertProductAtCursor()
            .insertText("1").moveRight()
            .insertText("3").moveRight()
            .insertText("k")
        assertIs<MathProduct>(prodDoc.root.children.single())
        assertEquals("prod(k;k;1;3)", MathFieldSerializer.serialize(prodDoc))
        assertEquals(prodDoc, MathFieldDocumentCodec.decode(MathFieldDocumentCodec.encode(prodDoc)))

        val derivNth = MathFieldDocument()
            .insertDerivativeAtCursor(order = 2, editableOrder = true)
            .insertText("2").moveRight()
            .insertText("x^3")
        assertEquals("diffn(x^(3);x;2)", MathFieldSerializer.serialize(derivNth))
        assertEquals(derivNth, MathFieldDocumentCodec.decode(MathFieldDocumentCodec.encode(derivNth)))

        val limRight = MathFieldDocument().insertLimitAtCursor(LimitDirection.RIGHT)
            .insertText("0").moveRight().insertText("1/x")
        assertEquals("limit(1/x;x;0;right)", MathFieldSerializer.serialize(limRight))
        assertEquals(limRight, MathFieldDocumentCodec.decode(MathFieldDocumentCodec.encode(limRight)))

        // Simulate legacy Room v4 encoded strings with 'D', 'I', 'L'
        val legacyDeriv = "@0#[1:D1:x[1:V1:x"
        val legacyDecD = MathFieldDocumentCodec.decode(legacyDeriv)
        assertNotNull(legacyDecD)
        assertIs<MathDerivative>(legacyDecD.root.children.single())
        assertEquals("diff(x;x)", MathFieldSerializer.serialize(legacyDecD))

        val legacyInt = "@0#[1:I1:x0[1:V1:x"
        val legacyDecI = MathFieldDocumentCodec.decode(legacyInt)
        assertNotNull(legacyDecI)
        assertIs<MathIntegral>(legacyDecI.root.children.single())
        assertEquals("int(x;x)", MathFieldSerializer.serialize(legacyDecI))

        val legacyLim = "@0#[1:L1:x[1:N1:0[1:V1:x"
        val legacyDecL = MathFieldDocumentCodec.decode(legacyLim)
        assertNotNull(legacyDecL)
        assertIs<MathLimit>(legacyDecL.root.children.single())
        assertEquals("limit(x;x;0)", MathFieldSerializer.serialize(legacyDecL))
    }
}
