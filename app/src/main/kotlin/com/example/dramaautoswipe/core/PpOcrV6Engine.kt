package com.example.dramaautoswipe.core

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import java.io.File
import java.nio.FloatBuffer
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure-Kotlin ONNX Runtime inference engine for PaddlePaddle PP-OCRv6_small (det + rec).
 * - 100% offline, zero OpenCV dependency, zero GMS dependency.
 * - Uses contiguous FloatBuffers for zero-allocation tensor extraction.
 */
object PpOcrV6Engine {

    private const val TAG = "DramaAutoSwipe"
    private const val ASSET_MODEL_DIR = "models/ppocrv6"
    private const val DET_MAX_SIDE = 640
    private const val DET_THRESH = 0.20f
    private const val DET_BOX_THRESH = 0.45f
    private const val DET_UNCLIP_RATIO = 1.4f
    private const val REC_HEIGHT = 48
    private const val REC_MAX_WIDTH = 640
    private const val REC_MIN_CONFIDENCE = 0.45f
    private const val MAX_BOXES_PER_CROP = 12

    private val lock = Any()
    private var env: OrtEnvironment? = null
    private var detSession: OrtSession? = null
    private var recSession: OrtSession? = null
    private var charDict: List<String> = emptyList()
    private var detInputName: String = "x"
    private var recInputName: String = "x"

    private data class TextBox(
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int,
        val score: Float
    )

    fun ensureInitialized(context: Context) {
        if (detSession != null && recSession != null && charDict.isNotEmpty()) return
        synchronized(lock) {
            if (detSession != null && recSession != null && charDict.isNotEmpty()) return
            val startMs = System.currentTimeMillis()
            val appCtx = context.applicationContext
            val modelDir = File(appCtx.filesDir, ASSET_MODEL_DIR).apply { mkdirs() }

            val detFile = ensureAssetCopied(appCtx, "$ASSET_MODEL_DIR/det.onnx", File(modelDir, "det.onnx"))
            val recFile = ensureAssetCopied(appCtx, "$ASSET_MODEL_DIR/rec.onnx", File(modelDir, "rec.onnx"))

            val ortEnv = OrtEnvironment.getEnvironment()
            env = ortEnv

            val opts = OrtSession.SessionOptions().apply {
                setIntraOpNumThreads(4)
                setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            }

            detSession = ortEnv.createSession(detFile.absolutePath, opts).also {
                detInputName = it.inputNames.firstOrNull() ?: "x"
            }
            recSession = ortEnv.createSession(recFile.absolutePath, opts).also {
                recInputName = it.inputNames.firstOrNull() ?: "x"
            }

            charDict = appCtx.assets.open("$ASSET_MODEL_DIR/dict.txt")
                .bufferedReader(Charsets.UTF_8)
                .useLines { seq -> seq.toList() }

            Log.i(TAG, "PP-OCRv6_small initialized in ${System.currentTimeMillis() - startMs}ms, dict=${charDict.size}")
        }
    }

    private fun ensureAssetCopied(context: Context, assetPath: String, destFile: File): File {
        val expectedLen = runCatching {
            context.assets.openFd(assetPath).use { it.length }
        }.getOrDefault(-1L)

        if (destFile.exists() && (expectedLen <= 0L || destFile.length() == expectedLen)) {
            return destFile
        }

        val tempFile = File(destFile.parentFile, "${destFile.name}.tmp")
        context.assets.open(assetPath).use { input ->
            tempFile.outputStream().use { output ->
                input.copyTo(output, bufferSize = 64 * 1024)
            }
        }
        if (destFile.exists()) {
            destFile.delete()
        }
        if (!tempFile.renameTo(destFile)) {
            tempFile.copyTo(destFile, overwrite = true)
            tempFile.delete()
        }
        return destFile
    }

    fun recognize(context: Context, bitmap: Bitmap): List<String> {
        ensureInitialized(context)
        val ortEnv = env ?: return emptyList()
        val det = detSession ?: return emptyList()
        val rec = recSession ?: return emptyList()

        val w = bitmap.width
        val h = bitmap.height
        if (w < 8 || h < 8) return emptyList()

        val boxes = detectTextBoxes(ortEnv, det, bitmap)
        val effectiveBoxes = if (boxes.isEmpty() && h <= 180 && w > h) {
            // Single-line tight strip fallback
            listOf(TextBox(0, 0, w, h, 1f))
        } else {
            boxes.take(MAX_BOXES_PER_CROP)
        }

        val lines = ArrayList<String>(effectiveBoxes.size)
        for (box in effectiveBoxes) {
            val bw = (box.right - box.left).coerceAtLeast(1)
            val bh = (box.bottom - box.top).coerceAtLeast(1)
            if (bw < 4 || bh < 4) continue
            val crop = Bitmap.createBitmap(bitmap, box.left, box.top, bw, bh)
            try {
                val text = recognizeLine(ortEnv, rec, crop)
                if (text.isNotEmpty()) {
                    lines.add(text)
                }
            } finally {
                if (!crop.isRecycled) crop.recycle()
            }
        }
        return lines
    }

    private fun detectTextBoxes(ortEnv: OrtEnvironment, det: OrtSession, bitmap: Bitmap): List<TextBox> {
        val origW = bitmap.width
        val origH = bitmap.height
        val ratio = if (max(origW, origH) > DET_MAX_SIDE) {
            DET_MAX_SIDE.toFloat() / max(origW, origH).toFloat()
        } else {
            1f
        }
        val rw = (((origW * ratio) / 32f).roundToInt() * 32).coerceAtLeast(32)
        val rh = (((origH * ratio) / 32f).roundToInt() * 32).coerceAtLeast(32)

        val resized = if (rw == origW && rh == origH) {
            bitmap
        } else {
            Bitmap.createScaledBitmap(bitmap, rw, rh, true)
        }

        val probMap: FloatArray
        try {
            val planeSize = rw * rh
            val pixels = IntArray(planeSize)
            resized.getPixels(pixels, 0, rw, 0, 0, rw, rh)

            val buffer = FloatBuffer.allocate(3 * planeSize)
            val bOffset = 0
            val gOffset = planeSize
            val rOffset = 2 * planeSize

            for (i in 0 until planeSize) {
                val p = pixels[i]
                val r = ((p ushr 16) and 0xFF) / 255f
                val g = ((p ushr 8) and 0xFF) / 255f
                val b = (p and 0xFF) / 255f
                buffer.put(bOffset + i, (b - 0.485f) / 0.229f)
                buffer.put(gOffset + i, (g - 0.456f) / 0.224f)
                buffer.put(rOffset + i, (r - 0.406f) / 0.225f)
            }
            buffer.rewind()

            val shape = longArrayOf(1L, 3L, rh.toLong(), rw.toLong())
            OnnxTensor.createTensor(ortEnv, buffer, shape).use { inputTensor ->
                det.run(mapOf(detInputName to inputTensor)).use { results ->
                    val outTensor = results[0] as OnnxTensor
                    probMap = FloatArray(planeSize)
                    outTensor.floatBuffer.get(probMap)
                }
            }
        } finally {
            if (resized !== bitmap && !resized.isRecycled) resized.recycle()
        }

        return extractBoxesFromProbMap(probMap, rw, rh, origW, origH)
    }

    private fun extractBoxesFromProbMap(
        probMap: FloatArray,
        rw: Int,
        rh: Int,
        origW: Int,
        origH: Int
    ): List<TextBox> {
        val total = rw * rh
        val visited = BooleanArray(total)
        val queueX = IntArray(total)
        val queueY = IntArray(total)
        val boxes = ArrayList<TextBox>(12)

        for (y in 0 until rh) {
            val rowOffset = y * rw
            for (x in 0 until rw) {
                val startIdx = rowOffset + x
                if (visited[startIdx] || probMap[startIdx] < DET_THRESH) continue

                var head = 0
                var tail = 0
                visited[startIdx] = true
                queueX[tail] = x
                queueY[tail] = y
                tail++

                var minX = x
                var maxX = x
                var minY = y
                var maxY = y
                var scoreSum = 0f
                var count = 0

                while (head < tail) {
                    val cx = queueX[head]
                    val cy = queueY[head]
                    head++

                    scoreSum += probMap[cy * rw + cx]
                    count++
                    if (cx < minX) minX = cx
                    if (cx > maxX) maxX = cx
                    if (cy < minY) minY = cy
                    if (cy > maxY) maxY = cy

                    for (dy in -1..1) {
                        val ny = cy + dy
                        if (ny < 0 || ny >= rh) continue
                        val nRow = ny * rw
                        for (dx in -1..1) {
                            if (dx == 0 && dy == 0) continue
                            val nx = cx + dx
                            if (nx < 0 || nx >= rw) continue
                            val nIdx = nRow + nx
                            if (!visited[nIdx] && probMap[nIdx] >= DET_THRESH) {
                                visited[nIdx] = true
                                queueX[tail] = nx
                                queueY[tail] = ny
                                tail++
                            }
                        }
                    }
                }

                val bw = maxX - minX + 1
                val bh = maxY - minY + 1
                val meanScore = scoreSum / count.toFloat()
                if (bw >= 3 && bh >= 3 && meanScore >= DET_BOX_THRESH) {
                    val d = (bw * bh * DET_UNCLIP_RATIO) / (2f * (bw + bh))
                    val pad = max(2f, d * 0.6f)
                    val ex0 = ((max(0f, minX - pad) / rw.toFloat()) * origW).roundToInt().coerceIn(0, origW - 1)
                    val ey0 = ((max(0f, minY - pad) / rh.toFloat()) * origH).roundToInt().coerceIn(0, origH - 1)
                    val ex1 = ((min(rw.toFloat(), maxX + 1 + pad) / rw.toFloat()) * origW).roundToInt().coerceIn(ex0 + 1, origW)
                    val ey1 = ((min(rh.toFloat(), maxY + 1 + pad) / rh.toFloat()) * origH).roundToInt().coerceIn(ey0 + 1, origH)
                    boxes.add(TextBox(ex0, ey0, ex1, ey1, meanScore))
                }
            }
        }

        boxes.sortWith(compareBy<TextBox> { it.top / 16 }.thenBy { it.left })
        return boxes
    }

    private fun recognizeLine(ortEnv: OrtEnvironment, rec: OrtSession, crop: Bitmap): String {
        val targetW = (crop.width * REC_HEIGHT.toFloat() / max(1, crop.height))
            .roundToInt()
            .coerceIn(32, REC_MAX_WIDTH)
        val resized = Bitmap.createScaledBitmap(crop, targetW, REC_HEIGHT, true)

        val logits: FloatArray
        val timeSteps: Int
        val numClasses: Int
        try {
            val planeSize = targetW * REC_HEIGHT
            val pixels = IntArray(planeSize)
            resized.getPixels(pixels, 0, targetW, 0, 0, targetW, REC_HEIGHT)

            val buffer = FloatBuffer.allocate(3 * planeSize)
            val bOffset = 0
            val gOffset = planeSize
            val rOffset = 2 * planeSize

            for (i in 0 until planeSize) {
                val p = pixels[i]
                val r = ((p ushr 16) and 0xFF) / 255f
                val g = ((p ushr 8) and 0xFF) / 255f
                val b = (p and 0xFF) / 255f
                buffer.put(bOffset + i, (b - 0.5f) / 0.5f)
                buffer.put(gOffset + i, (g - 0.5f) / 0.5f)
                buffer.put(rOffset + i, (r - 0.5f) / 0.5f)
            }
            buffer.rewind()

            val shape = longArrayOf(1L, 3L, REC_HEIGHT.toLong(), targetW.toLong())
            OnnxTensor.createTensor(ortEnv, buffer, shape).use { inputTensor ->
                rec.run(mapOf(recInputName to inputTensor)).use { results ->
                    val outTensor = results[0] as OnnxTensor
                    val outShape = outTensor.info.shape
                    if (outShape.size < 3) return ""
                    timeSteps = outShape[1].toInt()
                    numClasses = outShape[2].toInt()
                    logits = FloatArray(timeSteps * numClasses)
                    outTensor.floatBuffer.get(logits)
                }
            }
        } finally {
            if (resized !== crop && !resized.isRecycled) resized.recycle()
        }

        val dictSize = charDict.size
        val hasTrailingSpace = numClasses >= dictSize + 2
        val sb = StringBuilder(timeSteps)
        var confSum = 0f
        var charCount = 0
        var prevIdx = -1

        for (t in 0 until timeSteps) {
            val base = t * numClasses
            var bestIdx = 0
            var bestProb = logits[base]
            for (c in 1 until numClasses) {
                val v = logits[base + c]
                if (v > bestProb) {
                    bestProb = v
                    bestIdx = c
                }
            }
            if (bestIdx != 0 && bestIdx != prevIdx) {
                val dictIdx = bestIdx - 1
                if (dictIdx in 0 until dictSize) {
                    sb.append(charDict[dictIdx])
                    confSum += bestProb
                    charCount++
                } else if (hasTrailingSpace && dictIdx == dictSize) {
                    sb.append(' ')
                    confSum += bestProb
                    charCount++
                }
            }
            prevIdx = bestIdx
        }

        if (charCount == 0) return ""
        val avgConf = confSum / charCount.toFloat()
        return if (avgConf >= REC_MIN_CONFIDENCE) sb.toString().trim() else ""
    }
}
