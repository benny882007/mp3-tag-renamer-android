package com.benny882007.mptagrenamer.core.metadata

import java.io.IOException
import java.nio.charset.Charset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class Id3v1TagReaderTest {
    @Test
    fun readsCanonicalId3v1AndRetainsLocation() {
        val audio = ByteArray(64) { 0x55.toByte() }
        val trailer = tagBytes().apply { putField(3, 30, "Track title".toByteArray(Charsets.ISO_8859_1)) }
        val result = Id3v1TagReader.read(ByteArraySource(audio + trailer))
        assertEquals(
            Id3v1TagReadResult.Found(
                tag = (Id3v1TagParser.parse(trailer) as Id3v1TagParseResult.Parsed).tag,
                offset = audio.size.toLong(),
                layout = Id3v1TrailerLayout.CANONICAL
            ),
            result
        )
    }

    @Test
    fun readsId3v11Track() {
        val trailer = tagBytes().apply {
            this[125] = 0
            this[126] = 9
        }
        val result = Id3v1TagReader.read(ByteArraySource(trailer))
            as Id3v1TagReadResult.Found
        assertEquals(9, result.tag.track)
    }

    @Test
    fun usesIso88591ByDefault() {
        val trailer = tagBytes().apply {
            putField(3, 30, "café".toByteArray(Charsets.ISO_8859_1))
        }
        val result = Id3v1TagReader.read(ByteArraySource(trailer))
            as Id3v1TagReadResult.Found
        assertEquals("café", (result.tag.title as Id3v1TextDecodeResult.Decoded).value)
        assertEquals("ISO-8859-1", result.tag.charsetName)
    }

    @Test
    fun supportsExplicitWindows1251() {
        val charset = Charset.forName("windows-1251")
        val trailer = tagBytes().apply {
            putField(3, 30, "Музыка".toByteArray(charset))
        }
        val result = Id3v1TagReader.read(ByteArraySource(trailer), charset)
            as Id3v1TagReadResult.Found
        assertEquals("Музыка", (result.tag.title as Id3v1TextDecodeResult.Decoded).value)
        assertEquals(charset.name(), result.tag.charsetName)
    }

    @Test
    fun reportsMissingTag() {
        assertEquals(
            Id3v1TagReadResult.NotPresent,
            Id3v1TagReader.read(ByteArraySource(ByteArray(256)))
        )
    }

    @Test
    fun doesNotMisclassifyMalformedApeV2AsId3v1() {
        val malformed = ByteArray(32).apply {
            "APETAGEX".encodeToByteArray().copyInto(this)
            putU32(8, 2000L)
            putU32(12, 0xffff_ffffL)
        }
        assertEquals(
            Id3v1TagReadResult.NotPresent,
            Id3v1TagReader.read(ByteArraySource(tagBytes() + malformed))
        )
    }

    @Test
    fun propagatesSourceReadFailure() {
        val source = object : RandomAccessByteSource {
            override val size = 128L
            override fun read(offset: Long, length: Int): ByteArray =
                throw IOException("simulated read failure")
            override fun close() = Unit
        }
        assertThrows(IOException::class.java) {
            Id3v1TagReader.read(source)
        }
    }

    @Test
    fun reportsInvalidTrailerIfItChangesAfterLocation() {
        val valid = tagBytes()
        val source = object : RandomAccessByteSource {
            override val size = 128L
            private var reads = 0
            override fun read(offset: Long, length: Int): ByteArray {
                reads++
                return if (reads == 1) valid.copyOfRange(0, length)
                else ByteArray(length)
            }
            override fun close() = Unit
        }
        assertEquals(Id3v1TagReadResult.InvalidTrailer, Id3v1TagReader.read(source))
    }

    private fun tagBytes() = ByteArray(128).apply {
        this[0] = 'T'.code.toByte()
        this[1] = 'A'.code.toByte()
        this[2] = 'G'.code.toByte()
    }

    private fun ByteArray.putField(offset: Int, width: Int, value: ByteArray) {
        value.copyInto(this, offset, endIndex = minOf(value.size, width))
    }

    private fun ByteArray.putU32(offset: Int, value: Long) {
        for (index in 0 until 4) this[offset + index] = (value ushr (8 * index)).toByte()
    }

    private class ByteArraySource(private val bytes: ByteArray) : RandomAccessByteSource {
        override val size: Long get() = bytes.size.toLong()
        override fun read(offset: Long, length: Int): ByteArray {
            require(offset >= 0 && length >= 0 && offset + length <= bytes.size)
            return bytes.copyOfRange(offset.toInt(), offset.toInt() + length)
        }
        override fun close() = Unit
    }
}
