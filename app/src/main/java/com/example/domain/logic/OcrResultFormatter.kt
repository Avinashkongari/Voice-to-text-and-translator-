package com.example.domain.logic

import java.util.LinkedHashMap

data class OcrTextBlock(
    val text: String,
    val lines: List<String>,
    val top: Int,
    val left: Int
)

data class FormattedOcrResult(
    val combinedText: String,
    val blocks: List<OcrTextBlock>,
    val lineCount: Int,
    val isEmpty: Boolean
)

/**
 * Spatial OCR block/line formatter that orders detected text blocks in natural reading order
 * (top-to-bottom, left-to-right), strips empty/noise artifacts, and deduplicates overlapping lines
 * when multi-script OCR passes (e.g., Latin + Devanagari) are merged.
 */
object OcrResultFormatter {

    private const val ROW_TOLERANCE_PX = 28

    fun formatBlocks(blocks: List<OcrTextBlock>): FormattedOcrResult {
        val cleaned = blocks
            .map { block ->
                val validLines = block.lines
                    .map { it.trim().replace(Regex("\\s+"), " ") }
                    .filter { it.isNotBlank() }
                block.copy(
                    text = validLines.joinToString("\n"),
                    lines = validLines
                )
            }
            .filter { it.lines.isNotEmpty() }

        if (cleaned.isEmpty()) {
            return FormattedOcrResult(
                combinedText = "",
                blocks = emptyList(),
                lineCount = 0,
                isEmpty = true
            )
        }

        val sorted = cleaned.sortedWith { a, b ->
            val verticalDelta = kotlin.math.abs(a.top - b.top)
            if (verticalDelta <= ROW_TOLERANCE_PX) {
                a.left.compareTo(b.left)
            } else {
                a.top.compareTo(b.top)
            }
        }

        val deduplicatedBlocks = mutableListOf<OcrTextBlock>()
        val seenNormalized = mutableSetOf<String>()
        for (block in sorted) {
            val uniqueLines = block.lines.filter { line ->
                val key = line.lowercase().replace(Regex("\\s+"), " ").trim()
                seenNormalized.add(key)
            }
            if (uniqueLines.isNotEmpty()) {
                deduplicatedBlocks.add(
                    block.copy(
                        text = uniqueLines.joinToString("\n"),
                        lines = uniqueLines
                    )
                )
            }
        }

        val combined = deduplicatedBlocks.joinToString("\n\n") { it.text }.trim()
        val lineCount = deduplicatedBlocks.sumOf { it.lines.size }
        return FormattedOcrResult(
            combinedText = combined,
            blocks = deduplicatedBlocks,
            lineCount = lineCount,
            isEmpty = combined.isBlank()
        )
    }

    /**
     * Heuristic check to detect completely uniform/black frames returned when Android protects
     * FLAG_SECURE windows during MediaProjection capture.
     */
    fun isLikelyBlankOrProtectedFrame(samplePixels: IntArray): Boolean {
        if (samplePixels.isEmpty()) return true
        val first = samplePixels[0]
        return samplePixels.all { it == first }
    }
}

/**
 * Thread-safe bounded LRU cache for repeated ML Kit translations so identical screen snippets
 * return instantaneously without redundant inference.
 */
class TranslationCache(private val maxEntries: Int = 150) {

    private val map = object : LinkedHashMap<String, String>(maxEntries, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean {
            return size > maxEntries
        }
    }

    @Synchronized
    fun get(sourceCode: String, targetCode: String, text: String): String? {
        return map[cacheKey(sourceCode, targetCode, text)]
    }

    @Synchronized
    fun put(sourceCode: String, targetCode: String, text: String, translated: String) {
        map[cacheKey(sourceCode, targetCode, text)] = translated
    }

    @Synchronized
    fun clear() {
        map.clear()
    }

    @Synchronized
    fun size(): Int = map.size

    private fun cacheKey(sourceCode: String, targetCode: String, text: String): String =
        "$sourceCode->$targetCode::${text.trim()}"
}
