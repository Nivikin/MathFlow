package com.mathflow.app

import com.mathflow.app.data.SettingsRepository
import com.mathflow.app.engine.AngleMode
import com.mathflow.app.engine.AppLanguage
import com.mathflow.app.engine.LocalMathEngine
import com.mathflow.app.engine.solutionSteps
import com.mathflow.app.engine.DepositCapitalization
import com.mathflow.app.engine.EarlyRepaymentStrategy
import com.mathflow.app.engine.EngineLocale
import com.mathflow.app.engine.ExpressionValidator
import com.mathflow.app.engine.Geometry3DEngine
import com.mathflow.app.engine.Geometry3DOutcome
import com.mathflow.app.engine.GeometryGivenMode
import com.mathflow.app.engine.GeometryShape
import com.mathflow.app.engine.LiveSheetEngine
import com.mathflow.app.engine.LiveSheetLineInput
import com.mathflow.app.engine.LoanPaymentType
import com.mathflow.app.engine.MathDisplayFormatter
import com.mathflow.app.engine.MathResult
import com.mathflow.app.engine.NumberFormatMode
import com.mathflow.app.engine.NumericRequest
import com.mathflow.app.engine.OdeMethod
import com.mathflow.app.engine.OdeSolver
import com.mathflow.app.engine.PhysicalConstants
import com.mathflow.app.engine.PlanarGeometryEngine
import com.mathflow.app.engine.RegressionModel
import com.mathflow.app.engine.StatisticalInferenceEngine
import com.mathflow.app.engine.StatsRegressionEngine
import com.mathflow.app.engine.UnitCategory
import com.mathflow.app.engine.UnitConverter
import com.mathflow.app.engine.VatMode
import kotlinx.coroutines.runBlocking
import java.io.File
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LocalizationCompletenessTest {

    private val cyrillicRegex = Regex("[\\u0400-\\u04FF]")
    private val placeholderRegex = Regex("%(?:(\\d+)\\$)?[-#+0,(]*\\d*(?:\\.\\d+)?[sdfoxeg]")

    private fun locateResDir(): File {
        val candidates = listOf(
            File("src/main/res"),
            File("app/src/main/res")
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: error("Unable to locate res directory from working dir ${File("").absolutePath}")
    }

    private fun parseStringsXml(file: File): Map<String, String> {
        assertTrue(file.isFile, "Missing resource file: ${file.absolutePath}")
        val dbf = DocumentBuilderFactory.newInstance()
        val doc = dbf.newDocumentBuilder().parse(file)
        val nodes = doc.getElementsByTagName("string")
        val map = linkedMapOf<String, String>()
        for (i in 0 until nodes.length) {
            val el = nodes.item(i)
            val name = el.attributes.getNamedItem("name")?.nodeValue
                ?: error("Unnamed <string> entry in ${file.name}")
            assertFalse(map.containsKey(name), "Duplicate <string name=\"$name\"> in ${file.name}")
            map[name] = el.textContent
        }
        return map
    }

    private fun extractPlaceholders(value: String): List<String> =
        placeholderRegex.findAll(value.replace("%%", ""))
            .map { it.value }
            .sorted()
            .toList()

    @Test
    fun xmlStringResourcesHaveExactEnRuParityAndMatchingPlaceholders() {
        val resDir = locateResDir()
        val enStrings = parseStringsXml(File(resDir, "values/strings.xml"))
        val ruStrings = parseStringsXml(File(resDir, "values-ru/strings.xml"))

        val missingInRu = enStrings.keys - ruStrings.keys
        val extraInRu = ruStrings.keys - enStrings.keys
        assertTrue(missingInRu.isEmpty(), "Keys missing in values-ru/strings.xml: $missingInRu")
        assertTrue(extraInRu.isEmpty(), "Extra keys in values-ru/strings.xml: $extraInRu")
        assertTrue(enStrings.size >= 520, "Expected 520+ localized UI strings, found ${enStrings.size}")

        val placeholderMismatches = mutableListOf<String>()
        val emptyValues = mutableListOf<String>()
        val leakedCyrillicInEn = mutableListOf<String>()
        val allowedNativeAutonyms = setOf("settings_lang_ru")

        for ((key, enVal) in enStrings) {
            val ruVal = ruStrings.getValue(key)
            if (enVal.isBlank()) emptyValues += "EN:$key"
            if (ruVal.isBlank()) emptyValues += "RU:$key"

            val enPlaceholders = extractPlaceholders(enVal)
            val ruPlaceholders = extractPlaceholders(ruVal)
            if (enPlaceholders != ruPlaceholders) {
                placeholderMismatches += "$key: EN=$enPlaceholders vs RU=$ruPlaceholders"
            }

            if (key !in allowedNativeAutonyms && cyrillicRegex.containsMatchIn(enVal)) {
                leakedCyrillicInEn += "$key=\"$enVal\""
            }
        }

        assertTrue(emptyValues.isEmpty(), "Empty string resources found: $emptyValues")
        assertTrue(placeholderMismatches.isEmpty(), "Placeholder mismatches: $placeholderMismatches")
        assertTrue(leakedCyrillicInEn.isEmpty(), "Cyrillic leaked into English strings.xml: $leakedCyrillicInEn")
    }

    @Test
    fun precisionSupportsUpTo15DigitsAndLanguageNormalization() {
        for (p in listOf(2, 4, 6, 8, 10, 12, 15)) {
            assertEquals(p, SettingsRepository.normalizePrecision(p))
        }
        assertEquals(8, SettingsRepository.normalizePrecision(16))

        assertEquals("SYSTEM", SettingsRepository.normalizeAppLanguage(null))
        assertEquals("SYSTEM", SettingsRepository.normalizeAppLanguage("unknown"))
        assertEquals("EN", SettingsRepository.normalizeAppLanguage("en"))
        assertEquals("RU", SettingsRepository.normalizeAppLanguage("ru"))

        assertEquals(AppLanguage.EN, EngineLocale.resolveFromSetting("EN", Locale.forLanguageTag("ru-RU")))
        assertEquals(AppLanguage.RU, EngineLocale.resolveFromSetting("RU", Locale.US))
        assertEquals(AppLanguage.RU, EngineLocale.resolveFromSetting("SYSTEM", Locale.forLanguageTag("ru-RU")))
        assertEquals(AppLanguage.EN, EngineLocale.resolveFromSetting("SYSTEM", Locale.US))

        val piFixed15 = MathDisplayFormatter.formatNumberByMode(
            value = 3.141592653589793,
            mode = NumberFormatMode.FIX,
            precision = 15,
            decimalSeparator = '.'
        )
        assertEquals("3.141592653589793", piFixed15)

        val piFixed12 = MathDisplayFormatter.formatNumberByMode(
            value = 3.141592653589793,
            mode = NumberFormatMode.FIX,
            precision = 12,
            decimalSeparator = '.'
        )
        assertEquals("3.141592653590", piFixed12)
    }

    @Test
    fun engineEnglishOutputsContainZeroCyrillic() {
        val leaked = mutableListOf<String>()
        fun check(label: String, text: String?) {
            if (text != null && cyrillicRegex.containsMatchIn(text)) {
                leaked += "$label: $text"
            }
        }

        EngineLocale.withLanguage(AppLanguage.EN) {
            // 1. NumericExpressionEngine + validator errors & solution steps
            val engine = LocalMathEngine
            val sampleExprs = listOf(
                "1/0",
                "sqrt(-1)",
                "log(0)",
                "2++3",
                "x^2 - 5x + 6 = 0",
                "2x + 3 > 7",
                "diff(x^3, x)",
                "int(2x, x)"
            )
            runBlocking {
                for (expr in sampleExprs) {
                    val res = engine.evaluate(NumericRequest(expr, AngleMode.DEG, precision = 8))
                    when (res) {
                        is MathResult.Failure -> check("eval($expr).failure", res.message)
                        is MathResult.Undefined -> check("eval($expr).undef", res.reason)
                        is MathResult.Unsupported -> check("eval($expr).unsup", res.reason)
                        is MathResult.Equation -> check("eval($expr).eq", res.summary)
                        is MathResult.Inequality -> check("eval($expr).ineq", res.summary)
                        is MathResult.LinearSystem -> check("eval($expr).sys", res.summary)
                        is MathResult.CalculusResult -> {
                            check("eval($expr).calcOp", res.operation)
                            check("eval($expr).calcDisp", res.display)
                        }
                        else -> Unit
                    }
                    res.solutionSteps().forEachIndexed { idx, s ->
                        check("eval($expr).step[$idx].title", s.title)
                        check("eval($expr).step[$idx].formula", s.formula)
                        check("eval($expr).step[$idx].explanation", s.explanation)
                    }
                    val valRes = ExpressionValidator.validate(expr)
                    check("validate($expr)", valRes.message)
                }
            }

            // 2. Physical constants (all 45 CODATA constants & categories)
            assertTrue(PhysicalConstants.all.size >= 40)
            PhysicalConstants.all.forEach { c ->
                check("const.${c.symbol}.name", c.name)
                check("const.${c.symbol}.unit", c.unit)
                check("const.${c.symbol}.category", c.category.label)
            }

            // 3. UnitConverter categories & units
            UnitCategory.entries.forEach { cat ->
                check("unitCat.${cat.name}", cat.title)
                UnitConverter.unitsFor(cat).forEach { u ->
                    check("unit.${u.id}.label", u.label)
                }
            }

            // 4. LiveSheet built-in presets & errors
            LiveSheetEngine.BUILT_IN_PRESETS.forEach { p ->
                check("preset.title", p.title)
            }
            val liveErr = LiveSheetEngine.evaluateSheet(
                listOf(LiveSheetLineInput(1L, "1/0")),
                AngleMode.DEG,
                8
            )
            liveErr.forEach { check("liveSheet.err", it.displayResult) }

            // 5. Engineering SI formatting
            for (v in listOf(0.0015, 4700.0, 2_500_000.0, 0.000000047)) {
                check("engSi($v)", MathDisplayFormatter.formatEngineeringSi(v))
            }

            // 6. Geometry 2D & 3D
            GeometryShape.entries.forEach { shape ->
                check("g3d.${shape.name}.title", shape.title)
            }
            GeometryGivenMode.entries.forEach { mode ->
                check("g3d.${mode.name}.title", mode.title)
                mode.fields.forEach { f -> check("g3d.${mode.name}.${f.key}", f.label) }
            }
            val cubeOutcome = Geometry3DEngine.calculate(
                GeometryGivenMode.CUBE_A,
                mapOf("a" to 3.0)
            )
            if (cubeOutcome is Geometry3DOutcome.Success) {
                cubeOutcome.result.metrics.forEach { m ->
                    check("g3d.cube.metric.${m.id}", m.label)
                }
            }
            val tri = PlanarGeometryEngine.solveTriangleSSS(3.0, 4.0, 5.0)
            tri.steps.forEach { s ->
                check("g2d.tri.step.title", s.title)
                check("g2d.tri.step.explanation", s.explanation)
            }

            // 7. ODE, Stats, Inference, Finance
            val ode = OdeSolver.solve("x + y", 0.0, 1.0, 1.0, 0.2, OdeMethod.RK4)
            ode.steps.forEach { s ->
                check("ode.step.title", s.title)
                check("ode.step.explanation", s.explanation)
            }
            val statsErr = runCatching { StatsRegressionEngine.computeStats(emptyList()) }.exceptionOrNull()?.message
            check("stats.err", statsErr)
            RegressionModel.entries.forEach { check("reg.${it.name}", it.label) }
            val inf = StatisticalInferenceEngine.oneSampleTTest(doubleArrayOf(10.0, 12.0, 11.0, 13.0, 12.0), 10.0)
            check("inf.name", inf.testName)
            check("inf.interpretation", inf.interpretation)
            LoanPaymentType.entries.forEach { check("fin.loanType", it.label) }
            EarlyRepaymentStrategy.entries.forEach { check("fin.early", it.label) }
            DepositCapitalization.entries.forEach { check("fin.cap", it.label) }
            VatMode.entries.forEach { check("fin.vat", it.label) }
        }

        // Confirm default language restored to RU after withLanguage block
        assertEquals(AppLanguage.RU, EngineLocale.current)
        assertTrue(
            leaked.isEmpty(),
            "Cyrillic leaked into English engine outputs (${leaked.size}):\n${leaked.take(25).joinToString("\n")}"
        )
    }
}
