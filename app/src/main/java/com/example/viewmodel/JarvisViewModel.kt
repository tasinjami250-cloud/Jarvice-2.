package com.example.viewmodel

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.Settings
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.JarvisCortexEngine
import com.example.ai.JarvisTab
import com.example.ai.JarvisUiState
import com.example.ai.OrbState
import com.example.ai.PendingConfirmation
import com.example.data.AppDatabase
import com.example.data.ChatMessageEntity
import com.example.data.JarvisRepository
import com.example.data.MemoryStoreResult
import com.example.data.PreferencesManager
import com.example.os.DeviceToolExecutor
import com.example.os.InstalledAppInfo
import com.example.os.TelemetryCollector
import com.example.security.SecurityFirewall
import com.example.services.JarvisFloatingService
import com.example.services.JarvisNotificationListenerService
import com.example.voice.VoiceEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.UUID

private const val TAG = "JarvisViewModel"
private const val MAX_OODA_STEPS = 12

class JarvisViewModel(application: Application) : AndroidViewModel(application) {

    private val database = AppDatabase.getInstance(application)
    val repository = JarvisRepository(database)
    val preferencesManager = PreferencesManager(application)
    val telemetryCollector = TelemetryCollector(application)
    val toolExecutor = DeviceToolExecutor(application, repository, telemetryCollector)
    val cortexEngine = JarvisCortexEngine(application)
    val voiceEngine = VoiceEngine(application)

    private val _uiState = MutableStateFlow(
        JarvisUiState(
            telemetry = telemetryCollector.collect(),
            masterSpecPreview = cortexEngine.masterSpecText
        )
    )
    val uiState: StateFlow<JarvisUiState> = _uiState.asStateFlow()

    private var activeCommandPrompt: String = ""
    private var activeToolObservations = mutableListOf<String>()
    private var activeTraceEntries = mutableListOf<JSONObject>()
    private var activeBitmap: Bitmap? = null

    private val _installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppInfo>> = _installedApps.asStateFlow()

    init {
        observeFlows()
        startTelemetryHeartbeat()
        refreshInstalledApps()
    }

    fun attachUnlockRequester(requester: () -> Unit) {
        toolExecutor.onRequestUnlockPrompt = requester
    }

    private fun observeFlows() {
        viewModelScope.launch {
            repository.messages.collect { msgs ->
                _uiState.update { it.copy(messages = msgs) }
            }
        }
        viewModelScope.launch {
            repository.memories.collect { mems ->
                _uiState.update { it.copy(memories = mems) }
            }
        }
        viewModelScope.launch {
            repository.auditLogs.collect { logs ->
                _uiState.update { it.copy(auditLogs = logs) }
            }
        }
        viewModelScope.launch {
            preferencesManager.preferencesFlow.collect { prefs ->
                _uiState.update {
                    it.copy(
                        preferences = prefs,
                        isApiKeyConfigured = cortexEngine.resolveApiKeyOrNull(prefs.geminiApiKey) != null
                    )
                }
            }
        }
        viewModelScope.launch {
            JarvisFloatingService.isRunning.collect { running ->
                _uiState.update { it.copy(isFloatingOrbActive = running) }
            }
        }
        viewModelScope.launch {
            JarvisNotificationListenerService.notifications.collect { items ->
                _uiState.update { it.copy(notifications = items) }
            }
        }
        viewModelScope.launch {
            voiceEngine.isListening.collect { listening ->
                _uiState.update { state ->
                    val nextOrb = when {
                        listening -> OrbState.LISTENING
                        state.orbState == OrbState.LISTENING -> OrbState.IDLE
                        else -> state.orbState
                    }
                    state.copy(orbState = nextOrb)
                }
            }
        }
        viewModelScope.launch {
            voiceEngine.partialTranscript.collect { partial ->
                _uiState.update { it.copy(partialVoiceText = partial) }
            }
        }
        viewModelScope.launch {
            voiceEngine.isSpeaking.collect { speaking ->
                _uiState.update { state ->
                    val nextOrb = when {
                        speaking && !state.isBusy -> OrbState.SPEAKING
                        !speaking && state.orbState == OrbState.SPEAKING -> OrbState.IDLE
                        else -> state.orbState
                    }
                    state.copy(orbState = nextOrb)
                }
            }
        }
    }

    private fun startTelemetryHeartbeat() {
        viewModelScope.launch {
            while (true) {
                refreshTelemetry()
                delay(4_000L)
            }
        }
    }

    fun refreshTelemetry() {
        val prefs = _uiState.value.preferences
        val snap = telemetryCollector.collect(
            timezoneId = prefs.timezoneOverride,
            hasAttachedImage = activeBitmap != null
        )
        val canOverlay = Settings.canDrawOverlays(getApplication())
        _uiState.update {
            it.copy(
                telemetry = snap,
                isTorchOn = toolExecutor.isTorchOn(),
                canDrawOverlays = canOverlay,
                isApiKeyConfigured = cortexEngine.resolveApiKeyOrNull(prefs.geminiApiKey) != null
            )
        }
    }

    fun refreshInstalledApps(query: String = "") {
        viewModelScope.launch(Dispatchers.IO) {
            _installedApps.value = toolExecutor.listInstalledApps(query)
        }
    }

    fun selectTab(tab: JarvisTab) {
        _uiState.update { it.copy(currentTab = tab) }
        if (tab == JarvisTab.TELEMETRY) {
            refreshTelemetry()
            JarvisNotificationListenerService.instance()?.refreshNotifications()
        }
    }

    fun dismissError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    fun dismissSecurityBanner() {
        _uiState.update { it.copy(activeSecurityBanner = null) }
    }

    fun stopSpeaking() {
        voiceEngine.stopSpeaking()
    }

    fun toggleVoiceListening() {
        if (voiceEngine.isListening.value) {
            voiceEngine.stopListening()
            return
        }
        voiceEngine.startListening(
            preferredLocale = _uiState.value.preferences.voiceLocale,
            onFinalResult = { spoken ->
                sendCommand(spoken, null)
            },
            onError = { err ->
                _uiState.update { it.copy(interimStatus = err) }
            }
        )
    }

    fun sendCommand(rawText: String, imageUri: Uri?) {
        val trimmed = rawText.trim()
        if (trimmed.isBlank() && imageUri == null) return
        if (_uiState.value.isBusy) return

        voiceEngine.stopSpeaking()
        _uiState.update {
            it.copy(
                isBusy = true,
                errorMessage = null,
                activeSecurityBanner = null,
                pendingConfirmation = null,
                orbState = OrbState.THINKING,
                interimStatus = "Analyzing intent…"
            )
        }

        viewModelScope.launch {
            try {
                // Decode image if attached, compressing safely under 20MB (max 1280px)
                val bitmap = if (imageUri != null) {
                    withContext(Dispatchers.IO) { decodeScaledBitmap(imageUri) }
                } else null

                activeBitmap = bitmap
                activeCommandPrompt = trimmed.ifBlank { "Analyze this attached image concisely." }
                activeToolObservations = mutableListOf()
                activeTraceEntries = mutableListOf()

                repository.saveMessage(
                    ChatMessageEntity(
                        role = "user",
                        content = activeCommandPrompt,
                        imageUriString = imageUri?.toString()
                    )
                )

                // Pre-scan user-pasted text for Level-5 injection patterns if strict firewall ON
                if (_uiState.value.preferences.firewallStrict && trimmed.length > 40) {
                    val scan = SecurityFirewall.scanExternalText(trimmed)
                    if (scan.isSuspicious && scan.riskLevel == "CRITICAL") {
                        repository.logAudit(
                            "security_firewall",
                            "TIER_3",
                            trimmed.take(120),
                            "SECURITY_FLAG",
                            scan.reasons.joinToString()
                        )
                        _uiState.update {
                            it.copy(activeSecurityBanner = "Level-5 pattern flagged: ${scan.reasons.joinToString()}")
                        }
                    }
                }

                // Offline resilience check: handle direct local intents/telemetry without cloud failure
                val liveTelemetry = telemetryCollector.collect(
                    timezoneId = _uiState.value.preferences.timezoneOverride,
                    hasAttachedImage = bitmap != null
                )
                _uiState.update { it.copy(telemetry = liveTelemetry) }

                if (!liveTelemetry.isOnline) {
                    handleOfflineCommand(activeCommandPrompt, liveTelemetry)
                    return@launch
                }

                runOodaLoop()
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "OODA-V loop timed out", e)
                finishWithError("Request timed out after fallback attempt. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Cortex reasoning failed", e)
                finishWithError(e.localizedMessage ?: "Gemini reasoning failed.")
            }
        }
    }

    private suspend fun handleOfflineCommand(prompt: String, t: com.example.os.DeviceTelemetry) {
        val lower = prompt.lowercase()
        val offlineReply = when {
            lower.contains("flashlight") || lower.contains("torch") || lower.contains("light") -> {
                val turnOn = !lower.contains("off") && !lower.contains("বন্ধ")
                val res = toolExecutor.toggleFlashlight(turnOn)
                _uiState.update { it.copy(isTorchOn = toolExecutor.isTorchOn()) }
                "Device is offline, running locally. ${res.verifiedDelta}"
            }
            lower.contains("battery") || lower.contains("storage") || lower.contains("ব্যাটারি") || lower.contains("স্টোরেজ") -> {
                "Your device is offline, so I read local telemetry directly. Battery is ${t.batteryLevel}% (${if (t.isCharging) "charging" else "not charging"}), and ${"%.1f".format(t.freeStorageGb)} GB of ${"%.1f".format(t.totalStorageGb)} GB storage is free."
            }
            else -> {
                "Your device is currently offline. I can still read battery, storage, toggle the flashlight, and open local apps or settings. Reconnect to the internet for live Gemini reasoning."
            }
        }
        persistAndSpeakAssistantReply(
            reply = offlineReply,
            hudSummary = "OFFLINE LOCAL MODE | Battery ${t.batteryLevel}% | Free ${"%.1f".format(t.freeStorageGb)} GB",
            tier = "TIER_1",
            isSecurityAlert = false
        )
    }

    private suspend fun runOodaLoop() {
        val prefs = _uiState.value.preferences
        val recentContext = repository.getRecentMessages(10)
            .map { it.role to it.content }
        val memorySnapshot = repository.formatMemoryForPrompt()

        for (stepIdx in 1..MAX_OODA_STEPS) {
            val telemetry = telemetryCollector.collect(
                timezoneId = prefs.timezoneOverride,
                hasAttachedImage = activeBitmap != null
            )
            val telemetryBlock = telemetry.toPromptContextBlock(
                memorySnapshot = memorySnapshot,
                notificationDigest = telemetryCollector.formatNotificationsForPrompt(),
                screenSummary = telemetryCollector.formatScreenSnapshotForPrompt(),
                outputMode = prefs.outputMode
            )

            _uiState.update {
                it.copy(
                    telemetry = telemetry,
                    orbState = OrbState.THINKING,
                    interimStatus = if (stepIdx == 1) "Reasoning…" else "Verifying step $stepIdx…"
                )
            }

            val stepResp = cortexEngine.step(
                userPrompt = activeCommandPrompt,
                telemetryBlock = telemetryBlock,
                preferredAddress = prefs.preferredAddress,
                conversationContext = recentContext,
                toolObservations = activeToolObservations.toList(),
                attachedBitmap = if (stepIdx == 1) activeBitmap else null,
                customApiKey = prefs.geminiApiKey,
                preferredModel = prefs.geminiModel
            )

            if (stepResp.securityAlert) {
                val reason = stepResp.securityReason.ifBlank { "Security firewall boundary triggered." }
                repository.logAudit(
                    toolName = stepResp.nextAction?.toolName ?: "security_shield",
                    tier = stepResp.tier,
                    argumentsSummary = reason,
                    outcomeStatus = "SECURITY_FLAG",
                    resultDetail = stepResp.spokenReply
                )
                _uiState.update {
                    it.copy(activeSecurityBanner = reason, orbState = OrbState.ALERT)
                }
            }

            val action = stepResp.nextAction
            if (action != null && stepResp.requiresConfirmation && action.tier != "TIER_3") {
                val readback = stepResp.confirmationReadback.ifBlank {
                    "${action.description} (${action.argsJson})"
                }
                repository.logAudit(
                    toolName = action.toolName,
                    tier = "TIER_2",
                    argumentsSummary = action.argsJson,
                    outcomeStatus = "AWAITING_CONFIRM",
                    resultDetail = readback
                )
                val confirmation = PendingConfirmation(
                    id = UUID.randomUUID().toString(),
                    action = action,
                    readbackSummary = readback,
                    riskLevel = if (action.toolName in listOf("reply_notification", "memory_delete")) "HIGH" else "MEDIUM"
                )
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        pendingConfirmation = confirmation,
                        orbState = OrbState.AWAITING_CONFIRM,
                        interimStatus = "Awaiting your confirmation…"
                    )
                }
                speakIfEnabled(stepResp.spokenReply)
                return
            }

            if (action == null || stepResp.isDone) {
                persistAndSpeakAssistantReply(
                    reply = stepResp.spokenReply,
                    hudSummary = stepResp.hudSummary,
                    tier = stepResp.tier,
                    isSecurityAlert = stepResp.securityAlert
                )
                return
            }

            // Execute autonomous Tier-0 / Tier-1 tool
            _uiState.update {
                it.copy(
                    orbState = OrbState.EXECUTING,
                    interimStatus = action.description.ifBlank { "Executing ${action.toolName}…" }
                )
            }
            val result = toolExecutor.executeTool(
                toolName = action.toolName,
                argsJson = action.argsJson,
                tier = action.tier,
                userApprovedTier2 = false
            )
            activeToolObservations.add("${action.toolName}(${action.argsJson}) -> [${result.statusCode}] ${result.verifiedDelta}")
            activeTraceEntries.add(
                JSONObject()
                    .put("tool", action.toolName)
                    .put("tier", action.tier)
                    .put("status", result.statusCode)
                    .put("detail", result.verifiedDelta)
            )
            refreshTelemetry()

            if (result.statusCode == "BLOCKED_TIER3" || result.statusCode == "SECURITY_FLAG") {
                _uiState.update { it.copy(activeSecurityBanner = result.verifiedDelta) }
            }
        }

        // Loop breaker (Section 7.16)
        persistAndSpeakAssistantReply(
            reply = "I hit the autonomous step limit while verifying this task. Check the tool trace for what completed so far.",
            hudSummary = activeTraceEntries.joinToString("\n") { it.optString("detail") },
            tier = "TIER_1",
            isSecurityAlert = false
        )
    }

    fun approvePendingConfirmation() {
        val pending = _uiState.value.pendingConfirmation ?: return
        _uiState.update {
            it.copy(
                pendingConfirmation = null,
                isBusy = true,
                orbState = OrbState.EXECUTING,
                interimStatus = "Executing approved action…"
            )
        }
        viewModelScope.launch {
            try {
                val res = toolExecutor.executeTool(
                    toolName = pending.action.toolName,
                    argsJson = pending.action.argsJson,
                    tier = "TIER_2",
                    userApprovedTier2 = true
                )
                activeToolObservations.add("APPROVED ${pending.action.toolName} -> [${res.statusCode}] ${res.verifiedDelta}")
                activeTraceEntries.add(
                    JSONObject()
                        .put("tool", pending.action.toolName)
                        .put("tier", "TIER_2")
                        .put("status", res.statusCode)
                        .put("detail", res.verifiedDelta)
                )
                refreshTelemetry()
                persistAndSpeakAssistantReply(
                    reply = if (res.success) "Done. ${res.verifiedDelta}" else "Couldn't complete the approved action: ${res.verifiedDelta}",
                    hudSummary = "APPROVED TIER-2 | ${pending.action.toolName}: ${res.verifiedDelta}",
                    tier = "TIER_2",
                    isSecurityAlert = false
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                finishWithError(e.localizedMessage ?: "Failed to execute confirmed action.")
            }
        }
    }

    fun cancelPendingConfirmation() {
        val pending = _uiState.value.pendingConfirmation ?: return
        viewModelScope.launch {
            repository.logAudit(
                toolName = pending.action.toolName,
                tier = "TIER_2",
                argumentsSummary = pending.action.argsJson,
                outcomeStatus = "FAILED",
                resultDetail = "Cancelled by user prior to commit."
            )
            _uiState.update {
                it.copy(
                    pendingConfirmation = null,
                    orbState = OrbState.IDLE,
                    interimStatus = "Cancelled."
                )
            }
            persistAndSpeakAssistantReply(
                reply = "Cancelled. No action was taken.",
                hudSummary = "",
                tier = "TIER_2",
                isSecurityAlert = false
            )
        }
    }

    private suspend fun persistAndSpeakAssistantReply(
        reply: String,
        hudSummary: String,
        tier: String,
        isSecurityAlert: Boolean
    ) {
        val traceJson = if (activeTraceEntries.isNotEmpty()) {
            JSONArray(activeTraceEntries).toString()
        } else null

        repository.saveMessage(
            ChatMessageEntity(
                role = "assistant",
                content = reply,
                hudSummary = hudSummary.takeIf { it.isNotBlank() },
                toolTraceJson = traceJson,
                tierBadge = tier,
                isSecurityAlert = isSecurityAlert
            )
        )
        _uiState.update {
            it.copy(
                isBusy = false,
                orbState = if (isSecurityAlert) OrbState.ALERT else OrbState.IDLE,
                interimStatus = ""
            )
        }
        activeBitmap = null
        speakIfEnabled(reply)
    }

    private suspend fun finishWithError(message: String) {
        repository.saveMessage(
            ChatMessageEntity(
                role = "assistant",
                content = message,
                isError = true
            )
        )
        _uiState.update {
            it.copy(
                isBusy = false,
                orbState = OrbState.IDLE,
                interimStatus = "",
                errorMessage = message
            )
        }
        activeBitmap = null
    }

    private fun speakIfEnabled(text: String) {
        val prefs = _uiState.value.preferences
        if (prefs.autoSpeak && prefs.outputMode != "TEXT_ONLY") {
            voiceEngine.speak(text, prefs.voiceLocale, prefs.speechRate)
        }
    }

    private fun decodeScaledBitmap(uri: Uri): Bitmap? {
        return try {
            val resolver = getApplication<Application>().contentResolver
            val original = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) } ?: return null
            val maxDim = 1280
            val w = original.width
            val h = original.height
            val scale = if (w > maxDim || h > maxDim) {
                maxDim.toFloat() / maxOf(w, h).toFloat()
            } else 1f
            val resized = if (scale < 1f) {
                Bitmap.createScaledBitmap(original, (w * scale).toInt(), (h * scale).toInt(), true)
            } else original
            // Re-compress to JPEG inside memory to guarantee compact payload (<20MB)
            val bos = ByteArrayOutputStream()
            resized.compress(Bitmap.CompressFormat.JPEG, 82, bos)
            val bytes = bos.toByteArray()
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to decode attached image", e)
            null
        }
    }

    // Direct Quick Controls for Telemetry Screen
    fun toggleFlashlightDirect() {
        val target = !toolExecutor.isTorchOn()
        val res = toolExecutor.toggleFlashlight(target)
        _uiState.update {
            it.copy(
                isTorchOn = toolExecutor.isTorchOn(),
                interimStatus = res.verifiedDelta
            )
        }
        viewModelScope.launch {
            repository.logAudit("device_control", "TIER_1", "flashlight=${if (target) "on" else "off"}", res.statusCode, res.verifiedDelta)
        }
    }

    fun setMediaVolumeDirect(percent: Int) {
        toolExecutor.setMediaVolumePercent(percent)
        refreshTelemetry()
    }

    fun setRingerDirect(mode: String) {
        val res = toolExecutor.setRingerMode(mode)
        refreshTelemetry()
        viewModelScope.launch {
            repository.logAudit("device_control", "TIER_1", "ringer=$mode", res.statusCode, res.verifiedDelta)
        }
    }

    fun toggleDndDirect() {
        val enable = !_uiState.value.telemetry.dndActive
        val res = toolExecutor.setDnd(enable)
        refreshTelemetry()
        viewModelScope.launch {
            repository.logAudit("device_control", "TIER_1", "dnd=$enable", res.statusCode, res.verifiedDelta)
        }
    }

    fun openSystemSettings(action: String) {
        toolExecutor.openSettingsAction(action)
    }

    fun openAccessibilitySettings() = openSystemSettings(Settings.ACTION_ACCESSIBILITY_SETTINGS)
    fun openNotificationListenerSettings() = openSystemSettings(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
    fun openDndPolicySettings() = openSystemSettings(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
    fun openWriteSettings() { toolExecutor.openWriteSettings() }
    fun openBatteryOptimizationSettings() { toolExecutor.openBatteryOptimizationSettings() }
    fun openAppSettings() = toolExecutor.openAppDetailsSettings()

    fun launchApp(packageName: String) {
        val res = toolExecutor.launchAppByQuery(packageName)
        viewModelScope.launch {
            repository.logAudit("launch_app", "TIER_1", packageName, res.statusCode, res.verifiedDelta)
        }
    }

    fun dismissNotification(key: String) {
        JarvisNotificationListenerService.instance()?.dismissByKey(key)
    }

    fun saveMemoryEntry(category: String, key: String, value: String, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            when (val res = repository.storeMemory(category, key, value)) {
                is MemoryStoreResult.Saved -> {
                    repository.logAudit("memory_store", "TIER_1", "$category/$key", "VERIFIED", "Stored locally.")
                    onResult(null)
                }
                is MemoryStoreResult.BlockedSecret -> {
                    repository.logAudit("memory_store", "TIER_3", key, "BLOCKED_TIER3", res.reason)
                    onResult(res.reason)
                }
            }
        }
    }

    fun deleteMemoryEntry(id: Long) {
        viewModelScope.launch {
            repository.deleteMemoryById(id)
            repository.logAudit("memory_delete", "TIER_1", "id=$id", "VERIFIED", "Entry deleted.")
        }
    }

    fun clearAllMemories() {
        viewModelScope.launch {
            repository.clearAllMemories()
            repository.logAudit("memory_clear", "TIER_2", "all", "VERIFIED", "All memories cleared by user.")
        }
    }

    fun clearChatHistory() {
        viewModelScope.launch { repository.clearChat() }
    }

    fun clearAuditLogs() {
        viewModelScope.launch { repository.clearAuditLogs() }
    }

    // Preferences setters
    fun setOutputMode(mode: String) { viewModelScope.launch { preferencesManager.setOutputMode(mode) } }
    fun setVoiceLocale(locale: String) { viewModelScope.launch { preferencesManager.setVoiceLocale(locale) } }
    fun setPreferredAddress(addr: String) { viewModelScope.launch { preferencesManager.setPreferredAddress(addr) } }
    fun setAutoSpeak(enabled: Boolean) { viewModelScope.launch { preferencesManager.setAutoSpeak(enabled) } }
    fun setSpeechRate(rate: Float) { viewModelScope.launch { preferencesManager.setSpeechRate(rate) } }
    fun setFirewallStrict(strict: Boolean) { viewModelScope.launch { preferencesManager.setFirewallStrict(strict) } }

    fun saveGeminiApiKey(apiKey: String) {
        viewModelScope.launch {
            preferencesManager.setGeminiApiKey(apiKey)
            _uiState.update {
                it.copy(
                    apiKeyTestStatus = if (apiKey.isBlank()) "Custom key cleared." else "API key saved locally on device.",
                    apiKeyTestOk = apiKey.isNotBlank()
                )
            }
        }
    }

    fun setGeminiModel(model: String) {
        viewModelScope.launch { preferencesManager.setGeminiModel(model) }
    }

    fun testGeminiConnection(overrideKey: String? = null) {
        val prefs = _uiState.value.preferences
        val keyToTest = overrideKey?.takeIf { it.isNotBlank() } ?: prefs.geminiApiKey
        _uiState.update {
            it.copy(isTestingApiKey = true, apiKeyTestStatus = "Testing connection…", apiKeyTestOk = false)
        }
        viewModelScope.launch {
            val result = cortexEngine.testConnection(keyToTest, prefs.geminiModel)
            result.onSuccess { msg ->
                _uiState.update { it.copy(isTestingApiKey = false, apiKeyTestStatus = msg, apiKeyTestOk = true) }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isTestingApiKey = false,
                        apiKeyTestStatus = err.localizedMessage ?: "Connection failed.",
                        apiKeyTestOk = false
                    )
                }
            }
        }
    }

    fun toggleFloatingOrb(): Boolean {
        val app = getApplication<Application>()
        if (JarvisFloatingService.isRunning.value) {
            app.stopService(Intent(app, JarvisFloatingService::class.java))
            return false
        }
        if (!Settings.canDrawOverlays(app)) {
            openOverlayPermissionSettings()
            return false
        }
        val intent = Intent(app, JarvisFloatingService::class.java)
        ContextCompat.startForegroundService(app, intent)
        return true
    }

    fun openOverlayPermissionSettings() {
        val app = getApplication<Application>()
        try {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:${app.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            app.startActivity(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to open overlay permission settings", e)
        }
    }

    override fun onCleared() {
        voiceEngine.release()
        super.onCleared()
    }
}
