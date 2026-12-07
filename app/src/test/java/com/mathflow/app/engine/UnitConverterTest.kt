package com.mathflow.app.engine

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals

class UnitConverterTest {
    @Test
    fun allCategoriesSupportAccurateRoundTripConversions() {
        for (category in UnitCategory.entries) {
            if (category == UnitCategory.NUMBER_BASE) continue
            val units = UnitConverter.unitsFor(category)
            val base = units.first()
            val sampleValue = when (category) {
                UnitCategory.TEMPERATURE -> 37.5
                UnitCategory.SHOE_SIZE -> 270.0
                else -> 12.345
            }
            for (target in units) {
                val forward = UnitConverter.convertClean(category, sampleValue, base, target)
                val back = UnitConverter.convertClean(category, forward, target, base)
                assertEquals(sampleValue, back, 1e-7, "Round-trip failed for $category: ${base.id} -> ${target.id}")
            }
        }
    }

    @Test
    fun knownPhysicalReferenceConversionsMatch() {
        val tempUnits = UnitConverter.unitsFor(UnitCategory.TEMPERATURE).associateBy { it.id }
        assertEquals(212.0, UnitConverter.convertClean(UnitCategory.TEMPERATURE, 100.0, tempUnits.getValue("C"), tempUnits.getValue("F")), 1e-9)
        assertEquals(273.15, UnitConverter.convertClean(UnitCategory.TEMPERATURE, 0.0, tempUnits.getValue("C"), tempUnits.getValue("K")), 1e-9)
        assertEquals(-40.0, UnitConverter.convertClean(UnitCategory.TEMPERATURE, -40.0, tempUnits.getValue("C"), tempUnits.getValue("F")), 1e-9)

        val lenUnits = UnitConverter.unitsFor(UnitCategory.LENGTH).associateBy { it.id }
        assertEquals(1.609344, UnitConverter.convertClean(UnitCategory.LENGTH, 1.0, lenUnits.getValue("mi"), lenUnits.getValue("km")), 1e-9)

        val dataUnits = UnitConverter.unitsFor(UnitCategory.DATA).associateBy { it.id }
        assertEquals(1024.0, UnitConverter.convertClean(UnitCategory.DATA, 1.0, dataUnits.getValue("GB"), dataUnits.getValue("MB")), 1e-9)

        val speedUnits = UnitConverter.unitsFor(UnitCategory.SPEED).associateBy { it.id }
        val kmh = UnitConverter.convertClean(UnitCategory.SPEED, 10.0, speedUnits.getValue("mps"), speedUnits.getValue("kmh"))
        assertEquals(36.0, kmh, 1e-9)
    }
}
