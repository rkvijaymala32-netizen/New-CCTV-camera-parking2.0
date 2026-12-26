package com.example.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

enum class OperatingScenario(
    val title: String,
    val conditionLabel: String,
    val behaviorLabel: String
) {
    NO_SERVER_PURCHASED(
        title = "No Server Purchased",
        conditionLabel = "No remote server configured",
        behaviorLabel = "Free Hotspot CCTV runs"
    ),
    NO_INTERNET(
        title = "No Internet",
        conditionLabel = "Device is offline",
        behaviorLabel = "Free Local CCTV runs"
    ),
    NO_REMOTE_LICENSE(
        title = "No Remote License",
        conditionLabel = "License not purchased/verified",
        behaviorLabel = "Local CCTV keeps running"
    ),
    REMOTE_ACTIVE(
        title = "Remote Enabled",
        conditionLabel = "Server + License active & reachable",
        behaviorLabel = "Watch CCTV over internet"
    ),
    REMOTE_SERVER_DOWN(
        title = "Remote Server Down",
        conditionLabel = "Remote endpoint unreachable",
        behaviorLabel = "Local Hotspot CCTV stays ON"
    )
}

data class OperatingPolicySnapshot(
    val activeScenario: OperatingScenario,
    val localHotspotAllowed: Boolean = true, // ALWAYS true in every scenario
    val remoteInternetReady: Boolean = false,
    val statusSummary: String
)

object OperatingModePolicy {
    /**
     * Deterministic fail-safe policy evaluator.
     * Local Hotspot CCTV (Mode A) is unconditionally allowed and isolated across ALL 5 scenarios.
     */
    fun evaluate(
        hasInternet: Boolean,
        remoteServerUrl: String,
        hasActiveLicense: Boolean,
        remoteServerReachable: Boolean?
    ): OperatingPolicySnapshot {
        val hasServer = remoteServerUrl.trim().isNotBlank()

        return when {
            !hasServer -> OperatingPolicySnapshot(
                activeScenario = OperatingScenario.NO_SERVER_PURCHASED,
                localHotspotAllowed = true,
                remoteInternetReady = false,
                statusSummary = "No server configured — Free Hotspot CCTV runs offline."
            )
            !hasInternet -> OperatingPolicySnapshot(
                activeScenario = OperatingScenario.NO_INTERNET,
                localHotspotAllowed = true,
                remoteInternetReady = false,
                statusSummary = "No internet — Free Local CCTV continues uninterrupted."
            )
            !hasActiveLicense -> OperatingPolicySnapshot(
                activeScenario = OperatingScenario.NO_REMOTE_LICENSE,
                localHotspotAllowed = true,
                remoteInternetReady = false,
                statusSummary = "No active Remote license — Local CCTV stays free & active."
            )
            remoteServerReachable == false -> OperatingPolicySnapshot(
                activeScenario = OperatingScenario.REMOTE_SERVER_DOWN,
                localHotspotAllowed = true,
                remoteInternetReady = false,
                statusSummary = "Remote server unreachable — Local Hotspot CCTV is NOT stopped."
            )
            else -> OperatingPolicySnapshot(
                activeScenario = OperatingScenario.REMOTE_ACTIVE,
                localHotspotAllowed = true,
                remoteInternetReady = true,
                statusSummary = if (remoteServerReachable == true) {
                    "Remote server reachable — Internet & Local CCTV both ready."
                } else {
                    "Remote configured — Tap Check Server to verify endpoint health."
                }
            )
        }
    }
}

data class RemoteHealthResult(
    val reachable: Boolean,
    val statusMessage: String
)

/**
 * Isolated health probe for the optional remote signaling endpoint.
 * Never throws, never touches LocalCctvServer or ParkWatchCameraService.
 */
object RemoteServerProbe {
    private val client = OkHttpClient.Builder()
        .connectTimeout(3000, TimeUnit.MILLISECONDS)
        .readTimeout(3000, TimeUnit.MILLISECONDS)
        .build()

    suspend fun checkHealth(rawUrl: String): RemoteHealthResult = withContext(Dispatchers.IO) {
        val clean = rawUrl.trim()
        if (clean.isBlank()) {
            return@withContext RemoteHealthResult(false, "No remote server configured.")
        }
        val normalized = when {
            clean.startsWith("https://") || clean.startsWith("http://") -> clean
            clean.startsWith("wss://") -> "https://" + clean.removePrefix("wss://")
            clean.startsWith("ws://") -> "http://" + clean.removePrefix("ws://")
            else -> "https://$clean"
        }
        return@withContext runCatching {
            val req = Request.Builder().url(normalized).head().build()
            client.newCall(req).execute().use { resp ->
                if (resp.code in 200..499) {
                    RemoteHealthResult(true, "Reachable (HTTP ${resp.code})")
                } else {
                    RemoteHealthResult(false, "Server error HTTP ${resp.code} — Local CCTV unaffected")
                }
            }
        }.getOrElse { ex ->
            RemoteHealthResult(
                false,
                "Unreachable (${ex.javaClass.simpleName}) — Local Hotspot CCTV stays ON"
            )
        }
    }
}
