package com.example.ui.screens

import android.hardware.usb.UsbDevice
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
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.LogLevel
import com.example.model.PrinterConnectionState
import com.example.model.ProtocolLogEntry
import com.example.ui.components.PrinterStatusBannerCard
import com.example.ui.theme.CanonIceSurface
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusCrimson
import com.example.ui.theme.StatusEmerald
import com.example.usb.CanonProtocolSpec
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun PrinterConnectionScreen(
    hasUsbHostSupport: Boolean,
    connectionState: PrinterConnectionState,
    attachedDevices: List<UsbDevice>,
    protocolLogs: List<ProtocolLogEntry>,
    onConnect: () -> Unit,
    onReconnect: () -> Unit,
    onDisconnect: () -> Unit,
    onRefreshStatus: () -> Unit,
    onSoftReset: () -> Unit,
    onSelectDevice: (UsbDevice) -> Unit,
    onClearLogs: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                PrinterStatusBannerCard(
                    state = connectionState,
                    onConnect = onConnect,
                    onReconnect = onReconnect,
                    onDisconnect = onDisconnect,
                    onOpenDetails = onRefreshStatus
                )
            }

            if (connectionState is PrinterConnectionState.Connected) {
                val info = connectionState.info
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "USB Device & IEEE-1284 Telemetry",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            InfoLine("Model", info.parsedModel ?: info.productName ?: "Unknown")
                            InfoLine("Manufacturer", info.manufacturerName ?: "Unknown")
                            InfoLine("USB ID", "VID ${info.vendorHex} / PID ${info.productHex}")
                            InfoLine("MG2570S Match", if (info.isExactMg2570s) "Yes (Exact 0x04A9:0x176D)" else if (info.isCanonVendor) "Canon USB Device" else "Generic USB Class 7")
                            InfoLine("Device Node", info.deviceName)
                            InfoLine("Interface", "#${info.interfaceId} (Class ${info.interfaceClass}, Subclass ${info.interfaceSubclass})")
                            InfoLine("Bulk-OUT", "Addr ${info.bulkOutEndpointAddress} (${info.bulkOutMaxPacketSize} B pkt)")
                            InfoLine("Bulk-IN", info.bulkInEndpointAddress?.let { "Addr $it (${info.bulkInMaxPacketSize} B pkt)" } ?: "None")
                            InfoLine("Port Status Byte", info.portStatusByte?.let { "0x%02X".format(it) } ?: "Unavailable")
                            InfoLine("Paper Sensor", if (info.isPaperOut) "PAPER EMPTY" else "Paper Ready / OK")
                            InfoLine("Fault Flag", if (info.isFault) "HARDWARE FAULT" else "No Fault")
                            InfoLine("Command Set", info.parsedCommandSet ?: "Not reported")
                            if (!info.ieee1284DeviceId.isNullOrBlank()) {
                                Surface(
                                    color = CanonIceSurface,
                                    shape = MaterialTheme.shapes.small,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = info.ieee1284DeviceId,
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = onRefreshStatus,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("usb_refresh_status_button")
                                ) {
                                    Icon(Icons.Filled.Refresh, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Poll Status")
                                }
                                OutlinedButton(
                                    onClick = onSoftReset,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("usb_soft_reset_button")
                                ) {
                                    Icon(Icons.Filled.RestartAlt, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Soft Reset")
                                }
                            }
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
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Attached USB OTG Devices (${attachedDevices.size})",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Android USB Host Support: ${if (hasUsbHostSupport) "Supported" else "Unavailable on this device"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (attachedDevices.isEmpty()) {
                            Text(
                                text = "Plug your Canon PIXMA MG2570S USB-B cable into an OTG adapter connected to your phone, power on the printer, then tap Connect USB.",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Button(
                                onClick = onConnect,
                                modifier = Modifier.testTag("scan_usb_devices_button")
                            ) {
                                Icon(Icons.Filled.Usb, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Scan USB OTG Port")
                            }
                        } else {
                            attachedDevices.forEach { dev ->
                                val isTarget = dev.vendorId == CanonProtocolSpec.CANON_VENDOR_ID &&
                                    dev.productId == CanonProtocolSpec.MG2570S_PRODUCT_ID
                                Surface(
                                    color = CanonIceSurface,
                                    shape = MaterialTheme.shapes.medium,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = dev.productName ?: "USB Device ${dev.deviceName}",
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Text(
                                                text = "VID=0x%04X PID=0x%04X %s".format(
                                                    dev.vendorId,
                                                    dev.productId,
                                                    if (isTarget) "• Canon MG2570S" else ""
                                                ),
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        }
                                        OutlinedButton(onClick = { onSelectDevice(dev) }) {
                                            Text("Open")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = CanonIceSurface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Canon MG2570S USB Protocol Compatibility",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Text(
                            text = "• Canon PIXMA MG2570S (VID 0x04A9, PID 0x176D) is a host-based GDI/BJ raster inkjet printer. It does NOT accept generic ESC/POS, PCL, PostScript, or raw PDF/JPEG files.\n" +
                                "• This module implements USB Printer Class (Class 7) control transfers (GET_DEVICE_ID, GET_PORT_STATUS, SOFT_RESET) and streams Canon BJL headers + IVEC XML ModeShift envelopes + Canon BJ Raster (ESC [K, ESC (, PackBits ESC ( F) halftoned planes.\n" +
                                "• Honest Notice: Because Canon does not publish proprietary MG2570S firmware nozzle tables for Android, physical output must be verified on real MG2570S hardware over USB OTG.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Real Printer Testing Steps",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "1. Power on Canon MG2570S with plain A4 or 4×6 photo paper loaded.\n" +
                                "2. Connect printer USB-B cable -> USB-A-to-USB-C OTG adapter -> Android phone.\n" +
                                "3. Approve the Android USB permission prompt when MG2570S is detected.\n" +
                                "4. Confirm VID 0x04A9 / PID 0x176D and IEEE-1284 CMD:BJL,BJRaster3,IVEC above.\n" +
                                "5. Print a single-page PDF or photo in Standard 600 DPI and verify physical feed and ink output.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "USB & Protocol Log",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    IconButton(onClick = onClearLogs) {
                        Icon(Icons.Filled.DeleteSweep, contentDescription = "Clear protocol logs")
                    }
                }
            }

            if (protocolLogs.isEmpty()) {
                item {
                    Text(
                        text = "No USB protocol events recorded yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                items(protocolLogs.reversed()) { entry ->
                    val timeStr = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(entry.timestampMs))
                    val color = when (entry.level) {
                        LogLevel.ERROR -> StatusCrimson
                        LogLevel.WARN -> StatusAmber
                        LogLevel.RX -> StatusEmerald
                        LogLevel.TX -> MaterialTheme.colorScheme.primary
                        LogLevel.INFO -> MaterialTheme.colorScheme.onSurface
                    }
                    Text(
                        text = "[$timeStr][${entry.tag}] ${entry.message}",
                        style = MaterialTheme.typography.labelSmall,
                        color = color
                    )
                }
            }
        }
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium
        )
    }
}
