package com.example.usb

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.os.Build
import com.example.model.LogLevel
import com.example.model.PrintSettings
import com.example.model.PrinterConnectionState
import com.example.model.ProtocolLogEntry
import com.example.model.UsbPrinterInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * Manages USB OTG Host discovery, runtime USB permission requests, interface claiming,
 * IEEE-1284 / USB Port Status queries, and Canon BJL/IVEC/BJ-Raster streaming for
 * Canon PIXMA MG2570S (VID 0x04A9, PID 0x176D) and compatible USB Printer Class devices.
 */
class CanonUsbPrinterManager(private val context: Context) {

    companion object {
        const val ACTION_USB_PERMISSION = "com.aistudio.canonusbprint.mg2570.USB_PERMISSION"
    }

    private val usbManager: UsbManager? =
        context.getSystemService(Context.USB_SERVICE) as? UsbManager

    private val _connectionState =
        MutableStateFlow<PrinterConnectionState>(PrinterConnectionState.Disconnected)
    val connectionState: StateFlow<PrinterConnectionState> = _connectionState.asStateFlow()

    private val _attachedDevices = MutableStateFlow<List<UsbDevice>>(emptyList())
    val attachedDevices: StateFlow<List<UsbDevice>> = _attachedDevices.asStateFlow()

    private val _protocolLogs = MutableStateFlow<List<ProtocolLogEntry>>(emptyList())
    val protocolLogs: StateFlow<List<ProtocolLogEntry>> = _protocolLogs.asStateFlow()

    val hasUsbHostSupport: Boolean =
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_USB_HOST)

    private var activeDevice: UsbDevice? = null
    private var activeConnection: UsbDeviceConnection? = null
    private var activeInterface: UsbInterface? = null
    private var bulkOutEndpoint: UsbEndpoint? = null
    private var bulkInEndpoint: UsbEndpoint? = null
    private var receiverRegistered = false

    private val usbReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            when (intent.action) {
                ACTION_USB_PERMISSION -> {
                    val device = extractUsbDevice(intent)
                    val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                    if (granted && device != null) {
                        appendLog(LogLevel.INFO, "USB", "Permission granted for ${device.deviceName}")
                        openAndInspectDevice(device)
                    } else {
                        appendLog(LogLevel.WARN, "USB", "USB permission denied by user.")
                        _connectionState.value = PrinterConnectionState.Error(
                            message = "USB permission was denied. Tap Connect USB Printer and allow access."
                        )
                    }
                }

                UsbManager.ACTION_USB_DEVICE_ATTACHED -> {
                    val device = extractUsbDevice(intent)
                    appendLog(
                        LogLevel.INFO,
                        "USB",
                        "USB OTG device attached: ${device?.deviceName ?: "unknown"}"
                    )
                    scanAndConnectIfPermitted()
                }

                UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                    val device = extractUsbDevice(intent)
                    appendLog(
                        LogLevel.WARN,
                        "USB",
                        "USB OTG device detached: ${device?.deviceName ?: "unknown"}"
                    )
                    if (device == null || device.deviceName == activeDevice?.deviceName) {
                        disconnectInternal(clearLog = false)
                    } else {
                        refreshAttachedList()
                    }
                }
            }
        }
    }

    fun register() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(ACTION_USB_PERMISSION)
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(usbReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            context.registerReceiver(usbReceiver, filter)
        }
        receiverRegistered = true
        appendLog(
            LogLevel.INFO,
            "USB",
            if (hasUsbHostSupport) "USB Host subsystem ready. Waiting for Canon MG2570S via OTG."
            else "This Android hardware reports FEATURE_USB_HOST = false; USB OTG printing unavailable."
        )
        scanAndConnectIfPermitted()
    }

    fun unregister() {
        if (receiverRegistered) {
            runCatching { context.unregisterReceiver(usbReceiver) }
            receiverRegistered = false
        }
        disconnectInternal(clearLog = false)
    }

    fun refreshAttachedList(): List<UsbDevice> {
        val list = usbManager?.deviceList?.values?.toList().orEmpty()
        _attachedDevices.value = list
        return list
    }

    /**
     * Scans attached USB devices, prioritizing Canon MG2570S (VID 0x04A9, PID 0x176D),
     * then any Canon device (VID 0x04A9), then any USB Printer Class (Class 7) device.
     */
    fun scanAndConnectIfPermitted(requestPermissionIfMissing: Boolean = false) {
        val mgr = usbManager
        if (mgr == null || !hasUsbHostSupport) {
            _connectionState.value = PrinterConnectionState.Error(
                "Android USB Host service is unavailable on this device."
            )
            return
        }

        val devices = refreshAttachedList()
        if (devices.isEmpty()) {
            appendLog(LogLevel.INFO, "USB", "No USB OTG devices detected.")
            if (_connectionState.value !is PrinterConnectionState.Disconnected) {
                _connectionState.value = PrinterConnectionState.Disconnected
            }
            return
        }

        val target = selectBestPrinterDevice(devices)
        if (target == null) {
            appendLog(
                LogLevel.WARN,
                "USB",
                "Attached USB device(s) found (${devices.size}), but none expose USB Printer Class (7) or Canon VID 0x04A9."
            )
            _connectionState.value = PrinterConnectionState.Error(
                "No Canon MG2570S or USB Printer Class device found on OTG port."
            )
            return
        }

        if (mgr.hasPermission(target)) {
            openAndInspectDevice(target)
        } else {
            val label = target.productName ?: "Canon USB Printer (0x%04X:0x%04X)".format(
                target.vendorId,
                target.productId
            )
            _connectionState.value = PrinterConnectionState.AwaitingPermission(
                deviceName = target.deviceName,
                vendorId = target.vendorId,
                productId = target.productId,
                displayModel = label
            )
            if (requestPermissionIfMissing) {
                requestUsbPermission(target)
            }
        }
    }

    fun connect() {
        scanAndConnectIfPermitted(requestPermissionIfMissing = true)
    }

    fun reconnect() {
        appendLog(LogLevel.INFO, "USB", "Reconnecting USB printer session...")
        disconnectInternal(clearLog = false)
        scanAndConnectIfPermitted(requestPermissionIfMissing = true)
    }

    fun disconnect() {
        appendLog(LogLevel.INFO, "USB", "Disconnected printer by user request.")
        disconnectInternal(clearLog = false)
    }

    fun requestUsbPermission(device: UsbDevice) {
        val mgr = usbManager ?: return
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val permIntent = PendingIntent.getBroadcast(
            context,
            0,
            Intent(ACTION_USB_PERMISSION).apply { setPackage(context.packageName) },
            flags
        )
        appendLog(
            LogLevel.INFO,
            "USB",
            "Requesting Android USB permission for VID=0x%04X PID=0x%04X".format(
                device.vendorId,
                device.productId
            )
        )
        mgr.requestPermission(device, permIntent)
    }

    fun openSpecificDevice(device: UsbDevice) {
        val mgr = usbManager ?: return
        if (!mgr.hasPermission(device)) {
            requestUsbPermission(device)
        } else {
            openAndInspectDevice(device)
        }
    }

    private fun openAndInspectDevice(device: UsbDevice) {
        val mgr = usbManager ?: return
        disconnectInternal(clearLog = false)

        val printerInterface = findPrinterInterface(device)
        if (printerInterface == null) {
            val err = "Device ${device.deviceName} does not expose a USB Printer Class interface."
            appendLog(LogLevel.ERROR, "USB", err)
            _connectionState.value = PrinterConnectionState.Error(err)
            return
        }

        val connection = mgr.openDevice(device)
        if (connection == null) {
            val err = "Failed to open USB device connection (${device.deviceName})."
            appendLog(LogLevel.ERROR, "USB", err)
            _connectionState.value = PrinterConnectionState.Error(err)
            return
        }

        if (!connection.claimInterface(printerInterface, true)) {
            connection.close()
            val err = "Unable to claim USB Printer interface #${printerInterface.id}."
            appendLog(LogLevel.ERROR, "USB", err)
            _connectionState.value = PrinterConnectionState.Error(err)
            return
        }

        var outEp: UsbEndpoint? = null
        var inEp: UsbEndpoint? = null
        for (i in 0 until printerInterface.endpointCount) {
            val ep = printerInterface.getEndpoint(i)
            if (ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK) {
                if (ep.direction == UsbConstants.USB_DIR_OUT && outEp == null) {
                    outEp = ep
                } else if (ep.direction == UsbConstants.USB_DIR_IN && inEp == null) {
                    inEp = ep
                }
            }
        }

        if (outEp == null) {
            connection.releaseInterface(printerInterface)
            connection.close()
            val err = "Printer interface #${printerInterface.id} lacks a Bulk-OUT endpoint."
            appendLog(LogLevel.ERROR, "USB", err)
            _connectionState.value = PrinterConnectionState.Error(err)
            return
        }

        activeDevice = device
        activeConnection = connection
        activeInterface = printerInterface
        bulkOutEndpoint = outEp
        bulkInEndpoint = inEp

        appendLog(
            LogLevel.INFO,
            "USB",
            "Claimed interface #${printerInterface.id} (Bulk-OUT=${outEp.address}, Bulk-IN=${inEp?.address ?: "none"})"
        )

        val info = queryPrinterTelemetry(device, connection, printerInterface, outEp, inEp)
        _connectionState.value = PrinterConnectionState.Connected(info)
    }

    suspend fun refreshStatus(): UsbPrinterInfo? = withContext(Dispatchers.IO) {
        val dev = activeDevice ?: return@withContext null
        val conn = activeConnection ?: return@withContext null
        val intf = activeInterface ?: return@withContext null
        val outEp = bulkOutEndpoint ?: return@withContext null
        val info = queryPrinterTelemetry(dev, conn, intf, outEp, bulkInEndpoint)
        if (_connectionState.value is PrinterConnectionState.Connected ||
            _connectionState.value is PrinterConnectionState.Error
        ) {
            _connectionState.value = if (info.isFault) {
                PrinterConnectionState.Error(
                    info.lastDeviceResponse ?: "Printer reported hardware fault via USB Port Status.",
                    info
                )
            } else {
                PrinterConnectionState.Connected(info)
            }
        }
        info
    }

    suspend fun softReset(): Boolean = withContext(Dispatchers.IO) {
        val conn = activeConnection ?: return@withContext false
        val intf = activeInterface ?: return@withContext false
        val res = conn.controlTransfer(
            CanonProtocolSpec.REQ_TYPE_CLASS_OUT,
            CanonProtocolSpec.REQ_SOFT_RESET,
            0,
            intf.id,
            null,
            0,
            CanonProtocolSpec.USB_CONTROL_TIMEOUT_MS
        )
        appendLog(
            if (res >= 0) LogLevel.TX else LogLevel.ERROR,
            "USB",
            "SOFT_RESET control transfer result=$res"
        )
        res >= 0
    }

    /**
     * Streams a multi-page print job to the connected USB printer using Canon BJL + IVEC +
     * Canon BJ Raster PackBits commands.
     */
    suspend fun sendPrintJob(
        jobTitle: String,
        pageBitmaps: List<Bitmap>,
        settings: PrintSettings,
        isCancelled: () -> Boolean,
        onPageProgress: (page: Int, totalPages: Int, copy: Int, totalCopies: Int, bytes: Long) -> Unit
    ): Result<Long> = withContext(Dispatchers.IO) {
        val conn = activeConnection
        val outEp = bulkOutEndpoint
        val currentInfo = when (val s = _connectionState.value) {
            is PrinterConnectionState.Connected -> s.info
            is PrinterConnectionState.Error -> s.info
            else -> null
        }

        if (conn == null || outEp == null || currentInfo == null) {
            return@withContext Result.failure(
                IllegalStateException("Canon MG2570S is not connected over USB OTG.")
            )
        }

        if (pageBitmaps.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("No pages to print."))
        }

        var totalBytesSent = 0L

        fun bulkWrite(bytes: ByteArray): Boolean {
            if (isCancelled()) return false
            var offset = 0
            while (offset < bytes.size) {
                val len = minOf(CanonProtocolSpec.BULK_CHUNK_SIZE, bytes.size - offset)
                val slice = if (offset == 0 && len == bytes.size) bytes else bytes.copyOfRange(offset, offset + len)
                val written = conn.bulkTransfer(outEp, slice, slice.size, CanonProtocolSpec.USB_BULK_TIMEOUT_MS)
                if (written < 0) {
                    appendLog(LogLevel.ERROR, "BULK_OUT", "USB bulkTransfer failed (code=$written) at offset $offset")
                    return false
                }
                offset += written
                totalBytesSent += written
            }
            return true
        }

        try {
            appendLog(
                LogLevel.TX,
                "CANON_JOB",
                "Starting BJL/IVEC/BJ-Raster job '$jobTitle' (${pageBitmaps.size} page(s), ${settings.copies} copy/copies)"
            )
            val startEnvelope = CanonBjRasterEncoder.buildJobStartEnvelope()
            if (!bulkWrite(startEnvelope)) {
                return@withContext Result.failure(
                    IllegalStateException("USB Bulk-OUT failed while sending BJL/IVEC job header.")
                )
            }

            for (copyIndex in 1..settings.copies) {
                for (pageIdx in pageBitmaps.indices) {
                    if (isCancelled()) {
                        bulkWrite(CanonBjRasterEncoder.buildJobEndEnvelope())
                        return@withContext Result.failure(IllegalStateException("Print job cancelled."))
                    }

                    _connectionState.value = PrinterConnectionState.Printing(
                        info = currentInfo,
                        jobTitle = jobTitle,
                        currentPage = pageIdx + 1,
                        totalPages = pageBitmaps.size,
                        currentCopy = copyIndex,
                        totalCopies = settings.copies,
                        bytesTransferred = totalBytesSent
                    )
                    onPageProgress(pageIdx + 1, pageBitmaps.size, copyIndex, settings.copies, totalBytesSent)

                    val pageBytes = CanonBjRasterEncoder.encodePage(
                        bitmap = pageBitmaps[pageIdx],
                        settings = settings,
                        isCancelled = isCancelled,
                        emitChunk = { chunk -> bulkWrite(chunk) }
                    )

                    if (pageBytes < 0) {
                        bulkWrite(CanonBjRasterEncoder.buildJobEndEnvelope())
                        val reason = if (isCancelled()) "Print job cancelled." else "USB transfer interrupted during raster page ${pageIdx + 1}."
                        return@withContext Result.failure(IllegalStateException(reason))
                    }
                    appendLog(
                        LogLevel.TX,
                        "RASTER",
                        "Streamed page ${pageIdx + 1}/${pageBitmaps.size} (copy $copyIndex): $pageBytes raster bytes"
                    )
                }
            }

            if (!bulkWrite(CanonBjRasterEncoder.buildJobEndEnvelope())) {
                return@withContext Result.failure(
                    IllegalStateException("USB Bulk-OUT failed while sending IVEC EndJob.")
                )
            }

            // Read optional status reply from Bulk-IN if present
            bulkInEndpoint?.let { inEp ->
                val rx = ByteArray(1024)
                val rxLen = conn.bulkTransfer(inEp, rx, rx.size, 800)
                if (rxLen > 0) {
                    val reply = String(rx, 0, rxLen, Charsets.UTF_8).trim()
                    appendLog(LogLevel.RX, "IVEC", "Printer reply: $reply")
                }
            }

            val updatedInfo = refreshStatus() ?: currentInfo
            _connectionState.value = PrinterConnectionState.Connected(updatedInfo)
            appendLog(LogLevel.INFO, "CANON_JOB", "Completed USB stream ($totalBytesSent bytes transferred).")
            Result.success(totalBytesSent)
        } catch (t: Throwable) {
            val msg = t.message ?: "Unexpected USB communication error."
            appendLog(LogLevel.ERROR, "CANON_JOB", msg)
            _connectionState.value = PrinterConnectionState.Error(msg, currentInfo)
            Result.failure(t)
        }
    }

    private fun queryPrinterTelemetry(
        device: UsbDevice,
        connection: UsbDeviceConnection,
        intf: UsbInterface,
        outEp: UsbEndpoint,
        inEp: UsbEndpoint?
    ): UsbPrinterInfo {
        // 1. IEEE-1284 GET_DEVICE_ID
        val devIdBuf = ByteArray(512)
        val devIdRead = connection.controlTransfer(
            CanonProtocolSpec.REQ_TYPE_CLASS_IN,
            CanonProtocolSpec.REQ_GET_DEVICE_ID,
            0,
            intf.id,
            devIdBuf,
            devIdBuf.size,
            CanonProtocolSpec.USB_CONTROL_TIMEOUT_MS
        )
        val parsedId = if (devIdRead > 2) {
            CanonProtocolSpec.parseIeee1284DeviceId(devIdBuf, devIdRead)
        } else {
            null
        }
        if (parsedId != null) {
            appendLog(LogLevel.RX, "IEEE-1284", parsedId.raw)
        } else {
            appendLog(LogLevel.WARN, "IEEE-1284", "GET_DEVICE_ID returned $devIdRead bytes.")
        }

        // 2. USB Printer Class GET_PORT_STATUS
        val statusBuf = ByteArray(1)
        val statusRead = connection.controlTransfer(
            CanonProtocolSpec.REQ_TYPE_CLASS_IN,
            CanonProtocolSpec.REQ_GET_PORT_STATUS,
            0,
            intf.id,
            statusBuf,
            1,
            CanonProtocolSpec.USB_CONTROL_TIMEOUT_MS
        )
        val statusByte = if (statusRead == 1) statusBuf[0].toInt() and 0xFF else null
        var isPaperOut = statusByte != null && (statusByte and CanonProtocolSpec.STATUS_PAPER_EMPTY_MASK) != 0
        val isSelected = statusByte == null || (statusByte and CanonProtocolSpec.STATUS_SELECTED_MASK) != 0
        var isFault = statusByte != null && (statusByte and CanonProtocolSpec.STATUS_NO_FAULT_MASK) == 0

        if (statusByte != null) {
            appendLog(
                LogLevel.RX,
                "PORT_STATUS",
                "Byte=0x%02X (PaperEmpty=$isPaperOut, Selected=$isSelected, Fault=$isFault)".format(statusByte)
            )
        }

        // 3. Optional IVEC XML GetStatus over Bulk-OUT / Bulk-IN (if Canon IVEC supported)
        var inkWarning: String? = null
        var ivecRaw: String? = null
        if (inEp != null && (device.vendorId == CanonProtocolSpec.CANON_VENDOR_ID || parsedId?.commandSet?.contains("IVEC") == true)) {
            val query = CanonBjRasterEncoder.buildIvecStatusQuery()
            val tx = connection.bulkTransfer(outEp, query, query.size, 1500)
            if (tx > 0) {
                val rx = ByteArray(2048)
                val rxLen = connection.bulkTransfer(inEp, rx, rx.size, 1500)
                if (rxLen > 0) {
                    val xml = String(rx, 0, rxLen, Charsets.UTF_8)
                    ivecRaw = xml.trim()
                    appendLog(LogLevel.RX, "IVEC_STATUS", ivecRaw.take(240))
                    val parsedStatus = CanonProtocolSpec.parseIvecStatusXml(xml)
                    if (parsedStatus != null) {
                        inkWarning = parsedStatus.inkWarning
                        if (parsedStatus.paperOut) isPaperOut = true
                        if (parsedStatus.errorMessage != null) isFault = true
                    }
                }
            }
        }

        return UsbPrinterInfo(
            deviceName = device.deviceName,
            vendorId = device.vendorId,
            productId = device.productId,
            manufacturerName = device.manufacturerName ?: parsedId?.manufacturer,
            productName = device.productName ?: parsedId?.model,
            serialNumber = runCatching { device.serialNumber }.getOrNull(),
            interfaceId = intf.id,
            interfaceClass = intf.interfaceClass,
            interfaceSubclass = intf.interfaceSubclass,
            bulkOutEndpointAddress = outEp.address,
            bulkOutMaxPacketSize = outEp.maxPacketSize,
            bulkInEndpointAddress = inEp?.address,
            bulkInMaxPacketSize = inEp?.maxPacketSize ?: 0,
            ieee1284DeviceId = parsedId?.raw,
            parsedModel = parsedId?.model,
            parsedCommandSet = parsedId?.commandSet,
            portStatusByte = statusByte,
            isPaperOut = isPaperOut,
            isFault = isFault,
            isSelectedOnline = isSelected,
            inkWarning = inkWarning,
            lastDeviceResponse = ivecRaw
        )
    }

    private fun selectBestPrinterDevice(devices: List<UsbDevice>): UsbDevice? {
        // 1. Exact Canon MG2570S / MG2500 series (VID 0x04A9, PID 0x176D)
        devices.firstOrNull {
            it.vendorId == CanonProtocolSpec.CANON_VENDOR_ID &&
                it.productId == CanonProtocolSpec.MG2570S_PRODUCT_ID
        }?.let { return it }

        // 2. Any Canon printer exposing USB Printer Class
        devices.firstOrNull {
            it.vendorId == CanonProtocolSpec.CANON_VENDOR_ID && findPrinterInterface(it) != null
        }?.let { return it }

        // 3. Any USB Printer Class 7 device
        return devices.firstOrNull { findPrinterInterface(it) != null }
    }

    private fun findPrinterInterface(device: UsbDevice): UsbInterface? {
        for (i in 0 until device.interfaceCount) {
            val intf = device.getInterface(i)
            if (intf.interfaceClass == CanonProtocolSpec.USB_CLASS_PRINTER) {
                return intf
            }
        }
        return null
    }

    private fun disconnectInternal(clearLog: Boolean) {
        activeInterface?.let { intf ->
            runCatching { activeConnection?.releaseInterface(intf) }
        }
        runCatching { activeConnection?.close() }
        activeConnection = null
        activeInterface = null
        activeDevice = null
        bulkOutEndpoint = null
        bulkInEndpoint = null
        if (clearLog) {
            _protocolLogs.value = emptyList()
        }
        _connectionState.value = PrinterConnectionState.Disconnected
        refreshAttachedList()
    }

    private fun extractUsbDevice(intent: Intent): UsbDevice? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
        }
    }

    private fun appendLog(level: LogLevel, tag: String, message: String) {
        val entry = ProtocolLogEntry(level = level, tag = tag, message = message)
        _protocolLogs.value = (_protocolLogs.value + entry).takeLast(120)
    }

    fun clearLogs() {
        _protocolLogs.value = emptyList()
    }
}
