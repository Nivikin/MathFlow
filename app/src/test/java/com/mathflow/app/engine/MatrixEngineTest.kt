package com.mathflow.app.engine

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class MatrixEngineTest {
    private fun eval(expr: String): MathResult =
        NumericExpressionEngine.evaluate(NumericRequest(expr))

    @Test
    fun basicMatrixOperationsAndFunctionsWorkExactly() {
        val sum = assertIs<MathResult.Matrix>(eval("[[1;2];[3;4]] + [[5;6];[7;8]]"))
        assertEquals(listOf(listOf("6", "8"), listOf("10", "12")), sum.rows)

        val prod = assertIs<MathResult.Matrix>(eval("[[1;2];[3;4]] * [[2;0];[1;2]]"))
        assertEquals(listOf(listOf("4", "4"), listOf("10", "8")), prod.rows)

        val scaled = assertIs<MathResult.Matrix>(eval("2 * [[1/2; 3/4]; [1; -2]]"))
        assertEquals(listOf(listOf("1", "3/2"), listOf("2", "-4")), scaled.rows)

        val inv = assertIs<MathResult.Matrix>(eval("inv([[4;7];[2;6]])"))
        assertEquals(listOf(listOf("3/5", "-7/10"), listOf("-1/5", "2/5")), inv.rows)
        assertEquals("1/10", inv.determinant)
        assertEquals(2, inv.rank)
        assertEquals("1", inv.trace)

        val powNeg = assertIs<MathResult.Matrix>(eval("([[4;7];[2;6]])^(-1)"))
        assertEquals(inv.rows, powNeg.rows)

        val pow2 = assertIs<MathResult.Matrix>(eval("([[1;1];[0;1]])^3"))
        assertEquals(listOf(listOf("1", "3"), listOf("0", "1")), pow2.rows)

        val trans = assertIs<MathResult.Matrix>(eval("trans([[1;2;3];[4;5;6]])"))
        assertEquals(listOf(listOf("1", "4"), listOf("2", "5"), listOf("3", "6")), trans.rows)

        val det = assertIs<MathResult.ExactScalar>(eval("det([[1;2;3];[0;4;5];[1;0;6]])"))
        assertEquals("22", det.value)

        val rk = assertIs<MathResult.ExactScalar>(eval("rank([[1;2;3];[2;4;6];[0;1;1]])"))
        assertEquals("2", rk.value)

        val tr = assertIs<MathResult.ExactScalar>(eval("trace([[2;5];[-1;7]])"))
        assertEquals("9", tr.value)
    }

    @Test
    fun singularAndMismatchedMatricesReportClearErrors() {
        val singular = assertIs<MathResult.Failure>(eval("inv([[1;2];[2;4]])"))
        assertTrue(singular.message.contains("вырождена", ignoreCase = true))

        val nonSquareDet = assertIs<MathResult.Failure>(eval("det([[1;2;3];[4;5;6]])"))
        assertTrue(nonSquareDet.message.contains("квадрат", ignoreCase = true))

        val badMul = assertIs<MathResult.Failure>(eval("[[1;2;3];[4;5;6]] * [[1;2];[3;4]]"))
        assertTrue(badMul.message.contains("Несовместимые", ignoreCase = true))
    }

    @Test
    fun propertyBasedRandom2x2And3x3MatricesSatisfyAlgebraicIdentities() {
        val rng = Random(202609)
        var verified2x2 = 0
        var verified3x3 = 0

        fun matExpr(m: ExactMatrix): String =
            "[" + m.cells.joinToString(";") { row -> "[" + row.joinToString(";") { it.toString() } + "]" } + "]"

        // 2x2 invertible matrices
        repeat(40) {
            val a = ExactMatrix(2, 2, List(2) { List(2) { Rational.of(rng.nextInt(-5, 6).toLong()) } })
            val b = ExactMatrix(2, 2, List(2) { List(2) { Rational.of(rng.nextInt(-5, 6).toLong()) } })
            if (a.determinant() != Rational.ZERO) {
                val invA = a.inverse()
                assertEquals(ExactMatrix.identity(2), a * invA)
                assertEquals(ExactMatrix.identity(2), invA * a)
                assertEquals(a.determinant() * b.determinant(), (a * b).determinant())
                assertEquals(a, a.transpose().transpose())
                assertEquals(a.trace(), a.transpose().trace())
                assertEquals(2, a.rank())
                // Verify through parser/evaluator round-trip
                val prodRes = assertIs<MathResult.Matrix>(eval("${matExpr(a)} * inv(${matExpr(a)})"))
                assertEquals(listOf(listOf("1", "0"), listOf("0", "1")), prodRes.rows)
                verified2x2++
            }
        }

        // 3x3 invertible matrices
        repeat(35) {
            val a = ExactMatrix(3, 3, List(3) { List(3) { Rational.of(rng.nextInt(-4, 5).toLong()) } })
            val b = ExactMatrix(3, 3, List(3) { List(3) { Rational.of(rng.nextInt(-4, 5).toLong()) } })
            if (a.determinant() != Rational.ZERO) {
                val invA = a.inverse()
                assertEquals(ExactMatrix.identity(3), a * invA)
                assertEquals(ExactMatrix.identity(3), invA * a)
                assertEquals(a.determinant() * b.determinant(), (a * b).determinant())
                assertEquals(a, a.transpose().transpose())
                assertEquals(3, a.rank())
                assertNotEquals(Rational.ZERO, a.determinant())
                verified3x3++
            }
        }

        assertTrue(verified2x2 >= 25)
        assertTrue(verified3x3 >= 20)
    }
}
