package com.example.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.hardware.usb.UsbDevice
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppDatabase
import com.example.data.PrintHistoryEntity
import com.example.data.PrintNotificationHelper
import com.example.data.PrintQueueEntity
import com.example.data.PrintRepository
import com.example.data.QueueJobStatus
import com.example.data.SettingsDataStore
import com.example.model.ColorMode
import com.example.model.DocumentKind
import com.example.model.LoadedPrintDocument
import com.example.model.MarginPreset
import com.example.model.PageRangeMode
import com.example.model.PageScaling
import com.example.model.PaperSize
import com.example.model.PrintOrientation
import com.example.model.PrintQuality
import com.example.model.PrintSettings
import com.example.model.PrinterConnectionState
import com.example.model.ProtocolLogEntry
import com.example.printing.DocumentConverter
import com.example.printing.PageRangeParser
import com.example.printing.PdfRenderEngine
import com.example.printing.PhotoPrintProcessor
import com.example.usb.CanonBjRasterEncoder
import com.example.usb.CanonUsbPrinterManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

data class DocumentWorkspaceState(
    val loadedDoc: LoadedPrintDocument? = null,
    val currentPage: Int = 0,
    val zoomScale: Float = 1f,
    val previewBitmap: Bitmap? = null,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val pageRangeError: String? = null
)

data class PhotoWorkspaceState(
    val photoUri: Uri? = null,
    val photoName: String? = null,
    val fileSizeBytes: Long = 0L,
    val rawBitmap: Bitmap? = null,
    val paperPreviewBitmap: Bitmap? = null,
    val isLoading: Boolean = false,
    val errorMessage: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val usbManager = CanonUsbPrinterManager(appContext)
    private val pdfEngine = PdfRenderEngine(appContext)
    private val photoProcessor = PhotoPrintProcessor(appContext)
    private val docConverter = DocumentConverter(appContext)
    private val settingsStore = SettingsDataStore(appContext)
    private val notificationHelper = PrintNotificationHelper(appContext)
    private val repository = PrintRepository(AppDatabase.getInstance(appContext).printDao())

    val connectionState: StateFlow<PrinterConnectionState> = usbManager.connectionState
    val attachedDevices: StateFlow<List<UsbDevice>> = usbManager.attachedDevices
    val protocolLogs: StateFlow<List<ProtocolLogEntry>> = usbManager.protocolLogs
    val hasUsbHostSupport: Boolean get() = usbManager.hasUsbHostSupport

    val historyItems: StateFlow<List<PrintHistoryEntity>> = repository.history
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val queueItems: StateFlow<List<PrintQueueEntity>> = repository.queue
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _printSettings = MutableStateFlow(PrintSettings())
    val printSettings: StateFlow<PrintSettings> = _printSettings.asStateFlow()

    private val _pdfState = MutableStateFlow(DocumentWorkspaceState())
    val pdfState: StateFlow<DocumentWorkspaceState> = _pdfState.asStateFlow()

    private val _docState = MutableStateFlow(DocumentWorkspaceState())
    val docState: StateFlow<DocumentWorkspaceState> = _docState.asStateFlow()

    private val _photoState = MutableStateFlow(PhotoWorkspaceState())
    val photoState: StateFlow<PhotoWorkspaceState> = _photoState.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private var activeCancelFlag = AtomicBoolean(false)
    private var activePrintJob: Job? = null
    private var lastAlertedWarning: String? = null

    init {
        usbManager.register()
        viewModelScope.launch {
            val saved = settingsStore.settingsFlow.first()
            _printSettings.value = saved
        }
        viewModelScope.launch {
            connectionState.collect { state ->
                if (state is PrinterConnectionState.Connected) {
                    val info = state.info
                    val warningKey = buildString {
                        if (info.isPaperOut) append("PAPER_OUT;")
                        if (info.inkWarning != null) append(info.inkWarning)
                    }
                    if (warningKey.isNotEmpty() && warningKey != lastAlertedWarning) {
                        lastAlertedWarning = warningKey
                        val msg = listOfNotNull(
                            if (info.isPaperOut) "Paper tray empty or not feeding." else null,
                            info.inkWarning
                        ).joinToString(" ")
                        notificationHelper.postPrinterWarning("Canon MG2570S Warning", msg)
                    }
                } else if (state is PrinterConnectionState.Error) {
                    notificationHelper.postJobNotification(
                        "Canon MG2570S Error",
                        state.message,
                        isError = true
                    )
                }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        usbManager.unregister()
    }

    // --- USB Printer Controls ---

    fun connectUsbPrinter() {
        usbManager.connect()
    }

    fun reconnectUsbPrinter() {
        usbManager.reconnect()
    }

    fun disconnectUsbPrinter() {
        usbManager.disconnect()
    }

    fun requestDevicePermission(device: UsbDevice) {
        usbManager.openSpecificDevice(device)
    }

    fun refreshUsbStatus() {
        viewModelScope.launch {
            val info = usbManager.refreshStatus()
            _statusBanner.value = if (info != null) {
                "Refreshed Canon MG2570S USB Port Status."
            } else {
                "No USB printer connected."
            }
        }
    }

    fun sendSoftReset() {
        viewModelScope.launch {
            val ok = usbManager.softReset()
            _statusBanner.value = if (ok) {
                "USB Printer Soft Reset sent."
            } else {
                "Soft Reset failed or printer disconnected."
            }
        }
    }

    fun clearProtocolLogs() {
        usbManager.clearLogs()
    }

    fun dismissBanner() {
        _statusBanner.value = null
    }

    // --- Settings Updates ---

    fun updateSettings(persistDefaults: Boolean = false, transform: (PrintSettings) -> PrintSettings) {
        val updated = transform(_printSettings.value)
        _printSettings.value = updated
        if (persistDefaults) {
            viewModelScope.launch { settingsStore.saveSettings(updated) }
        }
        // Refresh previews impacted by color/paper/margin/photo geometry
        refreshPdfPreviewColor()
        refreshDocPreviewColor()
        refreshPhotoPreview()
    }

    fun saveCurrentAsDefaults() {
        viewModelScope.launch {
            settingsStore.saveSettings(_printSettings.value)
            _statusBanner.value = "Default print settings saved offline."
        }
    }

    // --- PDF Loading & Viewer ---

    fun loadPdf(uri: Uri) {
        viewModelScope.launch {
            val (name, size) = queryFileMeta(uri, "document.pdf")
            _pdfState.value = DocumentWorkspaceState(isLoading = true)
            val res = pdfEngine.cachePdfAndInspect(uri)
            res.onSuccess { (path, pageCount) ->
                val loaded = LoadedPrintDocument(
                    sourceUri = uri,
                    displayName = name,
                    mimeType = "application/pdf",
                    kind = DocumentKind.PDF,
                    pageCount = pageCount,
                    fileSizeBytes = size,
                    printablePdfPath = path
                )
                _pdfState.value = DocumentWorkspaceState(
                    loadedDoc = loaded,
                    currentPage = 0,
                    zoomScale = 1f,
                    isLoading = false
                )
                renderPageForWorkspace(isPdfWorkspace = true, pageIndex = 0)
            }.onFailure { err ->
                _pdfState.value = DocumentWorkspaceState(
                    isLoading = false,
                    errorMessage = err.message ?: "Failed to open PDF file."
                )
            }
        }
    }

    fun setPdfPage(newPage: Int) {
        val doc = _pdfState.value.loadedDoc ?: return
        val clamped = newPage.coerceIn(0, (doc.pageCount - 1).coerceAtLeast(0))
        _pdfState.value = _pdfState.value.copy(currentPage = clamped)
        renderPageForWorkspace(isPdfWorkspace = true, pageIndex = clamped)
    }

    fun adjustPdfZoom(zoom: Float) {
        _pdfState.value = _pdfState.value.copy(zoomScale = zoom.coerceIn(0.6f, 3.0f))
    }

    // --- Document (TXT / DOCX / XLSX / DOC / XLS) Loading & Conversion ---

    fun loadOfficeOrTextDocument(uri: Uri) {
        viewModelScope.launch {
            val (name, size) = queryFileMeta(uri, "document.txt")
            val mime = appContext.contentResolver.getType(uri).orEmpty()
            _docState.value = DocumentWorkspaceState(isLoading = true)
            val res = docConverter.convertToPrintablePdf(uri, name, mime, _printSettings.value)
            res.onSuccess { converted ->
                val loaded = LoadedPrintDocument(
                    sourceUri = uri,
                    displayName = name,
                    mimeType = mime,
                    kind = converted.kind,
                    pageCount = converted.pageCount,
                    fileSizeBytes = size,
                    printablePdfPath = converted.pdfFilePath,
                    conversionNote = converted.note
                )
                _docState.value = DocumentWorkspaceState(
                    loadedDoc = loaded,
                    currentPage = 0,
                    zoomScale = 1f,
                    isLoading = false
                )
                renderPageForWorkspace(isPdfWorkspace = false, pageIndex = 0)
            }.onFailure { err ->
                _docState.value = DocumentWorkspaceState(
                    isLoading = false,
                    errorMessage = err.message ?: "Failed to convert document to printable PDF."
                )
            }
        }
    }

    fun setDocPage(newPage: Int) {
        val doc = _docState.value.loadedDoc ?: return
        val clamped = newPage.coerceIn(0, (doc.pageCount - 1).coerceAtLeast(0))
        _docState.value = _docState.value.copy(currentPage = clamped)
        renderPageForWorkspace(isPdfWorkspace = false, pageIndex = clamped)
    }

    private fun refreshPdfPreviewColor() {
        val s = _pdfState.value
        if (s.loadedDoc != null) {
            renderPageForWorkspace(isPdfWorkspace = true, pageIndex = s.currentPage)
        }
    }

    private fun refreshDocPreviewColor() {
        val s = _docState.value
        if (s.loadedDoc != null) {
            renderPageForWorkspace(isPdfWorkspace = false, pageIndex = s.currentPage)
        }
    }

    private fun renderPageForWorkspace(isPdfWorkspace: Boolean, pageIndex: Int) {
        val targetFlow = if (isPdfWorkspace) _pdfState else _docState
        val path = targetFlow.value.loadedDoc?.printablePdfPath ?: return
        viewModelScope.launch {
            val grayscale = _printSettings.value.colorMode == ColorMode.GRAYSCALE
            val bmpRes = pdfEngine.renderPreviewPage(path, pageIndex, maxWidthPx = 1080, grayscale = grayscale)
            bmpRes.onSuccess { bmp ->
                targetFlow.value = targetFlow.value.copy(previewBitmap = bmp, errorMessage = null)
            }.onFailure { err ->
                targetFlow.value = targetFlow.value.copy(errorMessage = err.message)
            }
        }
    }

    // --- Photo Loading & Canvas Preview ---

    fun loadPhoto(uri: Uri) {
        viewModelScope.launch {
            val (name, size) = queryFileMeta(uri, "photo.jpg")
            _photoState.value = PhotoWorkspaceState(
                photoUri = uri,
                photoName = name,
                fileSizeBytes = size,
                isLoading = true
            )
            val res = photoProcessor.loadPhotoBitmap(uri)
            res.onSuccess { bmp ->
                _photoState.value = _photoState.value.copy(
                    rawBitmap = bmp,
                    isLoading = false,
                    errorMessage = null
                )
                refreshPhotoPreview()
            }.onFailure { err ->
                _photoState.value = _photoState.value.copy(
                    isLoading = false,
                    errorMessage = err.message ?: "Could not load selected photo."
                )
            }
        }
    }

    fun selectPhotoPreset(paperSize: PaperSize) {
        updateSettings {
            it.copy(
                paperSize = paperSize,
                marginPreset = if (paperSize == PaperSize.PHOTO_4X6) MarginPreset.BORDERLESS_PHOTO else it.marginPreset,
                customMarginMm = if (paperSize == PaperSize.PHOTO_4X6) 2f else it.customMarginMm
            )
        }
    }

    private fun refreshPhotoPreview() {
        val raw = _photoState.value.rawBitmap ?: return
        val settings = _printSettings.value
        viewModelScope.launch(Dispatchers.Default) {
            val preview = photoProcessor.renderPhotoOnPaper(raw, settings, dpi = 120)
            _photoState.value = _photoState.value.copy(paperPreviewBitmap = preview)
        }
    }

    // --- Printing & Queue Execution ---

    fun printLoadedPdf(isFromDocumentTab: Boolean, enqueueOnly: Boolean = false) {
        val stateFlow = if (isFromDocumentTab) _docState else _pdfState
        val doc = stateFlow.value.loadedDoc ?: return
        val settings = _printSettings.value

        when (val range = PageRangeParser.resolvePages(doc.pageCount, settings.pageRangeMode, settings.pageRangeText)) {
            is PageRangeParser.ParseResult.Invalid -> {
                stateFlow.value = stateFlow.value.copy(pageRangeError = range.reason)
                _statusBanner.value = range.reason
                return
            }
            is PageRangeParser.ParseResult.Valid -> {
                stateFlow.value = stateFlow.value.copy(pageRangeError = null)
                viewModelScope.launch {
                    val jobId = repository.enqueueJob(
                        PrintQueueEntity(
                            documentName = doc.displayName,
                            documentKind = doc.kind.label,
                            sourceUriString = doc.sourceUri.toString(),
                            cachedFilePath = doc.printablePdfPath,
                            paperSizeName = settings.paperSize.name,
                            orientationName = settings.orientation.name,
                            colorModeName = settings.colorMode.name,
                            qualityName = settings.quality.name,
                            scalingName = settings.scaling.name,
                            customMarginMm = settings.customMarginMm,
                            copies = settings.copies,
                            pageRangeModeName = settings.pageRangeMode.name,
                            pageRangeText = settings.pageRangeText,
                            photoScale = 1f,
                            photoOffsetX = 0f,
                            photoOffsetY = 0f
                        )
                    )
                    if (enqueueOnly) {
                        _statusBanner.value = "Added '${doc.displayName}' to Print Queue."
                    } else {
                        executeQueueJob(jobId)
                    }
                }
            }
        }
    }

    fun printLoadedPhoto(enqueueOnly: Boolean = false) {
        val photo = _photoState.value
        val uri = photo.photoUri ?: return
        val name = photo.photoName ?: "Photo"
        val settings = _printSettings.value

        viewModelScope.launch {
            val jobId = repository.enqueueJob(
                PrintQueueEntity(
                    documentName = name,
                    documentKind = DocumentKind.IMAGE.label,
                    sourceUriString = uri.toString(),
                    cachedFilePath = null,
                    paperSizeName = settings.paperSize.name,
                    orientationName = settings.orientation.name,
                    colorModeName = settings.colorMode.name,
                    qualityName = settings.quality.name,
                    scalingName = settings.scaling.name,
                    customMarginMm = settings.customMarginMm,
                    copies = settings.copies,
                    pageRangeModeName = PageRangeMode.ALL_PAGES.name,
                    pageRangeText = "1",
                    photoScale = settings.photoScale,
                    photoOffsetX = settings.photoOffsetXFraction,
                    photoOffsetY = settings.photoOffsetYFraction
                )
            )
            if (enqueueOnly) {
                _statusBanner.value = "Added '$name' to Print Queue."
            } else {
                executeQueueJob(jobId)
            }
        }
    }

    fun retryQueueJob(jobId: Long) {
        executeQueueJob(jobId)
    }

    fun cancelActiveOrQueuedJob(jobId: Long) {
        activeCancelFlag.set(true)
        viewModelScope.launch {
            repository.updateQueueStatus(jobId, QueueJobStatus.CANCELLED, 0, "Cancelled by user.")
            _statusBanner.value = "Print job cancelled."
        }
    }

    fun deleteQueueJob(jobId: Long) {
        viewModelScope.launch { repository.deleteQueueJob(jobId) }
    }

    fun clearCompletedQueueJobs() {
        viewModelScope.launch { repository.clearFinishedQueueJobs() }
    }

    fun deleteHistoryItem(id: Long) {
        viewModelScope.launch { repository.deleteHistoryItem(id) }
    }

    fun clearHistory() {
        viewModelScope.launch { repository.clearHistory() }
    }

    fun reprintFromHistory(entry: PrintHistoryEntity) {
        viewModelScope.launch {
            val settings = _printSettings.value
            val jobId = repository.enqueueJob(
                PrintQueueEntity(
                    documentName = entry.documentName,
                    documentKind = entry.documentKind,
                    sourceUriString = entry.sourceUriString,
                    cachedFilePath = entry.cachedFilePath,
                    paperSizeName = settings.paperSize.name,
                    orientationName = settings.orientation.name,
                    colorModeName = settings.colorMode.name,
                    qualityName = settings.quality.name,
                    scalingName = settings.scaling.name,
                    customMarginMm = settings.customMarginMm,
                    copies = entry.copies.coerceIn(1, 99),
                    pageRangeModeName = PageRangeMode.ALL_PAGES.name,
                    pageRangeText = "1",
                    photoScale = 1f,
                    photoOffsetX = 0f,
                    photoOffsetY = 0f
                )
            )
            executeQueueJob(jobId)
        }
    }

    fun describeCurrentCanonPacketFraming(): String {
        val pageCount = _pdfState.value.loadedDoc?.pageCount
            ?: _docState.value.loadedDoc?.pageCount
            ?: 1
        return CanonBjRasterEncoder.describePacketFraming(_printSettings.value, pageCount)
    }

    private fun executeQueueJob(jobId: Long): Job {
        activePrintJob?.cancel()
        val cancelFlag = AtomicBoolean(false)
        activeCancelFlag = cancelFlag

        val job = viewModelScope.launch {
            val queueItem = repository.getQueueJob(jobId) ?: return@launch
            val jobSettings = PrintSettings(
                paperSize = runCatching { PaperSize.valueOf(queueItem.paperSizeName) }.getOrDefault(PaperSize.A4),
                orientation = runCatching { PrintOrientation.valueOf(queueItem.orientationName) }.getOrDefault(PrintOrientation.PORTRAIT),
                colorMode = runCatching { ColorMode.valueOf(queueItem.colorModeName) }.getOrDefault(ColorMode.COLOR),
                quality = runCatching { PrintQuality.valueOf(queueItem.qualityName) }.getOrDefault(PrintQuality.STANDARD),
                scaling = runCatching { PageScaling.valueOf(queueItem.scalingName) }.getOrDefault(PageScaling.FIT_TO_PAGE),
                customMarginMm = queueItem.customMarginMm,
                copies = queueItem.copies,
                pageRangeMode = runCatching { PageRangeMode.valueOf(queueItem.pageRangeModeName) }.getOrDefault(PageRangeMode.ALL_PAGES),
                pageRangeText = queueItem.pageRangeText,
                photoScale = queueItem.photoScale,
                photoOffsetXFraction = queueItem.photoOffsetX,
                photoOffsetYFraction = queueItem.photoOffsetY
            )

            repository.updateQueueStatus(jobId, QueueJobStatus.PRINTING, 5, null)

            val bitmapsResult = renderJobBitmaps(queueItem, jobSettings)
            val bitmaps = bitmapsResult.getOrElse { err ->
                val msg = err.message ?: "Failed to prepare printable pages."
                repository.updateQueueStatus(jobId, QueueJobStatus.FAILED, 0, msg)
                recordHistory(queueItem, jobSettings, 0, 0L, "Failed", msg)
                _statusBanner.value = msg
                notificationHelper.postJobNotification("Print Failed", msg, isError = true)
                return@launch
            }

            try {
                val sendRes = usbManager.sendPrintJob(
                    jobTitle = queueItem.documentName,
                    pageBitmaps = bitmaps,
                    settings = jobSettings,
                    isCancelled = { cancelFlag.get() },
                    onPageProgress = { page, total, copy, totalCopies, _ ->
                        val pct = (((copy - 1) * total + page) * 90 / (total * totalCopies).coerceAtLeast(1)) + 8
                        viewModelScope.launch {
                            repository.updateQueueStatus(jobId, QueueJobStatus.PRINTING, pct.coerceIn(5, 99), null)
                        }
                    }
                )

                sendRes.onSuccess { bytesSent ->
                    repository.updateQueueStatus(jobId, QueueJobStatus.COMPLETED, 100, null)
                    recordHistory(
                        queueItem,
                        jobSettings,
                        bitmaps.size,
                        bytesSent,
                        "USB Stream Sent (Verify Physical Output)",
                        null
                    )
                    val msg = "Streamed ${bitmaps.size} page(s) (${bytesSent / 1024} KB) over USB to Canon MG2570S. Check physical output."
                    _statusBanner.value = msg
                    notificationHelper.postJobNotification("USB Print Stream Sent", msg)
                }.onFailure { err ->
                    val cancelled = cancelFlag.get()
                    val status = if (cancelled) QueueJobStatus.CANCELLED else QueueJobStatus.FAILED
                    val msg = err.message ?: "USB transmission failed."
                    repository.updateQueueStatus(jobId, status, 0, msg)
                    recordHistory(
                        queueItem,
                        jobSettings,
                        bitmaps.size,
                        0L,
                        if (cancelled) "Cancelled" else "Error",
                        msg
                    )
                    _statusBanner.value = msg
                    if (!cancelled) {
                        notificationHelper.postJobNotification("USB Print Error", msg, isError = true)
                    }
                }
            } finally {
                withContext(Dispatchers.Default) {
                    bitmaps.forEach { if (!it.isRecycled) it.recycle() }
                }
            }
        }
        activePrintJob = job
        return job
    }

    private suspend fun renderJobBitmaps(
        queueItem: PrintQueueEntity,
        settings: PrintSettings
    ): Result<List<Bitmap>> = runCatching {
        if (queueItem.documentKind == DocumentKind.IMAGE.label) {
            val uri = Uri.parse(queueItem.sourceUriString)
            val raw = photoProcessor.loadPhotoBitmap(uri).getOrThrow()
            val paperBmp = photoProcessor.renderPhotoOnPaper(raw, settings, dpi = 300)
            if (paperBmp !== raw && !raw.isRecycled) raw.recycle()
            listOf(paperBmp)
        } else {
            val pdfPath = queueItem.cachedFilePath?.takeIf { File(it).exists() }
                ?: pdfEngine.cachePdfAndInspect(Uri.parse(queueItem.sourceUriString)).getOrThrow().first
            val totalPages = pdfEngine.getPageCount(pdfPath)
            val indices = when (val parsed = PageRangeParser.resolvePages(totalPages, settings.pageRangeMode, settings.pageRangeText)) {
                is PageRangeParser.ParseResult.Valid -> parsed.zeroBasedIndices
                is PageRangeParser.ParseResult.Invalid -> error(parsed.reason)
            }
            indices.map { idx ->
                pdfEngine.renderPrintablePage(pdfPath, idx, settings).getOrThrow()
            }
        }
    }

    private suspend fun recordHistory(
        job: PrintQueueEntity,
        settings: PrintSettings,
        pageCount: Int,
        bytes: Long,
        statusLabel: String,
        errorMsg: String?
    ) {
        repository.recordHistory(
            PrintHistoryEntity(
                documentName = job.documentName,
                documentKind = job.documentKind,
                sourceUriString = job.sourceUriString,
                cachedFilePath = job.cachedFilePath,
                paperSize = settings.paperSize.name,
                colorMode = settings.colorMode.displayName,
                copies = settings.copies,
                pageRangeLabel = if (settings.pageRangeMode == PageRangeMode.ALL_PAGES) "All" else settings.pageRangeText,
                pageCount = pageCount,
                bytesTransferred = bytes,
                statusLabel = statusLabel,
                errorMessage = errorMsg
            )
        )
    }

    private fun queryFileMeta(uri: Uri, fallbackName: String): Pair<String, Long> {
        var name = fallbackName
        var size = 0L
        runCatching {
            appContext.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) name = cursor.getString(nameIdx) ?: fallbackName
                    if (sizeIdx >= 0) size = cursor.getLong(sizeIdx)
                }
            }
        }
        return name to size
    }
}
