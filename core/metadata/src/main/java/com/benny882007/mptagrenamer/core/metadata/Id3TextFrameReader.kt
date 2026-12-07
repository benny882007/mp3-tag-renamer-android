package com.benny882007.mptagrenamer.core.metadata

/**
 * Reads ordinary ID3 text-information frames from a previously validated raw layout.
 *
 * Frame order and duplicates are preserved. Non-text frames are left untouched in the
 * raw layout. User-defined text frames (TXX/TXXX) are reported as unsupported until
 * their description/value structure has a dedicated parser.
 *
 * The payload limit is checked before reading, so an oversized frame is never allocated.
 * The caller retains ownership of [source].
 */
object Id3TextFrameReader {
    const val DEFAULT_MAX_TEXT_FRAME_PAYLOAD_BYTES = 1024 * 1024

    fun read(
        source: RandomAccessByteSource,
        layout: Id3RawTagLayout,
        maxTextFramePayloadBytes: Int = DEFAULT_MAX_TEXT_FRAME_PAYLOAD_BYTES
    ): List<Id3TextFrameOutcome> {
        require(maxTextFramePayloadBytes > 0) {
            "maxTextFramePayloadBytes must be positive"
        }

        return layout.frames.mapNotNull { frame ->
            if (!frame.id.startsWith("T")) return@mapNotNull null

            if (frame.id == "TXX" || frame.id == "TXXX") {
                return@mapNotNull Id3TextFrameOutcome.Unsupported(
                    frame.id,
                    frame.headerOffset,
                    "User-defined text frame requires description/value parsing"
                )
            }

            val transformedFlag = transformedFlagReason(layout.majorVersion, frame.flags)
            if (transformedFlag != null) {
                return@mapNotNull Id3TextFrameOutcome.Unsupported(
                    frame.id,
                    frame.headerOffset,
                    transformedFlag
                )
            }

            if (frame.payloadSize > maxTextFramePayloadBytes) {
                return@mapNotNull Id3TextFrameOutcome.Unsupported(
                    frame.id,
                    frame.headerOffset,
                    "Text frame payload exceeds configured limit"
                )
            }

            when (val decoded = Id3TextFrameDecoder.decode(
                source.read(frame.payloadOffset, frame.payloadSize),
                layout.majorVersion
            )) {
                is Id3TextDecodeResult.Decoded -> Id3TextFrameOutcome.Decoded(
                    Id3DecodedTextFrame(frame.id, frame.headerOffset, decoded.values)
                )
                is Id3TextDecodeResult.UnsupportedEncoding -> Id3TextFrameOutcome.Unsupported(
                    frame.id,
                    frame.headerOffset,
                    "Unsupported text encoding byte ${decoded.encodingByte} for ID3v2.${decoded.majorVersion}"
                )
                is Id3TextDecodeResult.InvalidSequence -> Id3TextFrameOutcome.Invalid(
                    frame.id,
                    frame.headerOffset,
                    decoded.reason
                )
            }
        }
    }

    private fun transformedFlagReason(majorVersion: Int, flags: Int): String? {
        val formatFlags = flags and 0xff
        val transformed = when (majorVersion) {
            2 -> 0
            3 -> formatFlags and 0xe0 // compression, encryption, grouping identity
            4 -> formatFlags and 0x4f // grouping, compression, encryption, unsync, DLI
            else -> return "Unsupported ID3 major version"
        }
        if (transformed == 0) return null

        val features = mutableListOf<String>()
        if (majorVersion == 3) {
            if ((transformed and 0x80) != 0) features += "compression"
            if ((transformed and 0x40) != 0) features += "encryption"
            if ((transformed and 0x20) != 0) features += "grouping"
        } else if (majorVersion == 4) {
            if ((transformed and 0x08) != 0) features += "compression"
            if ((transformed and 0x04) != 0) features += "encryption"
            if ((transformed and 0x40) != 0) features += "grouping"
            if ((transformed and 0x02) != 0) features += "unsynchronisation"
            if ((transformed and 0x01) != 0) features += "data length indicator"
        }
        return "Unsupported frame transformation(s): ${features.joinToString()}"
    }
}

data class Id3DecodedTextFrame(
    val id: String,
    val headerOffset: Long,
    val values: List<String>
)

sealed interface Id3TextFrameOutcome {
    data class Decoded(val frame: Id3DecodedTextFrame) : Id3TextFrameOutcome
    data class Unsupported(val id: String, val headerOffset: Long, val reason: String) :
        Id3TextFrameOutcome
    data class Invalid(val id: String, val headerOffset: Long, val reason: String) :
        Id3TextFrameOutcome
}
