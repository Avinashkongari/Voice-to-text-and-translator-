package com.example.data.local

import com.example.domain.logic.TranscriptMerger
import com.example.domain.model.SpeechEngineMode
import com.example.domain.model.SpeechLanguage
import com.example.domain.model.ThemePreference
import com.example.domain.model.TranslationLanguage
import com.example.domain.model.UserSettings
import kotlinx.coroutines.flow.Flow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class AxionRepository(
    private val noteDao: NoteDao,
    private val translationDao: TranslationDao,
    private val settingsDataStore: SettingsDataStore? = null
) {
    val allNotes: Flow<List<NoteEntity>> = noteDao.observeAllNotes()
    val recentNotes: Flow<List<NoteEntity>> = noteDao.observeRecentNotes(limit = 5)
    val latestDraftNote: Flow<NoteEntity?> = noteDao.observeLatestDraftNote()
    val translationHistory: Flow<List<TranslationRecordEntity>> = translationDao.observeHistory()
    val settingsFlow: Flow<UserSettings>? get() = settingsDataStore?.settingsFlow

    fun observeNote(noteId: Long): Flow<NoteEntity?> = noteDao.observeNoteById(noteId)

    fun observeSegments(noteId: Long): Flow<List<TranscriptSegmentEntity>> =
        noteDao.observeSegmentsForNote(noteId)

    fun searchNotes(query: String): Flow<List<NoteEntity>> =
        if (query.isBlank()) noteDao.observeAllNotes() else noteDao.searchNotes(query.trim())

    suspend fun getNoteById(noteId: Long): NoteEntity? = noteDao.getNoteById(noteId)

    suspend fun getLatestDraft(): NoteEntity? = noteDao.getLatestDraftNote()

    suspend fun getSegments(noteId: Long): List<TranscriptSegmentEntity> =
        noteDao.getSegmentsForNote(noteId)

    suspend fun createNote(
        title: String = defaultNoteTitle(),
        content: String = "",
        languageTag: String = SpeechLanguage.AUTO_HINGLISH.shortCode,
        isDraft: Boolean = false,
        durationSeconds: Long = 0L
    ): Long {
        val now = System.currentTimeMillis()
        val entity = NoteEntity(
            title = title.ifBlank { defaultNoteTitle() },
            content = content,
            languageTag = languageTag,
            createdAt = now,
            updatedAt = now,
            durationSeconds = durationSeconds,
            isDraft = isDraft,
            wordCount = TranscriptMerger.countWords(content),
            charCount = TranscriptMerger.countChars(content)
        )
        return noteDao.insertNote(entity)
    }

    suspend fun updateNoteContent(
        noteId: Long,
        content: String,
        durationSeconds: Long? = null,
        isDraft: Boolean? = null,
        title: String? = null
    ) {
        val existing = noteDao.getNoteById(noteId) ?: return
        val updated = existing.copy(
            title = title ?: existing.title,
            content = content,
            durationSeconds = durationSeconds ?: existing.durationSeconds,
            isDraft = isDraft ?: existing.isDraft,
            updatedAt = System.currentTimeMillis(),
            wordCount = TranscriptMerger.countWords(content),
            charCount = TranscriptMerger.countChars(content)
        )
        noteDao.updateNote(updated)
    }

    suspend fun renameNote(noteId: Long, newTitle: String) {
        val existing = noteDao.getNoteById(noteId) ?: return
        val clean = newTitle.trim()
        if (clean.isEmpty()) return
        noteDao.updateNote(existing.copy(title = clean, updatedAt = System.currentTimeMillis()))
    }

    suspend fun appendSegmentAndAutosave(
        noteId: Long,
        segmentText: String,
        elapsedSeconds: Long,
        detectedLanguage: String
    ): TranscriptMerger.MergeResult {
        val existing = noteDao.getNoteById(noteId)
            ?: return TranscriptMerger.MergeResult("", "", wasDuplicate = true)
        val mergeResult = TranscriptMerger.merge(existing.content, segmentText)
        if (!mergeResult.wasDuplicate && mergeResult.appendedDelta.isNotBlank()) {
            noteDao.insertSegment(
                TranscriptSegmentEntity(
                    noteId = noteId,
                    text = mergeResult.appendedDelta,
                    timestampMs = System.currentTimeMillis(),
                    elapsedSeconds = elapsedSeconds,
                    detectedLanguage = detectedLanguage
                )
            )
            noteDao.updateNote(
                existing.copy(
                    content = mergeResult.mergedText,
                    durationSeconds = maxOf(existing.durationSeconds, elapsedSeconds),
                    updatedAt = System.currentTimeMillis(),
                    wordCount = TranscriptMerger.countWords(mergeResult.mergedText),
                    charCount = TranscriptMerger.countChars(mergeResult.mergedText)
                )
            )
        }
        return mergeResult
    }

    suspend fun finalizeNote(noteId: Long, durationSeconds: Long) {
        val existing = noteDao.getNoteById(noteId) ?: return
        val autoTitle = if (existing.title.startsWith("Voice Note") && existing.content.isNotBlank()) {
            val preview = existing.content.lineSequence().firstOrNull()?.trim().orEmpty()
                .split(Regex("\\s+")).take(6).joinToString(" ")
            if (preview.length >= 4) preview.take(42) else existing.title
        } else {
            existing.title
        }
        noteDao.updateNote(
            existing.copy(
                title = autoTitle,
                durationSeconds = maxOf(existing.durationSeconds, durationSeconds),
                isDraft = false,
                updatedAt = System.currentTimeMillis(),
                wordCount = TranscriptMerger.countWords(existing.content),
                charCount = TranscriptMerger.countChars(existing.content)
            )
        )
    }

    suspend fun deleteNote(noteId: Long) = noteDao.deleteNoteById(noteId)

    suspend fun saveTranslationRecord(
        sourceText: String,
        translatedText: String,
        sourceLanguage: String,
        targetLanguage: String,
        origin: String
    ): Long {
        return translationDao.insertRecord(
            TranslationRecordEntity(
                sourceText = sourceText,
                translatedText = translatedText,
                sourceLanguage = sourceLanguage,
                targetLanguage = targetLanguage,
                origin = origin,
                createdAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun deleteTranslationRecord(id: Long) = translationDao.deleteRecordById(id)

    suspend fun clearTranslationHistory() = translationDao.clearHistory()

    // Settings delegates
    suspend fun getCurrentSettings(): UserSettings =
        settingsDataStore?.getCurrentSettings() ?: UserSettings()

    suspend fun setSpeechLanguage(language: SpeechLanguage) {
        settingsDataStore?.updateSpeechLanguage(language)
    }

    suspend fun setSpeechEngineMode(mode: SpeechEngineMode) {
        settingsDataStore?.updateSpeechEngineMode(mode)
    }

    suspend fun setAutoTranslateSpeech(enabled: Boolean) {
        settingsDataStore?.updateAutoTranslateSpeech(enabled)
    }

    suspend fun setSourceLanguage(language: TranslationLanguage) {
        settingsDataStore?.updateSourceLanguage(language)
    }

    suspend fun setTargetLanguage(language: TranslationLanguage) {
        settingsDataStore?.updateTargetLanguage(language)
    }

    suspend fun setThemePreference(theme: ThemePreference) {
        settingsDataStore?.updateThemePreference(theme)
    }

    suspend fun setBubblePosition(x: Int, y: Int) {
        settingsDataStore?.updateBubblePosition(x, y)
    }

    suspend fun setKeepScreenOn(enabled: Boolean) {
        settingsDataStore?.updateKeepScreenOn(enabled)
    }

    companion object {
        fun defaultNoteTitle(): String {
            val stamp = SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()).format(Date())
            return "Voice Note $stamp"
        }
    }
}
