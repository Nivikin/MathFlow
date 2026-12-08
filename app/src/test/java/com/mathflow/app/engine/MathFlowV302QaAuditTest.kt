package com.mathflow.app.engine

import com.mathflow.app.ui.SURFACE_3D_PRESETS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Automated QA regression tests enforcing the MathFlow QA Checklist:
 * - Zero broken built-in presets across Live Sheet, 3D Surfaces, and 3D Geometry.
 * - Friendly, explicit Russian diagnostics when reserved names are assigned in Live Sheet.
 */
class MathFlowV302QaAuditTest {

    @Test
    fun allBuiltInLiveSheetPresetsEvaluateWithZeroErrorsAndExactValues() {
        assertTrue(LiveSheetEngine.BUILT_IN_PRESETS.size >= 4)
        for (preset in LiveSheetEngine.BUILT_IN_PRESETS) {
            val inputs = preset.lines.mapIndexed { idx, txt -> LiveSheetLineInput(idx + 1L, txt) }
            val results = LiveSheetEngine.evaluateSheet(inputs, AngleMode.DEG, precision = 6, decimalSeparator = ',')
            assertEquals("Row count mismatch in preset ${preset.title}", preset.lines.size, results.size)
            for (row in results) {
                assertFalse(
                    "Preset '${preset.title}' failed on '${row.text}': ${row.displayResult}",
                    row.isError
                )
                assertTrue(
                    "Preset '${preset.title}' produced blank output on '${row.text}'",
                    row.displayResult.isNotBlank()
                )
                assertNotNull(
                    "Preset '${preset.title}' produced non-numeric result on '${row.text}': ${row.displayResult}",
                    row.numericValue
                )
            }
        }

        // Exact numeric assertions for the two previously broken presets:
        val ohm = LiveSheetEngine.BUILT_IN_PRESETS.first { it.title == "Закон Ома" }
        val ohmRows = LiveSheetEngine.evaluateSheet(
            ohm.lines.mapIndexed { i, t -> LiveSheetLineInput(i + 1L, t) },
            AngleMode.DEG,
            6,
            ','
        )
        assertEquals(5.0, ohmRows[2].numericValue!!, 1e-6)
        assertEquals(1100.0, ohmRows[3].numericValue!!, 1e-6)

        val vat = LiveSheetEngine.BUILT_IN_PRESETS.first { it.title == "Смета + НДС" }
        val vatRows = LiveSheetEngine.evaluateSheet(
            vat.lines.mapIndexed { i, t -> LiveSheetLineInput(i + 1L, t) },
            AngleMode.DEG,
            6,
            ','
        )
        assertEquals(14400.0, vatRows[2].numericValue!!, 1e-6)
        assertEquals(2880.0, vatRows[3].numericValue!!, 1e-6)
        assertEquals(17280.0, vatRows[4].numericValue!!, 1e-6)
    }

    @Test
    fun liveSheetReservedAssignmentShowsFriendlyRussianMessageInsteadOfSyntaxError() {
        val rows = LiveSheetEngine.evaluateSheet(
            listOf(
                LiveSheetLineInput(1L, "U = 220"),
                LiveSheetLineInput(2L, "R = 44"),
                LiveSheetLineInput(3L, "I = U / R"),
                LiveSheetLineInput(4L, "sum = U + R"),
                LiveSheetLineInput(5L, "pi = 3"),
                LiveSheetLineInput(6L, "x = ")
            )
        )
        assertTrue(rows[2].isError)
        assertTrue(rows[2].displayResult.contains("мнимая единица"))
        assertFalse(rows[2].displayResult.contains("Недопустимый символ"))

        assertTrue(rows[3].isError)
        assertTrue(rows[3].displayResult.contains("встроенная функция"))

        assertTrue(rows[4].isError)
        assertTrue(rows[4].displayResult.contains("зарезервировано"))

        assertTrue(rows[5].isError)
        assertTrue(rows[5].displayResult.contains("Введите выражение"))
    }

    @Test
    fun allBuiltInSurface3DPresetsParseAndSampleFiniteGrids() {
        assertTrue(SURFACE_3D_PRESETS.size >= 5)
        for (preset in SURFACE_3D_PRESETS) {
            val ast = ExpressionParser(preset.formula).parse()
            var finiteCount = 0
            for (ix in -2..2) {
                for (iy in -2..2) {
                    val v = GraphEngine.evalImplicitFast(ast, ix.toDouble(), iy.toDouble(), AngleMode.RAD)
                    if (v.isFinite()) finiteCount++
                }
            }
            assertTrue(
                "Surface preset '${preset.title}' (${preset.formula}) produced too few finite samples: $finiteCount",
                finiteCount >= 20
            )
        }
    }

    @Test
    fun allGeometry3DShapesCalculateDefaultModesWithoutError() {
        for (shape in GeometryShape.entries) {
            val mode = GeometryGivenMode.modesFor(shape).first()
            val defaults = Geometry3DEngine.resolveModeSwitchInputs(mode, null, ',')
            val parsed = mode.fields.associate { f ->
                f.key to (Geometry3DEngine.parsePositive(defaults[f.key].orEmpty()) ?: Double.NaN)
            }
            val outcome = Geometry3DEngine.calculate(
                mode = mode,
                inputs = parsed,
                sidesCount = if (shape == GeometryShape.PRISM) 6 else 4,
                angleMode = AngleMode.DEG,
                decimalSeparator = ',',
                precision = 6
            )
            assertTrue("3D shape ${shape.title} default mode failed: $outcome", outcome is Geometry3DOutcome.Success)
        }
    }
}
