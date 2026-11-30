package com.example

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import com.example.data.local.AxionDatabase
import com.example.data.local.AxionRepository
import com.example.data.local.SettingsDataStore
import com.example.engine.OcrEngine
import com.example.engine.TranslationEngine
import com.example.service.ScreenSessionStateHolder
import com.example.service.VoiceSessionStateHolder

class AxionApplication : Application() {

    lateinit var database: AxionDatabase
        private set

    lateinit var settingsDataStore: SettingsDataStore
        private set

    lateinit var repository: AxionRepository
        private set

    lateinit var ocrEngine: OcrEngine
        private set

    lateinit var translationEngine: TranslationEngine
        private set

    val voiceSessionState: VoiceSessionStateHolder = VoiceSessionStateHolder()
    val screenSessionState: ScreenSessionStateHolder = ScreenSessionStateHolder()

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()

        database = AxionDatabase.getInstance(this)
        settingsDataStore = SettingsDataStore(this)
        repository = AxionRepository(
            noteDao = database.noteDao(),
            translationDao = database.translationDao(),
            settingsDataStore = settingsDataStore
        )
        ocrEngine = OcrEngine()
        translationEngine = TranslationEngine(this)
    }

    private fun createNotificationChannels() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val voiceChannel = NotificationChannel(
            CHANNEL_VOICE,
            getString(R.string.notif_channel_voice_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.notif_channel_voice_desc)
            setShowBadge(false)
        }

        val screenChannel = NotificationChannel(
            CHANNEL_SCREEN,
            getString(R.string.notif_channel_screen_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.notif_channel_screen_desc)
            setShowBadge(false)
        }

        manager.createNotificationChannel(voiceChannel)
        manager.createNotificationChannel(screenChannel)
    }

    companion object {
        const val CHANNEL_VOICE = "axion_voice_recording_channel"
        const val CHANNEL_SCREEN = "axion_screen_translation_channel"
    }
}
