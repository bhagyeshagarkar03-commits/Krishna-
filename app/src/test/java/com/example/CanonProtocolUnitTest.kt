package com.example

import com.example.model.ColorMode
import com.example.model.PageRangeMode
import com.example.model.PrintSettings
import com.example.printing.PageRangeParser
import com.example.usb.CanonBjRasterEncoder
import com.example.usb.CanonProtocolSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CanonProtocolUnitTest {

    @Test
    fun `parseIeee1284DeviceId extracts Canon MG2500 model and command set`() {
        val rawStr = "MFG:Canon;CMD:BJL,BJRaster3,BSCCe,IVEC,IVECPLI;MDL:MG2500 series;CLS:PRINTER;DES:Canon MG2500 series;"
        val strBytes = rawStr.toByteArray(Charsets.US_ASCII)
        val totalLen = strBytes.size + 2
        val packet = ByteArray(totalLen)
        packet[0] = ((totalLen shr 8) and 0xFF).toByte()
        packet[1] = (totalLen and 0xFF).toByte()
        System.arraycopy(strBytes, 0, packet, 2, strBytes.size)

        val parsed = CanonProtocolSpec.parseIeee1284DeviceId(packet, packet.size)
        assertNotNull(parsed)
        assertEquals("Canon", parsed!!.manufacturer)
        assertEquals("MG2500 series", parsed.model)
        assertTrue(parsed.commandSet!!.contains("BJRaster3"))
    }

    @Test
    fun `parseIeee1284DeviceId rejects empty payload`() {
        val parsed = CanonProtocolSpec.parseIeee1284DeviceId(byteArrayOf(0x00, 0x02), 2)
        assertEquals(null, parsed)
    }

    @Test
    fun `buildJobStartEnvelope emits BJL and IVEC without ESC POS or PCL`() {
        val header = String(CanonBjRasterEncoder.buildJobStartEnvelope(), Charsets.UTF_8)
        assertTrue(header.contains("BJLSTART"))
        assertTrue(header.contains("BJLEND"))
        assertTrue(header.contains("<ivec:operation>StartJob</ivec:operation>"))
        assertTrue(header.contains("<ivec:ijmode>1</ivec:ijmode>"))
        assertFalse(header.contains("\u001B%-12345X")) // No PJL/PCL
    }

    @Test
    fun `packBitsEncode compresses repeated runs`() {
        val input = ByteArray(10) { 0xFF.toByte() } + byteArrayOf(0x01, 0x02)
        val encoded = CanonBjRasterEncoder.packBitsEncode(input)
        // First 10 bytes of 0xFF should encode as (257-10 = 247 = 0xF7), 0xFF
        assertTrue(encoded.size < input.size)
        assertEquals(0xF7.toByte(), encoded[0])
        assertEquals(0xFF.toByte(), encoded[1])
    }

    @Test
    fun `pageRangeParser validates ranges and detects out of bounds`() {
        val valid = PageRangeParser.resolvePages(6, PageRangeMode.SELECTED_RANGE, "1-3, 5")
        assertTrue(valid is PageRangeParser.ParseResult.Valid)
        assertEquals(listOf(0, 1, 2, 4), (valid as PageRangeParser.ParseResult.Valid).zeroBasedIndices)

        val invalid = PageRangeParser.resolvePages(4, PageRangeMode.SELECTED_RANGE, "2-6")
        assertTrue(invalid is PageRangeParser.ParseResult.Invalid)
    }

    @Test
    fun `describePacketFraming reflects grayscale vs color planes`() {
        val grayDesc = CanonBjRasterEncoder.describePacketFraming(
            PrintSettings(colorMode = ColorMode.GRAYSCALE),
            pageCount = 2
        )
        assertTrue(grayDesc.contains("K (1-plane Grayscale)"))
    }
}
