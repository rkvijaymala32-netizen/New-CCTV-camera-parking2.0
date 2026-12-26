package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.app.Activity
import androidx.compose.ui.platform.LocalContext
import com.example.R
import com.example.core.PlayBillingStatus
import com.example.core.SignalingConnectionState
import com.example.data.CameraEntity
import com.example.ui.ParkWatchViewModel
import com.example.ui.components.ConsoleCard
import com.example.ui.components.FailSafeMatrixCard
import com.example.ui.components.HeroBannerCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.TelemetryMetricCard
import com.example.ui.theme.HairlineBezel
import com.example.ui.theme.ObsidianSlate
import com.example.ui.theme.RadarCyan
import com.example.ui.theme.RecCrimson
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SignalEmeraldContainer
import com.example.ui.theme.SteelPanel
import com.example.ui.theme.TelemetryAmber
import com.example.ui.theme.TelemetryAmberContainer

@Composable
fun RemoteAccessScreen(
    viewModel: ParkWatchViewModel,
    modifier: Modifier = Modifier
) {
    val settings by viewModel.ownerSettings.collectAsStateWithLifecycle()
    val activeLicense by viewModel.activeUserLicense.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = context as? Activity
    val remoteCameras by viewModel.remoteCameras.collectAsStateWithLifecycle()
    val live by viewModel.live.collectAsStateWithLifecycle()
    val operatingPolicy by viewModel.operatingPolicy.collectAsStateWithLifecycle()
    val remoteCheckMessage by viewModel.remoteCheckMessage.collectAsStateWithLifecycle()
    val billingStatus by viewModel.billingStatus.collectAsStateWithLifecycle()
    val signalingState by viewModel.signalingState.collectAsStateWithLifecycle()

    var keyInput by remember { mutableStateOf("") }
    var showVerifyDialog by remember { mutableStateOf(false) }
    var showPlayBillingDialog by remember { mutableStateOf(false) }
    var showAddRemoteDialog by remember { mutableStateOf(false) }

    val isUnlocked = activeLicense != null
    val priceDisplay = "${settings.currencySymbol}${settings.licensePriceInr}"

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                HeroBannerCard(
                    imageRes = R.drawable.img_remote_hero_1798202604941,
                    contentDescription = "Direct peer-to-peer remote camera connection illustration",
                    badgeLabel = if (isUnlocked) "MODE B • LICENSE ACTIVE" else "MODE B • ONE-TIME LICENSE",
                    badgeAccent = if (isUnlocked) SignalEmerald else TelemetryAmber,
                    badgeContainer = if (isUnlocked) SignalEmeraldContainer else TelemetryAmberContainer,
                    title = if (isUnlocked) "Remote P2P Ready" else "Remote Access",
                    subtitle = if (isUnlocked) {
                        "Direct WebRTC P2P prioritized • No monthly fee • Zero cloud video storage."
                    } else {
                        "Monitor from another city for a one-time $priceDisplay license. No compulsory subscription."
                    }
                )
            }

            // Pricing & Cost Model KPIs
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TelemetryMetricCard(
                        label = "One-Time Price",
                        value = priceDisplay,
                        accent = TelemetryAmber,
                        icon = Icons.Outlined.VerifiedUser,
                        footnote = "No monthly subscription",
                        modifier = Modifier.weight(1f)
                    )
                    TelemetryMetricCard(
                        label = "Included Limits",
                        value = "${activeLicense?.maxCameras ?: settings.defaultMaxCameras} Cam",
                        accent = RadarCyan,
                        icon = Icons.Outlined.Devices,
                        footnote = "${activeLicense?.maxDevices ?: settings.defaultMaxDevices} viewer devices",
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // License Status / Purchase Verification Gate
            if (!isUnlocked) {
                item {
                    ConsoleCard(borderColor = TelemetryAmber.copy(alpha = 0.45f)) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            SectionHeader(
                                title = "Purchase & Verification",
                                subtitle = "Paid access never unlocks without verified payment",
                                trailing = {
                                    StatusPill(
                                        label = "LOCKED",
                                        accentColor = TelemetryAmber,
                                        containerColor = TelemetryAmberContainer
                                    )
                                }
                            )

                            Text(
                                text = "Includes remote smartphone & computer monitoring, multi-camera pairing, remote AI notifications, and camera management. Direct WebRTC P2P is prioritized to avoid recurring cloud costs.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    onClick = {
                                        if (activity != null) {
                                            viewModel.launchPlayBilling(activity)
                                        } else {
                                            showPlayBillingDialog = true
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = TelemetryAmber,
                                        contentColor = ObsidianSlate
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f).testTag("buy_play_billing_button")
                                ) {
                                    Text("Pay $priceDisplay", maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = { viewModel.restorePlayPurchases() },
                                    border = BorderStroke(1.dp, SignalEmerald.copy(alpha = 0.6f)),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f).testTag("restore_play_billing_button")
                                ) {
                                    Text("Restore", color = SignalEmerald, maxLines = 1)
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val billingNote = when (val b = billingStatus) {
                                    PlayBillingStatus.Idle -> "Google Play Billing 7.1.1 ready"
                                    PlayBillingStatus.Connecting -> "Connecting to Play Store…"
                                    is PlayBillingStatus.ProductReady -> "Play price: ${b.formattedPrice}"
                                    is PlayBillingStatus.Unavailable -> b.reason
                                    is PlayBillingStatus.Pending -> b.message
                                    is PlayBillingStatus.VerifiedPurchase -> "Verified order ${b.orderId}"
                                    is PlayBillingStatus.Error -> b.message
                                }
                                Text(
                                    text = billingNote,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (billingStatus is PlayBillingStatus.VerifiedPurchase) SignalEmerald else TelemetryAmber,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = { showVerifyDialog = true },
                                    modifier = Modifier.testTag("submit_order_ref_button")
                                ) {
                                    Text("Manual Ref", color = RadarCyan)
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = keyInput,
                                    onValueChange = { keyInput = it },
                                    label = { Text("Verified License Key") },
                                    placeholder = { Text("PW-XXXX-XXXX-XXXX") },
                                    singleLine = true,
                                    leadingIcon = { Icon(Icons.Outlined.Key, null, modifier = Modifier.size(18.dp)) },
                                    modifier = Modifier.weight(1f).testTag("license_key_input")
                                )
                                Button(
                                    onClick = { viewModel.redeemLicense(keyInput) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = SteelPanel,
                                        contentColor = SignalEmerald
                                    ),
                                    border = BorderStroke(1.dp, SignalEmerald.copy(alpha = 0.5f)),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.height(56.dp).testTag("activate_license_button")
                                ) {
                                    Text("Activate")
                                }
                            }
                        }
                    }
                }
            } else {
                item {
                    val license = activeLicense!!
                    ConsoleCard(borderColor = SignalEmerald.copy(alpha = 0.5f)) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Outlined.CheckCircle, null, tint = SignalEmerald)
                                    Column {
                                        Text(
                                            license.licenseeName,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            "${license.licenseKey} • ${license.verifiedBy}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = SignalEmerald
                                        )
                                    }
                                }
                                TextButton(
                                    onClick = { viewModel.deactivateCurrentRemoteLicense() },
                                    modifier = Modifier.testTag("detach_license_button")
                                ) {
                                    Text("Detach", color = RecCrimson)
                                }
                            }
                            Text(
                                text = "Quota: ${remoteCameras.size}/${license.maxCameras} remote cameras • Max ${license.maxDevices} devices.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // 5-Scenario Fail-Safe Operating Matrix
            item {
                FailSafeMatrixCard(
                    snapshot = operatingPolicy,
                    remoteCheckMessage = remoteCheckMessage,
                    hasRemoteServerConfigured = settings.remoteSignalingUrl.isNotBlank(),
                    onCheckRemoteServer = { viewModel.checkRemoteServerHealth() }
                )
            }

            // Remote Connectivity Cost Control & Diagnostics
            item {
                ConsoleCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SectionHeader(
                            title = "P2P Connectivity & Cost Control",
                            subtitle = "Zero cloud video storage • Direct WebRTC preferred"
                        )
                        ConnectivityRow(
                            label = "Device Network",
                            value = if (live.networkStatus.hasInternet) "INTERNET OK" else "NO INTERNET",
                            accent = if (live.networkStatus.hasInternet) SignalEmerald else TelemetryAmber
                        )
                        ConnectivityRow(
                            label = "STUN Discovery",
                            value = settings.stunServerUrl.ifBlank { "NOT SET" },
                            accent = RadarCyan
                        )
                        ConnectivityRow(
                            label = "Signaling Endpoint",
                            value = settings.remoteSignalingUrl.ifBlank { "NOT CONFIGURED" },
                            accent = if (settings.remoteSignalingUrl.isBlank()) TelemetryAmber else SignalEmerald
                        )
                        ConnectivityRow(
                            label = "TURN Relay Fallback",
                            value = if (settings.turnRelayEnabled) "ENABLED (METERED)" else "OFF (${settings.currencySymbol}0 COST)",
                            accent = if (settings.turnRelayEnabled) TelemetryAmber else SignalEmerald
                        )
                        ConnectivityRow(
                            label = "Spend Guardrail",
                            value = "${settings.currencySymbol}${String.format("%.2f", settings.estimatedCurrentSpendInr)} / ${settings.currencySymbol}${settings.monthlySpendLimitInr}",
                            accent = SignalEmerald
                        )
                        ConnectivityRow(
                            label = "WebSocket Signaling",
                            value = signalingState.name,
                            accent = when (signalingState) {
                                SignalingConnectionState.CONNECTED -> SignalEmerald
                                SignalingConnectionState.FAILED -> RecCrimson
                                SignalingConnectionState.CONNECTING -> RadarCyan
                                SignalingConnectionState.DISCONNECTED -> TelemetryAmber
                            }
                        )
                        if (isUnlocked && settings.remoteSignalingUrl.isNotBlank()) {
                            val isConnected = signalingState == SignalingConnectionState.CONNECTED
                            Button(
                                onClick = {
                                    if (isConnected) viewModel.disconnectRemoteSignaling()
                                    else viewModel.connectRemoteSignaling()
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isConnected) SteelPanel else SignalEmerald,
                                    contentColor = if (isConnected) Color.White else ObsidianSlate
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth().testTag("toggle_remote_signaling_button")
                            ) {
                                Text(if (isConnected) "Disconnect Remote Signaling" else "Connect Remote Signaling")
                            }
                        }
                    }
                }
            }

            // Remote Cameras Management
            item {
                ConsoleCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Remote Camera Nodes",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                if (isUnlocked) "Manage distant sites & remote AI alerts." else "Verify a one-time license to unlock remote cameras.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = { showAddRemoteDialog = true },
                            enabled = isUnlocked,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = TelemetryAmber,
                                contentColor = ObsidianSlate
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.testTag("add_remote_camera_button")
                        ) {
                            Icon(if (isUnlocked) Icons.Outlined.Add else Icons.Outlined.Lock, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Add")
                        }
                    }
                }
            }

            if (isUnlocked && remoteCameras.isNotEmpty()) {
                items(remoteCameras, key = { it.id }) { cam ->
                    RemoteCameraCard(
                        camera = cam,
                        onToggleAlerts = { viewModel.toggleRemoteCameraAlerts(cam) },
                        onDelete = { viewModel.deleteCamera(cam.id) }
                    )
                }
            } else if (isUnlocked) {
                item {
                    ConsoleCard {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(Icons.Outlined.Hub, null, tint = RadarCyan, modifier = Modifier.size(28.dp))
                            Text(
                                "No remote cameras paired yet. Add a remote peer ID once your signaling endpoint is configured in Admin.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Honest Disclosure Banner
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = TelemetryAmberContainer.copy(alpha = 0.65f),
                    border = BorderStroke(1.dp, TelemetryAmber.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Outlined.Info, null, tint = TelemetryAmber, modifier = Modifier.size(20.dp))
                        Text(
                            text = "Transparency Notice: Remote connectivity depends on internet availability on both devices, a configured low-cost signaling service, and NAT traversal. If direct WebRTC P2P is blocked and TURN relay is disabled or capped, remote video may be unavailable. Free Hotspot Mode always continues working offline.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            item { Spacer(Modifier.height(12.dp)) }
        }
    }

    if (showPlayBillingDialog) {
        AlertDialog(
            onDismissRequest = { showPlayBillingDialog = false },
            containerColor = SteelPanel,
            title = { Text("Google Play Billing Disclosure") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Product ID: ${settings.playProductId}\nPrice: $priceDisplay (one-time, non-consumable)",
                        style = MaterialTheme.typography.labelMedium,
                        color = TelemetryAmber
                    )
                    Text(
                        "Digital remote access licenses sold through the Play Store must use Google Play Billing. In this standalone build without a live Play Console merchant product configured, payment is never simulated or auto-unlocked.\n\nTo test or manually onboard a buyer, submit a payment order reference via 'Verify Order' and approve it inside the Admin tab.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showPlayBillingDialog = false
                        showVerifyDialog = true
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = TelemetryAmber, contentColor = ObsidianSlate)
                ) {
                    Text("Submit Order Reference")
                }
            },
            dismissButton = {
                TextButton(onClick = { showPlayBillingDialog = false }) { Text("Close") }
            }
        )
    }

    if (showVerifyDialog) {
        var name by remember { mutableStateOf("") }
        var ref by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showVerifyDialog = false },
            containerColor = SteelPanel,
            title = { Text("Submit Purchase for Verification") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Buyer / Site Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("verify_buyer_name")
                    )
                    OutlinedTextField(
                        value = ref,
                        onValueChange = { ref = it },
                        label = { Text("Play Order ID / Payment Ref") },
                        placeholder = { Text("GPA.1234-5678-9012") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("verify_order_ref")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.submitPurchaseVerification(name, ref)
                        showVerifyDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = TelemetryAmber, contentColor = ObsidianSlate),
                    modifier = Modifier.testTag("confirm_submit_verification")
                ) {
                    Text("Submit Pending")
                }
            },
            dismissButton = {
                TextButton(onClick = { showVerifyDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showAddRemoteDialog) {
        var name by remember { mutableStateOf("") }
        var loc by remember { mutableStateOf("") }
        var peerId by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddRemoteDialog = false },
            containerColor = SteelPanel,
            title = { Text("Pair Remote Camera") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Camera Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = loc,
                        onValueChange = { loc = it },
                        label = { Text("City / Site Location") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = peerId,
                        onValueChange = { peerId = it },
                        label = { Text("WebRTC Peer ID") },
                        placeholder = { Text("gate-cam-01") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.addRemoteCamera(name, loc, peerId)
                        showAddRemoteDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SignalEmerald, contentColor = ObsidianSlate)
                ) {
                    Text("Save Peer")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddRemoteDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun ConnectivityRow(label: String, value: String, accent: Color) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            value,
            style = MaterialTheme.typography.labelSmall,
            color = accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun RemoteCameraCard(
    camera: CameraEntity,
    onToggleAlerts: () -> Unit,
    onDelete: () -> Unit
) {
    ConsoleCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(Icons.Outlined.Public, null, tint = TelemetryAmber, modifier = Modifier.size(22.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(camera.name, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    "${camera.locationTag} • Peer ${camera.streamUrl}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = camera.remoteAlertsEnabled,
                onCheckedChange = { onToggleAlerts() },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = ObsidianSlate,
                    checkedTrackColor = SignalEmerald
                )
            )
            IconButton(onClick = onDelete) {
                Icon(Icons.Outlined.DeleteOutline, "Remove remote camera", tint = RecCrimson)
            }
        }
    }
}
