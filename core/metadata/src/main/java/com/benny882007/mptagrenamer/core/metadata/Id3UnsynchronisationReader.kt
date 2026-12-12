package com.benny882007.mptagrenamer.core.metadata

import java.io.ByteArrayOutputStream

/**
 * Streaming ID3v2.3 unsynchronisation view over a bounded physical source range.
 *
 * The reader removes only inserted 0x00 bytes following 0xff when the following
 * physical byte is 0x00 or has its three most significant bits set. Physical
 * reads are cached in bounded 4 KiB blocks; the complete tag or frame payload is
 * never buffered by this reader. The source remains owned by the caller.
 */
internal class Id3UnsynchronisationReader(
    private val source: RandomAccessByteSource,
    startOffset: Long,
    private val endOffset: Long
) {
    var physicalOffset: Long = startOffset
        private set

    /** Physical source offset of the most recently returned logical byte. */
    var lastLogicalByteStartOffset: Long? = null
        private set

    /** Value of the most recently returned logical byte. */
    var lastLogicalByteValue: Int? = null
        private set

    private var previousLogicalByte: Int? = null
    private var bufferStart = -1L
    private var buffer = ByteArray(0)

    init {
        require(startOffset >= 0L)
        require(endOffset >= startOffset)
        require(endOffset <= source.size)
    }

    /** Returns the next logical byte, or null at the physical range boundary. */
    fun readByte(): Int? {
        if (physicalOffset >= endOffset) return null

        val current = readPhysicalByte(physicalOffset)
        val previous = previousLogicalByte

        if (previous == 0xff && current == 0x00) {
            if (physicalOffset + 1L >= endOffset) {
                // ID3v2.4 permits a protective zero as the final encoded frame byte
                // when the logical frame data ends in 0xff.
                physicalOffset++
                return null
            }
            val following = readPhysicalByte(physicalOffset + 1L)
            if (following == 0x00 || following >= 0xe0) {
                // Consume the inserted zero and the following original byte together.
                lastLogicalByteStartOffset = physicalOffset + 1L
                lastLogicalByteValue = following
                physicalOffset += 2L
                previousLogicalByte = following
                return following
            }
        }

        lastLogicalByteStartOffset = physicalOffset
        lastLogicalByteValue = current
        physicalOffset += 1L
        previousLogicalByte = current
        return current
    }

    /** Reads exactly [length] logical bytes, or fails if the physical range ends early. */
    fun readBytes(length: Int): ByteArray {
        require(length >= 0)
        return ByteArray(length) { index ->
            (readByte() ?: throw java.io.EOFException(
                "Unsynchronised ID3 stream ended after $index of $length logical bytes"
            )).toByte()
        }
    }

    /** Reads the remaining logical bytes up to this reader's physical boundary. */
    fun readAllBytes(): ByteArray {
        val output = ByteArrayOutputStream()
        while (true) {
            val next = readByte() ?: break
            output.write(next)
        }
        return output.toByteArray()
    }

    /** Skips [length] logical bytes without retaining their contents. */
    fun skipBytes(length: Long) {
        require(length >= 0L)
        var remaining = length
        while (remaining > 0L) {
            if (readByte() == null) {
                throw java.io.EOFException(
                    "Unsynchronised ID3 stream ended with $remaining logical bytes remaining"
                )
            }
            remaining--
        }
    }

    private fun readPhysicalByte(offset: Long): Int {
        if (offset < bufferStart || offset >= bufferStart + buffer.size) {
            bufferStart = offset
            val length = minOf(READ_BUFFER_SIZE.toLong(), endOffset - offset).toInt()
            buffer = source.read(offset, length)
        }
        return buffer[(offset - bufferStart).toInt()].toInt() and 0xff
    }

    private companion object {
        const val READ_BUFFER_SIZE = 4096
    }
}
