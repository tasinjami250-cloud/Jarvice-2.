package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "memory_entries")
data class MemoryEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val category: String, // Preferences, Contacts, Routines, Rules, Projects
    val memKey: String,
    val memValue: String,
    val confidence: Float = 1.0f,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "audit_logs")
data class AuditLogEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val toolName: String,
    val tier: String, // TIER_0, TIER_1, TIER_2, TIER_3
    val argumentsSummary: String,
    val outcomeStatus: String, // VERIFIED, AWAITING_CONFIRM, BLOCKED_TIER3, SECURITY_FLAG, FAILED
    val resultDetail: String,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "chat_messages")
data class ChatMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val role: String, // user, assistant, system
    val content: String,
    val hudSummary: String? = null,
    val toolTraceJson: String? = null,
    val tierBadge: String? = null,
    val isSecurityAlert: Boolean = false,
    val isError: Boolean = false,
    val imageUriString: String? = null,
    val timestamp: Long = System.currentTimeMillis()
)
