package com.benny882007.mptagrenamer.core.metadata

import org.junit.Assert.assertTrue
import org.junit.Test

class Id3UnknownTextFrameTest {

    @Test
    fun leavesUnknownTextFramePayloadUnreadForEverySupportedVersion() {
        val cases = listOf(
            2 to frame22("TZZ", byteArrayOf(0, 65)),
            3 to frame34(3, "TZZZ", byteArrayOf(0, 65)),
            4 to frame34(4, "TZZZ", byteArrayOf(3, 65))
        )

        cases.forEach { (version, frame) ->
            val source = RecordingSource(tag(version, frame))
            val layout = (Id3RawTagScanner.scan(source) as Id3ScanResult.Valid).layout
            source.reads.clear()

            val result = Id3TextFrameReader.read(source, layout).single()

            assertTrue(result is Id3TextFrameOutcome.Unsupported)
            assertTrue((result as Id3TextFrameOutcome.Unsupported).reason.contains("Unknown"))
            assertTrue(source.reads.isEmpty())
        }
    }

    private class RecordingSource(private val bytes: ByteArray) : RandomAccessByteSource {
        val reads = mutableListOf<Pair<Long, Int>>()
        override val size: Long get() = bytes.size.toLong()
        override fun read(offset: Long, length: Int): ByteArray {
            reads += offset to length
            return bytes.copyOfRange(offset.toInt(), offset.toInt() + length)
        }
        override fun close() = Unit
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
        return id.toByteArray(Charsets.US_ASCII) + byteArrayOf(
            ((size ushr 16) and 0xff).toByte(),
            ((size ushr 8) and 0xff).toByte(),
            (size and 0xff).toByte()
        ) + payload
    }

    private fun frame34(version: Int, id: String, payload: ByteArray): ByteArray {
        val size = payload.size
        val sizeBytes = if (version == 4) {
            byteArrayOf(
                ((size ushr 21) and 0x7f).toByte(),
                ((size ushr 14) and 0x7f).toByte(),
                ((size ushr 7) and 0x7f).toByte(),
                (size and 0x7f).toByte()
            )
        } else {
            byteArrayOf(
                ((size ushr 24) and 0xff).toByte(),
                ((size ushr 16) and 0xff).toByte(),
                ((size ushr 8) and 0xff).toByte(),
                (size and 0xff).toByte()
            )
        }
        return id.toByteArray(Charsets.US_ASCII) + sizeBytes + byteArrayOf(0, 0) + payload
    }
}
