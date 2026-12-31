package com.example.ui.screens

import android.Manifest
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BatterySaver
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BrightnessHigh
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.DoNotDisturbOn
import androidx.compose.material.icons.filled.FlashlightOff
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ai.JarvisUiState
import com.example.os.InstalledAppInfo
import com.example.services.NotificationDigestItem

@Composable
fun TelemetryScreen(
    uiState: JarvisUiState,
    installedApps: List<InstalledAppInfo>,
    onRefresh: () -> Unit,
    onToggleTorch: () -> Unit,
    onSetVolume: (Int) -> Unit,
    onSetRinger: (String) -> Unit,
    onToggleDnd: () -> Unit,
    onOpenSettings: (String) -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenNotifListenerSettings: () -> Unit,
    onOpenDndSettings: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onOpenWriteSettings: () -> Unit,
    onOpenBatteryOptSettings: () -> Unit,
    onLaunchApp: (String) -> Unit,
    onDismissNotification: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val t = uiState.telemetry
    val caps = t.capabilities
    var sliderVol by remember(t.mediaVolumePercent) { mutableFloatStateOf(t.mediaVolumePercent.toFloat()) }

    val runtimePermissions = remember {
        buildList {
            add(Manifest.permission.RECORD_AUDIO)
            add(Manifest.permission.READ_CONTACTS)
            add(Manifest.permission.CALL_PHONE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }.toTypedArray()
    }

    val multiPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        onRefresh()
    }

    val allRuntimeGranted = caps.micOk && caps.contactsOk && caps.callPhoneOk
    val nextMissingSpecialAction: (() -> Unit)? = when {
        !caps.a11yOk -> onOpenAccessibilitySettings
        !caps.notifOk -> onOpenNotifListenerSettings
        !caps.overlayOk -> onOpenOverlaySettings
        !caps.writeSettingsOk -> onOpenWriteSettings
        !caps.dndPolicyOk -> onOpenDndSettings
        !caps.batteryUnrestricted -> onOpenBatteryOptSettings
        else -> null
    }

    val primary = MaterialTheme.colorScheme.primary
    val gold = MaterialTheme.colorScheme.secondary
    val emerald = MaterialTheme.colorScheme.tertiary
    val bgVoid = MaterialTheme.colorScheme.background

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(primary.copy(alpha = 0.08f), bgVoid),
                    radius = 950f
                )
            )
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .align(Alignment.TopCenter)
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(top = 14.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Telemetry & Access",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "${t.deviceModel} · Android ${t.androidVersion}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                        shape = CircleShape
                    ) {
                        IconButton(
                            onClick = onRefresh,
                            modifier = Modifier.testTag("refresh_telemetry_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = "Refresh telemetry",
                                tint = primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            // FULL ACCESS SETUP CENTER (Hero Card)
            item {
                val allGranted = caps.grantedAccessCount == caps.totalAccessCount
                val accent = if (allGranted) emerald else gold
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("full_access_setup_card"),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
                    shape = MaterialTheme.shapes.large
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                color = accent.copy(alpha = 0.14f),
                                shape = CircleShape,
                                modifier = Modifier.size(34.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (allGranted) Icons.Filled.CheckCircle else Icons.Filled.TouchApp,
                                        contentDescription = null,
                                        tint = accent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "FULL ACCESS SETUP",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = accent
                                )
                                Text(
                                    text = if (allGranted) "All autonomous controls active"
                                    else "Enable switches below so J.A.R.V.I.S. can click & act",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Surface(
                                color = accent.copy(alpha = 0.16f),
                                shape = CircleShape
                            ) {
                                Text(
                                    text = "${caps.grantedAccessCount}/${caps.totalAccessCount}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = accent,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }

                        LinearProgressIndicator(
                            progress = { caps.grantedAccessCount.toFloat() / caps.totalAccessCount.toFloat() },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape),
                            color = accent,
                            trackColor = MaterialTheme.colorScheme.outline
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { multiPermLauncher.launch(runtimePermissions) },
                                enabled = !allRuntimeGranted,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("grant_runtime_permissions_button")
                            ) {
                                Text(
                                    text = if (allRuntimeGranted) "Runtime Ready" else "Grant Runtime",
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                            FilledTonalButton(
                                onClick = { nextMissingSpecialAction?.invoke() },
                                enabled = nextMissingSpecialAction != null,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("open_next_missing_access_button")
                            ) {
                                Text(
                                    text = if (nextMissingSpecialAction != null) "Next Missing" else "All Enabled",
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }

                        // #1 Autonomous Screen Click & Control (Highlighted)
                        BridgeStatusRow(
                            icon = Icons.Filled.AccessibilityNew,
                            title = "Autonomous Screen Click & Control",
                            subtitle = if (caps.a11yOk) "Active · Click, scroll, search & gestures ready (${t.activeAppLabel})"
                            else "Required · Tap to enable Accessibility for auto-click everywhere",
                            enabled = caps.a11yOk,
                            emphasized = !caps.a11yOk,
                            onOpen = onOpenAccessibilitySettings,
                            testTag = "open_a11y_settings_button"
                        )
                        BridgeStatusRow(
                            icon = Icons.Filled.NotificationsActive,
                            title = "Notification Listener Bridge",
                            subtitle = if (caps.notifOk) "Active · ${uiState.notifications.size} live items"
                            else "Disabled · Read unread alerts & reply safely",
                            enabled = caps.notifOk,
                            onOpen = onOpenNotifListenerSettings,
                            testTag = "open_notif_settings_button"
                        )
                        BridgeStatusRow(
                            icon = Icons.Filled.PictureInPictureAlt,
                            title = "Floating Icon Overlay",
                            subtitle = when {
                                uiState.isFloatingOrbActive -> "Active · Floating orb visible"
                                uiState.canDrawOverlays -> "Allowed · Ready to launch over apps"
                                else -> "Disabled · Allow display over other apps"
                            },
                            enabled = uiState.canDrawOverlays,
                            onOpen = onOpenOverlaySettings,
                            testTag = "open_overlay_settings_button"
                        )
                        BridgeStatusRow(
                            icon = Icons.Filled.BrightnessHigh,
                            title = "Modify System Settings",
                            subtitle = if (caps.writeSettingsOk) "Active · Direct screen brightness control"
                            else "Disabled · Enable for exact brightness control",
                            enabled = caps.writeSettingsOk,
                            onOpen = onOpenWriteSettings,
                            testTag = "open_write_settings_button"
                        )
                        BridgeStatusRow(
                            icon = Icons.Filled.DoNotDisturbOn,
                            title = "DND / Ringer Policy Access",
                            subtitle = if (caps.dndPolicyOk) "Active · Can toggle Silent & DND"
                            else "Disabled · Required for Silent/DND automation",
                            enabled = caps.dndPolicyOk,
                            onOpen = onOpenDndSettings,
                            testTag = "open_dnd_settings_button"
                        )
                        BridgeStatusRow(
                            icon = Icons.Filled.BatterySaver,
                            title = "Unrestricted Background Battery",
                            subtitle = if (caps.batteryUnrestricted) "Active · Always ready while idle"
                            else "Optimized · Exclude J.A.R.V.I.S. for background uptime",
                            enabled = caps.batteryUnrestricted,
                            onOpen = onOpenBatteryOptSettings,
                            testTag = "open_battery_opt_settings_button"
                        )
                        BridgeStatusRow(
                            icon = Icons.Filled.Mic,
                            title = "Microphone (Voice Commands)",
                            subtitle = if (caps.micOk) "Granted · Bangla & English speech input"
                            else "Tap to grant voice command access",
                            enabled = caps.micOk,
                            onOpen = { multiPermLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO)) },
                            testTag = "grant_mic_permission_button"
                        )
                        BridgeStatusRow(
                            icon = Icons.Filled.Contacts,
                            title = "Contacts Lookup",
                            subtitle = if (caps.contactsOk) "Granted · Resolve names to numbers"
                            else "Tap to grant contacts lookup access",
                            enabled = caps.contactsOk,
                            onOpen = { multiPermLauncher.launch(arrayOf(Manifest.permission.READ_CONTACTS)) },
                            testTag = "grant_contacts_permission_button"
                        )
                        BridgeStatusRow(
                            icon = Icons.Filled.Call,
                            title = "Direct Phone Calls",
                            subtitle = if (caps.callPhoneOk) "Granted · Places approved Tier-2 calls"
                            else "Tap to grant direct phone call access",
                            enabled = caps.callPhoneOk,
                            onOpen = { multiPermLauncher.launch(arrayOf(Manifest.permission.CALL_PHONE)) },
                            testTag = "grant_call_permission_button"
                        )
                    }
                }
            }

            // Core Hardware Cards
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TelemetryMetricCard(
                        icon = if (t.isCharging) Icons.Filled.BatteryChargingFull else Icons.Filled.BatteryStd,
                        title = "BATTERY",
                        value = if (t.batteryLevel >= 0) "${t.batteryLevel}%" else "--",
                        subtitle = "${if (t.isCharging) "Charging" else "Battery"} · ${"%.1f".format(t.batteryTempC)}°C",
                        highlightColor = when {
                            t.batteryLevel in 0..15 -> MaterialTheme.colorScheme.error
                            t.isCharging -> emerald
                            else -> primary
                        },
                        modifier = Modifier.weight(1f)
                    )
                    val usedRatio = if (t.totalStorageGb > 0) {
                        ((t.totalStorageGb - t.freeStorageGb) / t.totalStorageGb).toFloat().coerceIn(0f, 1f)
                    } else 0f
                    Card(
                        modifier = Modifier.weight(1f),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                        shape = MaterialTheme.shapes.medium
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Filled.Storage, contentDescription = null, tint = primary, modifier = Modifier.size(16.dp))
                                Text("STORAGE", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "${"%.1f".format(t.freeStorageGb)} GB",
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "free of ${"%.0f".format(t.totalStorageGb)} GB",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            LinearProgressIndicator(
                                progress = { usedRatio },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(CircleShape),
                                color = primary,
                                trackColor = MaterialTheme.colorScheme.outline
                            )
                        }
                    }
                }
            }

            // Quick Tier-1 Hardware Controls
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                    shape = MaterialTheme.shapes.large
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "TIER-1 DIRECT CONTROLS",
                            style = MaterialTheme.typography.labelMedium,
                            color = primary
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalButton(
                                onClick = onToggleTorch,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("quick_torch_button")
                            ) {
                                Icon(
                                    imageVector = if (uiState.isTorchOn) Icons.Filled.FlashlightOn else Icons.Filled.FlashlightOff,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (uiState.isTorchOn) "Torch ON" else "Torch")
                            }
                            FilledTonalButton(
                                onClick = onToggleDnd,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("quick_dnd_button")
                            ) {
                                Icon(Icons.Filled.DoNotDisturbOn, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (t.dndActive) "DND ON" else "DND")
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.AutoMirrored.Filled.VolumeUp,
                                contentDescription = "Media volume",
                                tint = primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Media Volume ${sliderVol.toInt()}%",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Slider(
                            value = sliderVol,
                            onValueChange = { sliderVol = it },
                            onValueChangeFinished = { onSetVolume(sliderVol.toInt()) },
                            valueRange = 0f..100f,
                            modifier = Modifier.testTag("media_volume_slider")
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf("NORMAL", "VIBRATE", "SILENT").forEach { mode ->
                                val selected = t.ringerMode == mode
                                if (selected) {
                                    Button(
                                        onClick = { onSetRinger(mode) },
                                        modifier = Modifier.weight(1f).height(48.dp)
                                    ) {
                                        Text(mode.take(4), style = MaterialTheme.typography.labelSmall)
                                    }
                                } else {
                                    OutlinedButton(
                                        onClick = { onSetRinger(mode) },
                                        modifier = Modifier.weight(1f).height(48.dp)
                                    ) {
                                        Text(mode.take(4), style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { onOpenSettings(Settings.ACTION_WIFI_SETTINGS) },
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) {
                                Icon(Icons.Filled.Wifi, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Wi-Fi", style = MaterialTheme.typography.labelSmall)
                            }
                            OutlinedButton(
                                onClick = { onOpenSettings(Settings.ACTION_BLUETOOTH_SETTINGS) },
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) {
                                Icon(Icons.Filled.Bluetooth, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Bluetooth", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }

            // Live Notification Digest
            item {
                Text(
                    text = "LIVE NOTIFICATION DIGEST (${uiState.notifications.size})",
                    style = MaterialTheme.typography.labelMedium,
                    color = primary,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            if (uiState.notifications.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                        shape = MaterialTheme.shapes.medium
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Memory,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = if (caps.notifOk) "No unread notifications right now."
                                else "Enable Notification Listener above to stream live masked notifications and scam alerts.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(uiState.notifications.take(10), key = { it.key }) { item ->
                    NotificationDigestCard(item = item, onDismiss = { onDismissNotification(item.key) })
                }
            }

            // Quick Installed App Launcher
            if (installedApps.isNotEmpty()) {
                item {
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Filled.Apps, contentDescription = null, tint = primary, modifier = Modifier.size(16.dp))
                        Text(
                            text = "INSTALLED APPS (${installedApps.size})",
                            style = MaterialTheme.typography.labelMedium,
                            color = primary
                        )
                    }
                }
                items(installedApps.take(12), key = { it.packageName }) { app ->
                    Surface(
                        onClick = { onLaunchApp(app.packageName) },
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(app.label, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                                Text(app.packageName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Icon(Icons.Filled.OpenInNew, contentDescription = "Launch ${app.label}", tint = primary, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TelemetryMetricCard(
    icon: ImageVector,
    title: String,
    value: String,
    subtitle: String,
    highlightColor: Color,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        shape = MaterialTheme.shapes.medium
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(icon, contentDescription = null, tint = highlightColor, modifier = Modifier.size(16.dp))
                Text(title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(value, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun BridgeStatusRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    enabled: Boolean,
    onOpen: () -> Unit,
    testTag: String,
    emphasized: Boolean = false
) {
    val activeColor = MaterialTheme.colorScheme.tertiary
    val pendingColor = MaterialTheme.colorScheme.secondary
    val border = when {
        enabled -> activeColor.copy(alpha = 0.45f)
        emphasized -> pendingColor.copy(alpha = 0.7f)
        else -> MaterialTheme.colorScheme.outline
    }
    val bg = when {
        emphasized && !enabled -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)
        else -> MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.72f)
    }

    Surface(
        onClick = onOpen,
        color = bg,
        border = BorderStroke(1.dp, border),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = (if (enabled) activeColor else if (emphasized) pendingColor else MaterialTheme.colorScheme.onSurfaceVariant).copy(alpha = 0.14f),
                shape = CircleShape,
                modifier = Modifier.size(34.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = when {
                            enabled -> activeColor
                            emphasized -> pendingColor
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (enabled) activeColor else if (emphasized) pendingColor else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (enabled) {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = "Enabled",
                    tint = activeColor,
                    modifier = Modifier
                        .padding(end = 10.dp)
                        .size(20.dp)
                )
            } else {
                IconButton(onClick = onOpen) {
                    Icon(
                        imageVector = Icons.Filled.OpenInNew,
                        contentDescription = stringResource(R.string.cd_open_settings),
                        tint = if (emphasized) pendingColor else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun NotificationDigestCard(
    item: NotificationDigestItem,
    onDismiss: () -> Unit
) {
    val borderColor = if (item.isSuspicious) {
        MaterialTheme.colorScheme.error.copy(alpha = 0.65f)
    } else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (item.isSuspicious) MaterialTheme.colorScheme.errorContainer
            else MaterialTheme.colorScheme.surfaceContainer
        ),
        border = BorderStroke(1.dp, borderColor),
        shape = MaterialTheme.shapes.medium
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (item.isSuspicious) {
                        Icon(
                            Icons.Filled.Shield,
                            contentDescription = "Suspicious notification",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    Text(
                        text = item.appLabel.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (item.isSuspicious) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                    )
                    if (item.supportsReply) {
                        Text(
                            text = "· REPLYABLE",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.tertiary
                        )
                    }
                }
                Spacer(modifier = Modifier.height(3.dp))
                Text(item.title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                Text(item.text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (item.isSuspicious) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Flagged: ${item.riskReasons.joinToString()}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
            IconButton(onClick = onDismiss) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = stringResource(R.string.cd_dismiss_notif),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
