package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.NavigateBefore
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Queue
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.PageRangeMode
import com.example.model.PageScaling
import com.example.model.PaperSize
import com.example.model.PrintSettings
import com.example.ui.components.QuickPrintOptionsCard
import com.example.ui.theme.CanonIceSurface
import com.example.viewmodel.DocumentWorkspaceState

@Composable
fun PdfPrintScreen(
    state: DocumentWorkspaceState,
    settings: PrintSettings,
    packetSummaryProvider: () -> String,
    onPickPdfUri: (android.net.Uri) -> Unit,
    onChangePage: (Int) -> Unit,
    onZoomChange: (Float) -> Unit,
    onUpdateSettings: ((PrintSettings) -> PrintSettings) -> Unit,
    onPrintNow: () -> Unit,
    onAddToQueue: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showProtocolPreview by remember { mutableStateOf(false) }

    val pdfPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onPickPdfUri(uri)
    }

    if (showProtocolPreview) {
        AlertDialog(
            onDismissRequest = { showProtocolPreview = false },
            title = { Text("Canon BJ Raster Stream Preview") },
            text = {
                Text(
                    text = packetSummaryProvider(),
                    style = MaterialTheme.typography.labelSmall
                )
            },
            confirmButton = {
                TextButton(onClick = { showProtocolPreview = false }) {
                    Text("Close")
                }
            }
        )
    }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = state.loadedDoc?.displayName ?: "No PDF selected",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = state.loadedDoc?.let {
                                    "${it.pageCount} page(s) • ${it.fileSizeBytes / 1024} KB"
                                } ?: "Pick a PDF file from phone storage",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Button(
                            onClick = { pdfPicker.launch(arrayOf("application/pdf")) },
                            modifier = Modifier.testTag("pick_pdf_button")
                        ) {
                            Icon(Icons.Filled.FolderOpen, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Browse")
                        }
                    }
                }
            }

            if (state.isLoading) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }
            } else if (state.errorMessage != null) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                    ) {
                        Text(
                            text = state.errorMessage,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else if (state.loadedDoc != null && state.previewBitmap != null) {
                val doc = state.loadedDoc
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = { onChangePage(state.currentPage - 1) },
                                        enabled = state.currentPage > 0,
                                        modifier = Modifier.testTag("pdf_prev_page_button")
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.NavigateBefore, contentDescription = "Previous page")
                                    }
                                    Text(
                                        text = "Page ${state.currentPage + 1} / ${doc.pageCount}",
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    IconButton(
                                        onClick = { onChangePage(state.currentPage + 1) },
                                        enabled = state.currentPage < doc.pageCount - 1,
                                        modifier = Modifier.testTag("pdf_next_page_button")
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.NavigateNext, contentDescription = "Next page")
                                    }
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = { onZoomChange(state.zoomScale - 0.25f) },
                                        modifier = Modifier.testTag("pdf_zoom_out_button")
                                    ) {
                                        Icon(Icons.Filled.ZoomOut, contentDescription = "Zoom out")
                                    }
                                    Text(
                                        text = "${(state.zoomScale * 100).toInt()}%",
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                    IconButton(
                                        onClick = { onZoomChange(state.zoomScale + 0.25f) },
                                        modifier = Modifier.testTag("pdf_zoom_in_button")
                                    ) {
                                        Icon(Icons.Filled.ZoomIn, contentDescription = "Zoom in")
                                    }
                                }
                            }

                            val transformState = rememberTransformableState { zoomChange, _, _ ->
                                onZoomChange(state.zoomScale * zoomChange)
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(360.dp)
                                    .clipToBounds()
                                    .background(CanonIceSurface)
                                    .transformable(transformState),
                                contentAlignment = Alignment.Center
                            ) {
                                Image(
                                    bitmap = state.previewBitmap.asImageBitmap(),
                                    contentDescription = "PDF Page ${state.currentPage + 1} preview",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(12.dp)
                                        .graphicsLayer(
                                            scaleX = state.zoomScale,
                                            scaleY = state.zoomScale
                                        )
                                )
                            }
                        }
                    }
                }

                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Page Range & A4 Scaling",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                PageRangeMode.entries.forEach { mode ->
                                    FilterChip(
                                        selected = settings.pageRangeMode == mode,
                                        onClick = { onUpdateSettings { it.copy(pageRangeMode = mode) } },
                                        label = { Text(mode.displayName) },
                                        modifier = Modifier.testTag("range_mode_${mode.name.lowercase()}")
                                    )
                                }
                            }
                            if (settings.pageRangeMode == PageRangeMode.SELECTED_RANGE) {
                                OutlinedTextField(
                                    value = settings.pageRangeText,
                                    onValueChange = { txt ->
                                        onUpdateSettings { it.copy(pageRangeText = txt) }
                                    },
                                    label = { Text("Pages (e.g. 1-3, 5)") },
                                    isError = state.pageRangeError != null,
                                    supportingText = state.pageRangeError?.let { err -> { Text(err) } },
                                    singleLine = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("pdf_page_range_input")
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("A4 Automatic Scaling", style = MaterialTheme.typography.labelLarge)
                                    Text(
                                        "Scale PDF pages automatically to fit A4 printable area",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = settings.paperSize == PaperSize.A4 && settings.scaling == PageScaling.FIT_TO_PAGE,
                                    onCheckedChange = { enabled ->
                                        if (enabled) {
                                            onUpdateSettings {
                                                it.copy(paperSize = PaperSize.A4, scaling = PageScaling.FIT_TO_PAGE)
                                            }
                                        }
                                    }
                                )
                            }
                        }
                    }
                }

                item {
                    QuickPrintOptionsCard(
                        settings = settings,
                        onUpdate = onUpdateSettings
                    )
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { showProtocolPreview = true },
                            modifier = Modifier.testTag("pdf_inspect_stream_button")
                        ) {
                            Icon(Icons.Filled.Code, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Stream")
                        }
                        OutlinedButton(
                            onClick = onAddToQueue,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("pdf_enqueue_button")
                        ) {
                            Icon(Icons.Filled.Queue, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Queue")
                        }
                        Button(
                            onClick = onPrintNow,
                            modifier = Modifier
                                .weight(1.3f)
                                .testTag("pdf_print_now_button")
                        ) {
                            Icon(Icons.Filled.Print, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Print Now")
                        }
                    }
                }
            } else {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PictureAsPdf,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.height(48.dp)
                            )
                            Spacer(Modifier.height(10.dp))
                            Text("Built-in Offline PDF Viewer", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Open any PDF to inspect page-by-page, zoom, pick page ranges, and send rasterized pages to your Canon MG2570S.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}
