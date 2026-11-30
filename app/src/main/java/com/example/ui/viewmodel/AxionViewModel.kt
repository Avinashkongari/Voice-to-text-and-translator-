package com.example.ui.viewmodel

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.AxionApplication
import com.example.data.local.NoteEntity
import com.example.data.local.TranscriptSegmentEntity
import com.example.data.local.TranslationRecordEntity
import com.example.domain.logic.ExportableNote
import com.example.domain.logic.NoteExporter
import com.example.domain.logic.PermissionHelper
import com.example.domain.logic.PermissionSnapshot
import com.example.domain.model.NoteSortOrder
import com.example.domain.model.OcrStatus
import com.example.domain.model.OfflineModelStatus
import com.example.domain.model.RecordingStatus
import com.example.domain.model.SpeechEngineMode
import com.example.domain.model.SpeechLanguage
import com.example.domain.model.ThemePreference
import com.example.domain.model.TranslationLanguage
import com.example.domain.model.UserSettings
import com.example.engine.SpeechSessionController
import com.example.service.LiveTranscriptSegment
import com.example.service.ScreenTranslationService
import com.example.service.ScreenTranslationSessionState
import com.example.service.VoiceRecordingService
import com.example.service.VoiceSessionState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class QuickTranslateUiState(
    val inputText: String = "",
    val outputText: String = "",
    val detectedLanguage: String = "",
    val isTranslating: Boolean = false,
    val statusText: String = "",
    val errorText: String? = null
)

class AxionViewModel(application: Application) : AndroidViewModel(application) {

    private val app: AxionApplication = application as AxionApplication
    private val repository = app.repository
    private val ocrEngine = app.ocrEngine
    private val translationEngine = app.translationEngine

    val userSettings: StateFlow<UserSettings> =
        (repository.settingsFlow ?: MutableStateFlow(UserSettings()))
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserSettings())

    val voiceState: StateFlow<VoiceSessionState> = app.voiceSessionState.state
    val screenState: StateFlow<ScreenTranslationSessionState> = app.screenSessionState.state

    val recentNotes: StateFlow<List<NoteEntity>> = repository.recentNotes
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val latestDraftNote: StateFlow<NoteEntity?> = repository.latestDraftNote
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val translationHistory: StateFlow<List<TranslationRecordEntity>> = repository.translationHistory
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _sortOrder = MutableStateFlow(NoteSortOrder.DATE_DESC)
    val sortOrder: StateFlow<NoteSortOrder> = _sortOrder.asStateFlow()

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val filteredNotes: StateFlow<List<NoteEntity>> = combine(
        _searchQuery.flatMapLatest { query -> repository.searchNotes(query) },
        _sortOrder
    ) { notes, sort ->
        when (sort) {
            NoteSortOrder.DATE_DESC -> notes.sortedByDescending { it.updatedAt }
            NoteSortOrder.DATE_ASC -> notes.sortedBy { it.updatedAt }
            NoteSortOrder.TITLE_ASC -> notes.sortedBy { it.title.lowercase() }
            NoteSortOrder.WORDS_DESC -> notes.sortedByDescending { it.wordCount }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _permissions = MutableStateFlow(PermissionHelper.snapshot(application))
    val permissions: StateFlow<PermissionSnapshot> = _permissions.asStateFlow()

    private val _offlineModels = MutableStateFlow<List<OfflineModelStatus>>(emptyList())
    val offlineModels: StateFlow<List<OfflineModelStatus>> = _offlineModels.asStateFlow()

    private val downloadingModelCodes = MutableStateFlow<Set<String>>(emptySet())

    private val _speechPackStatus = MutableStateFlow<String?>(null)
    val speechPackStatus: StateFlow<String?> = _speechPackStatus.asStateFlow()

    private val _quickTranslate = MutableStateFlow(QuickTranslateUiState())
    val quickTranslate: StateFlow<QuickTranslateUiState> = _quickTranslate.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    init {
        viewModelScope.launch {
            // Sync saved defaults into session holders on cold start
            val settings = repository.getCurrentSettings()
            app.voiceSessionState.updateLanguage(settings.defaultSpeechLanguage)
            app.voiceSessionState.updateEngineMode(settings.speechEngineMode)
            app.voiceSessionState.updateAutoTranslate(settings.autoTranslateSpeech)
            app.screenSessionState.setLanguages(
                settings.defaultSourceLanguage,
                settings.defaultTargetLanguage
            )

            // Restore any unfinished recording draft saved before an app restart
            restoreUnfinishedDraftIfPresent()
        }
        refreshOfflineModels()
    }

    fun refreshPermissions() {
        _permissions.value = PermissionHelper.snapshot(app)
    }

    private suspend fun restoreUnfinishedDraftIfPresent() {
        val draft = repository.getLatestDraft() ?: return
        val segments = repository.getSegments(draft.id).map {
            LiveTranscriptSegment(
                text = it.text,
                elapsedSeconds = it.elapsedSeconds,
                timestampMs = it.timestampMs,
                languageCode = it.detectedLanguage
            )
        }
        app.voiceSessionState.restoreDraftPreview(
            noteId = draft.id,
            title = draft.title,
            content = draft.content,
            durationSeconds = draft.durationSeconds,
            segments = segments
        )
    }

    // --- Voice-to-Notes Controls ---

    fun startVoiceRecording(resumeNoteId: Long? = null) {
        refreshPermissions()
        val snap = _permissions.value
        if (!snap.hasRecordAudio) {
            emitMessage("Microphone permission is required to record voice notes.")
            return
        }
        val settings = userSettings.value
        val activeState = voiceState.value
        val targetNoteId = resumeNoteId ?: activeState.activeNoteId?.takeIf {
            activeState.status == RecordingStatus.IDLE && activeState.fullTranscript.isNotBlank()
        }

        val intent = Intent(app, VoiceRecordingService::class.java).apply {
            action = VoiceRecordingService.ACTION_START
            if (targetNoteId != null) {
                putExtra(VoiceRecordingService.EXTRA_RESUME_NOTE_ID, targetNoteId)
            }
            putExtra(VoiceRecordingService.EXTRA_LANGUAGE, activeState.language.name)
            putExtra(VoiceRecordingService.EXTRA_ENGINE_MODE, settings.speechEngineMode.name)
            putExtra(VoiceRecordingService.EXTRA_AUTO_TRANSLATE, activeState.autoTranslateEnabled)
        }
        ContextCompat.startForegroundService(app, intent)
    }

    fun startNewVoiceRecordingSession() {
        app.voiceSessionState.resetWorkspace()
        startVoiceRecording(resumeNoteId = null)
    }

    fun pauseVoiceRecording() {
        val intent = Intent(app, VoiceRecordingService::class.java).apply {
            action = VoiceRecordingService.ACTION_PAUSE
        }
        app.startService(intent)
    }

    fun resumeVoiceRecording() {
        val intent = Intent(app, VoiceRecordingService::class.java).apply {
            action = VoiceRecordingService.ACTION_RESUME
        }
        app.startService(intent)
    }

    fun stopAndSaveVoiceRecording() {
        val intent = Intent(app, VoiceRecordingService::class.java).apply {
            action = VoiceRecordingService.ACTION_STOP
        }
        app.startService(intent)
        emitMessage("Voice note saved locally.")
    }

    fun selectSpeechLanguage(language: SpeechLanguage) {
        app.voiceSessionState.updateLanguage(language)
        viewModelScope.launch { repository.setSpeechLanguage(language) }
        val status = voiceState.value.status
        if (status == RecordingStatus.RECORDING || status == RecordingStatus.RECOVERING) {
            val intent = Intent(app, VoiceRecordingService::class.java).apply {
                action = VoiceRecordingService.ACTION_UPDATE_LANGUAGE
                putExtra(VoiceRecordingService.EXTRA_LANGUAGE, language.name)
            }
            app.startService(intent)
        }
    }

    fun selectSpeechEngineMode(mode: SpeechEngineMode) {
        app.voiceSessionState.updateEngineMode(mode)
        viewModelScope.launch { repository.setSpeechEngineMode(mode) }
    }

    fun toggleAutoTranslateSpeech(enabled: Boolean) {
        app.voiceSessionState.updateAutoTranslate(enabled)
        viewModelScope.launch { repository.setAutoTranslateSpeech(enabled) }
    }

    fun clearVoiceError() {
        app.voiceSessionState.clearError()
    }

    fun clearVoiceWorkspace() {
        app.voiceSessionState.resetWorkspace()
    }

    // --- Screen Translation Controls ---

    fun startScreenTranslationOverlay(resultCode: Int, resultData: Intent) {
        val source = screenState.value.sourceLanguage
        val target = screenState.value.targetLanguage
        val intent = Intent(app, ScreenTranslationService::class.java).apply {
            action = ScreenTranslationService.ACTION_START
            putExtra(ScreenTranslationService.EXTRA_RESULT_CODE, resultCode)
            putExtra(ScreenTranslationService.EXTRA_RESULT_DATA, resultData)
            putExtra(ScreenTranslationService.EXTRA_SOURCE_LANGUAGE, source.name)
            putExtra(ScreenTranslationService.EXTRA_TARGET_LANGUAGE, target.name)
        }
        ContextCompat.startForegroundService(app, intent)
    }

    fun stopScreenTranslationOverlay() {
        val intent = Intent(app, ScreenTranslationService::class.java).apply {
            action = ScreenTranslationService.ACTION_STOP
        }
        app.startService(intent)
    }

    fun triggerOverlayCaptureNow() {
        val intent = Intent(app, ScreenTranslationService::class.java).apply {
            action = ScreenTranslationService.ACTION_CAPTURE_NOW
        }
        app.startService(intent)
    }

    fun selectSourceLanguage(language: TranslationLanguage) {
        val target = screenState.value.targetLanguage
        app.screenSessionState.setLanguages(language, target)
        viewModelScope.launch { repository.setSourceLanguage(language) }
        if (screenState.value.isOverlayServiceActive) {
            val intent = Intent(app, ScreenTranslationService::class.java).apply {
                action = ScreenTranslationService.ACTION_UPDATE_LANGUAGES
                putExtra(ScreenTranslationService.EXTRA_SOURCE_LANGUAGE, language.name)
                putExtra(ScreenTranslationService.EXTRA_TARGET_LANGUAGE, target.name)
            }
            app.startService(intent)
        }
    }

    fun selectTargetLanguage(language: TranslationLanguage) {
        val source = screenState.value.sourceLanguage
        app.screenSessionState.setLanguages(source, language)
        viewModelScope.launch { repository.setTargetLanguage(language) }
        if (screenState.value.isOverlayServiceActive) {
            val intent = Intent(app, ScreenTranslationService::class.java).apply {
                action = ScreenTranslationService.ACTION_UPDATE_LANGUAGES
                putExtra(ScreenTranslationService.EXTRA_SOURCE_LANGUAGE, source.name)
                putExtra(ScreenTranslationService.EXTRA_TARGET_LANGUAGE, language.name)
            }
            app.startService(intent)
        }
    }

    fun translateImageFromUri(uri: Uri) {
        val source = screenState.value.sourceLanguage
        val target = screenState.value.targetLanguage
        viewModelScope.launch {
            app.screenSessionState.onStatusUpdate(OcrStatus.PROCESSING_OCR, "Running ML Kit OCR on image…")
            val ocrResult = ocrEngine.recognizeUri(app, uri, source)
            ocrResult.fold(
                onSuccess = { formatted ->
                    app.screenSessionState.onStatusUpdate(
                        OcrStatus.TRANSLATING,
                        "Translating ${formatted.lineCount} lines to ${target.displayName}…"
                    )
                    val translated = translationEngine.translate(
                        text = formatted.combinedText,
                        sourceLanguage = source,
                        targetLanguage = target
                    )
                    translated.fold(
                        onSuccess = { outcome ->
                            app.screenSessionState.onTranslationReady(
                                sourceText = outcome.sourceText,
                                translatedText = outcome.translatedText,
                                detectedSourceLabel = outcome.resolvedSourceLanguage.shortCode
                            )
                            repository.saveTranslationRecord(
                                sourceText = outcome.sourceText,
                                translatedText = outcome.translatedText,
                                sourceLanguage = outcome.resolvedSourceLanguage.shortCode,
                                targetLanguage = outcome.targetLanguage.shortCode,
                                origin = "IMAGE_OCR"
                            )
                            refreshOfflineModels()
                        },
                        onFailure = { err ->
                            app.screenSessionState.onStatusUpdate(
                                OcrStatus.ERROR,
                                err.localizedMessage ?: "Translation failed."
                            )
                        }
                    )
                },
                onFailure = { err ->
                    app.screenSessionState.onStatusUpdate(
                        OcrStatus.ERROR,
                        err.localizedMessage ?: "Could not extract text from image."
                    )
                }
            )
        }
    }

    fun updateQuickTranslateInput(text: String) {
        _quickTranslate.update { it.copy(inputText = text, errorText = null) }
    }

    fun runQuickTextTranslation() {
        val input = _quickTranslate.value.inputText.trim()
        if (input.isEmpty()) {
            _quickTranslate.update { it.copy(errorText = "Enter text to translate.") }
            return
        }
        val source = screenState.value.sourceLanguage
        val target = screenState.value.targetLanguage
        viewModelScope.launch {
            _quickTranslate.update {
                it.copy(isTranslating = true, errorText = null, statusText = "Preparing translation…")
            }
            val result = translationEngine.translate(
                text = input,
                sourceLanguage = source,
                targetLanguage = target,
                onStatusMessage = { status ->
                    _quickTranslate.update { it.copy(statusText = status) }
                }
            )
            result.fold(
                onSuccess = { outcome ->
                    _quickTranslate.update {
                        it.copy(
                            outputText = outcome.translatedText,
                            detectedLanguage = outcome.resolvedSourceLanguage.displayName,
                            isTranslating = false,
                            statusText = if (outcome.fromCache) "Translated (cached)" else "Translated on-device",
                            errorText = null
                        )
                    }
                    repository.saveTranslationRecord(
                        sourceText = outcome.sourceText,
                        translatedText = outcome.translatedText,
                        sourceLanguage = outcome.resolvedSourceLanguage.shortCode,
                        targetLanguage = outcome.targetLanguage.shortCode,
                        origin = "QUICK_TEXT"
                    )
                    refreshOfflineModels()
                },
                onFailure = { err ->
                    _quickTranslate.update {
                        it.copy(
                            isTranslating = false,
                            statusText = "",
                            errorText = err.localizedMessage ?: "Translation failed."
                        )
                    }
                }
            )
        }
    }

    fun saveTranslationAsNote(sourceText: String, translatedText: String, targetCode: String) {
        viewModelScope.launch {
            val body = buildString {
                appendLine(translatedText)
                if (sourceText.isNotBlank()) {
                    appendLine()
                    appendLine("--- Original ---")
                    append(sourceText)
                }
            }
            repository.createNote(
                title = "Translation ($targetCode)",
                content = body,
                languageTag = targetCode,
                isDraft = false
            )
            emitMessage("Saved translation as a local note.")
        }
    }

    fun deleteTranslationRecord(id: Long) {
        viewModelScope.launch { repository.deleteTranslationRecord(id) }
    }

    fun clearTranslationHistory() {
        viewModelScope.launch {
            repository.clearTranslationHistory()
            translationEngine.clearCache()
            emitMessage("Translation history cleared.")
        }
    }

    // --- Notes Management ---

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun updateSortOrder(order: NoteSortOrder) {
        _sortOrder.value = order
    }

    fun observeNote(noteId: Long): Flow<NoteEntity?> = repository.observeNote(noteId)

    fun observeSegments(noteId: Long): Flow<List<TranscriptSegmentEntity>> =
        repository.observeSegments(noteId)

    fun createBlankNote(onCreated: (Long) -> Unit) {
        viewModelScope.launch {
            val id = repository.createNote(
                title = "Untitled Note",
                content = "",
                languageTag = userSettings.value.defaultSpeechLanguage.shortCode,
                isDraft = false
            )
            onCreated(id)
        }
    }

    fun renameNote(noteId: Long, newTitle: String) {
        viewModelScope.launch {
            repository.renameNote(noteId, newTitle)
            emitMessage("Note renamed.")
        }
    }

    fun updateNoteContent(noteId: Long, content: String) {
        viewModelScope.launch {
            repository.updateNoteContent(noteId = noteId, content = content, isDraft = false)
        }
    }

    fun deleteNote(noteId: Long) {
        viewModelScope.launch {
            repository.deleteNote(noteId)
            if (voiceState.value.activeNoteId == noteId && voiceState.value.status == RecordingStatus.IDLE) {
                app.voiceSessionState.resetWorkspace()
            }
            emitMessage("Note deleted.")
        }
    }

    fun exportNoteToTxt(note: NoteEntity, destinationUri: Uri) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                NoteExporter.exportAsTxt(app, destinationUri, note.toExportable())
            }
            result.fold(
                onSuccess = { emitMessage("Exported TXT successfully.") },
                onFailure = { emitMessage("TXT export failed: ${it.localizedMessage}") }
            )
        }
    }

    fun exportNoteToPdf(note: NoteEntity, destinationUri: Uri) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                NoteExporter.exportAsPdf(app, destinationUri, note.toExportable())
            }
            result.fold(
                onSuccess = { emitMessage("Exported PDF successfully.") },
                onFailure = { emitMessage("PDF export failed: ${it.localizedMessage}") }
            )
        }
    }

    // --- Offline Models & Settings ---

    fun refreshOfflineModels() {
        viewModelScope.launch {
            _offlineModels.value = translationEngine.getAllModelStatuses(downloadingModelCodes.value)
        }
    }

    fun downloadOfflineTranslationModel(language: TranslationLanguage) {
        val code = language.mlKitCode ?: return
        viewModelScope.launch {
            downloadingModelCodes.update { it + code }
            refreshOfflineModels()
            val result = translationEngine.downloadModel(language)
            downloadingModelCodes.update { it - code }
            refreshOfflineModels()
            result.fold(
                onSuccess = { emitMessage("${language.displayName} offline model downloaded.") },
                onFailure = { emitMessage(it.localizedMessage ?: "Model download failed.") }
            )
        }
    }

    fun deleteOfflineTranslationModel(language: TranslationLanguage) {
        viewModelScope.launch {
            val result = translationEngine.deleteModel(language)
            refreshOfflineModels()
            result.fold(
                onSuccess = { emitMessage("${language.displayName} offline model removed.") },
                onFailure = { emitMessage("Unable to delete model: ${it.localizedMessage}") }
            )
        }
    }

    fun triggerAndroidOfflineSpeechPackDownload(language: SpeechLanguage) {
        _speechPackStatus.value = "Requesting ${language.displayName} offline speech pack…"
        val helper = SpeechSessionController(
            context = app,
            listener = object : SpeechSessionController.Callback {
                override fun onListeningReady() = Unit
                override fun onRmsLevel(normalizedAmplitude: Float) = Unit
                override fun onPartialTranscript(partialText: String) = Unit
                override fun onFinalSegment(segmentText: String) = Unit
                override fun onRecovering(reason: String) = Unit
                override fun onFatalError(message: String) = Unit
            }
        )
        helper.triggerOfflineSpeechModelDownload(
            language = language,
            onProgress = { pct ->
                _speechPackStatus.value = "Downloading ${language.displayName} pack: $pct%"
            },
            onComplete = { res ->
                res.fold(
                    onSuccess = { msg ->
                        _speechPackStatus.value = msg
                        emitMessage(msg)
                    },
                    onFailure = { err ->
                        val msg = err.localizedMessage ?: "Offline speech pack unavailable."
                        _speechPackStatus.value = msg
                        emitMessage(msg)
                    }
                )
            }
        )
    }

    fun setThemePreference(theme: ThemePreference) {
        viewModelScope.launch { repository.setThemePreference(theme) }
    }

    fun setKeepScreenOn(enabled: Boolean) {
        viewModelScope.launch { repository.setKeepScreenOn(enabled) }
    }

    fun emitMessage(text: String) {
        _messages.tryEmit(text)
    }

    private fun NoteEntity.toExportable() = ExportableNote(
        title = title,
        content = content,
        languageTag = languageTag,
        createdAtMs = createdAt,
        updatedAtMs = updatedAt,
        durationSeconds = durationSeconds,
        wordCount = wordCount,
        charCount = charCount
    )
}
