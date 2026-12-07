package com.mathflow.app.ui

import com.mathflow.app.engine.AngleMode
import com.mathflow.app.engine.Geometry3DEngine
import com.mathflow.app.engine.Geometry3DOutcome
import com.mathflow.app.engine.GeometryGivenMode
import com.mathflow.app.engine.GeometryModelDimensions
import com.mathflow.app.engine.GeometryShape
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class Geometry3DUnfoldTest {
    @Test fun exposesNetUnfoldOnlyForDevelopableSolids() {
        val unfoldable = listOf(
            GeometryShape.CUBE,
            GeometryShape.BOX,
            GeometryShape.TETRAHEDRON,
            GeometryShape.PYRAMID,
            GeometryShape.PRISM,
            GeometryShape.CYLINDER,
            GeometryShape.CONE
        )
        unfoldable.forEach { shape ->
            assertTrue(supportsNetUnfold(shape), "$shape should support net unfold")
        }
        assertFalse(supportsNetUnfold(GeometryShape.SPHERE))
        assertFalse(supportsNetUnfold(GeometryShape.TORUS))
        assertFalse(supportsNetUnfold(GeometryShape.FRUSTUM))
    }

    @Test fun foldsPolyhedraAndCurvedSolidsFlatWithContinuousTopLidHingeAndDimensionLabels() {
        val cubeDims = GeometryModelDimensions(shape = GeometryShape.CUBE, a = 4.0, b = 4.0, c = 4.0, labelA = "a = 4")
        val boxDims = GeometryModelDimensions(
            shape = GeometryShape.BOX, a = 6.0, b = 4.0, c = 5.0,
            labelA = "a = 6", labelB = "b = 4", labelC = "c = 5"
        )
        val prismDims = GeometryModelDimensions(
            shape = GeometryShape.PRISM, sidesCount = 6, radius = 2.5, height = 4.0,
            labelA = "a = 2,5", labelHeight = "h = 4"
        )

        listOf(0f, 0.25f, 0.5f, 0.75f, 1f).forEach { frac ->
            val cube = buildNetUnfoldSnapshot(cubeDims, frac)
            assertTrue(cube.topLidHingeGap < 1e-4f, "Cube lid detached at t=$frac: gap=${cube.topLidHingeGap}")
            val box = buildNetUnfoldSnapshot(boxDims, frac)
            assertTrue(box.topLidHingeGap < 1e-4f, "Box lid detached at t=$frac: gap=${box.topLidHingeGap}")
            val prism = buildNetUnfoldSnapshot(prismDims, frac)
            assertTrue(prism.topLidHingeGap < 1e-4f, "Prism lid detached at t=$frac: gap=${prism.topLidHingeGap}")
        }

        val cube0 = buildNetUnfoldSnapshot(cubeDims, 0f)
        val cube1 = buildNetUnfoldSnapshot(cubeDims, 1f)
        assertEquals(6, cube1.faceCount)
        assertTrue(cube0.yMax - cube0.yMin > 1.0f)
        assertTrue(abs(cube1.yMax - cube1.yMin) < 0.05f, "Unfolded cube should lie flat, got y=[${cube1.yMin}, ${cube1.yMax}]")
        assertTrue(cube1.maxHorizontalSpan > cube0.maxHorizontalSpan)
        assertTrue(cube1.dimLabelCount >= 1, "Unfolded cube must retain dimension labels")

        val box1 = buildNetUnfoldSnapshot(boxDims, 1f)
        assertEquals(6, box1.faceCount)
        assertTrue(abs(box1.yMax - box1.yMin) < 0.05f)
        assertEquals(3, box1.dimLabelCount)

        val tet1 = buildNetUnfoldSnapshot(GeometryModelDimensions(shape = GeometryShape.TETRAHEDRON, a = 3.0, labelA = "a = 3"), 1f)
        assertEquals(4, tet1.faceCount)
        assertTrue(abs(tet1.yMax - tet1.yMin) < 0.05f)
        assertTrue(tet1.dimLabelCount >= 1)

        val pyr4 = buildNetUnfoldSnapshot(
            GeometryModelDimensions(shape = GeometryShape.PYRAMID, sidesCount = 4, radius = 3.0, height = 5.0, labelA = "a = 6", labelSlant = "l = 5,83"),
            1f
        )
        assertEquals(5, pyr4.faceCount)
        assertTrue(abs(pyr4.yMax - pyr4.yMin) < 0.05f)
        assertTrue(pyr4.dimLabelCount >= 2)

        val prism3 = buildNetUnfoldSnapshot(GeometryModelDimensions(shape = GeometryShape.PRISM, sidesCount = 3, radius = 2.0, height = 4.0, labelA = "a = 2", labelHeight = "h = 4"), 1f)
        assertEquals(5, prism3.faceCount)
        assertTrue(abs(prism3.yMax - prism3.yMin) < 0.05f)
        assertTrue(prism3.dimLabelCount >= 2)

        val cyl1 = buildNetUnfoldSnapshot(GeometryModelDimensions(shape = GeometryShape.CYLINDER, radius = 2.0, height = 4.0, labelRadius = "r = 2", labelHeight = "h = 4"), 1f)
        assertTrue(cyl1.faceCount >= 26)
        assertTrue(abs(cyl1.yMax - cyl1.yMin) < 0.05f)
        assertEquals(2, cyl1.dimLabelCount)

        val cone1 = buildNetUnfoldSnapshot(GeometryModelDimensions(shape = GeometryShape.CONE, radius = 2.0, height = 4.0, labelRadius = "r = 2", labelSlant = "l = 4,47"), 1f)
        assertTrue(cone1.faceCount >= 25)
        assertTrue(abs(cone1.yMax - cone1.yMin) < 0.05f)
        assertEquals(2, cone1.dimLabelCount)
    }

    @Test fun preservesComputedGeometryWhenSwitchingGivenMode() {
        val coneStart = assertIs<Geometry3DOutcome.Success>(
            Geometry3DEngine.calculate(
                mode = GeometryGivenMode.CONE_RH,
                inputs = mapOf("r" to 3.0, "h" to 8.0),
                angleMode = AngleMode.DEG,
                decimalSeparator = ',',
                precision = 6
            )
        ).result
        val coneRlFields = Geometry3DEngine.resolveModeSwitchInputs(GeometryGivenMode.CONE_RL, coneStart, ',')
        assertEquals("3", coneRlFields["r"])
        assertEquals("8,54", coneRlFields["l"])

        val cylStart = assertIs<Geometry3DOutcome.Success>(
            Geometry3DEngine.calculate(
                mode = GeometryGivenMode.CYL_RH,
                inputs = mapOf("r" to 3.0, "h" to 8.0),
                angleMode = AngleMode.DEG,
                decimalSeparator = '.',
                precision = 6
            )
        ).result
        val cylRvFields = Geometry3DEngine.resolveModeSwitchInputs(GeometryGivenMode.CYL_RV, cylStart, '.')
        assertEquals("3", cylRvFields["r"])
        assertEquals("226.19", cylRvFields["v"])

        val sphereStart = assertIs<Geometry3DOutcome.Success>(
            Geometry3DEngine.calculate(
                mode = GeometryGivenMode.SPHERE_R,
                inputs = mapOf("r" to 5.0),
                angleMode = AngleMode.DEG,
                decimalSeparator = ',',
                precision = 6
            )
        ).result
        val sphereDFields = Geometry3DEngine.resolveModeSwitchInputs(GeometryGivenMode.SPHERE_D, sphereStart, ',')
        assertEquals("10", sphereDFields["d"])
    }
}
