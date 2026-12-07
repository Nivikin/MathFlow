package com.mathflow.app.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class Geometry3DEngineTest {

    @Test
    fun cubeForwardAndInverseModesConvergeAccurately() {
        val fwd = (Geometry3DEngine.calculate(
            GeometryGivenMode.CUBE_A,
            mapOf("a" to 6.0),
            decimalSeparator = ',',
            precision = 8
        ) as Geometry3DOutcome.Success).result
        assertEquals(216.0, fwd.volume.rawValue, 1e-6)
        assertEquals(216.0, fwd.surfaceArea.rawValue, 1e-6)
        val diag = fwd.metrics.first { it.id == "d" }
        assertEquals("6√3", diag.exactForm)
        assertEquals(6.0 * kotlin.math.sqrt(3.0), diag.rawValue, 1e-6)

        val invV = (Geometry3DEngine.calculate(GeometryGivenMode.CUBE_V, mapOf("v" to 216.0)) as Geometry3DOutcome.Success).result
        val invS = (Geometry3DEngine.calculate(GeometryGivenMode.CUBE_S, mapOf("s" to 216.0)) as Geometry3DOutcome.Success).result
        val invD = (Geometry3DEngine.calculate(GeometryGivenMode.CUBE_D, mapOf("d" to diag.rawValue)) as Geometry3DOutcome.Success).result
        assertEquals(6.0, invV.metrics.first { it.id == "a" }.rawValue, 1e-6)
        assertEquals(6.0, invS.metrics.first { it.id == "a" }.rawValue, 1e-6)
        assertEquals(6.0, invD.metrics.first { it.id == "a" }.rawValue, 1e-6)
    }

    @Test
    fun boxForwardInverseAndDiagonalDomainCheckWork() {
        val fwd = (Geometry3DEngine.calculate(
            GeometryGivenMode.BOX_ABC,
            mapOf("a" to 3.0, "b" to 4.0, "c" to 12.0)
        ) as Geometry3DOutcome.Success).result
        assertEquals(144.0, fwd.volume.rawValue, 1e-6)
        assertEquals(192.0, fwd.surfaceArea.rawValue, 1e-6)
        assertEquals(13.0, fwd.metrics.first { it.id == "d" }.rawValue, 1e-6)

        val invV = (Geometry3DEngine.calculate(GeometryGivenMode.BOX_ABV, mapOf("a" to 3.0, "b" to 4.0, "v" to 144.0)) as Geometry3DOutcome.Success).result
        val invD = (Geometry3DEngine.calculate(GeometryGivenMode.BOX_ABD, mapOf("a" to 3.0, "b" to 4.0, "d" to 13.0)) as Geometry3DOutcome.Success).result
        assertEquals(12.0, invV.metrics.first { it.id == "c" }.rawValue, 1e-6)
        assertEquals(12.0, invD.metrics.first { it.id == "c" }.rawValue, 1e-6)

        val err = Geometry3DEngine.calculate(GeometryGivenMode.BOX_ABD, mapOf("a" to 3.0, "b" to 4.0, "d" to 5.0))
        assertTrue(err is Geometry3DOutcome.Error)
    }

    @Test
    fun sphereCylinderConeAndFrustumVerifyAllInverseModesAndGuards() {
        // Sphere
        val sph = (Geometry3DEngine.calculate(GeometryGivenMode.SPHERE_R, mapOf("r" to 3.0)) as Geometry3DOutcome.Success).result
        assertEquals("36π", sph.volume.exactForm)
        assertEquals("36π", sph.surfaceArea.exactForm)
        val sphInvV = (Geometry3DEngine.calculate(GeometryGivenMode.SPHERE_V, mapOf("v" to sph.volume.rawValue)) as Geometry3DOutcome.Success).result
        val sphInvS = (Geometry3DEngine.calculate(GeometryGivenMode.SPHERE_S, mapOf("s" to sph.surfaceArea.rawValue)) as Geometry3DOutcome.Success).result
        assertEquals(3.0, sphInvV.metrics.first { it.id == "R" }.rawValue, 1e-6)
        assertEquals(3.0, sphInvS.metrics.first { it.id == "R" }.rawValue, 1e-6)

        // Cylinder
        val cyl = (Geometry3DEngine.calculate(GeometryGivenMode.CYL_RH, mapOf("r" to 3.0, "h" to 8.0)) as Geometry3DOutcome.Success).result
        assertEquals("72π", cyl.volume.exactForm)
        assertEquals("66π", cyl.surfaceArea.exactForm)
        val sLatVal = cyl.metrics.first { it.id == "S_lat" }.rawValue
        val cylInvV = (Geometry3DEngine.calculate(GeometryGivenMode.CYL_HV, mapOf("h" to 8.0, "v" to cyl.volume.rawValue)) as Geometry3DOutcome.Success).result
        val cylInvS = (Geometry3DEngine.calculate(GeometryGivenMode.CYL_RS_LAT, mapOf("r" to 3.0, "slat" to sLatVal)) as Geometry3DOutcome.Success).result
        assertEquals(3.0, cylInvV.metrics.first { it.id == "r" }.rawValue, 1e-6)
        assertEquals(8.0, cylInvS.metrics.first { it.id == "h" }.rawValue, 1e-6)

        // Cone (3-4-5 right triangle) & Angle modes
        val coneDeg = (Geometry3DEngine.calculate(GeometryGivenMode.CONE_RH, mapOf("r" to 3.0, "h" to 4.0), angleMode = AngleMode.DEG) as Geometry3DOutcome.Success).result
        val coneRad = (Geometry3DEngine.calculate(GeometryGivenMode.CONE_RH, mapOf("r" to 3.0, "h" to 4.0), angleMode = AngleMode.RAD) as Geometry3DOutcome.Success).result
        assertEquals("12π", coneDeg.volume.exactForm)
        assertEquals("24π", coneDeg.surfaceArea.exactForm)
        assertEquals(5.0, coneDeg.metrics.first { it.id == "l" }.rawValue, 1e-6)
        assertEquals(Math.toDegrees(2.0 * kotlin.math.atan(0.75)), coneDeg.metrics.first { it.id == "alpha" }.rawValue, 1e-5)
        assertEquals(2.0 * kotlin.math.atan(0.75), coneRad.metrics.first { it.id == "alpha" }.rawValue, 1e-6)
        val coneFromL = (Geometry3DEngine.calculate(GeometryGivenMode.CONE_RL, mapOf("r" to 3.0, "l" to 5.0)) as Geometry3DOutcome.Success).result
        val coneFromHL = (Geometry3DEngine.calculate(GeometryGivenMode.CONE_HL, mapOf("h" to 4.0, "l" to 5.0)) as Geometry3DOutcome.Success).result
        assertEquals(4.0, coneFromL.metrics.first { it.id == "h" }.rawValue, 1e-6)
        assertEquals(3.0, coneFromHL.metrics.first { it.id == "r" }.rawValue, 1e-6)
        assertTrue(Geometry3DEngine.calculate(GeometryGivenMode.CONE_RL, mapOf("r" to 5.0, "l" to 5.0)) is Geometry3DOutcome.Error)

        // Frustum
        val fru = (Geometry3DEngine.calculate(GeometryGivenMode.FRUSTUM_RRH, mapOf("bigR" to 6.0, "smallR" to 3.0, "h" to 4.0)) as Geometry3DOutcome.Success).result
        assertEquals(5.0, fru.metrics.first { it.id == "l" }.rawValue, 1e-6)
        assertEquals("84π", fru.volume.exactForm)
        val fruInv = (Geometry3DEngine.calculate(GeometryGivenMode.FRUSTUM_RRL, mapOf("bigR" to 6.0, "smallR" to 3.0, "l" to 5.0)) as Geometry3DOutcome.Success).result
        assertEquals(4.0, fruInv.metrics.first { it.id == "h" }.rawValue, 1e-6)
        assertTrue(Geometry3DEngine.calculate(GeometryGivenMode.FRUSTUM_RRL, mapOf("bigR" to 6.0, "smallR" to 3.0, "l" to 2.5)) is Geometry3DOutcome.Error)
    }

    @Test
    fun pyramidPrismTetrahedronAndTorusVerifyExactRelationsAndErrors() {
        // Pyramid n = 3, 4, 6
        for (n in listOf(3, 4, 6)) {
            val pyr = (Geometry3DEngine.calculate(GeometryGivenMode.PYR_AH, mapOf("a" to 6.0, "h" to 8.0), sidesCount = n) as Geometry3DOutcome.Success).result
            val ap = pyr.metrics.first { it.id == "l" }.rawValue
            val edge = pyr.metrics.first { it.id == "b" }.rawValue
            val pyrL = (Geometry3DEngine.calculate(GeometryGivenMode.PYR_AL, mapOf("a" to 6.0, "l" to ap), sidesCount = n) as Geometry3DOutcome.Success).result
            val pyrB = (Geometry3DEngine.calculate(GeometryGivenMode.PYR_AB, mapOf("a" to 6.0, "b" to edge), sidesCount = n) as Geometry3DOutcome.Success).result
            assertEquals(8.0, pyrL.metrics.first { it.id == "h" }.rawValue, 1e-5)
            assertEquals(8.0, pyrB.metrics.first { it.id == "h" }.rawValue, 1e-5)
        }
        assertTrue(Geometry3DEngine.calculate(GeometryGivenMode.PYR_AL, mapOf("a" to 6.0, "l" to 2.5), sidesCount = 4) is Geometry3DOutcome.Error)

        // Prism n = 3, 4, 5, 6
        for (n in listOf(3, 4, 5, 6)) {
            val prism = (Geometry3DEngine.calculate(GeometryGivenMode.PRISM_AH, mapOf("a" to 5.0, "h" to 8.0), sidesCount = n) as Geometry3DOutcome.Success).result
            val prismInv = (Geometry3DEngine.calculate(GeometryGivenMode.PRISM_AV, mapOf("a" to 5.0, "v" to prism.volume.rawValue), sidesCount = n) as Geometry3DOutcome.Success).result
            assertEquals(8.0, prismInv.metrics.first { it.id == "h" }.rawValue, 1e-5)
        }

        // Tetrahedron
        val tet = (Geometry3DEngine.calculate(GeometryGivenMode.TET_A, mapOf("a" to 6.0)) as Geometry3DOutcome.Success).result
        val expectedH = 6.0 * kotlin.math.sqrt(6.0) / 3.0
        val expectedV = 216.0 * kotlin.math.sqrt(2.0) / 12.0
        val expectedS = 36.0 * kotlin.math.sqrt(3.0)
        assertEquals(expectedH, tet.metrics.first { it.id == "h" }.rawValue, 1e-6)
        assertEquals(expectedV, tet.volume.rawValue, 1e-6)
        assertEquals(expectedS, tet.surfaceArea.rawValue, 1e-6)
        assertEquals("18√2", tet.volume.exactForm)
        assertEquals("36√3", tet.surfaceArea.exactForm)
        val tetFromH = (Geometry3DEngine.calculate(GeometryGivenMode.TET_H, mapOf("h" to expectedH)) as Geometry3DOutcome.Success).result
        val tetFromV = (Geometry3DEngine.calculate(GeometryGivenMode.TET_V, mapOf("v" to expectedV)) as Geometry3DOutcome.Success).result
        val tetFromS = (Geometry3DEngine.calculate(GeometryGivenMode.TET_S, mapOf("s" to expectedS)) as Geometry3DOutcome.Success).result
        assertEquals(6.0, tetFromH.metrics.first { it.id == "a" }.rawValue, 1e-5)
        assertEquals(6.0, tetFromV.metrics.first { it.id == "a" }.rawValue, 1e-5)
        assertEquals(6.0, tetFromS.metrics.first { it.id == "a" }.rawValue, 1e-5)

        // Torus
        val torus = (Geometry3DEngine.calculate(GeometryGivenMode.TORUS_RR, mapOf("bigR" to 6.0, "smallR" to 2.0)) as Geometry3DOutcome.Success).result
        assertEquals("48π²", torus.volume.exactForm)
        assertEquals("48π²", torus.surfaceArea.exactForm)
        assertTrue(Geometry3DEngine.calculate(GeometryGivenMode.TORUS_RR, mapOf("bigR" to 2.0, "smallR" to 2.0)) is Geometry3DOutcome.Error)
    }

    @Test
    fun allTenShapesProduceValidModelsAndLocaleRootFormatting() {
        assertEquals(10, GeometryShape.entries.size)
        val prev = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("ar-EG"))
            for (shape in GeometryShape.entries) {
                val modes = GeometryGivenMode.modesFor(shape)
                assertFalse("Shape $shape must have modes", modes.isEmpty())
                for (mode in modes) {
                    val defaults = mode.fields.associate { f ->
                        f.key to (Geometry3DEngine.parsePositive(f.defaultText) ?: 1.0)
                    }
                    val out = Geometry3DEngine.calculate(mode, defaults, decimalSeparator = ',')
                    assertTrue("Default failed for $mode: $out", out is Geometry3DOutcome.Success)
                    val s = (out as Geometry3DOutcome.Success).result
                    assertNotNull(s.volume.decimalValue)
                    assertFalse(s.volume.decimalValue.contains('٫'))
                }
            }
            assertNull(Geometry3DEngine.parsePositive("0"))
            assertNull(Geometry3DEngine.parsePositive("-3"))
        } finally {
            Locale.setDefault(prev)
        }
    }
}
