package com.example

import com.example.domain.logic.TranscriptMerger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TranscriptMergerTest {

    @Test
    fun `appends new speech without overwriting existing text`() {
        val first = TranscriptMerger.merge("", "Aaj hum ek new AI application banayenge")
        assertFalse(first.wasDuplicate)
        assertEquals("Aaj hum ek new AI application banayenge", first.mergedText)

        val second = TranscriptMerger.merge(first.mergedText, "jisme advanced features honge.")
        assertFalse(second.wasDuplicate)
        assertEquals(
            "Aaj hum ek new AI application banayenge jisme advanced features honge.",
            second.mergedText
        )
        assertEquals("jisme advanced features honge.", second.appendedDelta)
    }

    @Test
    fun `prevents exact duplicate speech segments`() {
        val existing = "Meeting notes start here"
        val result = TranscriptMerger.merge(existing, "Meeting notes start here")
        assertTrue(result.wasDuplicate)
        assertEquals(existing, result.mergedText)
        assertEquals("", result.appendedDelta)
    }

    @Test
    fun `prevents case and punctuation normalized duplicates`() {
        val existing = "Hello team, welcome to AXION!"
        val result = TranscriptMerger.merge(existing, "welcome to axion")
        assertTrue(result.wasDuplicate)
        assertEquals(existing, result.mergedText)
    }

    @Test
    fun `deduplicates overlapping suffix and prefix words across chunk restarts`() {
        val existing = "Aaj hum ek new AI application"
        val incoming = "new AI application banayenge jisme advanced features honge"
        val result = TranscriptMerger.merge(existing, incoming)
        assertFalse(result.wasDuplicate)
        assertEquals(
            "Aaj hum ek new AI application banayenge jisme advanced features honge",
            result.mergedText
        )
        assertEquals("banayenge jisme advanced features honge", result.appendedDelta)
    }

    @Test
    fun `preserves Hindi Devanagari and English mixed Hinglish text`() {
        val first = TranscriptMerger.merge("", "आज हम एक नया Android app बनाएंगे")
        val second = TranscriptMerger.merge(first.mergedText, "जिसमें ML Kit OCR होगा")
        assertEquals("आज हम एक नया Android app बनाएंगे जिसमें ML Kit OCR होगा", second.mergedText)
        assertEquals(12, TranscriptMerger.countWords(second.mergedText))
    }

    @Test
    fun `ignores empty or whitespace speech input`() {
        val existing = "Existing note text"
        val result = TranscriptMerger.merge(existing, "   \t  ")
        assertTrue(result.wasDuplicate)
        assertEquals(existing, result.mergedText)
    }

    @Test
    fun `formats recording durations accurately`() {
        assertEquals("00:00", TranscriptMerger.formatDuration(0))
        assertEquals("01:05", TranscriptMerger.formatDuration(65))
        assertEquals("01:02:03", TranscriptMerger.formatDuration(3723))
    }
}
