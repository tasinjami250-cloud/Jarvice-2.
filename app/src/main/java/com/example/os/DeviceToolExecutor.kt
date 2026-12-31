package com.example.os

import android.Manifest
import android.app.NotificationManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.example.data.JarvisRepository
import com.example.data.MemoryStoreResult
import com.example.security.SecurityFirewall
import com.example.services.JarvisAccessibilityService
import com.example.services.JarvisNotificationListenerService
import kotlinx.coroutines.delay
import org.json.JSONObject

data class InstalledAppInfo(
    val label: String,
    val packageName: String
)

data class ToolExecutionResult(
    val success: Boolean,
    val verifiedDelta: String,
    val statusCode: String // VERIFIED, BLOCKED_TIER3, SECURITY_FLAG, FAILED
)

class DeviceToolExecutor(
    private val context: Context,
    private val repository: JarvisRepository,
    private val telemetryCollector: TelemetryCollector
) {
    private var torchEnabled: Boolean = false
    var onRequestUnlockPrompt: (() -> Unit)? = null

    fun isTorchOn(): Boolean = torchEnabled

    fun listInstalledApps(query: String = ""): List<InstalledAppInfo> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(intent, 0)
            .map { resolveInfo ->
                InstalledAppInfo(
                    label = resolveInfo.loadLabel(pm).toString(),
                    packageName = resolveInfo.activityInfo.packageName
                )
            }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
        return if (query.isBlank()) apps else apps.filter {
            it.label.contains(query, ignoreCase = true) ||
                it.packageName.contains(query, ignoreCase = true)
        }
    }

    fun toggleFlashlight(turnOn: Boolean): ToolExecutionResult {
        return try {
            val cm = context.getSystemService(CameraManager::class.java)
                ?: return ToolExecutionResult(false, "CameraManager unavailable.", "FAILED")
            val torchId = cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return ToolExecutionResult(false, "No flashlight hardware found on this device.", "FAILED")
            cm.setTorchMode(torchId, turnOn)
            torchEnabled = turnOn
            ToolExecutionResult(true, "Flashlight turned ${if (turnOn) "ON" else "OFF"}.", "VERIFIED")
        } catch (e: Exception) {
            ToolExecutionResult(false, "Flashlight toggle failed: ${e.localizedMessage}", "FAILED")
        }
    }

    fun setMediaVolumePercent(percent: Int): ToolExecutionResult {
        return try {
            val audio = context.getSystemService(AudioManager::class.java)
                ?: return ToolExecutionResult(false, "AudioManager unavailable.", "FAILED")
            val clamped = percent.coerceIn(0, 100)
            val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val target = (max * clamped) / 100
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
            val actualPct = if (max > 0) (audio.getStreamVolume(AudioManager.STREAM_MUSIC) * 100) / max else 0
            ToolExecutionResult(true, "Media volume verified at $actualPct%.", "VERIFIED")
        } catch (e: Exception) {
            ToolExecutionResult(false, "Volume change failed: ${e.localizedMessage}", "FAILED")
        }
    }

    fun setRingerMode(mode: String): ToolExecutionResult {
        return try {
            val audio = context.getSystemService(AudioManager::class.java)
                ?: return ToolExecutionResult(false, "AudioManager unavailable.", "FAILED")
            val nm = context.getSystemService(NotificationManager::class.java)
            when (mode.uppercase()) {
                "SILENT" -> {
                    if (nm != null && !nm.isNotificationPolicyAccessGranted) {
                        openSettingsAction(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
                        return ToolExecutionResult(
                            false,
                            "Do Not Disturb access required for Silent mode. Opened permission settings.",
                            "FAILED"
                        )
                    }
                    audio.ringerMode = AudioManager.RINGER_MODE_SILENT
                }
                "VIBRATE" -> audio.ringerMode = AudioManager.RINGER_MODE_VIBRATE
                "NORMAL" -> audio.ringerMode = AudioManager.RINGER_MODE_NORMAL
                else -> return ToolExecutionResult(false, "Unknown ringer mode: $mode", "FAILED")
            }
            ToolExecutionResult(true, "Ringer mode set to ${mode.uppercase()}.", "VERIFIED")
        } catch (e: Exception) {
            ToolExecutionResult(false, "Ringer change failed: ${e.localizedMessage}", "FAILED")
        }
    }

    fun setDnd(enable: Boolean): ToolExecutionResult {
        return try {
            val nm = context.getSystemService(NotificationManager::class.java)
                ?: return ToolExecutionResult(false, "NotificationManager unavailable.", "FAILED")
            if (!nm.isNotificationPolicyAccessGranted) {
                openSettingsAction(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
                return ToolExecutionResult(
                    false,
                    "Notification Policy access is OFF. Opened DND permission settings.",
                    "FAILED"
                )
            }
            val filter = if (enable) NotificationManager.INTERRUPTION_FILTER_PRIORITY
            else NotificationManager.INTERRUPTION_FILTER_ALL
            nm.setInterruptionFilter(filter)
            ToolExecutionResult(true, "Do Not Disturb turned ${if (enable) "ON" else "OFF"}.", "VERIFIED")
        } catch (e: Exception) {
            ToolExecutionResult(false, "DND toggle failed: ${e.localizedMessage}", "FAILED")
        }
    }

    fun openWriteSettings(): ToolExecutionResult {
        return try {
            val intent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            ToolExecutionResult(true, "Opened Modify System Settings permission.", "VERIFIED")
        } catch (e: Exception) {
            ToolExecutionResult(false, "Failed to open write settings: ${e.localizedMessage}", "FAILED")
        }
    }

    fun openBatteryOptimizationSettings(): ToolExecutionResult {
        return try {
            val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            ToolExecutionResult(true, "Opened Battery Optimization settings.", "VERIFIED")
        } catch (e: Exception) {
            ToolExecutionResult(false, "Failed to open battery settings: ${e.localizedMessage}", "FAILED")
        }
    }

    fun setBrightnessPercent(percent: Int): ToolExecutionResult {
        if (!Settings.System.canWrite(context)) {
            openWriteSettings()
            return ToolExecutionResult(
                false,
                "Modify System Settings access is OFF. Opened permission screen so you can enable exact brightness control.",
                "FAILED"
            )
        }
        return try {
            val clamped = percent.coerceIn(1, 100)
            val rawValue = ((clamped / 100f) * 255f).toInt().coerceIn(5, 255)
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
            )
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS,
                rawValue
            )
            ToolExecutionResult(true, "Screen brightness set to $clamped%.", "VERIFIED")
        } catch (e: Exception) {
            ToolExecutionResult(false, "Brightness change failed: ${e.localizedMessage}", "FAILED")
        }
    }

    fun lookupContacts(query: String): ToolExecutionResult {
        val granted = ContextCompat.checkSelfPermission(
            context, Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            return ToolExecutionResult(
                false,
                "Contacts permission is OFF. Enable it in the Telemetry Setup Center to look up saved numbers.",
                "FAILED"
            )
        }
        val clean = query.trim()
        val matches = mutableListOf<String>()
        return try {
            val selection = if (clean.isNotBlank()) {
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?"
            } else null
            val selectionArgs = if (clean.isNotBlank()) arrayOf("%$clean%") else null
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER
                ),
                selection,
                selectionArgs,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
            )?.use { cursor ->
                val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                while (cursor.moveToNext() && matches.size < 10) {
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else ""
                    val num = if (numIdx >= 0) cursor.getString(numIdx).orEmpty() else ""
                    if (name.isNotBlank() && num.isNotBlank()) {
                        val entry = "$name: $num"
                        if (matches.none { it.equals(entry, ignoreCase = true) }) {
                            matches.add(entry)
                        }
                    }
                }
            }
            if (matches.isEmpty()) ToolExecutionResult(true, "No saved contacts matched '$clean'.", "VERIFIED")
            else ToolExecutionResult(true, matches.joinToString(" | "), "VERIFIED")
        } catch (e: Exception) {
            ToolExecutionResult(false, "Contact lookup failed: ${e.localizedMessage}", "FAILED")
        }
    }

    fun openSettingsAction(action: String): ToolExecutionResult {
        return try {
            val intent = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            ToolExecutionResult(true, "Opened system screen: ${action.substringAfterLast(".")}.", "VERIFIED")
        } catch (e: Exception) {
            ToolExecutionResult(false, "Unable to open $action: ${e.localizedMessage}", "FAILED")
        }
    }

    fun openAppDetailsSettings(): ToolExecutionResult {
        return try {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            ToolExecutionResult(true, "Opened J.A.R.V.I.S. app settings.", "VERIFIED")
        } catch (e: Exception) {
            ToolExecutionResult(false, "Failed to open app settings: ${e.localizedMessage}", "FAILED")
        }
    }

    fun launchAppByQuery(packageOrName: String): ToolExecutionResult {
        val pm = context.packageManager
        val directIntent = pm.getLaunchIntentForPackage(packageOrName)
        if (directIntent != null) {
            directIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(directIntent)
            return ToolExecutionResult(true, "Launched $packageOrName.", "VERIFIED")
        }

        // Smart phonetic/alias lookup for Bangladesh & global apps (handles Bengali/Banglish STT variants)
        val normalized = packageOrName.trim().lowercase()
        val aliasPackages = when {
            normalized.contains("whatsapp") || normalized.contains("hoatsap") || normalized.contains("what's up") || normalized.contains("ওয়াটস") || normalized.contains("হোয়াটস") ->
                listOf("com.whatsapp", "com.whatsapp.w4b")
            normalized == "imo" || normalized.contains("imo ") || normalized.contains("ইমো") ->
                listOf("com.imo.android.imoim", "com.imo.android.imoimhd", "com.imo.android.imolite")
            normalized.contains("messenger") || normalized.contains("মেসেঞ্জার") ->
                listOf("com.facebook.orca", "com.facebook.mlite")
            normalized.contains("telegram") || normalized.contains("টেলিগ্রাম") ->
                listOf("org.telegram.messenger", "org.thunderdog.challegram")
            normalized.contains("youtube") || normalized.contains("ইউটিউব") ->
                listOf("com.google.android.youtube")
            normalized.contains("bkash") || normalized.contains("bikas") || normalized.contains("বিকাশ") ->
                listOf("com.bKash.customerapp")
            normalized.contains("nagad") || normalized.contains("nogod") || normalized.contains("নগদ") ->
                listOf("com.konasl.nagad")
            normalized.contains("facebook") || normalized == "fb" || normalized.contains("ফেসবুক") ->
                listOf("com.facebook.katana", "com.facebook.lite")
            else -> emptyList()
        }
        for (pkg in aliasPackages) {
            val aliasIntent = pm.getLaunchIntentForPackage(pkg)
            if (aliasIntent != null) {
                aliasIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(aliasIntent)
                return ToolExecutionResult(true, "Launched $pkg (matched '$packageOrName').", "VERIFIED")
            }
        }

        val matches = listInstalledApps(packageOrName)
        val best = matches.firstOrNull()
            ?: return ToolExecutionResult(false, "No installed app matched '$packageOrName'.", "FAILED")
        val launchIntent = pm.getLaunchIntentForPackage(best.packageName)
            ?: return ToolExecutionResult(false, "Could not obtain launch intent for ${best.label}.", "FAILED")
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(launchIntent)
        return ToolExecutionResult(true, "Launched ${best.label} (${best.packageName}).", "VERIFIED")
    }

    private suspend fun waitAndSummarizeScreen(delayMs: Long): String {
        delay(delayMs.coerceIn(200L, 3_000L))
        val svc = JarvisAccessibilityService.instance() ?: return ""
        val snap = svc.captureScreenSnapshot(maxNodes = 90)
        if (snap.nodes.isEmpty()) return " [screen: ${snap.packageName}, loading or empty]"
        val preview = snap.nodes.take(28).joinToString(" | ") { n ->
            val label = n.text.ifBlank { n.contentDesc }.take(40)
            if (label.isBlank()) "${n.nodeId}:${n.className}" else "${n.nodeId}:\"$label\""
        }
        return " [fresh_screen=${snap.packageName}: $preview]"
    }

    suspend fun executeTool(
        toolName: String,
        argsJson: String,
        tier: String,
        userApprovedTier2: Boolean = false
    ): ToolExecutionResult {
        val args = try {
            if (argsJson.isBlank()) JSONObject() else JSONObject(argsJson)
        } catch (_: Exception) {
            JSONObject()
        }

        // Hard Tier-3 safety check for PIN/password/OTP actions
        if (tier == "TIER_3") {
            repository.logAudit(toolName, tier, argsJson, "BLOCKED_TIER3", "Manual user-only boundary enforced.")
            return ToolExecutionResult(
                false,
                "Blocked by Tier-3 Security Firewall: manual user action required for PIN/OTP/security operations.",
                "BLOCKED_TIER3"
            )
        }

        val result = when (toolName.lowercase()) {
            "get_device_telemetry", "get_storage_info" -> {
                val t = telemetryCollector.collect()
                ToolExecutionResult(
                    true,
                    "Battery ${t.batteryLevel}% (${if (t.isCharging) "charging" else "discharging"}, ${"%.1f".format(t.batteryTempC)}C), " +
                        "Network ${t.networkType} (online=${t.isOnline}), Storage ${"%.1f".format(t.freeStorageGb)}GB free / ${"%.1f".format(t.totalStorageGb)}GB, " +
                        "Ringer=${t.ringerMode}, MediaVol=${t.mediaVolumePercent}%, DND=${t.dndActive}.",
                    "VERIFIED"
                )
            }

            "device_control" -> {
                val target = args.optString("target").lowercase()
                val value = args.optString("value").lowercase()
                when (target) {
                    "flashlight", "torch" -> toggleFlashlight(value in listOf("on", "true", "1", "enable"))
                    "volume", "media_volume" -> {
                        val num = args.optInt("value", value.toIntOrNull() ?: 50)
                        setMediaVolumePercent(num)
                    }
                    "ringer", "sound_mode" -> setRingerMode(value)
                    "dnd", "do_not_disturb" -> setDnd(value in listOf("on", "true", "1", "enable"))
                    "brightness" -> {
                        val num = args.optInt("value", value.toIntOrNull() ?: 50)
                        setBrightnessPercent(num)
                    }
                    "wifi" -> {
                        val action = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            Settings.Panel.ACTION_WIFI
                        } else {
                            Settings.ACTION_WIFI_SETTINGS
                        }
                        openSettingsAction(action)
                    }
                    "bluetooth" -> openSettingsAction(Settings.ACTION_BLUETOOTH_SETTINGS)
                    else -> ToolExecutionResult(false, "Unsupported device_control target: $target", "FAILED")
                }
            }

            "launch_app" -> {
                val query = args.optString("package_or_name", args.optString("app", args.optString("query")))
                if (query.isBlank()) ToolExecutionResult(false, "Missing app name/package.", "FAILED")
                else {
                    val launched = launchAppByQuery(query)
                    if (launched.success) {
                        launched.copy(verifiedDelta = launched.verifiedDelta + waitAndSummarizeScreen(1_200L))
                    } else launched
                }
            }

            "wait" -> {
                val ms = args.optLong("ms", 1_000L).coerceIn(300L, 3_000L)
                val summary = waitAndSummarizeScreen(ms)
                ToolExecutionResult(true, "Waited ${ms}ms.$summary", "VERIFIED")
            }

            "list_installed_apps" -> {
                val q = args.optString("query")
                val list = listInstalledApps(q).take(25)
                val summary = if (list.isEmpty()) "No apps found." else list.joinToString { "${it.label} (${it.packageName})" }
                ToolExecutionResult(true, summary, "VERIFIED")
            }

            "execute_android_intent" -> executeIntentAction(args, userApprovedTier2)

            "lookup_contact" -> {
                val query = args.optString("query", args.optString("name"))
                lookupContacts(query)
            }

            "read_notifications" -> {
                val filter = args.optString("filter_app")
                if (!telemetryCollector.isNotificationListenerEnabled()) {
                    ToolExecutionResult(false, "Notification Listener permission is OFF.", "FAILED")
                } else {
                    val items = JarvisNotificationListenerService.notifications.value.filter {
                        filter.isBlank() || it.appLabel.contains(filter, true) || it.packageName.contains(filter, true)
                    }
                    val detail = if (items.isEmpty()) "No matching notifications." else items.take(10).joinToString(" || ") {
                        val warn = if (it.isSuspicious) " [SUSPICIOUS: ${it.riskReasons.joinToString()}]" else ""
                        "key=${it.key}, ${it.appLabel} - ${it.title}: ${it.text}$warn"
                    }
                    ToolExecutionResult(true, detail, "VERIFIED")
                }
            }

            "reply_notification" -> {
                if (!userApprovedTier2) {
                    ToolExecutionResult(false, "Tier-2 approval required before replying to notifications.", "FAILED")
                } else {
                    val key = args.optString("notification_key")
                    val msg = args.optString("message")
                    val ok = JarvisNotificationListenerService.instance()?.replyToNotification(key, msg) == true
                    if (ok) ToolExecutionResult(true, "Inline notification reply sent.", "VERIFIED")
                    else ToolExecutionResult(false, "Failed to send inline reply (expired or unsupported).", "FAILED")
                }
            }

            "dismiss_notification" -> {
                val key = args.optString("notification_key")
                val ok = JarvisNotificationListenerService.instance()?.dismissByKey(key) == true
                if (ok) ToolExecutionResult(true, "Notification dismissed.", "VERIFIED")
                else ToolExecutionResult(false, "Could not dismiss notification.", "FAILED")
            }

            "clipboard_get" -> {
                val cm = context.getSystemService(ClipboardManager::class.java)
                val raw = cm?.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
                if (raw.isBlank()) ToolExecutionResult(true, "Clipboard is empty.", "VERIFIED")
                else {
                    val scan = SecurityFirewall.scanExternalText(raw)
                    val safe = SecurityFirewall.maskSensitiveText(raw).take(300)
                    if (scan.isSuspicious) {
                        ToolExecutionResult(true, "Clipboard text [SECURITY_FLAG: ${scan.reasons.joinToString()}]: $safe", "SECURITY_FLAG")
                    } else {
                        ToolExecutionResult(true, "Clipboard text: $safe", "VERIFIED")
                    }
                }
            }

            "clipboard_set" -> {
                val text = args.optString("text")
                if (text.isBlank()) ToolExecutionResult(false, "Cannot copy empty text.", "FAILED")
                else {
                    val cm = context.getSystemService(ClipboardManager::class.java)
                    cm?.setPrimaryClip(ClipData.newPlainText("J.A.R.V.I.S.", text))
                    ToolExecutionResult(true, "Copied text to clipboard (${text.length} chars).", "VERIFIED")
                }
            }

            "get_screen_state" -> {
                val snap = telemetryCollector.formatScreenSnapshotForPrompt()
                ToolExecutionResult(true, snap.take(1200), "VERIFIED")
            }

            "accessibility_tap" -> {
                val svc = JarvisAccessibilityService.instance()
                    ?: return ToolExecutionResult(false, "Accessibility Perception Bridge is OFF.", "FAILED")
                val nodeId = args.optString("node_id").ifBlank { null }
                val x = if (args.has("x")) args.optDouble("x").toFloat() else null
                val y = if (args.has("y")) args.optDouble("y").toFloat() else null
                val ok = svc.tapNodeOrCoords(nodeId, x, y)
                if (ok) ToolExecutionResult(true, "Tap dispatched." + waitAndSummarizeScreen(700L), "VERIFIED")
                else ToolExecutionResult(false, "Tap target not found or blocked.", "FAILED")
            }

            "accessibility_click_text" -> {
                val svc = JarvisAccessibilityService.instance()
                    ?: return ToolExecutionResult(false, "Accessibility Perception Bridge is OFF.", "FAILED")
                val text = args.optString("text", args.optString("query"))
                val clicked = svc.clickByText(text)
                if (clicked != null) ToolExecutionResult(true, clicked + waitAndSummarizeScreen(750L), "VERIFIED")
                else ToolExecutionResult(false, "No visible element matched '$text'. Try scrolling or observing the screen.", "FAILED")
            }

            "accessibility_scroll" -> {
                val svc = JarvisAccessibilityService.instance()
                    ?: return ToolExecutionResult(false, "Accessibility Perception Bridge is OFF.", "FAILED")
                val dir = args.optString("direction", "DOWN")
                val ok = svc.scrollContainer(dir)
                if (ok) ToolExecutionResult(true, "Scrolled $dir." + waitAndSummarizeScreen(600L), "VERIFIED")
                else ToolExecutionResult(false, "Scroll action failed.", "FAILED")
            }

            "accessibility_search" -> {
                val svc = JarvisAccessibilityService.instance()
                    ?: return ToolExecutionResult(false, "Accessibility Perception Bridge is OFF.", "FAILED")
                val q = args.optString("query", args.optString("text"))
                val resultMsg = svc.searchInActiveApp(q)
                if (resultMsg != null) ToolExecutionResult(true, resultMsg + waitAndSummarizeScreen(850L), "VERIFIED")
                else ToolExecutionResult(false, "Could not find a search bar in the active app.", "FAILED")
            }

            "wake_screen" -> {
                val ok = JarvisAccessibilityService.wakeScreen(context)
                ToolExecutionResult(ok, if (ok) "Screen woken up." else "Unable to wake screen.", if (ok) "VERIFIED" else "FAILED")
            }

            "request_unlock_prompt" -> {
                JarvisAccessibilityService.wakeScreen(context)
                val launcher = onRequestUnlockPrompt
                if (launcher != null) {
                    launcher.invoke()
                    ToolExecutionResult(
                        true,
                        "Woke screen and triggered Android's official unlock prompt (Fingerprint/Face/PIN required by OS security).",
                        "VERIFIED"
                    )
                } else {
                    ToolExecutionResult(false, "Unlock prompt requires J.A.R.V.I.S. window to be active.", "FAILED")
                }
            }

            "lock_screen" -> {
                val svc = JarvisAccessibilityService.instance()
                    ?: return ToolExecutionResult(false, "Accessibility Perception Bridge is OFF.", "FAILED")
                val ok = svc.performSystemKey("LOCK_SCREEN")
                ToolExecutionResult(ok, if (ok) "Device screen locked." else "Lock action unsupported on this Android version.", if (ok) "VERIFIED" else "FAILED")
            }

            "accessibility_swipe" -> {
                val svc = JarvisAccessibilityService.instance()
                    ?: return ToolExecutionResult(false, "Accessibility Perception Bridge is OFF.", "FAILED")
                val ok = svc.swipeGesture(
                    args.optDouble("start_x", 540.0).toFloat(),
                    args.optDouble("start_y", 1600.0).toFloat(),
                    args.optDouble("end_x", 540.0).toFloat(),
                    args.optDouble("end_y", 600.0).toFloat(),
                    args.optLong("duration_ms", 450L)
                )
                ToolExecutionResult(ok, if (ok) "Swipe gesture dispatched." else "Swipe failed.", if (ok) "VERIFIED" else "FAILED")
            }

            "accessibility_type" -> {
                val svc = JarvisAccessibilityService.instance()
                    ?: return ToolExecutionResult(false, "Accessibility Perception Bridge is OFF.", "FAILED")
                val nodeId = args.optString("node_id").ifBlank { null }
                val text = args.optString("text")
                val ok = svc.typeTextIntoNode(nodeId, text)
                if (ok) ToolExecutionResult(true, "Text inserted into field." + waitAndSummarizeScreen(400L), "VERIFIED")
                else ToolExecutionResult(false, "Input field not editable, not found, or protected password field.", "FAILED")
            }

            "press_key" -> {
                val svc = JarvisAccessibilityService.instance()
                    ?: return ToolExecutionResult(false, "Accessibility Perception Bridge is OFF.", "FAILED")
                val key = args.optString("key")
                val ok = svc.performSystemKey(key)
                ToolExecutionResult(ok, if (ok) "Pressed system key $key." else "Unsupported key $key.", if (ok) "VERIFIED" else "FAILED")
            }

            "memory_store" -> {
                val category = args.optString("category", "Preferences")
                val key = args.optString("key")
                val value = args.optString("value")
                val conf = args.optDouble("confidence", 1.0).toFloat()
                when (val saved = repository.storeMemory(category, key, value, conf)) {
                    is MemoryStoreResult.Saved -> ToolExecutionResult(true, "Saved memory [${saved.entry.category}] ${saved.entry.memKey}.", "VERIFIED")
                    is MemoryStoreResult.BlockedSecret -> ToolExecutionResult(false, saved.reason, "BLOCKED_TIER3")
                }
            }

            "memory_recall" -> {
                val q = args.optString("query")
                val matches = repository.recallMemory(q)
                val summary = if (matches.isEmpty()) "No matching memory entries." else matches.joinToString("; ") {
                    "[${it.category}] ${it.memKey}=${it.memValue}"
                }
                ToolExecutionResult(true, summary, "VERIFIED")
            }

            "memory_delete" -> {
                val key = args.optString("key")
                val deleted = repository.deleteMemoryByKey(key)
                ToolExecutionResult(deleted > 0, "Deleted $deleted memory entry for '$key'.", if (deleted > 0) "VERIFIED" else "FAILED")
            }

            "check_scam_text" -> {
                val text = args.optString("text")
                val scan = SecurityFirewall.scanExternalText(text)
                if (scan.isSuspicious) {
                    ToolExecutionResult(true, "Risk=${scan.riskLevel}. Flags: ${scan.reasons.joinToString()}", "SECURITY_FLAG")
                } else {
                    ToolExecutionResult(true, "No known scam or prompt-injection markers detected.", "VERIFIED")
                }
            }

            else -> ToolExecutionResult(false, "Unknown tool '$toolName'.", "FAILED")
        }

        repository.logAudit(toolName, tier, argsJson, result.statusCode, result.verifiedDelta)
        return result
    }

    private fun executeIntentAction(args: JSONObject, userApprovedTier2: Boolean = false): ToolExecutionResult {
        val action = args.optString("action").uppercase()
        val query = args.optString("query")
        val uriStr = args.optString("uri")
        return try {
            val intent = when (action) {
                "SET_ALARM" -> Intent(AlarmClock.ACTION_SET_ALARM).apply {
                    putExtra(AlarmClock.EXTRA_HOUR, args.optInt("hour", 7))
                    putExtra(AlarmClock.EXTRA_MINUTES, args.optInt("minute", 0))
                    val msg = args.optString("message")
                    if (msg.isNotBlank()) putExtra(AlarmClock.EXTRA_MESSAGE, msg)
                    putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                }
                "SET_TIMER" -> Intent(AlarmClock.ACTION_SET_TIMER).apply {
                    putExtra(AlarmClock.EXTRA_LENGTH, args.optInt("seconds", 60))
                    val msg = args.optString("message")
                    if (msg.isNotBlank()) putExtra(AlarmClock.EXTRA_MESSAGE, msg)
                    putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                }
                "DIAL" -> {
                    val number = uriStr.removePrefix("tel:").ifBlank { args.optString("phone") }
                    Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(number)}"))
                }
                "CALL_DIRECT" -> {
                    if (!userApprovedTier2) {
                        return ToolExecutionResult(false, "Tier-2 confirmation required before placing a live call.", "FAILED")
                    }
                    val granted = ContextCompat.checkSelfPermission(
                        context, Manifest.permission.CALL_PHONE
                    ) == PackageManager.PERMISSION_GRANTED
                    val number = uriStr.removePrefix("tel:").ifBlank { args.optString("phone") }
                    if (granted) {
                        Intent(Intent.ACTION_CALL, Uri.parse("tel:${Uri.encode(number)}"))
                    } else {
                        Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(number)}"))
                    }
                }
                "SMS_DRAFT" -> {
                    val number = args.optString("phone", uriStr.removePrefix("smsto:"))
                    val body = args.optString("body", args.optString("message"))
                    Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(number)}")).apply {
                        putExtra("sms_body", body)
                    }
                }
                "EMAIL_DRAFT" -> {
                    val to = args.optString("to", args.optString("email"))
                    Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:${Uri.encode(to)}")).apply {
                        putExtra(Intent.EXTRA_SUBJECT, args.optString("subject"))
                        putExtra(Intent.EXTRA_TEXT, args.optString("body"))
                    }
                }
                "MAPS_NAV" -> {
                    val dest = query.ifBlank { uriStr }
                    Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=${Uri.encode(dest)}"))
                }
                "YOUTUBE_SEARCH" -> {
                    Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=${Uri.encode(query)}"))
                }
                "WEB_VIEW", "VIEW" -> {
                    val safeUrl = if (uriStr.startsWith("http://") || uriStr.startsWith("https://")) {
                        uriStr
                    } else {
                        "https://www.google.com/search?q=${Uri.encode(query.ifBlank { uriStr })}"
                    }
                    Intent(Intent.ACTION_VIEW, Uri.parse(safeUrl))
                }
                "CALENDAR_INSERT" -> {
                    Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI).apply {
                        putExtra(CalendarContract.Events.TITLE, args.optString("title", query))
                        putExtra(CalendarContract.Events.DESCRIPTION, args.optString("description"))
                        val start = args.optLong("begin_time_ms", System.currentTimeMillis() + 3_600_000L)
                        putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start)
                        putExtra(CalendarContract.EXTRA_EVENT_END_TIME, start + 3_600_000L)
                    }
                }
                "SETTINGS" -> {
                    val settingAction = when (query.uppercase()) {
                        "WIFI" -> Settings.ACTION_WIFI_SETTINGS
                        "BLUETOOTH" -> Settings.ACTION_BLUETOOTH_SETTINGS
                        "DISPLAY" -> Settings.ACTION_DISPLAY_SETTINGS
                        "SOUND" -> Settings.ACTION_SOUND_SETTINGS
                        "BATTERY" -> Intent.ACTION_POWER_USAGE_SUMMARY
                        "STORAGE" -> Settings.ACTION_INTERNAL_STORAGE_SETTINGS
                        "ACCESSIBILITY" -> Settings.ACTION_ACCESSIBILITY_SETTINGS
                        "NOTIFICATIONS", "NOTIFICATION_LISTENER" -> Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS
                        "DND" -> Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS
                        else -> Settings.ACTION_SETTINGS
                    }
                    Intent(settingAction)
                }
                else -> return ToolExecutionResult(false, "Unsupported intent action: $action", "FAILED")
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            ToolExecutionResult(true, "Dispatched OS intent $action.", "VERIFIED")
        } catch (e: Exception) {
            ToolExecutionResult(false, "Intent $action failed: ${e.localizedMessage}", "FAILED")
        }
    }
}
