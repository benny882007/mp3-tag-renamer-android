package com.benny882007.mptagrenamer.core.metadata

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ApeV2TagScannerTest {
    @Test
    fun locatesFooterOnlyTagBeforeId3v1() {
        val ape = apeTag(header = false, items = item("Title", "Song"))
        val source = Source(ByteArray(64) + ape + id3v1())
        val result = ApeV2TagScanner.scan(source) as ApeV2ScanOutcome.Found
        assertEquals(64L, result.layout.tagStartOffset)
        assertEquals((64 + ape.size).toLong(), result.layout.tagEndOffset)
        assertEquals(1, result.layout.itemCount)
        assertEquals(false, result.layout.hasHeader)
    }

    @Test
    fun validatesHeaderAndFooterWhenHeaderIsPresent() {
        val ape = apeTag(header = true, items = item("Artist", "Name"))
        val source = Source(ByteArray(32) + ape + id3v1())
        val result = ApeV2TagScanner.scan(source) as ApeV2ScanOutcome.Found
        assertEquals(32L, result.layout.tagStartOffset)
        assertEquals(1, result.layout.itemCount)
        assertTrue(result.layout.hasHeader)
    }

    @Test
    fun locatesApeTagAfterId3v1ForCompatibility() {
        val ape = apeTag(header = false, items = byteArrayOf())
        val result = ApeV2TagScanner.scan(Source(ByteArray(32) + id3v1() + ape))
        assertTrue(result is ApeV2ScanOutcome.Found)
    }

    @Test
    fun doesNotTreatSignatureAtMinus160AsApeWithoutId3v1Trailer() {
        val bytes = ByteArray(192)
        "APETAGEX".encodeToByteArray().copyInto(bytes, 32)
        assertEquals(ApeV2ScanOutcome.NotPresent, ApeV2TagScanner.scan(Source(bytes)))
    }

    @Test
    fun reportsMalformedApeV2WithoutChangingId3v1Result() {
        val malformed = apeTag(header = false, items = byteArrayOf()).copyOf().apply {
            putU32(12, 0xffff_ffffL)
        }
        val result = ApeV2TagScanner.scan(Source(ByteArray(32) + malformed + id3v1()))
        assertTrue(result is ApeV2ScanOutcome.Malformed)
    }

    @Test
    fun reportsApev1AsUnsupportedRatherThanMalformedApev2() {
        val bytes = apeTag(header = false, items = byteArrayOf()).copyOf().apply {
            putU32(8, 1000L)
        }
        assertTrue(ApeV2TagScanner.scan(Source(bytes)) is ApeV2ScanOutcome.Unsupported)
    }

    @Test
    fun rejectsMismatchedHeaderAndFooter() {
        val bytes = apeTag(header = true, items = item("Title", "A")).copyOf()
        // Header and footer item counts disagree.
        bytes[16] = 2
        val result = ApeV2TagScanner.scan(Source(bytes))
        assertTrue(result is ApeV2ScanOutcome.Malformed)
    }

    @Test
    fun rejectsItemCountThatCannotFitWithoutReadingValues() {
        val footer = apeTag(header = false, items = byteArrayOf()).copyOf()
        footer.putU32(16, 1L)
        assertTrue(ApeV2TagScanner.scan(Source(footer)) is ApeV2ScanOutcome.Malformed)
    }

    private fun item(key: String, value: String): ByteArray {
        val keyBytes = key.encodeToByteArray() + byteArrayOf(0)
        val valueBytes = value.encodeToByteArray()
        return u32(valueBytes.size.toLong()) + u32(0) + keyBytes + valueBytes
    }

    private fun apeTag(header: Boolean, items: ByteArray): ByteArray {
        val tagSize = items.size + 32L
        val footerFlags = if (header) 0x8000_0000L else 0L
        val footer = block(tagSize, itemCount(items), footerFlags)
        if (!header) return items + footer
        val headerBlock = block(tagSize, itemCount(items), footerFlags or 0x2000_0000L)
        return headerBlock + items + footer
    }

    private fun itemCount(items: ByteArray): Long {
        var offset = 0
        var count = 0L
        while (offset < items.size) {
            val valueSize = readU32(items, offset).toInt()
            var keyEnd = offset + 8
            while (items[keyEnd] != 0.toByte()) keyEnd++
            offset = keyEnd + 1 + valueSize
            count++
        }
        return count
    }

    private fun block(size: Long, count: Long, flags: Long) =
        "APETAGEX".encodeToByteArray() + u32(2000) + u32(size) + u32(count) +
            u32(flags) + ByteArray(8)

    private fun u32(value: Long) = ByteArray(4) { (value ushr (it * 8)).toByte() }
    private fun readU32(bytes: ByteArray, offset: Int): Long =
        (bytes[offset].toLong() and 0xff) or
            ((bytes[offset + 1].toLong() and 0xff) shl 8) or
            ((bytes[offset + 2].toLong() and 0xff) shl 16) or
            ((bytes[offset + 3].toLong() and 0xff) shl 24)

    private fun ByteArray.putU32(offset: Int, value: Long) {
        u32(value).copyInto(this, offset)
    }

    private fun id3v1() = ByteArray(128).apply {
        this[0] = 'T'.code.toByte()
        this[1] = 'A'.code.toByte()
        this[2] = 'G'.code.toByte()
    }

    private class Source(private val bytes: ByteArray) : RandomAccessByteSource {
        override val size get() = bytes.size.toLong()
        override fun read(offset: Long, length: Int): ByteArray {
            require(offset >= 0 && length >= 0 && offset <= size && length.toLong() <= size - offset)
            return bytes.copyOfRange(offset.toInt(), offset.toInt() + length)
        }
        override fun close() = Unit
    }
}
