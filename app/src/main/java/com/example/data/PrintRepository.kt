package com.example.data

import kotlinx.coroutines.flow.Flow

class PrintRepository(private val dao: PrintDao) {
    val history: Flow<List<PrintHistoryEntity>> = dao.observeHistory()
    val queue: Flow<List<PrintQueueEntity>> = dao.observeQueue()

    suspend fun recordHistory(entry: PrintHistoryEntity): Long = dao.insertHistory(entry)
    suspend fun deleteHistoryItem(id: Long) = dao.deleteHistoryItem(id)
    suspend fun clearHistory() = dao.clearHistory()

    suspend fun enqueueJob(job: PrintQueueEntity): Long = dao.insertQueueJob(job)
    suspend fun getQueueJob(id: Long): PrintQueueEntity? = dao.getQueueJob(id)
    suspend fun updateQueueStatus(
        id: Long,
        status: QueueJobStatus,
        progress: Int,
        error: String? = null
    ) = dao.updateQueueJobStatus(id, status.name, progress, error)

    suspend fun deleteQueueJob(id: Long) = dao.deleteQueueJob(id)
    suspend fun clearFinishedQueueJobs() = dao.clearFinishedQueueJobs()
}
