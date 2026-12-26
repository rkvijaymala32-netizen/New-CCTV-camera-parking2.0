package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.VideocamOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.core.MjpegConnectionPhase
import com.example.core.MjpegStreamClient
import com.example.ui.theme.HairlineBezel
import com.example.ui.theme.ObsidianSlate
import com.example.ui.theme.RadarCyan
import com.example.ui.theme.RecCrimson
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SignalEmeraldContainer
import com.example.ui.theme.SteelPanel
import com.example.ui.theme.TelemetryAmber
import com.example.ui.theme.TelemetryAmberContainer
import kotlinx.coroutines.flow.collectLatest
import java.util.Locale

/**
 * Real in-app MJPEG live video viewer for the second Android phone over Wi-Fi Hotspot.
 * Displays actual decoded JPEG frames received from http://<host-ip>:8080/stream.mjpg.
 * Shows honest connection/reconnection status if the host is unavailable — zero fake video.
 */
@Composable
fun MjpegLiveViewerCard(
    cameraName: String,
    streamUrl: String,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    var reconnectKey by remember { mutableIntStateOf(0) }
    var phase by remember { mutableStateOf(MjpegConnectionPhase.CONNECTING) }
    var currentFrame by remember { mutableStateOf<ImageBitmap?>(null) }
    var fps by remember { mutableStateOf(0f) }
    var bitrateKbps by remember { mutableStateOf(0f) }
    var totalFrames by remember { mutableStateOf(0L) }
    var statusMessage by remember { mutableStateOf("Connecting…") }
    var showFullscreen by remember { mutableStateOf(false) }

    LaunchedEffect(streamUrl, reconnectKey) {
        currentFrame = null
        phase = MjpegConnectionPhase.CONNECTING
        statusMessage = "Connecting to $streamUrl…"
        MjpegStreamClient.observeStream(streamUrl).collectLatest { event ->
            phase = event.phase
            if (event.frame != null) {
                currentFrame = event.frame
            }
            fps = event.fps
            bitrateKbps = event.bitrateKbps
            totalFrames = event.totalFrames
            statusMessage = event.message
        }
    }

    val (badgeText, badgeAccent, badgeBg) = when (phase) {
        MjpegConnectionPhase.LIVE -> Triple(
            String.format(Locale.US, "LIVE • %.1f FPS", fps),
            SignalEmerald,
            SignalEmeraldContainer
        )
        MjpegConnectionPhase.CONNECTING -> Triple("CONNECTING", RadarCyan, SteelPanel)
        MjpegConnectionPhase.RECONNECTING -> Triple("RECONNECTING", TelemetryAmber, TelemetryAmberContainer)
        MjpegConnectionPhase.ERROR -> Triple("OFFLINE", RecCrimson, SteelPanel)
    }

    ConsoleCard(
        modifier = modifier,
        borderColor = if (phase == MjpegConnectionPhase.LIVE) SignalEmerald.copy(alpha = 0.55f) else HairlineBezel
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = cameraName,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = MjpegStreamClient.normalizeStreamUrl(streamUrl),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = { reconnectKey++ },
                    modifier = Modifier.testTag("viewer_reconnect_button")
                ) {
                    Icon(Icons.Outlined.Refresh, contentDescription = "Reconnect video stream", tint = SignalEmerald)
                }
                IconButton(
                    onClick = { showFullscreen = true },
                    modifier = Modifier.testTag("viewer_fullscreen_button")
                ) {
                    Icon(Icons.Outlined.Fullscreen, contentDescription = "Open fullscreen live view", tint = Color.White)
                }
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.testTag("viewer_close_button")
                ) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close live video viewer", tint = Color.White)
                }
            }

            LiveStreamSurface(
                frame = currentFrame,
                phase = phase,
                statusMessage = statusMessage,
                badgeText = badgeText,
                badgeAccent = badgeAccent,
                badgeBg = badgeBg,
                bitrateKbps = bitrateKbps,
                totalFrames = totalFrames,
                onRetry = { reconnectKey++ },
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(4f / 3f)
                    .clip(RoundedCornerShape(14.dp))
            )
        }
    }

    if (showFullscreen) {
        Dialog(
            onDismissRequest = { showFullscreen = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(ObsidianSlate)
                    .padding(12.dp)
            ) {
                LiveStreamSurface(
                    frame = currentFrame,
                    phase = phase,
                    statusMessage = statusMessage,
                    badgeText = badgeText,
                    badgeAccent = badgeAccent,
                    badgeBg = badgeBg,
                    bitrateKbps = bitrateKbps,
                    totalFrames = totalFrames,
                    onRetry = { reconnectKey++ },
                    modifier = Modifier.fillMaxSize()
                )
                IconButton(
                    onClick = { showFullscreen = false },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .background(ObsidianSlate.copy(alpha = 0.72f), RoundedCornerShape(999.dp))
                ) {
                    Icon(Icons.Outlined.Close, contentDescription = "Exit fullscreen", tint = Color.White)
                }
            }
        }
    }
}

@Composable
private fun LiveStreamSurface(
    frame: ImageBitmap?,
    phase: MjpegConnectionPhase,
    statusMessage: String,
    badgeText: String,
    badgeAccent: Color,
    badgeBg: Color,
    bitrateKbps: Float,
    totalFrames: Long,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.background(ObsidianSlate),
        contentAlignment = Alignment.Center
    ) {
        if (frame != null) {
            Image(
                bitmap = frame,
                contentDescription = "Live CCTV camera video feed",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (phase == MjpegConnectionPhase.CONNECTING || phase == MjpegConnectionPhase.RECONNECTING) {
                    CircularProgressIndicator(
                        color = badgeAccent,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(34.dp)
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.VideocamOff,
                        contentDescription = "Stream unavailable",
                        tint = RecCrimson,
                        modifier = Modifier.size(36.dp)
                    )
                }
                Text(
                    text = statusMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                TextButton(onClick = onRetry) {
                    Icon(Icons.Outlined.Refresh, null, tint = SignalEmerald, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Retry Now", color = SignalEmerald)
                }
            }
        }

        // Top-left live telemetry badge
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            StatusPill(
                label = badgeText,
                accentColor = badgeAccent,
                containerColor = badgeBg.copy(alpha = 0.9f)
            )
            if (phase == MjpegConnectionPhase.LIVE) {
                StatusPill(
                    label = String.format(Locale.US, "%.0f kbps", bitrateKbps),
                    accentColor = Color.White,
                    containerColor = ObsidianSlate.copy(alpha = 0.78f),
                    showDot = false
                )
            }
        }

        // Bottom-left real frame counter
        if (totalFrames > 0L) {
            Surface(
                color = ObsidianSlate.copy(alpha = 0.76f),
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, HairlineBezel),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(10.dp)
            ) {
                Text(
                    text = "Frames: $totalFrames • LAN MJPEG",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFCBD5E1),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }
}
