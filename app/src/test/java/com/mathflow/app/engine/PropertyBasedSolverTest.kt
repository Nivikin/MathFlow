package com.mathflow.app.engine

import java.math.BigInteger
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class PropertyBasedSolverTest {
    @Test fun radicalSimplificationCoversIntegersFractionsAndComplexForms() {
        assertEquals("2 * √2", SymbolicAlgebra.simplify("√8").text)
        assertEquals("2 * √3 / 5", SymbolicAlgebra.simplify("√(12/25)").text.replace("(", "").replace(")", ""))

        val sqrtNeg4 = RadicalMath.simplifySquareRootOfRational(Rational.of(-4), allowImaginary = true)
        assertEquals("2i", sqrtNeg4.format())

        val radEq = EquationSolver.solve("x^2 - 2 = 0")
        assertEquals("x = ±√2", radEq.summary)

        val complexEq = EquationSolver.solve("x^2 + 2x + 5 = 0")
        assertEquals("x = −1 ± 2i", complexEq.summary)
        val noReal = assertIs<EquationSolutionSet.NoRealSolutions>(complexEq.solutions)
        assertEquals(2, noReal.complexRoots.size)
        // Verify complex roots z = -1 ± 2i back into z^2 + 2z + 5 = 0
        for (sign in listOf(-1.0, 1.0)) {
            val re = -1.0
            val im = 2.0 * sign
            val zSqRe = re * re - im * im
            val zSqIm = 2 * re * im
            val totalRe = zSqRe + 2 * re + 5
            val totalIm = zSqIm + 2 * im
            assertTrue(abs(totalRe) < 1e-9 && abs(totalIm) < 1e-9)
        }
    }

    @Test fun rationalExpLogAndBiquadraticEquationsVerifyBackSubstitutionAndOdz() {
        // Biquadratic: x^4 - 5x^2 + 4 = 0 -> ±1, ±2
        val biq = EquationSolver.solve("x^4 - 5x^2 + 4 = 0")
        val biqRoots = (biq.solutions as EquationSolutionSet.Roots).roots
        val biqValues = biqRoots.map { (it as EquationRoot.Exact).value }
        assertEquals(listOf("-2", "-1", "1", "2"), biqValues.map { it.toString() })
        val biqEq = EquationParser.parse("x^4 - 5x^2 + 4 = 0")
        biqValues.forEach { r ->
            val v = r.toDoubleChecked()
            assertEquals(0.0, evalWithX(biqEq.left, v) - evalWithX(biqEq.right, v), 1e-9)
        }

        // Rational equation with extraneous root excluded by ODZ: (x^2 - 1)/(x - 1) = 0 -> x = -1 only (x != 1)
        val rat = EquationSolver.solve("(x^2 - 1)/(x - 1) = 0")
        val ratSet = assertIs<EquationSolutionSet.Roots>(rat.solutions)
        assertEquals(listOf("-1"), ratSet.roots.map { (it as EquationRoot.Exact).value.toString() })
        assertTrue(rat.domainRestrictions.any { "1" in it })

        // All roots excluded by ODZ -> NoSolutions: x/(x - 1) = 1/(x - 1)
        val allExcluded = EquationSolver.solve("x/(x - 1) = 1/(x - 1)")
        assertEquals(EquationSolutionSet.NoSolutions, allExcluded.solutions)

        // Exponential equations: 2^(x + 1) = 8 -> x = 2 ; 4^x = 2^(x + 3) -> x = 3
        val exp1 = EquationSolver.solve("2^(x+1)=8")
        assertEquals("x = 2", exp1.summary)
        val exp2 = EquationSolver.solve("4^x=2^(x+3)")
        assertEquals("x = 3", exp2.summary)

        // Logarithmic equations with ODZ check
        val log1 = EquationSolver.solve("log(2; x+3)=2")
        assertEquals("x = 1", log1.summary)
        val logInvalid = EquationSolver.solve("log(2; x-5)=log(2; 2x-3)")
        // x-5 = 2x-3 => x = -2, where x-5 = -7 <= 0 => NoSolutions!
        assertEquals(EquationSolutionSet.NoSolutions, logInvalid.solutions)
    }

    @Test fun propertyBasedRandomEquationsSatisfyBackSubstitution() {
        val random = Random(701)
        repeat(60) { idx ->
            val a = randomNonZero(random, 4)
            val b = random.nextInt(-8, 9)
            val c = random.nextInt(-8, 9)
            val source = "${a}x^2+(${b})x+(${c})=0"
            val parsed = EquationParser.parse(source)
            val result = EquationSolver.solve(source)
            when (val set = result.solutions) {
                is EquationSolutionSet.Roots -> {
                    assertTrue(set.roots.isNotEmpty(), "Case $idx had no roots")
                    set.roots.forEach { root ->
                        val x = when (root) {
                            is EquationRoot.Exact -> root.value.toDoubleChecked()
                            is EquationRoot.Approximate -> root.value
                        }
                        val lhs = evalWithX(parsed.left, x)
                        val rhs = evalWithX(parsed.right, x)
                        assertTrue(abs(lhs - rhs) < 1e-8, "Root $x failed for $source: diff=${lhs - rhs}")
                    }
                }
                is EquationSolutionSet.NoRealSolutions -> {
                    val disc = (b * b - 4 * a * c).toDouble()
                    assertTrue(disc < 0.0, "Expected disc < 0 for $source")
                    val re = -b / (2.0 * a)
                    val im = sqrt(-disc) / (2.0 * a)
                    val valRe = a * (re * re - im * im) + b * re + c
                    val valIm = a * (2.0 * re * im) + b * im
                    assertTrue(abs(valRe) < 1e-9 && abs(valIm) < 1e-9)
                }
                else -> Unit
            }
        }
    }

    @Test fun propertyBasedSystems2x2And3x3SatisfyBackSubstitution() {
        val random = Random(702)
        // 30 random 2x2 systems with known planted exact solution (sx, sy)
        repeat(30) {
            val sx = Rational.of(BigInteger.valueOf(random.nextInt(-6, 7).toLong()), BigInteger.valueOf(random.nextInt(1, 4).toLong()))
            val sy = Rational.of(BigInteger.valueOf(random.nextInt(-6, 7).toLong()), BigInteger.valueOf(random.nextInt(1, 4).toLong()))
            val a1 = randomNonZero(random, 5)
            val b1 = randomNonZero(random, 5)
            var a2 = randomNonZero(random, 5)
            var b2 = randomNonZero(random, 5)
            if (a1 * b2 - a2 * b1 == 0) b2 += 1
            val rhs1 = Rational.of(a1.toLong()) * sx + Rational.of(b1.toLong()) * sy
            val rhs2 = Rational.of(a2.toLong()) * sx + Rational.of(b2.toLong()) * sy
            val eqs = listOf("${a1}x+(${b1})y=$rhs1", "${a2}x+(${b2})y=$rhs2")
            val solved = LinearSystemSolver.solveEquations(eqs)
            val unique = assertIs<SystemSolutionSet.Unique>(solved.solutions)
            assertEquals(sx, unique.values["x"])
            assertEquals(sy, unique.values["y"])
        }

        // 20 random 3x3 invertible systems with planted (sx, sy, sz)
        repeat(20) {
            val sx = random.nextInt(-4, 5)
            val sy = random.nextInt(-4, 5)
            val sz = random.nextInt(-4, 5)
            // Build upper-triangular-plus-permutation nonsingular matrix so determinant != 0 guaranteed
            val r1 = intArrayOf(randomNonZero(random, 3), random.nextInt(-3, 4), random.nextInt(-3, 4))
            val r2 = intArrayOf(0, randomNonZero(random, 3), random.nextInt(-3, 4))
            val r3 = intArrayOf(0, 0, randomNonZero(random, 3))
            // Add row1 to row2 & row3 to scramble sparsity while keeping det unchanged != 0
            val m1 = r1
            val m2 = intArrayOf(r2[0] + r1[0], r2[1] + r1[1], r2[2] + r1[2])
            val m3 = intArrayOf(r3[0] + m2[0], r3[1] + m2[1], r3[2] + m2[2])
            val rows = listOf(m1, m2, m3).map { c ->
                val rhs = c[0] * sx + c[1] * sy + c[2] * sz
                "${c[0]}x+(${c[1]})y+(${c[2]})z=$rhs"
            }
            val solved = LinearSystemSolver.solveEquations(rows)
            val unique = assertIs<SystemSolutionSet.Unique>(solved.solutions)
            assertEquals(Rational.of(sx.toLong()), unique.values["x"])
            assertEquals(Rational.of(sy.toLong()), unique.values["y"])
            assertEquals(Rational.of(sz.toLong()), unique.values["z"])
        }

        // Inconsistent & infinite 2x2 systems
        assertEquals(SystemSolutionSet.NoSolutions, LinearSystemSolver.solve("x+y=2\nx+y=5").solutions)
        assertIs<SystemSolutionSet.InfiniteSolutions>(LinearSystemSolver.solve("x+y=2\n2x+2y=4").solutions)
    }

    @Test fun propertyBasedInequalitiesMatchDirectEvaluation() {
        val cases = listOf(
            "x^2 - 5x + 6 >= 0" to "x ∈ (−∞; 2] ∪ [3; +∞)",
            "x^2 - 4 < 0" to "x ∈ (−2; 2)",
            "2x + 4 <= 0" to "x ∈ (−∞; −2]",
            "x^2 + 1 > 0" to "x ∈ ℝ",
            "x^2 + 1 < 0" to "∅",
            "(x - 1)/(x - 3) >= 0" to "x ∈ (−∞; 1] ∪ (3; +∞)",
            "(x^2 - 5x + 6)/(x - 1) > 0" to "x ∈ (1; 2) ∪ (3; +∞)"
        )
        cases.forEach { (source, expectedInterval) ->
            val solved = InequalitySolver.solve(source)
            assertEquals(expectedInterval, solved.intervalNotation, "Mismatch for $source")
            val parsed = InequalityParser.parse(source)
            for (k in -10..10) {
                val x = k * 0.5 + 0.13 // avoid landing right on integer critical points
                val l = evalWithX(parsed.left, x)
                val r = evalWithX(parsed.right, x)
                if (l.isFinite() && r.isFinite()) {
                    val actualHolds = when (parsed.operator) {
                        InequalityOperator.LT -> l < r
                        InequalityOperator.GT -> l > r
                        InequalityOperator.LE -> l <= r
                        InequalityOperator.GE -> l >= r
                    }
                    assertEquals(actualHolds, solved.contains(x), "Sample x=$x mismatch for $source")
                }
            }
        }
    }

    @Test fun graphEngineFindsRootsIntersectionsAndDetectsAsymptotes() {
        val parabola = assertNotNull(GraphEngine.compile("x^2 - 4"))
        val pts = GraphEngine.findKeyPoints(parabola, -5.0, 5.0, -6.0, 6.0, AngleMode.DEG)
        assertTrue(pts.any { it.kind == GraphKeyPointKind.ROOT && abs(it.x + 2.0) < 1e-4 })
        assertTrue(pts.any { it.kind == GraphKeyPointKind.ROOT && abs(it.x - 2.0) < 1e-4 })
        assertTrue(pts.any { it.kind == GraphKeyPointKind.Y_INTERCEPT && abs(it.y + 4.0) < 1e-4 })

        val eq = assertNotNull(GraphEngine.compile("x^2 = x + 2"))
        val eqPts = GraphEngine.findKeyPoints(eq, -4.0, 4.0, -4.0, 6.0, AngleMode.DEG)
        assertTrue(eqPts.any { it.kind == GraphKeyPointKind.INTERSECTION && abs(it.x + 1.0) < 1e-4 && abs(it.y - 1.0) < 1e-4 })
        assertTrue(eqPts.any { it.kind == GraphKeyPointKind.INTERSECTION && abs(it.x - 2.0) < 1e-4 && abs(it.y - 4.0) < 1e-4 })

        // Asymptote break check for 1/x around x = 0
        val hyperbola = assertNotNull(GraphEngine.compile("1/x")) as CompiledGraphSpec.SingleFunction
        val leftY = GraphEngine.evalFast(hyperbola.body, -0.01, AngleMode.RAD)
        val rightY = GraphEngine.evalFast(hyperbola.body, 0.01, AngleMode.RAD)
        assertTrue(GraphEngine.shouldBreakCurve(leftY, rightY, -6.0, 6.0))
    }

    private fun evalWithX(node: ExpressionNode, x: Double): Double = GraphEngine.evalFast(node, x, AngleMode.RAD)

    private fun randomNonZero(random: Random, bound: Int): Int {
        var v = 0
        while (v == 0) v = random.nextInt(-bound, bound + 1)
        return v
    }
}
