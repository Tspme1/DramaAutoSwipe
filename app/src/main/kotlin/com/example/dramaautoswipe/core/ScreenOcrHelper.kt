package com.example.dramaautoswipe.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.util.Log
import android.view.Surface
import java.util.concurrent.Executors

/**
 * Crops the configured normalized portrait or landscape region from a screen capture
 * and runs offline PP-OCRv6_small recognition.
 */
object ScreenOcrHelper {

    private const val TAG = "DramaAutoSwipe"
    private val ocrExecutor = Executors.newSingleThreadExecutor()

    fun warmupAsync(context: Context) {
        val appCtx = context.applicationContext
        ocrExecutor.execute {
            runCatching { PpOcrV6Engine.ensureInitialized(appCtx) }
        }
    }

    fun recognizeAdPromptRegion(
        context: Context,
        fullBitmap: Bitmap,
        displayRotation: Int,
        portraitRegion: NormalizedRect,
        landscapeRegion: NormalizedRect,
        onResult: (List<String>) -> Unit,
        onError: () -> Unit
    ) {
        val appCtx = context.applicationContext
        val rawW = fullBitmap.width
        val rawH = fullBitmap.height
        if (rawW < 100 || rawH < 100) {
            onError()
            return
        }

        val croppedUpright: Bitmap = try {
            cropAndOrientPromptStrip(
                fullBitmap = fullBitmap,
                rawW = rawW,
                rawH = rawH,
                displayRotation = displayRotation,
                portraitRegion = portraitRegion.sanitized(),
                landscapeRegion = landscapeRegion.sanitized()
            )
        } catch (t: Throwable) {
            Log.w(TAG, "Crop/rotate failed: ${t.message}")
            onError()
            return
        }

        ocrExecutor.execute {
            try {
                val startMs = System.currentTimeMillis()
                val lines = PpOcrV6Engine.recognize(appCtx, croppedUpright)
                val costMs = System.currentTimeMillis() - startMs
                Log.i(
                    TAG,
                    "PP-OCRv6 raw=${rawW}x${rawH} rot=$displayRotation strip=${croppedUpright.width}x${croppedUpright.height} (${costMs}ms) -> $lines"
                )
                onResult(lines)
            } catch (t: Throwable) {
                Log.w(TAG, "PP-OCRv6 failed: ${t.message}")
                onError()
            } finally {
                if (!croppedUpright.isRecycled) croppedUpright.recycle()
            }
        }
    }

    /**
     * Used in the Profile Editor UI to crop an imported screenshot with [cropRegion]
     * and run live PP-OCRv6_small recognition, returning lines + elapsed milliseconds.
     */
    fun testRecognizeCropped(
        context: Context,
        fullBitmap: Bitmap,
        cropRegion: NormalizedRect,
        onResult: (lines: List<String>, elapsedMs: Long) -> Unit,
        onError: (String) -> Unit
    ) {
        val appCtx = context.applicationContext
        val s = cropRegion.sanitized()
        val w = fullBitmap.width
        val h = fullBitmap.height
        val left = (w * s.left).toInt().coerceIn(0, w - 1)
        val top = (h * s.top).toInt().coerceIn(0, h - 1)
        val width = ((w * s.right).toInt() - left).coerceIn(1, w - left)
        val height = ((h * s.bottom).toInt() - top).coerceIn(1, h - top)

        val cropped = try {
            Bitmap.createBitmap(fullBitmap, left, top, width, height)
        } catch (t: Throwable) {
            onError("裁剪失败：${t.message}")
            return
        }

        ocrExecutor.execute {
            try {
                val startMs = System.currentTimeMillis()
                val lines = PpOcrV6Engine.recognize(appCtx, cropped)
                val elapsedMs = System.currentTimeMillis() - startMs
                onResult(lines, elapsedMs)
            } catch (t: Throwable) {
                onError("识别出错：${t.message}")
            } finally {
                if (!cropped.isRecycled) cropped.recycle()
            }
        }
    }

    private fun cropAndOrientPromptStrip(
        fullBitmap: Bitmap,
        rawW: Int,
        rawH: Int,
        displayRotation: Int,
        portraitRegion: NormalizedRect,
        landscapeRegion: NormalizedRect
    ): Bitmap {
        // Case 1: Raw HardwareBuffer is portrait (rawW < rawH), display is rotated 90 deg CCW -> rotate 270 deg CW to upright.
        // Mapping from upright (u in [0..1] along W_upright=rawH, v in [0..1] along H_upright=rawW):
        //   raw_x = (1 - v) * rawW,  raw_y = u * rawH
        if (rawW < rawH && displayRotation == Surface.ROTATION_90) {
            val left = (rawW * (1f - landscapeRegion.bottom)).toInt().coerceIn(0, rawW - 1)
            val top = (rawH * landscapeRegion.left).toInt().coerceIn(0, rawH - 1)
            val right = (rawW * (1f - landscapeRegion.top)).toInt().coerceIn(left + 1, rawW)
            val bottom = (rawH * landscapeRegion.right).toInt().coerceIn(top + 1, rawH)
            val matrix = Matrix().apply { postRotate(270f) }
            return Bitmap.createBitmap(fullBitmap, left, top, right - left, bottom - top, matrix, false)
        }

        // Case 2: Raw HardwareBuffer is portrait (rawW < rawH), display is rotated 270 deg -> rotate 90 deg CW to upright.
        // Mapping: raw_x = v * rawW,  raw_y = (1 - u) * rawH
        if (rawW < rawH && displayRotation == Surface.ROTATION_270) {
            val left = (rawW * landscapeRegion.top).toInt().coerceIn(0, rawW - 1)
            val top = (rawH * (1f - landscapeRegion.right)).toInt().coerceIn(0, rawH - 1)
            val right = (rawW * landscapeRegion.bottom).toInt().coerceIn(left + 1, rawW)
            val bottom = (rawH * (1f - landscapeRegion.left)).toInt().coerceIn(top + 1, rawH)
            val matrix = Matrix().apply { postRotate(90f) }
            return Bitmap.createBitmap(fullBitmap, left, top, right - left, bottom - top, matrix, false)
        }

        // Case 3: Upright landscape bitmap (rawW > rawH).
        if (rawW > rawH) {
            val left = (rawW * landscapeRegion.left).toInt().coerceIn(0, rawW - 1)
            val top = (rawH * landscapeRegion.top).toInt().coerceIn(0, rawH - 1)
            val width = ((rawW * landscapeRegion.right).toInt() - left).coerceIn(1, rawW - left)
            val height = ((rawH * landscapeRegion.bottom).toInt() - top).coerceIn(1, rawH - top)
            return Bitmap.createBitmap(fullBitmap, left, top, width, height)
        }

        // Case 4: Upright portrait bitmap (rawW <= rawH).
        val left = (rawW * portraitRegion.left).toInt().coerceIn(0, rawW - 1)
        val top = (rawH * portraitRegion.top).toInt().coerceIn(0, rawH - 1)
        val width = ((rawW * portraitRegion.right).toInt() - left).coerceIn(1, rawW - left)
        val height = ((rawH * portraitRegion.bottom).toInt() - top).coerceIn(1, rawH - top)
        return Bitmap.createBitmap(fullBitmap, left, top, width, height)
    }
}
