package com.benny882007.mptagrenamer.core.metadata

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Id3RawTagScannerTest {

    @Test
    fun scansV22FrameAndKeepsItsByteRange() {
        val tag = tag(2, frame22("TT2", byteArrayOf(0, 65)))
        val result = Id3RawTagScanner.scan(tag) as Id3ScanResult.Valid
        assertEquals(2, result.layout.majorVersion)
        assertEquals("TT2", result.layout.frames.single().id)
        assertEquals(18, result.layout.frames.single().rawEndOffset)
        assertEquals(tag.size, result.layout.audioDataStartOffset)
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
    fun acceptsZeroPaddingOnlyAtEnd() {
        val result = Id3RawTagScanner.scan(tag(4, frame34("TIT2", byteArrayOf(0, 65)) + byteArrayOf(0, 0, 0)))
        assertTrue(result is Id3ScanResult.Valid)
        assertEquals(22, (result as Id3ScanResult.Valid).layout.paddingStartOffset)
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
        val frame = frame34("TIT2", byteArrayOf(0, 65)).also { it[7] = 0x20 }
        assertTrue(Id3RawTagScanner.scan(tag(4, frame)) is Id3ScanResult.Rejected)
    }

    @Test
    fun rejectsUnsupportedTagLevelFlagsRatherThanNormalizingThem() {
        val bytes = tag(4, byteArrayOf()).also { it[5] = 0x40 }
        assertTrue(Id3RawTagScanner.scan(bytes) is Id3ScanResult.Rejected)
    }

    @Test
    fun distinguishesFilesWithoutId3Header() {
        assertEquals(Id3ScanResult.NotPresent, Id3RawTagScanner.scan("audio".toByteArray()))
    }


    @Test
    fun rejectsReservedFrameFlagBitsInV23AndV24() {
        val v23Frame = frame34("TIT2", byteArrayOf(0, 65)).also { it[8] = 0x01 }
        val v24Frame = frame34("TIT2", byteArrayOf(0, 65)).also { it[9] = 0x80 }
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

    private fun frame34(id: String, payload: ByteArray): ByteArray {
        val size = payload.size
        return id.toByteArray() + byteArrayOf(
            0, 0, 0, size.toByte(),
            0, 0
        ) + payload
    }
}
