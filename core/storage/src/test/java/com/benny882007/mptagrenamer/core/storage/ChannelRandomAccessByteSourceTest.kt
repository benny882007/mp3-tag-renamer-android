package com.benny882007.mptagrenamer.core.storage

import com.benny882007.mptagrenamer.core.metadata.UnsupportedRandomAccessException
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.channels.SeekableByteChannel
import java.nio.file.Files
import java.nio.file.StandardOpenOption
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertSame
import org.junit.Test

class ChannelRandomAccessByteSourceTest {

    @Test
    fun readsExactRangesAndSupportsOutOfOrderAccess() {
        val file = Files.createTempFile("mp3-source", ".bin")
        try {
            Files.write(file, byteArrayOf(0, 1, 2, 3, 4, 5))
            ChannelRandomAccessByteSource(
                FileChannel.open(file, StandardOpenOption.READ)
            ).use { source ->
                assertEquals(6L, source.size)
                assertArrayEquals(byteArrayOf(3, 4), source.read(3, 2))
                assertArrayEquals(byteArrayOf(0, 1, 2), source.read(0, 3))
                assertArrayEquals(byteArrayOf(5), source.read(5, 1))
            }
        } finally {
            Files.deleteIfExists(file)
        }
    }

    @Test
    fun allowsEmptyReadAtEndOfDocument() {
        val file = Files.createTempFile("mp3-source", ".bin")
        try {
            Files.write(file, byteArrayOf(7, 8))
            ChannelRandomAccessByteSource(
                FileChannel.open(file, StandardOpenOption.READ)
            ).use { source ->
                assertArrayEquals(byteArrayOf(), source.read(2, 0))
            }
        } finally {
            Files.deleteIfExists(file)
        }
    }

    @Test
    fun rejectsNegativeAndOutOfRangeReads() {
        val file = Files.createTempFile("mp3-source", ".bin")
        try {
            Files.write(file, byteArrayOf(1, 2, 3))
            ChannelRandomAccessByteSource(
                FileChannel.open(file, StandardOpenOption.READ)
            ).use { source ->
                assertThrows(IllegalArgumentException::class.java) { source.read(-1, 1) }
                assertThrows(IllegalArgumentException::class.java) { source.read(0, -1) }
                assertThrows(IllegalArgumentException::class.java) { source.read(2, 2) }
                assertThrows(IllegalArgumentException::class.java) { source.read(4, 0) }
            }
        } finally {
            Files.deleteIfExists(file)
        }
    }

    @Test
    fun preservesSecurityExceptionDuringSeekabilityProbe() {
        val expected = SecurityException("permission denied")
        val actual = assertThrows(SecurityException::class.java) {
            probeSeekableChannel(FailingSeekableByteChannel(expected))
        }

        assertSame(expected, actual)
    }

    @Test
    fun preservesSecurityExceptionFromSizeProbe() {
        val expected = SecurityException("size denied")
        val actual = assertThrows(SecurityException::class.java) {
            probeSeekableChannel(
                FailingSeekableByteChannel(expected, failOnPosition = false)
            )
        }

        assertSame(expected, actual)
    }

    @Test
    fun classifiesExplicitUnsupportedOperationAsUnsupportedRandomAccess() {
        val expected = UnsupportedOperationException("random access is unsupported")
        val actual = assertThrows(UnsupportedRandomAccessException::class.java) {
            probeSeekableChannel(FailingSeekableByteChannel(expected))
        }

        assertSame(expected, actual.cause)
    }

    @Test
    fun preservesIoFailureDuringSeekabilityProbe() {
        val expected = IOException("temporary provider I/O failure")
        val actual = assertThrows(IOException::class.java) {
            probeSeekableChannel(FailingSeekableByteChannel(expected))
        }

        assertSame(expected, actual)
    }

    @Test
    fun preservesIoFailureFromSizeProbe() {
        val expected = IOException("size query failed")
        val actual = assertThrows(IOException::class.java) {
            probeSeekableChannel(
                FailingSeekableByteChannel(expected, failOnPosition = false)
            )
        }

        assertSame(expected, actual)
    }

    @Test
    fun rejectsReadsAfterClose() {
        val file = Files.createTempFile("mp3-source", ".bin")
        try {
            Files.write(file, byteArrayOf(1))
            val source = ChannelRandomAccessByteSource(
                FileChannel.open(file, StandardOpenOption.READ)
            )
            source.close()
            assertThrows(IOException::class.java) { source.read(0, 1) }
        } finally {
            Files.deleteIfExists(file)
        }
    }

    private class FailingSeekableByteChannel(
        private val failure: Exception,
        private val failOnPosition: Boolean = true
    ) : SeekableByteChannel {
        override fun read(dst: ByteBuffer): Int = throw failure
        override fun write(src: ByteBuffer): Int = throw failure
        override fun position(): Long = 0L
        override fun position(newPosition: Long): SeekableByteChannel {
            if (failOnPosition) throw failure
            return this
        }
        override fun size(): Long {
            if (!failOnPosition) throw failure
            return 0L
        }
        override fun truncate(size: Long): SeekableByteChannel = this
        override fun isOpen(): Boolean = true
        override fun close() = Unit
    }
}
