package com.example.ui.screens

import android.net.Uri
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Pets
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.core.MediaUtils
import com.example.data.DetectionEventEntity
import com.example.data.RecordingEntity
import com.example.ui.ParkWatchViewModel
import com.example.ui.components.ConsoleCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.TelemetryMetricCard
import com.example.ui.theme.HairlineBezel
import com.example.ui.theme.ObsidianSlate
import com.example.ui.theme.RadarCyan
import com.example.ui.theme.RadarCyanContainer
import com.example.ui.theme.RecCrimson
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SignalEmeraldContainer
import com.example.ui.theme.SteelPanel
import com.example.ui.theme.TelemetryAmber
import com.example.ui.theme.TelemetryAmberContainer
import java.io.File

@Composable
fun ClipsScreen(
    viewModel: ParkWatchViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val recordings by viewModel.recordings.collectAsStateWithLifecycle()
    val detections by viewModel.recentDetections.collectAsStateWithLifecycle()

    var sectionTab by remember { mutableIntStateOf(0) } // 0 = Clips, 1 = Events
    var activeFilter by remember { mutableStateOf("ALL") }
    var playingRecording by remember { mutableStateOf<RecordingEntity?>(null) }

    val filteredClips = remember(recordings, activeFilter) {
        if (activeFilter == "ALL") recordings
        else recordings.filter { it.detectionTag.equals(activeFilter, ignoreCase = true) }
    }

    val totalBytes = remember(recordings) { recordings.sumOf { it.fileSizeBytes } }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                SectionHeader(
                    title = "Local Vault & Alerts",
                    subtitle = "100% on-device storage — zero cloud video upload",
                    trailing = {
                        StatusPill(
                            label = "LOCAL ONLY",
                            accentColor = SignalEmerald,
                            containerColor = SignalEmeraldContainer
                        )
                    }
                )
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TelemetryMetricCard(
                        label = "Saved Clips",
                        value = "${recordings.size}",
                        accent = SignalEmerald,
                        icon = Icons.Outlined.VideoLibrary,
                        footnote = MediaUtils.formatFileSize(totalBytes),
                        modifier = Modifier.weight(1f)
                    )
                    TelemetryMetricCard(
                        label = "AI Events",
                        value = "${detections.size}",
                        accent = RadarCyan,
                        icon = Icons.Outlined.History,
                        footnote = "Hindi & English TTS",
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            item {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = sectionTab == 0,
                        onClick = { sectionTab = 0 },
                        shape = SegmentedButtonDefaults.itemShape(0, 2),
                        modifier = Modifier.testTag("clips_subtab_videos"),
                        colors = SegmentedButtonDefaults.colors(
                            activeContainerColor = SignalEmeraldContainer,
                            activeContentColor = SignalEmerald,
                            inactiveContainerColor = SteelPanel,
                            inactiveContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    ) {
                        Text("Recordings (${recordings.size})", maxLines = 1)
                    }
                    SegmentedButton(
                        selected = sectionTab == 1,
                        onClick = { sectionTab = 1 },
                        shape = SegmentedButtonDefaults.itemShape(1, 2),
                        modifier = Modifier.testTag("clips_subtab_events"),
                        colors = SegmentedButtonDefaults.colors(
                            activeContainerColor = RadarCyanContainer,
                            activeContentColor = RadarCyan,
                            inactiveContainerColor = SteelPanel,
                            inactiveContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    ) {
                        Text("AI Timeline (${detections.size})", maxLines = 1)
                    }
                }
            }

            if (sectionTab == 0) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("ALL", "VEHICLE", "PERSON", "ANIMAL", "MANUAL").forEach { tag ->
                            FilterChip(
                                selected = activeFilter == tag,
                                onClick = { activeFilter = tag },
                                label = { Text(tag) },
                                modifier = Modifier.testTag("clip_filter_${tag.lowercase()}"),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = SignalEmeraldContainer,
                                    selectedLabelColor = SignalEmerald
                                )
                            )
                        }
                    }
                }

                if (filteredClips.isEmpty()) {
                    item {
                        val previewPainter = if (LocalInspectionMode.current) {
                            painterResource(R.drawable.img_empty_clips_1798202603369)
                        } else null
                        ConsoleCard {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                AsyncImage(
                                    model = R.drawable.img_empty_clips_1798202603369,
                                    contentDescription = "No local clips illustration",
                                    placeholder = previewPainter,
                                    error = previewPainter,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth(0.75f)
                                        .aspectRatio(4f / 3f)
                                        .clip(RoundedCornerShape(16.dp))
                                )
                                Text(
                                    text = "No local recordings yet",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Open Hotspot → Start Camera → Record MP4. Clips stay safely on your phone and can be shared straight to WhatsApp.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    items(filteredClips, key = { it.id }) { clip ->
                        RecordingCard(
                            recording = clip,
                            onPlay = { playingRecording = clip },
                            onShareWhatsApp = {
                                val caption = "ParkWatch CCTV Alert (${clip.detectionTag}) • ${clip.cameraName} • ${MediaUtils.formatTimestamp(clip.timestampMs)}"
                                val result = MediaUtils.shareToWhatsApp(context, clip.filePath, caption)
                                result.onSuccess { viewModel.notify(it) }
                                    .onFailure { viewModel.notify(it.message ?: "Unable to share clip.") }
                            },
                            onDelete = { viewModel.deleteRecording(clip) }
                        )
                    }
                }
            } else {
                if (detections.isNotEmpty()) {
                    item {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(
                                onClick = { viewModel.clearDetections() },
                                modifier = Modifier.testTag("clear_detections_button")
                            ) {
                                Text("Clear Log", color = RecCrimson)
                            }
                        }
                    }
                }
                if (detections.isEmpty()) {
                    item {
                        ConsoleCard {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.History,
                                    contentDescription = "No detection events",
                                    tint = RadarCyan,
                                    modifier = Modifier.size(36.dp)
                                )
                                Text(
                                    "No AI events recorded yet",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    "Trigger the live Camera Node or tap Test Voice Alert on the Hotspot tab to log vehicle, person, or animal events.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    items(detections, key = { it.id }) { event ->
                        DetectionEventCard(event)
                    }
                }
            }

            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = SteelPanel,
                    border = BorderStroke(1.dp, HairlineBezel),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Outlined.Storage, null, tint = SignalEmerald, modifier = Modifier.size(18.dp))
                        Icon(Icons.Outlined.Lock, null, tint = SignalEmerald, modifier = Modifier.size(18.dp))
                        Text(
                            text = "Stored in app-private Movies/ParkWatch folder. No cloud bucket, no owner storage charges.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item { Spacer(Modifier.height(12.dp)) }
        }
    }

    playingRecording?.let { clip ->
        LocalVideoPlayerDialog(
            recording = clip,
            onDismiss = { playingRecording = null },
            onShareWhatsApp = {
                val caption = "ParkWatch CCTV Alert (${clip.detectionTag}) • ${clip.cameraName}"
                val result = MediaUtils.shareToWhatsApp(context, clip.filePath, caption)
                result.onSuccess { viewModel.notify(it) }
                    .onFailure { viewModel.notify(it.message ?: "Unable to share clip.") }
            }
        )
    }
}

@Composable
private fun RecordingCard(
    recording: RecordingEntity,
    onPlay: () -> Unit,
    onShareWhatsApp: () -> Unit,
    onDelete: () -> Unit
) {
    val (accent, container) = when (recording.detectionTag.uppercase()) {
        "VEHICLE" -> SignalEmerald to SignalEmeraldContainer
        "PERSON" -> RadarCyan to RadarCyanContainer
        "ANIMAL" -> TelemetryAmber to TelemetryAmberContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant to SteelPanel
    }

    ConsoleCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = recording.cameraName,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${MediaUtils.formatTimestamp(recording.timestampMs)} • ${MediaUtils.formatDuration(recording.durationSeconds)} • ${MediaUtils.formatFileSize(recording.fileSizeBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                StatusPill(
                    label = recording.detectionTag,
                    accentColor = accent,
                    containerColor = container,
                    showDot = false
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onPlay,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SignalEmerald,
                        contentColor = ObsidianSlate
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f).testTag("play_clip_${recording.id}")
                ) {
                    Icon(Icons.Outlined.PlayArrow, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Play")
                }
                OutlinedButton(
                    onClick = onShareWhatsApp,
                    border = BorderStroke(1.dp, SignalEmerald.copy(alpha = 0.5f)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1.3f).testTag("share_whatsapp_${recording.id}")
                ) {
                    Icon(Icons.Outlined.Share, null, tint = SignalEmerald, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("WhatsApp", color = SignalEmerald, maxLines = 1)
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag("delete_clip_${recording.id}")
                ) {
                    Icon(Icons.Outlined.DeleteOutline, "Delete local clip", tint = RecCrimson)
                }
            }
        }
    }
}

@Composable
private fun DetectionEventCard(event: DetectionEventEntity) {
    val icon = when (event.label.uppercase()) {
        "VEHICLE" -> Icons.Outlined.DirectionsCar
        "PERSON" -> Icons.Outlined.Person
        else -> Icons.Outlined.Pets
    }
    val accent = when (event.label.uppercase()) {
        "VEHICLE" -> SignalEmerald
        "PERSON" -> RadarCyan
        else -> TelemetryAmber
    }
    ConsoleCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                color = accent.copy(alpha = 0.14f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.size(44.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = event.label, tint = accent, modifier = Modifier.size(22.dp))
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = event.summaryText,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${MediaUtils.formatTimestamp(event.timestampMs)} • Voice: ${event.spokenLanguage} • ${(event.confidence * 100).toInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun LocalVideoPlayerDialog(
    recording: RecordingEntity,
    onDismiss: () -> Unit,
    onShareWhatsApp: () -> Unit
) {
    val fileExists = remember(recording.filePath) { File(recording.filePath).exists() }
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = SteelPanel,
            border = BorderStroke(1.dp, HairlineBezel),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            recording.cameraName,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            "${recording.detectionTag} • ${MediaUtils.formatFileSize(recording.fileSizeBytes)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Outlined.Close, "Close video player", tint = Color.White)
                    }
                }

                if (fileExists) {
                    AndroidView(
                        factory = { ctx ->
                            VideoView(ctx).apply {
                                setMediaController(MediaController(ctx).also { it.setAnchorView(this) })
                                setVideoURI(Uri.fromFile(File(recording.filePath)))
                                setOnPreparedListener { mp ->
                                    mp.isLooping = false
                                    start()
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(4f / 3f)
                            .clip(RoundedCornerShape(14.dp))
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "Local file not found on disk.",
                            color = RecCrimson,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }

                Button(
                    onClick = onShareWhatsApp,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SignalEmerald,
                        contentColor = ObsidianSlate
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Outlined.Share, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Share Clip to WhatsApp")
                }
            }
        }
    }
}
