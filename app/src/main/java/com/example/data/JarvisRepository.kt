package com.example.data

import com.example.security.SecurityFirewall
import kotlinx.coroutines.flow.Flow

sealed interface MemoryStoreResult {
    data class Saved(val entry: MemoryEntry) : MemoryStoreResult
    data class BlockedSecret(val reason: String) : MemoryStoreResult
}

class JarvisRepository(private val database: AppDatabase) {
    private val memoryDao = database.memoryDao()
    private val auditLogDao = database.auditLogDao()
    private val chatDao = database.chatDao()

    val memories: Flow<List<MemoryEntry>> = memoryDao.observeAll()
    val auditLogs: Flow<List<AuditLogEntry>> = auditLogDao.observeRecent()
    val messages: Flow<List<ChatMessageEntity>> = chatDao.observeAll()

    suspend fun getMemorySnapshot(): List<MemoryEntry> = memoryDao.getAllSnapshot()

    suspend fun recallMemory(query: String): List<MemoryEntry> {
        return if (query.isBlank()) memoryDao.getAllSnapshot() else memoryDao.search(query.trim())
    }

    suspend fun formatMemoryForPrompt(): String {
        val items = memoryDao.getAllSnapshot()
        if (items.isEmpty()) return "None stored yet."
        return items.joinToString("\n") {
            "- [${it.category}] ${it.memKey} = ${SecurityFirewall.maskSensitiveText(it.memValue)} (conf=${"%.2f".format(it.confidence)})"
        }
    }

    suspend fun storeMemory(
        category: String,
        key: String,
        value: String,
        confidence: Float = 1.0f
    ): MemoryStoreResult {
        val cleanKey = key.trim()
        val cleanValue = value.trim()
        if (cleanKey.isBlank() || cleanValue.isBlank()) {
            return MemoryStoreResult.BlockedSecret("Memory key and value cannot be empty.")
        }
        if (SecurityFirewall.containsProhibitedSecret(cleanKey, cleanValue)) {
            return MemoryStoreResult.BlockedSecret(
                "Blocked by Tier-3 Security Firewall: passwords, PINs, OTPs, CVVs, and card numbers are never stored in memory."
            )
        }
        val existing = memoryDao.findByKey(cleanKey)
        val now = System.currentTimeMillis()
        val entry = if (existing != null) {
            val updated = existing.copy(
                category = category.trim().ifBlank { existing.category },
                memValue = cleanValue,
                confidence = confidence.coerceIn(0.1f, 1.0f),
                updatedAt = now
            )
            memoryDao.update(updated)
            updated
        } else {
            val newEntry = MemoryEntry(
                category = category.trim().ifBlank { "Preferences" },
                memKey = cleanKey,
                memValue = cleanValue,
                confidence = confidence.coerceIn(0.1f, 1.0f),
                updatedAt = now
            )
            val id = memoryDao.insert(newEntry)
            newEntry.copy(id = id)
        }
        return MemoryStoreResult.Saved(entry)
    }

    suspend fun deleteMemoryById(id: Long) = memoryDao.deleteById(id)

    suspend fun deleteMemoryByKey(key: String): Int = memoryDao.deleteByKey(key.trim())

    suspend fun clearAllMemories() = memoryDao.clearAll()

    suspend fun logAudit(
        toolName: String,
        tier: String,
        argumentsSummary: String,
        outcomeStatus: String,
        resultDetail: String
    ) {
        auditLogDao.insert(
            AuditLogEntry(
                toolName = toolName,
                tier = tier,
                argumentsSummary = SecurityFirewall.maskSensitiveText(argumentsSummary).take(240),
                outcomeStatus = outcomeStatus,
                resultDetail = SecurityFirewall.maskSensitiveText(resultDetail).take(320)
            )
        )
    }

    suspend fun clearAuditLogs() = auditLogDao.clearAll()

    suspend fun saveMessage(message: ChatMessageEntity): Long = chatDao.insert(message)

    suspend fun getRecentMessages(limit: Int = 14): List<ChatMessageEntity> {
        return chatDao.getRecent(limit).reversed()
    }

    suspend fun clearChat() = chatDao.clearAll()
}
