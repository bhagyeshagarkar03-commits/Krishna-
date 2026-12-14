package com.example.usb

import android.graphics.Bitmap
import android.graphics.Color
import com.example.model.ColorMode
import com.example.model.PaperSize
import com.example.model.PrintQuality
import com.example.model.PrintSettings
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Encodes rendered page Bitmaps into Canon BJL + IVEC XML + Canon BJ Raster (`ESC [K`, `ESC (`,
 * PackBits `ESC ( F`) command packets suitable for USB Printer Class bulk endpoints.
 *
 * Notice:
 * - Does NOT emit ESC/POS, PCL, or PostScript commands.
 * - Uses 4x4 ordered Bayer halftone dithering to map RGB/Grayscale pixels into 1-bit ink planes
 *   (`K` for grayscale, `C/M/Y/K` for color) grouped in 8-line raster bands compressed with
 *   TIFF/Canon PackBits RLE.
 */
object CanonBjRasterEncoder {

    private const val ESC: Byte = 0x1B
    private const val FF: Byte = 0x0C
    private const val RASTER_BLOCK_LINES = 8

    // 4x4 Bayer threshold matrix normalized 0..255 for clean 1-bit inkjet halftoning
    private val BAYER_4X4 = arrayOf(
        intArrayOf(8, 136, 40, 168),
        intArrayOf(200, 72, 232, 104),
        intArrayOf(56, 184, 24, 152),
        intArrayOf(248, 120, 216, 88)
    )

    fun buildIvecStatusQuery(): ByteArray {
        val xml = """<?xml version="1.0" encoding="utf-8" ?><cmd xmlns:ivec="http://www.canon.com/ns/cmd/2008/07/common/"><ivec:contents><ivec:operation>GetStatus</ivec:operation></ivec:contents></cmd>"""
        return xml.toByteArray(Charsets.UTF_8)
    }

    fun buildJobStartEnvelope(): ByteArray {
        val timestamp = SimpleDateFormat("yyyyMMddHHmmss", Locale.US).format(Date())
        val sb = StringBuilder()
        sb.append("BJLSTART\n")
        sb.append("ControlMode=Common\n")
        sb.append("SetTime=$timestamp\n")
        sb.append("BJLEND\n")
        sb.append(
            """<?xml version="1.0" encoding="utf-8" ?><cmd xmlns:ivec="http://www.canon.com/ns/cmd/2008/07/common/"><ivec:contents><ivec:operation>StartJob</ivec:operation><ivec:param_set servicetype="print"><ivec:job_id>00000001</ivec:job_id></ivec:param_set></ivec:contents></cmd>"""
        )
        sb.append(
            """<?xml version="1.0" encoding="utf-8" ?><cmd xmlns:ivec="http://www.canon.com/ns/cmd/2008/07/common/"><ivec:contents><ivec:operation>ModeShift</ivec:operation><ivec:param_set servicetype="print"><ivec:ijmode>1</ivec:ijmode></ivec:param_set></ivec:contents></cmd>"""
        )
        return sb.toString().toByteArray(Charsets.UTF_8)
    }

    fun buildJobEndEnvelope(): ByteArray {
        val out = ByteArrayOutputStream()
        // ESC @ printer return to default
        out.write(byteArrayOf(ESC, '@'.code.toByte()))
        val endXml =
            """<?xml version="1.0" encoding="utf-8" ?><cmd xmlns:ivec="http://www.canon.com/ns/cmd/2008/07/common/"><ivec:contents><ivec:operation>EndJob</ivec:operation><ivec:param_set servicetype="print"><ivec:job_id>00000001</ivec:job_id></ivec:param_set></ivec:contents></cmd>"""
        out.write(endXml.toByteArray(Charsets.UTF_8))
        return out.toByteArray()
    }

    /**
     * Streams a single rendered page as Canon BJ Raster packets via [emitChunk].
     * Returns total bytes emitted, or -1 if emission failed or was cancelled.
     */
    fun encodePage(
        bitmap: Bitmap,
        settings: PrintSettings,
        isCancelled: () -> Boolean,
        emitChunk: (ByteArray) -> Boolean
    ): Long {
        var totalBytes = 0L
        val chunkOut = ByteArrayOutputStream(CanonProtocolSpec.BULK_CHUNK_SIZE)

        fun flushChunk(): Boolean {
            if (chunkOut.size() == 0) return true
            val data = chunkOut.toByteArray()
            chunkOut.reset()
            totalBytes += data.size
            return emitChunk(data)
        }

        fun writeBytes(bytes: ByteArray): Boolean {
            chunkOut.write(bytes)
            if (chunkOut.size() >= CanonProtocolSpec.BULK_CHUNK_SIZE) {
                return flushChunk()
            }
            return true
        }

        val width = bitmap.width
        val height = bitmap.height
        val rowBytes = (width + 7) / 8
        val dpi = settings.quality.dpi
        val isColor = settings.colorMode == ColorMode.COLOR

        // 1. Page initialization header: ESC [ K (2-byte length 0x02 0x00, 0x00, 0x0F)
        if (!writeBytes(buildEscBracketKReset())) return -1
        // 2. ESC ( b : compression mode = 1 (PackBits)
        if (!writeBytes(escParenCommand('b', byteArrayOf(0x01)))) return -1
        // 3. ESC ( c : color/media/quality setup
        val mediaByte: Byte = if (settings.paperSize == PaperSize.PHOTO_4X6) 0x05 else 0x00
        val colorByte: Byte = if (isColor) 0x02 else 0x00
        if (!writeBytes(
                escParenCommand(
                    'c',
                    byteArrayOf(0x30, mediaByte, settings.quality.qualityCode, colorByte)
                )
            )
        ) return -1
        // 4. ESC ( p : paper size & printable page geometry (6-byte descriptor)
        val wUnits = (width * 600 / dpi).coerceIn(1, 65535)
        val hUnits = (height * 600 / dpi).coerceIn(1, 65535)
        if (!writeBytes(
                escParenCommand(
                    'p',
                    byteArrayOf(
                        settings.paperSize.canonPaperCode,
                        0x00,
                        (hUnits shr 8).toByte(),
                        (hUnits and 0xFF).toByte(),
                        (wUnits shr 8).toByte(),
                        (wUnits and 0xFF).toByte()
                    )
                )
            )
        ) return -1
        // 5. ESC ( d : raster resolution (xDpi, yDpi big-endian)
        if (!writeBytes(
                escParenCommand(
                    'd',
                    byteArrayOf(
                        (dpi shr 8).toByte(),
                        (dpi and 0xFF).toByte(),
                        (dpi shr 8).toByte(),
                        (dpi and 0xFF).toByte()
                    )
                )
            )
        ) return -1
        // 6. ESC ( l : paper source (0x04 = auto/rear feed)
        if (!writeBytes(escParenCommand('l', byteArrayOf(0x04, 0x00)))) return -1
        // 7. ESC ( I : multi-raster mode ON
        if (!writeBytes(escParenCommand('I', byteArrayOf(0x01)))) return -1
        // 8. ESC ( J : lines per raster block = 8
        if (!writeBytes(escParenCommand('J', byteArrayOf(RASTER_BLOCK_LINES.toByte())))) return -1
        // 9. ESC ( L : active ink plane list
        val planes = if (isColor) charArrayOf('C', 'M', 'Y', 'K') else charArrayOf('K')
        val planeBytes = ByteArray(planes.size) { planes[it].code.toByte() }
        if (!writeBytes(escParenCommand('L', planeBytes))) return -1

        // 10. Rasterize bitmap in 8-line bands per plane
        val pixels = IntArray(width * RASTER_BLOCK_LINES)
        val planeRowBuffers = Array(planes.size) { Array(RASTER_BLOCK_LINES) { ByteArray(rowBytes) } }

        var y = 0
        while (y < height) {
            if (isCancelled()) return -1
            val linesInBand = minOf(RASTER_BLOCK_LINES, height - y)
            bitmap.getPixels(pixels, 0, width, 0, y, width, linesInBand)

            for (planeIdx in planes.indices) {
                for (dy in 0 until linesInBand) {
                    planeRowBuffers[planeIdx][dy].fill(0)
                }
            }

            for (dy in 0 until linesInBand) {
                val rowOffset = dy * width
                val bayerRow = BAYER_4X4[(y + dy) and 3]
                for (x in 0 until width) {
                    val argb = pixels[rowOffset + x]
                    val r = Color.red(argb)
                    val g = Color.green(argb)
                    val b = Color.blue(argb)
                    val threshold = bayerRow[x and 3]
                    val byteIndex = x ushr 3
                    val bitMask = 1 shl (7 - (x and 7))

                    if (isColor) {
                        val c = 255 - r
                        val m = 255 - g
                        val yVal = 255 - b
                        val k = minOf(c, minOf(m, yVal))
                        val cAdj = (c - k).coerceIn(0, 255)
                        val mAdj = (m - k).coerceIn(0, 255)
                        val yAdj = (yVal - k).coerceIn(0, 255)

                        if (cAdj > threshold) {
                            planeRowBuffers[0][dy][byteIndex] =
                                (planeRowBuffers[0][dy][byteIndex].toInt() or bitMask).toByte()
                        }
                        if (mAdj > threshold) {
                            planeRowBuffers[1][dy][byteIndex] =
                                (planeRowBuffers[1][dy][byteIndex].toInt() or bitMask).toByte()
                        }
                        if (yAdj > threshold) {
                            planeRowBuffers[2][dy][byteIndex] =
                                (planeRowBuffers[2][dy][byteIndex].toInt() or bitMask).toByte()
                        }
                        if (k > threshold) {
                            planeRowBuffers[3][dy][byteIndex] =
                                (planeRowBuffers[3][dy][byteIndex].toInt() or bitMask).toByte()
                        }
                    } else {
                        val luminance = (0.299f * r + 0.587f * g + 0.114f * b).toInt().coerceIn(0, 255)
                        val k = 255 - luminance
                        if (k > threshold) {
                            planeRowBuffers[0][dy][byteIndex] =
                                (planeRowBuffers[0][dy][byteIndex].toInt() or bitMask).toByte()
                        }
                    }
                }
            }

            for (planeIdx in planes.indices) {
                val bandOut = ByteArrayOutputStream(rowBytes * linesInBand)
                var hasInk = false
                for (dy in 0 until linesInBand) {
                    val row = planeRowBuffers[planeIdx][dy]
                    if (!hasInk) {
                        for (byteVal in row) {
                            if (byteVal.toInt() != 0) {
                                hasInk = true
                                break
                            }
                        }
                    }
                    val compressed = packBitsEncode(row)
                    bandOut.write(compressed)
                    bandOut.write(0x80) // Canon BJ line terminator inside multi-raster block
                }
                if (hasInk) {
                    val planeHeader = byteArrayOf(planes[planeIdx].code.toByte())
                    val payload = planeHeader + bandOut.toByteArray()
                    if (!writeBytes(escParenCommand('F', payload))) return -1
                }
            }

            // Advance vertical feed by linesInBand
            if (!writeBytes(
                    escParenCommand(
                        'e',
                        byteArrayOf((linesInBand shr 8).toByte(), (linesInBand and 0xFF).toByte())
                    )
                )
            ) return -1

            y += linesInBand
        }

        // End of page: Form Feed + multi-raster off + end page marker
        if (!writeBytes(escParenCommand('I', byteArrayOf(0x00)))) return -1
        if (!writeBytes(byteArrayOf(FF))) return -1
        if (!writeBytes(escParenCommand('b', byteArrayOf(0x00)))) return -1
        if (!flushChunk()) return -1

        return totalBytes
    }

    /**
     * Generates a compact protocol preview summary without transmitting over USB,
     * allowing users to inspect the exact Canon framing that will be sent.
     */
    fun describePacketFraming(settings: PrintSettings, pageCount: Int): String {
        val colorPlanes = if (settings.colorMode == ColorMode.COLOR) "C, M, Y, K (4-plane)" else "K (1-plane Grayscale)"
        val qualityLabel = when (settings.quality) {
            PrintQuality.DRAFT -> "300 DPI Draft"
            PrintQuality.STANDARD -> "600 DPI Standard"
            PrintQuality.HIGH -> "600 DPI Fine"
        }
        return buildString {
            appendLine("1. BJL Session Header: BJLSTART ControlMode=Common ... BJLEND")
            appendLine("2. IVEC Mode Envelope: StartJob -> ModeShift(ijmode=1)")
            appendLine("3. Page Setup: ESC [K reset -> ESC (b PackBits -> ESC (p ${settings.paperSize.name}")
            appendLine("4. Printhead Density: ESC (d $qualityLabel • $colorPlanes")
            appendLine("5. Raster Blocks: ESC (I multi-raster, ESC (J 8-line bands, ESC (F PackBits")
            append("6. Job Close: FF -> ESC (b 0 -> ESC @ -> IVEC EndJob ($pageCount page(s), ${settings.copies} copy/copies)")
        }
    }

    private fun buildEscBracketKReset(): ByteArray {
        // ESC [ K <len_lo=2> <len_hi=0> 0x00 0x0F
        return byteArrayOf(ESC, '['.code.toByte(), 'K'.code.toByte(), 0x02, 0x00, 0x00, 0x0F)
    }

    private fun escParenCommand(cmd: Char, data: ByteArray): ByteArray {
        val len = data.size
        val out = ByteArray(5 + len)
        out[0] = ESC
        out[1] = '('.code.toByte()
        out[2] = cmd.code.toByte()
        out[3] = (len and 0xFF).toByte()
        out[4] = ((len ushr 8) and 0xFF).toByte()
        System.arraycopy(data, 0, out, 5, len)
        return out
    }

    /**
     * Standard PackBits RLE encoding used by Canon BJ `ESC ( F` raster lines.
     */
    fun packBitsEncode(input: ByteArray): ByteArray {
        if (input.isEmpty()) return ByteArray(0)
        val out = ByteArrayOutputStream(input.size)
        var i = 0
        val n = input.size
        while (i < n) {
            // Check for run of >= 2 identical bytes
            var runLen = 1
            while (i + runLen < n && runLen < 128 && input[i + runLen] == input[i]) {
                runLen++
            }
            if (runLen >= 3) {
                // Repeat run: header = (257 - runLen) = -(runLen - 1)
                out.write((257 - runLen) and 0xFF)
                out.write(input[i].toInt() and 0xFF)
                i += runLen
            } else {
                // Literal run: accumulate up to 128 bytes until a run of 3+ begins
                val litStart = i
                var litLen = 0
                while (i < n && litLen < 128) {
                    var aheadRun = 1
                    while (i + aheadRun < n && aheadRun < 3 && input[i + aheadRun] == input[i]) {
                        aheadRun++
                    }
                    if (aheadRun >= 3 && litLen > 0) break
                    i++
                    litLen++
                }
                out.write((litLen - 1) and 0xFF)
                out.write(input, litStart, litLen)
            }
        }
        return out.toByteArray()
    }
}
