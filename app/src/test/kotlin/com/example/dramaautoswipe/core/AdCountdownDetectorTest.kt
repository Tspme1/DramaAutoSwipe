package com.example.dramaautoswipe.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdCountdownDetectorTest {

    private val defaultKeywords = listOf("上滑继续观看")

    @Test
    fun landscapeCountdown_isDetectedAsCountingDown() {
        val texts = listOf("1s 后可继续上滑观看", "广告", "点击进入直播间", "进入直播")
        val result = AdCountdownDetector.evaluate(texts, defaultKeywords, requireAdMarker = true)
        assertTrue(result is DetectionResult.CountingDown)
    }

    @Test
    fun landscapeReady_isDetectedAsReadyToSwipe() {
        val texts = listOf("上滑继续观看剧集", "广告", "点击进入直播间", "进入直播")
        val result = AdCountdownDetector.evaluate(texts, defaultKeywords, requireAdMarker = true)
        assertTrue(result is DetectionResult.ReadyToSwipe)
        assertEquals("上滑继续观看剧集", (result as DetectionResult.ReadyToSwipe).matchedText)
    }

    @Test
    fun portraitCountdown_isDetectedAsCountingDown() {
        val texts = listOf("第88集", "广告 | ...", "倒计时结束后即可滑动", "免费领取", "3s后可继续上滑观看短剧")
        val result = AdCountdownDetector.evaluate(texts, defaultKeywords, requireAdMarker = true)
        assertTrue(result is DetectionResult.CountingDown)
    }

    @Test
    fun portraitReady_isDetectedAsReadyToSwipe() {
        val texts = listOf("第88集", "广告 | ...", "免费领取", "上滑继续观看短剧")
        val result = AdCountdownDetector.evaluate(texts, defaultKeywords, requireAdMarker = true)
        assertTrue(result is DetectionResult.ReadyToSwipe)
        assertEquals("上滑继续观看短剧", (result as DetectionResult.ReadyToSwipe).matchedText)
    }

    @Test
    fun withoutAdMarker_blockedWhenRequireAdMarkerIsTrue() {
        val texts = listOf("第88集", "上滑继续观看短剧")
        val resultStrict = AdCountdownDetector.evaluate(texts, defaultKeywords, requireAdMarker = true)
        assertEquals(DetectionResult.None, resultStrict)

        val resultRelaxed = AdCountdownDetector.evaluate(texts, defaultKeywords, requireAdMarker = false)
        assertTrue(resultRelaxed is DetectionResult.ReadyToSwipe)
    }

    @Test
    fun ocrFuzzyVariants_andCustomKeywords_workAsExpected() {
        val ppOcrChevronVariant = AdCountdownDetector.evaluate(
            visibleTexts = listOf("久上滑继续观看剧集", "广告√"),
            triggerKeywords = defaultKeywords,
            requireAdMarker = true,
            allowOcrFuzzy = true
        )
        assertTrue(ppOcrChevronVariant is DetectionResult.ReadyToSwipe)

        val realMissingChar = AdCountdownDetector.evaluate(
            visibleTexts = listOf("公上滑续观看剧集", "广告v"),
            triggerKeywords = defaultKeywords,
            requireAdMarker = true,
            allowOcrFuzzy = true
        )
        assertTrue(realMissingChar is DetectionResult.ReadyToSwipe)

        // Custom platform keyword without ad marker requirement
        val customPlatform = AdCountdownDetector.evaluate(
            visibleTexts = listOf("滑走继续看"),
            triggerKeywords = listOf("滑走继续看", "向上滑动"),
            requireAdMarker = false,
            allowOcrFuzzy = true
        )
        assertTrue(customPlatform is DetectionResult.ReadyToSwipe)

        val fuzzyCountdown = AdCountdownDetector.evaluate(
            visibleTexts = listOf("1s 后可继续上滑观看", "广告"),
            triggerKeywords = defaultKeywords,
            requireAdMarker = true,
            allowOcrFuzzy = true
        )
        assertTrue(fuzzyCountdown is DetectionResult.CountingDown)
    }

    @Test
    fun normalizedRect_clampsAndRoundTripsJson() {
        val clamped = NormalizedRect(-0.2f, 0.99f, 1.4f, 1.0f).sanitized()
        assertEquals(0f, clamped.left, 0.0001f)
        assertEquals(0.95f, clamped.top, 0.0001f)
        assertEquals(1f, clamped.right, 0.0001f)
        assertEquals(1f, clamped.bottom, 0.0001f)

        val custom = SwipeProfile(
            id = "custom_1",
            name = "自定义平台",
            isBuiltIn = false,
            triggerKeywords = "滑走继续看, 跳过广告",
            requireAdMarker = false,
            adAnchorKeywords = "广告",
            portraitRegion = NormalizedRect(0.1f, 0.8f, 0.9f, 0.96f),
            landscapeRegion = NormalizedRect(0.6f, 0.05f, 0.92f, 0.2f)
        )
        val restored = SwipeProfile.fromJsonList(SwipeProfile.toJsonList(listOf(custom)))
        assertEquals(1, restored.size)
        val p = restored.first()
        assertEquals("自定义平台", p.name)
        assertEquals(false, p.requireAdMarker)
        assertNotNull(p.portraitRegion)
        assertNotNull(p.landscapeRegion)
        assertEquals(0.1f, p.portraitRegion!!.left, 0.001f)
        assertEquals(0.92f, p.landscapeRegion!!.right, 0.001f)
    }

    @Test
    fun zeroDelay_returnsZero() {
        assertEquals(0L, HumanSwipeGenerator.generateReactionDelayMs(0, 0))
        val bounded = HumanSwipeGenerator.generateReactionDelayMs(0, 200)
        assertTrue(bounded in 0L..200L)
    }

    @Test
    fun humanSwipePlan_respectsSafeZonesAndTurboSpeed() {
        repeat(30) {
            val plan = HumanSwipeGenerator.generatePlan(1260, 2800, SpeedProfile.TURBO)
            assertTrue(!plan.isLandscape)
            assertTrue(plan.points.first().y > plan.points.last().y)
            assertTrue(plan.points.first().y < 2800 * 0.78f)
            assertTrue("Turbo duration was ${plan.totalDurationMs}", plan.totalDurationMs in 38L..95L)
        }

        repeat(30) {
            val plan = HumanSwipeGenerator.generatePlan(2800, 1260, SpeedProfile.TURBO)
            assertTrue(plan.isLandscape)
            assertTrue(plan.points.first().y > plan.points.last().y)
            assertTrue(plan.points.first().y < 1260 * 0.80f)
            val sx = plan.points.first().x
            assertTrue(sx <= 2800 * 0.32f || sx >= 2800 * 0.66f)
            assertTrue("Turbo landscape duration was ${plan.totalDurationMs}", plan.totalDurationMs in 38L..95L)
        }
    }

    @Test
    fun swipeDistance_ordersShortMediumLong() {
        fun avgSpan(h: Int, w: Int, dist: SwipeDistance): Double {
            var sum = 0.0
            repeat(20) {
                val p = HumanSwipeGenerator.generatePlan(w, h, SpeedProfile.TURBO, dist)
                sum += (p.points.first().y - p.points.last().y).toDouble()
            }
            return sum / 20.0
        }

        val pShort = avgSpan(2800, 1260, SwipeDistance.SHORT)
        val pMed = avgSpan(2800, 1260, SwipeDistance.MEDIUM)
        val pLong = avgSpan(2800, 1260, SwipeDistance.LONG)
        assertTrue("Portrait SHORT=$pShort MED=$pMed LONG=$pLong", pShort < pMed && pMed < pLong)

        val lShort = avgSpan(1260, 2800, SwipeDistance.SHORT)
        val lMed = avgSpan(1260, 2800, SwipeDistance.MEDIUM)
        val lLong = avgSpan(1260, 2800, SwipeDistance.LONG)
        assertTrue("Landscape SHORT=$lShort MED=$lMed LONG=$lLong", lShort < lMed && lMed < lLong)
    }
}
