package com.example.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.example.AxionApplication
import com.example.MainActivity
import com.example.R
import com.example.domain.logic.TranscriptMerger
import com.example.domain.model.RecordingStatus
import com.example.domain.model.SpeechEngineMode
import com.example.domain.model.SpeechLanguage
import com.example.domain.model.TranslationLanguage
import com.example.engine.SpeechSessionController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Foreground microphone service (foregroundServiceType="microphone") for reliable continuous
 * Voice-to-Notes transcription with persistent notification controls (Pause/Resume & Stop),
 * automatic segment deduplication, and local Room autosave.
 */
class VoiceRecordingService : Service(), SpeechSessionController.Callback {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var speechController: SpeechSessionController
    private var timerJob: Job? = null
    private var activeNoteId: Long? = null

    private val app: AxionApplication get() = application as AxionApplication

    override fun onCreate() {
        super.onCreate()
        speechController = SpeechSessionController(applicationContext, this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val resumeNoteId = intent.getLongExtra(EXTRA_RESUME_NOTE_ID, -1L).takeIf { it > 0L }
                val language = SpeechLanguage.fromName(intent.getStringExtra(EXTRA_LANGUAGE))
                val engineMode = SpeechEngineMode.fromName(intent.getStringExtra(EXTRA_ENGINE_MODE))
                val autoTranslate = intent.getBooleanExtra(EXTRA_AUTO_TRANSLATE, false)
                startRecordingSession(resumeNoteId, language, engineMode, autoTranslate)
            }
            ACTION_PAUSE -> pauseRecording()
            ACTION_RESUME -> resumeRecording()
            ACTION_UPDATE_LANGUAGE -> {
                val language = SpeechLanguage.fromName(intent.getStringExtra(EXTRA_LANGUAGE))
                app.voiceSessionState.updateLanguage(language)
                speechController.updateLanguage(language)
                updateNotification()
            }
            ACTION_STOP -> stopAndSaveRecording()
            else -> {
                // Service restarted by OS without intent — clean stop without deleting any saved draft
                stopForegroundCompat()
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun startRecordingSession(
        resumeNoteId: Long?,
        language: SpeechLanguage,
        engineMode: SpeechEngineMode,
        autoTranslate: Boolean
    ) {
        startForegroundWithNotification(isPaused = false, elapsedSeconds = 0L, wordCount = 0)

        serviceScope.launch {
            val repo = app.repository
            val existingNote = resumeNoteId?.let { repo.getNoteById(it) }
            val noteId: Long
            val title: String
            val existingContent: String
            val existingDuration: Long

            if (existingNote != null) {
                noteId = existingNote.id
                title = existingNote.title
                existingContent = existingNote.content
                existingDuration = existingNote.durationSeconds
                repo.updateNoteContent(noteId = noteId, content = existingContent, isDraft = true)
            } else {
                title = com.example.data.local.AxionRepository.defaultNoteTitle()
                noteId = repo.createNote(
                    title = title,
                    content = "",
                    languageTag = language.shortCode,
                    isDraft = true,
                    durationSeconds = 0L
                )
                existingContent = ""
                existingDuration = 0L
            }

            activeNoteId = noteId
            app.voiceSessionState.beginSession(
                noteId = noteId,
                title = title,
                existingTranscript = existingContent,
                existingDurationSec = existingDuration,
                language = language,
                engineMode = engineMode,
                autoTranslate = autoTranslate
            )
            startTimerLoop()
            speechController.start(language, engineMode)
        }
    }

    private fun pauseRecording() {
        speechController.pause()
        app.voiceSessionState.onPaused()
        updateNotification()
    }

    private fun resumeRecording() {
        app.voiceSessionState.onResumed()
        speechController.resume()
        updateNotification()
    }

    private fun stopAndSaveRecording() {
        timerJob?.cancel()
        speechController.stop()
        val noteId = activeNoteId ?: app.voiceSessionState.state.value.activeNoteId
        val finalDuration = app.voiceSessionState.state.value.elapsedSeconds

        serviceScope.launch {
            if (noteId != null) {
                app.repository.finalizeNote(noteId, finalDuration)
            }
            app.voiceSessionState.onStoppedAndSaved()
            activeNoteId = null
            stopForegroundCompat()
            stopSelf()
        }
    }

    private fun startTimerLoop() {
        timerJob?.cancel()
        timerJob = serviceScope.launch {
            var tickCounter = 0
            while (isActive) {
                delay(1000L)
                app.voiceSessionState.onTickSecond()
                tickCounter++
                val state = app.voiceSessionState.state.value
                if (state.status == RecordingStatus.RECORDING || state.status == RecordingStatus.RECOVERING) {
                    updateNotification()
                    // Periodic duration & draft heartbeat save every 10 seconds
                    if (tickCounter % 10 == 0) {
                        val noteId = activeNoteId
                        if (noteId != null) {
                            app.repository.updateNoteContent(
                                noteId = noteId,
                                content = state.fullTranscript,
                                durationSeconds = state.elapsedSeconds,
                                isDraft = true
                            )
                        }
                    }
                }
            }
        }
    }

    // SpeechSessionController.Callback
    override fun onListeningReady() {
        app.voiceSessionState.onListeningReady()
        updateNotification()
    }

    override fun onRmsLevel(normalizedAmplitude: Float) {
        app.voiceSessionState.onRmsChanged(normalizedAmplitude)
    }

    override fun onPartialTranscript(partialText: String) {
        app.voiceSessionState.onPartialText(partialText)
    }

    override fun onFinalSegment(segmentText: String) {
        val noteId = activeNoteId ?: return
        val currentState = app.voiceSessionState.state.value
        serviceScope.launch {
            val mergeResult = app.repository.appendSegmentAndAutosave(
                noteId = noteId,
                segmentText = segmentText,
                elapsedSeconds = currentState.elapsedSeconds,
                detectedLanguage = currentState.language.shortCode
            )
            if (!mergeResult.wasDuplicate && mergeResult.appendedDelta.isNotBlank()) {
                app.voiceSessionState.onSegmentMerged(
                    mergedFullText = mergeResult.mergedText,
                    appendedDelta = mergeResult.appendedDelta,
                    languageCode = currentState.language.shortCode
                )
                updateNotification()

                // Only translate speech if user explicitly enabled the optional toggle
                if (app.voiceSessionState.state.value.autoTranslateEnabled) {
                    val settings = app.repository.getCurrentSettings()
                    val translated = app.translationEngine.translate(
                        text = mergeResult.mergedText,
                        sourceLanguage = TranslationLanguage.AUTO_DETECT,
                        targetLanguage = settings.defaultTargetLanguage
                    )
                    translated.onSuccess { outcome ->
                        app.voiceSessionState.onTranslationUpdated(outcome.translatedText)
                    }
                }
            }
        }
    }

    override fun onRecovering(reason: String) {
        app.voiceSessionState.onRecovering(reason)
        updateNotification()
    }

    override fun onFatalError(message: String) {
        timerJob?.cancel()
        app.voiceSessionState.onError(message)
        stopForegroundCompat()
        stopSelf()
    }

    private fun startForegroundWithNotification(
        isPaused: Boolean,
        elapsedSeconds: Long,
        wordCount: Int
    ) {
        val notification = buildNotification(isPaused, elapsedSeconds, wordCount)
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
    }

    private fun updateNotification() {
        val state = app.voiceSessionState.state.value
        val notification = buildNotification(
            isPaused = state.status == RecordingStatus.PAUSED,
            elapsedSeconds = state.elapsedSeconds,
            wordCount = state.wordCount
        )
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        manager.notify(NOTIFICATION_ID, notification)
    }

    private fun buildNotification(
        isPaused: Boolean,
        elapsedSeconds: Long,
        wordCount: Int
    ): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val pauseOrResumeIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, VoiceRecordingService::class.java).apply {
                action = if (isPaused) ACTION_RESUME else ACTION_PAUSE
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, VoiceRecordingService::class.java).apply {
                action = ACTION_STOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val statusLabel = if (isPaused) "Paused" else "Recording Voice Note"
        val timeFormatted = TranscriptMerger.formatDuration(elapsedSeconds)
        val contentText = "$timeFormatted • $wordCount words • Autosaved locally"

        return NotificationCompat.Builder(this, AxionApplication.CHANNEL_VOICE)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("AXION — $statusLabel")
            .setContentText(contentText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(openAppIntent)
            .addAction(
                if (isPaused) android.R.drawable.ic_media_play else android.R.drawable.ic_media_pause,
                getString(if (isPaused) R.string.notif_action_resume else R.string.notif_action_pause),
                pauseOrResumeIntent
            )
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                getString(R.string.notif_action_stop),
                stopIntent
            )
            .build()
    }

    private fun stopForegroundCompat() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
    }

    override fun onDestroy() {
        timerJob?.cancel()
        speechController.stop()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val NOTIFICATION_ID = 4101
        const val ACTION_START = "com.axion.voicetranslator.action.VOICE_START"
        const val ACTION_PAUSE = "com.axion.voicetranslator.action.VOICE_PAUSE"
        const val ACTION_RESUME = "com.axion.voicetranslator.action.VOICE_RESUME"
        const val ACTION_STOP = "com.axion.voicetranslator.action.VOICE_STOP"
        const val ACTION_UPDATE_LANGUAGE = "com.axion.voicetranslator.action.VOICE_UPDATE_LANG"

        const val EXTRA_RESUME_NOTE_ID = "extra_resume_note_id"
        const val EXTRA_LANGUAGE = "extra_language"
        const val EXTRA_ENGINE_MODE = "extra_engine_mode"
        const val EXTRA_AUTO_TRANSLATE = "extra_auto_translate"
    }
}
