package com.example.domain.model

import com.google.mlkit.nl.translate.TranslateLanguage

enum class SpeechLanguage(
    val displayName: String,
    val shortCode: String,
    val bcp47Tag: String,
    val subtitle: String
) {
    AUTO_HINGLISH(
        displayName = "Auto (Hinglish / Multi)",
        shortCode = "AUTO",
        bcp47Tag = "en-IN",
        subtitle = "Mixed Hindi & English with tech terms"
    ),
    HINGLISH(
        displayName = "Hinglish (Mixed)",
        shortCode = "HI-EN",
        bcp47Tag = "en-IN",
        subtitle = "Romanized Hindi + English speech"
    ),
    HINDI(
        displayName = "Hindi (हिन्दी)",
        shortCode = "HI",
        bcp47Tag = "hi-IN",
        subtitle = "Devanagari Hindi speech recognition"
    ),
    ENGLISH_IN(
        displayName = "English (India)",
        shortCode = "EN-IN",
        bcp47Tag = "en-IN",
        subtitle = "Indian English accent optimized"
    ),
    ENGLISH_US(
        displayName = "English (US)",
        shortCode = "EN-US",
        bcp47Tag = "en-US",
        subtitle = "Standard US English"
    );

    companion object {
        fun fromName(name: String?): SpeechLanguage =
            entries.firstOrNull { it.name == name } ?: AUTO_HINGLISH
    }
}

enum class SpeechEngineMode(
    val title: String,
    val badge: String,
    val description: String,
    val requiresInternet: Boolean
) {
    ANDROID_HYBRID(
        title = "Android Speech Engine (Auto)",
        badge = "HYBRID",
        description = "Uses Android SpeechRecognizer with online + on-device fallback for highest Hindi/Hinglish accuracy.",
        requiresInternet = true
    ),
    ANDROID_ON_DEVICE_OFFLINE(
        title = "Android On-Device Offline",
        badge = "OFFLINE",
        description = "Runs strictly on-device via Android 12+ offline recognizer. Requires downloaded OS speech pack (~40–80 MB).",
        requiresInternet = false
    );

    companion object {
        fun fromName(name: String?): SpeechEngineMode =
            entries.firstOrNull { it.name == name } ?: ANDROID_HYBRID
    }
}

enum class OcrScriptFamily {
    LATIN,
    DEVANAGARI,
    CHINESE,
    JAPANESE,
    KOREAN,
    AUTO_MULTI
}

enum class TranslationLanguage(
    val displayName: String,
    val nativeLabel: String,
    val shortCode: String,
    val mlKitCode: String?,
    val ocrScript: OcrScriptFamily,
    val isTargetSupported: Boolean = false
) {
    AUTO_DETECT("Auto Detect", "Auto", "AUTO", null, OcrScriptFamily.AUTO_MULTI, false),
    ENGLISH("English", "English", "EN", TranslateLanguage.ENGLISH, OcrScriptFamily.LATIN, true),
    HINDI("Hindi", "हिन्दी", "HI", TranslateLanguage.HINDI, OcrScriptFamily.DEVANAGARI, true),
    CHINESE("Chinese", "中文", "ZH", TranslateLanguage.CHINESE, OcrScriptFamily.CHINESE, false),
    JAPANESE("Japanese", "日本語", "JA", TranslateLanguage.JAPANESE, OcrScriptFamily.JAPANESE, false),
    KOREAN("Korean", "한국어", "KO", TranslateLanguage.KOREAN, OcrScriptFamily.KOREAN, false),
    FRENCH("French", "Français", "FR", TranslateLanguage.FRENCH, OcrScriptFamily.LATIN, false),
    SPANISH("Spanish", "Español", "ES", TranslateLanguage.SPANISH, OcrScriptFamily.LATIN, false),
    GERMAN("German", "Deutsch", "DE", TranslateLanguage.GERMAN, OcrScriptFamily.LATIN, false),
    ARABIC("Arabic", "العربية", "AR", TranslateLanguage.ARABIC, OcrScriptFamily.LATIN, false),
    RUSSIAN("Russian", "Русский", "RU", TranslateLanguage.RUSSIAN, OcrScriptFamily.LATIN, false),
    BENGALI("Bengali", "বাংলা", "BN", TranslateLanguage.BENGALI, OcrScriptFamily.DEVANAGARI, false),
    MARATHI("Marathi", "मराठी", "MR", TranslateLanguage.MARATHI, OcrScriptFamily.DEVANAGARI, false),
    TAMIL("Tamil", "தமிழ்", "TA", TranslateLanguage.TAMIL, OcrScriptFamily.LATIN, false),
    TELUGU("Telugu", "తెలుగు", "TE", TranslateLanguage.TELUGU, OcrScriptFamily.LATIN, false),
    URDU("Urdu", "اردو", "UR", TranslateLanguage.URDU, OcrScriptFamily.LATIN, false);

    companion object {
        val sourceOptions: List<TranslationLanguage> = entries
        val targetOptions: List<TranslationLanguage> = listOf(HINDI, ENGLISH)
        val downloadableModels: List<TranslationLanguage> = entries.filter { it.mlKitCode != null }

        fun fromName(name: String?, fallback: TranslationLanguage = ENGLISH): TranslationLanguage =
            entries.firstOrNull { it.name == name } ?: fallback

        fun fromMlKitCode(code: String?): TranslationLanguage? =
            entries.firstOrNull { it.mlKitCode == code }
    }
}

enum class ThemePreference(val label: String) {
    SYSTEM("System"),
    DARK("Dark"),
    LIGHT("Light");

    companion object {
        fun fromName(name: String?): ThemePreference =
            entries.firstOrNull { it.name == name } ?: DARK
    }
}

enum class RecordingStatus {
    IDLE,
    RECORDING,
    PAUSED,
    RECOVERING,
    ERROR
}

enum class OcrStatus {
    IDLE,
    CAPTURING,
    PROCESSING_OCR,
    TRANSLATING,
    READY,
    ERROR
}

enum class NoteSortOrder(val label: String) {
    DATE_DESC("Newest first"),
    DATE_ASC("Oldest first"),
    TITLE_ASC("Title A–Z"),
    WORDS_DESC("Most words")
}

data class UserSettings(
    val defaultSpeechLanguage: SpeechLanguage = SpeechLanguage.AUTO_HINGLISH,
    val speechEngineMode: SpeechEngineMode = SpeechEngineMode.ANDROID_HYBRID,
    val autoTranslateSpeech: Boolean = false,
    val defaultSourceLanguage: TranslationLanguage = TranslationLanguage.AUTO_DETECT,
    val defaultTargetLanguage: TranslationLanguage = TranslationLanguage.HINDI,
    val themePreference: ThemePreference = ThemePreference.DARK,
    val bubbleX: Int = 24,
    val bubbleY: Int = 260,
    val autoSaveIntervalSec: Int = 10,
    val keepScreenOnWhileRecording: Boolean = true
)

data class OfflineModelStatus(
    val language: TranslationLanguage,
    val isDownloaded: Boolean,
    val isDownloading: Boolean = false,
    val estimatedSizeMb: Int = 30
)
