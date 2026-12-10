package com.mathflow.app.engine

import com.mathflow.app.data.CalculationDatabase
import com.mathflow.app.data.LiveSheetDao
import com.mathflow.app.data.LiveSheetEntity
import com.mathflow.app.data.LiveSheetRepository
import com.mathflow.app.export.MathLatexExporter
import com.mathflow.app.input.MathFieldDocument
import com.mathflow.app.input.MathFieldSerializer
import com.mathflow.app.input.MathFraction
import com.mathflow.app.input.MathFunctionCall
import com.mathflow.app.input.MathIntegral
import com.mathflow.app.input.MathMatrix
import com.mathflow.app.input.MathNumber
import com.mathflow.app.input.MathOperator
import com.mathflow.app.input.MathRoot
import com.mathflow.app.input.MathSequence
import com.mathflow.app.input.MathSystem
import com.mathflow.app.input.MathVariable
import com.mathflow.app.ui.export.MathPdfExporter
import com.mathflow.app.ui.export.PdfSection
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking

class Stage3LiveSheetAndExportTest {

    // --- 1. Multi-sheet Room repository, legacy migration & templates ---

    @Test
    fun liveSheetRepositoryMigratesLegacyLinesAndSupportsSheetsAndTemplates() = runBlocking {
        assertTrue(CalculationDatabase.ALL_MIGRATIONS.any { it.startVersion == 4 && it.endVersion == 5 })

        val dao = InMemoryLiveSheetDao()
        val repo = LiveSheetRepository(dao)

        val migratedId = repo.ensureInitializedFromLegacy(listOf("U = 220", "R = 44", "I = U / R"))
        assertNotNull(migratedId)
        val sheetsAfterMigration = repo.sheets.first()
        assertEquals(1, sheetsAfterMigration.size)
        assertEquals(listOf("U = 220", "R = 44", "I = U / R"), sheetsAfterMigration.single().decodeLines())

        // Idempotent second call must NOT duplicate
        assertEquals(null, repo.ensureInitializedFromLegacy(listOf("ignored = 1")))
        assertEquals(1, repo.sheets.first().size)

        // Create, rename, update, save template, delete
        val secondId = repo.createSheet("Балка", listOf("L = 4", "F = 100"))
        repo.renameSheet(secondId, "Изгиб балки")
        repo.updateLines(secondId, listOf("L = 4", "F = 100", "M = F * L / 4"))
        val updated = dao.getById(secondId)!!
        assertEquals("Изгиб балки", updated.title)
        assertEquals(3, updated.decodeLines().size)

        repo.saveAsTemplate("Мой расчёт", updated.decodeLines())
        val templates = repo.templates.first()
        assertEquals(1, templates.size)
        assertTrue(templates.single().isTemplate)
        assertEquals("Мой расчёт", templates.single().title)

        repo.deleteSheet(secondId)
        assertEquals(1, repo.sheets.first().size)
    }

    // --- 2. Contextual uppercase I (variable) vs lowercase i (imaginary unit) ---

    @Test
    fun liveSheetDistinguishesUppercaseIVariableFromLowercaseImaginaryUnit() {
        val rows = LiveSheetEngine.evaluateSheet(
            listOf(
                LiveSheetLineInput(1L, "U = 220"),
                LiveSheetLineInput(2L, "R = 44"),
                LiveSheetLineInput(3L, "I = U / R"),
                LiveSheetLineInput(4L, "P = U * I"),
                LiveSheetLineInput(5L, "z = 3 + 4*i"),
                LiveSheetLineInput(6L, "i = 10")
            )
        )
        assertFalse(rows[2].isError, "I = U / R must succeed, got: ${rows[2].displayResult}")
        assertEquals(5.0, rows[2].numericValue!!, 1e-9)
        assertFalse(rows[3].isError, "P = U * I must succeed, got: ${rows[3].displayResult}")
        assertEquals(1100.0, rows[3].numericValue!!, 1e-9)

        assertFalse(rows[4].isError, "z = 3 + 4*i must evaluate as complex, got: ${rows[4].displayResult}")
        assertTrue("i" in rows[4].displayResult, "Expected imaginary unit in ${rows[4].displayResult}")

        assertTrue(rows[5].isError, "Assigning lowercase i must fail")
        assertTrue(rows[5].displayResult.contains("мнимая единица"))
    }

    // --- 3. Inline mini-graph detection & reactive parameter propagation ---

    @Test
    fun liveSheetDetectsInlineGraphWithUpstreamParameters() {
        val rows = LiveSheetEngine.evaluateSheet(
            listOf(
                LiveSheetLineInput(1L, "a = 3"),
                LiveSheetLineInput(2L, "b = 1"),
                LiveSheetLineInput(3L, "f(x) = a * sin(x) + b")
            ),
            angleMode = AngleMode.RAD
        )
        val graphRow = rows[2]
        assertFalse(graphRow.isError)
        assertNotNull(graphRow.inlineGraphExpression)
        assertEquals(3.0, graphRow.inlineGraphParams["a"]!!, 1e-9)
        assertEquals(1.0, graphRow.inlineGraphParams["b"]!!, 1e-9)

        val compiled = GraphEngine.compile(graphRow.inlineGraphExpression!!)
        assertNotNull(compiled)
        val yAtHalfPi = GraphEngine.evalSpecY(compiled, PI / 2.0, AngleMode.RAD, graphRow.inlineGraphParams)
        assertTrue(abs(yAtHalfPi - 4.0) < 1e-9, "Expected 3*sin(pi/2)+1 = 4, got $yAtHalfPi")
    }

    // --- 4. Offline LaTeX serializer ---

    @Test
    fun mathLatexExporterSerializes2DMathStructuresCleanly() {
        val doc = MathFieldDocument(
            root = MathSequence(
                listOf(
                    MathFraction(
                        MathSequence(listOf(MathRoot(MathSequence(listOf(MathVariable("x")))))),
                        MathSequence(listOf(MathNumber("2")))
                    ),
                    MathOperator("+"),
                    MathIntegral(
                        body = MathSequence(listOf(MathVariable("x"))),
                        lower = MathSequence(listOf(MathNumber("0"))),
                        upper = MathSequence(listOf(MathNumber("1"))),
                        variable = "x"
                    ),
                    MathOperator("+"),
                    MathFunctionCall(
                        "log",
                        listOf(
                            MathSequence(listOf(MathNumber("5"))),
                            MathSequence(listOf(MathNumber("25")))
                        )
                    )
                )
            )
        )
        val latex = MathLatexExporter.toLatex(doc)
        assertTrue(latex.contains("\\frac{\\sqrt{x}}{2}"), "Unexpected LaTeX: $latex")
        assertTrue(latex.contains("\\int_{0}^{1} x \\, dx"), "Unexpected LaTeX: $latex")
        assertTrue(latex.contains("\\log_{5}\\left(25\\right)"), "Unexpected LaTeX: $latex")

        val matrixDoc = MathFieldDocument(
            root = MathSequence(
                listOf(
                    MathMatrix(
                        rows = 2,
                        cols = 2,
                        cells = listOf(
                            MathSequence(listOf(MathNumber("1"))),
                            MathSequence(listOf(MathNumber("2"))),
                            MathSequence(listOf(MathNumber("3"))),
                            MathSequence(listOf(MathNumber("4")))
                        )
                    )
                )
            )
        )
        assertEquals("\\begin{pmatrix} 1 & 2 \\\\ 3 & 4 \\end{pmatrix}", MathLatexExporter.toLatex(matrixDoc))

        val sysDoc = MathFieldDocument(
            root = MathSequence(
                listOf(
                    MathSystem(
                        listOf(
                            MathSequence(listOf(MathVariable("x"), MathOperator("="), MathNumber("1"))),
                            MathSequence(listOf(MathVariable("y"), MathOperator("="), MathNumber("2")))
                        )
                    )
                )
            )
        )
        assertTrue(MathLatexExporter.toLatex(sysDoc).startsWith("\\begin{cases}"))
    }

    // --- 5. Offline Vector PDF Pagination & Layout Planner ---

    @Test
    fun mathPdfExporterBuildsPaginatedA4DocumentPlan() {
        val longSections = (1..20).map { i ->
            PdfSection(
                heading = "Шаг $i",
                body = "x^2 + ${i}x - ${i * 2} = 0  →  решение проверено офлайн без сети и внешних шрифтов",
                detail = "Дополнительное пояснение для шага $i"
            )
        }
        val pages = MathPdfExporter.buildDocumentPlan(
            title = "Ход решения",
            subtitle = "MathFlow · офлайн",
            sections = longSections,
            footer = "Ответ: x = 2"
        )
        assertTrue(pages.size >= 2, "Expected multi-page pagination, got ${pages.size}")
        assertEquals(1, pages.first().pageNumber)
        assertEquals("Ход решения", pages.first().lines.first().text)
        assertTrue(pages.last().lines.any { it.text.contains("Ответ: x = 2") })
    }

    // --- 6. Surface3DEngine "Сфера +" smooth boundary rim & Marching Squares slice ---

    @Test
    fun surface3DSphereHasSmoothBoundaryRimAndValidSliceContour() {
        val grid = Surface3DEngine.sampleSurface(
            rawExpr = "sqrt(16 - x^2 - y^2)",
            bound = 5.0,
            angleMode = AngleMode.RAD,
            gridSize = 30
        )
        assertTrue(grid.zs.count { it.isFinite() } > 400)
        assertTrue(grid.boundaryTriCount > 40, "Expected smooth interpolated boundary triangles along r=4 rim, got ${grid.boundaryTriCount}")
        // Boundary vertices should reach close to z = 0 smoothly
        var minRimZ = Float.POSITIVE_INFINITY
        for (t in 0 until grid.boundaryTriCount) {
            val base = t * 9
            minRimZ = minOf(minRimZ, grid.boundaryTris[base + 2], grid.boundaryTris[base + 5], grid.boundaryTris[base + 8])
        }
        assertTrue(minRimZ < 0.25f, "Expected smooth rim near z=0, got minRimZ=$minRimZ")

        val scratch = Surface3DRenderScratch()
        val quadCount = Surface3DEngine.projectAndSort(grid, 0.7f, 0.55f, 1f, 800f, 800f, scratch)
        assertTrue(quadCount > 200, "Expected interior quads, got $quadCount")
        assertTrue(scratch.cachedTriCount > 40, "Expected projected boundary triangles, got ${scratch.cachedTriCount}")
        val segCount = Surface3DEngine.extractContourSegments(grid, 2.0, scratch)
        assertTrue(segCount > 20, "Expected circular z=2 contour segments, got $segCount")
    }

    // --- 7. Zero Mojibake across all Kotlin & XML main sources ---

    @Test
    fun mainSourcesContainZeroUtf8Mojibake() {
        val projectRoot = File(System.getProperty("user.dir") ?: ".").let { dir ->
            if (File(dir, "src/main").exists()) dir else File(dir, "app")
        }
        val mainDir = File(projectRoot, "src/main")
        assertTrue(mainDir.exists(), "Expected src/main at ${mainDir.absolutePath}")
        val mojibakeRegex = Regex("(?:Р[А-Яа-яЁё]|С[А-Яа-яЁё]){2,}|Ð[\\u0080-\\u00BF]|Ñ[\\u0080-\\u00BF]")
        val offenders = mutableListOf<String>()
        mainDir.walkTopDown()
            .filter { it.isFile && (it.extension == "kt" || it.extension == "xml") }
            .forEach { file ->
                val text = file.readText(Charsets.UTF_8)
                if (mojibakeRegex.containsMatchIn(text)) {
                    offenders += file.name
                }
            }
        assertTrue(offenders.isEmpty(), "Detected mojibake in files: $offenders")
    }

    private class InMemoryLiveSheetDao : LiveSheetDao {
        private var nextId = 1L
        private val store = MutableStateFlow<List<LiveSheetEntity>>(emptyList())

        override fun observeSheets(): Flow<List<LiveSheetEntity>> =
            store.map { list -> list.filter { !it.isTemplate }.sortedByDescending { it.updatedAt } }

        override fun observeTemplates(): Flow<List<LiveSheetEntity>> =
            store.map { list -> list.filter { it.isTemplate }.sortedByDescending { it.updatedAt } }

        override fun observeAll(): Flow<List<LiveSheetEntity>> = store

        override suspend fun getById(id: Long): LiveSheetEntity? = store.value.firstOrNull { it.id == id }

        override suspend fun countSheets(): Int = store.value.count { !it.isTemplate }

        override suspend fun insert(sheet: LiveSheetEntity): Long {
            val assignedId = nextId++
            store.value = store.value + sheet.copy(id = assignedId)
            return assignedId
        }

        override suspend fun update(sheet: LiveSheetEntity) {
            store.value = store.value.map { if (it.id == sheet.id) sheet else it }
        }

        override suspend fun deleteById(id: Long) {
            store.value = store.value.filterNot { it.id == id }
        }
    }
}
