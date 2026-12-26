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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CurrencyRupee
import androidx.compose.material.icons.outlined.DataUsage
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.MediaUtils
import com.example.core.OwnerAuthManager
import com.example.data.LicenseRecordEntity
import com.example.ui.ParkWatchViewModel
import com.example.ui.components.ConsoleCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.TelemetryMetricCard
import com.example.ui.theme.HairlineBezel
import com.example.ui.theme.ObsidianSlate
import com.example.ui.theme.RadarCyan
import com.example.ui.theme.RecCrimson
import com.example.ui.theme.RecCrimsonContainer
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SignalEmeraldContainer
import com.example.ui.theme.SteelPanel
import com.example.ui.theme.TelemetryAmber
import com.example.ui.theme.TelemetryAmberContainer
import kotlinx.coroutines.delay

@Composable
fun AdminPanelScreen(
    viewModel: ParkWatchViewModel,
    modifier: Modifier = Modifier
) {
    val settings by viewModel.ownerSettings.collectAsStateWithLifecycle()
    val licenses by viewModel.licenses.collectAsStateWithLifecycle()
    val adminUnlocked by viewModel.adminUnlocked.collectAsStateWithLifecycle()

    val isPasscodeConfigured = settings.adminHashBase64.isNotBlank() && settings.adminSaltBase64.isNotBlank()
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(settings.adminLockoutUntilMs) {
        while (System.currentTimeMillis() < settings.adminLockoutUntilMs) {
            nowMs = System.currentTimeMillis()
            delay(500L)
        }
        nowMs = System.currentTimeMillis()
    }

    // 1. First-Time Setup Gate (Replaces hardcoded PIN 1234 completely)
    if (!isPasscodeConfigured) {
        var newSecret by remember { mutableStateOf("") }
        var confirmSecret by remember { mutableStateOf("") }
        Box(
            modifier = modifier.fillMaxSize().padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            ConsoleCard(modifier = Modifier.widthIn(max = 440.dp)) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(Icons.Outlined.Security, null, tint = SignalEmerald, modifier = Modifier.size(44.dp))
                    Text("Set Owner Passphrase", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        "No default PIN exists. Create a unique passphrase (min ${OwnerAuthManager.MIN_LENGTH} chars). It is stored as a salted PBKDF2-HMAC-SHA256 hash — never plaintext. Free Hotspot Mode works without it.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = newSecret,
                        onValueChange = { newSecret = it },
                        label = { Text("New Owner Passphrase") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("admin_setup_passphrase_input")
                    )
                    OutlinedTextField(
                        value = confirmSecret,
                        onValueChange = { confirmSecret = it },
                        label = { Text("Confirm Passphrase") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("admin_setup_confirm_input")
                    )
                    Button(
                        onClick = { viewModel.setupOwnerPasscode(newSecret, confirmSecret) },
                        colors = ButtonDefaults.buttonColors(containerColor = SignalEmerald, contentColor = ObsidianSlate),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().testTag("admin_setup_save_button")
                    ) {
                        Text("Create Secure Owner Lock")
                    }
                }
            }
        }
        return
    }

    // 2. Locked Authentication Gate with persistent cooldown backoff
    if (!adminUnlocked) {
        var attempt by remember { mutableStateOf("") }
        val remainingLockSecs = ((settings.adminLockoutUntilMs - nowMs) / 1000L).coerceAtLeast(0L)
        Box(
            modifier = modifier.fillMaxSize().padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            ConsoleCard(modifier = Modifier.widthIn(max = 440.dp)) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        Icons.Outlined.Lock,
                        null,
                        tint = if (remainingLockSecs > 0L) RecCrimson else TelemetryAmber,
                        modifier = Modifier.size(44.dp)
                    )
                    Text("Owner Admin Locked", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        if (remainingLockSecs > 0L) {
                            "Cooldown active after repeated failed attempts. Retry in ${remainingLockSecs}s."
                        } else {
                            "Authenticate with your Owner passphrase (salted PBKDF2-HMAC-SHA256). Free Hotspot Mode remains available without login."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (remainingLockSecs > 0L) RecCrimson else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = attempt,
                        onValueChange = { attempt = it },
                        label = { Text("Owner Passphrase") },
                        visualTransformation = PasswordVisualTransformation(),
                        enabled = remainingLockSecs == 0L,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("admin_pin_unlock_input")
                    )
                    Button(
                        onClick = {
                            viewModel.unlockAdmin(attempt)
                            attempt = ""
                        },
                        enabled = remainingLockSecs == 0L && attempt.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = TelemetryAmber, contentColor = ObsidianSlate),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().testTag("admin_unlock_button")
                    ) {
                        Text(if (remainingLockSecs > 0L) "Locked (${remainingLockSecs}s)" else "Unlock Console")
                    }
                }
            }
        }
        return
    }

    var showTurnWarningDialog by remember { mutableStateOf(false) }
    var showIssueLicenseDialog by remember { mutableStateOf(false) }
    var showChangePassphraseDialog by remember { mutableStateOf(false) }

    var priceDraft by remember(settings.licensePriceInr) { mutableStateOf(settings.licensePriceInr.toString()) }
    var maxDevicesDraft by remember(settings.defaultMaxDevices) { mutableStateOf(settings.defaultMaxDevices.toString()) }
    var maxCamerasDraft by remember(settings.defaultMaxCameras) { mutableStateOf(settings.defaultMaxCameras.toString()) }
    var signalingDraft by remember(settings.remoteSignalingUrl) { mutableStateOf(settings.remoteSignalingUrl) }
    var stunDraft by remember(settings.stunServerUrl) { mutableStateOf(settings.stunServerUrl) }
    var productIdDraft by remember(settings.playProductId) { mutableStateOf(settings.playProductId) }

    val activeCount = licenses.count { it.status == "ACTIVE" }
    val pendingCount = licenses.count { it.status == "PENDING" }
    val spendRatio = (settings.estimatedCurrentSpendInr / settings.monthlySpendLimitInr.coerceAtLeast(1)).toFloat().coerceIn(0f, 1f)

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
                    title = "Owner Admin Console",
                    subtitle = "Salted PBKDF2 protected • Pricing, verification & cost limits",
                    trailing = {
                        Row {
                            IconButton(
                                onClick = { showChangePassphraseDialog = true },
                                modifier = Modifier.testTag("change_passphrase_button")
                            ) {
                                Icon(Icons.Outlined.Security, "Change owner passphrase", tint = SignalEmerald)
                            }
                            IconButton(
                                onClick = { viewModel.lockAdmin() },
                                modifier = Modifier.testTag("lock_admin_button")
                            ) {
                                Icon(Icons.Outlined.LockOpen, "Lock owner console", tint = TelemetryAmber)
                            }
                        }
                    }
                )
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TelemetryMetricCard(
                        label = "Active Licenses",
                        value = "$activeCount",
                        accent = SignalEmerald,
                        icon = Icons.Outlined.VerifiedUser,
                        footnote = "$pendingCount pending review",
                        modifier = Modifier.weight(1f)
                    )
                    TelemetryMetricCard(
                        label = "Server Spend",
                        value = "${settings.currencySymbol}${String.format("%.2f", settings.estimatedCurrentSpendInr)}",
                        accent = if (spendRatio > 0.8f) RecCrimson else TelemetryAmber,
                        icon = Icons.Outlined.CurrencyRupee,
                        footnote = "Cap ${settings.currencySymbol}${settings.monthlySpendLimitInr}/mo",
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            item {
                ConsoleCard {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SectionHeader(
                            title = "Pricing & License Limits",
                            subtitle = "Owner-controlled one-time Remote Access license"
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = priceDraft,
                                onValueChange = { priceDraft = it.filter { ch -> ch.isDigit() } },
                                label = { Text("Price (${settings.currencySymbol})") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f).testTag("admin_price_input")
                            )
                            OutlinedTextField(
                                value = maxDevicesDraft,
                                onValueChange = { maxDevicesDraft = it.filter { ch -> ch.isDigit() } },
                                label = { Text("Max Devices") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = maxCamerasDraft,
                                onValueChange = { maxCamerasDraft = it.filter { ch -> ch.isDigit() } },
                                label = { Text("Max Cams") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        OutlinedTextField(
                            value = productIdDraft,
                            onValueChange = { productIdDraft = it },
                            label = { Text("Play Billing Product ID") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = {
                                val price = priceDraft.toIntOrNull()?.coerceAtLeast(1) ?: settings.licensePriceInr
                                val dev = maxDevicesDraft.toIntOrNull()?.coerceIn(1, 50) ?: settings.defaultMaxDevices
                                val cam = maxCamerasDraft.toIntOrNull()?.coerceIn(1, 64) ?: settings.defaultMaxCameras
                                viewModel.updateDetectionSettings {
                                    it.copy(
                                        licensePriceInr = price,
                                        defaultMaxDevices = dev,
                                        defaultMaxCameras = cam,
                                        playProductId = productIdDraft.trim().ifBlank { "parkwatch_remote_lifetime" }
                                    )
                                }
                                viewModel.notify("Saved owner pricing (${settings.currencySymbol}$price) and limits.")
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = TelemetryAmber,
                                contentColor = ObsidianSlate
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().testTag("save_pricing_button")
                        ) {
                            Text("Save Pricing & Limits")
                        }
                    }
                }
            }

            item {
                ConsoleCard(
                    borderColor = if (settings.turnRelayEnabled) TelemetryAmber.copy(alpha = 0.5f) else SignalEmerald.copy(alpha = 0.35f)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SectionHeader(
                            title = "Infrastructure & Expense Monitor",
                            subtitle = "Keep monthly liability capped or zero",
                            trailing = {
                                StatusPill(
                                    label = if (settings.turnRelayEnabled) "TURN ON" else "ZERO COST",
                                    accentColor = if (settings.turnRelayEnabled) TelemetryAmber else SignalEmerald,
                                    containerColor = if (settings.turnRelayEnabled) TelemetryAmberContainer else SignalEmeraldContainer
                                )
                            }
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "Allow Paid TURN Relay Fallback",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    "Only used when symmetric NAT blocks direct WebRTC P2P.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = settings.turnRelayEnabled,
                                onCheckedChange = { wantEnable ->
                                    if (wantEnable) {
                                        showTurnWarningDialog = true
                                    } else {
                                        viewModel.updateDetectionSettings { it.copy(turnRelayEnabled = false) }
                                        viewModel.notify("TURN relay disabled — direct P2P only.")
                                    }
                                },
                                modifier = Modifier.testTag("toggle_turn_relay_switch"),
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = ObsidianSlate,
                                    checkedTrackColor = TelemetryAmber
                                )
                            )
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    "Monthly Spending Limit",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    "${settings.currencySymbol}${settings.monthlySpendLimitInr} / month",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TelemetryAmber
                                )
                            }
                            Slider(
                                value = settings.monthlySpendLimitInr.toFloat(),
                                onValueChange = { v ->
                                    viewModel.updateDetectionSettings {
                                        it.copy(monthlySpendLimitInr = (v / 50).toInt() * 50)
                                    }
                                },
                                valueRange = 0f..5000f,
                                colors = SliderDefaults.colors(
                                    thumbColor = TelemetryAmber,
                                    activeTrackColor = TelemetryAmber
                                )
                            )
                            LinearProgressIndicator(
                                progress = { spendRatio },
                                color = if (spendRatio > 0.8f) RecCrimson else SignalEmerald,
                                trackColor = SteelPanel,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(999.dp))
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            TelemetryMetricCard(
                                label = "Direct P2P",
                                value = "${String.format("%.1f", settings.p2pDataUsedMb)} MB",
                                accent = SignalEmerald,
                                icon = Icons.Outlined.DataUsage,
                                footnote = "Zero server cost",
                                modifier = Modifier.weight(1f)
                            )
                            TelemetryMetricCard(
                                label = "TURN Relay",
                                value = "${String.format("%.1f", settings.turnDataUsedMb)} MB",
                                accent = RadarCyan,
                                icon = Icons.Outlined.DataUsage,
                                footnote = "${settings.currencySymbol}${settings.turnCostPerGbInr.toInt()}/GB est.",
                                modifier = Modifier.weight(1f)
                            )
                        }

                        OutlinedTextField(
                            value = stunDraft,
                            onValueChange = { stunDraft = it },
                            label = { Text("STUN Server URL (Free Discovery)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = signalingDraft,
                            onValueChange = { signalingDraft = it },
                            label = { Text("Remote Signaling URL (Optional)") },
                            placeholder = { Text("Leave blank for zero external server cost") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    viewModel.updateDetectionSettings {
                                        it.copy(
                                            stunServerUrl = stunDraft.trim(),
                                            remoteSignalingUrl = signalingDraft.trim()
                                        )
                                    }
                                    viewModel.notify("Saved signaling & STUN configuration.")
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = SignalEmerald,
                                    contentColor = ObsidianSlate
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Save Infra")
                            }
                            OutlinedButton(
                                onClick = { viewModel.resetInfraCounters() },
                                border = BorderStroke(1.dp, HairlineBezel),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Outlined.RestartAlt, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Reset")
                            }
                        }
                    }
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
                                "License Ledger (${licenses.size})",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                "Verify purchases, issue keys, or revoke remote access.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = { showIssueLicenseDialog = true },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = SignalEmerald,
                                contentColor = ObsidianSlate
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.testTag("issue_license_button")
                        ) {
                            Icon(Icons.Outlined.Add, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Issue")
                        }
                    }
                }
            }

            if (licenses.isEmpty()) {
                item {
                    ConsoleCard {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(Icons.Outlined.AdminPanelSettings, null, tint = TelemetryAmber, modifier = Modifier.size(28.dp))
                            Text(
                                "No remote licenses issued yet. Free Hotspot Mode stays completely free and independent of this ledger.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(licenses, key = { it.id }) { rec ->
                    LicenseLedgerCard(
                        record = rec,
                        currency = settings.currencySymbol,
                        onApprove = { viewModel.approvePendingLicense(rec) },
                        onRevoke = { viewModel.revokeLicense(rec) }
                    )
                }
            }

            item { Spacer(Modifier.height(12.dp)) }
        }
    }

    if (showTurnWarningDialog) {
        AlertDialog(
            onDismissRequest = { showTurnWarningDialog = false },
            containerColor = SteelPanel,
            icon = { Icon(Icons.Outlined.WarningAmber, null, tint = TelemetryAmber) },
            title = { Text("Paid Infrastructure Disclosure") },
            text = {
                Text(
                    "Enabling TURN relay can incur bandwidth expenses when symmetric NAT blocks direct WebRTC peer-to-peer streams.\n\nEnsure you have an active spending cap (${settings.currencySymbol}${settings.monthlySpendLimitInr}/mo) and funded TURN credentials before enabling relay traffic in production.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.updateDetectionSettings { it.copy(turnRelayEnabled = true) }
                        showTurnWarningDialog = false
                        viewModel.notify("TURN relay enabled under ${settings.currencySymbol}${settings.monthlySpendLimitInr}/mo cap.")
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = TelemetryAmber, contentColor = ObsidianSlate)
                ) {
                    Text("Enable With Cap")
                }
            },
            dismissButton = {
                TextButton(onClick = { showTurnWarningDialog = false }) { Text("Keep Off") }
            }
        )
    }

    if (showIssueLicenseDialog) {
        var name by remember { mutableStateOf("") }
        var ref by remember { mutableStateOf("") }
        var activateHere by remember { mutableStateOf(true) }
        AlertDialog(
            onDismissRequest = { showIssueLicenseDialog = false },
            containerColor = SteelPanel,
            title = { Text("Issue Verified Remote License") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Licensee Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("issue_license_name")
                    )
                    OutlinedTextField(
                        value = ref,
                        onValueChange = { ref = it },
                        label = { Text("Verified Payment Ref / Order ID") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("issue_license_ref")
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = activateHere, onCheckedChange = { activateHere = it })
                        Text("Activate on this device immediately", style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.issueVerifiedLicenseByOwner(name, ref, activateHere)
                        showIssueLicenseDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SignalEmerald, contentColor = ObsidianSlate),
                    modifier = Modifier.testTag("confirm_issue_license")
                ) {
                    Text("Issue Verified Key")
                }
            },
            dismissButton = {
                TextButton(onClick = { showIssueLicenseDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showChangePassphraseDialog) {
        var current by remember { mutableStateOf("") }
        var next by remember { mutableStateOf("") }
        var confirm by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showChangePassphraseDialog = false },
            containerColor = SteelPanel,
            title = { Text("Change Owner Passphrase") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = current,
                        onValueChange = { current = it },
                        label = { Text("Current Passphrase") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = next,
                        onValueChange = { next = it },
                        label = { Text("New Passphrase") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = confirm,
                        onValueChange = { confirm = it },
                        label = { Text("Confirm New Passphrase") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.changeOwnerPasscode(current, next, confirm)
                        showChangePassphraseDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SignalEmerald, contentColor = ObsidianSlate)
                ) {
                    Text("Update")
                }
            },
            dismissButton = {
                TextButton(onClick = { showChangePassphraseDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun LicenseLedgerCard(
    record: LicenseRecordEntity,
    currency: String,
    onApprove: () -> Unit,
    onRevoke: () -> Unit
) {
    val (accent, container) = when (record.status) {
        "ACTIVE" -> SignalEmerald to SignalEmeraldContainer
        "PENDING" -> TelemetryAmber to TelemetryAmberContainer
        else -> RecCrimson to RecCrimsonContainer
    }
    ConsoleCard(borderColor = accent.copy(alpha = 0.35f)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        record.licenseeName,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "${record.licenseKey} • $currency${record.amountInr}",
                        style = MaterialTheme.typography.labelSmall,
                        color = accent
                    )
                }
                StatusPill(
                    label = record.status,
                    accentColor = accent,
                    containerColor = container
                )
            }
            Text(
                text = "Ref: ${record.purchaseToken} • ${record.maxCameras} cams / ${record.maxDevices} devices • ${MediaUtils.formatTimestamp(record.issuedAtMs)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (record.status == "PENDING") {
                    Button(
                        onClick = onApprove,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SignalEmerald,
                            contentColor = ObsidianSlate
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).testTag("approve_license_${record.id}")
                    ) {
                        Icon(Icons.Outlined.CheckCircle, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Verify & Approve")
                    }
                }
                if (record.status != "REVOKED") {
                    OutlinedButton(
                        onClick = onRevoke,
                        border = BorderStroke(1.dp, RecCrimson.copy(alpha = 0.5f)),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).testTag("revoke_license_${record.id}")
                    ) {
                        Icon(Icons.Outlined.Block, null, tint = RecCrimson, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Revoke", color = RecCrimson)
                    }
                }
            }
        }
    }
}
