package com.benny882007.mptagrenamer.core.metadata

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class Id3RawTagScannerTest {

    @Test
    fun scansV22FrameAndKeepsItsByteRange() {
        val tag = tag(2, frame22("TT2", byteArrayOf(0, 65)))
        val result = Id3RawTagScanner.scan(tag) as Id3ScanResult.Valid
        assertEquals(2, result.layout.majorVersion)
        assertEquals("TT2", result.layout.frames.single().id)
        assertEquals(18L, result.layout.frames.single().rawEndOffset)
        assertEquals(tag.size.toLong(), result.layout.audioDataStartOffset)
    }

    @Test
    fun scansV23AndV24FramesInOriginalOrder() {
        val frames = frame34("TIT2", byteArrayOf(0, 65)) + frame34("TPE1", byteArrayOf(0, 66))
        for (version in listOf(3, 4)) {
            val result = Id3RawTagScanner.scan(tag(version, frames)) as Id3ScanResult.Valid
            assertEquals(listOf("TIT2", "TPE1"), result.layout.frames.map { it.id })
        }
    }

    @Test
    fun acceptsV23FrameSizeAbove127AsBigEndianInteger() {
        val payload = ByteArray(130) { it.toByte() }
        val result = Id3RawTagScanner.scan(tag(3, frame34("TXXX", payload)))
            as Id3ScanResult.Valid
        assertEquals(130, result.layout.frames.single().payloadSize)
        assertEquals(tag(3, frame34("TXXX", payload)).size.toLong(), result.layout.tagEndOffset)
    }

    @Test
    fun preservesDuplicateFrameIdsAndTheirOrder() {
        val frames = frame34("TXXX", byteArrayOf(0, 65)) +
            frame34("TXXX", byteArrayOf(0, 66)) +
            frame34("TIT2", byteArrayOf(0, 67))
        val result = Id3RawTagScanner.scan(tag(4, frames)) as Id3ScanResult.Valid
        assertEquals(listOf("TXXX", "TXXX", "TIT2"), result.layout.frames.map { it.id })
        assertEquals(listOf(2, 2, 2), result.layout.frames.map { it.payloadSize })
    }

    @Test
    fun acceptsDefinedV24FrameFlagBitsWithoutInterpretingPayload() {
        val frame = frame34("TIT2", byteArrayOf(0, 65), statusFlags = 0x70, formatFlags = 0x4f)
        val result = Id3RawTagScanner.scan(tag(4, frame)) as Id3ScanResult.Valid
        assertEquals(0x704f, result.layout.frames.single().flags)
    }

    @Test
    fun acceptsZeroPaddingOnlyAtEnd() {
        val result = Id3RawTagScanner.scan(tag(4, frame34("TIT2", byteArrayOf(0, 65)) + byteArrayOf(0, 0, 0)))
        assertTrue(result is Id3ScanResult.Valid)
        assertEquals(22L, (result as Id3ScanResult.Valid).layout.paddingStartOffset)
    }

    @Test
    fun scansLargeFramePayloadWithoutReadingItIntoMemory() {
        val payload = ByteArray(128 * 1024) { 0x55 }
        val bytes = tag(4, frameV24("APIC", payload))
        val source = RecordingByteSource(bytes)

        val result = Id3RawTagScanner.scan(source) as Id3ScanResult.Valid

        assertEquals(payload.size, result.layout.frames.single().payloadSize)
        // The scanner reads the ID3/frame headers only; it skips the frame body by offset.
        assertTrue(source.reads.none { (offset, length) ->
            offset < result.layout.frames.single().rawEndOffset &&
                offset + length > result.layout.frames.single().payloadOffset
        })
        assertTrue(source.reads.all { it.second <= 4096 })
    }

    @Test
    fun rejectsTagWhenFrameCountExceedsConfiguredLimit() {
        val frames = frame34("TIT2", byteArrayOf()) +
            frame34("TPE1", byteArrayOf()) +
            frame34("TALB", byteArrayOf())

        val result = Id3RawTagScanner.scan(tag(4, frames), maxFrameCount = 2)

        assertTrue(result is Id3ScanResult.Rejected)
        assertEquals(
            "Frame count exceeds configured limit",
            (result as Id3ScanResult.Rejected).reason
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNonPositiveFrameCountLimit() {
        Id3RawTagScanner.scan(tag(4, byteArrayOf()), maxFrameCount = 0)
    }

    @Test
    fun acceptsPaddingAfterReachingConfiguredFrameCountLimit() {
        val frames = frame34("TIT2", byteArrayOf()) +
            frame34("TPE1", byteArrayOf())

        val result = Id3RawTagScanner.scan(
            tag(4, frames + byteArrayOf(0, 0)),
            maxFrameCount = 2
        )

        assertTrue(result is Id3ScanResult.Valid)
    }

    @Test
    fun sourceScannerPropagatesIoFailures() {
        val bytes = tag(4, frame34("TIT2", byteArrayOf(0, 65)))
        val source = object : RandomAccessByteSource {
            override val size: Long = bytes.size.toLong()
            override fun read(offset: Long, length: Int): ByteArray {
                if (offset == 10L) throw IOException("simulated read failure")
                return bytes.copyOfRange(offset.toInt(), offset.toInt() + length)
            }
            override fun close() = Unit
        }

        try {
            Id3RawTagScanner.scan(source)
            throw AssertionError("Expected IOException")
        } catch (expected: IOException) {
            assertEquals("simulated read failure", expected.message)
        }
    }

    @Test
    fun sourceScannerUsesLongOffsetsAndDoesNotCloseCallerOwnedSource() {
        val bytes = tag(4, frame34("TIT2", byteArrayOf(0, 65)))
        val source = RecordingByteSource(bytes)

        val result = Id3RawTagScanner.scan(source) as Id3ScanResult.Valid

        assertEquals(10L, result.layout.frames.single().headerOffset)
        assertTrue(!source.closed)
    }

    @Test
    fun rejectsNonZeroBytesAfterPaddingBegins() {
        val result = Id3RawTagScanner.scan(tag(4, byteArrayOf(0, 0, 1)))
        assertTrue(result is Id3ScanResult.Rejected)
    }

    @Test
    fun rejectsInvalidSynchsafeTagSize() {
        val bytes = tag(4, byteArrayOf()).also { it[6] = 0x80.toByte() }
        assertTrue(Id3RawTagScanner.scan(bytes) is Id3ScanResult.Rejected)
    }

    @Test
    fun rejectsFrameThatRunsPastTagBoundary() {
        // frame34 stores its frame size at bytes 4..7; the tag header is built afterwards.
        val frame = frame34("TIT2", byteArrayOf(0, 65)).also { it[7] = 0x20 }
        assertTrue(Id3RawTagScanner.scan(tag(4, frame)) is Id3ScanResult.Rejected)
    }

    @Test
    fun rejectsTruncatedFrameHeader() {
        val partialHeader = byteArrayOf(
            'T'.code.toByte(), 'I'.code.toByte(), 'T'.code.toByte(), '2'.code.toByte(),
            0, 0, 0
        )
        val result = Id3RawTagScanner.scan(tag(4, partialHeader))

        assertTrue(result is Id3ScanResult.Rejected)
        assertEquals("Truncated frame header", (result as Id3ScanResult.Rejected).reason)
    }

    @Test
    fun rejectsInvalidFrameIdentifier() {
        val result = Id3RawTagScanner.scan(tag(4, frame34("T!T2", byteArrayOf())))

        assertTrue(result is Id3ScanResult.Rejected)
        assertEquals("Invalid frame identifier", (result as Id3ScanResult.Rejected).reason)
    }

    @Test
    fun rejectsV24FrameSizeWithHighBitSet() {
        val frame = frame34("TIT2", byteArrayOf(0, 65)).also { it[4] = 0x80.toByte() }
        val result = Id3RawTagScanner.scan(tag(4, frame))

        assertTrue(result is Id3ScanResult.Rejected)
        assertEquals("Invalid frame size for ID3v2.4", (result as Id3ScanResult.Rejected).reason)
    }

    @Test
    fun rejectsV23FrameSizeAboveSupportedIntRange() {
        val frame = frame34("TIT2", byteArrayOf()).also {
            it[4] = 0x80.toByte()
            it[5] = 0
            it[6] = 0
            it[7] = 0
        }
        val result = Id3RawTagScanner.scan(tag(3, frame))

        assertTrue(result is Id3ScanResult.Rejected)
        assertEquals("Frame size exceeds supported range", (result as Id3ScanResult.Rejected).reason)
    }

    @Test
    fun skipsValidV23ExtendedHeaderAndPreservesAbsoluteFrameOffsets() {
        val extended = byteArrayOf(
            0, 0, 0, 6, // size excludes this four-byte field
            0, 0,       // flags
            0, 0, 0, 0  // declared padding
        )
        val frame = frame34("TIT2", byteArrayOf(0, 65))
        val bytes = tag(3, extended + frame).also { it[5] = 0x40 }

        val result = Id3RawTagScanner.scan(bytes) as Id3ScanResult.Valid

        assertEquals(20L, result.layout.frames.single().headerOffset)
        assertEquals(bytes.size.toLong(), result.layout.tagEndOffset)
    }

    @Test
    fun skipsValidV23ExtendedHeaderWithCrc() {
        val extended = byteArrayOf(
            0, 0, 0, 10,
            0x80.toByte(), 0,
            0, 0, 0, 0,
            0, 0, 0, 0
        )
        val bytes = tag(3, extended + frame34("TIT2", byteArrayOf(0, 65)))
            .also { it[5] = 0x40 }

        assertTrue(Id3RawTagScanner.scan(bytes) is Id3ScanResult.Valid)
    }

    @Test
    fun skipsValidV24ExtendedHeaderWithUpdateCrcAndRestrictionsFlags() {
        val extended = byteArrayOf(
            0, 0, 0, 15, // complete size
            1, 0x70,     // one flag byte, update + CRC + restrictions
            0,           // update: no data
            5, 0, 0, 0, 0, 0, // CRC: five synchsafe bytes
            1, 0          // restrictions: one byte
        )
        val bytes = tag(4, extended + frame34("TIT2", byteArrayOf(0, 65)))
            .also { it[5] = 0x40 }

        val result = Id3RawTagScanner.scan(bytes) as Id3ScanResult.Valid
        assertEquals(25L, result.layout.frames.single().headerOffset)
    }

    @Test
    fun rejectsMalformedExtendedHeaderLengthsAndPaddingDeclarations() {
        val badV23Size = tag(3, byteArrayOf(0, 0, 0, 5, 0, 0))
            .also { it[5] = 0x40 }
        val badV24Flags = tag(4, byteArrayOf(0, 0, 0, 6, 1, 0x08))
            .also { it[5] = 0x40 }
        val badPadding = tag(3, byteArrayOf(
            0, 0, 0, 6, 0, 0, 0, 0, 0, 1
        ) + byteArrayOf(0, 0)).also { it[5] = 0x40 }

        assertTrue(Id3RawTagScanner.scan(badV23Size) is Id3ScanResult.Rejected)
        assertTrue(Id3RawTagScanner.scan(badV24Flags) is Id3ScanResult.Rejected)
        assertTrue(Id3RawTagScanner.scan(badPadding) is Id3ScanResult.Rejected)
    }

    @Test
    fun scansV23TagLevelUnsynchronisationAndTracksLogicalAndPhysicalFrameSizes() {
        val logicalPayload = byteArrayOf(0, 65, 0xff.toByte(), 0xe1.toByte(), 66)
        val bytes = tagLevelUnsynchronisedV23(frame34("TIT2", logicalPayload))
        val result = Id3RawTagScanner.scan(bytes) as Id3ScanResult.Valid
        val frame = result.layout.frames.single()

        assertTrue(result.layout.tagUnsynchronised)
        assertEquals(5, frame.payloadSize)
        assertEquals(6, frame.physicalPayloadSize)
        assertEquals(bytes.size.toLong(), result.layout.tagEndOffset)

        val decoded = Id3TextFrameReader.read(
            ByteArraySourceForTest(bytes),
            result.layout
        ).single() as Id3TextFrameOutcome.Decoded
        assertEquals(listOf("AÿáB"), decoded.frame.values)
    }

    @Test
    fun scansV24TagLevelUnsynchronisationWithPhysicalFrameRanges() {
        val encodedPayload = byteArrayOf(0, 65, 0xff.toByte(), 0, 0xe1.toByte(), 66)
        val bytes = tag(4, frame34("TIT2", encodedPayload)).also { it[5] = 0x80.toByte() }

        val result = Id3RawTagScanner.scan(bytes) as Id3ScanResult.Valid
        val frame = result.layout.frames.single()

        assertTrue(result.layout.tagUnsynchronised)
        assertEquals(10L, frame.headerOffset)
        assertEquals(encodedPayload.size, frame.payloadSize)
        assertEquals(encodedPayload.size, frame.physicalPayloadSize)
        assertEquals(bytes.size.toLong(), result.layout.tagEndOffset)
    }

    @Test
    fun scansV24FrameLevelUnsynchronisationWithoutTagFlag() {
        val encodedPayload = byteArrayOf(0, 65, 0xff.toByte(), 0, 0xe1.toByte(), 66)
        val bytes = tag(4, frame34("TIT2", encodedPayload, formatFlags = 0x02))

        val result = Id3RawTagScanner.scan(bytes) as Id3ScanResult.Valid

        assertTrue(!result.layout.tagUnsynchronised)
        assertEquals(0x02, result.layout.frames.single().flags and 0xff)
        assertEquals(encodedPayload.size, result.layout.frames.single().physicalPayloadSize)
    }

    @Test
    fun scansV23UnsynchronisedExtendedHeaderAndPreservesAbsoluteOffsets() {
        val extendedHeader = byteArrayOf(
            0, 0, 0, 10,
            0x80.toByte(), 0,
            0, 0, 0, 0,
            0xff.toByte(), 0xe1.toByte(), 0, 0
        )
        val frame = frame34("TIT2", byteArrayOf(0, 65))
        val bytes = tagLevelUnsynchronisedV23(extendedHeader + frame).also {
            it[5] = 0xc0.toByte()
        }

        val result = Id3RawTagScanner.scan(bytes) as Id3ScanResult.Valid

        assertEquals(25L, result.layout.frames.single().headerOffset)
        assertEquals(bytes.size.toLong(), result.layout.tagEndOffset)
    }

    @Test
    fun countsV23UnsynchronisedPaddingInLogicalBytes() {
        val extendedHeader = byteArrayOf(
            0, 0, 0, 6,
            0, 0,
            0, 0, 0, 2
        )
        val frame = frame34("TIT2", byteArrayOf(0xff.toByte()))
        val bytes = tagLevelUnsynchronisedV23(extendedHeader + frame + byteArrayOf(0, 0))
            .also { it[5] = 0xc0.toByte() }

        val result = Id3RawTagScanner.scan(bytes) as Id3ScanResult.Valid

        assertEquals(1, result.layout.frames.single().payloadSize)
        assertEquals(2, result.layout.frames.single().physicalPayloadSize)
        assertEquals(32L, result.layout.paddingStartOffset)
        assertEquals(bytes.size.toLong(), result.layout.tagEndOffset)
    }

    @Test
    fun rejectsV23UnsynchronisedTagEndingWithFfWithoutPadding() {
        val bytes = tagLevelUnsynchronisedV23(
            frame34("TIT2", byteArrayOf(0xff.toByte()))
        )

        val result = Id3RawTagScanner.scan(bytes)

        assertTrue(result is Id3ScanResult.Rejected)
        assertTrue(
            (result as Id3ScanResult.Rejected).reason.contains("requires padding")
        )
    }

    @Test
    fun reportsVersionSpecificDefinedHeaderFeaturesAsUnsupported() {
        val cases = listOf(
            2 to 0x40, // ID3v2.2 compression
            2 to 0x80, // ID3v2.2 tag-level unsynchronisation remains unsupported
            4 to 0x10  // footer
        )

        cases.forEach { (version, flags) ->
            val bytes = tag(version, byteArrayOf()).also { it[5] = flags.toByte() }
            assertTrue(
                "version=$version flags=$flags",
                Id3RawTagScanner.scan(bytes) is Id3ScanResult.Unsupported
            )
        }
    }

    @Test
    fun acceptsExperimentalIndicatorBecauseItDoesNotChangeFrameLayout() {
        val bytes = tag(3, frame34("TIT2", byteArrayOf(0, 65))).also {
            it[5] = 0x20
        }

        assertTrue(Id3RawTagScanner.scan(bytes) is Id3ScanResult.Valid)
    }

    @Test
    fun rejectsReservedHeaderFlagBitsAsMalformed() {
        val v22 = tag(2, byteArrayOf()).also { it[5] = 0x20 }
        val v23 = tag(3, byteArrayOf()).also { it[5] = 0x10 }
        val v24 = tag(4, byteArrayOf()).also { it[5] = 0x08 }

        assertTrue(Id3RawTagScanner.scan(v22) is Id3ScanResult.Rejected)
        assertTrue(Id3RawTagScanner.scan(v23) is Id3ScanResult.Rejected)
        assertTrue(Id3RawTagScanner.scan(v24) is Id3ScanResult.Rejected)
    }

    @Test
    fun distinguishesFilesWithoutId3Header() {
        assertEquals(Id3ScanResult.NotPresent, Id3RawTagScanner.scan("audio".toByteArray()))
    }

    @Test
    fun rejectsReservedFrameFlagBitsInV23AndV24() {
        val v23Frame = frame34("TIT2", byteArrayOf(0, 65), formatFlags = 0x01)
        val v24Frame = frame34("TIT2", byteArrayOf(0, 65), formatFlags = 0x80)
        assertTrue(Id3RawTagScanner.scan(tag(3, v23Frame)) is Id3ScanResult.Rejected)
        assertTrue(Id3RawTagScanner.scan(tag(4, v24Frame)) is Id3ScanResult.Rejected)
    }

    @Test
    fun acceptsUnknownFrameAndPreservesItsOriginalPosition() {
        val payload = byteArrayOf(0x10, 0x20, 0x30)
        val frames = frame34("XZZZ", payload) + frame34("TIT2", byteArrayOf(0, 65))
        val result = Id3RawTagScanner.scan(tag(4, frames)) as Id3ScanResult.Valid
        assertEquals(listOf("XZZZ", "TIT2"), result.layout.frames.map { it.id })
        assertEquals(3, result.layout.frames.first().payloadSize)
    }

    private fun tagLevelUnsynchronisedV23(logicalPayload: ByteArray): ByteArray {
        val logicalTag = tag(3, logicalPayload)
        val encodedBody = mutableListOf<Byte>()
        for (index in logicalPayload.indices) {
            val current = logicalPayload[index].toInt() and 0xff
            encodedBody += logicalPayload[index]
            if (current == 0xff && index + 1 < logicalPayload.size) {
                val next = logicalPayload[index + 1].toInt() and 0xff
                if (next == 0x00 || next >= 0xe0) encodedBody += 0
            }
        }
        val result = logicalTag.copyOfRange(0, 10) + encodedBody.toByteArray()
        result[5] = 0x80.toByte()
        return result
    }

    private class ByteArraySourceForTest(private val bytes: ByteArray) : RandomAccessByteSource {
        override val size: Long get() = bytes.size.toLong()
        override fun read(offset: Long, length: Int): ByteArray {
            require(offset >= 0 && length >= 0 && offset <= size && length.toLong() <= size - offset)
            return bytes.copyOfRange(offset.toInt(), offset.toInt() + length)
        }
        override fun close() = Unit
    }

    private class RecordingByteSource(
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

        override fun close() { closed = true }
    }

    private fun tag(version: Int, payload: ByteArray): ByteArray {
        val size = payload.size
        return byteArrayOf(
            'I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(),
            version.toByte(), 0, 0,
            ((size ushr 21) and 0x7f).toByte(),
            ((size ushr 14) and 0x7f).toByte(),
            ((size ushr 7) and 0x7f).toByte(),
            (size and 0x7f).toByte()
        ) + payload
    }

    private fun frame22(id: String, payload: ByteArray): ByteArray {
        val size = payload.size
        return id.toByteArray() + byteArrayOf(
            ((size ushr 16) and 0xff).toByte(),
            ((size ushr 8) and 0xff).toByte(),
            (size and 0xff).toByte()
        ) + payload
    }

    private fun frameV24(id: String, payload: ByteArray): ByteArray {
        val size = payload.size
        return id.toByteArray() + byteArrayOf(
            ((size ushr 21) and 0x7f).toByte(),
            ((size ushr 14) and 0x7f).toByte(),
            ((size ushr 7) and 0x7f).toByte(),
            (size and 0x7f).toByte(),
            0,
            0
        ) + payload
    }

    private fun frame34(
        id: String,
        payload: ByteArray,
        statusFlags: Int = 0,
        formatFlags: Int = 0
    ): ByteArray {
        val size = payload.size
        return id.toByteArray() + byteArrayOf(
            ((size ushr 24) and 0xff).toByte(),
            ((size ushr 16) and 0xff).toByte(),
            ((size ushr 8) and 0xff).toByte(),
            (size and 0xff).toByte(),
            statusFlags.toByte(),
            formatFlags.toByte()
        ) + payload
    }
}
