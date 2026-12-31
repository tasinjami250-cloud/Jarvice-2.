package com.example.ai

import com.example.data.AuditLogEntry
import com.example.data.ChatMessageEntity
import com.example.data.JarvisPreferences
import com.example.data.MemoryEntry
import com.example.os.DeviceTelemetry
import com.example.services.NotificationDigestItem

enum class OrbState {
    IDLE,
    LISTENING,
    THINKING,
    EXECUTING,
    SPEAKING,
    AWAITING_CONFIRM,
    ALERT
}

enum class JarvisTab {
    CORTEX,
    TELEMETRY,
    MEMORY,
    SYSTEM
}

data class ToolCallAction(
    val toolName: String,
    val tier: String, // TIER_0, TIER_1, TIER_2, TIER_3
    val argsJson: String,
    val description: String
)

data class PendingConfirmation(
    val id: String,
    val action: ToolCallAction,
    val readbackSummary: String,
    val riskLevel: String // MEDIUM, HIGH, CRITICAL
)

data class CortexStepResponse(
    val spokenReply: String,
    val hudSummary: String,
    val nextAction: ToolCallAction?,
    val requiresConfirmation: Boolean,
    val confirmationReadback: String,
    val securityAlert: Boolean,
    val securityReason: String,
    val isDone: Boolean,
    val tier: String
)

data class JarvisUiState(
    val currentTab: JarvisTab = JarvisTab.CORTEX,
    val orbState: OrbState = OrbState.IDLE,
    val interimStatus: String = "",
    val telemetry: DeviceTelemetry = DeviceTelemetry(),
    val messages: List<ChatMessageEntity> = emptyList(),
    val memories: List<MemoryEntry> = emptyList(),
    val auditLogs: List<AuditLogEntry> = emptyList(),
    val notifications: List<NotificationDigestItem> = emptyList(),
    val preferences: JarvisPreferences = JarvisPreferences(),
    val pendingConfirmation: PendingConfirmation? = null,
    val activeSecurityBanner: String? = null,
    val errorMessage: String? = null,
    val isBusy: Boolean = false,
    val isTorchOn: Boolean = false,
    val isFloatingOrbActive: Boolean = false,
    val canDrawOverlays: Boolean = false,
    val isApiKeyConfigured: Boolean = false,
    val isTestingApiKey: Boolean = false,
    val apiKeyTestStatus: String? = null,
    val apiKeyTestOk: Boolean = false,
    val partialVoiceText: String = "",
    val masterSpecPreview: String = ""
)
