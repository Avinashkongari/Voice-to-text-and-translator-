package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.model.SpeechEngineMode
import com.example.domain.model.SpeechLanguage
import com.example.domain.model.ThemePreference
import com.example.domain.model.TranslationLanguage
import com.example.domain.model.UserSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.axionSettingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "axion_user_settings"
)

class SettingsDataStore(private val context: Context) {

    private object Keys {
        val DEFAULT_SPEECH_LANGUAGE = stringPreferencesKey("default_speech_language")
        val SPEECH_ENGINE_MODE = stringPreferencesKey("speech_engine_mode")
        val AUTO_TRANSLATE_SPEECH = booleanPreferencesKey("auto_translate_speech")
        val DEFAULT_SOURCE_LANGUAGE = stringPreferencesKey("default_source_language")
        val DEFAULT_TARGET_LANGUAGE = stringPreferencesKey("default_target_language")
        val THEME_PREFERENCE = stringPreferencesKey("theme_preference")
        val BUBBLE_X = intPreferencesKey("bubble_x")
        val BUBBLE_Y = intPreferencesKey("bubble_y")
        val AUTO_SAVE_INTERVAL_SEC = intPreferencesKey("auto_save_interval_sec")
        val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
    }

    val settingsFlow: Flow<UserSettings> = context.axionSettingsDataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { prefs ->
            UserSettings(
                defaultSpeechLanguage = SpeechLanguage.fromName(prefs[Keys.DEFAULT_SPEECH_LANGUAGE]),
                speechEngineMode = SpeechEngineMode.fromName(prefs[Keys.SPEECH_ENGINE_MODE]),
                autoTranslateSpeech = prefs[Keys.AUTO_TRANSLATE_SPEECH] ?: false,
                defaultSourceLanguage = TranslationLanguage.fromName(
                    prefs[Keys.DEFAULT_SOURCE_LANGUAGE],
                    TranslationLanguage.AUTO_DETECT
                ),
                defaultTargetLanguage = TranslationLanguage.fromName(
                    prefs[Keys.DEFAULT_TARGET_LANGUAGE],
                    TranslationLanguage.HINDI
                ),
                themePreference = ThemePreference.fromName(prefs[Keys.THEME_PREFERENCE]),
                bubbleX = prefs[Keys.BUBBLE_X] ?: 24,
                bubbleY = prefs[Keys.BUBBLE_Y] ?: 260,
                autoSaveIntervalSec = prefs[Keys.AUTO_SAVE_INTERVAL_SEC] ?: 10,
                keepScreenOnWhileRecording = prefs[Keys.KEEP_SCREEN_ON] ?: true
            )
        }

    suspend fun getCurrentSettings(): UserSettings = settingsFlow.first()

    suspend fun updateSpeechLanguage(language: SpeechLanguage) {
        context.axionSettingsDataStore.edit { it[Keys.DEFAULT_SPEECH_LANGUAGE] = language.name }
    }

    suspend fun updateSpeechEngineMode(mode: SpeechEngineMode) {
        context.axionSettingsDataStore.edit { it[Keys.SPEECH_ENGINE_MODE] = mode.name }
    }

    suspend fun updateAutoTranslateSpeech(enabled: Boolean) {
        context.axionSettingsDataStore.edit { it[Keys.AUTO_TRANSLATE_SPEECH] = enabled }
    }

    suspend fun updateSourceLanguage(language: TranslationLanguage) {
        context.axionSettingsDataStore.edit { it[Keys.DEFAULT_SOURCE_LANGUAGE] = language.name }
    }

    suspend fun updateTargetLanguage(language: TranslationLanguage) {
        context.axionSettingsDataStore.edit { it[Keys.DEFAULT_TARGET_LANGUAGE] = language.name }
    }

    suspend fun updateThemePreference(theme: ThemePreference) {
        context.axionSettingsDataStore.edit { it[Keys.THEME_PREFERENCE] = theme.name }
    }

    suspend fun updateBubblePosition(x: Int, y: Int) {
        context.axionSettingsDataStore.edit {
            it[Keys.BUBBLE_X] = x
            it[Keys.BUBBLE_Y] = y
        }
    }

    suspend fun updateKeepScreenOn(enabled: Boolean) {
        context.axionSettingsDataStore.edit { it[Keys.KEEP_SCREEN_ON] = enabled }
    }
}
