package com.example.dramaautoswipe.core

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Resolution-independent crop region normalized to [0f, 1f] of screen/image width & height.
 */
data class NormalizedRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    fun sanitized(): NormalizedRect {
        val l = left.coerceIn(0f, 1f - MIN_SPAN)
        val t = top.coerceIn(0f, 1f - MIN_SPAN)
        val r = right.coerceIn(l + MIN_SPAN, 1f)
        val b = bottom.coerceIn(t + MIN_SPAN, 1f)
        return NormalizedRect(l, t, r, b)
    }

    fun formatPercentLabel(): String {
        val s = sanitized()
        val x1 = (s.left * 100).toInt()
        val x2 = (s.right * 100).toInt()
        val y1 = (s.top * 100).toInt()
        val y2 = (s.bottom * 100).toInt()
        return "X: $x1%~${x2}%  Y: $y1%~${y2}%"
    }

    fun toJson(): JSONObject = JSONObject().apply {
        val s = sanitized()
        put("left", s.left.toDouble())
        put("top", s.top.toDouble())
        put("right", s.right.toDouble())
        put("bottom", s.bottom.toDouble())
    }

    companion object {
        private const val MIN_SPAN = 0.05f

        val DEFAULT_PORTRAIT = NormalizedRect(0.05f, 0.78f, 0.95f, 1.00f)
        val DEFAULT_LANDSCAPE = NormalizedRect(0.58f, 0.03f, 0.95f, 0.21f)

        fun fromJson(obj: JSONObject?): NormalizedRect? {
            if (obj == null) return null
            if (!obj.has("left") || !obj.has("top") || !obj.has("right") || !obj.has("bottom")) {
                return null
            }
            return NormalizedRect(
                left = obj.optDouble("left", 0.0).toFloat(),
                top = obj.optDouble("top", 0.0).toFloat(),
                right = obj.optDouble("right", 1.0).toFloat(),
                bottom = obj.optDouble("bottom", 1.0).toFloat()
            ).sanitized()
        }
    }
}

data class SwipeProfile(
    val id: String,
    val name: String,
    val isBuiltIn: Boolean = false,
    val triggerKeywords: String = "上滑继续观看",
    val requireAdMarker: Boolean = true,
    val adAnchorKeywords: String = DEFAULT_AD_ANCHORS,
    val portraitRegion: NormalizedRect? = null,
    val landscapeRegion: NormalizedRect? = null
) {
    fun parsedTriggerKeywords(): List<String> = parseCommaList(triggerKeywords, listOf("上滑继续观看"))

    fun parsedAdAnchors(): List<String> = parseCommaList(adAnchorKeywords, listOf("广告"))

    fun effectivePortraitRegion(): NormalizedRect = (portraitRegion ?: NormalizedRect.DEFAULT_PORTRAIT).sanitized()

    fun effectiveLandscapeRegion(): NormalizedRect = (landscapeRegion ?: NormalizedRect.DEFAULT_LANDSCAPE).sanitized()

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("isBuiltIn", isBuiltIn)
        put("triggerKeywords", triggerKeywords)
        put("requireAdMarker", requireAdMarker)
        put("adAnchorKeywords", adAnchorKeywords)
        portraitRegion?.let { put("portraitRegion", it.toJson()) }
        landscapeRegion?.let { put("landscapeRegion", it.toJson()) }
    }

    companion object {
        const val DEFAULT_ID = "default_tomato"
        const val DEFAULT_AD_ANCHORS = "广告, 查看详情, 进入直播, 免费领取"

        fun createDefault(
            triggerKeywords: String = "上滑继续观看",
            requireAdMarker: Boolean = true
        ): SwipeProfile = SwipeProfile(
            id = DEFAULT_ID,
            name = "默认方案",
            isBuiltIn = true,
            triggerKeywords = triggerKeywords,
            requireAdMarker = requireAdMarker,
            adAnchorKeywords = DEFAULT_AD_ANCHORS,
            portraitRegion = null,
            landscapeRegion = null
        )

        fun createBlank(name: String = "自定义平台"): SwipeProfile = SwipeProfile(
            id = "custom_${UUID.randomUUID().toString().take(8)}",
            name = name,
            isBuiltIn = false,
            triggerKeywords = "上滑继续观看",
            requireAdMarker = true,
            adAnchorKeywords = DEFAULT_AD_ANCHORS,
            portraitRegion = null,
            landscapeRegion = null
        )

        fun fromJson(obj: JSONObject?): SwipeProfile? {
            if (obj == null) return null
            val id = obj.optString("id").trim()
            val name = obj.optString("name").trim()
            if (id.isEmpty() || name.isEmpty()) return null
            return SwipeProfile(
                id = id,
                name = name,
                isBuiltIn = obj.optBoolean("isBuiltIn", false),
                triggerKeywords = obj.optString("triggerKeywords", "上滑继续观看"),
                requireAdMarker = obj.optBoolean("requireAdMarker", true),
                adAnchorKeywords = obj.optString("adAnchorKeywords", DEFAULT_AD_ANCHORS),
                portraitRegion = NormalizedRect.fromJson(obj.optJSONObject("portraitRegion")),
                landscapeRegion = NormalizedRect.fromJson(obj.optJSONObject("landscapeRegion"))
            )
        }

        fun toJsonList(profiles: List<SwipeProfile>): String {
            val array = JSONArray()
            profiles.forEach { array.put(it.toJson()) }
            return array.toString()
        }

        fun fromJsonList(raw: String?): List<SwipeProfile> {
            if (raw.isNullOrBlank()) return emptyList()
            return try {
                val array = JSONArray(raw)
                val list = ArrayList<SwipeProfile>(array.length())
                for (i in 0 until array.length()) {
                    fromJson(array.optJSONObject(i))?.let { list.add(it) }
                }
                list
            } catch (_: Throwable) {
                emptyList()
            }
        }

        private fun parseCommaList(raw: String, fallback: List<String>): List<String> =
            raw.split(",", "，", "\n", ";", "；")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .ifEmpty { fallback }
    }
}
