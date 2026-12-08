package com.mathflow.app.engine

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LatexMathParserTest {

    @Test
    fun parsesFractionsWithAndWithoutBraces() {
        val withBraces = LatexMathParser.parse("""\frac { 5 } { 1 2 } - \frac { 1 } { 1 2 }""")
        assertNull(withBraces.error)
        assertEquals("5/12 - 1/12", withBraces.mathFlow)
        assertNotNull(withBraces.ast)

        val shorthand = LatexMathParser.parse("""\frac 3 5 + \frac 5 8""")
        assertNull(shorthand.error)
        assertEquals("3/5 + 5/8", shorthand.mathFlow)
    }

    @Test
    fun parsesSubscriptLogarithmsAndEvaluatesToOne() {
        val res = LatexMathParser.parse("""\log _ 5 1 5 \cdot ( 2 - \log _ { 1 5 } 4 5 )""")
        assertNull(res.error, "Unexpected error: ${res.error}, output=${res.mathFlow}")
        assertEquals("log(5; 15)*(2 - log(15; 45))", res.mathFlow)
        val evaluated = NumericExpressionEngine.evaluate(NumericRequest(res.mathFlow))
        val approx = kotlin.test.assertIs<MathResult.ApproximateScalar>(evaluated)
        assertEquals(1.0, approx.value, 1e-9)
    }

    @Test
    fun parsesRootsPowersTrigAndCalculusWithSemicolonSeparator() {
        val rootRes = LatexMathParser.parse("""\sqrt [ 3 ] { 8 } + \sqrt { 9 }""")
        assertNull(rootRes.error)
        assertEquals("root(3; 8) + sqrt(9)", rootRes.mathFlow)

        val trigRes = LatexMathParser.parse("""\sin ^ 2 ( x ) + \cos ^ 2 ( x ) = 1""")
        assertNull(trigRes.error)
        assertEquals("sin(x)^2 + cos(x)^2 = 1", trigRes.mathFlow)

        val intRes = LatexMathParser.parse("""\int _ 0 ^ 1 x ^ 2 d x""")
        assertNull(intRes.error, "error=${intRes.error}, out=${intRes.mathFlow}")
        assertEquals("defint(x^2; x; 0; 1)", intRes.mathFlow)

        val limRes = LatexMathParser.parse("""\lim _ { x \rightarrow \infty } \frac { 1 } { x }""")
        assertNull(limRes.error, "error=${limRes.error}, out=${limRes.mathFlow}")
        assertEquals("limit(1/x; x; ∞)", limRes.mathFlow)

        val sumRes = LatexMathParser.parse("""\sum _ { k = 1 } ^ { 5 } k ^ 2""")
        assertNull(sumRes.error, "error=${sumRes.error}, out=${sumRes.mathFlow}")
        assertEquals("sum(k^2; k; 1; 5)", sumRes.mathFlow)
    }

    @Test
    fun propertyBasedRandomLatexNeverCrashesParser() {
        val tokens = listOf(
            "\\frac", "\\sqrt", "\\sin", "\\cos", "\\log", "\\int", "\\sum", "\\lim",
            "\\pi", "\\infty", "\\cdot", "\\times", "\\div", "\\rightarrow", "\\pm",
            "{", "}", "(", ")", "[", "]", "|", "^", "_", "+", "-", "=", "<", ">",
            "0", "1", "2", "5", "x", "y", "d", " ", "\\unknown"
        )
        val rng = Random(42)
        repeat(250) {
            val len = rng.nextInt(0, 24)
            val raw = List(len) { tokens[rng.nextInt(tokens.size)] }.joinToString(" ")
            val result = LatexMathParser.parse(raw)
            // Must never throw an uncaught exception regardless of malformed syntax
            assertTrue(result.mathFlow.length >= 0)
        }
    }
}
