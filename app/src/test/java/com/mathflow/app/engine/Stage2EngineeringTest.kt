package com.mathflow.app.engine

import com.mathflow.app.data.AppSettings
import com.mathflow.app.ui.BitwiseEngine
import com.mathflow.app.ui.CalculatorKeyboardMode
import com.mathflow.app.ui.CalculatorViewModel
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

class Stage2EngineeringTest {

    // --- 1. NORM / FIX / SCI / ENG formatting modes ---

    @Test
    fun numberFormatModesFormatFixSciEngCorrectly() {
        assertEquals("12,35", MathDisplayFormatter.formatNumberByMode(12.3456, NumberFormatMode.FIX, 2, ','))
        assertEquals("5,000", MathDisplayFormatter.formatNumberByMode(5.0, NumberFormatMode.FIX, 3, ','))
        assertEquals("1,235 × 10⁴", MathDisplayFormatter.formatNumberByMode(12345.0, NumberFormatMode.SCI, 3, ','))
        assertEquals("12,35 × 10³", MathDisplayFormatter.formatNumberByMode(12345.0, NumberFormatMode.ENG, 3, ','))
        assertEquals("450 × 10⁻⁶", MathDisplayFormatter.formatNumberByMode(0.00045, NumberFormatMode.ENG, 3, ','))

        val sciRes = NumericExpressionEngine.evaluate(
            NumericRequest("12345", AngleMode.DEG, precision = 3, numberFormatMode = NumberFormatMode.SCI)
        )
        assertIs<MathResult.ApproximateScalar>(sciRes)
        assertTrue(sciRes.formatted.contains("10⁴"), "Expected SCI exponent 10⁴, got: ${sciRes.formatted}")

        val fixRes = NumericExpressionEngine.evaluate(
            NumericRequest("5", AngleMode.DEG, precision = 4, numberFormatMode = NumberFormatMode.FIX)
        )
        assertIs<MathResult.ApproximateScalar>(fixRes)
        assertEquals("5.0000", fixRes.formatted)
    }

    // --- 2. AngleMode.GRAD ---

    @Test
    fun gradAngleModeExactAndNumericTrig() {
        val sin100 = NumericExpressionEngine.evaluate(NumericRequest("sin(100)", AngleMode.GRAD, 8))
        assertIs<MathResult.ApproximateScalar>(sin100)
        assertTrue(abs(sin100.value - 1.0) < 1e-12)

        val cos100 = NumericExpressionEngine.evaluate(NumericRequest("cos(100)", AngleMode.GRAD, 8))
        assertIs<MathResult.ApproximateScalar>(cos100)
        assertTrue(abs(cos100.value) < 1e-12)

        val tan50 = NumericExpressionEngine.evaluate(NumericRequest("tan(50)", AngleMode.GRAD, 8))
        assertIs<MathResult.ApproximateScalar>(tan50)
        assertTrue(abs(tan50.value - 1.0) < 1e-12)

        val asin1 = NumericExpressionEngine.evaluate(NumericRequest("asin(1)", AngleMode.GRAD, 8))
        assertIs<MathResult.ApproximateScalar>(asin1)
        assertTrue(abs(asin1.value - 100.0) < 1e-12)

        // Postfix ° inside GRAD mode converts 90° -> 100 grad -> sin = 1
        val sin90DegInGrad = NumericExpressionEngine.evaluate(NumericRequest("sin(90°)", AngleMode.GRAD, 8))
        assertIs<MathResult.ApproximateScalar>(sin90DegInGrad)
        assertTrue(abs(sin90DegInGrad.value - 1.0) < 1e-12)
    }

    // --- 3. DMS <-> DD ---

    @Test
    fun dmsConversionRoundTripsCleanly() {
        val dd = MathDisplayFormatter.dmsToDecimal(45.0, 30.0, 15.0)
        assertTrue(abs(dd - 45.5041666667) < 1e-8)
        assertEquals("45° 30′ 15″", MathDisplayFormatter.formatDms(dd, ','))
        assertEquals("−12° 30′ 0″", MathDisplayFormatter.formatDms(-12.5, ','))
    }

    // --- 4. Quick Memory M+ / M- / MR / MC ---

    @Test
    fun memoryRegisterAddSubtractRecallClearWorks() = runBlocking {
        val vm = CalculatorViewModel()
        var persisted = ""
        vm.mutate { it.insertText("10+5") }
        vm.performCalculate {}
        assertTrue(vm.memoryAdd { persisted = it })
        assertEquals("15", persisted)

        vm.clearAll()
        vm.mutate { it.insertText("2+3") }
        vm.performCalculate {}
        assertTrue(vm.memorySubtract { persisted = it })
        assertEquals("10", persisted)

        vm.clearAll()
        assertTrue(vm.memoryRecall())
        assertEquals("10", vm.serializedExpression)

        vm.memoryClear { persisted = it }
        assertEquals("", persisted)
        assertEquals("", vm.memoryValue)
    }

    // --- 5. Implicit multiplication precedence toggle: 6/2(1+2) = 9 vs 1 ---

    @Test
    fun implicitMultiplicationPrecedenceToggle() {
        val standard = NumericExpressionEngine.evaluate(
            NumericRequest("6/2(1+2)", AngleMode.DEG, implicitMultHigherPrecedence = false)
        )
        assertIs<MathResult.ExactScalar>(standard)
        assertEquals("9", standard.value)

        val textbook = NumericExpressionEngine.evaluate(
            NumericRequest("6/2(1+2)", AngleMode.DEG, implicitMultHigherPrecedence = true)
        )
        assertIs<MathResult.ExactScalar>(textbook)
        assertEquals("1", textbook.value)
    }

    // --- 6. SOLVE: Cardano Cubic & Numerical Brent + Newton ---

    @Test
    fun cubicEquationSolverHandlesRationalAndCardanoRoots() {
        // (x - 1)(x - 2)(x + 3) = x^3 - 7x + 6 = 0
        val rationalCubic = EquationSolver.solve("x^3 - 7*x + 6 = 0")
        val set1 = assertIs<EquationSolutionSet.Roots>(rationalCubic.solutions)
        val vals1 = set1.roots.map { (it as EquationRoot.Exact).value.toDoubleChecked() }.sorted()
        assertEquals(listOf(-3.0, 1.0, 2.0), vals1)

        // Irreducible Cardano cubic with 1 real root: x^3 + x - 1 = 0 -> x ≈ 0.6823278
        val cardano1 = EquationSolver.solve("x^3 + x - 1 = 0")
        val set2 = assertIs<EquationSolutionSet.Roots>(cardano1.solutions)
        assertEquals(1, set2.roots.size)
        val r2 = (set2.roots.single() as EquationRoot.Approximate).value
        assertTrue(abs(r2 * r2 * r2 + r2 - 1.0) < 1e-9, "Residual too large for root $r2")

        // Irreducible casus irreducibilis (3 real roots via Viète): x^3 - 3x - 1 = 0
        val viete3 = EquationSolver.solve("x^3 - 3*x - 1 = 0")
        val set3 = assertIs<EquationSolutionSet.Roots>(viete3.solutions)
        assertEquals(3, set3.roots.size)
        set3.roots.forEach { root ->
            val rv = (root as EquationRoot.Approximate).value
            assertTrue(abs(rv * rv * rv - 3.0 * rv - 1.0) < 1e-9)
        }
    }

    @Test
    fun numericalSolverSolvesTranscendentalAndHigherDegreeEquations() {
        // Dottie number: cos(x) = x in RAD -> x ≈ 0.7390851332
        val dottie = EquationSolver.solve("cos(x) = x", angleMode = AngleMode.RAD)
        val set1 = assertIs<EquationSolutionSet.Roots>(dottie.solutions)
        val x1 = (set1.roots.single() as EquationRoot.Approximate).value
        assertTrue(abs(x1 - 0.7390851332) < 1e-6, "Expected Dottie root ~0.739085, got $x1")

        // Quintic Bring radical: x^5 - x - 1 = 0 -> x ≈ 1.16730398
        val quintic = EquationSolver.solve("x^5 - x - 1 = 0", angleMode = AngleMode.RAD)
        val set2 = assertIs<EquationSolutionSet.Roots>(quintic.solutions)
        val x2 = (set2.roots.single() as EquationRoot.Approximate).value
        assertTrue(abs(x2 - 1.167303978) < 1e-6, "Expected ~1.167304, got $x2")

        // Also passes validation in ALGEBRA mode!
        val preview = CalculatorViewModel.validateAndEvaluate(
            expression = "cos(x) = x",
            angleMode = "RAD",
            mode = CalculatorKeyboardMode.ALGEBRA,
            validationMode = ValidationMode.ALGEBRA
        )
        assertTrue(preview.validation.canEvaluate)
        assertIs<MathResult.Equation>(preview.result)
    }

    // --- 7. Gamma & Fractional Factorial ---

    @Test
    fun gammaAndFractionalFactorialWorkAndRejectNegativeIntegers() {
        val g5 = NumericExpressionEngine.evaluate(NumericRequest("gamma(5)"))
        assertIs<MathResult.ApproximateScalar>(g5)
        assertTrue(abs(g5.value - 24.0) < 1e-10)

        val gHalf = NumericExpressionEngine.evaluate(NumericRequest("gamma(0.5)"))
        assertIs<MathResult.ApproximateScalar>(gHalf)
        assertTrue(abs(gHalf.value - sqrt(PI)) < 1e-10)

        // 2.5! = Γ(3.5) = 15/8 * sqrt(pi) ≈ 3.3233509704478426
        val factFrac = NumericExpressionEngine.evaluate(NumericRequest("2.5!"))
        assertIs<MathResult.ApproximateScalar>(factFrac)
        assertTrue(abs(factFrac.value - (15.0 / 8.0) * sqrt(PI)) < 1e-10)

        // (-3)! must still fail cleanly
        val negInt = NumericExpressionEngine.evaluate(NumericRequest("(-3)!"))
        assertIs<MathResult.Failure>(negInt)
    }

    // --- 8. Probability Distributions ---

    @Test
    fun probabilityDistributionsComputeAccurateValues() {
        val pdf0 = NumericExpressionEngine.evaluate(NumericRequest("normPdf(0)"))
        assertIs<MathResult.ApproximateScalar>(pdf0)
        assertTrue(abs(pdf0.value - 1.0 / sqrt(2.0 * PI)) < 1e-10)

        val cdf0 = NumericExpressionEngine.evaluate(NumericRequest("normCdf(0)"))
        assertIs<MathResult.ApproximateScalar>(cdf0)
        assertTrue(abs(cdf0.value - 0.5) < 1e-7)

        val cdf196 = NumericExpressionEngine.evaluate(NumericRequest("normCdf(1.95996398)"))
        assertIs<MathResult.ApproximateScalar>(cdf196)
        assertTrue(abs(cdf196.value - 0.975) < 1e-5)

        val inv = NumericExpressionEngine.evaluate(NumericRequest("invNorm(0.975)"))
        assertIs<MathResult.ApproximateScalar>(inv)
        assertTrue(abs(inv.value - 1.9599639845) < 1e-6)

        val binom = NumericExpressionEngine.evaluate(NumericRequest("binomPdf(3; 5; 0.5)"))
        assertIs<MathResult.ApproximateScalar>(binom)
        assertTrue(abs(binom.value - 0.3125) < 1e-10)

        val pois = NumericExpressionEngine.evaluate(NumericRequest("poissonPdf(2; 3)"))
        assertIs<MathResult.ApproximateScalar>(pois)
        assertTrue(abs(pois.value - 0.224041807655) < 1e-9)
    }

    // --- 9. Graph Value Table (Start/End/Step + f'(x)) ---

    @Test
    fun graphValueTableComputesFunctionAndDerivative() {
        val spec = GraphEngine.compile("x^2")
        assertNotNull(spec)
        val rows = GraphEngine.buildValueTableRange(spec, start = -2.0, end = 3.0, step = 1.0, angleMode = AngleMode.RAD)
        assertEquals(6, rows.size)
        val atThree = rows.last()
        assertEquals(3.0, atThree.x, 1e-9)
        assertEquals(9.0, atThree.y, 1e-9)
        assertTrue(abs(atThree.dy - 6.0) < 1e-5, "Expected f'(3) ≈ 6, got ${atThree.dy}")
    }

    // --- 10. All 45 CODATA Constants & Aliases ---

    @Test
    fun all45CodataConstantsAndAliasesParseAndEvaluate() {
        assertTrue(PhysicalConstants.all.size >= 45, "Expected >= 45 CODATA constants, got ${PhysicalConstants.all.size}")
        for (spec in PhysicalConstants.all) {
            val allTokens = listOf(spec.symbol) + spec.aliases.toList()
            for (tok in allTokens) {
                val res = NumericExpressionEngine.evaluate(NumericRequest(tok, AngleMode.DEG, 8))
                val actual = when (res) {
                    is MathResult.ExactScalar -> {
                        val parts = res.value.split('/')
                        if (parts.size == 2) parts[0].toBigDecimal().divide(parts[1].toBigDecimal(), java.math.MathContext.DECIMAL64).toDouble()
                        else res.value.toBigDecimal().toDouble()
                    }
                    is MathResult.ApproximateScalar -> res.value
                    else -> throw AssertionError("Failed to evaluate CODATA constant '$tok' (${spec.name}): $res")
                }
                val relErr = abs(actual - spec.approxValue) / abs(spec.approxValue).coerceAtLeast(1e-300)
                assertTrue(relErr < 1e-4, "Mismatch for '$tok': expected ${spec.approxValue}, got $actual")
            }
        }
    }

    // --- 11. 64-bit BASE-N ---

    @Test
    fun bitwise64BitHandlesUnsignedSignedMaskAndHexInput() {
        val max64 = BitwiseEngine.maskFor(64)
        assertEquals(-1L, max64)
        assertEquals("18446744073709551615", BitwiseEngine.formatDecimal(max64, 64, signed = false))
        assertEquals("-1", BitwiseEngine.formatDecimal(max64, 64, signed = true))
        assertEquals("0xFFFFFFFFFFFFFFFF", BitwiseEngine.formatHex(max64, 64))

        var reg = 0L
        "DEADBEEFCAFEBABE".forEach { ch ->
            reg = BitwiseEngine.appendHexDigit(reg, ch, 64)
        }
        assertEquals("0xDEADBEEFCAFEBABE", BitwiseEngine.formatHex(reg, 64))
        reg = BitwiseEngine.backspaceHexDigit(reg, 64)
        assertEquals("0x0DEADBEEFCAFEBAB", BitwiseEngine.formatHex(reg, 64))
    }

    // --- 12. Matrix RREF & 6x6 Linear System ---

    @Test
    fun matrixRrefAndSixBySixLinearSystemWork() {
        val rrefRes = NumericExpressionEngine.evaluate(
            NumericRequest("rref([[2; 4; 6]; [1; 3; 5]])")
        )
        assertIs<MathResult.Matrix>(rrefRes)
        assertEquals(listOf(listOf("1", "0", "-1"), listOf("0", "1", "2")), rrefRes.rows)

        // 6x6 linear system with exact unique solution: x=1, y=2, z=3, w=4, u=5, v=6
        val sys6 = """
            x + y + z + w + u + v = 21
            x - y + z - w + u - v = -3
            2*x + y - z + w - u + v = 6
            x + 2*y + z - w + u - v = 3
            x + y + 2*z + w - u + v = 14
            x + y + z + 2*w + u - v = 13
        """.trimIndent()
        val solved = LinearSystemSolver.solve(sys6)
        val unique = assertIs<SystemSolutionSet.Unique>(solved.solutions)
        assertEquals(Rational.of(1), unique.values["x"])
        assertEquals(Rational.of(2), unique.values["y"])
        assertEquals(Rational.of(3), unique.values["z"])
        assertEquals(Rational.of(4), unique.values["w"])
        assertEquals(Rational.of(5), unique.values["u"])
        assertEquals(Rational.of(6), unique.values["v"])
    }
}
