package com.mathflow.app.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UnitConverterExpandedTest {

    @Test
    fun allTwentyFiveCategoriesHaveValidUnitsAndRoundTrip() {
        assertEquals(25, UnitCategory.entries.size)
        for (cat in UnitCategory.entries) {
            val units = UnitConverter.unitsFor(cat)
            assertTrue("Expected at least 3 units in $cat", units.size >= 3)
            if (cat == UnitCategory.NUMBER_BASE) continue
            val sample = when (cat) {
                UnitCategory.SHOE_SIZE -> 270.0
                UnitCategory.TEMPERATURE -> 37.5
                else -> 12.5
            }
            for (from in units) {
                if (cat == UnitCategory.SHOE_SIZE && from.id != "mm") continue
                for (to in units) {
                    val forward = UnitConverter.convertClean(cat, sample, from, to)
                    val back = UnitConverter.convertClean(cat, forward, to, from)
                    assertTrue(back.isFinite())
                    assertEquals("Failed round-trip in $cat ($from -> $to)", sample, back, 1e-4)
                }
            }
        }
    }

    @Test
    fun cookingShoePaceFlowAndTypographyMatchOfficialStandards() {
        fun u(cat: UnitCategory, id: String) = UnitConverter.unitsFor(cat).first { it.id == id }

        // Cooking (FDA / NIST)
        assertEquals(3.0, UnitConverter.convertClean(UnitCategory.COOKING, 1.0, u(UnitCategory.COOKING, "tbsp"), u(UnitCategory.COOKING, "tsp")), 1e-9)
        assertEquals(15.0, UnitConverter.convertClean(UnitCategory.COOKING, 1.0, u(UnitCategory.COOKING, "tbsp"), u(UnitCategory.COOKING, "ml")), 1e-9)
        assertEquals(200.0, UnitConverter.convertClean(UnitCategory.COOKING, 1.0, u(UnitCategory.COOKING, "glass"), u(UnitCategory.COOKING, "ml")), 1e-9)
        assertEquals(16.0, UnitConverter.convertClean(UnitCategory.COOKING, 1.0, u(UnitCategory.COOKING, "us_cup"), u(UnitCategory.COOKING, "us_tbsp")), 1e-9)

        // Shoe size ISO 19407:2023
        assertEquals(43.0, UnitConverter.convertClean(UnitCategory.SHOE_SIZE, 275.0, u(UnitCategory.SHOE_SIZE, "mm"), u(UnitCategory.SHOE_SIZE, "EU")), 1e-9)
        assertEquals(9.5, UnitConverter.convertClean(UnitCategory.SHOE_SIZE, 275.0, u(UnitCategory.SHOE_SIZE, "mm"), u(UnitCategory.SHOE_SIZE, "UK")), 1e-9)
        assertEquals(10.5, UnitConverter.convertClean(UnitCategory.SHOE_SIZE, 275.0, u(UnitCategory.SHOE_SIZE, "mm"), u(UnitCategory.SHOE_SIZE, "US_M")), 1e-9)
        assertEquals(11.5, UnitConverter.convertClean(UnitCategory.SHOE_SIZE, 275.0, u(UnitCategory.SHOE_SIZE, "mm"), u(UnitCategory.SHOE_SIZE, "US_W")), 1e-9)
        assertEquals(275.0, UnitConverter.convertClean(UnitCategory.SHOE_SIZE, 43.0, u(UnitCategory.SHOE_SIZE, "EU"), u(UnitCategory.SHOE_SIZE, "mm")), 1e-9)
        assertTrue(UnitConverter.convertClean(UnitCategory.SHOE_SIZE, 100.0, u(UnitCategory.SHOE_SIZE, "mm"), u(UnitCategory.SHOE_SIZE, "EU")).isNaN())
        assertTrue(UnitConverter.shoeOutOfRangeHint(100.0, "mm")!!.contains("220"))

        // Running pace (nonlinear + MM:SS)
        assertEquals(12.0, UnitConverter.convertClean(UnitCategory.RUNNING_PACE, 5.0, u(UnitCategory.RUNNING_PACE, "min_km"), u(UnitCategory.RUNNING_PACE, "kmh")), 1e-9)
        assertEquals(5.0, UnitConverter.convertClean(UnitCategory.RUNNING_PACE, 12.0, u(UnitCategory.RUNNING_PACE, "kmh"), u(UnitCategory.RUNNING_PACE, "min_km")), 1e-9)
        assertEquals("5:30", UnitConverter.formatPaceMmSs(5.5))
        assertTrue(UnitConverter.convertClean(UnitCategory.RUNNING_PACE, 0.0, u(UnitCategory.RUNNING_PACE, "min_km"), u(UnitCategory.RUNNING_PACE, "kmh")).isNaN())

        // Flow rate
        assertEquals(60.0, UnitConverter.convertClean(UnitCategory.FLOW_RATE, 1.0, u(UnitCategory.FLOW_RATE, "l_s"), u(UnitCategory.FLOW_RATE, "l_min")), 1e-9)
        assertEquals(3.785411784, UnitConverter.convertClean(UnitCategory.FLOW_RATE, 1.0, u(UnitCategory.FLOW_RATE, "gpm_us"), u(UnitCategory.FLOW_RATE, "l_min")), 1e-9)

        // Typography W3C 96 dpi
        assertEquals(96.0, UnitConverter.convertClean(UnitCategory.TYPOGRAPHY, 1.0, u(UnitCategory.TYPOGRAPHY, "in"), u(UnitCategory.TYPOGRAPHY, "px")), 1e-9)
        assertEquals(72.0, UnitConverter.convertClean(UnitCategory.TYPOGRAPHY, 1.0, u(UnitCategory.TYPOGRAPHY, "in"), u(UnitCategory.TYPOGRAPHY, "pt")), 1e-9)
        assertEquals(12.0, UnitConverter.convertClean(UnitCategory.TYPOGRAPHY, 1.0, u(UnitCategory.TYPOGRAPHY, "pc"), u(UnitCategory.TYPOGRAPHY, "pt")), 1e-9)
        assertEquals(25.4, UnitConverter.convertClean(UnitCategory.TYPOGRAPHY, 1.0, u(UnitCategory.TYPOGRAPHY, "in"), u(UnitCategory.TYPOGRAPHY, "mm")), 1e-9)
    }

    @Test
    fun nonlinearFuelEconomyConvertsAccuratelyAndGuardsNonPositiveInputs() {
        val units = UnitConverter.unitsFor(UnitCategory.FUEL_ECONOMY).associateBy { it.id }
        val l100 = units.getValue("l100km")
        val kml = units.getValue("kml")
        val mpgUs = units.getValue("mpg_us")
        val mpgUk = units.getValue("mpg_uk")

        assertEquals(10.0, UnitConverter.convertClean(UnitCategory.FUEL_ECONOMY, 10.0, l100, kml), 1e-9)
        assertEquals(23.5214583, UnitConverter.convertClean(UnitCategory.FUEL_ECONOMY, 10.0, l100, mpgUs), 1e-6)
        assertEquals(28.2480936, UnitConverter.convertClean(UnitCategory.FUEL_ECONOMY, 10.0, l100, mpgUk), 1e-6)
        assertEquals(10.0, UnitConverter.convertClean(UnitCategory.FUEL_ECONOMY, 23.5214583, mpgUs, l100), 1e-6)

        assertTrue(UnitConverter.convertClean(UnitCategory.FUEL_ECONOMY, 0.0, l100, mpgUs).isNaN())
        assertTrue(UnitConverter.convertClean(UnitCategory.FUEL_ECONOMY, -5.0, kml, l100).isNaN())
    }

    @Test
    fun numberBaseSupportsDecBinOctHexAndArbitraryBigIntegers() {
        assertEquals("FF", UnitConverter.convertNumberBase("255", 10, 16))
        assertEquals("1111 1111", UnitConverter.convertNumberBase("255", 10, 2))
        assertEquals("377", UnitConverter.convertNumberBase("FF", 16, 8))
        assertEquals("−FF", UnitConverter.convertNumberBase("-255", 10, 16))
        assertEquals("−1111 1111", UnitConverter.convertNumberBase("−FF", 16, 2))
        assertEquals("255", UnitConverter.numberBaseToDecimal("1111 1111", 2))
        assertEquals("1 0000 0000 0000 0000", UnitConverter.convertNumberBase("18446744073709551616", 10, 16))
        assertNull(UnitConverter.convertNumberBase("FF", 10, 16))
        assertNull(UnitConverter.convertNumberBase("0xFF", 16, 10))
        assertNull(UnitConverter.convertNumberBase("", 10, 16))
        assertNull(UnitConverter.convertNumberBase("   ", 10, 16))
    }

    @Test
    fun angleForceNetworkTorqueDensityAndAccelerationMatchPhysicalConstants() {
        fun u(cat: UnitCategory, id: String) = UnitConverter.unitsFor(cat).first { it.id == id }

        assertEquals(180.0, UnitConverter.convertClean(UnitCategory.ANGLE, kotlin.math.PI, u(UnitCategory.ANGLE, "rad"), u(UnitCategory.ANGLE, "deg")), 1e-9)
        assertEquals(200.0, UnitConverter.convertClean(UnitCategory.ANGLE, 180.0, u(UnitCategory.ANGLE, "deg"), u(UnitCategory.ANGLE, "grad")), 1e-9)

        assertEquals(9.80665, UnitConverter.convertClean(UnitCategory.FORCE, 1.0, u(UnitCategory.FORCE, "kgf"), u(UnitCategory.FORCE, "N")), 1e-9)
        assertEquals(12.5, UnitConverter.convertClean(UnitCategory.NETWORK_SPEED, 100.0, u(UnitCategory.NETWORK_SPEED, "mbps"), u(UnitCategory.NETWORK_SPEED, "mBps")), 1e-9)
        assertEquals(9.80665, UnitConverter.convertClean(UnitCategory.TORQUE, 1.0, u(UnitCategory.TORQUE, "kgfm"), u(UnitCategory.TORQUE, "Nm")), 1e-9)
        assertEquals(1000.0, UnitConverter.convertClean(UnitCategory.DENSITY, 1.0, u(UnitCategory.DENSITY, "gcm3"), u(UnitCategory.DENSITY, "kgm3")), 1e-9)
        assertEquals(9.80665, UnitConverter.convertClean(UnitCategory.ACCELERATION, 1.0, u(UnitCategory.ACCELERATION, "g"), u(UnitCategory.ACCELERATION, "mps2")), 1e-9)
    }

    @Test
    fun searchFiltersCategoriesAndUnitsAccurately() {
        val byHex = UnitConverter.filterCategories("hex")
        assertEquals(listOf(UnitCategory.NUMBER_BASE), byHex)

        val byMpg = UnitConverter.filterCategories("mpg")
        assertTrue(UnitCategory.FUEL_ECONOMY in byMpg)

        val byAngle = UnitConverter.filterCategories("рад")
        assertTrue(UnitCategory.ANGLE in byAngle)

        assertFalse(UnitConverter.filterCategories("невозможная_единица_xyz").any())
        assertEquals(UnitCategory.entries.size, UnitConverter.filterCategories("").size)
    }
}
