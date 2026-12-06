package com.example.dramaautoswipe.core

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class SpeedProfile(val label: String, val minDurationMs: Long, val maxDurationMs: Long) {
    TURBO("快速", 45L, 78L),
    FAST("偏快", 95L, 140L),
    NATURAL("自然（推荐）", 145L, 210L),
    RELAXED("偏慢", 210L, 290L)
}

enum class SwipeDistance(
    val label: String,
    val portraitMin: Float,
    val portraitMax: Float,
    val landscapeMin: Float,
    val landscapeMax: Float
) {
    SHORT("短", 0.065f, 0.095f, 0.095f, 0.140f),
    MEDIUM("中", 0.11f, 0.16f, 0.15f, 0.22f),
    LONG("长", 0.20f, 0.28f, 0.26f, 0.36f)
}

data class AutoSwipeSettings(
    val minDelayMs: Int = 450,
    val maxDelayMs: Int = 1150,
    val speedProfile: SpeedProfile = SpeedProfile.NATURAL,
    val swipeDistance: SwipeDistance = SwipeDistance.MEDIUM
)

data class LogEntry(
    val id: Long,
    val timeText: String,
    val message: String,
    val isHighlight: Boolean = false
)

data class RuntimeUiState(
    val isAccessibilityConnected: Boolean = false,
    val isMonitoringActive: Boolean = false,
    val swipeCount: Int = 0,
    val lastDetectedHint: String = "尚未检测到广告",
    val settings: AutoSwipeSettings = AutoSwipeSettings(),
    val profiles: List<SwipeProfile> = listOf(SwipeProfile.createDefault()),
    val activeProfileId: String = SwipeProfile.DEFAULT_ID,
    val logs: List<LogEntry> = emptyList()
) {
    val activeProfile: SwipeProfile
        get() = profiles.firstOrNull { it.id == activeProfileId }
            ?: profiles.firstOrNull()
            ?: SwipeProfile.createDefault()
}

object AutoSwipeStore {
    private const val PREFS_NAME = "drama_auto_swipe_prefs"
    private const val KEY_MIN_DELAY = "min_delay_ms"
    private const val KEY_MAX_DELAY = "max_delay_ms"
    private const val KEY_SPEED_PROFILE = "speed_profile"
    private const val KEY_SWIPE_DISTANCE = "swipe_distance"
    private const val KEY_REQUIRE_AD = "require_ad_marker"
    private const val KEY_CUSTOM_KEYWORDS = "custom_keywords"
    private const val KEY_PROFILES_JSON = "swipe_profiles_json"
    private const val KEY_ACTIVE_PROFILE_ID = "active_swipe_profile_id"

    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
    private var logSequence = 0L
    private var prefs: SharedPreferences? = null

    private val _state = MutableStateFlow(RuntimeUiState())
    val state: StateFlow<RuntimeUiState> = _state.asStateFlow()

    fun init(context: Context) {
        if (prefs != null) return
        val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = sp
        val speedName = sp.getString(KEY_SPEED_PROFILE, SpeedProfile.NATURAL.name)
        val speed = SpeedProfile.entries.firstOrNull { it.name == speedName } ?: SpeedProfile.NATURAL
        val distName = sp.getString(KEY_SWIPE_DISTANCE, SwipeDistance.MEDIUM.name)
        val dist = SwipeDistance.entries.firstOrNull { it.name == distName } ?: SwipeDistance.MEDIUM
        val minD = sp.getInt(KEY_MIN_DELAY, 450).coerceIn(0, 2500)
        val maxD = sp.getInt(KEY_MAX_DELAY, 1150).coerceIn(minD, 3500)
        val loadedSettings = AutoSwipeSettings(
            minDelayMs = minD,
            maxDelayMs = maxD,
            speedProfile = speed,
            swipeDistance = dist
        )

        val storedProfiles = SwipeProfile.fromJsonList(sp.getString(KEY_PROFILES_JSON, null))
        val profiles = if (storedProfiles.isEmpty()) {
            // Migrate any legacy keyword / ad-marker preference into the built-in default profile.
            val legacyKeywords = sp.getString(KEY_CUSTOM_KEYWORDS, "上滑继续观看") ?: "上滑继续观看"
            val legacyRequireAd = sp.getBoolean(KEY_REQUIRE_AD, true)
            val initial = listOf(
                SwipeProfile.createDefault(
                    triggerKeywords = legacyKeywords,
                    requireAdMarker = legacyRequireAd
                )
            )
            sp.edit().putString(KEY_PROFILES_JSON, SwipeProfile.toJsonList(initial)).apply()
            initial
        } else {
            ensureDefaultPresent(storedProfiles)
        }

        val savedActiveId = sp.getString(KEY_ACTIVE_PROFILE_ID, SwipeProfile.DEFAULT_ID)
        val activeId = profiles.firstOrNull { it.id == savedActiveId }?.id ?: profiles.first().id

        _state.update {
            it.copy(
                settings = loadedSettings,
                profiles = profiles,
                activeProfileId = activeId
            )
        }
    }

    private fun ensureDefaultPresent(list: List<SwipeProfile>): List<SwipeProfile> {
        return if (list.any { it.id == SwipeProfile.DEFAULT_ID }) {
            list
        } else {
            listOf(SwipeProfile.createDefault()) + list
        }
    }

    fun updateSettings(transform: (AutoSwipeSettings) -> AutoSwipeSettings) {
        val updated = transform(_state.value.settings).let { s ->
            val minD = s.minDelayMs.coerceIn(0, 2500)
            val maxD = s.maxDelayMs.coerceIn(0, 3500)
            val safeMin = minOf(minD, maxD)
            val safeMax = maxOf(minD, maxD)
            s.copy(minDelayMs = safeMin, maxDelayMs = safeMax)
        }
        _state.update { it.copy(settings = updated) }
        prefs?.edit()?.apply {
            putInt(KEY_MIN_DELAY, updated.minDelayMs)
            putInt(KEY_MAX_DELAY, updated.maxDelayMs)
            putString(KEY_SPEED_PROFILE, updated.speedProfile.name)
            putString(KEY_SWIPE_DISTANCE, updated.swipeDistance.name)
            apply()
        }
    }

    fun selectProfile(id: String) {
        val target = _state.value.profiles.firstOrNull { it.id == id } ?: return
        _state.update { it.copy(activeProfileId = target.id) }
        prefs?.edit()?.putString(KEY_ACTIVE_PROFILE_ID, target.id)?.apply()
        addLog("已切换识别方案：${target.name}")
    }

    fun saveProfile(profile: SwipeProfile) {
        val cleaned = profile.copy(
            name = profile.name.trim().ifEmpty { "自定义方案" },
            portraitRegion = profile.portraitRegion?.sanitized(),
            landscapeRegion = profile.landscapeRegion?.sanitized()
        )
        val currentList = _state.value.profiles
        val idx = currentList.indexOfFirst { it.id == cleaned.id }
        val updatedList = if (idx >= 0) {
            currentList.toMutableList().apply { set(idx, cleaned) }
        } else {
            currentList + cleaned
        }
        _state.update {
            it.copy(
                profiles = updatedList,
                activeProfileId = cleaned.id
            )
        }
        persistProfiles(updatedList, cleaned.id)
        addLog("已保存并启用方案：${cleaned.name}")
    }

    fun deleteProfile(id: String) {
        val currentList = _state.value.profiles
        val target = currentList.firstOrNull { it.id == id } ?: return
        if (target.isBuiltIn) return
        val updatedList = currentList.filterNot { it.id == id }.ifEmpty {
            listOf(SwipeProfile.createDefault())
        }
        val nextActiveId = if (_state.value.activeProfileId == id) {
            updatedList.first().id
        } else {
            _state.value.activeProfileId
        }
        _state.update {
            it.copy(
                profiles = updatedList,
                activeProfileId = nextActiveId
            )
        }
        persistProfiles(updatedList, nextActiveId)
        addLog("已删除方案：${target.name}")
    }

    private fun persistProfiles(profiles: List<SwipeProfile>, activeId: String) {
        prefs?.edit()?.apply {
            putString(KEY_PROFILES_JSON, SwipeProfile.toJsonList(profiles))
            putString(KEY_ACTIVE_PROFILE_ID, activeId)
            apply()
        }
    }

    fun setAccessibilityConnected(connected: Boolean) {
        _state.update { current ->
            current.copy(
                isAccessibilityConnected = connected,
                isMonitoringActive = if (!connected) false else current.isMonitoringActive
            )
        }
    }

    fun setMonitoringActive(active: Boolean) {
        _state.update { it.copy(isMonitoringActive = active) }
    }

    fun recordSwipe(hint: String) {
        _state.update {
            it.copy(
                swipeCount = it.swipeCount + 1,
                lastDetectedHint = hint
            )
        }
    }

    fun updateLastHint(hint: String) {
        _state.update { it.copy(lastDetectedHint = hint) }
    }

    fun addLog(message: String, isHighlight: Boolean = false) {
        val entry = LogEntry(
            id = ++logSequence,
            timeText = timeFormat.format(Date()),
            message = message,
            isHighlight = isHighlight
        )
        _state.update { current ->
            current.copy(logs = (listOf(entry) + current.logs).take(40))
        }
    }

    fun resetSession() {
        _state.update {
            it.copy(
                isMonitoringActive = false,
                lastDetectedHint = "已停止自动翻页"
            )
        }
    }
}
