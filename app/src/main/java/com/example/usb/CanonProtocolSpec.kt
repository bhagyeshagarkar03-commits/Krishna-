package com.example.usb

/**
 * Hardware and protocol specification constants for Canon PIXMA MG2570S (MG2500 series).
 *
 * IMPORTANT ENGINEERING NOTE:
 * Canon PIXMA MG2570S is a host-based GDI/BJ raster inkjet printer (VID 0x04A9, PID 0x176D).
 * It does NOT understand ESC/POS, PCL5/6, PostScript, or raw PDF/JPEG payloads over USB bulk endpoints.
 * Instead, it advertises IEEE-1284 command sets such as:
 *   CMD:BJL,BJRaster3,BSCCe,IVEC,IVECPLI;
 * and expects Canon BJL control headers + IVEC XML mode-shift envelopes + Canon BJ Raster (`ESC [K`,
 * `ESC (`, PackBits `ESC ( F`) bitmap streams matching its thermal printhead nozzle geometry.
 *
 * Because Canon does not publish proprietary MG2570S raster nozzle tables officially for Android,
 * this module implements the open-source documented BJL + IVEC + BJ Raster PackBits framing
 * derived from Gutenprint (`print-canon`) research. Physical printer verification over USB OTG
 * is required to validate output on specific firmware revisions.
 */
object CanonProtocolSpec {
    const val CANON_VENDOR_ID = 0x04A9 // 1193
    const val MG2570S_PRODUCT_ID = 0x176D // 5997 (PIXMA MG2500 / MG2570S series)

    // USB Printer Class (bInterfaceClass = 7, bInterfaceSubClass = 1)
    const val USB_CLASS_PRINTER = 7
    const val USB_SUBCLASS_PRINTER = 1

    // USB Printer Class Control Transfer Requests (bmRequestType = 0xA1 Device-to-Host / 0x21 Host-to-Device)
    const val REQ_TYPE_CLASS_IN = 0xA1
    const val REQ_TYPE_CLASS_OUT = 0x21
    const val REQ_GET_DEVICE_ID = 0x00
    const val REQ_GET_PORT_STATUS = 0x01
    const val REQ_SOFT_RESET = 0x02

    // IEEE 1284 Port Status Byte masks
    const val STATUS_PAPER_EMPTY_MASK = 0x20 // Bit 5: 1 = Paper Empty
    const val STATUS_SELECTED_MASK = 0x10    // Bit 4: 1 = Selected / Online
    const val STATUS_NO_FAULT_MASK = 0x08    // Bit 3: 1 = No Error, 0 = Fault

    const val USB_CONTROL_TIMEOUT_MS = 3000
    const val USB_BULK_TIMEOUT_MS = 10000
    const val BULK_CHUNK_SIZE = 16384

    data class ParsedDeviceId(
        val raw: String,
        val manufacturer: String?,
        val model: String?,
        val commandSet: String?,
        val description: String?
    )

    fun parseIeee1284DeviceId(buffer: ByteArray, bytesRead: Int): ParsedDeviceId? {
        if (bytesRead <= 2) return null
        val declaredLen = ((buffer[0].toInt() and 0xFF) shl 8) or (buffer[1].toInt() and 0xFF)
        val actualEnd = minOf(bytesRead, declaredLen.coerceAtLeast(2))
        val raw = String(buffer, 2, (actualEnd - 2).coerceAtLeast(0), Charsets.US_ASCII).trim('\u0000', ' ')
        if (raw.isEmpty()) return null

        val fields = mutableMapOf<String, String>()
        raw.split(';').forEach { segment ->
            val idx = segment.indexOf(':')
            if (idx > 0) {
                val key = segment.substring(0, idx).trim().uppercase()
                val value = segment.substring(idx + 1).trim()
                fields[key] = value
            }
        }
        return ParsedDeviceId(
            raw = raw,
            manufacturer = fields["MFG"] ?: fields["MANUFACTURER"],
            model = fields["MDL"] ?: fields["MODEL"],
            commandSet = fields["CMD"] ?: fields["COMMAND SET"],
            description = fields["DES"] ?: fields["DESCRIPTION"]
        )
    }

    data class ParsedIvecStatus(
        val rawXml: String,
        val inkWarning: String?,
        val paperOut: Boolean,
        val errorMessage: String?
    )

    fun parseIvecStatusXml(raw: String): ParsedIvecStatus? {
        if (raw.isBlank()) return null
        val lower = raw.lowercase()
        val inkWarning = when {
            "ink_low" in lower || "low" in lower && "ink" in lower ->
                "Low ink reported by Canon cartridge sensor (PG-745 / CL-746)."
            "ink_empty" in lower || "no_ink" in lower || "empty" in lower && "ink" in lower ->
                "Ink cartridge empty or depleted — check PG-745 (Black) / CL-746 (Color)."
            else -> null
        }
        val paperOut = "paper_empty" in lower || "no_paper" in lower || "out_of_paper" in lower
        val errorMsg = when {
            "cover_open" in lower -> "Printer cover is open."
            "paper_jam" in lower -> "Paper jam detected inside printer."
            "support_code" in lower -> "Printer reported a Canon service/support condition."
            else -> null
        }
        return ParsedIvecStatus(
            rawXml = raw.trim(),
            inkWarning = inkWarning,
            paperOut = paperOut,
            errorMessage = errorMsg
        )
    }
}
