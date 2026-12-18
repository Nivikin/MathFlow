package com.mathflow.app.ui.export

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.content.FileProvider
import androidx.core.graphics.createBitmap
import androidx.core.graphics.toColorInt
import com.mathflow.app.engine.EngineStrings
import java.io.File
import java.io.FileOutputStream

/**
 * 100% offline Liquid Glass PNG card renderer and Android ShareSheet exporter.
 * Uses FileProvider over the app cache directory — zero network or external storage permissions.
 */
object MathCardExporter {

    fun shareResultCard(
        context: Context,
        title: String,
        lines: List<String>,
        highlightFooter: String? = null
    ): Boolean = runCatching {
        val bitmap = renderCardBitmap(title, lines, highlightFooter)
        val dir = File(context.cacheDir, "shared_cards").apply { mkdirs() }
        val outFile = File(dir, "mathflow_card.png")
        FileOutputStream(outFile).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }
        bitmap.recycle()

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            outFile
        )
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "MathFlow — $title")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, EngineStrings.t("Поделиться карточкой MathFlow", "Share MathFlow card")))
        true
    }.getOrDefault(false)

    internal fun renderCardBitmap(
        title: String,
        lines: List<String>,
        highlightFooter: String? = null
    ): Bitmap {
        val width = 1080
        val cleanLines = lines.filter { it.isNotBlank() }.take(14)
        val lineHeight = 58
        val headerHeight = 168
        val footerHeight = if (!highlightFooter.isNullOrBlank()) 150 else 86
        val height = (headerHeight + cleanLines.size * lineHeight + footerHeight + 90).coerceIn(480, 1920)

        val bmp = createBitmap(width, height)
        val canvas = Canvas(bmp)

        // Deep Liquid Glass dark gradient backdrop
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, width.toFloat(), height.toFloat(),
                intArrayOf("#0D1220".toColorInt(), "#16213B".toColorInt(), "#0F1524".toColorInt()),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        // Inner glass card surface
        val cardRect = RectF(48f, 48f, width - 48f, height - 48f)
        val cardFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(215, 25, 32, 48)
        }
        val cardStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
            color = Color.argb(55, 255, 255, 255)
        }
        canvas.drawRoundRect(cardRect, 44f, 44f, cardFill)
        canvas.drawRoundRect(cardRect, 44f, 44f, cardStroke)

        // Brand badge + Title
        val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = "#A9C4FF".toColorInt()
            textSize = 28f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText(EngineStrings.t("MathFlow · офлайн", "MathFlow · offline"), 96f, 114f, badgePaint)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 44f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText(title.take(36), 96f, 174f, titlePaint)

        val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(40, 255, 255, 255)
            strokeWidth = 2f
        }
        canvas.drawLine(96f, 206f, width - 96f, 206f, dividerPaint)

        // Content rows
        val rowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = "#E6ECF8".toColorInt()
            textSize = 34f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }
        var y = 266f
        for (line in cleanLines) {
            canvas.drawText(line.take(48), 96f, y, rowPaint)
            y += lineHeight
        }

        // Highlighted footer answer box
        if (!highlightFooter.isNullOrBlank()) {
            val boxTop = (height - 178f).coerceAtLeast(y + 12f)
            val footerRect = RectF(90f, boxTop, width - 90f, boxTop + 92f)
            val footerFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(190, 40, 70, 122)
            }
            canvas.drawRoundRect(footerRect, 26f, 26f, footerFill)

            val ansPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = "#DCE6FF".toColorInt()
                textSize = 38f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            canvas.drawText(highlightFooter.take(40), 122f, boxTop + 60f, ansPaint)
        }

        return bmp
    }
}
