package com.example.engine

import android.content.Context
import com.example.domain.logic.PermissionHelper
import com.example.domain.logic.TranslationCache
import com.example.domain.model.OfflineModelStatus
import com.example.domain.model.TranslationLanguage
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

data class TranslationOutcome(
    val sourceText: String,
    val translatedText: String,
    val resolvedSourceLanguage: TranslationLanguage,
    val targetLanguage: TranslationLanguage,
    val fromCache: Boolean
)

/**
 * Genuine on-device Google ML Kit Translation engine with:
 * - On-device ML Kit Language Identification for Auto-Detect.
 * - On-demand offline model download and deletion via RemoteModelManager.
 * - Bounded LRU translation cache for instant repeated screen lookups.
 * - Clear error reporting when offline and required models have not yet been downloaded.
 */
class TranslationEngine(
    private val context: Context,
    private val cache: TranslationCache = TranslationCache()
) {
    private val modelManager: RemoteModelManager by lazy { RemoteModelManager.getInstance() }
    private val languageIdentifier by lazy { LanguageIdentification.getClient() }

    suspend fun getDownloadedModelCodes(): Set<String> = withContext(Dispatchers.IO) {
        runCatching {
            modelManager.getDownloadedModels(TranslateRemoteModel::class.java)
                .await()
                .map { it.language }
                .toSet()
        }.getOrDefault(emptySet())
    }

    suspend fun getAllModelStatuses(downloadingCodes: Set<String> = emptySet()): List<OfflineModelStatus> {
        val downloaded = getDownloadedModelCodes()
        return TranslationLanguage.downloadableModels.map { lang ->
            val code = lang.mlKitCode!!
            OfflineModelStatus(
                language = lang,
                isDownloaded = code in downloaded,
                isDownloading = code in downloadingCodes,
                estimatedSizeMb = 30
            )
        }
    }

    suspend fun downloadModel(language: TranslationLanguage): Result<Unit> = withContext(Dispatchers.IO) {
        val code = language.mlKitCode
            ?: return@withContext Result.failure(IllegalArgumentException("Cannot download Auto-Detect model."))
        if (!PermissionHelper.isNetworkAvailable(context)) {
            return@withContext Result.failure(
                IllegalStateException("Internet connection is required to download the ${language.displayName} (~30 MB) offline model.")
            )
        }
        try {
            val model = TranslateRemoteModel.Builder(code).build()
            val conditions = DownloadConditions.Builder().build()
            modelManager.download(model, conditions).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteModel(language: TranslationLanguage): Result<Unit> = withContext(Dispatchers.IO) {
        val code = language.mlKitCode
            ?: return@withContext Result.failure(IllegalArgumentException("Invalid model language."))
        try {
            val model = TranslateRemoteModel.Builder(code).build()
            modelManager.deleteDownloadedModel(model).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun detectLanguageCode(text: String): String? = withContext(Dispatchers.Default) {
        if (text.isBlank()) return@withContext null
        runCatching {
            val code = languageIdentifier.identifyLanguage(text).await()
            if (code == "und") null else TranslateLanguage.fromLanguageTag(code)
        }.getOrNull()
    }

    suspend fun translate(
        text: String,
        sourceLanguage: TranslationLanguage,
        targetLanguage: TranslationLanguage,
        onStatusMessage: ((String) -> Unit)? = null
    ): Result<TranslationOutcome> = withContext(Dispatchers.IO) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("No text to translate."))
        }

        val targetCode = targetLanguage.mlKitCode
            ?: return@withContext Result.failure(
                IllegalArgumentException("Selected target language is not supported by on-device ML Kit.")
            )

        // Resolve source language via on-device ML Kit Language ID when Auto Detect is active
        val resolvedSource: TranslationLanguage = if (sourceLanguage == TranslationLanguage.AUTO_DETECT) {
            onStatusMessage?.invoke("Detecting language…")
            val detectedCode = detectLanguageCode(trimmed)
            if (detectedCode != null) {
                TranslationLanguage.fromMlKitCode(detectedCode) ?: TranslationLanguage.ENGLISH
            } else {
                // Fallback heuristic: Devanagari characters -> Hindi, else English
                if (trimmed.any { it in '\u0900'..'\u097F' }) TranslationLanguage.HINDI else TranslationLanguage.ENGLISH
            }
        } else {
            sourceLanguage
        }

        val sourceCode = resolvedSource.mlKitCode
            ?: return@withContext Result.failure(
                IllegalArgumentException("${resolvedSource.displayName} is not supported by on-device ML Kit translation.")
            )

        if (sourceCode == targetCode) {
            return@withContext Result.success(
                TranslationOutcome(
                    sourceText = trimmed,
                    translatedText = trimmed,
                    resolvedSourceLanguage = resolvedSource,
                    targetLanguage = targetLanguage,
                    fromCache = true
                )
            )
        }

        // Check LRU cache first
        cache.get(sourceCode, targetCode, trimmed)?.let { cached ->
            return@withContext Result.success(
                TranslationOutcome(
                    sourceText = trimmed,
                    translatedText = cached,
                    resolvedSourceLanguage = resolvedSource,
                    targetLanguage = targetLanguage,
                    fromCache = true
                )
            )
        }

        // Verify offline model readiness before attempting download
        val downloaded = getDownloadedModelCodes()
        val missingModels = listOf(sourceCode, targetCode).filter { it !in downloaded }
        if (missingModels.isNotEmpty() && !PermissionHelper.isNetworkAvailable(context)) {
            val missingNames = missingModels.mapNotNull { TranslationLanguage.fromMlKitCode(it)?.displayName }
                .joinToString(" & ")
            return@withContext Result.failure(
                IllegalStateException(
                    "Offline model missing ($missingNames, ~30 MB each). Connect to the internet once to download for offline translation."
                )
            )
        }

        val options = TranslatorOptions.Builder()
            .setSourceLanguage(sourceCode)
            .setTargetLanguage(targetCode)
            .build()
        val translator = Translation.getClient(options)

        try {
            if (missingModels.isNotEmpty()) {
                onStatusMessage?.invoke("Downloading offline translation model (~30 MB)…")
            }
            translator.downloadModelIfNeeded(DownloadConditions.Builder().build()).await()
            onStatusMessage?.invoke("Translating to ${targetLanguage.displayName}…")
            val translated = translator.translate(trimmed).await()
            cache.put(sourceCode, targetCode, trimmed, translated)
            Result.success(
                TranslationOutcome(
                    sourceText = trimmed,
                    translatedText = translated,
                    resolvedSourceLanguage = resolvedSource,
                    targetLanguage = targetLanguage,
                    fromCache = false
                )
            )
        } catch (e: Exception) {
            Result.failure(
                IllegalStateException(
                    e.localizedMessage ?: "Translation failed. Ensure the offline language model is downloaded.",
                    e
                )
            )
        } finally {
            translator.close()
        }
    }

    fun clearCache() = cache.clear()
}
