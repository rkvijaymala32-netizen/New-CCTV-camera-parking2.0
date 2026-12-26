package com.example.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class ProbeResult(
    val reachable: Boolean,
    val statusText: String,
    val cameraName: String? = null,
    val fps: String? = null
)

object LanCameraProbe {
    private val client = OkHttpClient.Builder()
        .connectTimeout(2500, TimeUnit.MILLISECONDS)
        .readTimeout(2500, TimeUnit.MILLISECONDS)
        .build()

    suspend fun probe(baseOrStreamUrl: String): ProbeResult = withContext(Dispatchers.IO) {
        val clean = baseOrStreamUrl.trim().trimEnd('/')
        if (clean.isBlank()) {
            return@withContext ProbeResult(false, "NO URL")
        }
        val normalized = when {
            clean.startsWith("http://") || clean.startsWith("https://") -> clean
            else -> "http://$clean"
        }
        val statusUrl = when {
            normalized.endsWith("/api/status") -> normalized
            normalized.endsWith("/stream.mjpg") -> normalized.removeSuffix("/stream.mjpg") + "/api/status"
            else -> "$normalized/api/status"
        }

        return@withContext runCatching {
            val req = Request.Builder().url(statusUrl).get().build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val body = resp.body?.string().orEmpty()
                    val json = runCatching { JSONObject(body) }.getOrNull()
                    ProbeResult(
                        reachable = true,
                        statusText = "ONLINE",
                        cameraName = json?.optString("camera")?.takeIf { it.isNotBlank() },
                        fps = json?.optString("fps")?.takeIf { it.isNotBlank() }
                    )
                } else {
                    ProbeResult(false, "HTTP ${resp.code}")
                }
            }
        }.getOrElse {
            ProbeResult(false, "UNREACHABLE")
        }
    }
}
