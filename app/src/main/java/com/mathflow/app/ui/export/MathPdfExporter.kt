package com.mathflow.app.ui.export

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import androidx.core.graphics.toColorInt
import com.mathflow.app.engine.EngineStrings
import java.io.File
import java.io.FileOutputStream

data class PdfSection(
    val heading: String,
    val body: String,
    val detail: String? = null
)

data class PdfPagePlan(
    val pageNumber: Int,
    val lines: List<PdfLineSpec>
)

data class PdfLineSpec(
    val text: String,
    val kind: PdfLineKind
)

enum class PdfLineKind {
    TITLE, SUBTITLE, SECTION_HEADING, BODY, DETAIL, FOOTER
}

/**
 * 100% offline vector PDF generator using Android's system [PdfDocument] + [FileProvider].
 * Zero network permissions, zero external dependencies, crisp scalable text on A4 pages (595×842 pt).
 */
object MathPdfExporter {

    const val A4_WIDTH_PT = 595
    const val A4_HEIGHT_PT = 842
    private const val MARGIN_PT = 44f
    private const val MAX_CHARS_PER_LINE = 66
    private const val MAX_LINES_PER_PAGE = 34

    /** Pure-Kotlin deterministic A4 pagination & line-wrapping planner (JVM unit-testable). */
    fun buildDocumentPlan(
        title: String,
        subtitle: String,
        sections: List<PdfSection>,
        footer: String? = null
    ): List<PdfPagePlan> {
        val allLines = mutableListOf<PdfLineSpec>()
        allLines += PdfLineSpec(title.trim().ifEmpty { "MathFlow" }, PdfLineKind.TITLE)
        if (subtitle.isNotBlank()) {
            allLines += PdfLineSpec(subtitle.trim(), PdfLineKind.SUBTITLE)
        }
        for (sec in sections) {
            if (sec.heading.isNotBlank()) {
                wrapText(sec.heading, MAX_CHARS_PER_LINE).forEach {
                    allLines += PdfLineSpec(it, PdfLineKind.SECTION_HEADING)
                }
            }
            if (sec.body.isNotBlank()) {
                sec.body.lines().forEach { rawLine ->
                    wrapText(rawLine, MAX_CHARS_PER_LINE).forEach {
                        allLines += PdfLineSpec(it, PdfLineKind.BODY)
                    }
                }
            }
            if (!sec.detail.isNullOrBlank()) {
                wrapText(sec.detail, MAX_CHARS_PER_LINE + 6).forEach {
                    allLines += PdfLineSpec(it, PdfLineKind.DETAIL)
                }
            }
        }
        if (!footer.isNullOrBlank()) {
            wrapText(footer, MAX_CHARS_PER_LINE).forEach {
                allLines += PdfLineSpec(it, PdfLineKind.FOOTER)
            }
        }
        if (allLines.isEmpty()) {
            allLines += PdfLineSpec("MathFlow", PdfLineKind.TITLE)
        }
        return allLines.chunked(MAX_LINES_PER_PAGE).mapIndexed { idx, chunk ->
            PdfPagePlan(pageNumber = idx + 1, lines = chunk)
        }
    }

    internal fun wrapText(text: String, maxChars: Int): List<String> {
        val clean = text.trim()
        if (clean.length <= maxChars) return listOf(clean)
        val out = mutableListOf<String>()
        var remaining = clean
        while (remaining.length > maxChars) {
            val splitAt = remaining.lastIndexOf(' ', maxChars).takeIf { it > maxChars / 2 } ?: maxChars
            out += remaining.substring(0, splitAt).trimEnd()
            remaining = remaining.substring(splitAt).trimStart()
        }
        if (remaining.isNotEmpty()) out += remaining
        return out
    }

    /** Generates a vector A4 PDF in cacheDir/shared_cards/ and opens Android ShareSheet via FileProvider. */
    fun shareVectorPdf(
        context: Context,
        fileName: String,
        title: String,
        subtitle: String,
        sections: List<PdfSection>,
        footer: String? = null
    ): Boolean = runCatching {
        val pages = buildDocumentPlan(title, subtitle, sections, footer)
        val pdf = PdfDocument()
        try {
            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = "#111827".toColorInt()
                textSize = 20f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = "#4B5563".toColorInt()
                textSize = 11f
            }
            val headingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = "#1D4ED8".toColorInt()
                textSize = 12.5f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = "#111827".toColorInt()
                textSize = 12.5f
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
            }
            val detailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = "#6B7280".toColorInt()
                textSize = 10.5f
            }
            val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = "#1E3A8A".toColorInt()
                textSize = 13.5f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val rulePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = "#D1D5DB".toColorInt()
                strokeWidth = 1f
            }

            for (pagePlan in pages) {
                val pageInfo = PdfDocument.PageInfo.Builder(A4_WIDTH_PT, A4_HEIGHT_PT, pagePlan.pageNumber).create()
                val page = pdf.startPage(pageInfo)
                val canvas = page.canvas
                canvas.drawColor(Color.WHITE)

                var y = MARGIN_PT + 16f
                for (line in pagePlan.lines) {
                    when (line.kind) {
                        PdfLineKind.TITLE -> {
                            canvas.drawText(line.text, MARGIN_PT, y, titlePaint)
                            y += 24f
                        }
                        PdfLineKind.SUBTITLE -> {
                            canvas.drawText(line.text, MARGIN_PT, y, subPaint)
                            y += 12f
                            canvas.drawLine(MARGIN_PT, y, A4_WIDTH_PT - MARGIN_PT, y, rulePaint)
                            y += 20f
                        }
                        PdfLineKind.SECTION_HEADING -> {
                            y += 6f
                            canvas.drawText(line.text, MARGIN_PT, y, headingPaint)
                            y += 17f
                        }
                        PdfLineKind.BODY -> {
                            canvas.drawText(line.text, MARGIN_PT + 8f, y, bodyPaint)
                            y += 17f
                        }
                        PdfLineKind.DETAIL -> {
                            canvas.drawText(line.text, MARGIN_PT + 8f, y, detailPaint)
                            y += 15f
                        }
                        PdfLineKind.FOOTER -> {
                            y += 10f
                            canvas.drawLine(MARGIN_PT, y - 14f, A4_WIDTH_PT - MARGIN_PT, y - 14f, rulePaint)
                            canvas.drawText(line.text, MARGIN_PT, y, footerPaint)
                            y += 20f
                        }
                    }
                }
                canvas.drawText(
                    EngineStrings.t(
                        "MathFlow (офлайн) · стр. ${pagePlan.pageNumber}/${pages.size}",
                        "MathFlow (offline) · p. ${pagePlan.pageNumber}/${pages.size}"
                    ),
                    MARGIN_PT,
                    A4_HEIGHT_PT - 24f,
                    detailPaint
                )
                pdf.finishPage(page)
            }

            val dir = File(context.cacheDir, "shared_cards").apply { mkdirs() }
            val safeName = fileName.replace(Regex("[^A-Za-z0-9_.-]"), "_").ifEmpty { "mathflow_export.pdf" }
            val outFile = File(dir, if (safeName.endsWith(".pdf")) safeName else "$safeName.pdf")
            FileOutputStream(outFile).use { fos -> pdf.writeTo(fos) }

            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                outFile
            )
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "MathFlow — $title")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(shareIntent, EngineStrings.t("Экспорт PDF MathFlow", "Export MathFlow PDF")))
            true
        } finally {
            pdf.close()
        }
    }.getOrDefault(false)
}
