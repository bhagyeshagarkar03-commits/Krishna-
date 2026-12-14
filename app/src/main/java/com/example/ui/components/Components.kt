package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.UsbOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.ColorMode
import com.example.model.MarginPreset
import com.example.model.PageScaling
import com.example.model.PaperSize
import com.example.model.PrintOrientation
import com.example.model.PrintQuality
import com.example.model.PrintSettings
import com.example.model.PrinterConnectionState
import com.example.ui.theme.CanonCobalt
import com.example.ui.theme.CanonIceSurface
import com.example.ui.theme.PureWhite
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusAmberContainer
import com.example.ui.theme.StatusCrimson
import com.example.ui.theme.StatusCrimsonContainer
import com.example.ui.theme.StatusEmerald
import com.example.ui.theme.StatusEmeraldContainer

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CanonTopBar(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    actions: @Composable () -> Unit = {}
) {
    TopAppBar(
        title = {
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        },
        navigationIcon = {
            if (onBack != null) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("top_bar_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Navigate back"
                    )
                }
            }
        },
        actions = { actions() },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = CanonCobalt,
            titleContentColor = PureWhite,
            navigationIconContentColor = PureWhite,
            actionIconContentColor = PureWhite
        )
    )
}

@Composable
fun PrinterStatusBannerCard(
    state: PrinterConnectionState,
    onConnect: () -> Unit,
    onReconnect: () -> Unit,
    onDisconnect: () -> Unit,
    onOpenDetails: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (badgeText, badgeBg, badgeFg, icon) = when (state) {
        is PrinterConnectionState.Connected -> Quad(
            if (state.info.isExactMg2570s) "MG2570S Connected" else "USB Printer Ready",
            StatusEmeraldContainer,
            StatusEmerald,
            Icons.Filled.CheckCircle
        )
        is PrinterConnectionState.Printing -> Quad(
            "Streaming USB Job",
            CanonIceSurface,
            CanonCobalt,
            Icons.Filled.Print
        )
        is PrinterConnectionState.AwaitingPermission -> Quad(
            "Permission Needed",
            StatusAmberContainer,
            StatusAmber,
            Icons.Filled.Warning
        )
        is PrinterConnectionState.Error -> Quad(
            "USB Error",
            StatusCrimsonContainer,
            StatusCrimson,
            Icons.Filled.Error
        )
        is PrinterConnectionState.Disconnected -> Quad(
            "Disconnected",
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant,
            Icons.Filled.UsbOff
        )
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("printer_status_card"),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(CanonIceSurface),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Usb,
                            contentDescription = "USB OTG Status",
                            tint = CanonCobalt
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "Canon PIXMA MG2570S",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        val detailLine = when (state) {
                            is PrinterConnectionState.Connected ->
                                "${state.info.parsedModel ?: state.info.productName ?: "Canon USB"} • VID ${state.info.vendorHex} PID ${state.info.productHex}"
                            is PrinterConnectionState.AwaitingPermission ->
                                "${state.displayModel} • Tap Connect to grant USB access"
                            is PrinterConnectionState.Printing ->
                                "${state.jobTitle} • Page ${state.currentPage}/${state.totalPages} (Copy ${state.currentCopy}/${state.totalCopies})"
                            is PrinterConnectionState.Error -> state.message
                            is PrinterConnectionState.Disconnected ->
                                "Connect printer via USB OTG cable (No Wi-Fi needed)"
                        }
                        Text(
                            text = detailLine,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Surface(
                    color = badgeBg,
                    shape = RoundedCornerShape(50)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = badgeFg,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelMedium,
                            color = badgeFg,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            if (state is PrinterConnectionState.Printing) {
                Spacer(Modifier.height(12.dp))
                LinearProgressIndicator(
                    progress = {
                        (state.currentPage.toFloat() / state.totalPages.coerceAtLeast(1).toFloat())
                            .coerceIn(0.05f, 1f)
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (state is PrinterConnectionState.Connected && (state.info.isPaperOut || state.info.inkWarning != null)) {
                Spacer(Modifier.height(10.dp))
                Surface(
                    color = StatusAmberContainer,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Warning,
                            contentDescription = "Printer warning",
                            tint = StatusAmber,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        val warnMsg = listOfNotNull(
                            if (state.info.isPaperOut) "Paper empty reported on USB port." else null,
                            state.info.inkWarning
                        ).joinToString(" ")
                        Text(
                            text = warnMsg,
                            style = MaterialTheme.typography.bodySmall,
                            color = StatusAmber
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when (state) {
                    is PrinterConnectionState.Connected -> {
                        OutlinedButton(
                            onClick = onReconnect,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("reconnect_usb_button")
                        ) {
                            Text("Reconnect")
                        }
                        OutlinedButton(
                            onClick = onDisconnect,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("disconnect_usb_button")
                        ) {
                            Text("Disconnect")
                        }
                    }
                    else -> {
                        OutlinedButton(
                            onClick = onConnect,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("connect_usb_button")
                        ) {
                            Text("Connect USB")
                        }
                    }
                }
                OutlinedButton(
                    onClick = onOpenDetails,
                    modifier = Modifier.testTag("usb_diagnostics_button")
                ) {
                    Text("USB Info")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QuickPrintOptionsCard(
    settings: PrintSettings,
    showScalingAndMargin: Boolean = true,
    onUpdate: ((PrintSettings) -> PrintSettings) -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = "Print Options",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )

            Text("Paper Size", style = MaterialTheme.typography.labelLarge)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PaperSize.entries.forEach { size ->
                    FilterChip(
                        selected = settings.paperSize == size,
                        onClick = { onUpdate { it.copy(paperSize = size) } },
                        label = { Text(size.name.replace('_', ' ')) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.primary
                        ),
                        modifier = Modifier.testTag("paper_chip_${size.name.lowercase()}")
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Orientation", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PrintOrientation.entries.forEach { ori ->
                            FilterChip(
                                selected = settings.orientation == ori,
                                onClick = { onUpdate { it.copy(orientation = ori) } },
                                label = { Text(ori.displayName) },
                                modifier = Modifier.testTag("orientation_${ori.name.lowercase()}")
                            )
                        }
                    }
                }
            }

            Text("Color Output", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ColorMode.entries.forEach { mode ->
                    FilterChip(
                        selected = settings.colorMode == mode,
                        onClick = { onUpdate { it.copy(colorMode = mode) } },
                        label = { Text(mode.displayName) },
                        modifier = Modifier.testTag("color_${mode.name.lowercase()}")
                    )
                }
            }

            Text("Print Quality", style = MaterialTheme.typography.labelLarge)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PrintQuality.entries.forEach { q ->
                    FilterChip(
                        selected = settings.quality == q,
                        onClick = { onUpdate { it.copy(quality = q) } },
                        label = { Text(q.displayName) },
                        modifier = Modifier.testTag("quality_${q.name.lowercase()}")
                    )
                }
            }

            AnimatedVisibility(visible = showScalingAndMargin) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Page Scaling", style = MaterialTheme.typography.labelLarge)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        PageScaling.entries.forEach { sc ->
                            FilterChip(
                                selected = settings.scaling == sc,
                                onClick = { onUpdate { it.copy(scaling = sc) } },
                                label = { Text(sc.displayName) },
                                modifier = Modifier.testTag("scaling_${sc.name.lowercase()}")
                            )
                        }
                    }

                    Text("Margins", style = MaterialTheme.typography.labelLarge)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        MarginPreset.entries.forEach { preset ->
                            FilterChip(
                                selected = settings.marginPreset == preset,
                                onClick = {
                                    onUpdate {
                                        it.copy(
                                            marginPreset = preset,
                                            customMarginMm = preset.marginMm
                                        )
                                    }
                                },
                                label = { Text(preset.displayName) },
                                modifier = Modifier.testTag("margin_${preset.name.lowercase()}")
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Copies", style = MaterialTheme.typography.labelLarge)
                    Text(
                        "${settings.copies} copy/copies",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { onUpdate { it.copy(copies = (it.copies - 1).coerceAtLeast(1)) } },
                        modifier = Modifier.testTag("copies_decrease_button")
                    ) {
                        Icon(Icons.Filled.Remove, contentDescription = "Decrease copies")
                    }
                    Text(
                        text = settings.copies.toString(),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                    IconButton(
                        onClick = { onUpdate { it.copy(copies = (it.copies + 1).coerceAtMost(99)) } },
                        modifier = Modifier.testTag("copies_increase_button")
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = "Increase copies")
                    }
                }
            }
        }
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
