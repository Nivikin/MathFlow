package com.mathflow.app

import android.content.ContextWrapper
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import androidx.core.content.IntentCompat
import androidx.test.platform.app.InstrumentationRegistry
import com.mathflow.app.ui.export.MathCardExporter
import com.mathflow.app.ui.export.MathPdfExporter
import com.mathflow.app.ui.export.PdfSection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineExportTest {
    // Intercept the chooser locally. Exercise real encoding, FileProvider and ContentResolver.
    private val context = object : ContextWrapper(InstrumentationRegistry.getInstrumentation().targetContext) {
        lateinit var chooser: Intent
        override fun startActivity(intent: Intent) { chooser = intent }
    }

    private fun stream(type: String): Uri {
        assertEquals(Intent.ACTION_CHOOSER, context.chooser.action)
        val send = requireNotNull(IntentCompat.getParcelableExtra(context.chooser, Intent.EXTRA_INTENT, Intent::class.java))
        assertEquals(Intent.ACTION_SEND, send.action)
        assertEquals(type, send.type)
        assertTrue(send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        val uri = requireNotNull(IntentCompat.getParcelableExtra(send, Intent.EXTRA_STREAM, Uri::class.java))
        assertEquals("content", uri.scheme)
        assertEquals("${context.packageName}.fileprovider", uri.authority)
        return uri
    }

    @Test
    fun pngIsReadableThroughTheSharedUri() {
        assertTrue(MathCardExporter.shareResultCard(context, "Дробь", listOf("1 ÷ 3", "1/3")))
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(stream("image/png")).use {
            BitmapFactory.decodeStream(it, null, options)
        }
        assertEquals("image/png", options.outMimeType)
        assertEquals(1080, options.outWidth)
        assertTrue(options.outHeight >= 480)
    }

    @Test
    fun pdfOpensInAndroidRenderer() {
        val sections = listOf(PdfSection("Расчёт", "12 + 34 = 46"))
        assertTrue(MathPdfExporter.shareVectorPdf(context, "qa_example", "MathFlow", "", sections))
        val input = requireNotNull(context.contentResolver.openFileDescriptor(stream("application/pdf"), "r"))
        PdfRenderer(input).use { pdf ->
            assertEquals(1, pdf.pageCount)
            pdf.openPage(0).use { page ->
                assertEquals(MathPdfExporter.A4_WIDTH_PT, page.width)
                assertEquals(MathPdfExporter.A4_HEIGHT_PT, page.height)
            }
        }
    }
}
