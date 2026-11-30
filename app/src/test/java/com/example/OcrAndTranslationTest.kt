package com.example

import com.example.domain.logic.ExportableNote
import com.example.domain.logic.NoteExporter
import com.example.domain.logic.OcrResultFormatter
import com.example.domain.logic.OcrTextBlock
import com.example.domain.logic.TranslationCache
import com.example.domain.model.OcrStatus
import com.example.domain.model.TranslationLanguage
import com.example.service.ScreenSessionStateHolder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OcrAndTranslationTest {

    @Test
    fun `formats OCR blocks in natural reading order and deduplicates overlapping multi-script lines`() {
        val blocks = listOf(
            OcrTextBlock("Second paragraph", listOf("Second paragraph"), top = 300, left = 20),
            OcrTextBlock("Right header", listOf("Right header"), top = 48, left = 320),
            OcrTextBlock("Left header", listOf("Left header"), top = 40, left = 20),
            OcrTextBlock("Duplicate", listOf("Left header"), top = 42, left = 22)
        )

        val formatted = OcrResultFormatter.formatBlocks(blocks)
        assertFalse(formatted.isEmpty)
        assertEquals(3, formatted.lineCount)
        assertEquals("Left header\n\nRight header\n\nSecond paragraph", formatted.combinedText)
    }

    @Test
    fun `detects uniform blank or protected FLAG_SECURE frames`() {
        assertTrue(OcrResultFormatter.isLikelyBlankOrProtectedFrame(intArrayOf(0, 0, 0, 0)))
        assertTrue(OcrResultFormatter.isLikelyBlankOrProtectedFrame(intArrayOf()))
        assertFalse(OcrResultFormatter.isLikelyBlankOrProtectedFrame(intArrayOf(0xFF000000.toInt(), 0xFFFFFFFF.toInt())))
    }

    @Test
    fun `translation cache stores hits and evicts oldest beyond capacity`() {
        val cache = TranslationCache(maxEntries = 2)
        cache.put("en", "hi", "Hello", "नमस्ते")
        cache.put("en", "hi", "Good morning", "सुप्रभात")
        assertEquals("नमस्ते", cache.get("en", "hi", "Hello"))

        // Adding 3rd entry evicts least recently used ("Good morning")
        cache.put("en", "hi", "Thank you", "धन्यवाद")
        assertEquals(2, cache.size())
        assertNull(cache.get("en", "hi", "Good morning"))
        assertEquals("नमस्ते", cache.get("en", "hi", "Hello"))
        assertEquals("धन्यवाद", cache.get("en", "hi", "Thank you"))
    }

    @Test
    fun `screen session state holder updates overlay and translation results`() {
        val holder = ScreenSessionStateHolder()
        holder.onServiceStarted(TranslationLanguage.AUTO_DETECT, TranslationLanguage.HINDI)
        assertTrue(holder.state.value.isOverlayServiceActive)
        assertTrue(holder.state.value.isBubbleVisible)

        holder.onTranslationReady("Settings", "सेटिंग्स", "EN")
        assertEquals(OcrStatus.READY, holder.state.value.ocrStatus)
        assertEquals("सेटिंग्स", holder.state.value.lastTranslatedText)
        assertEquals("EN", holder.state.value.lastDetectedLanguage)

        holder.onServiceStopped()
        assertFalse(holder.state.value.isOverlayServiceActive)
        assertFalse(holder.state.value.isBubbleVisible)
    }

    @Test
    fun `builds formatted plain text export with metadata`() {
        val note = ExportableNote(
            title = "AI Design Review",
            content = "Aaj hum ek new AI application banayenge.",
            languageTag = "HI-EN",
            createdAtMs = 1700000000000L,
            updatedAtMs = 1700000060000L,
            durationSeconds = 95L,
            wordCount = 7,
            charCount = 40
        )
        val plain = NoteExporter.buildPlainText(note)
        assertTrue(plain.contains("AI Design Review"))
        assertTrue(plain.contains("01:35"))
        assertTrue(plain.contains("Aaj hum ek new AI application banayenge."))
    }
}
