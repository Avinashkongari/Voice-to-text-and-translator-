package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.example.domain.logic.FormattedOcrResult
import com.example.domain.logic.OcrResultFormatter
import com.example.domain.logic.OcrTextBlock
import com.example.domain.model.OcrScriptFamily
import com.example.domain.model.TranslationLanguage
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * Multi-script Google ML Kit Text Recognition engine supporting Latin, Devanagari (Hindi),
 * Chinese, Japanese, Korean, and dual-script Auto mode (Latin + Devanagari for Hinglish screens).
 */
class OcrEngine {

    private val latinRecognizer: TextRecognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }
    private val devanagariRecognizer: TextRecognizer by lazy {
        TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
    }
    private val chineseRecognizer: TextRecognizer by lazy {
        TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
    }
    private val japaneseRecognizer: TextRecognizer by lazy {
        TextRecognition.getClient(JapaneseTextRecognizerOptions.Builder().build())
    }
    private val koreanRecognizer: TextRecognizer by lazy {
        TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build())
    }

    suspend fun recognizeBitmap(
        bitmap: Bitmap,
        sourceLanguage: TranslationLanguage
    ): Result<FormattedOcrResult> = withContext(Dispatchers.Default) {
        try {
            if (isBitmapUniformOrProtected(bitmap)) {
                return@withContext Result.failure(
                    IllegalStateException("Protected or blank screen content cannot be captured.")
                )
            }
            val image = InputImage.fromBitmap(bitmap, 0)
            recognizeInputImage(image, sourceLanguage)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun recognizeUri(
        context: Context,
        uri: Uri,
        sourceLanguage: TranslationLanguage
    ): Result<FormattedOcrResult> = withContext(Dispatchers.IO) {
        try {
            val image = InputImage.fromFilePath(context, uri)
            recognizeInputImage(image, sourceLanguage)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun recognizeInputImage(
        image: InputImage,
        sourceLanguage: TranslationLanguage
    ): Result<FormattedOcrResult> {
        return try {
            val extractedBlocks = mutableListOf<OcrTextBlock>()
            when (sourceLanguage.ocrScript) {
                OcrScriptFamily.LATIN -> {
                    extractedBlocks += toBlocks(latinRecognizer.process(image).await())
                }
                OcrScriptFamily.DEVANAGARI -> {
                    extractedBlocks += toBlocks(devanagariRecognizer.process(image).await())
                }
                OcrScriptFamily.CHINESE -> {
                    extractedBlocks += toBlocks(chineseRecognizer.process(image).await())
                }
                OcrScriptFamily.JAPANESE -> {
                    extractedBlocks += toBlocks(japaneseRecognizer.process(image).await())
                }
                OcrScriptFamily.KOREAN -> {
                    extractedBlocks += toBlocks(koreanRecognizer.process(image).await())
                }
                OcrScriptFamily.AUTO_MULTI -> {
                    // Run Latin first; also run Devanagari to capture Hindi + English mixed screens
                    val latinResult = latinRecognizer.process(image).await()
                    extractedBlocks += toBlocks(latinResult)
                    val devanagariResult = devanagariRecognizer.process(image).await()
                    val devBlocks = toBlocks(devanagariResult).filter { block ->
                        block.text.any { ch -> ch in '\u0900'..'\u097F' }
                    }
                    extractedBlocks += devBlocks
                }
            }

            val formatted = OcrResultFormatter.formatBlocks(extractedBlocks)
            if (formatted.isEmpty) {
                Result.failure(IllegalStateException("No readable text detected on screen."))
            } else {
                Result.success(formatted)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun toBlocks(mlKitText: Text): List<OcrTextBlock> {
        return mlKitText.textBlocks.map { block ->
            val rect = block.boundingBox
            OcrTextBlock(
                text = block.text,
                lines = block.lines.map { it.text },
                top = rect?.top ?: 0,
                left = rect?.left ?: 0
            )
        }
    }

    private fun isBitmapUniformOrProtected(bitmap: Bitmap): Boolean {
        val width = bitmap.width
        val height = bitmap.height
        if (width <= 0 || height <= 0) return true
        val samples = IntArray(16)
        var idx = 0
        for (ry in 1..4) {
            for (rx in 1..4) {
                val x = ((width * rx) / 5).coerceIn(0, width - 1)
                val y = ((height * ry) / 5).coerceIn(0, height - 1)
                samples[idx++] = bitmap.getPixel(x, y)
            }
        }
        return OcrResultFormatter.isLikelyBlankOrProtectedFrame(samples)
    }

    fun close() {
        runCatching { latinRecognizer.close() }
        runCatching { devanagariRecognizer.close() }
        runCatching { chineseRecognizer.close() }
        runCatching { japaneseRecognizer.close() }
        runCatching { koreanRecognizer.close() }
    }
}
