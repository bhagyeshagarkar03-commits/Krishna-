package com.example.printing

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.example.model.ColorMode
import com.example.model.PageScaling
import com.example.model.PrintSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

class PdfRenderEngine(private val context: Context) {

    private val renderMutex = Mutex()

    /**
     * Copies a PDF Uri into a secure internal cache file so [PdfRenderer] has seekable access
     * regardless of ContentProvider restrictions, and returns (cachedFilePath, pageCount).
     */
    suspend fun cachePdfAndInspect(uri: Uri): Result<Pair<String, Int>> = withContext(Dispatchers.IO) {
        runCatching {
            val cacheDir = File(context.cacheDir, "pdf_work").apply { mkdirs() }
            val destFile = File(cacheDir, "pdf_${UUID.randomUUID()}.pdf")
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output)
                }
            } ?: error("Unable to open PDF stream from selected file.")

            val count = getPageCount(destFile.absolutePath)
            if (count <= 0) {
                destFile.delete()
                error("Selected PDF contains 0 pages or cannot be rendered.")
            }
            destFile.absolutePath to count
        }
    }

    suspend fun getPageCount(filePath: String): Int = withContext(Dispatchers.IO) {
        renderMutex.withLock {
            val file = File(filePath)
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    renderer.pageCount
                }
            }
        }
    }

    /**
     * Renders a crisp preview bitmap of a single PDF page with optional grayscale simulation.
     */
    suspend fun renderPreviewPage(
        filePath: String,
        pageIndex: Int,
        maxWidthPx: Int = 1080,
        grayscale: Boolean = false
    ): Result<Bitmap> = withContext(Dispatchers.IO) {
        renderMutex.withLock {
            runCatching {
                val file = File(filePath)
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        require(pageIndex in 0 until renderer.pageCount) {
                            "Page index $pageIndex out of bounds (${renderer.pageCount})"
                        }
                        renderer.openPage(pageIndex).use { page ->
                            val aspect = page.height.toFloat() / page.width.coerceAtLeast(1).toFloat()
                            val targetW = maxWidthPx.coerceIn(240, 1800)
                            val targetH = (targetW * aspect).toInt().coerceAtLeast(1)
                            val raw = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                            raw.eraseColor(Color.WHITE)
                            page.render(raw, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                            if (!grayscale) {
                                raw
                            } else {
                                val grayBmp = toGrayscaleBitmap(raw)
                                raw.recycle()
                                grayBmp
                            }
                        }
                    }
                }
            }
        }
    }

    /**
     * Renders a PDF page onto the target paper canvas according to [PrintSettings]
     * (paper size, orientation, margins, scaling, quality DPI, and color/B&W mode).
     */
    suspend fun renderPrintablePage(
        filePath: String,
        pageIndex: Int,
        settings: PrintSettings
    ): Result<Bitmap> = withContext(Dispatchers.IO) {
        renderMutex.withLock {
            runCatching {
                val file = File(filePath)
                // Cap raster dimension safely for mobile memory while preserving high print fidelity
                val effectiveDpi = settings.quality.dpi.coerceAtMost(300)
                val (paperW, paperH) = settings.paperSize.targetPixels(effectiveDpi, settings.orientation)
                val marginPx = (settings.customMarginMm / 25.4f * effectiveDpi).toInt()
                    .coerceIn(0, minOf(paperW, paperH) / 4)

                val contentRect = RectF(
                    marginPx.toFloat(),
                    marginPx.toFloat(),
                    (paperW - marginPx).toFloat(),
                    (paperH - marginPx).toFloat()
                )

                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        require(pageIndex in 0 until renderer.pageCount) {
                            "Page $pageIndex out of range."
                        }
                        renderer.openPage(pageIndex).use { page ->
                            val pageW = page.width.coerceAtLeast(1).toFloat()
                            val pageH = page.height.coerceAtLeast(1).toFloat()

                            // Render PDF page cleanly at high resolution before compositing onto paper
                            val scaleFactor = when (settings.scaling) {
                                PageScaling.FIT_TO_PAGE -> minOf(
                                    contentRect.width() / pageW,
                                    contentRect.height() / pageH
                                )
                                PageScaling.FILL_PAGE -> maxOf(
                                    contentRect.width() / pageW,
                                    contentRect.height() / pageH
                                )
                                PageScaling.ACTUAL_SIZE -> effectiveDpi / 72f
                            }

                            val drawnW = (pageW * scaleFactor).toInt().coerceAtLeast(1)
                            val drawnH = (pageH * scaleFactor).toInt().coerceAtLeast(1)
                            val renderedPage = Bitmap.createBitmap(
                                drawnW.coerceAtMost(paperW * 2),
                                drawnH.coerceAtMost(paperH * 2),
                                Bitmap.Config.ARGB_8888
                            )
                            renderedPage.eraseColor(Color.WHITE)
                            page.render(
                                renderedPage,
                                null,
                                null,
                                PdfRenderer.Page.RENDER_MODE_FOR_PRINT
                            )

                            val paperBitmap = Bitmap.createBitmap(paperW, paperH, Bitmap.Config.ARGB_8888)
                            val canvas = Canvas(paperBitmap)
                            canvas.drawColor(Color.WHITE)

                            val dx = contentRect.left + (contentRect.width() - renderedPage.width) / 2f
                            val dy = contentRect.top + (contentRect.height() - renderedPage.height) / 2f
                            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                            if (settings.colorMode == ColorMode.GRAYSCALE) {
                                val cm = ColorMatrix().apply { setSaturation(0f) }
                                paint.colorFilter = ColorMatrixColorFilter(cm)
                            }

                            canvas.save()
                            canvas.clipRect(contentRect)
                            val matrix = Matrix().apply { postTranslate(dx, dy) }
                            canvas.drawBitmap(renderedPage, matrix, paint)
                            canvas.restore()

                            renderedPage.recycle()
                            paperBitmap
                        }
                    }
                }
            }
        }
    }

    private fun toGrayscaleBitmap(source: Bitmap): Bitmap {
        val dest = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(dest)
        val paint = Paint().apply {
            colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
        }
        canvas.drawBitmap(source, 0f, 0f, paint)
        return dest
    }
}
