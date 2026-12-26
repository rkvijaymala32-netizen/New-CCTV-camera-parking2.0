package com.example.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Cameraswitch
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.FiberManualRecord
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Pets
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.CameraRuntimeBus
import com.example.core.DetectedBox
import com.example.core.MediaUtils
import com.example.data.CameraEntity
import com.example.ui.ParkWatchViewModel
import com.example.ui.components.ConsoleCard
import com.example.ui.components.FailSafeStatusStrip
import com.example.ui.components.HeroBannerCard
import com.example.ui.components.MjpegLiveViewerCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.HairlineBezel
import com.example.ui.theme.ObsidianSlate
import com.example.ui.theme.RadarCyan
import com.example.ui.theme.RecCrimson
import com.example.ui.theme.RecCrimsonContainer
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SignalEmeraldContainer
import com.example.ui.theme.SteelPanel
import com.example.ui.theme.TelemetryAmber
import java.util.Locale

@Composable
fun HotspotCameraScreen(
    viewModel: ParkWatchViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val live by viewModel.live.collectAsStateWithLifecycle()
    val settings by viewModel.ownerSettings.collectAsStateWithLifecycle()
    val localCameras by viewModel.localCameras.collectAsStateWithLifecycle()
    val operatingPolicy by viewModel.operatingPolicy.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Camera Node, 1 = LAN Live Viewer
    var watchingCamera by remember { mutableStateOf<CameraEntity?>(null) }
    var showAddCameraDialog by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var hasAudioPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        hasCameraPermission = grants[Manifest.permission.CAMERA] == true || hasCameraPermission
        hasAudioPermission = grants[Manifest.permission.RECORD_AUDIO] == true || hasAudioPermission
        if (hasCameraPermission) {
            viewModel.startCameraNode()
        } else {
            viewModel.notify("Camera permission is needed for live CCTV streaming.")
        }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                HeroBannerCard(
                    imageRes = R.drawable.img_hotspot_hero_1798202603611,
                    contentDescription = "Dark parking garage monitored by local hotspot CCTV",
                    badgeLabel = "MODE A • FREE • 100% LOCAL",
                    badgeAccent = SignalEmerald,
                    badgeContainer = SignalEmeraldContainer,
                    title = "Hotspot CCTV",
                    subtitle = "No router, no internet, no monthly fee. Live streaming & recording run directly on your hotspot."
                )
            }

            item {
                FailSafeStatusStrip(snapshot = operatingPolicy)
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusPill(
                        label = live.networkStatus.transportLabel,
                        accentColor = SignalEmerald,
                        containerColor = SignalEmeraldContainer
                    )
                    StatusPill(
                        label = "IP ${live.networkStatus.localIpv4}",
                        accentColor = RadarCyan,
                        containerColor = SteelPanel,
                        showDot = false
                    )
                    Spacer(Modifier.weight(1f))
                    IconButton(
                        onClick = { viewModel.refreshNetworkStatus() },
                        modifier = Modifier.testTag("refresh_network_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = "Refresh local IP and hotspot status",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        shape = SegmentedButtonDefaults.itemShape(0, 2),
                        modifier = Modifier.testTag("tab_camera_node"),
                        colors = SegmentedButtonDefaults.colors(
                            activeContainerColor = SignalEmeraldContainer,
                            activeContentColor = SignalEmerald,
                            inactiveContainerColor = SteelPanel,
                            inactiveContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    ) {
                        Text("Camera Node", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    SegmentedButton(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        shape = SegmentedButtonDefaults.itemShape(1, 2),
                        modifier = Modifier.testTag("tab_local_viewer"),
                        colors = SegmentedButtonDefaults.colors(
                            activeContainerColor = SignalEmeraldContainer,
                            activeContentColor = SignalEmerald,
                            inactiveContainerColor = SteelPanel,
                            inactiveContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    ) {
                        Text(
                            "Watch LAN (${localCameras.size})",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (selectedTab == 0) {
                item {
                    ConsoleCard {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = live.localNodeName,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = if (live.cameraNodeActive) {
                                            "Foreground Service ON • ${String.format(Locale.US, "%.1f", live.currentFps)} FPS • ${live.connectedViewers} viewer(s)"
                                        } else {
                                            "Ready to broadcast upright video over local Wi-Fi Hotspot"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                TextButton(
                                    onClick = { showRenameDialog = true },
                                    modifier = Modifier.testTag("rename_node_button")
                                ) {
                                    Text("Rename", color = SignalEmerald)
                                }
                            }

                            // Live Service-Backed CameraX Preview + Motion Overlay
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(4f / 3f)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(ObsidianSlate),
                                contentAlignment = Alignment.Center
                            ) {
                                if (live.cameraNodeActive && hasCameraPermission) {
                                    ServiceAttachedPreview(
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    DetectionOverlayCanvas(
                                        boxes = live.detectedBoxes,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    Row(
                                        modifier = Modifier
                                            .align(Alignment.TopStart)
                                            .padding(10.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        StatusPill(
                                            label = if (live.isRecording) {
                                                "REC ${MediaUtils.formatDuration(live.recordingSeconds)}"
                                            } else {
                                                "LIVE • FGS ON"
                                            },
                                            accentColor = if (live.isRecording) RecCrimson else SignalEmerald,
                                            containerColor = if (live.isRecording) RecCrimsonContainer else ObsidianSlate.copy(alpha = 0.82f)
                                        )
                                        if (live.lastDetectionSummary != "Clear") {
                                            StatusPill(
                                                label = live.lastDetectionSummary.uppercase(),
                                                accentColor = TelemetryAmber,
                                                containerColor = ObsidianSlate.copy(alpha = 0.85f),
                                                showDot = false
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = { viewModel.toggleLensFacing() },
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(8.dp)
                                            .background(ObsidianSlate.copy(alpha = 0.65f), CircleShape)
                                            .testTag("switch_lens_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Cameraswitch,
                                            contentDescription = "Switch front or rear camera",
                                            tint = Color.White
                                        )
                                    }
                                } else {
                                    Column(
                                        modifier = Modifier.padding(24.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Surface(
                                            color = SignalEmeraldContainer,
                                            shape = CircleShape,
                                            modifier = Modifier.size(64.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = Icons.Outlined.Videocam,
                                                    contentDescription = "Camera node standby",
                                                    tint = SignalEmerald,
                                                    modifier = Modifier.size(32.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            text = if (hasCameraPermission) {
                                                "Tap Start Camera to launch the background-safe CCTV camera node & MJPEG server."
                                            } else {
                                                "Grant Camera access to run live on-device streaming and local MP4 recording."
                                            },
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }

                            if (live.cameraError != null) {
                                Text(
                                    text = "Camera notice: ${live.cameraError}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = RecCrimson
                                )
                            }

                            // Primary Action Controls
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    onClick = {
                                        if (live.cameraNodeActive) {
                                            viewModel.stopCameraNode()
                                        } else if (hasCameraPermission) {
                                            viewModel.startCameraNode()
                                        } else {
                                            val perms = buildList {
                                                add(Manifest.permission.CAMERA)
                                                add(Manifest.permission.RECORD_AUDIO)
                                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                                    add(Manifest.permission.POST_NOTIFICATIONS)
                                                }
                                            }.toTypedArray()
                                            permissionLauncher.launch(perms)
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(50.dp)
                                        .testTag("toggle_camera_node_button"),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (live.cameraNodeActive) SteelPanel else SignalEmerald,
                                        contentColor = if (live.cameraNodeActive) Color.White else ObsidianSlate
                                    ),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Icon(
                                        imageVector = if (live.cameraNodeActive) Icons.Outlined.Stop else Icons.Outlined.Videocam,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(if (live.cameraNodeActive) "Stop Node" else "Start Camera")
                                }

                                Button(
                                    onClick = { viewModel.toggleRecording(withAudio = hasAudioPermission) },
                                    enabled = live.cameraNodeActive && hasCameraPermission,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(50.dp)
                                        .testTag("record_clip_button"),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (live.isRecording) RecCrimson else SteelPanel,
                                        contentColor = Color.White,
                                        disabledContainerColor = SteelPanel.copy(alpha = 0.45f)
                                    ),
                                    border = BorderStroke(1.dp, if (live.isRecording) RecCrimson else HairlineBezel),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Icon(
                                        imageVector = if (live.isRecording) Icons.Outlined.Stop else Icons.Outlined.FiberManualRecord,
                                        contentDescription = null,
                                        tint = if (live.isRecording) Color.White else RecCrimson,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        if (live.isRecording) {
                                            "Stop ${MediaUtils.formatDuration(live.recordingSeconds)}"
                                        } else {
                                            "Record MP4"
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // Local Computer & Second-Phone Streaming Server Card
                item {
                    val baseUrl = "http://${live.networkStatus.localIpv4}:8080"
                    ConsoleCard(
                        borderColor = if (live.localServerRunning) SignalEmerald.copy(alpha = 0.45f) else HairlineBezel
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            SectionHeader(
                                title = "Hotspot Stream & PC Monitor",
                                subtitle = "Enter this address on your second phone (Watch LAN) or PC browser",
                                trailing = {
                                    Switch(
                                        checked = live.localServerRunning,
                                        onCheckedChange = {
                                            if (!live.cameraNodeActive && !hasCameraPermission) {
                                                val perms = buildList {
                                                    add(Manifest.permission.CAMERA)
                                                    add(Manifest.permission.RECORD_AUDIO)
                                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                                        add(Manifest.permission.POST_NOTIFICATIONS)
                                                    }
                                                }.toTypedArray()
                                                permissionLauncher.launch(perms)
                                            } else {
                                                viewModel.toggleLocalServer()
                                            }
                                        },
                                        modifier = Modifier.testTag("toggle_lan_server_switch"),
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = ObsidianSlate,
                                            checkedTrackColor = SignalEmerald
                                        )
                                    )
                                }
                            )
                            Surface(
                                color = ObsidianSlate,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, HairlineBezel)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Computer,
                                        contentDescription = "PC monitor URL",
                                        tint = if (live.localServerRunning) SignalEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = baseUrl,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (live.localServerRunning) SignalEmerald else MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = if (live.localServerRunning) {
                                                "Live MJPEG at $baseUrl/stream.mjpg • ${live.connectedViewers} viewer(s)"
                                            } else {
                                                "Starts automatically with Start Camera"
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                            cm.setPrimaryClip(ClipData.newPlainText("ParkWatch LAN URL", baseUrl))
                                            viewModel.notify("Copied $baseUrl")
                                        },
                                        modifier = Modifier.testTag("copy_lan_url_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.ContentCopy,
                                            contentDescription = "Copy local monitoring URL",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                            if (live.serverError != null) {
                                Text(
                                    text = "Server notice: ${live.serverError}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = RecCrimson
                                )
                            }
                        }
                    }
                }

                // On-Device Motion Heuristic & Hindi/English Voice Alerts
                item {
                    ConsoleCard {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            SectionHeader(
                                title = "Motion Alerts & Voice (EN / HI)",
                                subtitle = "On-device ML Kit neural classifier + motion box (100% offline)",
                                trailing = {
                                    Switch(
                                        checked = settings.voiceAlertsEnabled,
                                        onCheckedChange = { enabled ->
                                            viewModel.updateDetectionSettings { it.copy(voiceAlertsEnabled = enabled) }
                                        },
                                        modifier = Modifier.testTag("toggle_voice_alerts_switch"),
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = ObsidianSlate,
                                            checkedTrackColor = SignalEmerald
                                        )
                                    )
                                }
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilterChip(
                                    selected = settings.detectVehicles,
                                    onClick = {
                                        viewModel.updateDetectionSettings { it.copy(detectVehicles = !it.detectVehicles) }
                                    },
                                    label = { Text("Vehicle") },
                                    leadingIcon = { Icon(Icons.Outlined.DirectionsCar, null, modifier = Modifier.size(16.dp)) },
                                    modifier = Modifier.testTag("chip_detect_vehicle"),
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = SignalEmeraldContainer,
                                        selectedLabelColor = SignalEmerald,
                                        selectedLeadingIconColor = SignalEmerald
                                    )
                                )
                                FilterChip(
                                    selected = settings.detectPersons,
                                    onClick = {
                                        viewModel.updateDetectionSettings { it.copy(detectPersons = !it.detectPersons) }
                                    },
                                    label = { Text("Person") },
                                    leadingIcon = { Icon(Icons.Outlined.Person, null, modifier = Modifier.size(16.dp)) },
                                    modifier = Modifier.testTag("chip_detect_person"),
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = SignalEmeraldContainer,
                                        selectedLabelColor = SignalEmerald,
                                        selectedLeadingIconColor = SignalEmerald
                                    )
                                )
                                FilterChip(
                                    selected = settings.detectAnimals,
                                    onClick = {
                                        viewModel.updateDetectionSettings { it.copy(detectAnimals = !it.detectAnimals) }
                                    },
                                    label = { Text("Animal") },
                                    leadingIcon = { Icon(Icons.Outlined.Pets, null, modifier = Modifier.size(16.dp)) },
                                    modifier = Modifier.testTag("chip_detect_animal"),
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = SignalEmeraldContainer,
                                        selectedLabelColor = SignalEmerald,
                                        selectedLeadingIconColor = SignalEmerald
                                    )
                                )
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        "Motion Sensitivity",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        "${(settings.motionSensitivity * 100).toInt()}%",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = SignalEmerald
                                    )
                                }
                                Slider(
                                    value = settings.motionSensitivity,
                                    onValueChange = { v ->
                                        viewModel.updateDetectionSettings { it.copy(motionSensitivity = v) }
                                    },
                                    valueRange = 0.2f..0.95f,
                                    colors = SliderDefaults.colors(
                                        thumbColor = SignalEmerald,
                                        activeTrackColor = SignalEmerald
                                    ),
                                    modifier = Modifier.testTag("sensitivity_slider")
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf("EN" to "English", "HI" to "हिन्दी", "BOTH" to "Both").forEach { (code, title) ->
                                    FilterChip(
                                        selected = settings.voiceLanguage == code,
                                        onClick = {
                                            viewModel.updateDetectionSettings { it.copy(voiceLanguage = code) }
                                        },
                                        label = { Text(title) },
                                        leadingIcon = { Icon(Icons.Outlined.Mic, null, modifier = Modifier.size(16.dp)) },
                                        modifier = Modifier.testTag("lang_chip_${code.lowercase()}"),
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = SignalEmeraldContainer,
                                            selectedLabelColor = SignalEmerald,
                                            selectedLeadingIconColor = SignalEmerald
                                        )
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { viewModel.testVoiceAlert("VEHICLE") },
                                    modifier = Modifier.weight(1f).testTag("test_alert_vehicle"),
                                    border = BorderStroke(1.dp, HairlineBezel),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.Outlined.VolumeUp, null, modifier = Modifier.size(16.dp), tint = SignalEmerald)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Vehicle", color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = { viewModel.testVoiceAlert("PERSON") },
                                    modifier = Modifier.weight(1f).testTag("test_alert_person"),
                                    border = BorderStroke(1.dp, HairlineBezel),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.Outlined.VolumeUp, null, modifier = Modifier.size(16.dp), tint = RadarCyan)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Person", color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = { viewModel.testVoiceAlert("ANIMAL") },
                                    modifier = Modifier.weight(1f).testTag("test_alert_animal"),
                                    border = BorderStroke(1.dp, HairlineBezel),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.Outlined.VolumeUp, null, modifier = Modifier.size(16.dp), tint = TelemetryAmber)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Animal", color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
                                }
                            }

                            if (!live.hindiTtsAvailable) {
                                Text(
                                    text = "Tip: If Hindi voice is missing on this phone, install Hindi TTS data in Android Language/Speech settings.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TelemetryAmber
                                )
                            }
                        }
                    }
                }
            } else {
                // Second Phone: Actual In-App Live MJPEG Video Viewer + LAN Camera Fleet
                watchingCamera?.let { cam ->
                    item(key = "live_viewer_${cam.id}") {
                        MjpegLiveViewerCard(
                            cameraName = cam.name,
                            streamUrl = cam.streamUrl,
                            onClose = { watchingCamera = null }
                        )
                    }
                }

                item {
                    ConsoleCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "Watch Another Phone Live",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    "Add the host phone's hotspot IP (e.g. 192.168.43.1:8080) and tap Watch Live.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Button(
                                onClick = { showAddCameraDialog = true },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = SignalEmerald,
                                    contentColor = ObsidianSlate
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.testTag("add_local_camera_button")
                            ) {
                                Icon(Icons.Outlined.Add, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Add")
                            }
                        }
                    }
                }

                if (localCameras.isEmpty()) {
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
                                    Icons.Outlined.Wifi,
                                    contentDescription = "No paired local cameras",
                                    tint = SignalEmerald,
                                    modifier = Modifier.size(36.dp)
                                )
                                Text(
                                    "No paired LAN cameras yet",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    "On Phone 1, tap Start Camera and note its IP (usually 192.168.43.1:8080). Add that IP here on Phone 2 to watch real live video without internet.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    items(localCameras, key = { it.id }) { cam ->
                        LocalCameraCard(
                            camera = cam,
                            isWatching = watchingCamera?.id == cam.id,
                            onWatchLive = {
                                watchingCamera = if (watchingCamera?.id == cam.id) null else cam
                            },
                            onProbe = { viewModel.probeLocalCamera(cam) },
                            onDelete = {
                                if (watchingCamera?.id == cam.id) watchingCamera = null
                                viewModel.deleteCamera(cam.id)
                            }
                        )
                    }
                }
            }

            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = SignalEmeraldContainer.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, SignalEmerald.copy(alpha = 0.25f))
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            Icons.Outlined.Security,
                            contentDescription = null,
                            tint = SignalEmerald,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Free Local CCTV works offline over Wi-Fi Hotspot even with Airplane Mode on, no remote license, and no paid server.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            item { Spacer(Modifier.height(12.dp)) }
        }
    }

    if (showAddCameraDialog) {
        var name by remember { mutableStateOf("") }
        var location by remember { mutableStateOf("") }
        var ip by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddCameraDialog = false },
            containerColor = SteelPanel,
            title = { Text("Add Host Phone Camera") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Camera Name") },
                        placeholder = { Text("Gate Entry Phone") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("input_local_cam_name")
                    )
                    OutlinedTextField(
                        value = location,
                        onValueChange = { location = it },
                        label = { Text("Zone / Location") },
                        placeholder = { Text("North Parking") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = ip,
                        onValueChange = { ip = it },
                        label = { Text("Host Hotspot IP or URL") },
                        placeholder = { Text("192.168.43.1:8080") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("input_local_cam_ip")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.addLocalCamera(name, location, ip)
                        showAddCameraDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SignalEmerald, contentColor = ObsidianSlate),
                    modifier = Modifier.testTag("confirm_add_local_cam")
                ) {
                    Text("Save Camera")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddCameraDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showRenameDialog) {
        var draft by remember { mutableStateOf(live.localNodeName) }
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            containerColor = SteelPanel,
            title = { Text("Rename Local Camera Node") },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    label = { Text("Camera Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.updateLocalNodeName(draft)
                        showRenameDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SignalEmerald, contentColor = ObsidianSlate)
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun LocalCameraCard(
    camera: CameraEntity,
    isWatching: Boolean,
    onWatchLive: () -> Unit,
    onProbe: () -> Unit,
    onDelete: () -> Unit
) {
    val isOnline = camera.status == "ONLINE"
    ConsoleCard(
        borderColor = when {
            isWatching -> SignalEmerald
            isOnline -> SignalEmerald.copy(alpha = 0.45f)
            else -> HairlineBezel
        },
        modifier = Modifier.clickable(onClick = onWatchLive)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (isWatching || isOnline) SignalEmeraldContainer else SteelPanel,
                    modifier = Modifier.size(48.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.Videocam,
                            contentDescription = camera.name,
                            tint = if (isWatching || isOnline) SignalEmerald else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = camera.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${camera.locationTag} • ${camera.streamUrl}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    StatusPill(
                        label = if (isWatching) "VIEWING LIVE" else camera.status,
                        accentColor = if (isWatching || isOnline) SignalEmerald else TelemetryAmber,
                        containerColor = if (isWatching || isOnline) SignalEmeraldContainer else SteelPanel
                    )
                }
                IconButton(
                    onClick = onProbe,
                    modifier = Modifier.testTag("probe_camera_${camera.id}")
                ) {
                    Icon(Icons.Outlined.Refresh, contentDescription = "Ping local camera status", tint = SignalEmerald)
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag("delete_camera_${camera.id}")
                ) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete local camera", tint = RecCrimson)
                }
            }

            Button(
                onClick = onWatchLive,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isWatching) SteelPanel else SignalEmerald,
                    contentColor = if (isWatching) Color.White else ObsidianSlate
                ),
                border = if (isWatching) BorderStroke(1.dp, SignalEmerald.copy(alpha = 0.6f)) else null,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("watch_live_camera_${camera.id}")
            ) {
                Icon(
                    imageVector = if (isWatching) Icons.Outlined.Stop else Icons.Outlined.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(if (isWatching) "Stop Live View" else "Watch Live Video")
            }
        }
    }
}

/**
 * Attaches this PreviewView surface to the active CameraX Preview use case owned by
 * ParkWatchCameraService. Detaching on dispose keeps the Foreground Service streaming
 * and recording uninterrupted when the user switches tabs or turns off the screen.
 */
@Composable
private fun ServiceAttachedPreview(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FIT_CENTER
        }
    }

    DisposableEffect(previewView) {
        CameraRuntimeBus.attachPreview(previewView.surfaceProvider)
        onDispose {
            CameraRuntimeBus.attachPreview(null)
        }
    }

    AndroidView(
        factory = { previewView },
        modifier = modifier
    )
}

@Composable
private fun DetectionOverlayCanvas(
    boxes: List<DetectedBox>,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        boxes.forEach { box ->
            val color = when (box.label) {
                "VEHICLE" -> SignalEmerald
                "PERSON" -> RadarCyan
                else -> TelemetryAmber
            }
            val left = box.left * size.width
            val top = box.top * size.height
            val width = (box.right - box.left) * size.width
            val height = (box.bottom - box.top) * size.height
            drawRect(
                color = color,
                topLeft = Offset(left, top),
                size = Size(width, height),
                style = Stroke(width = 3.dp.toPx())
            )
            val tick = 14.dp.toPx()
            drawLine(color, Offset(left, top), Offset(left + tick, top), strokeWidth = 5.dp.toPx())
            drawLine(color, Offset(left, top), Offset(left, top + tick), strokeWidth = 5.dp.toPx())
            drawLine(color, Offset(left + width, top), Offset(left + width - tick, top), strokeWidth = 5.dp.toPx())
            drawLine(color, Offset(left + width, top), Offset(left + width, top + tick), strokeWidth = 5.dp.toPx())
        }
    }
}
