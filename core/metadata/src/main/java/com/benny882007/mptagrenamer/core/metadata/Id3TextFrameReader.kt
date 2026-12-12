package com.benny882007.mptagrenamer.core.metadata

/**
 * Reads ID3 text-information frames from a previously validated raw layout.
 *
 * Frame order and duplicates are preserved. Non-text frames are left untouched in the
 * raw layout. TXX/TXXX are decoded into a description and one value.
 *
 * The payload limit is checked before reading, so an oversized frame is never allocated.
 * The caller retains ownership of [source].
 */
object Id3TextFrameReader {
    const val DEFAULT_MAX_TEXT_FRAME_PAYLOAD_BYTES = 1024 * 1024

    private val v22TextFrameIds = setOf(
        "TAL", "TBP", "TCM", "TCO", "TCP", "TCR", "TDA", "TDY", "TEN", "TFT", "TIM",
        "TT1", "TT2", "TT3", "TKE", "TLA", "TLE", "TMT", "TOA", "TOF", "TOL",
        "TOR", "TOT", "TP1", "TP2", "TP3", "TP4", "TPA", "TPB", "TRC", "TRD",
        "TRK", "TSI", "TSS", "TYE", "TXX"
    )

    private val v23TextFrameIds = setOf(
        "TALB", "TBPM", "TCOM", "TCON", "TCOP", "TDAT", "TDLY", "TENC", "TEXT",
        "TFLT", "TIME", "TIT1", "TIT2", "TIT3", "TKEY", "TLAN", "TLEN", "TMED",
        "TOAL", "TOFN", "TOLY", "TOPE", "TORY", "TOWN", "TPE1", "TPE2", "TPE3",
        "TPE4", "TPOS", "TPUB", "TRCK", "TRDA", "TRSN", "TRSO", "TSIZ", "TSRC",
        "TSSE", "TYER", "TXXX"
    )

    private val v24TextFrameIds = v23TextFrameIds + setOf(
        "TDEN", "TDOR", "TDRC", "TDRL", "TDTG", "TIPL", "TMCL", "TMOO", "TPRO", "TSOA",
        "TSOP", "TSOT", "TSST"
    )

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

            if (!isKnownTextFrame(frame.id, layout.majorVersion)) {
                return@mapNotNull Id3TextFrameOutcome.Unsupported(
                    frame.id,
                    frame.headerOffset,
                    "Unknown text frame identifier for ID3v2.${layout.majorVersion}"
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

            val payload = when {
                layout.tagUnsynchronised && layout.majorVersion == 3 ->
                    Id3UnsynchronisationReader(
                        source = source,
                        startOffset = frame.payloadOffset,
                        endOffset = frame.rawEndOffset
                    ).readBytes(frame.payloadSize)
                layout.majorVersion == 4 && (
                    layout.tagUnsynchronised || (frame.flags and V24_UNSYNCHRONISATION_FLAG) != 0
                ) -> Id3UnsynchronisationReader(
                    source = source,
                    startOffset = frame.payloadOffset,
                    endOffset = frame.rawEndOffset
                ).readAllBytes()
                else -> source.read(frame.payloadOffset, frame.payloadSize)
            }
            if (frame.id == "TXX" || frame.id == "TXXX") {
                return@mapNotNull decodeUserTextFrame(frame.id, frame.headerOffset, payload, layout.majorVersion)
            }

            when (val decoded = Id3TextFrameDecoder.decode(payload, layout.majorVersion)) {
                is Id3TextDecodeResult.Decoded -> Id3TextFrameOutcome.Decoded(
                    Id3DecodedTextFrame(
                        frame.id,
                        frame.headerOffset,
                        decoded.values,
                        decodedCharsetName(payload, layout.majorVersion)
                    )
                )
                is Id3TextDecodeResult.UnsupportedEncoding -> Id3TextFrameOutcome.Unsupported(
                    frame.id,
                    frame.headerOffset,
                    "Unsupported text encoding byte ${decoded.encodingByte} for ID3v2.${decoded.majorVersion}"
                )
                is Id3TextDecodeResult.InvalidSequence -> Id3TextFrameOutcome.Invalid(
                    frame.id,
                    frame.headerOffset,
                    decoded.reason,
                    decodedCharsetName(payload, layout.majorVersion)
                )
            }
        }
    }

    private fun decodedCharsetName(payload: ByteArray, majorVersion: Int): String? {
        val encoding = payload.firstOrNull()?.toInt()?.and(0xff) ?: return null
        return when (encoding) {
            0 -> "ISO-8859-1"
            1 -> when {
                payload.size < 3 -> null
                payload[1] == 0xfe.toByte() && payload[2] == 0xff.toByte() -> "UTF-16BE"
                payload[1] == 0xff.toByte() && payload[2] == 0xfe.toByte() -> "UTF-16LE"
                else -> null
            }
            2 -> if (majorVersion == 4) "UTF-16BE" else null
            3 -> if (majorVersion == 4) "UTF-8" else null
            else -> null
        }
    }

    private fun isKnownTextFrame(id: String, majorVersion: Int): Boolean =
        when (majorVersion) {
            2 -> id in v22TextFrameIds
            3 -> id in v23TextFrameIds
            4 -> id in v24TextFrameIds
            else -> false
        }

    private fun decodeUserTextFrame(
        id: String,
        headerOffset: Long,
        payload: ByteArray,
        majorVersion: Int
    ): Id3TextFrameOutcome {
        return when (val decoded = Id3TextFrameDecoder.decodeUserText(payload, majorVersion)) {
            is Id3TextDecodeResult.Decoded -> {
                if (decoded.values.size < 2) {
                    Id3TextFrameOutcome.Invalid(
                        id,
                        headerOffset,
                        "User-defined text frame is missing the description/value separator",
                        decodedCharsetName(payload, majorVersion)
                    )
                } else {
                    Id3TextFrameOutcome.DecodedUserText(
                        Id3DecodedUserTextFrame(
                            id = id,
                            headerOffset = headerOffset,
                            description = decoded.values.first(),
                            value = decoded.values[1],
                            charsetName = decodedCharsetName(payload, majorVersion)
                        )
                    )
                }
            }
            is Id3TextDecodeResult.UnsupportedEncoding -> Id3TextFrameOutcome.Unsupported(
                id,
                headerOffset,
                "Unsupported text encoding byte ${decoded.encodingByte} for ID3v2.${decoded.majorVersion}"
            )
            is Id3TextDecodeResult.InvalidSequence -> Id3TextFrameOutcome.Invalid(
                id,
                headerOffset,
                decoded.reason,
                decodedCharsetName(payload, majorVersion)
            )
        }
    }

    private fun transformedFlagReason(majorVersion: Int, flags: Int): String? {
        val formatFlags = flags and 0xff
        val transformed = when (majorVersion) {
            2 -> 0
            3 -> formatFlags and 0xe0 // compression, encryption, grouping identity
            4 -> formatFlags and 0x4d // grouping, compression, encryption, DLI; unsync is decoded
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
            if ((transformed and 0x01) != 0) features += "data length indicator"
        }
        return "Unsupported frame transformation(s): ${features.joinToString()}"
    }

    private companion object {
        const val V24_UNSYNCHRONISATION_FLAG = 0x02
    }
}

data class Id3DecodedTextFrame(
    val id: String,
    val headerOffset: Long,
    val values: List<String>,
    val charsetName: String? = null
)

data class Id3DecodedUserTextFrame(
    val id: String,
    val headerOffset: Long,
    val description: String,
    val value: String,
    val charsetName: String? = null
)

sealed interface Id3TextFrameOutcome {
    data class Decoded(val frame: Id3DecodedTextFrame) : Id3TextFrameOutcome
    data class DecodedUserText(val frame: Id3DecodedUserTextFrame) : Id3TextFrameOutcome
    data class Unsupported(val id: String, val headerOffset: Long, val reason: String) :
        Id3TextFrameOutcome
    data class Invalid(
        val id: String,
        val headerOffset: Long,
        val reason: String,
        val charsetName: String? = null
    ) : Id3TextFrameOutcome
}
