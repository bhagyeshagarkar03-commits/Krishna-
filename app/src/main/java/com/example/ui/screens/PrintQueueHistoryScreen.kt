package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Queue
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.PrintHistoryEntity
import com.example.data.PrintQueueEntity
import com.example.data.QueueJobStatus
import com.example.ui.theme.CanonCobalt
import com.example.ui.theme.StatusCrimson
import com.example.ui.theme.StatusEmerald
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun PrintQueueHistoryScreen(
    queueItems: List<PrintQueueEntity>,
    historyItems: List<PrintHistoryEntity>,
    onRetryQueueJob: (Long) -> Unit,
    onCancelQueueJob: (Long) -> Unit,
    onDeleteQueueJob: (Long) -> Unit,
    onClearCompletedQueue: () -> Unit,
    onReprintHistory: (PrintHistoryEntity) -> Unit,
    onDeleteHistoryItem: (Long) -> Unit,
    onClearHistory: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }

    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        TabRow(selectedTabIndex = selectedTab) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text("Print Queue (${queueItems.size})") },
                modifier = Modifier.testTag("tab_print_queue")
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text("Print History (${historyItems.size})") },
                modifier = Modifier.testTag("tab_print_history")
            )
        }

        Box(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxSize()
        ) {
            if (selectedTab == 0) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (queueItems.isNotEmpty()) {
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                TextButton(onClick = onClearCompletedQueue) {
                                    Icon(Icons.Filled.DeleteSweep, contentDescription = null)
                                    Spacer(Modifier.width(4.dp))
                                    Text("Clear Finished")
                                }
                            }
                        }
                    }

                    if (queueItems.isEmpty()) {
                        item {
                            EmptyQueueOrHistoryCard(
                                icon = Icons.Filled.Queue,
                                title = "Print Queue is Empty",
                                subtitle = "Queued PDFs, photos, and documents appear here with cancel and retry controls."
                            )
                        }
                    } else {
                        items(queueItems, key = { it.id }) { job ->
                            QueueJobCard(
                                job = job,
                                onRetry = { onRetryQueueJob(job.id) },
                                onCancel = { onCancelQueueJob(job.id) },
                                onDelete = { onDeleteQueueJob(job.id) }
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (historyItems.isNotEmpty()) {
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                TextButton(onClick = onClearHistory) {
                                    Icon(Icons.Filled.DeleteSweep, contentDescription = null)
                                    Spacer(Modifier.width(4.dp))
                                    Text("Clear History")
                                }
                            }
                        }
                    }

                    if (historyItems.isEmpty()) {
                        item {
                            EmptyQueueOrHistoryCard(
                                icon = Icons.Filled.History,
                                title = "No Print History Yet",
                                subtitle = "Every completed, cancelled, or failed print attempt is logged offline here."
                            )
                        }
                    } else {
                        items(historyItems, key = { it.id }) { item ->
                            HistoryEntryCard(
                                entry = item,
                                onReprint = { onReprintHistory(item) },
                                onDelete = { onDeleteHistoryItem(item.id) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QueueJobCard(
    job: PrintQueueEntity,
    onRetry: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit
) {
    val status = runCatching { QueueJobStatus.valueOf(job.status) }.getOrDefault(QueueJobStatus.QUEUED)
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(job.documentName, style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = "${job.documentKind} • ${job.paperSizeName} • ${job.copies} copy/copies • ${status.name}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Filled.Delete, contentDescription = "Delete job")
                }
            }

            if (status == QueueJobStatus.PRINTING) {
                LinearProgressIndicator(
                    progress = { (job.progressPercent / 100f).coerceIn(0.05f, 1f) },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (!job.errorMessage.isNullOrBlank()) {
                Text(
                    text = job.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = StatusCrimson
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (status == QueueJobStatus.PRINTING || status == QueueJobStatus.QUEUED) {
                    OutlinedButton(
                        onClick = onCancel,
                        modifier = Modifier.testTag("queue_cancel_${job.id}")
                    ) {
                        Icon(Icons.Filled.Cancel, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Cancel")
                    }
                }
                if (status == QueueJobStatus.FAILED || status == QueueJobStatus.CANCELLED || status == QueueJobStatus.QUEUED) {
                    OutlinedButton(
                        onClick = onRetry,
                        modifier = Modifier.testTag("queue_retry_${job.id}")
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text(if (status == QueueJobStatus.QUEUED) "Print" else "Retry")
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryEntryCard(
    entry: PrintHistoryEntity,
    onReprint: () -> Unit,
    onDelete: () -> Unit
) {
    val dateStr = SimpleDateFormat("MMM d, yyyy • HH:mm", Locale.getDefault()).format(Date(entry.timestampMs))
    val statusColor = when {
        entry.statusLabel.contains("Sent", ignoreCase = true) -> StatusEmerald
        entry.statusLabel.contains("Error", ignoreCase = true) ||
            entry.statusLabel.contains("Fail", ignoreCase = true) -> StatusCrimson
        else -> CanonCobalt
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(entry.documentName, style = MaterialTheme.typography.titleSmall)
                Text(
                    text = "${entry.documentKind} • ${entry.paperSize} • ${entry.pageCount} pg • ${entry.copies} copy",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "${entry.statusLabel} • $dateStr",
                    style = MaterialTheme.typography.labelSmall,
                    color = statusColor
                )
                if (!entry.errorMessage.isNullOrBlank()) {
                    Text(
                        text = entry.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = StatusCrimson
                    )
                }
            }
            IconButton(onClick = onReprint) {
                Icon(Icons.Filled.Replay, contentDescription = "Reprint", tint = CanonCobalt)
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Filled.Delete, contentDescription = "Delete history entry")
            }
        }
    }
}

@Composable
private fun EmptyQueueOrHistoryCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(icon, contentDescription = null, tint = CanonCobalt)
            Spacer(Modifier.height(8.dp))
            Text(title, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
