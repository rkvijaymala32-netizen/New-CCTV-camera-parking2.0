package com.example.core

import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

enum class MjpegConnectionPhase {
    CONNECTING,
    LIVE,
    RECONNECTING,
    ERROR
}

data class MjpegStreamEvent(
    val phase: MjpegConnectionPhase,
    val frame: ImageBitmap? = null,
    val fps: Float = 0f,
    val bitrateKbps: Float = 0f,
    val totalFrames: Long = 0L,
    val attempt: Int = 1,
    val message: String = ""
)

/**
 * Real MJPEG multipart stream client for Android-to-Android CCTV over local Wi-Fi Hotspot.
 * Parses real JPEG frames via SOI (0xFF 0xD8) / EOI (0xFF 0xD9) markers directly from the
 * host phone's HTTP stream (works with or without Content-Length part headers).
 * Automatically reconnects with exponential backoff when the hotspot drops or restarts.
 */
object MjpegStreamClient {

    fun normalizeStreamUrl(input: String): String {
        val clean = input.trim().trimEnd('/')
        if (clean.isBlank()) return ""
        val withScheme = when {
            clean.startsWith("http://") || clean.startsWith("https://") -> clean
            else -> "http://$clean"
        }
        return when {
            withScheme.endsWith("/stream.mjpg") -> withScheme
            withScheme.endsWith("/api/status") -> withScheme.removeSuffix("/api/status") + "/stream.mjpg"
            else -> "$withScheme/stream.mjpg"
        }
    }

    fun observeStream(rawUrl: String): Flow<MjpegStreamEvent> = flow {
        val streamUrl = normalizeStreamUrl(rawUrl)
        if (streamUrl.isBlank()) {
            emit(
                MjpegStreamEvent(
                    phase = MjpegConnectionPhase.ERROR,
                    message = "Invalid stream URL."
                )
            )
            return@flow
        }

        var attempt = 0
        var totalFrames = 0L

        while (currentCoroutineContext().isActive) {
            attempt++
            emit(
                MjpegStreamEvent(
                    phase = if (attempt == 1) MjpegConnectionPhase.CONNECTING else MjpegConnectionPhase.RECONNECTING,
                    attempt = attempt,
                    totalFrames = totalFrames,
                    message = if (attempt == 1) "Connecting to $streamUrl" else "Reconnecting (attempt $attempt)…"
                )
            )

            var conn: HttpURLConnection? = null
            try {
                val url = URL(streamUrl)
                conn = (url.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 4_000
                    readTimeout = 6_000
                    useCaches = false
                    doInput = true
                    requestMethod = "GET"
                    setRequestProperty("Accept", "multipart/x-mixed-replace, image/jpeg, */*")
                    setRequestProperty("Connection", "close")
                }

                val code = conn.responseCode
                if (code !in 200..299) {
                    throw IllegalStateException("Host returned HTTP $code")
                }

                val contentType = conn.contentType.orEmpty().lowercase()
                if (!contentType.contains("multipart") && !contentType.contains("jpeg")) {
                    throw IllegalStateException("Unexpected stream type: ${contentType.ifBlank { "unknown" }}")
                }

                // Connected successfully: reset backoff counter
                var windowFrames = 0
                var windowBytes = 0L
                var windowStartMs = System.currentTimeMillis()
                var currentFps = 0f
                var currentKbps = 0f
                attempt = 0

                BufferedInputStream(conn.inputStream, 32 * 1024).use { input ->
                    val frameBuffer = ByteArrayOutputStream(64 * 1024)
                    while (currentCoroutineContext().isActive) {
                        val jpegBytes = readNextJpegFrame(input, frameBuffer)
                            ?: throw IllegalStateException("Host closed video stream")

                        val bitmap = BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size)
                            ?: continue
                        val imageBitmap = bitmap.asImageBitmap()

                        totalFrames++
                        windowFrames++
                        windowBytes += jpegBytes.size

                        val now = System.currentTimeMillis()
                        val elapsed = now - windowStartMs
                        if (elapsed >= 1000L) {
                            currentFps = windowFrames * 1000f / elapsed.coerceAtLeast(1L)
                            currentKbps = (windowBytes * 8f / 1000f) / (elapsed / 1000f).coerceAtLeast(0.1f)
                            windowFrames = 0
                            windowBytes = 0L
                            windowStartMs = now
                        }

                        emit(
                            MjpegStreamEvent(
                                phase = MjpegConnectionPhase.LIVE,
                                frame = imageBitmap,
                                fps = currentFps,
                                bitrateKbps = currentKbps,
                                totalFrames = totalFrames,
                                message = "LIVE"
                            )
                        )
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                val backoffMs = when {
                    attempt <= 1 -> 1_200L
                    attempt == 2 -> 2_200L
                    attempt == 3 -> 4_000L
                    else -> 6_000L
                }
                emit(
                    MjpegStreamEvent(
                        phase = MjpegConnectionPhase.RECONNECTING,
                        attempt = attempt,
                        totalFrames = totalFrames,
                        message = "${e.message ?: "Stream disconnected"} • retrying in ${backoffMs / 1000}s"
                    )
                )
                delay(backoffMs)
            } finally {
                runCatching { conn?.disconnect() }
            }
        }
    }.flowOn(Dispatchers.IO)

    /**
     * Scans a multipart MJPEG byte stream for JPEG SOI (0xFF 0xD8) through EOI (0xFF 0xD9).
     */
    private fun readNextJpegFrame(input: BufferedInputStream, buffer: ByteArrayOutputStream): ByteArray? {
        buffer.reset()
        var prev = -1
        var insideJpeg = false
        var scannedBytes = 0

        while (true) {
            val b = input.read()
            if (b == -1) return null

            if (!insideJpeg) {
                if (prev == 0xFF && b == 0xD8) {
                    insideJpeg = true
                    buffer.write(0xFF)
                    buffer.write(0xD8)
                    prev = -1
                    continue
                }
                prev = b
                scannedBytes++
                if (scannedBytes > MAX_HEADER_SCAN_BYTES) {
                    return null
                }
            } else {
                buffer.write(b)
                if (buffer.size() > MAX_JPEG_FRAME_BYTES) {
                    // Corrupted or runaway frame — abort and let stream parser resync
                    return null
                }
                if (prev == 0xFF && b == 0xD9) {
                    return buffer.toByteArray()
                }
                prev = b
            }
        }
    }

    private const val MAX_HEADER_SCAN_BYTES = 128 * 1024
    private const val MAX_JPEG_FRAME_BYTES = 1024 * 1024
}
