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
                LiveSheetLineInput(3L, "i = U / R"),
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

    @Test
    fun liveSheetEvaluatesInlineUnitsWithoutBreakingUserVariables() {
        val rows = LiveSheetEngine.evaluateSheet(
            listOf(
                LiveSheetLineInput(1L, "U = 220 V"),
                LiveSheetLineInput(2L, "R = 44 ohm"),
                LiveSheetLineInput(3L, "I1 = U / R"),
                LiveSheetLineInput(4L, "30 cm + 0.5 m"),
                LiveSheetLineInput(5L, "500 ₽ + 20%"),
                LiveSheetLineInput(6L, "m = 10"),
                LiveSheetLineInput(7L, "2 * m")
            ),
            AngleMode.DEG,
            precision = 6,
            decimalSeparator = ','
        )
        for (row in rows) {
            assertFalse("Unexpected error on '${row.text}': ${row.displayResult}", row.isError)
        }
        assertEquals(220.0, rows[0].numericValue!!, 1e-6)
        assertEquals(44.0, rows[1].numericValue!!, 1e-6)
        assertEquals(5.0, rows[2].numericValue!!, 1e-6)
        assertEquals(0.8, rows[3].numericValue!!, 1e-6)
        assertEquals(600.0, rows[4].numericValue!!, 1e-6)
        assertEquals(10.0, rows[5].numericValue!!, 1e-6)
        assertEquals(20.0, rows[6].numericValue!!, 1e-6)
    }

    @Test
    fun comerPreprocessorIsolatesCenterFormulaFromStrayTopLine() {
        val w = 240
        val h = 140
        val pixels = IntArray(w * h) { 245 }
        // Stray clipped neighbor line near top edge
        for (y in 4..10) {
            for (x in 20..200) pixels[y * w + x] = 25
        }
        // Main target formula centered vertically (y = 58..82)
        for (y in 58..82) {
            for (x in 60..180) {
                if (y in 68..71 || x in 72..78 || x in 150..156) {
                    pixels[y * w + x] = 15
                }
            }
        }
        val img = GrayImage(w, h, pixels)
        val input = ComerPreprocessor.prepare(img, focusCenterLine = true)
        assertNotNull(input)
        // Because the stray top band was excluded, the centered formula scales cleanly to fill TARGET_CONTENT_HEIGHT
        assertTrue(
            "Expected center formula to isolate cleanly (contentWidth=${input!!.contentWidth}, contentHeight=${input.contentHeight})",
            input.contentWidth > input.contentHeight * 1.6
        )
    }

    @Test
    fun darkScreenWithBrightBorderStillInvertsReliably() {
        val w = 120
        val h = 80
        val pixels = IntArray(w * h) { 24 } // dark mode monitor background
        // Bright bezel along top/bottom edge
        for (x in 0 until w) {
            pixels[x] = 230
            pixels[(h - 1) * w + x] = 230
        }
        // Bright white text in center
        for (y in 30..48) {
            for (x in 40..80) pixels[y * w + x] = 240
        }
        val inverted = ImagePreprocessor.invertIfDarkBackground(GrayImage(w, h, pixels))
        // After inversion, background should be light (~231) and center stroke dark (~15)
        assertTrue(inverted.get(10, 40) > 200)
        assertTrue(inverted.get(60, 40) < 40)
    }
}
