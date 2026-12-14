package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Queue
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.ColorMode
import com.example.model.PageScaling
import com.example.model.PaperSize
import com.example.model.PrintOrientation
import com.example.model.PrintSettings
import com.example.ui.theme.CanonIceSurface
import com.example.viewmodel.PhotoWorkspaceState

@Composable
fun PhotoPrintScreen(
    state: PhotoWorkspaceState,
    settings: PrintSettings,
    onPickPhotoUri: (android.net.Uri) -> Unit,
    onSelectPhotoPreset: (PaperSize) -> Unit,
    onUpdateSettings: ((PrintSettings) -> PrintSettings) -> Unit,
    onPrintNow: () -> Unit,
    onAddToQueue: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Zero-permission Android Photo Picker (Play-policy compliant)
    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onPickPhotoUri(uri)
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
                                text = state.photoName ?: "No photo selected",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = state.rawBitmap?.let {
                                    "Original ${it.width}×${it.height} px • EXIF corrected"
                                } ?: "Select JPG, JPEG, or PNG via Android Photo Picker",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Button(
                            onClick = {
                                photoPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            modifier = Modifier.testTag("pick_photo_button")
                        ) {
                            Icon(Icons.Filled.PhotoLibrary, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Gallery")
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
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                        Text(
                            text = state.errorMessage,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else if (state.paperPreviewBitmap != null) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Print Sheet Preview (${settings.paperSize.displayName})",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                TextButton(
                                    onClick = {
                                        onUpdateSettings {
                                            it.copy(
                                                photoScale = 1.0f,
                                                photoOffsetXFraction = 0f,
                                                photoOffsetYFraction = 0f
                                            )
                                        }
                                    },
                                    modifier = Modifier.testTag("photo_reset_position_button")
                                ) {
                                    Icon(Icons.Filled.CenterFocusStrong, contentDescription = null)
                                    Spacer(Modifier.width(4.dp))
                                    Text("Center")
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(320.dp)
                                    .background(CanonIceSurface)
                                    .padding(14.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Image(
                                    bitmap = state.paperPreviewBitmap.asImageBitmap(),
                                    contentDescription = "Photo paper print preview",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize()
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
                                text = "Photo Size, Position & Tone",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary
                            )

                            Text("Photo Sheet Preset", style = MaterialTheme.typography.labelLarge)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(
                                    selected = settings.paperSize == PaperSize.PHOTO_4X6,
                                    onClick = { onSelectPhotoPreset(PaperSize.PHOTO_4X6) },
                                    label = { Text("4×6 Photo") },
                                    modifier = Modifier.testTag("photo_preset_4x6")
                                )
                                FilterChip(
                                    selected = settings.paperSize == PaperSize.A4,
                                    onClick = { onSelectPhotoPreset(PaperSize.A4) },
                                    label = { Text("A4 Photo") },
                                    modifier = Modifier.testTag("photo_preset_a4")
                                )
                                FilterChip(
                                    selected = settings.paperSize == PaperSize.LETTER,
                                    onClick = { onSelectPhotoPreset(PaperSize.LETTER) },
                                    label = { Text("Letter") },
                                    modifier = Modifier.testTag("photo_preset_letter")
                                )
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                PrintOrientation.entries.forEach { ori ->
                                    FilterChip(
                                        selected = settings.orientation == ori,
                                        onClick = { onUpdateSettings { it.copy(orientation = ori) } },
                                        label = { Text(ori.displayName) }
                                    )
                                }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ColorMode.entries.forEach { mode ->
                                    FilterChip(
                                        selected = settings.colorMode == mode,
                                        onClick = { onUpdateSettings { it.copy(colorMode = mode) } },
                                        label = { Text(mode.displayName) }
                                    )
                                }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(PageScaling.FIT_TO_PAGE, PageScaling.FILL_PAGE).forEach { sc ->
                                    FilterChip(
                                        selected = settings.scaling == sc,
                                        onClick = { onUpdateSettings { it.copy(scaling = sc) } },
                                        label = { Text(sc.displayName) }
                                    )
                                }
                            }

                            Text(
                                text = "Image Size (${(settings.photoScale * 100).toInt()}%)",
                                style = MaterialTheme.typography.labelLarge
                            )
                            Slider(
                                value = settings.photoScale,
                                onValueChange = { v -> onUpdateSettings { it.copy(photoScale = v) } },
                                valueRange = 0.4f..2.2f,
                                modifier = Modifier.testTag("photo_scale_slider")
                            )

                            Text(
                                text = "Horizontal Offset (${(settings.photoOffsetXFraction * 100).toInt()}%)",
                                style = MaterialTheme.typography.labelLarge
                            )
                            Slider(
                                value = settings.photoOffsetXFraction,
                                onValueChange = { v -> onUpdateSettings { it.copy(photoOffsetXFraction = v) } },
                                valueRange = -0.45f..0.45f,
                                modifier = Modifier.testTag("photo_offset_x_slider")
                            )

                            Text(
                                text = "Vertical Offset (${(settings.photoOffsetYFraction * 100).toInt()}%)",
                                style = MaterialTheme.typography.labelLarge
                            )
                            Slider(
                                value = settings.photoOffsetYFraction,
                                onValueChange = { v -> onUpdateSettings { it.copy(photoOffsetYFraction = v) } },
                                valueRange = -0.45f..0.45f,
                                modifier = Modifier.testTag("photo_offset_y_slider")
                            )

                            Text(
                                text = "Copies: ${settings.copies}",
                                style = MaterialTheme.typography.labelLarge
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        onUpdateSettings { it.copy(copies = (it.copies - 1).coerceAtLeast(1)) }
                                    }
                                ) { Text("-1") }
                                OutlinedButton(
                                    onClick = {
                                        onUpdateSettings { it.copy(copies = (it.copies + 1).coerceAtMost(99)) }
                                    }
                                ) { Text("+1") }
                            }
                        }
                    }
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onAddToQueue,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("photo_enqueue_button")
                        ) {
                            Icon(Icons.Filled.Queue, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Queue")
                        }
                        Button(
                            onClick = onPrintNow,
                            modifier = Modifier
                                .weight(1.4f)
                                .testTag("photo_print_now_button")
                        ) {
                            Icon(Icons.Filled.Print, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Print Photo")
                        }
                    }
                }
            } else {
                item {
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
                            Icon(
                                imageVector = Icons.Filled.PhotoLibrary,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.height(48.dp)
                            )
                            Spacer(Modifier.height(10.dp))
                            Text("4×6 & A4 Photo Printing", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Pick a photo from your gallery to preview paper framing, adjust position & zoom, and print in full color or grayscale.",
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
