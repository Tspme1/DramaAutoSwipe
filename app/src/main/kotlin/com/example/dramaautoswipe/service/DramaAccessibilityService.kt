package com.example.dramaautoswipe.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.DisplayMetrics
import android.util.Log
import android.view.Display
import android.view.Surface
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.dramaautoswipe.core.AdCountdownDetector
import com.example.dramaautoswipe.core.AutoSwipeStore
import com.example.dramaautoswipe.core.DetectionResult
import com.example.dramaautoswipe.core.HumanSwipeGenerator
import com.example.dramaautoswipe.core.ScreenOcrHelper
import com.example.dramaautoswipe.core.SwipeProfile
import java.util.concurrent.Executors
import kotlin.random.Random

class DramaAccessibilityService : AccessibilityService() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val screenshotExecutor = Executors.newSingleThreadExecutor()
    private var lastScanUptimeMs = 0L
    private var lastOcrUptimeMs = 0L
    private var ocrInFlight = false
    private var cooldownUntilUptimeMs = 0L
    private var lastCountdownLogUptimeMs = 0L
    private var pendingSwipeRunnable: Runnable? = null
    private var pendingOcrRunnable: Runnable? = null

    private val pollingRunnable = object : Runnable {
        override fun run() {
            if (AutoSwipeStore.state.value.isMonitoringActive) {
                if (isScreenInteractive()) {
                    scanCurrentScreen(force = false)
                }
                mainHandler.postDelayed(this, POLL_INTERVAL_MS)
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        AutoSwipeStore.init(applicationContext)
        AutoSwipeStore.setAccessibilityConnected(true)
        if (AutoSwipeStore.state.value.isMonitoringActive) {
            applyActiveEventConfig()
            ScreenOcrHelper.warmupAsync(applicationContext)
            startPollingLoop()
        } else {
            applyIdleEventConfig()
            AutoSwipeStore.addLog("无障碍权限已就绪，点击「开始看剧」后才会开始识别")
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (!AutoSwipeStore.state.value.isMonitoringActive) return
        val pkg = event?.packageName?.toString()
        if (pkg == applicationContext.packageName) return
        if (!isScreenInteractive()) return

        val now = SystemClock.uptimeMillis()
        if (now - lastScanUptimeMs < EVENT_THROTTLE_MS) return
        scanCurrentScreen(force = false)
    }

    override fun onInterrupt() {
        cancelPendingSwipe()
        cancelPendingOcr()
    }

    override fun onDestroy() {
        stopPollingLoop()
        cancelPendingSwipe()
        cancelPendingOcr()
        screenshotExecutor.shutdownNow()
        if (instance === this) {
            instance = null
        }
        AutoSwipeStore.setAccessibilityConnected(false)
        super.onDestroy()
    }

    fun startMonitoring() {
        applyActiveEventConfig()
        AutoSwipeStore.setMonitoringActive(true)
        cooldownUntilUptimeMs = 0L
        ocrInFlight = false
        cancelPendingOcr()
        ScreenOcrHelper.warmupAsync(applicationContext)
        val activeName = AutoSwipeStore.state.value.activeProfile.name
        AutoSwipeStore.addLog("已开启自动翻页（方案：$activeName · PP-OCRv6）", isHighlight = true)
        startPollingLoop()
    }

    fun stopMonitoring(logMessage: String? = "已关闭自动翻页") {
        stopPollingLoop()
        cancelPendingSwipe()
        cancelPendingOcr()
        ocrInFlight = false
        applyIdleEventConfig()
        AutoSwipeStore.resetSession()
        if (!logMessage.isNullOrEmpty()) {
            AutoSwipeStore.addLog(logMessage)
        }
    }

    private fun applyActiveEventConfig() {
        try {
            val info = serviceInfo ?: AccessibilityServiceInfo()
            info.eventTypes = AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED or
                AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
                AccessibilityEvent.TYPE_VIEW_SCROLLED
            info.feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
            info.flags = AccessibilityServiceInfo.DEFAULT or
                AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
                AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or
                AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
            info.notificationTimeout = 16L
            serviceInfo = info
        } catch (_: Throwable) {
            // Ignore if service is not bound
        }
    }

    private fun applyIdleEventConfig() {
        try {
            val info = serviceInfo ?: AccessibilityServiceInfo()
            info.eventTypes = 0
            info.feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
            info.flags = 0
            info.notificationTimeout = 1000L
            serviceInfo = info
        } catch (_: Throwable) {
            // Ignore if service is not bound
        }
    }

    private fun startPollingLoop() {
        mainHandler.removeCallbacks(pollingRunnable)
        mainHandler.postDelayed(pollingRunnable, POLL_INTERVAL_MS)
    }

    private fun stopPollingLoop() {
        mainHandler.removeCallbacks(pollingRunnable)
    }

    private fun cancelPendingSwipe() {
        pendingSwipeRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingSwipeRunnable = null
    }

    private fun cancelPendingOcr() {
        pendingOcrRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingOcrRunnable = null
    }

    private fun isScreenInteractive(): Boolean {
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
        return pm.isInteractive
    }

    private fun scanCurrentScreen(force: Boolean) {
        val state = AutoSwipeStore.state.value
        if (!state.isMonitoringActive) return

        val now = SystemClock.uptimeMillis()
        if (!force && now < cooldownUntilUptimeMs) return
        if (!force && pendingSwipeRunnable != null) return

        lastScanUptimeMs = now
        val profile = state.activeProfile
        val keywords = profile.parsedTriggerKeywords()
        val anchors = profile.parsedAdAnchors()

        // Fast path: native C++/Binder lookup via findAccessibilityNodeInfosByText (~2ms).
        if (tryFastNativeLookup(keywords, profile.requireAdMarker, anchors, now)) {
            return
        }

        // Fallback full tree scan (needed for contentDescription-only nodes like desc="广告" in custom-drawn views).
        val visibleTexts = collectVisibleTexts()

        val result = AdCountdownDetector.evaluate(
            visibleTexts = visibleTexts,
            triggerKeywords = keywords,
            requireAdMarker = profile.requireAdMarker,
            allowOcrFuzzy = false,
            adAnchorKeywords = anchors
        )

        when (result) {
            is DetectionResult.CountingDown -> {
                logCountdownThrottled(now, result.matchedText)
            }

            is DetectionResult.ReadyToSwipe -> {
                scheduleHumanSwipe(result.matchedText, fromOcr = false, profile = profile)
            }

            is DetectionResult.None -> {
                // Trigger OCR if ad anchor is disabled (pure-Canvas apps) OR ad anchor is present.
                val shouldRunOcr = !profile.requireAdMarker || hasAdHintForOcr(visibleTexts, anchors)
                if (shouldRunOcr) {
                    triggerOcrFallbackIfAllowed(now, profile, hadA11yAdHint = hasAdHintForOcr(visibleTexts, anchors))
                } else {
                    cancelPendingOcr()
                }
            }
        }
    }

    private fun tryFastNativeLookup(
        keywords: List<String>,
        requireAdMarker: Boolean,
        anchors: List<String>,
        now: Long
    ): Boolean {
        val root = rootInActiveWindow ?: return false
        if (root.packageName?.toString() == applicationContext.packageName) return false

        val candidateTexts = ArrayList<String>(4)
        for (kw in keywords) {
            val matches = try {
                root.findAccessibilityNodeInfosByText(kw)
            } catch (_: Throwable) {
                null
            } ?: continue
            for (node in matches) {
                if (!node.isVisibleToUser) continue
                val t = node.text?.toString()?.trim()
                if (!t.isNullOrEmpty()) candidateTexts.add(t)
            }
        }
        if (candidateTexts.isEmpty()) return false

        if (requireAdMarker) {
            val adNodes = try {
                root.findAccessibilityNodeInfosByText("广告")
            } catch (_: Throwable) {
                null
            }
            val hasAd = adNodes?.any { it.isVisibleToUser } == true
            if (hasAd) {
                candidateTexts.add("广告")
            } else {
                return false
            }
        }

        return when (val result = AdCountdownDetector.evaluate(
            visibleTexts = candidateTexts,
            triggerKeywords = keywords,
            requireAdMarker = requireAdMarker,
            allowOcrFuzzy = false,
            adAnchorKeywords = anchors
        )) {
            is DetectionResult.CountingDown -> {
                logCountdownThrottled(now, result.matchedText)
                true
            }
            is DetectionResult.ReadyToSwipe -> {
                scheduleHumanSwipe(result.matchedText, fromOcr = false, profile = AutoSwipeStore.state.value.activeProfile)
                true
            }
            is DetectionResult.None -> false
        }
    }

    private fun hasAdHintForOcr(visibleTexts: List<String>, anchors: List<String>): Boolean {
        return visibleTexts.any { raw ->
            val t = raw.trim()
            if (t.isEmpty() || t.length > 24) return@any false
            t == "广告" || t.startsWith("广告") || t.contains("·广告") || t.contains("广告 |") ||
                anchors.any { anchor -> t.contains(anchor, ignoreCase = true) }
        }
    }

    private fun triggerOcrFallbackIfAllowed(now: Long, profile: SwipeProfile, hadA11yAdHint: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        if (ocrInFlight) return
        if (pendingSwipeRunnable != null || now < cooldownUntilUptimeMs) return
        if (pendingOcrRunnable != null) return

        val elapsed = now - lastOcrUptimeMs
        if (elapsed < OCR_INTERVAL_MS) {
            scheduleExactOcrRetry(OCR_INTERVAL_MS - elapsed)
            return
        }

        ocrInFlight = true
        lastOcrUptimeMs = now

        try {
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                screenshotExecutor,
                object : TakeScreenshotCallback {
                    override fun onSuccess(screenshot: ScreenshotResult) {
                        val hardwareBuffer = screenshot.hardwareBuffer
                        val colorSpace = screenshot.colorSpace
                        val hwBitmap = try {
                            Bitmap.wrapHardwareBuffer(hardwareBuffer, colorSpace)
                        } catch (_: Throwable) {
                            null
                        } finally {
                            hardwareBuffer.close()
                        }

                        if (hwBitmap == null) {
                            ocrInFlight = false
                            return
                        }

                        val swBitmap = try {
                            hwBitmap.copy(Bitmap.Config.ARGB_8888, false)
                        } catch (_: Throwable) {
                            null
                        } finally {
                            hwBitmap.recycle()
                        }

                        if (swBitmap == null) {
                            ocrInFlight = false
                            return
                        }

                        val dm = getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
                        val displayRotation = dm?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0

                        ScreenOcrHelper.recognizeAdPromptRegion(
                            context = applicationContext,
                            fullBitmap = swBitmap,
                            displayRotation = displayRotation,
                            portraitRegion = profile.effectivePortraitRegion(),
                            landscapeRegion = profile.effectiveLandscapeRegion(),
                            onResult = { ocrLines ->
                                if (!swBitmap.isRecycled) swBitmap.recycle()
                                mainHandler.post {
                                    ocrInFlight = false
                                    handleOcrResult(ocrLines, hadA11yAdHint)
                                }
                            },
                            onError = {
                                if (!swBitmap.isRecycled) swBitmap.recycle()
                                mainHandler.post { ocrInFlight = false }
                            }
                        )
                    }

                    override fun onFailure(errorCode: Int) {
                        Log.w(TAG, "takeScreenshot failed: errorCode=$errorCode")
                        mainHandler.post {
                            ocrInFlight = false
                            scheduleExactOcrRetry(OCR_INTERVAL_MS)
                        }
                    }
                }
            )
        } catch (_: Throwable) {
            ocrInFlight = false
        }
    }

    private fun scheduleExactOcrRetry(delayMs: Long) {
        if (pendingOcrRunnable != null) return
        val safeDelay = delayMs.coerceAtLeast(30L)
        val runnable = Runnable {
            pendingOcrRunnable = null
            if (AutoSwipeStore.state.value.isMonitoringActive && isScreenInteractive()) {
                scanCurrentScreen(force = false)
            }
        }
        pendingOcrRunnable = runnable
        mainHandler.postDelayed(runnable, safeDelay)
    }

    private fun handleOcrResult(ocrLines: List<String>, hadA11yAdHint: Boolean) {
        val state = AutoSwipeStore.state.value
        if (!state.isMonitoringActive) return
        if (pendingSwipeRunnable != null || SystemClock.uptimeMillis() < cooldownUntilUptimeMs) return

        val profile = state.activeProfile
        if (ocrLines.isEmpty()) {
            if (!profile.requireAdMarker) {
                val now = SystemClock.uptimeMillis()
                scheduleExactOcrRetry((lastOcrUptimeMs + OCR_INTERVAL_MS - now).coerceAtLeast(80L))
            }
            return
        }

        val combined = if (hadA11yAdHint) ocrLines + "广告" else ocrLines
        when (val result = AdCountdownDetector.evaluate(
            visibleTexts = combined,
            triggerKeywords = profile.parsedTriggerKeywords(),
            requireAdMarker = profile.requireAdMarker,
            allowOcrFuzzy = true,
            adAnchorKeywords = profile.parsedAdAnchors()
        )) {
            is DetectionResult.CountingDown -> {
                val now = SystemClock.uptimeMillis()
                logCountdownThrottled(now, "[OCR] ${result.matchedText}")
                val sec = AdCountdownDetector.parseRemainingSeconds(result.matchedText)
                val targetDelayFromLast = when {
                    sec != null && sec >= 2 -> ((sec - 1) * 1000L + 120L).coerceAtLeast(OCR_INTERVAL_MS)
                    else -> OCR_INTERVAL_MS
                }
                val remaining = (lastOcrUptimeMs + targetDelayFromLast - now).coerceAtLeast(40L)
                scheduleExactOcrRetry(remaining)
            }

            is DetectionResult.ReadyToSwipe -> {
                cancelPendingOcr()
                scheduleHumanSwipe(result.matchedText, fromOcr = true, profile = profile)
            }

            is DetectionResult.None -> {
                val now = SystemClock.uptimeMillis()
                val remaining = (lastOcrUptimeMs + OCR_INTERVAL_MS - now).coerceAtLeast(40L)
                scheduleExactOcrRetry(remaining)
            }
        }
    }

    private fun logCountdownThrottled(now: Long, text: String) {
        if (now - lastCountdownLogUptimeMs > 2500L) {
            lastCountdownLogUptimeMs = now
            AutoSwipeStore.updateLastHint("倒计时中：$text")
            AutoSwipeStore.addLog("检测到广告倒计时：$text")
        }
    }

    private fun scheduleHumanSwipe(matchedText: String, fromOcr: Boolean, profile: SwipeProfile) {
        if (pendingSwipeRunnable != null) return
        cancelPendingOcr()
        val settings = AutoSwipeStore.state.value.settings
        val delayMs = HumanSwipeGenerator.generateReactionDelayMs(
            minDelayMs = settings.minDelayMs,
            maxDelayMs = settings.maxDelayMs
        )
        val tag = if (fromOcr) "[OCR] " else ""

        if (delayMs <= 0L) {
            AutoSwipeStore.addLog("${tag}识别到「$matchedText」，立即执行上滑", isHighlight = true)
            performHumanSwipe(matchedText)
            return
        }

        AutoSwipeStore.updateLastHint("已识别「$matchedText」，${delayMs}ms 后翻页")
        AutoSwipeStore.addLog("${tag}识别到「$matchedText」，模拟真人停顿 ${delayMs}ms 后上滑", isHighlight = true)

        val runnable = Runnable {
            pendingSwipeRunnable = null
            if (!AutoSwipeStore.state.value.isMonitoringActive) return@Runnable

            val verifyTexts = collectVisibleTexts()
            if (fromOcr) {
                if (profile.requireAdMarker && !hasAdHintForOcr(verifyTexts, profile.parsedAdAnchors())) {
                    AutoSwipeStore.addLog("复核发现广告已离开，取消本次自动滑动")
                    return@Runnable
                }
                performHumanSwipe(matchedText)
            } else {
                val verifyResult = AdCountdownDetector.evaluate(
                    visibleTexts = verifyTexts,
                    triggerKeywords = profile.parsedTriggerKeywords(),
                    requireAdMarker = profile.requireAdMarker,
                    allowOcrFuzzy = false,
                    adAnchorKeywords = profile.parsedAdAnchors()
                )
                if (verifyResult !is DetectionResult.ReadyToSwipe) {
                    AutoSwipeStore.addLog("复核发现页面已切换，取消本次自动滑动")
                    return@Runnable
                }
                performHumanSwipe(verifyResult.matchedText)
            }
        }
        pendingSwipeRunnable = runnable
        mainHandler.postDelayed(runnable, delayMs)
    }

    private fun performHumanSwipe(matchedText: String) {
        val (width, height) = getCurrentScreenSize()
        val settings = AutoSwipeStore.state.value.settings
        val plan = HumanSwipeGenerator.generatePlan(
            screenWidth = width,
            screenHeight = height,
            speedProfile = settings.speedProfile,
            swipeDistance = settings.swipeDistance
        )
        val gesture = HumanSwipeGenerator.buildGestureDescription(plan)
        val orientationLabel = if (plan.isLandscape) "横屏" else "竖屏"

        cooldownUntilUptimeMs = SystemClock.uptimeMillis() + Random.nextLong(2200L, 3000L)

        val dispatched = dispatchGesture(
            gesture,
            object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    AutoSwipeStore.recordSwipe("[$orientationLabel] 已翻页（$matchedText）")
                    AutoSwipeStore.addLog(
                        "[$orientationLabel ${width}x${height}] 已完成上滑（耗时 ${plan.totalDurationMs}ms）",
                        isHighlight = true
                    )
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    AutoSwipeStore.addLog("[$orientationLabel ${width}x${height}] 手势被中断，等待下次检测")
                    cooldownUntilUptimeMs = SystemClock.uptimeMillis() + 1000L
                }
            },
            null
        )

        if (!dispatched) {
            AutoSwipeStore.addLog("[$orientationLabel ${width}x${height}] 派发滑动手势失败")
            cooldownUntilUptimeMs = SystemClock.uptimeMillis() + 1000L
        }
    }

    private fun collectVisibleTexts(): List<String> {
        val result = ArrayList<String>(64)
        val visitedRoots = HashSet<Int>()

        try {
            val allWindows = windows
            if (allWindows != null && allWindows.isNotEmpty()) {
                for (window in allWindows) {
                    val root = window.root ?: continue
                    val pkg = root.packageName?.toString()
                    if (pkg == applicationContext.packageName) continue
                    val rootHash = System.identityHashCode(root)
                    if (visitedRoots.add(rootHash)) {
                        traverseNode(root, result, depth = 0)
                    }
                }
            }
        } catch (_: Throwable) {
            // Fall back to rootInActiveWindow below
        }

        if (result.isEmpty()) {
            val activeRoot = rootInActiveWindow
            if (activeRoot != null && activeRoot.packageName?.toString() != applicationContext.packageName) {
                traverseNode(activeRoot, result, depth = 0)
            }
        }
        return result
    }

    private fun traverseNode(node: AccessibilityNodeInfo?, out: MutableList<String>, depth: Int) {
        if (node == null || depth > MAX_TREE_DEPTH || out.size >= MAX_COLLECTED_TEXTS) return

        if (node.isVisibleToUser) {
            val text = node.text?.toString()?.trim()
            if (!text.isNullOrEmpty()) {
                out.add(text)
            }
            val desc = node.contentDescription?.toString()?.trim()
            if (!desc.isNullOrEmpty() && desc != text) {
                out.add(desc)
            }
        }

        val count = node.childCount
        for (i in 0 until count) {
            if (out.size >= MAX_COLLECTED_TEXTS) break
            val child = node.getChild(i) ?: continue
            traverseNode(child, out, depth + 1)
        }
    }

    private fun getCurrentScreenSize(): Pair<Int, Int> {
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val rawW: Int
        val rawH: Int
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.maximumWindowMetrics.bounds
            rawW = bounds.width()
            rawH = bounds.height()
        } else {
            @Suppress("DEPRECATION")
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(metrics)
            rawW = metrics.widthPixels
            rawH = metrics.heightPixels
        }

        val shortSide = minOf(rawW, rawH)
        val longSide = maxOf(rawW, rawH)

        val dm = getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        val rotation = dm?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0
        val isRotatedLandscape = rotation == Surface.ROTATION_90 || rotation == Surface.ROTATION_270
        var width = if (isRotatedLandscape) longSide else shortSide
        var height = if (isRotatedLandscape) shortSide else longSide

        try {
            val activeRoot = rootInActiveWindow
            if (activeRoot != null && activeRoot.packageName?.toString() != applicationContext.packageName) {
                val rect = Rect()
                activeRoot.getBoundsInScreen(rect)
                if (rect.width() > 300 && rect.height() > 300) {
                    val windowIsLandscape = rect.width() > rect.height()
                    if (windowIsLandscape != (width > height)) {
                        width = if (windowIsLandscape) longSide else shortSide
                        height = if (windowIsLandscape) shortSide else longSide
                    }
                }
            }
        } catch (_: Throwable) {
            // Keep DisplayManager result
        }

        return width to height
    }

    companion object {
        private const val TAG = "DramaAutoSwipe"
        private const val EVENT_THROTTLE_MS = 25L
        private const val POLL_INTERVAL_MS = 250L
        private const val OCR_INTERVAL_MS = 1020L
        private const val MAX_TREE_DEPTH = 40
        private const val MAX_COLLECTED_TEXTS = 200

        @Volatile
        var instance: DramaAccessibilityService? = null
            private set

        fun startIfConnected(): Boolean {
            val service = instance ?: return false
            service.startMonitoring()
            return true
        }

        fun stop(logMessage: String? = "已关闭自动翻页") {
            instance?.stopMonitoring(logMessage)
            AutoSwipeStore.resetSession()
        }
    }
}
