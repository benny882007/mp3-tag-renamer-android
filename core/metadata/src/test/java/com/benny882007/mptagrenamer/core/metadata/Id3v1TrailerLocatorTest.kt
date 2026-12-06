package com.benny882007.mptagrenamer.core.metadata

import java.io.Closeable
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Test

class Id3v1TrailerLocatorTest {
    @Test
    fun locatesBareId3v1AtEndOfFile() {
        val bytes = audio() + id3v1()
        assertEquals(
            Id3v1TrailerLocationResult.Found(
                audio().size.toLong(),
                Id3v1TrailerLayout.CANONICAL
            ),
            Id3v1TrailerLocator.locate(ByteArraySource(bytes))
        )
    }

    @Test
    fun locatesId3v1AfterLyrics3v2Block() {
        val lyricsBody = "LYRICSBEGIN".encodeToByteArray() + "IND0000110".encodeToByteArray()
        val lyrics = lyricsBody + "%06d".format(lyricsBody.size).encodeToByteArray() +
            "LYRICS200".encodeToByteArray()
        val bytes = audio() + lyrics + id3v1()
        assertEquals(
            Id3v1TrailerLocationResult.Found(
                (audio().size + lyrics.size).toLong(),
                Id3v1TrailerLayout.CANONICAL
            ),
            Id3v1TrailerLocator.locate(ByteArraySource(bytes))
        )
    }

    @Test
    fun locatesId3v1AfterApeV2Block() {
        val ape = apeV2FooterOnly()
        val bytes = audio() + ape + id3v1()
        assertEquals(
            Id3v1TrailerLocationResult.Found(
                (audio().size + ape.size).toLong(),
                Id3v1TrailerLayout.CANONICAL
            ),
            Id3v1TrailerLocator.locate(ByteArraySource(bytes))
        )
    }

    @Test
    fun locatesId3v1BeforeValidTrailingApeV2Footer() {
        val ape = apeV2FooterOnly()
        val bytes = audio() + id3v1() + ape
        assertEquals(
            Id3v1TrailerLocationResult.Found(
                audio().size.toLong(),
                Id3v1TrailerLayout.APEV2_AFTER_ID3V1
            ),
            Id3v1TrailerLocator.locate(ByteArraySource(bytes))
        )
    }

    @Test
    fun rejectsMalformedApeV2FooterInsteadOfGuessing() {
        val malformed = apeV2FooterOnly().copyOf().apply {
            // Declared size exceeds the available file region.
            this[12] = 0x7f
        }
        val bytes = audio() + id3v1() + malformed
        assertEquals(
            Id3v1TrailerLocationResult.MalformedApeV2,
            Id3v1TrailerLocator.locate(ByteArraySource(bytes))
        )
    }

    @Test
    fun doesNotTreatSignatureInsideAudioAsTrailer() {
        val bytes = audio().also {
            "TAG".encodeToByteArray().copyInto(it, 4)
        }
        assertEquals(
            Id3v1TrailerLocationResult.NotPresent,
            Id3v1TrailerLocator.locate(ByteArraySource(bytes))
        )
    }

    @Test
    fun reportsNotPresentForShortFiles() {
        assertEquals(
            Id3v1TrailerLocationResult.NotPresent,
            Id3v1TrailerLocator.locate(ByteArraySource(ByteArray(127)))
        )
    }

    private fun audio() = ByteArray(256) { 0x55.toByte() }

    private fun id3v1() = ByteArray(128).apply {
        this[0] = 'T'.code.toByte()
        this[1] = 'A'.code.toByte()
        this[2] = 'G'.code.toByte()
    }

    private fun apeV2FooterOnly() = ByteArray(32).apply {
        "APETAGEX".encodeToByteArray().copyInto(this, 0)
        putU32(8, 2000)
        putU32(12, 32)
        putU32(16, 0)
        putU32(20, 0)
    }

    private fun ByteArray.putU32(offset: Int, value: Int) {
        for (index in 0 until 4) this[offset + index] = (value ushr (8 * index)).toByte()
    }

    private class ByteArraySource(private val bytes: ByteArray) : RandomAccessByteSource {
        private var closed = false
        override val size: Long get() = bytes.size.toLong()

        override fun read(offset: Long, length: Int): ByteArray {
            if (closed) throw IOException("closed")
            require(offset >= 0 && length >= 0 && offset + length <= bytes.size)
            return bytes.copyOfRange(offset.toInt(), offset.toInt() + length)
        }

        override fun close() {
            closed = true
        }
    }
}
