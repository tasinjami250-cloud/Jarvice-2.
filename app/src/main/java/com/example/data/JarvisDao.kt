package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface MemoryDao {
    @Query("SELECT * FROM memory_entries ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<MemoryEntry>>

    @Query("SELECT * FROM memory_entries ORDER BY updatedAt DESC")
    suspend fun getAllSnapshot(): List<MemoryEntry>

    @Query("SELECT * FROM memory_entries WHERE LOWER(memKey) = LOWER(:key) LIMIT 1")
    suspend fun findByKey(key: String): MemoryEntry?

    @Query(
        "SELECT * FROM memory_entries WHERE LOWER(memKey) LIKE '%' || LOWER(:query) || '%' " +
            "OR LOWER(memValue) LIKE '%' || LOWER(:query) || '%' " +
            "OR LOWER(category) LIKE '%' || LOWER(:query) || '%' ORDER BY updatedAt DESC"
    )
    suspend fun search(query: String): List<MemoryEntry>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: MemoryEntry): Long

    @Update
    suspend fun update(entry: MemoryEntry)

    @Query("DELETE FROM memory_entries WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM memory_entries WHERE LOWER(memKey) = LOWER(:key)")
    suspend fun deleteByKey(key: String): Int

    @Query("DELETE FROM memory_entries")
    suspend fun clearAll()
}

@Dao
interface AuditLogDao {
    @Query("SELECT * FROM audit_logs ORDER BY timestamp DESC LIMIT 150")
    fun observeRecent(): Flow<List<AuditLogEntry>>

    @Insert
    suspend fun insert(entry: AuditLogEntry): Long

    @Query("DELETE FROM audit_logs")
    suspend fun clearAll()
}

@Dao
interface ChatDao {
    @Query("SELECT * FROM chat_messages ORDER BY timestamp ASC")
    fun observeAll(): Flow<List<ChatMessageEntity>>

    @Query("SELECT * FROM chat_messages ORDER BY timestamp DESC LIMIT :limit")
    suspend fun getRecent(limit: Int): List<ChatMessageEntity>

    @Insert
    suspend fun insert(message: ChatMessageEntity): Long

    @Query("DELETE FROM chat_messages")
    suspend fun clearAll()
}
