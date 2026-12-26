package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.HealthAndSafety
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.OperatingPolicySnapshot
import com.example.core.OperatingScenario
import com.example.ui.theme.HairlineBezel
import com.example.ui.theme.ObsidianSlate
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SignalEmeraldContainer
import com.example.ui.theme.SteelPanel
import com.example.ui.theme.TelemetryAmber
import com.example.ui.theme.TelemetryAmberContainer

@Composable
fun FailSafeStatusStrip(
    snapshot: OperatingPolicySnapshot,
    modifier: Modifier = Modifier
) {
    val isServerDown = snapshot.activeScenario == OperatingScenario.REMOTE_SERVER_DOWN
    val accent = if (isServerDown) TelemetryAmber else SignalEmerald
    val container = if (isServerDown) TelemetryAmberContainer else SignalEmeraldContainer

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("failsafe_status_strip"),
        shape = RoundedCornerShape(14.dp),
        color = container.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = if (isServerDown) Icons.Outlined.WarningAmber else Icons.Outlined.Shield,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "ACTIVE: ${snapshot.activeScenario.title}",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = accent
                )
                Text(
                    text = snapshot.statusSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
fun FailSafeMatrixCard(
    snapshot: OperatingPolicySnapshot,
    remoteCheckMessage: String,
    hasRemoteServerConfigured: Boolean,
    onCheckRemoteServer: () -> Unit,
    modifier: Modifier = Modifier
) {
    ConsoleCard(modifier = modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionHeader(
                title = "Fail-Safe Behavior Matrix",
                subtitle = "Local Hotspot CCTV stays independent across every condition",
                trailing = {
                    if (hasRemoteServerConfigured) {
                        OutlinedButton(
                            onClick = onCheckRemoteServer,
                            border = BorderStroke(1.dp, SignalEmerald.copy(alpha = 0.5f)),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag("check_remote_server_button")
                        ) {
                            Icon(
                                Icons.Outlined.HealthAndSafety,
                                contentDescription = null,
                                tint = SignalEmerald,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(" Check", color = SignalEmerald)
                        }
                    }
                }
            )

            OperatingScenario.entries.forEach { scenario ->
                val isActive = snapshot.activeScenario == scenario
                val accent = when {
                    isActive && scenario == OperatingScenario.REMOTE_SERVER_DOWN -> TelemetryAmber
                    isActive -> SignalEmerald
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                val bg = when {
                    isActive && scenario == OperatingScenario.REMOTE_SERVER_DOWN -> TelemetryAmberContainer
                    isActive -> SignalEmeraldContainer
                    else -> ObsidianSlate
                }

                Surface(
                    color = bg,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, if (isActive) accent.copy(alpha = 0.5f) else HairlineBezel),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = scenario.conditionLabel,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (isActive) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = scenario.behaviorLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = accent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (isActive) {
                            StatusPill(
                                label = "NOW",
                                accentColor = accent,
                                containerColor = SteelPanel,
                                showDot = true
                            )
                        } else {
                            Icon(
                                Icons.Outlined.CheckCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            if (remoteCheckMessage.isNotBlank()) {
                Text(
                    text = remoteCheckMessage,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
