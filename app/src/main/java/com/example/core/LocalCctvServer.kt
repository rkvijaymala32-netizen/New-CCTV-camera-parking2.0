package com.example.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * Embedded LAN HTTP + MJPEG + Local WebRTC Signaling Host.
 * Runs inside ParkWatchCameraService (Foreground Service) so streaming stays alive
 * even when the screen turns off or the app is backgrounded.
 *
 * Uses a monotonic frame sequence counter + monitor lock wait/notifyAll so connected
 * phones and PC browsers receive upright JPEG frames with minimal latency and zero hash collisions.
 */
class LocalCctvServer(
    val port: Int = 8080,
    private val scope: CoroutineScope
) {
    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val _connectedClients = MutableStateFlow(0)
    val connectedClients: StateFlow<Int> = _connectedClients.asStateFlow()

    private val _serverError = MutableStateFlow<String?>(null)
    val serverError: StateFlow<String?> = _serverError.asStateFlow()

    private val frameLock = Object()
    private val latestJpeg = AtomicReference<ByteArray?>(null)
    private val frameSeq = AtomicLong(0L)
    private val latestStatusJson = AtomicReference("""{"mode":"FREE_HOTSPOT_LOCAL","status":"STANDBY"}""")
    private val clientCount = AtomicInteger(0)
    private val activeSockets = CopyOnWriteArraySet<Socket>()
    private val signalInbox = CopyOnWriteArrayList<String>()

    @Volatile
    private var stopRequested = false
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null

    fun updateFrame(jpeg: ByteArray) {
        if (jpeg.isEmpty()) return
        latestJpeg.set(jpeg)
        frameSeq.incrementAndGet()
        synchronized(frameLock) {
            frameLock.notifyAll()
        }
    }

    fun updateStatus(
        cameraName: String,
        fps: Float,
        isRecording: Boolean,
        lastDetection: String,
        localIp: String
    ) {
        val json = JSONObject().apply {
            put("app", "ParkWatch")
            put("mode", "FREE_HOTSPOT_LOCAL")
            put("camera", cameraName)
            put("fps", String.format(Locale.US, "%.1f", fps))
            put("recording", isRecording)
            put("lastDetection", lastDetection)
            put("clients", clientCount.get())
            put("hasFrame", latestJpeg.get() != null)
            put("frameSeq", frameSeq.get())
            put("ip", localIp)
            put("streamUrl", "http://$localIp:$port/stream.mjpg")
            put("cloudUpload", false)
            put("timestampMs", System.currentTimeMillis())
        }
        latestStatusJson.set(json.toString())
    }

    fun start() {
        if (_isRunning.value) return
        stopRequested = false
        _serverError.value = null
        acceptJob?.cancel()
        acceptJob = scope.launch(Dispatchers.IO) {
            var bindAttempts = 0
            while (!stopRequested && bindAttempts < 4) {
                try {
                    val socket = ServerSocket().apply {
                        reuseAddress = true
                        bind(InetSocketAddress("0.0.0.0", port), 16)
                    }
                    serverSocket = socket
                    _isRunning.value = true
                    _serverError.value = null

                    while (!stopRequested && !socket.isClosed) {
                        val client = socket.accept()
                        client.tcpNoDelay = true
                        activeSockets.add(client)
                        scope.launch(Dispatchers.IO) {
                            handleClient(client)
                        }
                    }
                    break
                } catch (e: Exception) {
                    if (stopRequested) break
                    bindAttempts++
                    if (bindAttempts >= 4) {
                        _serverError.value = e.message ?: "Unable to bind local port $port"
                    } else {
                        delay(450L)
                    }
                } finally {
                    runCatching { serverSocket?.close() }
                    serverSocket = null
                }
            }
            _isRunning.value = false
        }
    }

    fun stop() {
        stopRequested = true
        _isRunning.value = false
        acceptJob?.cancel()
        acceptJob = null
        synchronized(frameLock) {
            frameLock.notifyAll()
        }
        runCatching { serverSocket?.close() }
        serverSocket = null
        activeSockets.forEach { sock ->
            runCatching { sock.close() }
        }
        activeSockets.clear()
        clientCount.set(0)
        _connectedClients.value = 0
    }

    private fun handleClient(socket: Socket) {
        try {
            socket.use { s ->
                runCatching {
                    s.soTimeout = 10_000
                    val reader = BufferedReader(InputStreamReader(s.getInputStream()))
                    val requestLine = reader.readLine() ?: return
                    val parts = requestLine.split(" ")
                    val method = parts.getOrNull(0)?.uppercase(Locale.US) ?: "GET"
                    val path = (parts.getOrNull(1) ?: "/").substringBefore("?")

                    var contentLength = 0
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isEmpty()) break
                        if (line.lowercase(Locale.US).startsWith("content-length:")) {
                            contentLength = line.substringAfter(":").trim().toIntOrNull() ?: 0
                        }
                    }

                    val out = BufferedOutputStream(s.getOutputStream(), 32 * 1024)
                    when {
                        path == "/" || path == "/index.html" -> {
                            val html = buildPcMonitorHtml().toByteArray(Charsets.UTF_8)
                            writeResponse(out, method, "200 OK", "text/html; charset=utf-8", html)
                        }
                        path == "/api/status" -> {
                            val bytes = latestStatusJson.get().toByteArray(Charsets.UTF_8)
                            writeResponse(out, method, "200 OK", "application/json", bytes)
                        }
                        path == "/api/signal" && method == "POST" -> {
                            val safeLen = contentLength.coerceIn(0, 32768)
                            val bodyChars = CharArray(safeLen)
                            var readTotal = 0
                            while (readTotal < safeLen) {
                                val r = reader.read(bodyChars, readTotal, safeLen - readTotal)
                                if (r <= 0) break
                                readTotal += r
                            }
                            val payload = String(bodyChars, 0, readTotal)
                            if (payload.isNotBlank()) {
                                signalInbox.add(payload)
                                while (signalInbox.size > 40) signalInbox.removeAt(0)
                            }
                            val ok = """{"stored":true,"queued":${signalInbox.size}}""".toByteArray()
                            writeResponse(out, method, "200 OK", "application/json", ok)
                        }
                        path == "/api/signal" && method == "GET" -> {
                            val arr = JSONArray(signalInbox.toList())
                            writeResponse(out, method, "200 OK", "application/json", arr.toString().toByteArray())
                        }
                        path == "/snapshot.jpg" -> {
                            val frame = latestJpeg.get()
                            if (frame != null) {
                                writeResponse(out, method, "200 OK", "image/jpeg", frame)
                            } else {
                                writeResponse(out, method, "503 Service Unavailable", "text/plain", "Camera warming up".toByteArray())
                            }
                        }
                        path == "/stream.mjpg" -> {
                            if (method == "HEAD") {
                                writeResponse(out, method, "200 OK", "multipart/x-mixed-replace; boundary=$BOUNDARY", ByteArray(0))
                            } else {
                                streamMjpeg(s, out)
                            }
                        }
                        else -> {
                            writeResponse(out, method, "404 Not Found", "text/plain", "Not Found".toByteArray())
                        }
                    }
                }
            }
        } finally {
            activeSockets.remove(socket)
        }
    }

    private fun writeResponse(
        out: BufferedOutputStream,
        method: String,
        status: String,
        contentType: String,
        body: ByteArray
    ) {
        val headers = buildString {
            append("HTTP/1.1 $status\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: ${body.size}\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Cache-Control: no-store, no-cache, must-revalidate, max-age=0\r\n")
            append("Pragma: no-cache\r\n")
            append("Connection: close\r\n\r\n")
        }.toByteArray(Charsets.US_ASCII)
        out.write(headers)
        if (method != "HEAD" && body.isNotEmpty()) {
            out.write(body)
        }
        out.flush()
    }

    private fun streamMjpeg(socket: Socket, out: BufferedOutputStream) {
        // Streaming sockets should not time out waiting between frames
        runCatching { socket.soTimeout = 0 }

        val header = buildString {
            append("HTTP/1.1 200 OK\r\n")
            append("Content-Type: multipart/x-mixed-replace; boundary=$BOUNDARY\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Cache-Control: no-store, no-cache, must-revalidate, pre-check=0, post-check=0, max-age=0\r\n")
            append("Pragma: no-cache\r\n")
            append("Connection: close\r\n\r\n")
        }.toByteArray(Charsets.US_ASCII)
        out.write(header)
        out.flush()

        _connectedClients.value = clientCount.incrementAndGet()
        try {
            var lastSentSeq = -1L
            while (!stopRequested && _isRunning.value && !socket.isClosed) {
                var seq = frameSeq.get()
                if (seq == lastSentSeq) {
                    synchronized(frameLock) {
                        if (frameSeq.get() == lastSentSeq && !stopRequested) {
                            frameLock.wait(600L)
                        }
                    }
                    seq = frameSeq.get()
                }
                val frame = latestJpeg.get() ?: continue
                if (seq == lastSentSeq) continue
                lastSentSeq = seq

                val partHeader = (
                    "--$BOUNDARY\r\n" +
                        "Content-Type: image/jpeg\r\n" +
                        "Content-Length: ${frame.size}\r\n\r\n"
                    ).toByteArray(Charsets.US_ASCII)
                out.write(partHeader)
                out.write(frame)
                out.write("\r\n".toByteArray(Charsets.US_ASCII))
                out.flush()
            }
        } catch (_: Throwable) {
            // Viewer disconnected or socket closed
        } finally {
            _connectedClients.value = clientCount.decrementAndGet().coerceAtLeast(0)
        }
    }

    private fun buildPcMonitorHtml(): String = """
        <!DOCTYPE html>
        <html lang="en">
        <head>
          <meta charset="utf-8" />
          <meta name="viewport" content="width=device-width,initial-scale=1" />
          <title>ParkWatch — Local Hotspot Live CCTV</title>
          <style>
            body { margin:0; background:#0B0E11; color:#F1F5F9; font-family:system-ui,-apple-system,sans-serif; padding:20px; }
            .wrap { max-width:960px; margin:0 auto; }
            .top { display:flex; align-items:center; justify-content:space-between; gap:12px; flex-wrap:wrap; margin-bottom:14px; }
            .badge { background:#062E22; color:#00D68F; padding:6px 12px; border-radius:99px; font-size:12px; font-weight:600; letter-spacing:.06em; }
            .feed-wrap { position:relative; width:100%; background:#14191F; border:1px solid #2B3541; border-radius:16px; overflow:hidden; min-height:240px; display:flex; align-items:center; justify-content:center; }
            .feed { width:100%; max-height:70vh; object-fit:contain; display:block; }
            .meta { display:grid; grid-template-columns:repeat(auto-fit,minmax(160px,1fr)); gap:12px; margin-top:14px; }
            .card { background:#14191F; border:1px solid #2B3541; border-radius:12px; padding:14px; }
            .k { color:#94A3B8; font-size:11px; text-transform:uppercase; letter-spacing:.08em; }
            .v { font-size:18px; font-weight:600; margin-top:6px; color:#00D68F; }
          </style>
        </head>
        <body>
          <div class="wrap">
            <div class="top">
              <h2 style="margin:0;">ParkWatch Live Hotspot Monitor</h2>
              <span class="badge" id="conn">MODE A • FREE LAN</span>
            </div>
            <div class="feed-wrap">
              <img class="feed" id="feed" src="/stream.mjpg" alt="Local CCTV Stream" />
            </div>
            <div class="meta">
              <div class="card"><div class="k">Camera</div><div class="v" id="cam">—</div></div>
              <div class="card"><div class="k">FPS</div><div class="v" id="fps">—</div></div>
              <div class="card"><div class="k">Last Motion</div><div class="v" id="det">—</div></div>
              <div class="card"><div class="k">Cloud Upload</div><div class="v">DISABLED</div></div>
            </div>
          </div>
          <script>
            const feed = document.getElementById('feed');
            const conn = document.getElementById('conn');
            let retryTimer = null;
            function reconnect() {
              clearTimeout(retryTimer);
              conn.textContent = 'RECONNECTING...';
              retryTimer = setTimeout(() => {
                feed.src = '/stream.mjpg?t=' + Date.now();
              }, 1500);
            }
            feed.addEventListener('error', reconnect);
            feed.addEventListener('load', () => { conn.textContent = 'LIVE • LOCAL LAN'; });
            setInterval(async () => {
              try {
                const r = await fetch('/api/status', { cache: 'no-store' });
                const d = await r.json();
                document.getElementById('cam').textContent = d.camera || 'Local Node';
                document.getElementById('fps').textContent = d.fps || '0.0';
                document.getElementById('det').textContent = d.lastDetection || 'Clear';
                if (d.hasFrame) conn.textContent = 'LIVE • ' + (d.clients || 1) + ' VIEWER(S)';
              } catch (_) {
                conn.textContent = 'OFFLINE • RETRYING';
              }
            }, 1500);
          </script>
        </body>
        </html>
    """.trimIndent()

    companion object {
        private const val BOUNDARY = "parkwatch_frame"
    }
}
