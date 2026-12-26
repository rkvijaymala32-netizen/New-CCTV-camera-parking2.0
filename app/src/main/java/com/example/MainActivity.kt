package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.outlined.WifiTethering
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.ParkWatchViewModel
import com.example.ui.components.StatusPill
import com.example.ui.screens.AdminPanelScreen
import com.example.ui.screens.ClipsScreen
import com.example.ui.screens.HotspotCameraScreen
import com.example.ui.screens.RemoteAccessScreen
import com.example.ui.theme.GunmetalSurface
import com.example.ui.theme.HairlineBezel
import com.example.ui.theme.ObsidianSlate
import com.example.ui.theme.ParkWatchTheme
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SignalEmeraldContainer
import com.example.ui.theme.SteelPanel
import com.example.ui.theme.TelemetryAmber
import com.example.ui.theme.TelemetryAmberContainer
import kotlinx.coroutines.flow.collectLatest

enum class ParkWatchTab(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    HOTSPOT("hotspot", "Hotspot", Icons.Filled.WifiTethering, Icons.Outlined.WifiTethering, "nav_hotspot"),
    CLIPS("clips", "Clips", Icons.Filled.VideoLibrary, Icons.Outlined.VideoLibrary, "nav_clips"),
    REMOTE("remote", "Remote", Icons.Filled.Public, Icons.Outlined.Public, "nav_remote"),
    ADMIN("admin", "Admin", Icons.Filled.AdminPanelSettings, Icons.Outlined.AdminPanelSettings, "nav_admin")
}

class MainActivity : ComponentActivity() {
    private val viewModel: ParkWatchViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.Transparent.toArgb()),
            navigationBarStyle = SystemBarStyle.dark(Color.Transparent.toArgb())
        )
        setContent {
            ParkWatchTheme {
                ParkWatchApp(viewModel = viewModel)
            }
        }
    }
}

@Composable
fun ParkWatchApp(viewModel: ParkWatchViewModel) {
    var currentTab by rememberSaveable { mutableStateOf(ParkWatchTab.HOTSPOT) }
    val snackbarHostState = remember { SnackbarHostState() }
    val live by viewModel.live.collectAsStateWithLifecycle()
    val activeLicense by viewModel.activeUserLicense.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.messages.collectLatest { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    if (currentTab != ParkWatchTab.HOTSPOT) {
        BackHandler {
            currentTab = ParkWatchTab.HOTSPOT
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianSlate)
    ) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            containerColor = ObsidianSlate,
            snackbarHost = {
                SnackbarHost(hostState = snackbarHostState) { data ->
                    Snackbar(
                        snackbarData = data,
                        containerColor = SteelPanel,
                        contentColor = Color.White,
                        shape = RoundedCornerShape(14.dp)
                    )
                }
            },
            topBar = {
                Surface(
                    color = GunmetalSurface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .windowInsetsPadding(WindowInsets.statusBars)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                color = SignalEmeraldContainer,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, SignalEmerald.copy(alpha = 0.4f)),
                                modifier = Modifier.size(34.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Filled.WifiTethering,
                                        contentDescription = "ParkWatch",
                                        tint = SignalEmerald,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Text(
                                text = "ParkWatch",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }

                        val isRemoteActive = activeLicense != null && currentTab == ParkWatchTab.REMOTE
                        StatusPill(
                            label = when {
                                live.isRecording -> "RECORDING"
                                isRemoteActive -> "LICENSE ACTIVE"
                                currentTab == ParkWatchTab.ADMIN -> "OWNER CONSOLE"
                                else -> "FREE • LOCAL"
                            },
                            accentColor = when {
                                live.isRecording -> MaterialTheme.colorScheme.error
                                currentTab == ParkWatchTab.REMOTE || currentTab == ParkWatchTab.ADMIN -> TelemetryAmber
                                else -> SignalEmerald
                            },
                            containerColor = when {
                                live.isRecording -> MaterialTheme.colorScheme.errorContainer
                                currentTab == ParkWatchTab.REMOTE || currentTab == ParkWatchTab.ADMIN -> TelemetryAmberContainer
                                else -> SignalEmeraldContainer
                            }
                        )
                    }
                }
            },
            bottomBar = {
                if (!useRail) {
                    Surface(
                        color = GunmetalSurface,
                        border = BorderStroke(1.dp, HairlineBezel),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        NavigationBar(
                            containerColor = GunmetalSurface,
                            windowInsets = WindowInsets.navigationBars,
                            tonalElevation = 0.dp
                        ) {
                            ParkWatchTab.entries.forEach { tab ->
                                val selected = tab == currentTab
                                val accent = if (tab == ParkWatchTab.REMOTE || tab == ParkWatchTab.ADMIN) {
                                    TelemetryAmber
                                } else {
                                    SignalEmerald
                                }
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { currentTab = tab },
                                    modifier = Modifier.testTag(tab.testTag),
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = tab.label
                                        )
                                    },
                                    label = { Text(tab.label, maxLines = 1) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = accent,
                                        selectedTextColor = accent,
                                        indicatorColor = if (accent == TelemetryAmber) TelemetryAmberContainer else SignalEmeraldContainer,
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                )
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = GunmetalSurface,
                        modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                    ) {
                        Spacer(Modifier.size(12.dp))
                        ParkWatchTab.entries.forEach { tab ->
                            val selected = tab == currentTab
                            val accent = if (tab == ParkWatchTab.REMOTE || tab == ParkWatchTab.ADMIN) {
                                TelemetryAmber
                            } else {
                                SignalEmerald
                            }
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                modifier = Modifier.testTag(tab.testTag),
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = accent,
                                    selectedTextColor = accent,
                                    indicatorColor = if (accent == TelemetryAmber) TelemetryAmberContainer else SignalEmeraldContainer,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            )
                        }
                    }
                    Spacer(Modifier.width(1.dp).background(HairlineBezel))
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    when (currentTab) {
                        ParkWatchTab.HOTSPOT -> HotspotCameraScreen(viewModel = viewModel)
                        ParkWatchTab.CLIPS -> ClipsScreen(viewModel = viewModel)
                        ParkWatchTab.REMOTE -> RemoteAccessScreen(viewModel = viewModel)
                        ParkWatchTab.ADMIN -> AdminPanelScreen(viewModel = viewModel)
                    }
                }
            }
        }
    }
}
