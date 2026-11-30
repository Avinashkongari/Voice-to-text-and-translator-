package com.example.engine

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.ModelDownloadListener
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.example.domain.logic.PermissionHelper
import com.example.domain.model.SpeechEngineMode
import com.example.domain.model.SpeechLanguage

/**
 * Resilient continuous chunked SpeechRecognizer controller running on the Android main thread.
 *
 * Handles:
 * - Automatic chunk restarts after finalized utterances, temporary silences (ERROR_NO_MATCH,
 *   ERROR_SPEECH_TIMEOUT), or recoverable busy/client errors.
 * - Online/Hybrid SpeechRecognizer and Android 12+ On-Device Offline SpeechRecognizer.
 * - Real-time RMS dB normalization for live waveform rendering.
 * - Android 13+ on-device speech model download trigger.
 */
class SpeechSessionController(
    private val context: Context,
    private val listener: Callback
) {

    interface Callback {
        fun onListeningReady()
        fun onRmsLevel(normalizedAmplitude: Float)
        fun onPartialTranscript(partialText: String)
        fun onFinalSegment(segmentText: String)
        fun onRecovering(reason: String)
        fun onFatalError(message: String)
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var speechRecognizer: SpeechRecognizer? = null
    private var activeLanguage: SpeechLanguage = SpeechLanguage.AUTO_HINGLISH
    private var activeEngineMode: SpeechEngineMode = SpeechEngineMode.ANDROID_HYBRID
    private var isRunning = false
    private var isPaused = false
    private var consecutiveErrors = 0
    private var lastPartialCache: String = ""

    private val restartRunnable = Runnable {
        if (isRunning && !isPaused) {
            startNextChunkInternal()
        }
    }

    fun start(language: SpeechLanguage, engineMode: SpeechEngineMode) {
        mainHandler.post {
            activeLanguage = language
            activeEngineMode = engineMode
            isRunning = true
            isPaused = false
            consecutiveErrors = 0
            lastPartialCache = ""

            if (!validateEngineAvailability()) return@post
            recreateRecognizer()
            startNextChunkInternal()
        }
    }

    fun pause() {
        mainHandler.post {
            isPaused = true
            mainHandler.removeCallbacks(restartRunnable)
            if (lastPartialCache.isNotBlank()) {
                listener.onFinalSegment(lastPartialCache)
                lastPartialCache = ""
            }
            runCatching { speechRecognizer?.stopListening() }
            runCatching { speechRecognizer?.cancel() }
        }
    }

    fun resume() {
        mainHandler.post {
            if (!isRunning) return@post
            isPaused = false
            consecutiveErrors = 0
            if (speechRecognizer == null) {
                recreateRecognizer()
            }
            startNextChunkInternal()
        }
    }

    fun updateLanguage(language: SpeechLanguage) {
        mainHandler.post {
            activeLanguage = language
            if (isRunning && !isPaused) {
                runCatching { speechRecognizer?.cancel() }
                scheduleChunkRestart(180L)
            }
        }
    }

    fun stop() {
        mainHandler.post {
            isRunning = false
            isPaused = false
            mainHandler.removeCallbacks(restartRunnable)
            if (lastPartialCache.isNotBlank()) {
                listener.onFinalSegment(lastPartialCache)
                lastPartialCache = ""
            }
            destroyRecognizer()
        }
    }

    /**
     * Triggers Android 13+ on-device offline speech pack download for a language (e.g. hi-IN / en-IN).
     */
    fun triggerOfflineSpeechModelDownload(
        language: SpeechLanguage,
        onProgress: (Int) -> Unit,
        onComplete: (Result<String>) -> Unit
    ) {
        mainHandler.post {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                onComplete(
                    Result.failure(
                        IllegalStateException(
                            "On-device speech pack download via API requires Android 13+. On older Android versions, download offline languages in System Settings > Languages & Input > Google Voice Typing."
                        )
                    )
                )
                return@post
            }
            if (!SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) {
                onComplete(
                    Result.failure(
                        IllegalStateException("This device does not expose an Android On-Device SpeechRecognizer service.")
                    )
                )
                return@post
            }
            val recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            val intent = buildRecognizerIntent(language, preferOffline = true)
            recognizer.triggerModelDownload(
                intent,
                context.mainExecutor,
                object : ModelDownloadListener {
                    override fun onProgress(completedPercent: Int) {
                        onProgress(completedPercent)
                    }

                    override fun onSuccess() {
                        recognizer.destroy()
                        onComplete(Result.success("${language.displayName} offline speech pack ready."))
                    }

                    override fun onScheduled() {
                        recognizer.destroy()
                        onComplete(Result.success("${language.displayName} download scheduled by Android system."))
                    }

                    override fun onError(error: Int) {
                        recognizer.destroy()
                        onComplete(
                            Result.failure(
                                IllegalStateException("Offline speech model download error (code $error).")
                            )
                        )
                    }
                }
            )
        }
    }

    private fun validateEngineAvailability(): Boolean {
        val snapshot = PermissionHelper.snapshot(context)
        if (!snapshot.hasRecordAudio) {
            isRunning = false
            listener.onFatalError("Microphone permission is not granted.")
            return false
        }
        if (activeEngineMode == SpeechEngineMode.ANDROID_ON_DEVICE_OFFLINE) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !snapshot.isOnDeviceSpeechAvailable) {
                isRunning = false
                listener.onFatalError(
                    "On-device offline speech recognition is not installed on this device. Switch to Android Speech Engine (Auto) or download an offline pack in Settings."
                )
                return false
            }
        } else if (!snapshot.isSpeechRecognitionAvailable) {
            isRunning = false
            listener.onFatalError("No Android Speech Recognition service is available on this device.")
            return false
        }
        return true
    }

    private fun recreateRecognizer() {
        destroyRecognizer()
        speechRecognizer = if (
            activeEngineMode == SpeechEngineMode.ANDROID_ON_DEVICE_OFFLINE &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
        ) {
            SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        } else {
            SpeechRecognizer.createSpeechRecognizer(context)
        }
        speechRecognizer?.setRecognitionListener(internalRecognitionListener)
    }

    private fun destroyRecognizer() {
        runCatching { speechRecognizer?.cancel() }
        runCatching { speechRecognizer?.destroy() }
        speechRecognizer = null
    }

    private fun startNextChunkInternal() {
        if (!isRunning || isPaused) return
        val recognizer = speechRecognizer ?: run {
            recreateRecognizer()
            speechRecognizer
        } ?: return

        val intent = buildRecognizerIntent(
            language = activeLanguage,
            preferOffline = activeEngineMode == SpeechEngineMode.ANDROID_ON_DEVICE_OFFLINE
        )
        try {
            recognizer.startListening(intent)
        } catch (e: Exception) {
            consecutiveErrors++
            if (consecutiveErrors > 5) {
                isRunning = false
                listener.onFatalError("Unable to start microphone recognizer: ${e.localizedMessage}")
            } else {
                listener.onRecovering("Restarting speech recognizer…")
                recreateRecognizer()
                scheduleChunkRestart(500L)
            }
        }
    }

    private fun scheduleChunkRestart(delayMs: Long) {
        mainHandler.removeCallbacks(restartRunnable)
        if (isRunning && !isPaused) {
            mainHandler.postDelayed(restartRunnable, delayMs)
        }
    }

    private fun buildRecognizerIntent(language: SpeechLanguage, preferOffline: Boolean): Intent {
        return Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, language.bcp47Tag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, language.bcp47Tag)
            putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2600L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 2200L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 4000L)
            if (preferOffline) {
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            }
        }
    }

    private val internalRecognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            consecutiveErrors = 0
            listener.onListeningReady()
        }

        override fun onBeginningOfSpeech() {
            consecutiveErrors = 0
        }

        override fun onRmsChanged(rmsdB: Float) {
            // Normalize typical Android rmsdB range (-2f..12f) to 0.05f..1.0f
            val normalized = ((rmsdB + 2f) / 14f).coerceIn(0.05f, 1.0f)
            listener.onRmsLevel(normalized)
        }

        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() {
            listener.onRmsLevel(0.06f)
        }

        override fun onPartialResults(partialResults: Bundle?) {
            if (!isRunning || isPaused) return
            val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val top = matches?.firstOrNull()?.trim().orEmpty()
            if (top.isNotEmpty()) {
                lastPartialCache = top
                listener.onPartialTranscript(top)
            }
        }

        override fun onResults(results: Bundle?) {
            if (!isRunning) return
            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val best = matches?.firstOrNull()?.trim().orEmpty()
            val textToEmit = best.ifBlank { lastPartialCache }
            lastPartialCache = ""
            if (textToEmit.isNotBlank()) {
                listener.onFinalSegment(textToEmit)
            }
            listener.onPartialTranscript("")
            if (!isPaused) {
                scheduleChunkRestart(120L)
            }
        }

        override fun onError(error: Int) {
            if (!isRunning || isPaused) return

            // Flush any partial text that was already captured before the timeout/error
            if (lastPartialCache.isNotBlank()) {
                listener.onFinalSegment(lastPartialCache)
                lastPartialCache = ""
                listener.onPartialTranscript("")
            }

            when (error) {
                SpeechRecognizer.ERROR_NO_MATCH,
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                    // Normal silence between sentences — seamlessly restart chunk
                    scheduleChunkRestart(160L)
                }

                SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
                SpeechRecognizer.ERROR_CLIENT,
                SpeechRecognizer.ERROR_AUDIO -> {
                    consecutiveErrors++
                    if (consecutiveErrors > 6) {
                        isRunning = false
                        listener.onFatalError("Microphone stream interrupted repeatedly (code $error). Tap Start to retry.")
                    } else {
                        listener.onRecovering("Recovering microphone session…")
                        recreateRecognizer()
                        scheduleChunkRestart(450L)
                    }
                }

                SpeechRecognizer.ERROR_NETWORK,
                SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> {
                    if (activeEngineMode == SpeechEngineMode.ANDROID_HYBRID &&
                        !PermissionHelper.isNetworkAvailable(context)
                    ) {
                        isRunning = false
                        listener.onFatalError(
                            "Internet unavailable for online recognition. Switch to On-Device Offline mode in Settings or reconnect."
                        )
                    } else {
                        consecutiveErrors++
                        listener.onRecovering("Network hiccup — reconnecting speech engine…")
                        scheduleChunkRestart(900L)
                    }
                }

                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                    isRunning = false
                    listener.onFatalError("Microphone permission was revoked.")
                }

                SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> {
                    isRunning = false
                    listener.onFatalError(
                        "${activeLanguage.displayName} speech pack is not available offline. Download it in Settings or switch language."
                    )
                }

                else -> {
                    consecutiveErrors++
                    if (consecutiveErrors > 5) {
                        isRunning = false
                        listener.onFatalError("Speech recognition stopped (error code $error).")
                    } else {
                        listener.onRecovering("Restarting speech chunk…")
                        recreateRecognizer()
                        scheduleChunkRestart(500L)
                    }
                }
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }
}
