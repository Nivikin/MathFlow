package com.mathflow.app.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class SymbolicAlgebraTest {
    @Test fun simplifyCombinesLikeTermsAndExactCoefficients() {
        assertEquals("5*x", SymbolicAlgebra.simplify("2x+3x").text)
        assertEquals("3*x", SymbolicAlgebra.simplify("5x-2x").text)
        assertEquals("6*x + 8", SymbolicAlgebra.simplify("2x+3+4x+5").text)
        assertEquals("x", SymbolicAlgebra.simplify("x+0").text)
        assertEquals("x", SymbolicAlgebra.simplify("1*x").text)
        assertEquals("0", SymbolicAlgebra.simplify("0*x").text)
        assertEquals("x^2", SymbolicAlgebra.simplify("x*x").text)
        assertEquals("1/2*x", SymbolicAlgebra.simplify("1/4x+1/4x").text)
    }

    @Test fun divisionByVariableIsNeverCancelled() {
        assertEquals("x / x", SymbolicAlgebra.simplify("x/x").text)
        assertEquals("0 * (1 / x)", SymbolicAlgebra.simplify("0*(1/x)").text)
        assertIs<DivisionByZero>(runCatching { SymbolicAlgebra.simplify("1/0") }.exceptionOrNull())
    }

    @Test fun expansionAndPolynomialRoundTripStayExact() {
        assertEquals("2*x + 6", SymbolicAlgebra.expand("2(x+3)").text)
        assertEquals("x^2 + 5*x + 6", SymbolicAlgebra.expand("(x+2)(x+3)").text)
        assertEquals("x^2 + 2*x + 1", SymbolicAlgebra.expand("(x+1)^2").text)
        assertEquals("a^2 - b^2", SymbolicAlgebra.expand("(a+b)(a-b)").text)
        val ast = ExpressionParser("1/2x^2-3/4").parse()
        assertEquals(Polynomial.fromAst(ast), Polynomial.fromAst(Polynomial.fromAst(ast).toAst()))
        val multivariate = Polynomial.fromAst(ExpressionParser("(a+b)^2").parse())
        assertEquals(3, multivariate.terms.size)
        assertEquals(Rational.of(2), multivariate.terms[Monomial.of(mapOf("a" to 1, "b" to 1))])
        assertEquals(Rational.ZERO, multivariate.evaluate(mapOf("a" to Rational.of(2), "b" to Rational.of(-2))))
    }

    @Test fun factorizerOnlyReturnsVerifiedExactForms() {
        val difference = Factorizer.factor("x^2-9")
        assertTrue(difference.factoredSuccessfully)
        assertEquals("(x - 3)*(x + 3)", difference.factored)
        assertEquals("2*x*(x + 2)", Factorizer.factor("2x^2+4x").factored)
        val quadratic = Factorizer.factor("x^2+5x+6")
        assertTrue(quadratic.factored.contains("(x + 2)*(x + 3)"), quadratic.toString())
        assertFalse(Factorizer.factor("x^2+1").factoredSuccessfully)
        assertEquals("x^2+1", Factorizer.factor("x^2+1").factored)
        val source = Polynomial.fromAst(ExpressionParser("x^2+5x+6").parse())
        val factored = Polynomial.fromAst(ExpressionParser(quadratic.factored).parse())
        assertEquals(source, factored)
    }

    @Test fun linearAndQuadraticEquationsCoverExactAndDegenerateCases() {
        assertEquals("5", (EquationSolver.solve("2x+5=15").solutions as EquationSolutionSet.Roots).roots.single().let { (it as EquationRoot.Exact).value.toString() })
        assertEquals("1/3", ((EquationSolver.solve("3x=1").solutions as EquationSolutionSet.Roots).roots.single() as EquationRoot.Exact).value.toString())
        val roots = EquationSolver.solve("x^2-5x+6=0").solutions as EquationSolutionSet.Roots
        assertEquals(listOf("2", "3"), roots.roots.map { (it as EquationRoot.Exact).value.toString() })
        val sourcePolynomial = EquationParser.parse("x^2-5x+6=0").normalized
        assertTrue(roots.roots.all { root -> sourcePolynomial.evaluate(mapOf("x" to (root as EquationRoot.Exact).value)) == Rational.ZERO })
        assertEquals(listOf("-2", "2"), (EquationSolver.solve("x^2-4=0").solutions as EquationSolutionSet.Roots).roots.map { (it as EquationRoot.Exact).value.toString() })
        val repeated = EquationSolver.solve("x^2+2x+1=0").solutions as EquationSolutionSet.Roots
        assertEquals("-1", (repeated.roots.single() as EquationRoot.Exact).value.toString())
        assertEquals(2, repeated.roots.single().multiplicity)
        assertIs<EquationSolutionSet.NoRealSolutions>(EquationSolver.solve("x^2+1=0").solutions)
        assertIs<EquationSolutionSet.InfiniteSolutions>(EquationSolver.solve("x=x").solutions)
        assertIs<EquationSolutionSet.NoSolutions>(EquationSolver.solve("x+1=x").solutions)
        assertEquals("-2", ((EquationSolver.solve("0x^2+2x+4=0").solutions as EquationSolutionSet.Roots).roots.single() as EquationRoot.Exact).value.toString())
        assertEquals(listOf("1", "2"), (EquationSolver.solve("1/2x^2-3/2x+1=0").solutions as EquationSolutionSet.Roots).roots.map { (it as EquationRoot.Exact).value.toString() })
    }

    @Test fun irrationalRootsAndInvalidEquationsAreExplicit() {
        val roots = EquationSolver.solve("x^2-2=0").solutions as EquationSolutionSet.Roots
        assertTrue(roots.roots.all { it is EquationRoot.Approximate })
        assertEquals(-kotlin.math.sqrt(2.0), (roots.roots.first() as EquationRoot.Approximate).value, 1e-10)
        val cubic = EquationSolver.solve("x^3=1").solutions as EquationSolutionSet.Roots
        assertEquals("1", (cubic.roots.single() as EquationRoot.Exact).value.toString())
        assertIs<SyntaxError>(runCatching { EquationSolver.solve("x=1=2") }.exceptionOrNull())
        val multi = EquationSolver.solve("x+y=1")
        assertEquals("y", multi.variable)
        assertEquals("y = −x + 1", multi.summary)
        assertIs<UnsupportedOperation>(runCatching { EquationSolver.solve("x/x=1") }.exceptionOrNull())
        assertIs<ExpressionTooComplex>(runCatching { SymbolicAlgebra.expand("x^65") }.exceptionOrNull())
    }

    @Test fun multivariableEquationsSolveForPreferredAndAlternateVariables() {
        val parabola = EquationSolver.solve("x = y^2")
        assertEquals("y", parabola.variable)
        assertEquals("y = ±√x", parabola.summary)
        assertEquals("x = y²", parabola.alternateVariableSolutions["x"])
        assertEquals("x = y²", EquationSolver.solve("x = y^2", variableHint = "x").summary)

        val line = EquationSolver.solve("2x + 3y = 6")
        assertEquals("y", line.variable)
        assertEquals("y = −2/3·x + 2", line.summary)
        assertEquals("x = −3/2·y + 3", line.alternateVariableSolutions["x"])
        assertEquals("x = −3/2·y + 3", EquationSolver.solve("2x + 3y = 6", variableHint = "x").summary)

        val circle = EquationSolver.solve("x^2 + y^2 = 9")
        assertEquals("y", circle.variable)
        assertEquals("y = ±√(9 − x²)", circle.summary)
    }

    @Test fun complexImaginaryUnitEquationsSolveCleanly() {
        val pureI = EquationSolver.solve("y = i")
        assertEquals("y", pureI.variable)
        assertEquals("y = i", pureI.summary)

        val linearComplex = EquationSolver.solve("y = x*i")
        assertEquals("y", linearComplex.variable)
        assertEquals("y = ix", linearComplex.summary)
        assertEquals("x = −iy", linearComplex.alternateVariableSolutions["x"])
        assertEquals("x = −iy", EquationSolver.solve("y = x*i", variableHint = "x").summary)
    }

    @Test fun registryIsSharedAndUnsupportedNumericFunctionsStayExplicit() {
        assertTrue(FunctionRegistry.isFunction("cot"))
        assertEquals("tan", FunctionRegistry.canonicalFunctionName("tg"))
        assertTrue(FunctionRegistry.isConstant("Ans"))
        val parsed = ExpressionParser("2sin(x)+2pi").parse()
        assertIs<BinaryExpression>(parsed)
        assertIs<MathResult.ApproximateScalar>(LocalMathEngine.evaluateImmediate(NumericRequest("cot(1)")))
        assertIs<MathResult.Failure>(LocalMathEngine.evaluateImmediate(NumericRequest("unknownFunc(1)")))
    }
}

