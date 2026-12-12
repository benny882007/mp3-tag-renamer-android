package com.benny882007.mptagrenamer.core.metadata

/**
 * Structural scanner for an ID3v2.3 tag whose complete body is tag-level unsynchronised.
 *
 * The header size counts logical bytes after de-unsynchronisation. This scanner therefore
 * consumes exactly that many logical bytes while the reader tracks absolute physical offsets.
 * Frame payloads are streamed past in bounded reads and are never buffered by this scanner.
 */
internal object Id3V23UnsynchronisedTagScanner {

    fun scan(
        source: RandomAccessByteSource,
        logicalTagSize: Long,
        headerFlags: Int,
        revision: Int,
        maxFrameCount: Int
    ): Id3ScanResult {
        if (logicalTagSize > Int.MAX_VALUE.toLong()) {
            return Id3ScanResult.Rejected("ID3 tag size exceeds supported range")
        }
        val cursor = Id3UnsynchronisationReader(source, HEADER_SIZE.toLong(), source.size)
        var remaining = logicalTagSize

        val extendedHeader = if ((headerFlags and EXTENDED_HEADER_FLAG) != 0) {
            readExtendedHeader(cursor, remaining)
                ?: return Id3ScanResult.Rejected("Invalid ID3v2.3 extended header")
        } else {
            ExtendedHeaderResult(paddingSize = null, consumed = 0L)
        }
        remaining -= extendedHeader.consumed
        if (remaining < 0L) {
            return Id3ScanResult.Rejected("Extended header exceeds ID3 tag boundary")
        }

        val frames = mutableListOf<Id3RawFrame>()
        var pending: PendingFrame? = null
        var paddingStart: Long? = null
        var actualPaddingSize = 0L

        while (remaining > 0L) {
            val first = cursor.readByte()
                ?: return Id3ScanResult.Rejected("Truncated ID3v2.3 tag body")
            remaining--
            val logicalStart = cursor.lastLogicalByteStartOffset
                ?: return Id3ScanResult.Rejected("Unable to map logical ID3 byte to source")

            if (first == 0) {
                pending?.let { frames += it.finish(logicalStart) }
                pending = null
                paddingStart = logicalStart
                actualPaddingSize = 1L

                while (remaining > 0L) {
                    val chunkLength = minOf(PADDING_CHUNK_SIZE.toLong(), remaining).toInt()
                    val chunk = try {
                        cursor.readBytes(chunkLength)
                    } catch (_: java.io.EOFException) {
                        return Id3ScanResult.Rejected("Truncated ID3v2.3 padding")
                    }
                    if (chunk.any { it.toInt() != 0 }) {
                        return Id3ScanResult.Rejected("Non-zero data found after padding begins")
                    }
                    actualPaddingSize += chunkLength.toLong()
                    remaining -= chunkLength.toLong()
                }
                break
            }

            pending?.let { frames += it.finish(logicalStart) }
            pending = null

            if (frames.size >= maxFrameCount) {
                return Id3ScanResult.Rejected("Frame count exceeds configured limit")
            }
            if (remaining < V23_FRAME_HEADER_SIZE - 1L) {
                return Id3ScanResult.Rejected("Truncated frame header")
            }

            val rest = try {
                cursor.readBytes(V23_FRAME_HEADER_SIZE - 1)
            } catch (_: java.io.EOFException) {
                return Id3ScanResult.Rejected("Truncated frame header")
            }
            remaining -= (V23_FRAME_HEADER_SIZE - 1).toLong()
            val frameHeader = ByteArray(V23_FRAME_HEADER_SIZE)
            frameHeader[0] = first.toByte()
            rest.copyInto(frameHeader, destinationOffset = 1)

            if (!validFrameId(frameHeader, 0, 4)) {
                return Id3ScanResult.Rejected("Invalid frame identifier")
            }
            val frameId = String(frameHeader, 0, 4, Charsets.US_ASCII)
            val frameSizeLong = readUnsigned32(frameHeader, 4)
            if (frameSizeLong > Int.MAX_VALUE.toLong()) {
                return Id3ScanResult.Rejected("Frame size exceeds supported range")
            }
            if (frameSizeLong > remaining) {
                return Id3ScanResult.Rejected("Frame extends beyond ID3 tag")
            }

            val flags = ((frameHeader[8].toInt() and 0xff) shl 8) or
                (frameHeader[9].toInt() and 0xff)
            if (!validV23Flags(flags)) {
                return Id3ScanResult.Rejected("Reserved ID3v2.3 frame flag bits are set")
            }

            val payloadOffset = cursor.physicalOffset
            try {
                cursor.skipBytes(frameSizeLong)
            } catch (_: java.io.EOFException) {
                return Id3ScanResult.Rejected("Frame extends beyond ID3 tag")
            }
            remaining -= frameSizeLong

            pending = PendingFrame(
                id = frameId,
                headerOffset = logicalStart,
                payloadOffset = payloadOffset,
                payloadSize = frameSizeLong.toInt(),
                flags = flags
            )
        }

        pending?.let { frames += it.finish(cursor.physicalOffset) }

        if (paddingStart == null && cursor.lastLogicalByteValue == 0xff) {
            return Id3ScanResult.Rejected(
                "ID3v2.3 unsynchronised tag ending with 0xFF requires padding"
            )
        }

        if (extendedHeader.paddingSize != null &&
            actualPaddingSize != extendedHeader.paddingSize
        ) {
            return Id3ScanResult.Rejected(
                "Extended header padding size does not match tag padding"
            )
        }

        return Id3ScanResult.Valid(
            Id3RawTagLayout(
                majorVersion = 3,
                revision = revision,
                tagSize = logicalTagSize.toInt(),
                tagEndOffset = cursor.physicalOffset,
                audioDataStartOffset = cursor.physicalOffset,
                frames = frames,
                paddingStartOffset = paddingStart,
                tagUnsynchronised = true
            )
        )
    }

    private fun readExtendedHeader(
        cursor: Id3UnsynchronisationReader,
        remaining: Long
    ): ExtendedHeaderResult? {
        if (remaining < 4L) return null
        val sizeBytes = try {
            cursor.readBytes(4)
        } catch (_: java.io.EOFException) {
            return null
        }
        val extendedSize = readUnsigned32(sizeBytes, 0)
        if (extendedSize !in 6L..10L) return null
        val totalSize = 4L + extendedSize
        if (totalSize > remaining) return null

        val fields = try {
            cursor.readBytes(extendedSize.toInt())
        } catch (_: java.io.EOFException) {
            return null
        }
        val flags = ((fields[0].toInt() and 0xff) shl 8) or
            (fields[1].toInt() and 0xff)
        if ((flags and 0x7fff) != 0) return null
        val hasCrc = (flags and 0x8000) != 0
        if (extendedSize != if (hasCrc) 10L else 6L) return null

        val paddingSize = readUnsigned32(fields, 2)
        if (paddingSize > remaining - totalSize) return null
        return ExtendedHeaderResult(
            paddingSize = paddingSize,
            consumed = totalSize
        )
    }

    private data class ExtendedHeaderResult(
        val paddingSize: Long?,
        val consumed: Long
    )

    private data class PendingFrame(
        val id: String,
        val headerOffset: Long,
        val payloadOffset: Long,
        val payloadSize: Int,
        val flags: Int
    ) {
        fun finish(physicalEndOffset: Long) = Id3RawFrame(
            id = id,
            headerOffset = headerOffset,
            payloadOffset = payloadOffset,
            payloadSize = payloadSize,
            flags = flags,
            rawEndOffset = physicalEndOffset,
            physicalPayloadSize = (physicalEndOffset - payloadOffset).toInt()
        )
    }

    private fun validFrameId(bytes: ByteArray, offset: Int, length: Int): Boolean {
        for (index in offset until offset + length) {
            val value = bytes[index].toInt() and 0xff
            if (value !in 0x30..0x39 && value !in 0x41..0x5a) return false
        }
        return true
    }

    private fun validV23Flags(flags: Int): Boolean {
        val status = (flags ushr 8) and 0xff
        val format = flags and 0xff
        return (status and 0x1f) == 0 && (format and 0x1f) == 0
    }

    private fun readUnsigned32(bytes: ByteArray, offset: Int): Long =
        ((bytes[offset].toLong() and 0xff) shl 24) or
            ((bytes[offset + 1].toLong() and 0xff) shl 16) or
            ((bytes[offset + 2].toLong() and 0xff) shl 8) or
            (bytes[offset + 3].toLong() and 0xff)

    private const val HEADER_SIZE = 10
    private const val V23_FRAME_HEADER_SIZE = 10
    private const val EXTENDED_HEADER_FLAG = 0x40
    private const val PADDING_CHUNK_SIZE = 4096
}
