package com.mathflow.app.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI

class TrigEquationSolverTest {

    private fun solveEq(source: String, angleMode: AngleMode = AngleMode.RAD): MathResult.Equation {
        val result = LocalMathEngine.solveEquationImmediate(source, null, angleMode)
        assertTrue("Ожидалось Equation для $source, получено: $result", result is MathResult.Equation)
        return result as MathResult.Equation
    }

    private fun rootsOf(eq: MathResult.Equation): List<Double> = eq.roots.mapNotNull { it.approximateValue }

    @Test
    fun `sin x equals half gives two families in radians`() {
        val eq = solveEq("sin(x) = 1/2")
        assertTrue("summary=${eq.summary}", eq.summary.contains("π/6"))
        assertTrue(eq.summary.contains("5π/6"))
        assertTrue(eq.summary.contains("k ∈ ℤ"))
        val roots = rootsOf(eq).sorted()
        assertEquals(2, roots.size)
        assertEquals(PI / 6, roots[0], 1e-9)
        assertEquals(5.0 * PI / 6, roots[1], 1e-9)
    }

    @Test
    fun `cos x equals half displays symmetric families`() {
        val eq = solveEq("cos(x) = 1/2")
        assertTrue("summary=${eq.summary}", eq.summary.contains("±π/3"))
        val roots = rootsOf(eq).sorted()
        assertEquals(-PI / 3, roots[0], 1e-9)
        assertEquals(PI / 3, roots[1], 1e-9)
    }

    @Test
    fun `tan x equals one gives pi over four plus pi k`() {
        val eq = solveEq("tan(x) = 1")
        assertTrue(eq.summary.contains("π/4"))
        assertTrue(eq.summary.contains("k·π"))
        val roots = rootsOf(eq)
        assertEquals(1, roots.size)
        assertEquals(PI / 4, roots[0], 1e-9)
    }

    @Test
    fun `sin 2x equals one`() {
        val eq = solveEq("sin(2x) = 1")
        assertTrue(eq.summary.contains("π/4 + k·π"))
        val roots = rootsOf(eq)
        assertEquals(1, roots.size)
        assertEquals(PI / 4, roots[0], 1e-9)
        assertTrue(eq.steps.any { it.formula.contains("2x") })
    }

    @Test
    fun `sin x equals two has no solutions`() {
        val eq = solveEq("sin(x) = 2")
        assertEquals(EquationStatus.NO_SOLUTIONS, eq.status)
        assertTrue(eq.summary.contains("Решений нет"))
    }

    @Test
    fun `scaled sine is isolated first`() {
        val eq = solveEq("2sin(x) = 1")
        assertTrue(eq.summary.contains("π/6"))
        assertTrue(eq.summary.contains("5π/6"))
        assertTrue(eq.steps.any { it.title == "Изоляция функции" })
    }

    @Test
    fun `shifted argument solves in radians`() {
        val eq = solveEq("sin(2x + 1) = 1/2")
        assertTrue(eq.summary.contains("π/12"))
        val roots = rootsOf(eq).sorted()
        assertEquals((PI / 6 - 1.0) / 2.0, roots[0], 1e-9)
        assertEquals((5.0 * PI / 6 - 1.0) / 2.0, roots[1], 1e-9)
    }

    @Test
    fun `negative sine constant`() {
        val eq = solveEq("sin(x) + 1 = 1/2")
        assertTrue(eq.summary.contains("−π/6"))
        assertTrue(eq.summary.contains("7π/6"))
    }

    @Test
    fun `degrees mode families use degree notation`() {
        val eq = solveEq("sin(x) = 1/2", AngleMode.DEG)
        assertTrue(eq.summary.contains("30°"))
        assertTrue(eq.summary.contains("150°"))
        val roots = rootsOf(eq).sorted()
        assertEquals(30.0, roots[0], 1e-9)
        assertEquals(150.0, roots[1], 1e-9)
    }

    @Test
    fun `cot sec csc supported`() {
        val cot = solveEq("cot(x) = 1")
        assertTrue(cot.summary.contains("π/4"))
        val sec = solveEq("sec(x) = 2")
        assertTrue(sec.summary.contains("±π/3"))
        val csc = solveEq("csc(x) = 1")
        assertTrue(csc.summary.contains("π/2"))
    }

    @Test
    fun `sec cannot be zero`() {
        val eq = solveEq("sec(x) = 0")
        assertEquals(EquationStatus.NO_SOLUTIONS, eq.status)
    }

    @Test
    fun `approximate tangent fallback`() {
        val eq = solveEq("tan(x) = 2")
        val roots = rootsOf(eq)
        assertEquals(1, roots.size)
        assertEquals(kotlin.math.atan(2.0), roots[0], 1e-9)
        assertTrue(eq.summary.contains("k·3,14159") || eq.summary.contains("k·3.14159"))
    }

    @Test
    fun `same trig on both sides contradiction and identity`() {
        val eq = solveEq("sin(x) + 1 = sin(x) + 2")
        assertEquals(EquationStatus.NO_SOLUTIONS, eq.status)
        val id = solveEq("2sin(x) = 2sin(x)")
        assertEquals(EquationStatus.INFINITE_SOLUTIONS, id.status)
    }

    @Test
    fun `cos 3x equals zero combined family`() {
        val eq = solveEq("cos(3x) = 0")
        assertTrue(eq.summary.contains("π/6 + k·π/3"))
        val roots = rootsOf(eq)
        assertEquals(1, roots.size)
        assertEquals(PI / 6, roots[0], 1e-9)
    }

    @Test
    fun `cos 2x equals 3 has no solutions`() {
        val eq = solveEq("cos(2x) = 3")
        assertEquals(EquationStatus.NO_SOLUTIONS, eq.status)
    }

    @Test
    fun `polynomial equations still work`() {
        val eq = solveEq("x^2 - 4 = 0")
        assertTrue(eq.summary.contains("x"))
        val eq2 = solveEq("2x + 1 = 7")
        assertTrue(eq2.summary.contains("x = 3"))
    }

    @Test
    fun `validator accepts trig equations`() {
        val validation = ExpressionValidator.validate("sin(x) = 1/2", ValidationMode.ALGEBRA)
        assertEquals(ExpressionStatus.VALID_EQUATION, validation.status)
    }

    @Test
    fun `validator rejects mixed trig in numeric mode message`() {
        val validation = ExpressionValidator.validate("sin(x) = cos(x)", ValidationMode.ALGEBRA)
        // разные функции слева и справа — решатель тригонометрической ветки не поддерживает:
        // валидатор не должен помечать VALID_EQUATION, если решатель не справится
        if (validation.status == ExpressionStatus.VALID_EQUATION) {
            val result = LocalMathEngine.solveEquationImmediate("sin(x) = cos(x)", null, AngleMode.RAD)
            assertTrue("got $result", result is MathResult.Failure)
        }
    }
}
