package com.benny882007.mptagrenamer.core.metadata

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.EOFException

class Id3UnsynchronisationReaderTest {
    @Test
    fun removesInsertedZeroBeforeBytesWithHighThreeBitsSet() {
        val reader = reader(0xff, 0x00, 0xe0, 0xff, 0x00, 0xf1)
        assertArrayEquals(
            byteArrayOf(0xff.toByte(), 0xe0.toByte(), 0xff.toByte(), 0xf1.toByte()),
            reader.readBytes(4)
        )
        assertEquals(6L, reader.physicalOffset)
    }

    @Test
    fun restoresOriginalFfZeroSequence() {
        val reader = reader(0xff, 0x00, 0x00, 0x41)
        assertArrayEquals(
            byteArrayOf(0xff.toByte(), 0x00, 0x41),
            reader.readBytes(3)
        )
        assertEquals(4L, reader.physicalOffset)
    }

    @Test
    fun doesNotRemoveZeroWhenItIsNotAnUnsynchronisationMarker() {
        val reader = reader(0xff, 0x00, 0x41)
        assertArrayEquals(
            byteArrayOf(0xff.toByte(), 0x00, 0x41),
            reader.readBytes(3)
        )
    }

    @Test
    fun skipsLogicalPayloadAndRetainsPhysicalBoundary() {
        val reader = reader(0x10, 0xff, 0x00, 0xe1, 0x20, 0x30)
        reader.skipBytes(3)
        assertEquals(4L, reader.physicalOffset)
        assertEquals(0x20, reader.readByte())
    }

    @Test
    fun readsOnlyWithinConfiguredPhysicalRange() {
        val reader = reader(0x10, 0xff, 0x00, 0xe1, 0x20, 0x30, start = 1, end = 5)
        assertArrayEquals(byteArrayOf(0xff.toByte(), 0xe1.toByte(), 0x20), reader.readBytes(3))
        assertEquals(5L, reader.physicalOffset)
        assertTrue(reader.readByte() == null)
    }

    @Test(expected = EOFException::class)
    fun rejectsLogicalReadPastRangeEnd() {
        reader(0xff, 0x00, 0xe1).readBytes(3)
    }

    private fun reader(
        vararg values: Int,
        start: Long = 0L,
        end: Long = values.size.toLong()
    ): Id3UnsynchronisationReader {
        val bytes = ByteArray(values.size) { values[it].toByte() }
        val source = object : RandomAccessByteSource {
            override val size: Long = bytes.size.toLong()
            override fun read(offset: Long, length: Int): ByteArray {
                require(offset >= 0 && length >= 0 && offset + length <= size)
                return bytes.copyOfRange(offset.toInt(), offset.toInt() + length)
            }
            override fun close() = Unit
        }
        return Id3UnsynchronisationReader(source, start, end)
    }
}
