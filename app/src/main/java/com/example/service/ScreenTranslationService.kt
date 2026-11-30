package com.example.service

import android.app.Activity
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.example.AxionApplication
import com.example.MainActivity
import com.example.R
import com.example.domain.model.OcrStatus
import com.example.domain.model.TranslationLanguage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Android 14+ compliant Foreground MediaProjection service for on-demand Screen Translation.
 *
 * Security & privacy invariants:
 * - Calls startForeground(..., FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION) BEFORE getMediaProjection.
 * - Registers MediaProjection.Callback BEFORE createVirtualDisplay.
 * - Never captures or processes the screen continuously; acquires a single bitmap frame ONLY when
 *   the user explicitly taps the floating bubble or notification "Translate Screen" button.
 * - Never attempts to bypass FLAG_SECURE or protected apps.
 */
class ScreenTranslationService : Service(), FloatingOverlayManager.Callbacks {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var overlayManager: FloatingOverlayManager? = null

    private var sourceLanguage: TranslationLanguage = TranslationLanguage.AUTO_DETECT
    private var targetLanguage: TranslationLanguage = TranslationLanguage.HINDI
    private var isCapturingInProgress = false

    private val app: AxionApplication get() = application as AxionApplication

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            mainHandler.post {
                app.screenSessionState.onStatusUpdate(
                    OcrStatus.IDLE,
                    "Screen capture session ended by system"
                )
                stopOverlayAndService()
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                val resultData: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_RESULT_DATA)
                }
                sourceLanguage = TranslationLanguage.fromName(
                    intent.getStringExtra(EXTRA_SOURCE_LANGUAGE),
                    TranslationLanguage.AUTO_DETECT
                )
                targetLanguage = TranslationLanguage.fromName(
                    intent.getStringExtra(EXTRA_TARGET_LANGUAGE),
                    TranslationLanguage.HINDI
                )

                if (resultCode != Activity.RESULT_OK || resultData == null) {
                    app.screenSessionState.onStatusUpdate(
                        OcrStatus.ERROR,
                        getString(R.string.error_screen_capture_denied)
                    )
                    stopSelf()
                    return START_NOT_STICKY
                }
                if (!Settings.canDrawOverlays(this)) {
                    app.screenSessionState.onStatusUpdate(
                        OcrStatus.ERROR,
                        getString(R.string.error_overlay_permission_denied)
                    )
                    stopSelf()
                    return START_NOT_STICKY
                }

                startForegroundProjection(resultCode, resultData)
            }

            ACTION_UPDATE_LANGUAGES -> {
                sourceLanguage = TranslationLanguage.fromName(
                    intent.getStringExtra(EXTRA_SOURCE_LANGUAGE),
                    sourceLanguage
                )
                targetLanguage = TranslationLanguage.fromName(
                    intent.getStringExtra(EXTRA_TARGET_LANGUAGE),
                    targetLanguage
                )
                app.screenSessionState.setLanguages(sourceLanguage, targetLanguage)
            }

            ACTION_CAPTURE_NOW -> onTriggerScreenTranslation()

            ACTION_STOP -> stopOverlayAndService()

            else -> {
                stopOverlayAndService()
            }
        }
        return START_NOT_STICKY
    }

    private fun startForegroundProjection(resultCode: Int, resultData: Intent) {
        // 1. MUST start foreground service with mediaProjection type BEFORE getMediaProjection (Android 14+)
        val notification = buildNotification()
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)

        try {
            val mpManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val projection = mpManager.getMediaProjection(resultCode, resultData)
            if (projection == null) {
                app.screenSessionState.onStatusUpdate(
                    OcrStatus.ERROR,
                    "Unable to initialize screen capture session."
                )
                stopOverlayAndService()
                return
            }

            mediaProjection = projection
            // 2. Register callback BEFORE createVirtualDisplay (required on Android 14+)
            projection.registerCallback(projectionCallback, mainHandler)

            setupVirtualDisplay(projection)

            serviceScope.launch {
                val settings = app.repository.getCurrentSettings()
                overlayManager?.removeAll()
                overlayManager = FloatingOverlayManager(applicationContext, this@ScreenTranslationService)
                overlayManager?.showBubble(settings.bubbleX, settings.bubbleY)
                app.screenSessionState.onServiceStarted(sourceLanguage, targetLanguage)
            }
        } catch (e: Exception) {
            app.screenSessionState.onStatusUpdate(
                OcrStatus.ERROR,
                "Screen translation failed to start: ${e.localizedMessage}"
            )
            stopOverlayAndService()
        }
    }

    private fun setupVirtualDisplay(projection: MediaProjection) {
        val metrics = resources.displayMetrics
        val width = metrics.widthPixels.coerceAtLeast(720)
        val height = metrics.heightPixels.coerceAtLeast(1280)
        val density = metrics.densityDpi.coerceAtLeast(160)

        imageReader?.close()
        imageReader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)

        virtualDisplay?.release()
        virtualDisplay = projection.createVirtualDisplay(
            "AxionScreenTranslateDisplay",
            width,
            height,
            density,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader?.surface,
            null,
            mainHandler
        )
    }

    override fun onTriggerScreenTranslation() {
        if (isCapturingInProgress) return
        val reader = imageReader
        if (reader == null || mediaProjection == null) {
            app.screenSessionState.onStatusUpdate(
                OcrStatus.ERROR,
                "Screen capture session is not active. Restart Screen Translation."
            )
            return
        }

        isCapturingInProgress = true
        serviceScope.launch {
            try {
                app.screenSessionState.onStatusUpdate(OcrStatus.CAPTURING, "Capturing visible screen…")

                // Temporarily hide AXION bubble & panel so OCR reads only the underlying app
                overlayManager?.hideTemporarilyForCapture(true)
                delay(180L)

                val bitmap = captureSingleFrame(reader)
                overlayManager?.hideTemporarilyForCapture(false)

                if (bitmap == null) {
                    val msg = getString(R.string.error_protected_screen)
                    app.screenSessionState.onStatusUpdate(OcrStatus.ERROR, msg)
                    overlayManager?.showOrUpdatePanel(
                        statusText = msg,
                        sourceLangLabel = sourceLanguage.shortCode,
                        targetLanguage = targetLanguage,
                        sourceText = "",
                        translatedText = msg,
                        isError = true
                    )
                    return@launch
                }

                app.screenSessionState.onStatusUpdate(OcrStatus.PROCESSING_OCR, "Extracting text (ML Kit OCR)…")
                overlayManager?.showOrUpdatePanel(
                    statusText = "Running OCR…",
                    sourceLangLabel = sourceLanguage.shortCode,
                    targetLanguage = targetLanguage,
                    sourceText = "",
                    translatedText = "Scanning screen text…"
                )

                val ocrResult = try {
                    app.ocrEngine.recognizeBitmap(bitmap, sourceLanguage)
                } finally {
                    bitmap.recycle()
                }

                ocrResult.fold(
                    onSuccess = { formatted ->
                        app.screenSessionState.onStatusUpdate(
                            OcrStatus.TRANSLATING,
                            "Translating to ${targetLanguage.displayName}…"
                        )
                        val translationResult = app.translationEngine.translate(
                            text = formatted.combinedText,
                            sourceLanguage = sourceLanguage,
                            targetLanguage = targetLanguage,
                            onStatusMessage = { msg ->
                                app.screenSessionState.onStatusUpdate(OcrStatus.TRANSLATING, msg)
                            }
                        )
                        translationResult.fold(
                            onSuccess = { outcome ->
                                app.screenSessionState.onTranslationReady(
                                    sourceText = outcome.sourceText,
                                    translatedText = outcome.translatedText,
                                    detectedSourceLabel = outcome.resolvedSourceLanguage.shortCode
                                )
                                overlayManager?.showOrUpdatePanel(
                                    statusText = if (outcome.fromCache) {
                                        "Translated (cached) • ${formatted.lineCount} lines"
                                    } else {
                                        "Translated on-device • ${formatted.lineCount} lines"
                                    },
                                    sourceLangLabel = outcome.resolvedSourceLanguage.shortCode,
                                    targetLanguage = outcome.targetLanguage,
                                    sourceText = outcome.sourceText,
                                    translatedText = outcome.translatedText
                                )
                                app.repository.saveTranslationRecord(
                                    sourceText = outcome.sourceText,
                                    translatedText = outcome.translatedText,
                                    sourceLanguage = outcome.resolvedSourceLanguage.shortCode,
                                    targetLanguage = outcome.targetLanguage.shortCode,
                                    origin = "SCREEN_OVERLAY"
                                )
                            },
                            onFailure = { error ->
                                val msg = error.localizedMessage ?: "Translation failed."
                                app.screenSessionState.onStatusUpdate(OcrStatus.ERROR, msg)
                                overlayManager?.showOrUpdatePanel(
                                    statusText = msg,
                                    sourceLangLabel = sourceLanguage.shortCode,
                                    targetLanguage = targetLanguage,
                                    sourceText = formatted.combinedText,
                                    translatedText = msg,
                                    isError = true
                                )
                            }
                        )
                    },
                    onFailure = { error ->
                        val msg = error.localizedMessage ?: getString(R.string.error_protected_screen)
                        app.screenSessionState.onStatusUpdate(OcrStatus.ERROR, msg)
                        overlayManager?.showOrUpdatePanel(
                            statusText = msg,
                            sourceLangLabel = sourceLanguage.shortCode,
                            targetLanguage = targetLanguage,
                            sourceText = "",
                            translatedText = msg,
                            isError = true
                        )
                    }
                )
            } finally {
                isCapturingInProgress = false
            }
        }
    }

    private suspend fun captureSingleFrame(reader: ImageReader): Bitmap? = withContext(Dispatchers.Default) {
        var image: Image? = null
        try {
            // Try up to 4 short retries in case the surface just refreshed
            for (attempt in 0 until 4) {
                image = reader.acquireLatestImage()
                if (image != null) break
                delay(70L)
            }
            val captured = image ?: return@withContext null
            val plane = captured.planes[0]
            val buffer = plane.buffer
            val pixelStride = plane.pixelStride
            val rowStride = plane.rowStride
            val rowPadding = rowStride - pixelStride * captured.width
            val paddedBitmap = Bitmap.createBitmap(
                captured.width + rowPadding / pixelStride,
                captured.height,
                Bitmap.Config.ARGB_8888
            )
            paddedBitmap.copyPixelsFromBuffer(buffer)
            if (rowPadding == 0) {
                paddedBitmap
            } else {
                val cropped = Bitmap.createBitmap(paddedBitmap, 0, 0, captured.width, captured.height)
                paddedBitmap.recycle()
                cropped
            }
        } catch (_: Exception) {
            null
        } finally {
            image?.close()
        }
    }

    override fun onToggleTargetLanguage() {
        targetLanguage = if (targetLanguage == TranslationLanguage.HINDI) {
            TranslationLanguage.ENGLISH
        } else {
            TranslationLanguage.HINDI
        }
        app.screenSessionState.setLanguages(sourceLanguage, targetLanguage)
        serviceScope.launch {
            app.repository.setTargetLanguage(targetLanguage)
        }
        onTriggerScreenTranslation()
    }

    override fun onSaveTranslationAsNote(sourceText: String, translatedText: String) {
        serviceScope.launch {
            val content = buildString {
                appendLine(translatedText)
                if (sourceText.isNotBlank()) {
                    appendLine()
                    appendLine("--- Original Text ---")
                    append(sourceText)
                }
            }
            app.repository.createNote(
                title = "Screen Translation (${targetLanguage.shortCode})",
                content = content,
                languageTag = targetLanguage.shortCode,
                isDraft = false
            )
        }
    }

    override fun onBubblePositionChanged(x: Int, y: Int) {
        serviceScope.launch {
            app.repository.setBubblePosition(x, y)
        }
    }

    override fun onCloseOverlayRequested() {
        stopOverlayAndService()
    }

    private fun stopOverlayAndService() {
        overlayManager?.removeAll()
        overlayManager = null
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching { imageReader?.close() }
        imageReader = null
        runCatching { mediaProjection?.unregisterCallback(projectionCallback) }
        runCatching { mediaProjection?.stop() }
        mediaProjection = null
        app.screenSessionState.onServiceStopped()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun buildNotification(): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            10,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val captureIntent = PendingIntent.getService(
            this,
            11,
            Intent(this, ScreenTranslationService::class.java).apply { action = ACTION_CAPTURE_NOW },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = PendingIntent.getService(
            this,
            12,
            Intent(this, ScreenTranslationService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, AxionApplication.CHANNEL_SCREEN)
            .setSmallIcon(android.R.drawable.ic_menu_search)
            .setContentTitle("AXION Screen Translator Active")
            .setContentText("Tap floating bubble to OCR & translate to ${targetLanguage.displayName}")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(openAppIntent)
            .addAction(
                android.R.drawable.ic_menu_view,
                getString(R.string.notif_action_translate),
                captureIntent
            )
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                getString(R.string.notif_action_stop),
                stopIntent
            )
            .build()
    }

    override fun onDestroy() {
        overlayManager?.removeAll()
        runCatching { virtualDisplay?.release() }
        runCatching { imageReader?.close() }
        runCatching { mediaProjection?.unregisterCallback(projectionCallback) }
        runCatching { mediaProjection?.stop() }
        app.screenSessionState.onServiceStopped()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val NOTIFICATION_ID = 4201
        const val ACTION_START = "com.axion.voicetranslator.action.SCREEN_START"
        const val ACTION_STOP = "com.axion.voicetranslator.action.SCREEN_STOP"
        const val ACTION_CAPTURE_NOW = "com.axion.voicetranslator.action.SCREEN_CAPTURE_NOW"
        const val ACTION_UPDATE_LANGUAGES = "com.axion.voicetranslator.action.SCREEN_UPDATE_LANG"

        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"
        const val EXTRA_SOURCE_LANGUAGE = "extra_source_language"
        const val EXTRA_TARGET_LANGUAGE = "extra_target_language"
    }
}
