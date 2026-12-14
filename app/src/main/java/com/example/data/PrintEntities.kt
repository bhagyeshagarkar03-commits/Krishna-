package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class QueueJobStatus {
    QUEUED,
    PRINTING,
    COMPLETED,
    CANCELLED,
    FAILED
}

@Entity(tableName = "print_history")
data class PrintHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val documentName: String,
    val documentKind: String,
    val sourceUriString: String,
    val cachedFilePath: String?,
    val paperSize: String,
    val colorMode: String,
    val copies: Int,
    val pageRangeLabel: String,
    val pageCount: Int,
    val bytesTransferred: Long,
    val statusLabel: String,
    val errorMessage: String? = null,
    val timestampMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "print_queue")
data class PrintQueueEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val documentName: String,
    val documentKind: String,
    val sourceUriString: String,
    val cachedFilePath: String?,
    val paperSizeName: String,
    val orientationName: String,
    val colorModeName: String,
    val qualityName: String,
    val scalingName: String,
    val customMarginMm: Float,
    val copies: Int,
    val pageRangeModeName: String,
    val pageRangeText: String,
    val photoScale: Float,
    val photoOffsetX: Float,
    val photoOffsetY: Float,
    val status: String = QueueJobStatus.QUEUED.name,
    val progressPercent: Int = 0,
    val errorMessage: String? = null,
    val createdAtMs: Long = System.currentTimeMillis()
)
