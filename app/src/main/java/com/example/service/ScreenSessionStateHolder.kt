package com.example.service

import com.example.domain.model.OcrStatus
import com.example.domain.model.TranslationLanguage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class ScreenTranslationSessionState(
    val isOverlayServiceActive: Boolean = false,
    val isBubbleVisible: Boolean = false,
    val ocrStatus: OcrStatus = OcrStatus.IDLE,
    val statusMessage: String = "Overlay inactive",
    val sourceLanguage: TranslationLanguage = TranslationLanguage.AUTO_DETECT,
    val targetLanguage: TranslationLanguage = TranslationLanguage.HINDI,
    val lastDetectedText: String = "",
    val lastTranslatedText: String = "",
    val lastDetectedLanguage: String = "",
    val lastCaptureTimestampMs: Long? = null,
    val errorMessage: String? = null
)

class ScreenSessionStateHolder {

    private val _state = MutableStateFlow(ScreenTranslationSessionState())
    val state: StateFlow<ScreenTranslationSessionState> = _state.asStateFlow()

    fun setLanguages(source: TranslationLanguage, target: TranslationLanguage) {
        _state.update { it.copy(sourceLanguage = source, targetLanguage = target) }
    }

    fun onServiceStarted(source: TranslationLanguage, target: TranslationLanguage) {
        _state.update {
            it.copy(
                isOverlayServiceActive = true,
                isBubbleVisible = true,
                ocrStatus = OcrStatus.READY,
                statusMessage = "Floating bubble active — tap bubble to translate screen",
                sourceLanguage = source,
                targetLanguage = target,
                errorMessage = null
            )
        }
    }

    fun onStatusUpdate(status: OcrStatus, message: String) {
        _state.update {
            it.copy(
                ocrStatus = status,
                statusMessage = message,
                errorMessage = if (status == OcrStatus.ERROR) message else null
            )
        }
    }

    fun onTranslationReady(
        sourceText: String,
        translatedText: String,
        detectedSourceLabel: String
    ) {
        _state.update {
            it.copy(
                ocrStatus = OcrStatus.READY,
                statusMessage = "Translated ($detectedSourceLabel → ${it.targetLanguage.shortCode})",
                lastDetectedText = sourceText,
                lastTranslatedText = translatedText,
                lastDetectedLanguage = detectedSourceLabel,
                lastCaptureTimestampMs = System.currentTimeMillis(),
                errorMessage = null
            )
        }
    }

    fun onServiceStopped() {
        _state.update {
            it.copy(
                isOverlayServiceActive = false,
                isBubbleVisible = false,
                ocrStatus = OcrStatus.IDLE,
                statusMessage = "Overlay inactive"
            )
        }
    }

    fun clearError() {
        _state.update { it.copy(errorMessage = null) }
    }
}
