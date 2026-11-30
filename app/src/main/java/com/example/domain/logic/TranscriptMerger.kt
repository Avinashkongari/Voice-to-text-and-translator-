package com.example.domain.logic

/**
 * Pure Kotlin speech transcript merger and deduplicator.
 *
 * Designed for continuous chunked speech recognition where Android SpeechRecognizer restarts
 * automatically across silences or chunk boundaries:
 * - Never overwrites previously captured text.
 * - Eliminates exact duplicate segments, case/punctuation normalized repeats, and overlapping
 *   suffix/prefix words produced across chunk restarts.
 * - Preserves original Hindi (Devanagari), English, and Hinglish technical terms intact.
 */
object TranscriptMerger {

    data class MergeResult(
        val mergedText: String,
        val appendedDelta: String,
        val wasDuplicate: Boolean
    )

    fun merge(existingText: String, incomingSegment: String): MergeResult {
        val cleanedIncoming = normalizeSpacing(incomingSegment)
        if (cleanedIncoming.isEmpty()) {
            return MergeResult(existingText, "", wasDuplicate = true)
        }

        val cleanedExisting = existingText.trimEnd()
        if (cleanedExisting.isEmpty()) {
            return MergeResult(cleanedIncoming, cleanedIncoming, wasDuplicate = false)
        }

        // Check if incoming is an exact or normalized duplicate of the trailing window
        val existingWords = splitWords(cleanedExisting)
        val incomingWords = splitWords(cleanedIncoming)

        if (incomingWords.isEmpty()) {
            return MergeResult(cleanedExisting, "", wasDuplicate = true)
        }

        // 1. Exact suffix duplicate check (e.g., Android recognizer re-emits last sentence on restart)
        if (incomingWords.size <= existingWords.size) {
            val tailSlice = existingWords.subList(existingWords.size - incomingWords.size, existingWords.size)
            if (wordsEquivalent(tailSlice, incomingWords)) {
                return MergeResult(cleanedExisting, "", wasDuplicate = true)
            }
        }

        // 2. Check if incoming segment is completely contained at the very end of existing text
        val normalizedTail = normalizeForComparison(
            existingWords.takeLast((incomingWords.size + 4).coerceAtMost(existingWords.size)).joinToString(" ")
        )
        val normalizedIncoming = normalizeForComparison(cleanedIncoming)
        if (normalizedIncoming.isNotEmpty() && normalizedTail.endsWith(normalizedIncoming)) {
            return MergeResult(cleanedExisting, "", wasDuplicate = true)
        }

        // 3. Sliding overlap check: find longest suffix of existingWords matching prefix of incomingWords
        val maxOverlap = minOf(existingWords.size, incomingWords.size, 12)
        var overlapCount = 0
        for (k in maxOverlap downTo 1) {
            val existingSuffix = existingWords.subList(existingWords.size - k, existingWords.size)
            val incomingPrefix = incomingWords.subList(0, k)
            if (wordsEquivalent(existingSuffix, incomingPrefix)) {
                overlapCount = k
                break
            }
        }

        val deltaWords = if (overlapCount > 0) {
            incomingWords.drop(overlapCount)
        } else {
            incomingWords
        }

        if (deltaWords.isEmpty()) {
            return MergeResult(cleanedExisting, "", wasDuplicate = true)
        }

        val deltaText = deltaWords.joinToString(" ")
        val separator = if (cleanedExisting.endsWith("\n")) "" else " "
        return MergeResult(
            mergedText = "$cleanedExisting$separator$deltaText",
            appendedDelta = deltaText,
            wasDuplicate = false
        )
    }

    fun countWords(text: String): Int {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return 0
        return trimmed.split(Regex("\\s+")).count { it.isNotBlank() }
    }

    fun countChars(text: String): Int = text.length

    fun formatDuration(totalSeconds: Long): String {
        val safe = totalSeconds.coerceAtLeast(0L)
        val hours = safe / 3600
        val minutes = (safe % 3600) / 60
        val seconds = safe % 60
        return if (hours > 0) {
            String.format("%02d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format("%02d:%02d", minutes, seconds)
        }
    }

    fun normalizeSpacing(input: String): String =
        input.trim().replace(Regex("[ \\t\\u00A0]+"), " ")

    private fun splitWords(text: String): List<String> =
        text.trim().split(Regex("\\s+")).filter { it.isNotBlank() }

    private fun wordsEquivalent(a: List<String>, b: List<String>): Boolean {
        if (a.size != b.size) return false
        for (i in a.indices) {
            if (normalizeForComparison(a[i]) != normalizeForComparison(b[i])) {
                return false
            }
        }
        return true
    }

    private fun normalizeForComparison(text: String): String =
        text.lowercase()
            .replace(Regex("[^\\p{L}\\p{N}\\s]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
}
