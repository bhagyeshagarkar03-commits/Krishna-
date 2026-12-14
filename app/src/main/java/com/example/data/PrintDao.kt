package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PrintDao {
    @Query("SELECT * FROM print_history ORDER BY timestampMs DESC LIMIT 50")
    fun observeHistory(): Flow<List<PrintHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHistory(entry: PrintHistoryEntity): Long

    @Query("DELETE FROM print_history WHERE id = :id")
    suspend fun deleteHistoryItem(id: Long)

    @Query("DELETE FROM print_history")
    suspend fun clearHistory()

    @Query("SELECT * FROM print_queue ORDER BY createdAtMs DESC")
    fun observeQueue(): Flow<List<PrintQueueEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertQueueJob(job: PrintQueueEntity): Long

    @Query("SELECT * FROM print_queue WHERE id = :id LIMIT 1")
    suspend fun getQueueJob(id: Long): PrintQueueEntity?

    @Query("UPDATE print_queue SET status = :status, progressPercent = :progress, errorMessage = :error WHERE id = :id")
    suspend fun updateQueueJobStatus(id: Long, status: String, progress: Int, error: String?)

    @Query("DELETE FROM print_queue WHERE id = :id")
    suspend fun deleteQueueJob(id: Long)

    @Query("DELETE FROM print_queue WHERE status IN ('COMPLETED', 'CANCELLED')")
    suspend fun clearFinishedQueueJobs()
}
