package com.example.service

import com.example.domain.logic.TranscriptMerger
import com.example.domain.model.RecordingStatus
import com.example.domain.model.SpeechEngineMode
import com.example.domain.model.SpeechLanguage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class LiveTranscriptSegment(
    val text: String,
    val elapsedSeconds: Long,
    val timestampMs: Long,
    val languageCode: String
)

data class VoiceSessionState(
    val status: RecordingStatus = RecordingStatus.IDLE,
    val activeNoteId: Long? = null,
    val activeNoteTitle: String = "",
    val fullTranscript: String = "",
    val partialTranscript: String = "",
    val translatedPreview: String = "",
    val segments: List<LiveTranscriptSegment> = emptyList(),
    val elapsedSeconds: Long = 0L,
    val language: SpeechLanguage = SpeechLanguage.AUTO_HINGLISH,
    val engineMode: SpeechEngineMode = SpeechEngineMode.ANDROID_HYBRID,
    val autoTranslateEnabled: Boolean = false,
    val rmsAmplitude: Float = 0.08f,
    val waveformHistory: List<Float> = List(32) { 0.08f },
    val statusDetail: String = "Ready to record",
    val errorMessage: String? = null,
    val wordCount: Int = 0,
    val charCount: Int = 0,
    val lastAutosaveMs: Long? = null
)

class VoiceSessionStateHolder {

    private val _state = MutableStateFlow(VoiceSessionState())
    val state: StateFlow<VoiceSessionState> = _state.asStateFlow()

    fun beginSession(
        noteId: Long,
        title: String,
        existingTranscript: String,
        existingDurationSec: Long,
        language: SpeechLanguage,
        engineMode: SpeechEngineMode,
        autoTranslate: Boolean
    ) {
        _state.value = VoiceSessionState(
            status = RecordingStatus.RECORDING,
            activeNoteId = noteId,
            activeNoteTitle = title,
            fullTranscript = existingTranscript,
            partialTranscript = "",
            elapsedSeconds = existingDurationSec,
            language = language,
            engineMode = engineMode,
            autoTranslateEnabled = autoTranslate,
            statusDetail = "Listening…",
            errorMessage = null,
            wordCount = TranscriptMerger.countWords(existingTranscript),
            charCount = TranscriptMerger.countChars(existingTranscript)
        )
    }

    fun restoreDraftPreview(
        noteId: Long,
        title: String,
        content: String,
        durationSeconds: Long,
        segments: List<LiveTranscriptSegment>
    ) {
        _state.update { current ->
            if (current.status == RecordingStatus.RECORDING || current.status == RecordingStatus.PAUSED) {
                current
            } else {
                current.copy(
                    activeNoteId = noteId,
                    activeNoteTitle = title,
                    fullTranscript = content,
                    elapsedSeconds = durationSeconds,
                    segments = segments,
                    wordCount = TranscriptMerger.countWords(content),
                    charCount = TranscriptMerger.countChars(content),
                    statusDetail = "Unfinished draft restored"
                )
            }
        }
    }

    fun onListeningReady() {
        _state.update { current ->
            if (current.status == RecordingStatus.PAUSED || current.status == RecordingStatus.IDLE) {
                current
            } else {
                current.copy(
                    status = RecordingStatus.RECORDING,
                    statusDetail = "Listening (${current.language.shortCode})…",
                    errorMessage = null
                )
            }
        }
    }

    fun onRmsChanged(amplitude: Float) {
        _state.update { current ->
            if (current.status != RecordingStatus.RECORDING) {
                current
            } else {
                val updatedHistory = (current.waveformHistory.drop(1) + amplitude.coerceIn(0.05f, 1.0f))
                current.copy(
                    rmsAmplitude = amplitude,
                    waveformHistory = updatedHistory
                )
            }
        }
    }

    fun onPartialText(partial: String) {
        _state.update { current ->
            val combined = if (partial.isBlank()) current.fullTranscript else "${current.fullTranscript} $partial".trim()
            current.copy(
                partialTranscript = partial,
                wordCount = TranscriptMerger.countWords(combined),
                charCount = TranscriptMerger.countChars(combined)
            )
        }
    }

    fun onSegmentMerged(
        mergedFullText: String,
        appendedDelta: String,
        languageCode: String
    ) {
        _state.update { current ->
            val newSegment = LiveTranscriptSegment(
                text = appendedDelta,
                elapsedSeconds = current.elapsedSeconds,
                timestampMs = System.currentTimeMillis(),
                languageCode = languageCode
            )
            current.copy(
                fullTranscript = mergedFullText,
                partialTranscript = "",
                segments = current.segments + newSegment,
                wordCount = TranscriptMerger.countWords(mergedFullText),
                charCount = TranscriptMerger.countChars(mergedFullText),
                lastAutosaveMs = System.currentTimeMillis()
            )
        }
    }

    fun onTranslationUpdated(translatedText: String) {
        _state.update { it.copy(translatedPreview = translatedText) }
    }

    fun onTickSecond() {
        _state.update { current ->
            if (current.status == RecordingStatus.RECORDING || current.status == RecordingStatus.RECOVERING) {
                current.copy(elapsedSeconds = current.elapsedSeconds + 1L)
            } else {
                current
            }
        }
    }

    fun onPaused() {
        _state.update { current ->
            current.copy(
                status = RecordingStatus.PAUSED,
                partialTranscript = "",
                rmsAmplitude = 0.05f,
                waveformHistory = List(32) { 0.06f },
                statusDetail = "Recording paused"
            )
        }
    }

    fun onResumed() {
        _state.update { current ->
            current.copy(
                status = RecordingStatus.RECORDING,
                statusDetail = "Listening (${current.language.shortCode})…",
                errorMessage = null
            )
        }
    }

    fun onRecovering(reason: String) {
        _state.update { current ->
            if (current.status == RecordingStatus.IDLE || current.status == RecordingStatus.PAUSED) {
                current
            } else {
                current.copy(
                    status = RecordingStatus.RECOVERING,
                    statusDetail = reason
                )
            }
        }
    }

    fun onError(message: String) {
        _state.update { current ->
            current.copy(
                status = RecordingStatus.ERROR,
                partialTranscript = "",
                rmsAmplitude = 0.05f,
                statusDetail = "Recording stopped with error",
                errorMessage = message
            )
        }
    }

    fun onStoppedAndSaved() {
        _state.update { current ->
            current.copy(
                status = RecordingStatus.IDLE,
                partialTranscript = "",
                rmsAmplitude = 0.06f,
                waveformHistory = List(32) { 0.06f },
                statusDetail = "Saved to local notes",
                errorMessage = null,
                lastAutosaveMs = System.currentTimeMillis()
            )
        }
    }

    fun updateLanguage(language: SpeechLanguage) {
        _state.update { it.copy(language = language) }
    }

    fun updateEngineMode(mode: SpeechEngineMode) {
        _state.update { it.copy(engineMode = mode) }
    }

    fun updateAutoTranslate(enabled: Boolean) {
        _state.update { it.copy(autoTranslateEnabled = enabled) }
    }

    fun resetWorkspace() {
        _state.update { current ->
            if (current.status == RecordingStatus.RECORDING || current.status == RecordingStatus.PAUSED) {
                current
            } else {
                VoiceSessionState(
                    language = current.language,
                    engineMode = current.engineMode,
                    autoTranslateEnabled = current.autoTranslateEnabled
                )
            }
        }
    }

    fun clearError() {
        _state.update { current ->
            current.copy(
                errorMessage = null,
                status = if (current.status == RecordingStatus.ERROR) RecordingStatus.IDLE else current.status
            )
        }
    }
}
