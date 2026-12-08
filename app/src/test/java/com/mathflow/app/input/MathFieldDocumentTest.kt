package com.mathflow.app.input

import com.mathflow.app.engine.LocalMathEngine
import com.mathflow.app.engine.MathResult
import com.mathflow.app.engine.NumericRequest
import com.mathflow.app.engine.RationalDisplay
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class MathFieldDocumentTest {
    @Test fun singleParenthesisSymbolsInsertWithoutPair() {
        val open = MathFieldDocument().insertParenthesisSymbol("(")
        assertEquals("(", MathFieldSerializer.serialize(open))
        val both = open.insertParenthesisSymbol(")")
        assertEquals("()", MathFieldSerializer.serialize(both))
    }

    @Test fun closeUnclosedParenthesesComplementsSingleOpenParenthesis() {
        val doc = MathFieldDocument()
            .insertText("2")
            .insertParenthesisSymbol("(")
            .insertText("3")
        assertEquals("2(3", MathFieldSerializer.serialize(doc))
        val closed = doc.closeUnclosedParentheses()
        assertEquals("2(3)", MathFieldSerializer.serialize(closed))
    }

    @Test fun parserAdapterRoundTripsSupportedNestedExpressions() {
        listOf("2*sin(x)+x^2", "-(2+3)/4", "sqrt(1+2)", "1/2+1/3").forEach { source ->
            val document = MathFieldSerializer.fromText(source)
            val serialized = MathFieldSerializer.serialize(document)
            assertEquals(source.replace(" ", ""), serialized.replace(" ", ""))
        }
    }

    @Test fun insertedFractionHasEditablePlaceholdersAndNavigation() {
        val fraction = MathFieldDocument().insertFraction(0)
        assertIs<MathFraction>(fraction.root.children.single())
        assertEquals("(□)/(□)", MathFieldSerializer.serialize(fraction, showPlaceholders = true))
        assertEquals(MathFieldSlot.DENOMINATOR, fraction.moveDown().cursor.slot)
        assertEquals(MathFieldSlot.NUMERATOR, fraction.moveDown().moveUp().cursor.slot)
        assertEquals(MathFieldSlot.ROOT, fraction.moveDown().moveRight().cursor.slot)
    }

    @Test fun insertsPowerRootAndRegisteredFunctions() {
        val power = MathFieldDocument().insertSuperscript(0)
        assertTrue(MathFieldSerializer.serialize(power, true).contains("□^(□)"))
        val root = MathFieldDocument().insertRoot(0)
        assertEquals("sqrt()", MathFieldSerializer.serialize(root))
        val function = MathFieldDocument().insertFunction("sin", 0)
        assertEquals("sin()", MathFieldSerializer.serialize(function))
        assertEquals(MathFieldDocument(), MathFieldDocument().insertFunction("unknown", 0))
    }

    @Test fun supportsNestedFractionsPowersRootsAndExactRationalEvaluation() {
        val controller = MathFieldController()
        // Build 15/25 using visual fraction lift
        controller.mutate { it.insertText("15").insertFractionAtCursor().insertText("25") }
        val serialized = controller.serialized()
        assertEquals("(15)/(25)", serialized)
        assertFalse(controller.document.hasPlaceholders())
        val result = LocalMathEngine.evaluateImmediate(NumericRequest(serialized)) as MathResult.ExactScalar
        assertEquals("3/5", result.value)
        assertEquals("0,6", RationalDisplay.decimalFor(result.value, ','))

        // Nested fraction: (1/2) / 3 = 1/6
        val nested = MathFieldController()
        nested.mutate {
            it.insertFractionAtCursor(liftPrecedingTerm = false)
                .insertText("1")
                .insertFractionAtCursor()
                .insertText("2")
        }
        // Navigate out of inner denominator to outer denominator
        nested.moveRight() // exits inner fraction -> end of outer numerator
        nested.moveRight() // enters outer denominator
        nested.mutate { it.insertText("3") }
        val nestedSerialized = nested.serialized()
        assertEquals("((1)/(2))/(3)", nestedSerialized)
        val nestedResult = LocalMathEngine.evaluateImmediate(NumericRequest(nestedSerialized)) as MathResult.ExactScalar
        assertEquals("1/6", nestedResult.value)

        // Root containing fraction: sqrt(9/4) = 3/2
        val rootFrac = MathFieldDocument()
            .insertRootAtCursor()
            .insertText("9")
            .insertFractionAtCursor()
            .insertText("4")
        val rootResult = LocalMathEngine.evaluateImmediate(NumericRequest(MathFieldSerializer.serialize(rootFrac))) as MathResult.ExactScalar
        assertEquals("3/2", rootResult.value)
    }

    @Test fun controllerSupportsUndoRedoBackspaceAndEquationFallback() {
        val controller = MathFieldController()
        controller.mutate { it.insertText("2").insertSuperscriptAtCursor().insertText("3") }
        assertEquals("2^(3)", controller.serialized())
        controller.mutate { it.backspace().backspace() }
        assertEquals("2", controller.serialized())
        controller.undo()
        assertEquals("2^(3)", controller.serialized())
        controller.redo()
        assertEquals("2", controller.serialized())

        val eq = MathFieldSerializer.fromTextOrPlain("2x+5=15")
        assertEquals("2x+5=15", MathFieldSerializer.serialize(eq))

        val withPlaceholder = MathFieldDocument().insertText("15").insertFractionAtCursor()
        val encoded = MathFieldDocumentCodec.encode(withPlaceholder)
        val decoded = MathFieldDocumentCodec.decode(encoded)
        assertEquals(withPlaceholder, decoded)
    }

    @Test fun smartFractionWrapCapturesMultiTokenTermsAndSkipsOperators() {
        val term2x = MathFieldDocument().insertText("2x").insertFractionAtCursor()
        assertEquals(MathFieldSlot.DENOMINATOR, term2x.cursor.slot)
        assertEquals("(2x)/(□)", MathFieldSerializer.serialize(term2x, showPlaceholders = true))

        val grouped = MathFieldDocument().insertText("(").insertText("a+b").moveRight().insertFractionAtCursor()
        assertEquals(MathFieldSlot.DENOMINATOR, grouped.cursor.slot)
        assertEquals("((a+b))/(□)", MathFieldSerializer.serialize(grouped, showPlaceholders = true))

        val afterOp = MathFieldDocument().insertText("2+").insertFractionAtCursor()
        assertEquals(MathFieldSlot.NUMERATOR, afterOp.cursor.slot)
        assertEquals("2+(□)/(□)", MathFieldSerializer.serialize(afterOp, showPlaceholders = true))

        val empty = MathFieldDocument().insertFractionAtCursor()
        assertEquals(MathFieldSlot.NUMERATOR, empty.cursor.slot)
        assertEquals("(□)/(□)", MathFieldSerializer.serialize(empty, showPlaceholders = true))
    }

    @Test fun smartBackspaceUnwrapsDenominatorRootAndEmptyPower() {
        // Backspace at start of empty denominator preserves numerator
        val emptyDenom = MathFieldDocument().insertText("15").insertFractionAtCursor().backspace()
        assertEquals(MathFieldSlot.ROOT, emptyDenom.cursor.slot)
        assertEquals("15", MathFieldSerializer.serialize(emptyDenom))

        // Backspace at start of non-empty denominator unwraps both numerator and denominator
        val nonEmptyDenom = MathFieldDocument().insertText("15").insertFractionAtCursor().insertText("25")
            .moveLeft().moveLeft().backspace()
        assertEquals(MathFieldSlot.ROOT, nonEmptyDenom.cursor.slot)
        assertEquals("1525", MathFieldSerializer.serialize(nonEmptyDenom))

        // Backspace in empty root removes wrapper
        val emptyRoot = MathFieldDocument().insertText("2+").insertRootAtCursor().backspace()
        assertEquals("2+", MathFieldSerializer.serialize(emptyRoot))

        // Backspace in empty exponent unwraps base
        val emptyPower = MathFieldDocument().insertText("2").insertSuperscriptAtCursor().backspace()
        assertEquals("2", MathFieldSerializer.serialize(emptyPower))

        // Cube root and square helpers
        val cube = MathFieldDocument().insertCubeRootAtCursor().insertText("27")
        assertEquals("cbrt(27)", MathFieldSerializer.serialize(cube))
        assertEquals(cube, MathFieldDocumentCodec.decode(MathFieldDocumentCodec.encode(cube)))

        val sq = MathFieldDocument().insertText("3").insertSquareAtCursor()
        assertEquals("3^(2)", MathFieldSerializer.serialize(sq))
    }

    @Test fun supportsLogBaseNthRootAnd2DSystemRoundTrip() {
        val nthRoot = MathFieldDocument().insertNthRootAtCursor().insertText("4").moveRight().insertText("16")
        assertEquals("root(4;16)", MathFieldSerializer.serialize(nthRoot))
        assertEquals(nthRoot, MathFieldDocumentCodec.decode(MathFieldDocumentCodec.encode(nthRoot)))
        val rootEval = LocalMathEngine.evaluateImmediate(NumericRequest(MathFieldSerializer.serialize(nthRoot))) as MathResult.ExactScalar
        assertEquals("2", rootEval.value)

        val logBase = MathFieldDocument().insertLogBaseAtCursor().insertText("2").moveRight().insertText("8")
        assertEquals("log(2;8)", MathFieldSerializer.serialize(logBase))
        assertEquals(logBase, MathFieldDocumentCodec.decode(MathFieldDocumentCodec.encode(logBase)))
        val logEval = LocalMathEngine.evaluateImmediate(NumericRequest(MathFieldSerializer.serialize(logBase))) as MathResult.ExactScalar
        assertEquals("3", logEval.value)

        val sys = MathFieldDocument()
            .insertText("2x+y=5")
            .insertSystemAtCursor()
            .insertText("x-y=1")
        assertEquals("2x+y=5\nx-y=1", MathFieldSerializer.serialize(sys))
        assertEquals(sys, MathFieldDocumentCodec.decode(MathFieldDocumentCodec.encode(sys)))

        // Add 3rd row, navigate Up/Down, remove 3rd row via backspace
        val withRow3 = sys.addSystemRow()
        assertTrue(MathFieldSerializer.serialize(withRow3).lines().size == 3)
        val backTo2 = withRow3.backspace()
        assertEquals("2x+y=5\nx-y=1", MathFieldSerializer.serialize(backTo2))
        // Restoring multiline plain text reconstructs MathSystem
        val restored = MathFieldSerializer.fromTextOrPlain("x+y=3\nx-y=1")
        assertIs<MathSystem>(restored.root.children.single())
    }

    @Test fun supportsCalculus2DNodesAndCodecRoundTrip() {
        val deriv = MathFieldDocument().insertDerivativeAtCursor().insertText("x^3")
        assertEquals("diff(x^(3);x)", MathFieldSerializer.serialize(deriv))
        assertEquals(deriv, MathFieldDocumentCodec.decode(MathFieldDocumentCodec.encode(deriv)))

        val indef = MathFieldDocument().insertIndefiniteIntegralAtCursor().insertText("sin(x)")
        assertEquals("int(sin(x);x)", MathFieldSerializer.serialize(indef))
        assertEquals(indef, MathFieldDocumentCodec.decode(MathFieldDocumentCodec.encode(indef)))

        val defInt = MathFieldDocument().insertDefiniteIntegralAtCursor().insertText("0").moveRight().insertText("1").moveRight().insertText("x^2")
        assertEquals("defint(x^(2);x;0;1)", MathFieldSerializer.serialize(defInt))
        assertEquals(defInt, MathFieldDocumentCodec.decode(MathFieldDocumentCodec.encode(defInt)))

        val lim = MathFieldDocument().insertLimitAtCursor().insertText("∞").moveRight().insertText("1/x")
        assertEquals("limit(1/x;x;∞)", MathFieldSerializer.serialize(lim))
        assertEquals(lim, MathFieldDocumentCodec.decode(MathFieldDocumentCodec.encode(lim)))
    }

    @Test fun supportsMatrixAndVector2DNodesAndCodecRoundTrip() {
        val mat = MathFieldDocument()
            .insertMatrixAtCursor(2, 2)
            .insertText("1").moveRight()
            .insertText("2").moveRight()
            .insertText("3").moveRight()
            .insertText("4")
        assertEquals("[[1;2];[3;4]]", MathFieldSerializer.serialize(mat))
        assertEquals(mat, MathFieldDocumentCodec.decode(MathFieldDocumentCodec.encode(mat)))

        // Grow and shrink dimensions bounded 1..4
        val grown = mat.addMatrixRowAt(emptyList(), 0).addMatrixColAt(emptyList(), 0)
        val grownNode = grown.root.children.single() as MathMatrix
        assertEquals(3, grownNode.rows)
        assertEquals(3, grownNode.cols)
        val shrunk = grown.removeMatrixRowAt(emptyList(), 0).removeMatrixColAt(emptyList(), 0)
        val shrunkNode = shrunk.root.children.single() as MathMatrix
        assertEquals(2, shrunkNode.rows)
        assertEquals(2, shrunkNode.cols)

        val vec = MathFieldDocument().insertVectorAtCursor(3)
            .insertText("1").moveRight()
            .insertText("2").moveRight()
            .insertText("3")
        assertEquals("vec(1;2;3)", MathFieldSerializer.serialize(vec))
        assertEquals(vec, MathFieldDocumentCodec.decode(MathFieldDocumentCodec.encode(vec)))
    }

    @Test fun ordinaryDivisionPrefersDecimalWhileFractionKeepsExact() {
        val vmDiv = com.mathflow.app.ui.CalculatorViewModel()
        vmDiv.mutate { it.insertText("6565÷57") }
        assertTrue(vmDiv.showDecimalPrimary)
        assertEquals("≈ 115,1754386", RationalDisplay.decimalFor("6565/57", ',', 8))

        val vmFrac = com.mathflow.app.ui.CalculatorViewModel()
        vmFrac.mutate { it.insertText("1").insertFractionAtCursor(liftPrecedingTerm = true).insertText("3") }
        assertTrue(!vmFrac.showDecimalPrimary)
    }

    @Test fun fuzz3000RandomEditsNeverCrashAndPreserveCodecRoundTrip() {
        val random = kotlin.random.Random(20261205)
        val controller = MathFieldController()
        val atoms = listOf("0", "1", "5", "9", ",", "+", "−", "×", "x", "y", "=", "≤", "i", "∞", "π", "Ans")
        val funcs = listOf("sin", "cos", "tan", "asin", "abs", "ln", "log10", "det", "inv", "norm")

        repeat(3_000) { step ->
            when (random.nextInt(31)) {
                in 0..5 -> controller.mutate { it.insertText(atoms[random.nextInt(atoms.size)]) }
                6 -> controller.mutate { it.insertFractionAtCursor(liftPrecedingTerm = true) }
                7 -> controller.mutate { it.insertSuperscriptAtCursor(liftPrecedingTerm = true) }
                8 -> controller.mutate { it.insertSquareAtCursor() }
                9 -> controller.mutate { it.insertRootAtCursor() }
                10 -> controller.mutate { it.insertCubeRootAtCursor() }
                11 -> controller.mutate { it.insertNthRootAtCursor() }
                12 -> controller.mutate { it.insertLogBaseAtCursor() }
                13 -> controller.mutate { it.insertSystemAtCursor() }
                14 -> controller.mutate { it.insertDerivativeAtCursor() }
                15 -> controller.mutate { it.insertIndefiniteIntegralAtCursor() }
                16 -> controller.mutate { it.insertDefiniteIntegralAtCursor() }
                17 -> controller.mutate { it.insertLimitAtCursor() }
                18 -> controller.mutate { it.insertFunctionAtCursor(funcs[random.nextInt(funcs.size)]) }
                19 -> controller.mutate { it.insertParenthesisPair() }
                20 -> controller.moveLeft()
                21 -> controller.moveRight()
                22 -> if (random.nextBoolean()) controller.moveUp() else controller.moveDown()
                23 -> controller.mutate { it.backspace() }
                24 -> when (random.nextInt(3)) {
                    0 -> controller.undo()
                    1 -> controller.redo()
                    else -> if (step % 97 == 0) controller.mutate { MathFieldDocument() } else controller.mutate { it.toggleSign() }
                }
                25 -> controller.mutate { it.insertMatrixAtCursor(2, 2) }
                26 -> controller.mutate { it.insertVectorAtCursor(3) }
                27 -> controller.mutate { it.insertSumAtCursor() }
                28 -> controller.mutate { it.insertProductAtCursor() }
                29 -> controller.mutate { it.insertDerivativeAtCursor(order = 2, editableOrder = true) }
                30 -> controller.mutate { it.insertLimitAtCursor(com.mathflow.app.engine.LimitDirection.RIGHT) }
            }
            val doc = controller.document
            // Guard against unbounded growth in pure random fuzzing
            if (MathFieldSerializer.serialize(doc).length > 200) {
                controller.mutate { MathFieldDocument() }
            }
            val current = controller.document
            val encoded = MathFieldDocumentCodec.encode(current)
            val decoded = MathFieldDocumentCodec.decode(encoded)
            assertEquals(current, decoded, "Codec round-trip mismatch at step $step")
        }
    }

    @Test fun relationalOperatorsBlockedInsideFractionPowerAndRepeatedEquals() {
        // Blocked inside fraction numerator
        val inFrac = MathFieldDocument()
            .insertFractionAtCursor(liftPrecedingTerm = false)
            .insertText("x=1")
        assertEquals("(x1)/(□)", MathFieldSerializer.serialize(inFrac, showPlaceholders = true))

        // Blocked inside superscript exponent
        val inExp = MathFieldDocument()
            .insertText("x")
            .insertSuperscriptAtCursor(liftPrecedingTerm = true)
            .insertText("2=3")
        assertEquals("x^(23)", MathFieldSerializer.serialize(inExp))

        // Blocked duplicate '=' at root ('x===' -> 'x=')
        val duplicateEq = MathFieldDocument().insertText("x===5≤<2")
        assertEquals("x=52", MathFieldSerializer.serialize(duplicateEq))

        // Allowed once per row inside MathSystem
        val inSystem = MathFieldDocument()
            .insertSystemAtCursor()
            .insertText("x+y==3")
            .moveDown()
            .insertText("x-y==1")
        assertEquals("x+y=3\nx-y=1", MathFieldSerializer.serialize(inSystem))
    }
}
