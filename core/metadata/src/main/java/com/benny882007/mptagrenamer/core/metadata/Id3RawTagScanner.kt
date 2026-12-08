package com.benny882007.mptagrenamer.core.metadata

/**
 * Fail-closed structural scanner for a leading ID3v2 tag.
 *
 * The RandomAccessByteSource overload reads only headers and padding in bounded chunks.
 * Frame payloads are skipped by offset and are never copied into memory by this scanner.
 * Absolute offsets are Long to keep the raw layout contract safe for large sources. This scanner
 * currently recognizes only a leading ID3v2 tag at offset zero; it does not search for tags
 * after arbitrary leading data.
 *
 * This is deliberately not a decoder or writer. Unsupported tag-level features are rejected
 * instead of being normalized or silently discarded.
 */
object Id3RawTagScanner {

    /** Compatibility entry point for callers that already own the complete byte array. */
    fun scan(
        bytes: ByteArray,
        maxFrameCount: Int = DEFAULT_MAX_FRAME_COUNT
    ): Id3ScanResult = scan(ByteArrayRandomAccessByteSource(bytes), maxFrameCount)

    /**
     * Scans a leading ID3v2 tag without buffering the complete tag.
     *
     * I/O errors from [source] are propagated. The source remains owned by the caller.
     */
    fun scan(
        source: RandomAccessByteSource,
        maxFrameCount: Int = DEFAULT_MAX_FRAME_COUNT
    ): Id3ScanResult {
        require(maxFrameCount > 0) { "maxFrameCount must be positive" }
        val fileSize = source.size
        if (fileSize < SIGNATURE_SIZE) return Id3ScanResult.NotPresent

        val signature = source.read(0, SIGNATURE_SIZE)
        if (!hasId3Signature(signature)) return Id3ScanResult.NotPresent
        if (fileSize < HEADER_SIZE) return Id3ScanResult.Rejected("Truncated ID3 header")

        val header = source.read(0, HEADER_SIZE)
        val major = header[3].toInt() and 0xff
        val revision = header[4].toInt() and 0xff
        if (major !in 2..4 || revision == 0xff) {
            return Id3ScanResult.Rejected("Unsupported ID3 version")
        }

        val headerFlags = header[5].toInt() and 0xff
        val allowedHeaderFlags = when (major) {
            2 -> 0xc0 // unsynchronisation, compression
            3 -> 0xe0 // unsynchronisation, extended header, experimental
            else -> 0xf0 // v2.4 adds footer-present
        }
        if ((headerFlags and allowedHeaderFlags.inv()) != 0) {
            return Id3ScanResult.Rejected("Reserved ID3v2.$major header flag bits are set")
        }
        run {
            val features = mutableListOf<String>()
            if ((headerFlags and 0x80) != 0) features += "tag-level unsynchronisation"
            if (major == 2 && (headerFlags and 0x40) != 0) features += "ID3v2.2 compression"
            if (major >= 3 && (headerFlags and 0x40) != 0) features += "extended header"
            if (major == 4 && (headerFlags and 0x10) != 0) features += "footer"
            if (features.isNotEmpty()) {
                return Id3ScanResult.Unsupported(
                    "Unsupported ID3v2.$major tag feature(s): ${features.joinToString()}"
                )
            }
        }

        val tagPayloadSize = readSynchsafe(header, 6)
            ?: return Id3ScanResult.Rejected("Invalid synchsafe tag size")
        val tagEnd = HEADER_SIZE.toLong() + tagPayloadSize
        if (tagEnd > fileSize) {
            return Id3ScanResult.Rejected("ID3 tag extends beyond input")
        }

        val frameHeaderSize = if (major == 2) V22_FRAME_HEADER_SIZE else V23_FRAME_HEADER_SIZE
        val frames = mutableListOf<Id3RawFrame>()
        var offset = HEADER_SIZE.toLong()
        var paddingStart: Long? = null

        while (offset < tagEnd) {
            val first = source.read(offset, 1)[0].toInt() and 0xff
            if (first == 0) {
                if (!allZero(source, offset, tagEnd)) {
                    return Id3ScanResult.Rejected("Non-zero data found after padding begins")
                }
                paddingStart = offset
                offset = tagEnd
                break
            }

            if (frames.size >= maxFrameCount) {
                return Id3ScanResult.Rejected("Frame count exceeds configured limit")
            }
            if (tagEnd - offset < frameHeaderSize) {
                return Id3ScanResult.Rejected("Truncated frame header")
            }

            val frameHeader = source.read(offset, frameHeaderSize)
            val idLength = if (major == 2) 3 else 4
            if (!validFrameId(frameHeader, 0, idLength)) {
                return Id3ScanResult.Rejected("Invalid frame identifier")
            }
            val frameId = String(frameHeader, 0, idLength, Charsets.US_ASCII)
            val frameSizeLong = when (major) {
                2 -> readUnsigned24(frameHeader, idLength).toLong()
                3 -> readUnsigned32(frameHeader, idLength)
                else -> readSynchsafe(frameHeader, idLength)
                    ?: return Id3ScanResult.Rejected("Invalid frame size for ID3v2.$major")
            }
            // The tag-level synchsafe size is at most 256 MiB, so an individual frame
            // size is safely representable as Int after the enclosing-boundary check.
            if (frameSizeLong > Int.MAX_VALUE.toLong()) {
                return Id3ScanResult.Rejected("Frame size exceeds supported range")
            }
            val frameSize = frameSizeLong.toInt()

            val flags = if (major == 2) 0 else
                ((frameHeader[8].toInt() and 0xff) shl 8) or
                    (frameHeader[9].toInt() and 0xff)

            if (major == 3 && !validV23Flags(flags)) {
                return Id3ScanResult.Rejected("Reserved ID3v2.3 frame flag bits are set")
            }
            if (major == 4 && !validV24Flags(flags)) {
                return Id3ScanResult.Rejected("Reserved ID3v2.4 frame flag bits are set")
            }

            val payloadOffset = offset + frameHeaderSize
            val frameEnd = payloadOffset + frameSizeLong
            if (frameEnd > tagEnd) {
                return Id3ScanResult.Rejected("Frame extends beyond ID3 tag")
            }
            frames += Id3RawFrame(
                id = frameId,
                headerOffset = offset,
                payloadOffset = payloadOffset,
                payloadSize = frameSize,
                flags = flags,
                rawEndOffset = frameEnd
            )
            offset = frameEnd
        }

        if (offset != tagEnd) return Id3ScanResult.Rejected("ID3 frame region was not fully consumed")
        return Id3ScanResult.Valid(
            Id3RawTagLayout(
                majorVersion = major,
                revision = revision,
                tagSize = tagPayloadSize.toInt(),
                tagEndOffset = tagEnd,
                audioDataStartOffset = tagEnd,
                frames = frames,
                paddingStartOffset = paddingStart
            )
        )
    }

    private fun hasId3Signature(bytes: ByteArray): Boolean =
        bytes.size >= SIGNATURE_SIZE &&
            bytes[0] == 'I'.code.toByte() &&
            bytes[1] == 'D'.code.toByte() &&
            bytes[2] == '3'.code.toByte()

    private fun readSynchsafe(bytes: ByteArray, offset: Int): Long? {
        if (offset < 0 || offset + 4 > bytes.size) return null
        var value = 0L
        repeat(4) { index ->
            val byte = bytes[offset + index].toInt() and 0xff
            if ((byte and 0x80) != 0) return null
            value = (value shl 7) or byte.toLong()
        }
        return value
    }

    private fun readUnsigned24(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xff) shl 16) or
            ((bytes[offset + 1].toInt() and 0xff) shl 8) or
            (bytes[offset + 2].toInt() and 0xff)

    private fun readUnsigned32(bytes: ByteArray, offset: Int): Long =
        ((bytes[offset].toLong() and 0xff) shl 24) or
            ((bytes[offset + 1].toLong() and 0xff) shl 16) or
            ((bytes[offset + 2].toLong() and 0xff) shl 8) or
            (bytes[offset + 3].toLong() and 0xff)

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

    private fun validV24Flags(flags: Int): Boolean {
        val status = (flags ushr 8) and 0xff
        val format = flags and 0xff
        return (status and 0x8f) == 0 && (format and 0xb0) == 0
    }

    private fun allZero(source: RandomAccessByteSource, start: Long, end: Long): Boolean {
        var offset = start
        while (offset < end) {
            val length = minOf(PADDING_SCAN_CHUNK_SIZE.toLong(), end - offset).toInt()
            if (source.read(offset, length).any { it.toInt() != 0 }) return false
            offset += length
        }
        return true
    }

    private class ByteArrayRandomAccessByteSource(
        private val bytes: ByteArray
    ) : RandomAccessByteSource {
        override val size: Long get() = bytes.size.toLong()

        override fun read(offset: Long, length: Int): ByteArray {
            require(offset >= 0 && length >= 0)
            require(offset <= size && length.toLong() <= size - offset)
            return bytes.copyOfRange(offset.toInt(), offset.toInt() + length)
        }

        override fun close() = Unit
    }

    private const val SIGNATURE_SIZE = 3
    private const val HEADER_SIZE = 10
    private const val V22_FRAME_HEADER_SIZE = 6
    private const val V23_FRAME_HEADER_SIZE = 10
    private const val PADDING_SCAN_CHUNK_SIZE = 4096
    const val DEFAULT_MAX_FRAME_COUNT = 16_384
}

sealed interface Id3ScanResult {
    data class Valid(val layout: Id3RawTagLayout) : Id3ScanResult
    /** Structurally recognizable feature that this scanner intentionally does not parse. */
    data class Unsupported(val reason: String) : Id3ScanResult
    /** Malformed structure, invalid reserved bits, or violated bounds. */
    data class Rejected(val reason: String) : Id3ScanResult
    data object NotPresent : Id3ScanResult
}

data class Id3RawTagLayout(
    val majorVersion: Int,
    val revision: Int,
    val tagSize: Int,
    val tagEndOffset: Long,
    val audioDataStartOffset: Long,
    val frames: List<Id3RawFrame>,
    val paddingStartOffset: Long?
)

data class Id3RawFrame(
    val id: String,
    val headerOffset: Long,
    val payloadOffset: Long,
    val payloadSize: Int,
    val flags: Int,
    val rawEndOffset: Long
)
