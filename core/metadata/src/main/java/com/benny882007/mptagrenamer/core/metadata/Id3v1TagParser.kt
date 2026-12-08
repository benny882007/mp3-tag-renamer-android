package com.benny882007.mptagrenamer.core.metadata

import java.nio.charset.Charset

/**
 * Parses the fixed 128-byte ID3v1 trailer.
 *
 * This parser deliberately exposes the numeric genre byte and comment separately;
 * it does not guess genre names or silently reinterpret malformed fields.
 */
object Id3v1TagParser {
    const val TAG_SIZE = 128

    fun parse(
        trailer: ByteArray,
        legacyCharset: Charset? = null
    ): Id3v1TagParseResult {
        if (trailer.size != TAG_SIZE) {
            return Id3v1TagParseResult.InvalidSize(trailer.size)
        }
        if (!trailer.copyOfRange(0, 3).contentEquals(TAG_SIGNATURE)) {
            return Id3v1TagParseResult.NotPresent
        }

        val charset = legacyCharset ?: Charsets.ISO_8859_1
        val commentStart: Int
        val commentLength: Int
        val track: Int?

        // ID3v1.1 stores a zero separator at comment byte 28 and track at byte 29.
        if (trailer[125] == 0.toByte() && trailer[126] != 0.toByte()) {
            commentStart = 97
            commentLength = 28
            track = trailer[126].toInt() and 0xff
        } else {
            commentStart = 97
            commentLength = 30
            track = null
        }

        return Id3v1TagParseResult.Parsed(
            tag = Id3v1Tag(
                title = decode(trailer, 3, 30, charset),
                artist = decode(trailer, 33, 30, charset),
                album = decode(trailer, 63, 30, charset),
                year = decode(trailer, 93, 4, charset),
                comment = decode(trailer, commentStart, commentLength, charset),
                track = track,
                genreIndex = trailer[127].toInt() and 0xff,
                charsetName = charset.name()
            )
        )
    }

    private fun decode(bytes: ByteArray, offset: Int, length: Int, charset: Charset) =
        Id3v1TextDecoder.decodeField(bytes.copyOfRange(offset, offset + length), charset)

    private val TAG_SIGNATURE = byteArrayOf('T'.code.toByte(), 'A'.code.toByte(), 'G'.code.toByte())
}

data class Id3v1Tag(
    val title: Id3v1TextDecodeResult,
    val artist: Id3v1TextDecodeResult,
    val album: Id3v1TextDecodeResult,
    val year: Id3v1TextDecodeResult,
    val comment: Id3v1TextDecodeResult,
    val track: Int?,
    /** Unsigned ID3 genre index. 255 and values beyond the published table stay numeric. */
    val genreIndex: Int,
    val charsetName: String
)

sealed interface Id3v1TagParseResult {
    data class Parsed(val tag: Id3v1Tag) : Id3v1TagParseResult
    data class InvalidSize(val actualSize: Int) : Id3v1TagParseResult
    data object NotPresent : Id3v1TagParseResult
}
