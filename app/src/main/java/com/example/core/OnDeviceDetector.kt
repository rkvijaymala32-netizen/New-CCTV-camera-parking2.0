package com.example.core

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.YuvImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import java.io.ByteArrayOutputStream
import kotlin.math.abs
import kotlin.math.max

data class DetectedBox(
    val label: String, // VEHICLE, PERSON, ANIMAL
    val confidence: Float,
    val left: Float, // normalized 0..1
    val top: Float,
    val right: Float,
    val bottom: Float
)

/**
 * Pure on-device CameraX frame analyzer & stride-safe JPEG encoder.
 * - Properly handles YUV_420_888 rowStride and pixelStride (both planar & semi-planar UV).
 * - Rotates outgoing JPEG frames using image.imageInfo.rotationDegrees so portrait & landscape
 *   streams display upright on the second phone and PC browser.
 * - Runs lightweight luminance motion-region heuristic locally (zero cloud upload).
 */
class OnDeviceDetector(
    private val sensitivityProvider: () -> Float,
    private val enabledLabelsProvider: () -> Triple<Boolean, Boolean, Boolean>, // vehicle, person, animal
    private val mlClassifier: OnDeviceMlClassifier? = null,
    private val onFrameJpeg: (ByteArray) -> Unit,
    private val onDetection: (List<DetectedBox>, Float) -> Unit
) : ImageAnalysis.Analyzer {

    private var prevSample: IntArray? = null
    private var lastJpegPushMs: Long = 0L
    private var lastEmitMs: Long = 0L
    private var frameCounter: Int = 0
    private var lastFpsWindowMs: Long = System.currentTimeMillis()
    private var currentFps: Float = 0f

    // Reusable NV21 buffer to reduce GC pressure during live streaming
    private var nv21Buffer: ByteArray? = null

    override fun analyze(image: ImageProxy) {
        try {
            val now = System.currentTimeMillis()
            frameCounter++
            if (now - lastFpsWindowMs >= 1000L) {
                currentFps = frameCounter * 1000f / (now - lastFpsWindowMs).coerceAtLeast(1L)
                frameCounter = 0
                lastFpsWindowMs = now
            }

            val yPlane = image.planes.firstOrNull() ?: return
            val buffer = yPlane.buffer
            val rowStride = yPlane.rowStride
            val pixelStride = yPlane.pixelStride
            val width = image.width
            val height = image.height
            val rotation = image.imageInfo.rotationDegrees

            val gridW = 32
            val gridH = 24
            val stepX = (width / gridW).coerceAtLeast(1)
            val stepY = (height / gridH).coerceAtLeast(1)
            val currSample = IntArray(gridW * gridH)

            for (gy in 0 until gridH) {
                val py = (gy * stepY).coerceAtMost(height - 1)
                for (gx in 0 until gridW) {
                    val px = (gx * stepX).coerceAtMost(width - 1)
                    val idx = py * rowStride + px * pixelStride
                    if (idx in 0 until buffer.limit()) {
                        currSample[gy * gridW + gx] = buffer.get(idx).toInt() and 0xFF
                    }
                }
            }

            val boxes = mutableListOf<DetectedBox>()
            val previous = prevSample
            if (previous != null) {
                val sens = sensitivityProvider().coerceIn(0.15f, 0.95f)
                val diffThreshold = (48 - (sens * 32)).toInt().coerceIn(10, 42)
                var minX = gridW
                var minY = gridH
                var maxX = -1
                var maxY = -1
                var changedCells = 0
                var totalDiff = 0

                for (gy in 0 until gridH) {
                    for (gx in 0 until gridW) {
                        val i = gy * gridW + gx
                        val d = abs(currSample[i] - previous[i])
                        if (d > diffThreshold) {
                            changedCells++
                            totalDiff += d
                            if (gx < minX) minX = gx
                            if (gy < minY) minY = gy
                            if (gx > maxX) maxX = gx
                            if (gy > maxY) maxY = gy
                        }
                    }
                }

                val minCells = (26 - (sens * 18)).toInt().coerceIn(5, 22)
                if (changedCells >= minCells && maxX >= minX && maxY >= minY) {
                    val rawLeft = (minX.toFloat() / gridW).coerceIn(0f, 0.95f)
                    val rawTop = (minY.toFloat() / gridH).coerceIn(0f, 0.95f)
                    val rawRight = ((maxX + 1).toFloat() / gridW).coerceIn(rawLeft + 0.05f, 1f)
                    val rawBottom = ((maxY + 1).toFloat() / gridH).coerceIn(rawTop + 0.05f, 1f)

                    // Map normalized detection box into display/upright coordinates matching rotationDegrees
                    val (normLeft, normTop, normRight, normBottom) = rotateNormalizedRect(
                        rawLeft, rawTop, rawRight, rawBottom, rotation
                    )

                    val boxW = normRight - normLeft
                    val boxH = normBottom - normTop
                    val area = boxW * boxH
                    val aspect = boxW / boxH.coerceAtLeast(0.05f)
                    val avgDiff = totalDiff.toFloat() / changedCells.coerceAtLeast(1)
                    val conf = (0.58f + (avgDiff / 160f) + (changedCells / 300f)).coerceIn(0.58f, 0.97f)

                    val (allowVehicle, allowPerson, allowAnimal) = enabledLabelsProvider()
                    val mlPred = mlClassifier?.latestResult
                    val heuristicLabel = when {
                        area >= 0.22f && aspect >= 1.15f -> "VEHICLE"
                        boxH > boxW * 1.15f && area >= 0.04f -> "PERSON"
                        else -> "ANIMAL"
                    }
                    // Prefer real bundled ML Kit neural classification when available
                    val label = mlPred?.category ?: heuristicLabel
                    val finalConf = mlPred?.confidence ?: conf

                    val isAllowed = when (label) {
                        "VEHICLE" -> allowVehicle
                        "PERSON" -> allowPerson
                        else -> allowAnimal
                    }
                    if (isAllowed) {
                        boxes.add(
                            DetectedBox(
                                label = label,
                                confidence = finalConf,
                                left = normLeft,
                                top = normTop,
                                right = normRight,
                                bottom = normBottom
                            )
                        )
                    }
                }
            }
            prevSample = currSample

            if (now - lastEmitMs >= 140L) {
                onDetection(boxes, currentFps)
                lastEmitMs = now
            }

            // Publish upright, stride-corrected JPEG frames to the local hotspot MJPEG server (~8 FPS)
            if (now - lastJpegPushMs >= 120L) {
                encodeRotatedJpeg(image, rotation)?.let { jpeg ->
                    onFrameJpeg(jpeg)
                    mlClassifier?.classifyJpegAsync(jpeg) { /* updates latestResult asynchronously */ }
                }
                lastJpegPushMs = now
            }
        } catch (_: Throwable) {
            // Keep camera pipeline resilient against individual malformed frames
        } finally {
            image.close()
        }
    }

    private fun rotateNormalizedRect(
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        rotationDegrees: Int
    ): FloatArray {
        val normRot = ((rotationDegrees % 360) + 360) % 360
        return when (normRot) {
            90 -> floatArrayOf(1f - bottom, left, 1f - top, right)
            180 -> floatArrayOf(1f - right, 1f - bottom, 1f - left, 1f - top)
            270 -> floatArrayOf(top, 1f - right, bottom, 1f - left)
            else -> floatArrayOf(left, top, right, bottom)
        }
    }

    private fun encodeRotatedJpeg(image: ImageProxy, rotationDegrees: Int): ByteArray? {
        if (image.planes.size < 3) return null
        return runCatching {
            val width = image.width
            val height = image.height
            val nv21 = yuv420888ToNv21(image)
            val yuvImage = YuvImage(nv21, ImageFormat.NV21, width, height, null)
            val rawJpegOut = ByteArrayOutputStream()
            yuvImage.compressToJpeg(Rect(0, 0, width, height), 72, rawJpegOut)
            val rawBytes = rawJpegOut.toByteArray()

            val normRot = ((rotationDegrees % 360) + 360) % 360
            val maxDim = max(width, height)
            val needsResize = maxDim > MAX_STREAM_EDGE_PX

            if (normRot == 0 && !needsResize) {
                return@runCatching rawBytes
            }

            val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size) ?: return@runCatching rawBytes
            val matrix = Matrix()
            if (needsResize) {
                val scale = MAX_STREAM_EDGE_PX.toFloat() / maxDim.toFloat()
                matrix.postScale(scale, scale)
            }
            if (normRot != 0) {
                matrix.postRotate(normRot.toFloat())
            }
            val transformed = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
            if (transformed !== decoded) {
                decoded.recycle()
            }
            val finalOut = ByteArrayOutputStream()
            transformed.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, finalOut)
            transformed.recycle()
            finalOut.toByteArray()
        }.getOrNull()
    }

    /**
     * Stride- and pixelStride-safe YUV_420_888 -> NV21 conversion.
     * Works identically for planar (pixelStride=1) and semi-planar interleaved (pixelStride=2)
     * camera outputs across Qualcomm, MediaTek, Exynos, and Pixel ISPs.
     */
    private fun yuv420888ToNv21(image: ImageProxy): ByteArray {
        val width = image.width
        val height = image.height
        val ySize = width * height
        val uvSize = ySize / 2
        val requiredSize = ySize + uvSize

        val out = nv21Buffer?.takeIf { it.size == requiredSize }
            ?: ByteArray(requiredSize).also { nv21Buffer = it }

        val yPlane = image.planes[0]
        val uPlane = image.planes[1]
        val vPlane = image.planes[2]

        val yBuffer = yPlane.buffer.duplicate().apply { rewind() }
        val uBuffer = uPlane.buffer.duplicate().apply { rewind() }
        val vBuffer = vPlane.buffer.duplicate().apply { rewind() }

        val yRowStride = yPlane.rowStride
        val yPixelStride = yPlane.pixelStride

        // Copy Y plane row-by-row, stripping any rowStride padding bytes
        var dstIndex = 0
        if (yPixelStride == 1) {
            for (row in 0 until height) {
                val srcPos = row * yRowStride
                val available = (yBuffer.limit() - srcPos).coerceAtLeast(0)
                val toCopy = width.coerceAtMost(available)
                if (toCopy > 0) {
                    yBuffer.position(srcPos)
                    yBuffer.get(out, dstIndex, toCopy)
                }
                dstIndex += width
            }
        } else {
            for (row in 0 until height) {
                val rowStart = row * yRowStride
                for (col in 0 until width) {
                    val idx = rowStart + col * yPixelStride
                    out[dstIndex++] = if (idx < yBuffer.limit()) yBuffer.get(idx) else 0
                }
            }
        }

        // Copy V and U planes interleaved as NV21 (V, U, V, U, ...)
        val chromaHeight = height / 2
        val chromaWidth = width / 2
        val vRowStride = vPlane.rowStride
        val vPixelStride = vPlane.pixelStride
        val uRowStride = uPlane.rowStride
        val uPixelStride = uPlane.pixelStride
        val vLimit = vBuffer.limit()
        val uLimit = uBuffer.limit()

        for (row in 0 until chromaHeight) {
            val vRowStart = row * vRowStride
            val uRowStart = row * uRowStride
            for (col in 0 until chromaWidth) {
                val vIdx = vRowStart + col * vPixelStride
                val uIdx = uRowStart + col * uPixelStride
                out[dstIndex++] = if (vIdx in 0 until vLimit) vBuffer.get(vIdx) else 128.toByte()
                out[dstIndex++] = if (uIdx in 0 until uLimit) uBuffer.get(uIdx) else 128.toByte()
            }
        }
        return out
    }

    companion object {
        private const val MAX_STREAM_EDGE_PX = 640
        private const val JPEG_QUALITY = 70
    }
}
