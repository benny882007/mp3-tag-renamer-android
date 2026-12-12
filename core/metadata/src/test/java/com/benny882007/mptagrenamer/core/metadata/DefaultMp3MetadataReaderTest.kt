package com.benny882007.mptagrenamer.core.metadata

import java.io.EOFException
import java.io.IOException
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DefaultMp3MetadataReaderTest {

    @Test
    fun returnsBothTagResultsAndDecodedTextWithoutMergingThem() {
        val source = ByteArraySource(id3v2Tag() + id3v1Tag())
        val result = read(source) as MetadataReadResult.Success

        assertTrue(result.id3v1 is Id3v1TagReadResult.Found)
        val id3v2 = result.id3v2 as Id3v2ScanOutcome.Found
        assertEquals(listOf("TIT2"), id3v2.layout.frames.map { it.id })
        val decoded = id3v2.textFrames.single() as Id3TextFrameOutcome.Decoded
        assertEquals("TIT2", decoded.frame.id)
        assertEquals(listOf("A"), decoded.frame.values)
        assertFalse(source.closed)
    }

    @Test
    fun keepsPerFrameDecodingFailureAlongsideValidTextFrames() {
        val frames = frame34("TIT2", byteArrayOf(0, 65)) +
            frame34("TPE1", byteArrayOf(5, 66))
        val result = read(ByteArraySource(id3v2Tag(frames = frames))) as MetadataReadResult.Success
        val id3v2 = result.id3v2 as Id3v2ScanOutcome.Found

        assertEquals(listOf("TIT2", "TPE1"), id3v2.layout.frames.map { it.id })
        assertTrue(id3v2.textFrames[0] is Id3TextFrameOutcome.Decoded)
        assertTrue(id3v2.textFrames[1] is Id3TextFrameOutcome.Unsupported)
        assertEquals(2, id3v2.textFrames.size)
    }

    @Test
    fun preservesUnknownFrameRawRangeWithoutReadingItsPayload() {
        val rawPayload = ByteArray(64 * 1024) { (it % 251).toByte() }
        val frames = frame34("APIC", rawPayload) +
            frame34("TIT2", byteArrayOf(0, 65))
        val source = RecordingByteArraySource(id3v2Tag(frames = frames) + id3v1Tag())

        val result = read(source) as MetadataReadResult.Success
        val id3v2 = result.id3v2 as Id3v2ScanOutcome.Found
        val rawFrame = id3v2.layout.frames.first()

        assertEquals("APIC", rawFrame.id)
        assertEquals(rawPayload.size, rawFrame.payloadSize)
        assertEquals(rawFrame.payloadOffset + rawFrame.payloadSize, rawFrame.rawEndOffset)
        assertTrue(source.reads.none { (offset, length) ->
            offset < rawFrame.rawEndOffset &&
                offset + length > rawFrame.payloadOffset
        })

        // The layout is a source range, not an eagerly buffered payload.
        assertTrue(source.read(rawFrame.payloadOffset, rawFrame.payloadSize).contentEquals(rawPayload))
        assertTrue(!source.closed)
    }

    @Test
    fun retainsValidId3v1WhenId3v2HasUnsupportedFooter() {
        val unsupportedV2 = id3v2Tag(flags = 0x10)
        val result = read(ByteArraySource(unsupportedV2 + id3v1Tag()))
            as MetadataReadResult.Success

        assertTrue(result.id3v1 is Id3v1TagReadResult.Found)
        assertTrue(result.id3v2 is Id3v2ScanOutcome.Unsupported)
    }

    @Test
    fun exposesApeV2AsIndependentReadOutcome() {
        val bytes = ByteArray(64) + apeV2Footer()
        val result = read(ByteArraySource(bytes)) as MetadataReadResult.Success

        assertTrue(result.apeV2 is ApeV2ScanOutcome.Found)
        assertEquals(Id3v1TagReadResult.NotPresent, result.id3v1)
        assertEquals(Id3v2ScanOutcome.NotPresent, result.id3v2)
    }

    @Test
    fun retainsValidId3v2WhenId3v1TrailerIsMalformed() {
        val bytes = id3v2Tag() + ByteArray(256) { 0x55.toByte() } +
            malformedApeV2Footer()
        val result = read(ByteArraySource(bytes)) as MetadataReadResult.Success

        assertEquals(Id3v1TagReadResult.NotPresent, result.id3v1)
        assertTrue(result.apeV2 is ApeV2ScanOutcome.Malformed)
        assertTrue(result.id3v2 is Id3v2ScanOutcome.Found)
    }

    @Test
    fun reportsBothTagsAbsentWhenNeitherIsPresent() {
        val result = read(ByteArraySource(ByteArray(256))) as MetadataReadResult.Success

        assertEquals(Id3v1TagReadResult.NotPresent, result.id3v1)
        assertEquals(Id3v2ScanOutcome.NotPresent, result.id3v2)
    }

    @Test
    fun classifiesAccessAndRandomAccessFailures() {
        val cases = listOf(
            SecurityException("denied") to MetadataReadFailure.AccessDenied,
            UnsupportedRandomAccessException("not seekable", IOException("provider pipe")) to
                MetadataReadFailure.UnsupportedRandomAccess,
            UnsupportedOperationException("legacy not seekable") to
                MetadataReadFailure.UnsupportedRandomAccess,
            EOFException("source shortened during read") to MetadataReadFailure.UnexpectedEndOfSource,
            IOException("read failed") to MetadataReadFailure.IoError
        )

        cases.forEach { (error, expected) ->
            val result = read(ThrowingSource(error)) as MetadataReadResult.Failure
            assertEquals(expected, result.reason)
        }
    }

    private fun read(source: RandomAccessByteSource): MetadataReadResult =
        runSuspend { DefaultMp3MetadataReader().read(source) }

    private fun id3v2Tag(flags: Int = 0, frames: ByteArray = frame34("TIT2", byteArrayOf(0, 65))): ByteArray {
        val size = frames.size
        return byteArrayOf(
            'I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(),
            4, 0, flags.toByte(),
            ((size ushr 21) and 0x7f).toByte(),
            ((size ushr 14) and 0x7f).toByte(),
            ((size ushr 7) and 0x7f).toByte(),
            (size and 0x7f).toByte()
        ) + frames
    }

    private fun frame34(id: String, payload: ByteArray): ByteArray {
        val size = payload.size
        return id.toByteArray(Charsets.US_ASCII) + byteArrayOf(
            ((size ushr 21) and 0x7f).toByte(),
            ((size ushr 14) and 0x7f).toByte(),
            ((size ushr 7) and 0x7f).toByte(),
            (size and 0x7f).toByte(),
            0,
            0
        ) + payload
    }

    private fun id3v1Tag(): ByteArray = ByteArray(128).apply {
        this[0] = 'T'.code.toByte()
        this[1] = 'A'.code.toByte()
        this[2] = 'G'.code.toByte()
    }

    private fun apeV2Footer(): ByteArray = ByteArray(32).apply {
        "APETAGEX".encodeToByteArray().copyInto(this, 0)
        putU32(8, 2000L)
        putU32(12, 32L)
        putU32(16, 0L)
        putU32(20, 0L)
    }

    private fun malformedApeV2Footer(): ByteArray = ByteArray(32).apply {
        "APETAGEX".encodeToByteArray().copyInto(this, 0)
        putU32(8, 2000L)
        putU32(12, 0xffff_ffffL)
        putU32(16, 0L)
        putU32(20, 0L)
    }

    private fun ByteArray.putU32(offset: Int, value: Long) {
        for (index in 0 until 4) this[offset + index] = (value ushr (8 * index)).toByte()
    }

    private class ByteArraySource(private val bytes: ByteArray) : RandomAccessByteSource {
        var closed = false
        override val size: Long get() = bytes.size.toLong()

        override fun read(offset: Long, length: Int): ByteArray {
            require(offset >= 0 && length >= 0)
            require(offset <= size && length.toLong() <= size - offset)
            return bytes.copyOfRange(offset.toInt(), offset.toInt() + length)
        }

        override fun close() {
            closed = true
        }
    }

    private class RecordingByteArraySource(
        private val bytes: ByteArray
    ) : RandomAccessByteSource {
        val reads = mutableListOf<Pair<Long, Int>>()
        var closed = false
        override val size: Long get() = bytes.size.toLong()

        override fun read(offset: Long, length: Int): ByteArray {
            require(offset >= 0 && length >= 0)
            require(offset <= size && length.toLong() <= size - offset)
            reads += offset to length
            return bytes.copyOfRange(offset.toInt(), offset.toInt() + length)
        }

        override fun close() {
            closed = true
        }
    }

    private class ThrowingSource(private val error: Exception) : RandomAccessByteSource {
        override val size: Long = 256
        override fun read(offset: Long, length: Int): ByteArray = throw error
        override fun close() = Unit
    }

    private fun runSuspend(block: suspend () -> MetadataReadResult): MetadataReadResult {
        var outcome: Result<MetadataReadResult>? = null
        block.startCoroutine(object : Continuation<MetadataReadResult> {
            override val context = EmptyCoroutineContext
            override fun resumeWith(result: Result<MetadataReadResult>) {
                outcome = result
            }
        })
        return checkNotNull(outcome).getOrThrow()
    }
}
