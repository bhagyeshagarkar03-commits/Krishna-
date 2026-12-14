package com.example.model

import android.net.Uri
import java.util.UUID

enum class PaperSize(
    val displayName: String,
    val widthMm: Float,
    val heightMm: Float,
    val canonPaperCode: Byte
) {
    A4("A4 (210 × 297 mm)", 210f, 297f, 0x03),
    A5("A5 (148 × 210 mm)", 148f, 210f, 0x02),
    LETTER("Letter (8.5 × 11 in)", 215.9f, 279.4f, 0x01),
    LEGAL("Legal (8.5 × 14 in)", 215.9f, 355.6f, 0x05),
    PHOTO_4X6("4×6 Photo (102 × 152 mm)", 101.6f, 152.4f, 0x0E);

    fun widthPoints(orientation: PrintOrientation): Int {
        val mm = if (orientation == PrintOrientation.PORTRAIT) widthMm else heightMm
        return (mm * 72f / 25.4f).toInt().coerceAtLeast(100)
    }

    fun heightPoints(orientation: PrintOrientation): Int {
        val mm = if (orientation == PrintOrientation.PORTRAIT) heightMm else widthMm
        return (mm * 72f / 25.4f).toInt().coerceAtLeast(100)
    }

    fun targetPixels(dpi: Int, orientation: PrintOrientation): Pair<Int, Int> {
        val wMm = if (orientation == PrintOrientation.PORTRAIT) widthMm else heightMm
        val hMm = if (orientation == PrintOrientation.PORTRAIT) heightMm else widthMm
        val wPx = (wMm / 25.4f * dpi).toInt().coerceAtLeast(100)
        val hPx = (hMm / 25.4f * dpi).toInt().coerceAtLeast(100)
        return wPx to hPx
    }
}

enum class PrintOrientation(val displayName: String) {
    PORTRAIT("Portrait"),
    LANDSCAPE("Landscape")
}

enum class ColorMode(val displayName: String) {
    COLOR("Colour (CMYK)"),
    GRAYSCALE("Black & White")
}

enum class PrintQuality(
    val displayName: String,
    val dpi: Int,
    val qualityCode: Byte
) {
    DRAFT("Draft (300 DPI)", 300, 0x01),
    STANDARD("Standard (600 DPI)", 600, 0x02),
    HIGH("High Quality (600 DPI Fine)", 600, 0x03)
}

enum class PageScaling(val displayName: String) {
    FIT_TO_PAGE("Fit to Page"),
    ACTUAL_SIZE("Actual Size (100%)"),
    FILL_PAGE("Fill Page")
}

enum class MarginPreset(val displayName: String, val marginMm: Float) {
    STANDARD("Standard (10 mm)", 10f),
    NARROW("Narrow (5 mm)", 5f),
    WIDE("Wide (20 mm)", 20f),
    BORDERLESS_PHOTO("Minimal (2 mm)", 2f)
}

enum class PageRangeMode(val displayName: String) {
    ALL_PAGES("All Pages"),
    SELECTED_RANGE("Selected Pages")
}

data class PrintSettings(
    val paperSize: PaperSize = PaperSize.A4,
    val orientation: PrintOrientation = PrintOrientation.PORTRAIT,
    val colorMode: ColorMode = ColorMode.COLOR,
    val quality: PrintQuality = PrintQuality.STANDARD,
    val scaling: PageScaling = PageScaling.FIT_TO_PAGE,
    val marginPreset: MarginPreset = MarginPreset.STANDARD,
    val customMarginMm: Float = 10f,
    val copies: Int = 1,
    val pageRangeMode: PageRangeMode = PageRangeMode.ALL_PAGES,
    val pageRangeText: String = "1",
    val photoScale: Float = 1.0f,
    val photoOffsetXFraction: Float = 0f,
    val photoOffsetYFraction: Float = 0f
)

enum class DocumentKind(val label: String) {
    PDF("PDF Document"),
    IMAGE("Photo"),
    TEXT("Text File"),
    WORD_DOCX("Word Document"),
    EXCEL_XLSX("Excel Spreadsheet"),
    LEGACY_OFFICE("Office Document")
}

data class LoadedPrintDocument(
    val id: String = UUID.randomUUID().toString(),
    val sourceUri: Uri,
    val displayName: String,
    val mimeType: String,
    val kind: DocumentKind,
    val pageCount: Int,
    val fileSizeBytes: Long,
    val printablePdfPath: String? = null,
    val conversionNote: String? = null
)

data class UsbPrinterInfo(
    val deviceName: String,
    val vendorId: Int,
    val productId: Int,
    val manufacturerName: String?,
    val productName: String?,
    val serialNumber: String?,
    val interfaceId: Int,
    val interfaceClass: Int,
    val interfaceSubclass: Int,
    val bulkOutEndpointAddress: Int?,
    val bulkOutMaxPacketSize: Int,
    val bulkInEndpointAddress: Int?,
    val bulkInMaxPacketSize: Int,
    val ieee1284DeviceId: String?,
    val parsedModel: String?,
    val parsedCommandSet: String?,
    val portStatusByte: Int?,
    val isPaperOut: Boolean,
    val isFault: Boolean,
    val isSelectedOnline: Boolean,
    val inkWarning: String?,
    val lastDeviceResponse: String?
) {
    val vendorHex: String get() = "0x%04X".format(vendorId)
    val productHex: String get() = "0x%04X".format(productId)
    val isCanonVendor: Boolean get() = vendorId == 0x04A9
    val isExactMg2570s: Boolean get() = vendorId == 0x04A9 && productId == 0x176D
}

sealed interface PrinterConnectionState {
    data object Disconnected : PrinterConnectionState
    data class AwaitingPermission(
        val deviceName: String,
        val vendorId: Int,
        val productId: Int,
        val displayModel: String
    ) : PrinterConnectionState

    data class Connected(val info: UsbPrinterInfo) : PrinterConnectionState
    data class Printing(
        val info: UsbPrinterInfo,
        val jobTitle: String,
        val currentPage: Int,
        val totalPages: Int,
        val currentCopy: Int,
        val totalCopies: Int,
        val bytesTransferred: Long
    ) : PrinterConnectionState

    data class Error(
        val message: String,
        val info: UsbPrinterInfo? = null
    ) : PrinterConnectionState
}

data class ProtocolLogEntry(
    val timestampMs: Long = System.currentTimeMillis(),
    val level: LogLevel,
    val tag: String,
    val message: String
)

enum class LogLevel { INFO, TX, RX, WARN, ERROR }
