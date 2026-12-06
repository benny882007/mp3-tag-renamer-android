package com.benny882007.mptagrenamer.core.metadata

/**
 * Fail-closed structural scanner for a leading ID3v2 tag.
 *
 * This is deliberately not a decoder or writer. It records exact byte ranges so a future
 * raw-preserving writer can copy untouched frames verbatim. Unsupported tag-level features
 * are rejected instead of being normalized or silently discarded.
 */
object Id3RawTagScanner {

    fun scan(bytes: ByteArray): Id3ScanResult {
        // A non-ID3 file may be shorter than the ten-byte ID3 header. Check the signature
        // before treating a short input as a truncated ID3 header.
        if (bytes.size < 3 ||
            bytes[0] != 'I'.code.toByte() ||
            bytes[1] != 'D'.code.toByte() ||
            bytes[2] != '3'.code.toByte()
        ) return Id3ScanResult.NotPresent

        if (bytes.size < HEADER_SIZE) return Id3ScanResult.Rejected("Truncated ID3 header")

        val major = bytes[3].toInt() and 0xff
        val revision = bytes[4].toInt() and 0xff
        if (major !in 2..4 || revision == 0xff) {
            return Id3ScanResult.Rejected("Unsupported ID3 version")
        }

        val headerFlags = bytes[5].toInt() and 0xff
        if (headerFlags != 0) {
            return Id3ScanResult.Rejected("Tag-level flags/features are not supported by this scanner")
        }

        val tagPayloadSize = readSynchsafe(bytes, 6)
            ?: return Id3ScanResult.Rejected("Invalid synchsafe tag size")
        val tagEndLong = HEADER_SIZE.toLong() + tagPayloadSize.toLong()
        if (tagEndLong > bytes.size.toLong()) {
            return Id3ScanResult.Rejected("ID3 tag extends beyond input")
        }
        val tagEnd = tagEndLong.toInt()
        val frameHeaderSize = if (major == 2) V22_FRAME_HEADER_SIZE else V23_FRAME_HEADER_SIZE
        val frames = mutableListOf<Id3RawFrame>()
        var offset = HEADER_SIZE
        var paddingStart: Int? = null

        while (offset < tagEnd) {
            val first = bytes[offset].toInt() and 0xff
            if (first == 0) {
                if (!allZero(bytes, offset, tagEnd)) {
                    return Id3ScanResult.Rejected("Non-zero data found after padding begins")
                }
                paddingStart = offset
                offset = tagEnd
                break
            }

            if (tagEnd - offset < frameHeaderSize) {
                return Id3ScanResult.Rejected("Truncated frame header")
            }

            val idLength = if (major == 2) 3 else 4
            if (!validFrameId(bytes, offset, idLength)) {
                return Id3ScanResult.Rejected("Invalid frame identifier")
            }
            val frameId = String(bytes, offset, idLength, Charsets.US_ASCII)
            val sizeOffset = offset + idLength
            val frameSizeLong = when (major) {
                2 -> readUnsigned24(bytes, sizeOffset).toLong()
                3 -> readUnsigned32(bytes, sizeOffset)
                else -> (readSynchsafe(bytes, sizeOffset)
                    ?: return Id3ScanResult.Rejected("Invalid frame size for ID3v2.$major")).toLong()
            }
            if (frameSizeLong > Int.MAX_VALUE) {
                return Id3ScanResult.Rejected("Frame size exceeds supported in-memory range")
            }
            val frameSize = frameSizeLong.toInt()

            val flags = if (major == 2) 0 else
                ((bytes[offset + 8].toInt() and 0xff) shl 8) or
                    (bytes[offset + 9].toInt() and 0xff)

            if (major == 3 && !validV23Flags(flags)) {
                return Id3ScanResult.Rejected("Reserved ID3v2.3 frame flag bits are set")
            }
            if (major == 4 && !validV24Flags(flags)) {
                return Id3ScanResult.Rejected("Reserved ID3v2.4 frame flag bits are set")
            }

            val payloadOffset = offset + frameHeaderSize
            val frameEndLong = payloadOffset.toLong() + frameSize.toLong()
            if (frameEndLong > tagEnd.toLong()) {
                return Id3ScanResult.Rejected("Frame extends beyond ID3 tag")
            }
            val frameEnd = frameEndLong.toInt()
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
                tagSize = tagPayloadSize,
                tagEndOffset = tagEnd,
                audioDataStartOffset = tagEnd,
                frames = frames,
                paddingStartOffset = paddingStart
            )
        )
    }

    private fun readSynchsafe(bytes: ByteArray, offset: Int): Int? {
        if (offset < 0 || offset + 4 > bytes.size) return null
        var value = 0
        repeat(4) { index ->
            val byte = bytes[offset + index].toInt() and 0xff
            if ((byte and 0x80) != 0) return null
            value = (value shl 7) or byte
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

    private fun allZero(bytes: ByteArray, start: Int, end: Int): Boolean {
        for (index in start until end) if (bytes[index].toInt() != 0) return false
        return true
    }

    private const val HEADER_SIZE = 10
    private const val V22_FRAME_HEADER_SIZE = 6
    private const val V23_FRAME_HEADER_SIZE = 10
}

sealed interface Id3ScanResult {
    data class Valid(val layout: Id3RawTagLayout) : Id3ScanResult
    data class Rejected(val reason: String) : Id3ScanResult
    data object NotPresent : Id3ScanResult
}

data class Id3RawTagLayout(
    val majorVersion: Int,
    val revision: Int,
    val tagSize: Int,
    val tagEndOffset: Int,
    val audioDataStartOffset: Int,
    val frames: List<Id3RawFrame>,
    val paddingStartOffset: Int?
)

data class Id3RawFrame(
    val id: String,
    val headerOffset: Int,
    val payloadOffset: Int,
    val payloadSize: Int,
    /** Raw two-byte frame flags; zero for ID3v2.2. */
    val flags: Int,
    val rawEndOffset: Int
)
