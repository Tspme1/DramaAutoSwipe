package com.example.dramaautoswipe.core

import kotlin.math.ceil

sealed interface DetectionResult {
    data object None : DetectionResult
    data class CountingDown(val matchedText: String) : DetectionResult
    data class ReadyToSwipe(val matchedText: String, val hasAdMarker: Boolean) : DetectionResult
}

object AdCountdownDetector {

    private val countdownRegex = Regex(
        pattern = """(\d+\s*[sS秒]\s*后?.*(上滑|滑动|观看|继续|跳过))|(后可继续上滑)|(倒计时结束后即可滑动)"""
    )

    private val inlineCountdownRegex = Regex(
        pattern = """(\d+\s*[sS秒])|(后可继续)|(倒计时)"""
    )

    private val remainingSecondsRegex = Regex("""(\d+)\s*[sS秒]""")

    fun parseRemainingSeconds(text: String): Int? {
        val match = remainingSecondsRegex.find(text) ?: return null
        return match.groupValues.getOrNull(1)?.toIntOrNull()
    }

    fun evaluate(
        visibleTexts: List<String>,
        triggerKeywords: List<String>,
        requireAdMarker: Boolean,
        allowOcrFuzzy: Boolean = false,
        adAnchorKeywords: List<String> = listOf("广告")
    ): DetectionResult {
        if (visibleTexts.isEmpty()) return DetectionResult.None

        val normalized = visibleTexts
            .map { it.trim().replace(Regex("\\s+"), " ") }
            .filter { it.isNotEmpty() }

        if (normalized.isEmpty()) return DetectionResult.None

        val effectiveAnchors = adAnchorKeywords
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .ifEmpty { listOf("广告") }

        val hasAdMarker = normalized.any { text ->
            text.length <= 16 && (
                text == "广告" ||
                    text.startsWith("广告") ||
                    text.contains("·广告") ||
                    text.contains("广告 |") ||
                    effectiveAnchors.any { anchor -> text.contains(anchor, ignoreCase = true) }
                )
        }

        // 1. If any visible text explicitly shows countdown is still running, never swipe yet.
        val countdownText = normalized.firstOrNull { text ->
            text.length <= 36 && countdownRegex.containsMatchIn(text)
        }
        if (countdownText != null) {
            return DetectionResult.CountingDown(countdownText)
        }

        // 2. Check exact trigger keywords first, then generalized character-coverage fuzzy matching for OCR.
        val effectiveKeywords = triggerKeywords.filter { it.isNotBlank() }.ifEmpty { listOf("上滑继续观看") }

        val matchedReadyText = normalized.firstOrNull { text ->
            if (text.length > 32 || inlineCountdownRegex.containsMatchIn(text)) return@firstOrNull false
            if (effectiveKeywords.any { kw -> text.contains(kw, ignoreCase = true) }) {
                return@firstOrNull true
            }
            if (allowOcrFuzzy) {
                val fuzzyHit = effectiveKeywords.any { kw ->
                    val distinctChars = kw.trim().toSet()
                    if (distinctChars.size < 4) return@any false
                    val needed = ceil(distinctChars.size * 0.70).toInt().coerceAtLeast(3)
                    val matchedCount = distinctChars.count { ch -> text.indexOf(ch) >= 0 }
                    matchedCount >= needed
                }
                if (fuzzyHit || text.contains("观看剧集") || text.contains("观看短剧")) {
                    return@firstOrNull true
                }
            }
            false
        } ?: return DetectionResult.None

        if (requireAdMarker && !hasAdMarker) {
            return DetectionResult.None
        }

        return DetectionResult.ReadyToSwipe(
            matchedText = matchedReadyText,
            hasAdMarker = hasAdMarker
        )
    }
}
