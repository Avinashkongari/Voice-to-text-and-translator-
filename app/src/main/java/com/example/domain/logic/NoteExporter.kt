package com.example.domain.logic

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ExportableNote(
    val title: String,
    val content: String,
    val languageTag: String,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val durationSeconds: Long,
    val wordCount: Int,
    val charCount: Int
)

/**
 * Exports notes to TXT and multi-page PDF via Android Storage Access Framework (zero storage permissions).
 */
object NoteExporter {

    private val dateFormatter = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault())

    fun buildPlainText(note: ExportableNote): String {
        val created = dateFormatter.format(Date(note.createdAtMs))
        val updated = dateFormatter.format(Date(note.updatedAtMs))
        val duration = TranscriptMerger.formatDuration(note.durationSeconds)
        return buildString {
            appendLine(note.title)
            appendLine("=".repeat(note.title.length.coerceIn(12, 48)))
            appendLine("Language: ${note.languageTag} | Duration: $duration | Words: ${note.wordCount} | Characters: ${note.charCount}")
            appendLine("Created: $created | Updated: $updated")
            appendLine()
            appendLine(note.content)
        }
    }

    fun exportAsTxt(context: Context, uri: Uri, note: ExportableNote): Result<Unit> {
        return try {
            context.contentResolver.openOutputStream(uri)?.use { stream ->
                stream.write(buildPlainText(note).toByteArray(Charsets.UTF_8))
                stream.flush()
            } ?: return Result.failure(IOException("Unable to open destination file."))
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun exportAsPdf(context: Context, uri: Uri, note: ExportableNote): Result<Unit> {
        val pdfDocument = PdfDocument()
        return try {
            val pageWidth = 595 // A4 width in PostScript points (72 dpi)
            val pageHeight = 842 // A4 height
            val margin = 44f
            val contentWidth = pageWidth - margin * 2

            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#0F172A")
                textSize = 20f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#475569")
                textSize = 10f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            }
            val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#CBD5E1")
                strokeWidth = 1f
            }
            val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#1E293B")
                textSize = 12f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            }

            val wrappedLines = wrapParagraphs(note.content, bodyPaint, contentWidth)
            val lineHeight = 18f
            var pageNumber = 1
            var pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
            var page = pdfDocument.startPage(pageInfo)
            var canvas = page.canvas
            var y = margin + 20f

            // Header on Page 1
            canvas.drawText("AXION VOICE NOTE", margin, y - 10f, metaPaint)
            y += 14f
            val titleLines = wrapParagraphs(note.title, titlePaint, contentWidth)
            for (line in titleLines) {
                canvas.drawText(line, margin, y, titlePaint)
                y += 24f
            }
            val metaText =
                "Lang: ${note.languageTag}  •  Duration: ${TranscriptMerger.formatDuration(note.durationSeconds)}  •  ${note.wordCount} words  •  ${dateFormatter.format(Date(note.updatedAtMs))}"
            canvas.drawText(metaText, margin, y, metaPaint)
            y += 12f
            canvas.drawLine(margin, y, pageWidth - margin, y, dividerPaint)
            y += 24f

            for (line in wrappedLines) {
                if (y > pageHeight - margin - 20f) {
                    canvas.drawText("Page $pageNumber", pageWidth - margin - 42f, pageHeight - 22f, metaPaint)
                    pdfDocument.finishPage(page)
                    pageNumber++
                    pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
                    page = pdfDocument.startPage(pageInfo)
                    canvas = page.canvas
                    y = margin + 16f
                }
                canvas.drawText(line, margin, y, bodyPaint)
                y += lineHeight
            }

            canvas.drawText("Page $pageNumber", pageWidth - margin - 42f, pageHeight - 22f, metaPaint)
            pdfDocument.finishPage(page)

            context.contentResolver.openOutputStream(uri)?.use { stream ->
                pdfDocument.writeTo(stream)
                stream.flush()
            } ?: return Result.failure(IOException("Unable to open PDF destination."))
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            pdfDocument.close()
        }
    }

    private fun wrapParagraphs(text: String, paint: Paint, maxWidth: Float): List<String> {
        val result = mutableListOf<String>()
        val paragraphs = text.split("\n")
        for (paragraph in paragraphs) {
            if (paragraph.isBlank()) {
                result.add("")
                continue
            }
            val words = paragraph.split(Regex("\\s+"))
            var currentLine = StringBuilder()
            for (word in words) {
                val candidate = if (currentLine.isEmpty()) word else "$currentLine $word"
                if (paint.measureText(candidate) <= maxWidth) {
                    currentLine = StringBuilder(candidate)
                } else {
                    if (currentLine.isNotEmpty()) {
                        result.add(currentLine.toString())
                    }
                    currentLine = StringBuilder(word)
                }
            }
            if (currentLine.isNotEmpty()) {
                result.add(currentLine.toString())
            }
        }
        return result
    }
}
