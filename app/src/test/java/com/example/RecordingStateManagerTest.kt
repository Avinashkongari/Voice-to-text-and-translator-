package com.example

import com.example.domain.model.RecordingStatus
import com.example.domain.model.SpeechEngineMode
import com.example.domain.model.SpeechLanguage
import com.example.service.LiveTranscriptSegment
import com.example.service.VoiceSessionStateHolder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RecordingStateManagerTest {

    @Test
    fun `manages full recording lifecycle with pause resume recover and save`() {
        val holder = VoiceSessionStateHolder()
        assertEquals(RecordingStatus.IDLE, holder.state.value.status)

        holder.beginSession(
            noteId = 42L,
            title = "Standup Note",
            existingTranscript = "",
            existingDurationSec = 0L,
            language = SpeechLanguage.HINGLISH,
            engineMode = SpeechEngineMode.ANDROID_HYBRID,
            autoTranslate = false
        )
        assertEquals(RecordingStatus.RECORDING, holder.state.value.status)
        assertEquals(42L, holder.state.value.activeNoteId)

        holder.onTickSecond()
        holder.onTickSecond()
        assertEquals(2L, holder.state.value.elapsedSeconds)

        holder.onSegmentMerged(
            mergedFullText = "Aaj sprint planning hai",
            appendedDelta = "Aaj sprint planning hai",
            languageCode = "HI-EN"
        )
        assertEquals(4, holder.state.value.wordCount)
        assertEquals(1, holder.state.value.segments.size)

        holder.onPaused()
        assertEquals(RecordingStatus.PAUSED, holder.state.value.status)
        holder.onTickSecond() // Timer should not advance while paused
        assertEquals(2L, holder.state.value.elapsedSeconds)

        holder.onResumed()
        assertEquals(RecordingStatus.RECORDING, holder.state.value.status)

        holder.onRecovering("Recovering after silence")
        assertEquals(RecordingStatus.RECOVERING, holder.state.value.status)
        holder.onListeningReady()
        assertEquals(RecordingStatus.RECORDING, holder.state.value.status)

        holder.onStoppedAndSaved()
        assertEquals(RecordingStatus.IDLE, holder.state.value.status)
        assertEquals("Aaj sprint planning hai", holder.state.value.fullTranscript)
    }

    @Test
    fun `handles error state and clears cleanly`() {
        val holder = VoiceSessionStateHolder()
        holder.beginSession(
            noteId = 1L,
            title = "Test",
            existingTranscript = "Saved line",
            existingDurationSec = 5L,
            language = SpeechLanguage.ENGLISH_IN,
            engineMode = SpeechEngineMode.ANDROID_ON_DEVICE_OFFLINE,
            autoTranslate = false
        )

        holder.onError("Microphone permission revoked")
        assertEquals(RecordingStatus.ERROR, holder.state.value.status)
        assertEquals("Microphone permission revoked", holder.state.value.errorMessage)
        assertEquals("Saved line", holder.state.value.fullTranscript)

        holder.clearError()
        assertEquals(RecordingStatus.IDLE, holder.state.value.status)
        assertNull(holder.state.value.errorMessage)
    }

    @Test
    fun `restores unfinished draft when idle`() {
        val holder = VoiceSessionStateHolder()
        holder.restoreDraftPreview(
            noteId = 99L,
            title = "Restored Draft",
            content = "Draft text from previous session",
            durationSeconds = 75L,
            segments = listOf(LiveTranscriptSegment("Draft text from previous session", 12L, 1000L, "AUTO"))
        )
        assertEquals(99L, holder.state.value.activeNoteId)
        assertEquals(75L, holder.state.value.elapsedSeconds)
        assertEquals(5, holder.state.value.wordCount)
    }
}
