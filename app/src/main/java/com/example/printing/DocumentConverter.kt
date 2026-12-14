package com.example.printing

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.util.Xml
import com.example.model.DocumentKind
import com.example.model.PrintSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.zip.ZipInputStream

/**
 * Converts TXT, CSV, Word (.docx / legacy .doc), and Excel (.xlsx / legacy .xls) documents
 * completely offline into paginated printable PDFs using Android's native [PdfDocument] and
 * OOXML ZIP/XML parsers.
 */
class DocumentConverter(private val context: Context) {

    data class ConversionResult(
        val pdfFilePath: String,
        val pageCount: Int,
        val kind: DocumentKind,
        val note: String?
    )

    suspend fun convertToPrintablePdf(
        uri: Uri,
        fileName: String,
        mimeType: String,
        settings: PrintSettings
    ): Result<ConversionResult> = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: error("Unable to read selected document.")

            val lowerName = fileName.lowercase()
            val kind = detectKind(lowerName, mimeType)

            val paragraphs: List<DocBlock>
            var note: String? = null

            when (kind) {
                DocumentKind.TEXT -> {
                    val text = bytes.toString(Charsets.UTF_8)
                    paragraphs = text.lines().map { DocBlock.Paragraph(it, isHeading = false) }
                }

                DocumentKind.WORD_DOCX -> {
                    val parsed = parseDocx(bytes)
                    paragraphs = if (parsed.isNotEmpty()) parsed else listOf(
                        DocBlock.Paragraph("(Empty Word document)", isHeading = false)
                    )
                    note = "Converted .docx paragraphs and tables to paginated PDF."
                }

                DocumentKind.EXCEL_XLSX -> {
                    val parsed = parseXlsx(bytes)
                    paragraphs = if (parsed.isNotEmpty()) parsed else listOf(
                        DocBlock.Paragraph("(Empty Excel workbook)", isHeading = false)
                    )
                    note = "Converted .xlsx worksheet cells into formatted PDF tables."
                }

                DocumentKind.LEGACY_OFFICE -> {
                    val extracted = extractReadableLegacyOfficeText(bytes)
                    if (extracted.isEmpty()) {
                        error("Legacy binary .doc/.xls file could not be decoded. Save as .docx, .xlsx, or .pdf and retry.")
                    }
                    paragraphs = extracted.map { DocBlock.Paragraph(it, isHeading = false) }
                    note = "Extracted text from legacy binary Office format into printable PDF."
                }

                else -> error("Unsupported format for conversion.")
            }

            val outDir = File(context.cacheDir, "converted_docs").apply { mkdirs() }
            val outFile = File(outDir, "doc_${UUID.randomUUID()}.pdf")
            val pageCount = renderBlocksToPdf(paragraphs, fileName, settings, outFile)
            ConversionResult(
                pdfFilePath = outFile.absolutePath,
                pageCount = pageCount,
                kind = kind,
                note = note
            )
        }
    }

    fun detectKind(lowerName: String, mimeType: String): DocumentKind = when {
        lowerName.endsWith(".pdf") || mimeType == "application/pdf" -> DocumentKind.PDF
        lowerName.endsWith(".docx") || mimeType.contains("wordprocessingml") -> DocumentKind.WORD_DOCX
        lowerName.endsWith(".xlsx") || mimeType.contains("spreadsheetml") -> DocumentKind.EXCEL_XLSX
        lowerName.endsWith(".doc") || lowerName.endsWith(".xls") ||
            mimeType == "application/msword" || mimeType == "application/vnd.ms-excel" ->
            DocumentKind.LEGACY_OFFICE
        else -> DocumentKind.TEXT
    }

    sealed interface DocBlock {
        data class Paragraph(val text: String, val isHeading: Boolean = false) : DocBlock
        data class TableRow(val cells: List<String>, val isHeader: Boolean = false) : DocBlock
    }

    fun parseDocx(zipBytes: ByteArray): List<DocBlock> {
        val entries = readZipEntries(zipBytes)
        val docXml = entries["word/document.xml"] ?: return emptyList()

        val blocks = mutableListOf<DocBlock>()
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(ByteArrayInputStream(docXml), "UTF-8")

        var inParagraph = false
        var inTable = false
        var inRow = false
        var inCell = false
        var isHeading = false
        val paraText = StringBuilder()
        val cellText = StringBuilder()
        val currentRowCells = mutableListOf<String>()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            val tag = parser.name.orEmpty()
            when (event) {
                XmlPullParser.START_TAG -> when {
                    tag.endsWith(":tbl") || tag == "tbl" -> inTable = true
                    (tag.endsWith(":tr") || tag == "tr") && inTable -> {
                        inRow = true
                        currentRowCells.clear()
                    }
                    (tag.endsWith(":tc") || tag == "tc") && inRow -> {
                        inCell = true
                        cellText.clear()
                    }
                    tag.endsWith(":p") || tag == "p" -> {
                        inParagraph = true
                        isHeading = false
                        paraText.clear()
                    }
                    (tag.endsWith(":pStyle") || tag == "pStyle") && inParagraph -> {
                        val styleVal = parser.getAttributeValue(null, "w:val")
                            ?: parser.getAttributeValue(null, "val") ?: ""
                        if (styleVal.contains("Heading", ignoreCase = true) ||
                            styleVal.contains("Title", ignoreCase = true)
                        ) {
                            isHeading = true
                        }
                    }
                    (tag.endsWith(":tab") || tag == "tab") && inParagraph -> {
                        if (inCell) cellText.append("  ") else paraText.append("    ")
                    }
                    (tag.endsWith(":br") || tag == "br") && inParagraph -> {
                        if (inCell) cellText.append(" ") else paraText.append("\n")
                    }
                    (tag.endsWith(":t") || tag == "t") && inParagraph -> {
                        val txt = parser.nextText()
                        if (inCell) cellText.append(txt) else paraText.append(txt)
                    }
                }

                XmlPullParser.END_TAG -> when {
                    tag.endsWith(":p") || tag == "p" -> {
                        if (inCell) {
                            if (cellText.isNotEmpty()) cellText.append(" ")
                        } else {
                            blocks.add(DocBlock.Paragraph(paraText.toString(), isHeading))
                        }
                        inParagraph = false
                    }
                    (tag.endsWith(":tc") || tag == "tc") && inRow -> {
                        currentRowCells.add(cellText.toString().trim())
                        inCell = false
                    }
                    (tag.endsWith(":tr") || tag == "tr") && inTable -> {
                        if (currentRowCells.any { it.isNotEmpty() }) {
                            blocks.add(DocBlock.TableRow(currentRowCells.toList()))
                        }
                        inRow = false
                    }
                    tag.endsWith(":tbl") || tag == "tbl" -> inTable = false
                }
            }
            event = parser.next()
        }
        return blocks
    }

    fun parseXlsx(zipBytes: ByteArray): List<DocBlock> {
        val entries = readZipEntries(zipBytes)
        val sharedStrings = entries["xl/sharedStrings.xml"]?.let { parseSharedStrings(it) } ?: emptyList()

        val sheetKeys = entries.keys
            .filter { it.startsWith("xl/worksheets/sheet") && it.endsWith(".xml") }
            .sorted()

        val blocks = mutableListOf<DocBlock>()
        for (sheetPath in sheetKeys) {
            val sheetName = sheetPath.substringAfterLast('/').removeSuffix(".xml").uppercase()
            blocks.add(DocBlock.Paragraph("Worksheet: $sheetName", isHeading = true))
            val sheetBytes = entries[sheetPath] ?: continue
            val rows = parseWorksheetRows(sheetBytes, sharedStrings)
            rows.forEachIndexed { idx, row ->
                if (row.any { it.isNotBlank() }) {
                    blocks.add(DocBlock.TableRow(row, isHeader = idx == 0))
                }
            }
            blocks.add(DocBlock.Paragraph("", isHeading = false))
        }
        return blocks
    }

    private fun parseSharedStrings(xmlBytes: ByteArray): List<String> {
        val list = mutableListOf<String>()
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")

        var inSi = false
        val current = StringBuilder()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            val tag = parser.name.orEmpty()
            when (event) {
                XmlPullParser.START_TAG -> {
                    if (tag == "si") {
                        inSi = true
                        current.clear()
                    } else if (tag == "t" && inSi) {
                        current.append(parser.nextText())
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (tag == "si" && inSi) {
                        list.add(current.toString())
                        inSi = false
                    }
                }
            }
            event = parser.next()
        }
        return list
    }

    private fun parseWorksheetRows(
        xmlBytes: ByteArray,
        sharedStrings: List<String>
    ): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")

        var inRow = false
        var currentRow = mutableListOf<Pair<Int, String>>()
        var currentColIdx = 0
        var currentType = ""
        var inCell = false
        val cellVal = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            val tag = parser.name.orEmpty()
            when (event) {
                XmlPullParser.START_TAG -> when (tag) {
                    "row" -> {
                        inRow = true
                        currentRow = mutableListOf()
                    }
                    "c" -> if (inRow) {
                        inCell = true
                        cellVal.clear()
                        currentType = parser.getAttributeValue(null, "t") ?: ""
                        val ref = parser.getAttributeValue(null, "r") ?: ""
                        currentColIdx = columnRefToIndex(ref, currentRow.size)
                    }
                    "v", "t" -> if (inCell) {
                        cellVal.append(parser.nextText())
                    }
                }

                XmlPullParser.END_TAG -> when (tag) {
                    "c" -> if (inCell) {
                        val raw = cellVal.toString()
                        val resolved = if (currentType == "s") {
                            val idx = raw.toIntOrNull()
                            if (idx != null && idx in sharedStrings.indices) sharedStrings[idx] else raw
                        } else {
                            raw
                        }
                        currentRow.add(currentColIdx to resolved)
                        inCell = false
                    }
                    "row" -> if (inRow) {
                        if (currentRow.isNotEmpty()) {
                            val maxCol = currentRow.maxOf { it.first }.coerceAtMost(24)
                            val dense = MutableList(maxCol + 1) { "" }
                            for ((col, text) in currentRow) {
                                if (col in dense.indices) dense[col] = text
                            }
                            rows.add(dense)
                        }
                        inRow = false
                    }
                }
            }
            event = parser.next()
        }
        return rows
    }

    private fun columnRefToIndex(ref: String, fallback: Int): Int {
        val letters = ref.takeWhile { it.isLetter() }.uppercase()
        if (letters.isEmpty()) return fallback
        var idx = 0
        for (ch in letters) {
            idx = idx * 26 + (ch - 'A' + 1)
        }
        return (idx - 1).coerceAtLeast(0)
    }

    private fun readZipEntries(zipBytes: ByteArray): Map<String, ByteArray> {
        val map = mutableMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory && (entry.name.endsWith(".xml") || entry.name.endsWith(".rels"))) {
                    map[entry.name] = zis.readBytes()
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        return map
    }

    private fun extractReadableLegacyOfficeText(bytes: ByteArray): List<String> {
        val out = mutableListOf<String>()
        val sb = StringBuilder()
        for (b in bytes) {
            val ch = (b.toInt() and 0xFF)
            if (ch in 32..126 || ch == 10 || ch == 13 || ch == 9) {
                sb.append(ch.toChar())
            } else if (sb.length >= 6) {
                val candidate = sb.toString().trim()
                if (candidate.any { it.isLetterOrDigit() }) {
                    out.add(candidate)
                }
                sb.clear()
            } else {
                sb.clear()
            }
        }
        if (sb.length >= 6) {
            val tail = sb.toString().trim()
            if (tail.any { it.isLetterOrDigit() }) out.add(tail)
        }
        return out.take(1500)
    }

    private fun renderBlocksToPdf(
        blocks: List<DocBlock>,
        title: String,
        settings: PrintSettings,
        outFile: File
    ): Int {
        val pageW = settings.paperSize.widthPoints(settings.orientation)
        val pageH = settings.paperSize.heightPoints(settings.orientation)
        val marginPt = (settings.customMarginMm * 72f / 25.4f).coerceIn(14f, minOf(pageW, pageH) / 4f)
        val usableW = (pageW - marginPt * 2f).coerceAtLeast(100f)

        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 10.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val headingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(5, 71, 155)
            textSize = 13.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val tablePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 9.2f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        }
        val linePaint = Paint().apply {
            color = Color.rgb(190, 210, 235)
            strokeWidth = 0.7f
        }
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.GRAY
            textSize = 8.5f
        }

        val pdf = PdfDocument()
        var pageNum = 1
        var page = pdf.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNum).create())
        var canvas = page.canvas
        canvas.drawColor(Color.WHITE)

        var y = marginPt + 14f

        fun startNextPage() {
            canvas.drawText("$title — Page $pageNum", marginPt, pageH - (marginPt * 0.45f), footerPaint)
            pdf.finishPage(page)
            pageNum++
            page = pdf.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNum).create())
            canvas = page.canvas
            canvas.drawColor(Color.WHITE)
            y = marginPt + 14f
        }

        val maxBottom = pageH - marginPt - 14f

        for (block in blocks) {
            when (block) {
                is DocBlock.Paragraph -> {
                    val paint = if (block.isHeading) headingPaint else bodyPaint
                    val lineHeight = if (block.isHeading) 18f else 14.5f
                    if (block.text.isBlank()) {
                        y += lineHeight * 0.6f
                        if (y > maxBottom) startNextPage()
                        continue
                    }
                    val wrapped = wrapText(block.text, paint, usableW)
                    for (line in wrapped) {
                        if (y + lineHeight > maxBottom) startNextPage()
                        canvas.drawText(line, marginPt, y, paint)
                        y += lineHeight
                    }
                    if (block.isHeading) y += 4f
                }

                is DocBlock.TableRow -> {
                    val rowHeight = 16f
                    if (y + rowHeight > maxBottom) startNextPage()
                    val cols = block.cells.size.coerceAtLeast(1)
                    val colW = usableW / cols
                    if (block.isHeader) {
                        val bg = Paint().apply { color = Color.rgb(232, 241, 252) }
                        canvas.drawRect(marginPt, y - 11f, marginPt + usableW, y + 4f, bg)
                    }
                    block.cells.forEachIndexed { colIdx, cell ->
                        val x = marginPt + colIdx * colW + 3f
                        val clipped = clipTextToWidth(cell, tablePaint, colW - 6f)
                        canvas.drawText(clipped, x, y, tablePaint)
                    }
                    canvas.drawLine(marginPt, y + 4f, marginPt + usableW, y + 4f, linePaint)
                    y += rowHeight
                }
            }
        }

        canvas.drawText("$title — Page $pageNum", marginPt, pageH - (marginPt * 0.45f), footerPaint)
        pdf.finishPage(page)

        FileOutputStream(outFile).use { fos ->
            pdf.writeTo(fos)
        }
        pdf.close()
        return pageNum
    }

    private fun wrapText(text: String, paint: Paint, maxWidth: Float): List<String> {
        val result = mutableListOf<String>()
        for (rawLine in text.split('\n')) {
            if (rawLine.isEmpty()) {
                result.add("")
                continue
            }
            var start = 0
            while (start < rawLine.length) {
                val count = paint.breakText(rawLine, start, rawLine.length, true, maxWidth, null)
                if (count <= 0) break
                var end = start + count
                if (end < rawLine.length && !rawLine[end].isWhitespace()) {
                    val lastSpace = rawLine.lastIndexOf(' ', end - 1)
                    if (lastSpace > start) {
                        end = lastSpace + 1
                    }
                }
                result.add(rawLine.substring(start, end).trimEnd())
                start = end
            }
        }
        return result
    }

    private fun clipTextToWidth(text: String, paint: Paint, maxWidth: Float): String {
        if (text.isEmpty() || maxWidth <= 8f) return ""
        val count = paint.breakText(text, true, maxWidth, null)
        return if (count >= text.length) text else text.substring(0, (count - 1).coerceAtLeast(0)) + "…"
    }
}
