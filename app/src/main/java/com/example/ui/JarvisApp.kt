package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ai.JarvisTab
import com.example.ui.screens.CortexScreen
import com.example.ui.screens.MemoryScreen
import com.example.ui.screens.SystemScreen
import com.example.ui.screens.TelemetryScreen
import com.example.viewmodel.JarvisViewModel

private data class NavItem(
    val tab: JarvisTab,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val NAV_ITEMS = listOf(
    NavItem(JarvisTab.CORTEX, R.string.nav_cortex, Icons.Filled.Radar, Icons.Outlined.Radar, "nav_cortex"),
    NavItem(JarvisTab.TELEMETRY, R.string.nav_telemetry, Icons.Filled.Memory, Icons.Outlined.Memory, "nav_telemetry"),
    NavItem(JarvisTab.MEMORY, R.string.nav_memory, Icons.Filled.Psychology, Icons.Outlined.Psychology, "nav_memory"),
    NavItem(JarvisTab.SYSTEM, R.string.nav_system, Icons.Filled.Tune, Icons.Outlined.Tune, "nav_system"),
)

@Composable
fun JarvisApp(viewModel: JarvisViewModel) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val installedApps by viewModel.installedApps.collectAsStateWithLifecycle()

    // Refresh permissions & telemetry immediately whenever returning from Android Settings
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshTelemetry()
    }

    // Back button from secondary tabs returns cleanly to Cortex Home
    if (uiState.currentTab != JarvisTab.CORTEX) {
        BackHandler { viewModel.selectTab(JarvisTab.CORTEX) }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (!useRail) {
                    Column {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                        )
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                            windowInsets = WindowInsets.navigationBars
                        ) {
                            NAV_ITEMS.forEach { item ->
                                val selected = uiState.currentTab == item.tab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { viewModel.selectTab(item.tab) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                            contentDescription = stringResource(item.labelRes)
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = stringResource(item.labelRes),
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    ),
                                    modifier = Modifier.testTag(item.testTag)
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
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                    ) {
                        NAV_ITEMS.forEach { item ->
                            val selected = uiState.currentTab == item.tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(item.tab) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = stringResource(item.labelRes)
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(item.labelRes),
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                modifier = Modifier.testTag(item.testTag)
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    when (uiState.currentTab) {
                        JarvisTab.CORTEX -> CortexScreen(
                            uiState = uiState,
                            onSendCommand = viewModel::sendCommand,
                            onToggleVoice = viewModel::toggleVoiceListening,
                            onStopSpeaking = viewModel::stopSpeaking,
                            onToggleAutoSpeak = viewModel::setAutoSpeak,
                            onToggleLocale = {
                                val next = when (uiState.preferences.voiceLocale) {
                                    "AUTO" -> "bn-BD"
                                    "bn-BD" -> "en-US"
                                    else -> "AUTO"
                                }
                                viewModel.setVoiceLocale(next)
                            },
                            onToggleFloatingOrb = { viewModel.toggleFloatingOrb() },
                            onOpenAccessSetup = { viewModel.selectTab(JarvisTab.TELEMETRY) },
                            onApproveTier2 = viewModel::approvePendingConfirmation,
                            onCancelTier2 = viewModel::cancelPendingConfirmation,
                            onDismissSecurityBanner = viewModel::dismissSecurityBanner
                        )

                        JarvisTab.TELEMETRY -> TelemetryScreen(
                            uiState = uiState,
                            installedApps = installedApps,
                            onRefresh = viewModel::refreshTelemetry,
                            onToggleTorch = viewModel::toggleFlashlightDirect,
                            onSetVolume = viewModel::setMediaVolumeDirect,
                            onSetRinger = viewModel::setRingerDirect,
                            onToggleDnd = viewModel::toggleDndDirect,
                            onOpenSettings = viewModel::openSystemSettings,
                            onOpenAccessibilitySettings = viewModel::openAccessibilitySettings,
                            onOpenNotifListenerSettings = viewModel::openNotificationListenerSettings,
                            onOpenDndSettings = viewModel::openDndPolicySettings,
                            onOpenOverlaySettings = viewModel::openOverlayPermissionSettings,
                            onOpenWriteSettings = viewModel::openWriteSettings,
                            onOpenBatteryOptSettings = viewModel::openBatteryOptimizationSettings,
                            onLaunchApp = viewModel::launchApp,
                            onDismissNotification = viewModel::dismissNotification
                        )

                        JarvisTab.MEMORY -> MemoryScreen(
                            uiState = uiState,
                            onSaveMemory = viewModel::saveMemoryEntry,
                            onDeleteMemory = viewModel::deleteMemoryEntry,
                            onClearAuditLogs = viewModel::clearAuditLogs
                        )

                        JarvisTab.SYSTEM -> SystemScreen(
                            uiState = uiState,
                            onSaveGeminiApiKey = viewModel::saveGeminiApiKey,
                            onSetGeminiModel = viewModel::setGeminiModel,
                            onTestGeminiConnection = viewModel::testGeminiConnection,
                            onToggleFloatingOrb = viewModel::toggleFloatingOrb,
                            onOpenOverlayPermission = viewModel::openOverlayPermissionSettings,
                            onSetOutputMode = viewModel::setOutputMode,
                            onSetVoiceLocale = viewModel::setVoiceLocale,
                            onSetPreferredAddress = viewModel::setPreferredAddress,
                            onSetAutoSpeak = viewModel::setAutoSpeak,
                            onSetSpeechRate = viewModel::setSpeechRate,
                            onSetFirewallStrict = viewModel::setFirewallStrict,
                            onClearChat = viewModel::clearChatHistory,
                            onClearMemories = viewModel::clearAllMemories
                        )
                    }
                }
            }
        }
    }
}
