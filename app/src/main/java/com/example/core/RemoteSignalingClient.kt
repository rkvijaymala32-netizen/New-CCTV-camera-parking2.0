package com.example.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.util.concurrent.TimeUnit

enum class SignalingConnectionState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    FAILED
}

/**
 * Isolated WebSocket signaling client (OkHttp) for Mode B Remote Access.
 * Exchanges WebRTC SDP offers/answers, ICE candidates, and remote AI alerts via an
 * owner-configured ws:// or wss:// endpoint.
 *
 * Completely isolated from LocalCctvServer & ParkWatchCameraService:
 * any error here NEVER stops Free Hotspot CCTV.
 */
class RemoteSignalingClient(
    private val onSignalMessage: (JSONObject) -> Unit,
    private val onBytesTransferred: (megabytes: Double) -> Unit,
    private val onStateChanged: (SignalingConnectionState, String) -> Unit
) {
    private val _state = MutableStateFlow(SignalingConnectionState.DISCONNECTED)
    val state: StateFlow<SignalingConnectionState> = _state.asStateFlow()

    private val client = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    private var webSocket: WebSocket? = null

    fun connect(rawUrl: String, peerId: String) {
        val clean = rawUrl.trim()
        if (clean.isBlank()) {
            _state.value = SignalingConnectionState.DISCONNECTED
            onStateChanged(SignalingConnectionState.DISCONNECTED, "No signaling URL configured — Local CCTV stays active.")
            return
        }
        val wsUrl = when {
            clean.startsWith("wss://") || clean.startsWith("ws://") -> clean
            clean.startsWith("https://") -> "wss://" + clean.removePrefix("https://")
            clean.startsWith("http://") -> "ws://" + clean.removePrefix("http://")
            else -> "wss://$clean"
        }

        disconnect()
        _state.value = SignalingConnectionState.CONNECTING
        onStateChanged(SignalingConnectionState.CONNECTING, "Connecting to remote signaling…")

        val request = Request.Builder().url(wsUrl).build()
        webSocket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(ws: WebSocket, response: Response) {
                _state.value = SignalingConnectionState.CONNECTED
                val hello = JSONObject().apply {
                    put("type", "register")
                    put("peerId", peerId)
                    put("app", "ParkWatch")
                }.toString()
                ws.send(hello)
                onBytesTransferred(hello.toByteArray().size / (1024.0 * 1024.0))
                onStateChanged(SignalingConnectionState.CONNECTED, "Connected to remote signaling endpoint.")
            }

            override fun onMessage(ws: WebSocket, text: String) {
                onBytesTransferred(text.toByteArray().size / (1024.0 * 1024.0))
                runCatching { JSONObject(text) }.getOrNull()?.let { onSignalMessage(it) }
            }

            override fun onClosing(ws: WebSocket, code: Int, reason: String) {
                ws.close(code, reason)
            }

            override fun onClosed(ws: WebSocket, code: Int, reason: String) {
                _state.value = SignalingConnectionState.DISCONNECTED
                onStateChanged(
                    SignalingConnectionState.DISCONNECTED,
                    "Signaling closed ($code) — Local Hotspot CCTV continues."
                )
            }

            override fun onFailure(ws: WebSocket, t: Throwable, response: Response?) {
                _state.value = SignalingConnectionState.FAILED
                onStateChanged(
                    SignalingConnectionState.FAILED,
                    "Signaling failed (${t.javaClass.simpleName}) — Local Hotspot CCTV unaffected."
                )
            }
        })
    }

    fun sendRemoteAlert(cameraName: String, label: String, confidence: Float): Boolean {
        val ws = webSocket ?: return false
        val payload = JSONObject().apply {
            put("type", "ai_alert")
            put("camera", cameraName)
            put("label", label)
            put("confidence", confidence)
            put("timestampMs", System.currentTimeMillis())
        }.toString()
        val sent = ws.send(payload)
        if (sent) {
            onBytesTransferred(payload.toByteArray().size / (1024.0 * 1024.0))
        }
        return sent
    }

    fun disconnect() {
        runCatching { webSocket?.close(1000, "Client closed") }
        webSocket = null
        _state.value = SignalingConnectionState.DISCONNECTED
    }
}
