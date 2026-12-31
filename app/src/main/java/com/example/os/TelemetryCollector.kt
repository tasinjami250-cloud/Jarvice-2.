package com.example.os

import android.Manifest
import android.app.KeyguardManager
import android.app.NotificationManager
import android.bluetooth.BluetoothManager
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.StatFs
import android.provider.Settings
import android.view.Display
import android.view.Surface
import androidx.core.content.ContextCompat
import com.example.security.SecurityFirewall
import com.example.services.JarvisAccessibilityService
import com.example.services.JarvisNotificationListenerService
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class CapabilityFlags(
    val a11yOk: Boolean = false,
    val notifOk: Boolean = false,
    val dndPolicyOk: Boolean = false,
    val micOk: Boolean = false,
    val overlayOk: Boolean = false,
    val writeSettingsOk: Boolean = false,
    val contactsOk: Boolean = false,
    val callPhoneOk: Boolean = false,
    val batteryUnrestricted: Boolean = false,
    val onlineOk: Boolean = false,
    val visionAttached: Boolean = false
) {
    val grantedAccessCount: Int
        get() = listOf(
            a11yOk, notifOk, overlayOk, writeSettingsOk,
            dndPolicyOk, batteryUnrestricted, micOk, contactsOk, callPhoneOk
        ).count { it }

    val totalAccessCount: Int
        get() = 9

    val missingCoreCount: Int
        get() = listOf(a11yOk, notifOk, micOk).count { !it }
}

data class DeviceTelemetry(
    val currentDatetimeIso: String = "",
    val timezoneLocale: String = "Asia/Dhaka",
    val screenState: String = "UNKNOWN",
    val activePackage: String = "",
    val activeAppLabel: String = "",
    val batteryLevel: Int = -1,
    val isCharging: Boolean = false,
    val batteryTempC: Float = 0f,
    val networkType: String = "NONE",
    val isOnline: Boolean = false,
    val netQuality: String = "UNKNOWN",
    val ringerMode: String = "UNKNOWN",
    val mediaVolumePercent: Int = 0,
    val audioRoute: String = "Speaker",
    val wifiEnabled: Boolean = false,
    val bluetoothEnabled: Boolean = false,
    val dndActive: Boolean = false,
    val inCall: Boolean = false,
    val freeStorageGb: Double = 0.0,
    val totalStorageGb: Double = 0.0,
    val clipboardHint: String = "Empty",
    val deviceModel: String = "",
    val androidVersion: String = "",
    val screenResolution: String = "",
    val densityDpi: Int = 0,
    val unreadNotifCount: Int = 0,
    val suspiciousNotifCount: Int = 0,
    val capabilities: CapabilityFlags = CapabilityFlags()
) {
    fun toPromptContextBlock(
        memorySnapshot: String,
        notificationDigest: String,
        screenSummary: String,
        outputMode: String
    ): String {
        return buildString {
            appendLine("=== LIVE RUNTIME TELEMETRY ===")
            appendLine("- CURRENT_DATETIME: $currentDatetimeIso")
            appendLine("- TIMEZONE / LOCALE: $timezoneLocale")
            appendLine("- OUTPUT_MODE: $outputMode")
            appendLine("- SCREEN_STATE: $screenState")
            appendLine("- ACTIVE_FOREGROUND_APP: ${activePackage.ifBlank { "unknown" }} (${activeAppLabel.ifBlank { "unknown" }})")
            appendLine("- BATTERY_TELEMETRY: ${batteryLevel}% | Charging: $isCharging | Temp: ${"%.1f".format(batteryTempC)}C")
            appendLine("- NETWORK_STATUS: $networkType | Connected: $isOnline | SpeedHint: $netQuality")
            appendLine("- AUDIO_STATE: $ringerMode | MediaVol: ${mediaVolumePercent}% | Route: $audioRoute")
            appendLine("- BLUETOOTH_WIFI_STATUS: WIFI=$wifiEnabled | BT=$bluetoothEnabled | DND=$dndActive")
            appendLine("- CALL_STATE: InCall=$inCall")
            appendLine("- STORAGE: ${"%.1f".format(freeStorageGb)} GB free / ${"%.1f".format(totalStorageGb)} GB total")
            appendLine("- CLIPBOARD_PREVIEW: $clipboardHint")
            appendLine("- UNREAD_NOTIFICATIONS ($unreadNotifCount total, $suspiciousNotifCount flagged):\n$notificationDigest")
            appendLine("- CAPABILITY_FLAGS: A11Y=${capabilities.a11yOk} | NOTIF=${capabilities.notifOk} | OVERLAY=${capabilities.overlayOk} | WRITE_SETTINGS=${capabilities.writeSettingsOk} | DND_POLICY=${capabilities.dndPolicyOk} | BATTERY_UNRESTRICTED=${capabilities.batteryUnrestricted} | MIC=${capabilities.micOk} | CONTACTS=${capabilities.contactsOk} | CALL_PHONE=${capabilities.callPhoneOk} | ONLINE=${capabilities.onlineOk} | VISION=${capabilities.visionAttached}")
            appendLine("- DEVICE_SPEC: $deviceModel | Android $androidVersion | Screen $screenResolution | Density ${densityDpi}dpi")
            appendLine("- ACCESSIBILITY_SCREEN_SNAPSHOT:\n$screenSummary")
            appendLine("- USER_MEMORY_SNAPSHOT:\n$memorySnapshot")
            appendLine("==============================")
        }
    }
}

class TelemetryCollector(private val context: Context) {

    fun collect(timezoneId: String = "Asia/Dhaka", hasAttachedImage: Boolean = false): DeviceTelemetry {
        val tz = TimeZone.getTimeZone(timezoneId)
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX (EEEE)", Locale.ENGLISH).apply {
            timeZone = tz
        }
        val nowIso = sdf.format(Date())

        // Battery
        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val batteryPct = if (level >= 0 && scale > 0) (level * 100 / scale) else -1
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val tempTenths = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val tempC = tempTenths / 10f

        // Network
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val activeNetwork = cm?.activeNetwork
        val caps = if (activeNetwork != null) cm.getNetworkCapabilities(activeNetwork) else null
        val isOnline = caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        val netType = when {
            caps == null -> "NONE"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "WIFI"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "CELLULAR"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ETHERNET"
            else -> "OTHER"
        }
        val netQuality = when {
            !isOnline -> "OFFLINE"
            caps.linkDownstreamBandwidthKbps > 20_000 -> "FAST"
            caps.linkDownstreamBandwidthKbps > 3_000 -> "MODERATE"
            else -> "LOW"
        }

        // Wi-Fi & BT
        val wifiEnabled = try {
            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            wm?.isWifiEnabled == true
        } catch (_: Exception) {
            netType == "WIFI"
        }

        val btEnabled = try {
            val bm = context.getSystemService(BluetoothManager::class.java)
            bm?.adapter?.isEnabled == true
        } catch (_: Exception) {
            false
        }

        // Audio
        val audio = context.getSystemService(AudioManager::class.java)
        val ringerMode = when (audio?.ringerMode) {
            AudioManager.RINGER_MODE_SILENT -> "SILENT"
            AudioManager.RINGER_MODE_VIBRATE -> "VIBRATE"
            AudioManager.RINGER_MODE_NORMAL -> "NORMAL"
            else -> "UNKNOWN"
        }
        val mediaVol = audio?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0
        val mediaMax = (audio?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15).coerceAtLeast(1)
        val mediaPct = (mediaVol * 100) / mediaMax
        val inCall = audio?.mode == AudioManager.MODE_IN_CALL ||
            audio?.mode == AudioManager.MODE_IN_COMMUNICATION
        val audioRoute = if (audio != null) {
            val outputs = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            when {
                outputs.any {
                    it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                        it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
                } -> "Bluetooth Audio"
                outputs.any {
                    it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                        it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                        it.type == AudioDeviceInfo.TYPE_USB_HEADSET
                } -> "Headphones"
                else -> "Speaker"
            }
        } else "Speaker"

        // DND
        val nm = context.getSystemService(NotificationManager::class.java)
        val dndActive = nm != null && nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL
        val dndPolicyOk = nm?.isNotificationPolicyAccessGranted == true

        // Screen & DisplayManager rotation (API 24-37+ safe)
        val pm = context.getSystemService(PowerManager::class.java)
        val km = context.getSystemService(KeyguardManager::class.java)
        val screenOn = pm?.isInteractive ?: true
        val locked = km?.isKeyguardLocked ?: false
        val dm = context.getSystemService(DisplayManager::class.java)
        val rotation = dm?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0
        val orientation = if (rotation == Surface.ROTATION_90 || rotation == Surface.ROTATION_270) {
            "LANDSCAPE"
        } else "PORTRAIT"
        val screenState = "${if (screenOn) "ON" else "OFF"}, ${if (locked) "LOCKED" else "UNLOCKED"}, $orientation"

        val metrics = context.resources.displayMetrics
        val resolution = "${metrics.widthPixels}x${metrics.heightPixels}"

        // Storage
        val stat = StatFs(Environment.getDataDirectory().path)
        val freeGb = stat.availableBytes / (1024.0 * 1024.0 * 1024.0)
        val totalGb = stat.totalBytes / (1024.0 * 1024.0 * 1024.0)

        // Clipboard (masked for OTP/PIN/card)
        val clipboardHint = try {
            val clip = context.getSystemService(ClipboardManager::class.java)
            val text = clip?.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
            if (text.isBlank()) "Empty" else SecurityFirewall.maskSensitiveText(text).take(100)
        } catch (_: Exception) {
            "Restricted"
        }

        // Capabilities
        val a11yOk = isAccessibilityServiceEnabled()
        val notifOk = isNotificationListenerEnabled()
        val overlayOk = Settings.canDrawOverlays(context)
        val writeSettingsOk = Settings.System.canWrite(context)
        val batteryUnrestricted = pm?.isIgnoringBatteryOptimizations(context.packageName) ?: false
        val micOk = ContextCompat.checkSelfPermission(
            context, Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        val contactsOk = ContextCompat.checkSelfPermission(
            context, Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
        val callPhoneOk = ContextCompat.checkSelfPermission(
            context, Manifest.permission.CALL_PHONE
        ) == PackageManager.PERMISSION_GRANTED

        val activePkg = JarvisAccessibilityService.activePackage.value.ifBlank { context.packageName }
        val activeLabel = try {
            val appInfo = context.packageManager.getApplicationInfo(activePkg, 0)
            context.packageManager.getApplicationLabel(appInfo).toString()
        } catch (_: Exception) {
            activePkg.substringAfterLast(".")
        }

        val notifs = JarvisNotificationListenerService.notifications.value

        return DeviceTelemetry(
            currentDatetimeIso = nowIso,
            timezoneLocale = timezoneId,
            screenState = screenState,
            activePackage = activePkg,
            activeAppLabel = activeLabel,
            batteryLevel = batteryPct,
            isCharging = isCharging,
            batteryTempC = tempC,
            networkType = netType,
            isOnline = isOnline,
            netQuality = netQuality,
            ringerMode = ringerMode,
            mediaVolumePercent = mediaPct,
            audioRoute = audioRoute,
            wifiEnabled = wifiEnabled,
            bluetoothEnabled = btEnabled,
            dndActive = dndActive,
            inCall = inCall,
            freeStorageGb = freeGb,
            totalStorageGb = totalGb,
            clipboardHint = clipboardHint,
            deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}",
            androidVersion = "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            screenResolution = resolution,
            densityDpi = metrics.densityDpi,
            unreadNotifCount = notifs.size,
            suspiciousNotifCount = notifs.count { it.isSuspicious },
            capabilities = CapabilityFlags(
                a11yOk = a11yOk,
                notifOk = notifOk,
                dndPolicyOk = dndPolicyOk,
                micOk = micOk,
                overlayOk = overlayOk,
                writeSettingsOk = writeSettingsOk,
                contactsOk = contactsOk,
                callPhoneOk = callPhoneOk,
                batteryUnrestricted = batteryUnrestricted,
                onlineOk = isOnline,
                visionAttached = hasAttachedImage
            )
        )
    }

    fun isAccessibilityServiceEnabled(): Boolean {
        if (JarvisAccessibilityService.isConnected.value) return true
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ).orEmpty()
        return enabled.contains(context.packageName, ignoreCase = true)
    }

    fun isNotificationListenerEnabled(): Boolean {
        if (JarvisNotificationListenerService.isConnected.value) return true
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            "enabled_notification_listeners"
        ).orEmpty()
        return enabled.contains(context.packageName, ignoreCase = true)
    }

    fun formatNotificationsForPrompt(): String {
        val list = JarvisNotificationListenerService.notifications.value
        if (!isNotificationListenerEnabled()) {
            return "Notification Listener permission is OFF."
        }
        if (list.isEmpty()) return "No unread notifications."
        return list.take(12).joinToString("\n") { item ->
            val flag = if (item.isSuspicious) " [SECURITY_WARNING: ${item.riskReasons.joinToString()}]" else ""
            val reply = if (item.supportsReply) " [supports_reply=true]" else ""
            "- key=${item.key} | app=${item.appLabel} | from=${item.title}: ${item.text}$reply$flag"
        }
    }

    fun formatScreenSnapshotForPrompt(): String {
        val svc = JarvisAccessibilityService.instance()
            ?: return if (isAccessibilityServiceEnabled()) {
                "Accessibility service enabled, waiting for window focus."
            } else {
                "Accessibility Perception Bridge is OFF."
            }
        val snap = svc.captureScreenSnapshot(maxNodes = 100)
        if (snap.nodes.isEmpty()) return "No accessible nodes on screen (${snap.packageName})."
        return buildString {
            appendLine("app=${snap.packageName} class=${snap.className.substringAfterLast(".")}")
            snap.nodes.take(75).forEach { n ->
                val flags = buildList {
                    if (n.clickable) add("click")
                    if (n.editable) add("edit")
                    if (n.checked) add("checked")
                    if (n.scrollable) add("scroll")
                    if (n.isPassword) add("PASSWORD_MASKED")
                }.joinToString(",")
                val label = listOfNotNull(
                    n.text.takeIf { it.isNotBlank() },
                    n.contentDesc.takeIf { it.isNotBlank() }?.let { "desc:$it" }
                ).joinToString(" | ")
                appendLine("  ${n.nodeId} [${n.className}] \"$label\" ${n.bounds} ($flags)")
            }
        }
    }
}
