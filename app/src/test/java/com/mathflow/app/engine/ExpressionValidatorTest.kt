package com.mathflow.app.engine

import kotlin.test.Test
import kotlin.test.assertEquals

class ExpressionValidatorTest {
    @Test fun distinguishesEmptyIncompleteAndValidInput() {
        assertEquals(ExpressionStatus.EMPTY, ExpressionValidator.validate(" ").status)
        assertEquals(ExpressionStatus.INCOMPLETE, ExpressionValidator.validate("2+").status)
        assertEquals(ExpressionStatus.INCOMPLETE, ExpressionValidator.validate("sin(").status)
        assertEquals(ExpressionStatus.INCOMPLETE, ExpressionValidator.validate("(2+3").status)
        assertEquals(ExpressionStatus.VALID_EXPRESSION, ExpressionValidator.validate("2+3").status)
    }

    @Test fun blocksUnknownFunctionsAndInvalidOperatorChains() {
        assertEquals(ExpressionStatus.UNSUPPORTED, ExpressionValidator.validate("unknownFunction(x)", ValidationMode.ALGEBRA).status)
        assertEquals(ExpressionStatus.INVALID_SYNTAX, ExpressionValidator.validate("2**+x", ValidationMode.ALGEBRA).status)
        assertEquals(ExpressionStatus.UNSUPPORTED, ExpressionValidator.validate("2x", ValidationMode.NUMERIC).status)
        assertEquals(ExpressionStatus.VALID_SYMBOLIC, ExpressionValidator.validate("2x", ValidationMode.ALGEBRA).status)
    }

    @Test fun validatesEquationsByExistingEquationSolver() {
        assertEquals(ExpressionStatus.UNSUPPORTED, ExpressionValidator.validate("2x+5=15").status)
        assertEquals(ExpressionStatus.VALID_EQUATION, ExpressionValidator.validate("2x+5=15", ValidationMode.ALGEBRA).status)
        assertEquals(ExpressionStatus.VALID_SYSTEM, ExpressionValidator.validate("x=1\ny=2", ValidationMode.ALGEBRA).status)
        assertEquals(ExpressionStatus.VALID_SYSTEM, ExpressionValidator.validate("x=1\ny=2\nz=3\nw=4", ValidationMode.ALGEBRA).status)
        assertEquals(ExpressionStatus.UNSUPPORTED, ExpressionValidator.validate("x=1\ny=2\nz=3\nw=4\nu=5\nv=6\na=7", ValidationMode.ALGEBRA).status)
        assertEquals(ExpressionStatus.VALID_INEQUALITY, ExpressionValidator.validate("x^2-5x+6>=0", ValidationMode.ALGEBRA).status)
        assertEquals(ExpressionStatus.VALID_EQUATION, ExpressionValidator.validate("1/(x-1)=2", ValidationMode.ALGEBRA).status)
        assertEquals(ExpressionStatus.INVALID_SYNTAX, ExpressionValidator.validate("x=1=2", ValidationMode.ALGEBRA).status)
    }

    @Test fun detectsDomainErrorsAndBadFunctionArity() {
        assertEquals(ExpressionStatus.DOMAIN_ERROR, ExpressionValidator.validate("1/0").status)
        assertEquals(ExpressionStatus.DOMAIN_ERROR, ExpressionValidator.validate("sqrt(-1)").status)
        assertEquals(ExpressionStatus.UNSUPPORTED, ExpressionValidator.validate("sin(1;2)").status)
        assertEquals(ExpressionStatus.VALID_EXPRESSION, ExpressionValidator.validate("min(2;3)").status)
        assertEquals(ExpressionStatus.UNSUPPORTED, ExpressionValidator.validate("min()").status)
        assertEquals(ExpressionStatus.INVALID_SYNTAX, ExpressionValidator.validate("2+) ").status)
    }

    @Test fun distinguishesSystemsFromFunctionArgumentSeparators() {
        assertEquals(ExpressionStatus.UNSUPPORTED, ExpressionValidator.validate("x=1;y=2", ValidationMode.ALGEBRA).status)
        assertEquals(ExpressionStatus.VALID_EXPRESSION, ExpressionValidator.validate("max(1;2)").status)
    }

    @Test fun validatesAlphanumericFunctionNamesLikeLog10() {
        assertEquals(ExpressionStatus.VALID_EXPRESSION, ExpressionValidator.validate("log10(100)").status)
        assertEquals(ExpressionStatus.DOMAIN_ERROR, ExpressionValidator.validate("log10(0)").status)
    }

    @Test fun marksIncompleteUnaryAndDecimalAndBlocksUnsupportedNumericFunctions() {
        assertEquals(ExpressionStatus.INCOMPLETE, ExpressionValidator.validate("√").status)
        assertEquals(ExpressionStatus.INCOMPLETE, ExpressionValidator.validate(",").status)
        assertEquals(ExpressionStatus.INCOMPLETE, ExpressionValidator.validate("2+,").status)
        assertEquals(ExpressionStatus.VALID_EXPRESSION, ExpressionValidator.validate("cot(1)", ValidationMode.NUMERIC, checkNumericDomain = false).status)
        assertEquals(ExpressionStatus.UNSUPPORTED, ExpressionValidator.validate("unknownFunc(1)", ValidationMode.NUMERIC, checkNumericDomain = false).status)

        val plan = ExpressionValidator.validatePlan("2x+5=15", ValidationMode.ALGEBRA)
        assertEquals(ExpressionStatus.VALID_EQUATION, plan.validation.status)
        val solved = LocalMathEngine.solveParsedImmediate("2x+5=15", plan.leftPolynomial!!, plan.rightPolynomial!!) as MathResult.Equation
        assertEquals("x = 5", solved.summary)
    }
}
