package com.example.dramaautoswipe.core

import android.accessibilityservice.GestureDescription
import android.graphics.Path
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.random.Random

data class SwipePoint(val x: Float, val y: Float)

data class HumanSwipePlan(
    val isLandscape: Boolean,
    val points: List<SwipePoint>,
    val segmentDurationsMs: List<Long>,
    val totalDurationMs: Long
)

object HumanSwipeGenerator {

    private const val SEGMENT_COUNT = 10

    /**
     * Generates a human-like reaction delay using a bell-curved (Irwin-Hall) distribution.
     * Supports 0ms when user configures both min and max to 0.
     */
    fun generateReactionDelayMs(minDelayMs: Int, maxDelayMs: Int, random: Random = Random.Default): Long {
        val safeMin = minDelayMs.coerceAtLeast(0)
        val safeMax = maxDelayMs.coerceAtLeast(safeMin)
        if (safeMax == 0) return 0L
        if (safeMin == safeMax) return safeMin.toLong()
        val bell = (random.nextDouble() + random.nextDouble() + random.nextDouble()) / 3.0
        return (safeMin + (safeMax - safeMin) * bell).roundToLong()
    }

    /**
     * Generates a curved, variable-velocity upward swipe tailored for either portrait or landscape.
     * Coordinates intentionally avoid bottom CTA buttons ("免费领取" / "进入直播")
     * and landscape center overlay ("点击进入直播间").
     */
    fun generatePlan(
        screenWidth: Int,
        screenHeight: Int,
        speedProfile: SpeedProfile = SpeedProfile.NATURAL,
        swipeDistance: SwipeDistance = SwipeDistance.MEDIUM,
        random: Random = Random.Default
    ): HumanSwipePlan {
        val w = screenWidth.coerceAtLeast(320).toFloat()
        val h = screenHeight.coerceAtLeast(320).toFloat()
        val isLandscape = w > h
        val isTurbo = speedProfile == SpeedProfile.TURBO

        val startX: Float
        val startY: Float
        val endX: Float
        val endY: Float

        if (isLandscape) {
            // Avoid bottom orange button (~82%-95%) and center "点击进入直播间" (~38%-62% width).
            val useRightSide = random.nextFloat() < 0.78f
            startX = if (useRightSide) {
                w * randomFloat(0.68f, 0.84f, random)
            } else {
                w * randomFloat(0.16f, 0.30f, random)
            }
            startY = h * randomFloat(0.58f, 0.69f, random)
            val swipeDist = h * randomFloat(swipeDistance.landscapeMin, swipeDistance.landscapeMax, random)
            endX = (startX + w * randomFloat(-0.022f, 0.022f, random)).coerceIn(w * 0.10f, w * 0.90f)
            endY = (startY - swipeDist).coerceAtLeast(h * 0.14f)
        } else {
            // Portrait: natural right-thumb zone, safely above bottom "免费领取" button (~81%-88%).
            startX = w * randomFloat(0.45f, 0.68f, random)
            startY = h * randomFloat(0.58f, 0.69f, random)
            val swipeDist = h * randomFloat(swipeDistance.portraitMin, swipeDistance.portraitMax, random)
            endX = (startX + w * randomFloat(-0.03f, 0.04f, random)).coerceIn(w * 0.16f, w * 0.86f)
            endY = (startY - swipeDist).coerceAtLeast(h * 0.18f)
        }

        // Quadratic Bezier control point with gentle natural thumb arc.
        val curveSign = if (random.nextBoolean()) 1f else -1f
        val curveMagnitude = w * randomFloat(
            if (isTurbo) 0.008f else 0.012f,
            if (isTurbo) 0.020f else 0.028f,
            random
        )
        val controlX = ((startX + endX) / 2f + curveSign * curveMagnitude).coerceIn(w * 0.08f, w * 0.92f)
        val controlY = (startY + endY) / 2f + h * randomFloat(-0.015f, 0.015f, random)

        val totalDuration = random.nextLong(speedProfile.minDurationMs, speedProfile.maxDurationMs + 1)

        val points = ArrayList<SwipePoint>(SEGMENT_COUNT + 1)
        val jitterRadius = (minOf(w, h) * 0.0015f).coerceIn(0.6f, 2.0f)

        for (i in 0..SEGMENT_COUNT) {
            val u = i.toFloat() / SEGMENT_COUNT.toFloat()
            val t = if (isTurbo) easeFastFlick(u) else easeInOutThumb(u)
            val inv = 1f - t
            var px = inv * inv * startX + 2f * inv * t * controlX + t * t * endX
            var py = inv * inv * startY + 2f * inv * t * controlY + t * t * endY

            if (i in 1 until SEGMENT_COUNT) {
                px = (px + randomFloat(-jitterRadius, jitterRadius, random)).coerceIn(4f, w - 4f)
                py = (py + randomFloat(-jitterRadius, jitterRadius, random)).coerceIn(4f, h - 4f)
            }
            points.add(SwipePoint(px, py))
        }

        val minSegMs = if (isTurbo) 4 else 8
        val baseSeg = totalDuration.toDouble() / SEGMENT_COUNT
        val durations = MutableList(SEGMENT_COUNT) { idx ->
            val factor = when {
                idx == 0 -> randomFloat(1.02f, 1.15f, random)
                idx == SEGMENT_COUNT - 1 -> randomFloat(0.82f, 0.98f, random)
                else -> randomFloat(0.90f, 1.08f, random)
            }
            (baseSeg * factor).roundToInt().coerceAtLeast(minSegMs).toLong()
        }

        return HumanSwipePlan(
            isLandscape = isLandscape,
            points = points,
            segmentDurationsMs = durations,
            totalDurationMs = durations.sum()
        )
    }

    fun buildGestureDescription(plan: HumanSwipePlan): GestureDescription {
        val path = Path()
        val pts = plan.points
        if (pts.isNotEmpty()) {
            path.moveTo(pts.first().x, pts.first().y)
            for (i in 1 until pts.size) {
                path.lineTo(pts[i].x, pts[i].y)
            }
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, plan.totalDurationMs.coerceAtLeast(40L))
        return GestureDescription.Builder()
            .addStroke(stroke)
            .build()
    }

    private fun easeInOutThumb(u: Float): Float {
        val cosine = (1.0 - cos(PI * u)) / 2.0
        val linear = u.toDouble()
        return (0.72 * cosine + 0.28 * linear).toFloat().coerceIn(0f, 1f)
    }

    private fun easeFastFlick(u: Float): Float {
        // Snappy human flick: quick acceleration with high release velocity.
        return (1.0 - (1.0 - u.toDouble()).pow(1.65)).toFloat().coerceIn(0f, 1f)
    }

    private fun randomFloat(min: Float, max: Float, random: Random): Float {
        return min + random.nextFloat() * (max - min)
    }
}
