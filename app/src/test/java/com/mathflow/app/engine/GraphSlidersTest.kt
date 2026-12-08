package com.mathflow.app.engine

import com.mathflow.app.ui.CalculatorViewModel
import kotlin.math.PI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class GraphSlidersTest {

    @Test
    fun extractsFreeSliderParametersExcludingVariablesAndConstants() {
        val spec = GraphEngine.compile("a*sin(b*x) + c + pi + e")!!
        val params = GraphEngine.extractSliderParameters(spec)
        assertEquals(listOf("a", "b", "c"), params)
    }

    @Test
    fun evaluatesParameterizedFunctionWithLiveSliderMap() {
        val spec = assertIs<CompiledGraphSpec.SingleFunction>(GraphEngine.compile("a*x^2 + b"))
        val y = GraphEngine.evalFast(spec.body, 3.0, AngleMode.RAD, params = mapOf("a" to 2.0, "b" to -5.0))
        assertEquals(13.0, y, 1e-9)
    }

    @Test
    fun explicitYEqualsCompilesAsSingleFunctionAndSupportsSliders() {
        val spec = assertIs<CompiledGraphSpec.SingleFunction>(GraphEngine.compile("y = k*x + b"))
        assertEquals(listOf("b", "k"), GraphEngine.extractSliderParameters(spec))
        val y = GraphEngine.evalSpecY(spec, 4.0, AngleMode.RAD, params = mapOf("k" to 2.5, "b" to -1.0))
        assertEquals(9.0, y, 1e-9)
    }

    @Test
    fun polarAndParametricCurvesExtractOnlyFreeParameters() {
        val polar = assertIs<CompiledGraphSpec.PolarCurve>(GraphEngine.compile("r = a + b*cos(θ)"))
        assertEquals(listOf("a", "b"), GraphEngine.extractSliderParameters(polar))
        val rAtZero = GraphEngine.evalWithParameter(polar.rExpression, 0.0, polar.polarVariable, AngleMode.RAD, mapOf("a" to 2.0, "b" to 3.0))
        assertEquals(5.0, rAtZero, 1e-9)

        val param = assertIs<CompiledGraphSpec.ParametricCurve>(GraphEngine.compile("x = a*cos(t); y = b*sin(t)"))
        assertEquals("t", param.parameter)
        assertEquals(listOf("a", "b"), GraphEngine.extractSliderParameters(param))
        val px = GraphEngine.evalWithParameter(param.xExpression, 0.0, "t", AngleMode.RAD, mapOf("a" to 4.0, "b" to 2.0))
        val py = GraphEngine.evalWithParameter(param.yExpression, PI / 2.0, "t", AngleMode.RAD, mapOf("a" to 4.0, "b" to 2.0))
        assertEquals(4.0, px, 1e-9)
        assertEquals(2.0, py, 1e-9)
    }

    @Test
    fun valueTableAndKeyPointsRespectParametersAndDecimalSeparator() {
        val spec = GraphEngine.compile("a*x - b")!!
        val params = mapOf("a" to 2.0, "b" to 3.0)
        val keyPoints = GraphEngine.findKeyPoints(spec, -5.0, 5.0, -5.0, 5.0, AngleMode.RAD, params, decimalSeparator = '.')
        assertTrue(keyPoints.any { it.kind == GraphKeyPointKind.ROOT && kotlin.math.abs(it.x - 1.5) < 1e-4 })
        assertTrue(keyPoints.any { '.' in it.label })

        val table = GraphEngine.buildValueTable(spec, 0.0, 1.0, halfCount = 2, angleMode = AngleMode.RAD, params = params)
        val atTwo = table.first { it.first == 2.0 }.second
        assertEquals(1.0, atTwo, 1e-9)
    }

    @Test
    fun canShowGraphForSupportsPolarParametricAndMultiGraphs() {
        assertTrue(CalculatorViewModel.canShowGraphFor("r = 1 + cos(θ)", null))
        assertTrue(CalculatorViewModel.canShowGraphFor("x = cos(t); y = sin(t)", null))
        assertTrue(CalculatorViewModel.canShowGraphFor("sin(x); x^2", null))
    }
}
