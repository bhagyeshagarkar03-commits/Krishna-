package com.example.printing

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.media.ExifInterface
import android.net.Uri
import com.example.model.ColorMode
import com.example.model.PageScaling
import com.example.model.PrintSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class PhotoPrintProcessor(private val context: Context) {

    /**
     * Loads the photo at full safe resolution while applying EXIF rotation so original image
     * quality is preserved for 4x6 or A4 printing.
     */
    suspend fun loadPhotoBitmap(uri: Uri, maxEdgePx: Int = 3600): Result<Bitmap> =
        withContext(Dispatchers.IO) {
            runCatching {
                val exifOrientation = context.contentResolver.openInputStream(uri)?.use { stream ->
                    ExifInterface(stream).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    )
                } ?: ExifInterface.ORIENTATION_NORMAL

                val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, boundsOpts)
                }
                val rawW = boundsOpts.outWidth.coerceAtLeast(1)
                val rawH = boundsOpts.outHeight.coerceAtLeast(1)

                var sampleSize = 1
                while ((rawW / sampleSize) > maxEdgePx || (rawH / sampleSize) > maxEdgePx) {
                    sampleSize *= 2
                }

                val decodeOpts = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, decodeOpts)
                } ?: error("Could not decode image from selected photo.")

                applyExifTransform(decoded, exifOrientation)
            }
        }

    /**
     * Composites the user's photo onto the configured paper canvas (e.g., 4x6 or A4) honoring
     * scaling mode, custom zoom, X/Y offset, margins, orientation, and Color/Grayscale output.
     */
    fun renderPhotoOnPaper(
        photo: Bitmap,
        settings: PrintSettings,
        dpi: Int = 300
    ): Bitmap {
        val effectiveDpi = dpi.coerceIn(72, 300)
        val (paperW, paperH) = settings.paperSize.targetPixels(effectiveDpi, settings.orientation)
        val marginPx = (settings.customMarginMm / 25.4f * effectiveDpi).toInt()
            .coerceIn(0, minOf(paperW, paperH) / 4)

        val contentRect = RectF(
            marginPx.toFloat(),
            marginPx.toFloat(),
            (paperW - marginPx).toFloat(),
            (paperH - marginPx).toFloat()
        )

        val out = Bitmap.createBitmap(paperW, paperH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.WHITE)

        val photoW = photo.width.coerceAtLeast(1).toFloat()
        val photoH = photo.height.coerceAtLeast(1).toFloat()

        val baseScale = when (settings.scaling) {
            PageScaling.FIT_TO_PAGE -> minOf(contentRect.width() / photoW, contentRect.height() / photoH)
            PageScaling.FILL_PAGE -> maxOf(contentRect.width() / photoW, contentRect.height() / photoH)
            PageScaling.ACTUAL_SIZE -> (effectiveDpi / 300f).coerceAtLeast(0.5f)
        }

        val finalScale = baseScale * settings.photoScale.coerceIn(0.3f, 3.0f)
        val drawnW = photoW * finalScale
        val drawnH = photoH * finalScale

        val offsetPxX = settings.photoOffsetXFraction.coerceIn(-0.5f, 0.5f) * contentRect.width()
        val offsetPxY = settings.photoOffsetYFraction.coerceIn(-0.5f, 0.5f) * contentRect.height()

        val left = contentRect.centerX() - drawnW / 2f + offsetPxX
        val top = contentRect.centerY() - drawnH / 2f + offsetPxY

        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        if (settings.colorMode == ColorMode.GRAYSCALE) {
            paint.colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
        }

        val matrix = Matrix().apply {
            postScale(finalScale, finalScale)
            postTranslate(left, top)
        }

        canvas.save()
        canvas.clipRect(contentRect)
        canvas.drawBitmap(photo, matrix, paint)
        canvas.restore()

        return out
    }

    private fun applyExifTransform(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            else -> return bitmap
        }
        val transformed = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (transformed != bitmap) {
            bitmap.recycle()
        }
        return transformed
    }
}
