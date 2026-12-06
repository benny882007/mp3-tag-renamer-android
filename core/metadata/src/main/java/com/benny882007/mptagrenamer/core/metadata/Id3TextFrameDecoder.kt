package com.benny882007.mptagrenamer.core.metadata

import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

/**
 * Strict decoder for the text payload of an ID3 text information frame.
 *
 * The first payload byte is the ID3 text-encoding marker. Decoding is performed
 * per frame and malformed input is reported instead of being silently replaced.
 * This class does not interpret frame IDs or special fields such as TCON.
 */
object Id3TextFrameDecoder {

    fun decode(payload: ByteArray, majorVersion: Int): Id3TextDecodeResult {
        if (majorVersion !in 2..4) {
            return Id3TextDecodeResult.UnsupportedEncoding(-1, majorVersion)
        }
        if (payload.isEmpty()) {
            return Id3TextDecodeResult.InvalidSequence("Missing text encoding byte")
        }

        val encoding = payload[0].toInt() and 0xff
        val data = payload.copyOfRange(1, payload.size)

        return when (encoding) {
            ENCODING_ISO_8859_1 -> decodeSingleByte(data, StandardCharsets.ISO_8859_1)
            ENCODING_UTF16_BOM -> decodeUtf16WithBom(data)
            ENCODING_UTF16_BE -> {
                if (majorVersion != 4) {
                    Id3TextDecodeResult.UnsupportedEncoding(encoding, majorVersion)
                } else {
                    decodeUtf16Segments(data, bigEndian = true, bomRequired = false)
                }
            }
            ENCODING_UTF8 -> {
                if (majorVersion != 4) {
                    Id3TextDecodeResult.UnsupportedEncoding(encoding, majorVersion)
                } else {
                    decodeSingleByte(data, StandardCharsets.UTF_8)
                }
            }
            else -> Id3TextDecodeResult.UnsupportedEncoding(encoding, majorVersion)
        }
    }

    private fun decodeSingleByte(
        data: ByteArray,
        charset: java.nio.charset.Charset
    ): Id3TextDecodeResult {
        val segments = splitSingleByteStrings(data)
        return decodeSegments(segments) { segment -> decodeStrict(segment, charset) }
    }

    private fun decodeUtf16WithBom(data: ByteArray): Id3TextDecodeResult {
        if (data.size < 2) {
            return Id3TextDecodeResult.InvalidSequence("UTF-16 text is missing its BOM")
        }
        val bigEndian = when {
            data[0] == 0xfe.toByte() && data[1] == 0xff.toByte() -> true
            data[0] == 0xff.toByte() && data[1] == 0xfe.toByte() -> false
            else -> return Id3TextDecodeResult.InvalidSequence("UTF-16 text has an invalid or missing BOM")
        }
        return decodeUtf16Segments(data, bigEndian, bomRequired = true)
    }

    private fun decodeUtf16Segments(
        data: ByteArray,
        bigEndian: Boolean,
        bomRequired: Boolean
    ): Id3TextDecodeResult {
        val segments = try {
            splitUtf16Strings(data)
        } catch (error: TextDecodingException) {
            return Id3TextDecodeResult.InvalidSequence(error.message ?: "Malformed UTF-16 text")
        }
        val charset = if (bigEndian) StandardCharsets.UTF_16BE else StandardCharsets.UTF_16LE

        return try {
            Id3TextDecodeResult.Decoded(segments.mapIndexed { index, original ->
                var segment = original
                val hasBigEndianBom = segment.size >= 2 &&
                    segment[0] == 0xfe.toByte() && segment[1] == 0xff.toByte()
                val hasLittleEndianBom = segment.size >= 2 &&
                    segment[0] == 0xff.toByte() && segment[1] == 0xfe.toByte()
                val hasBom = hasBigEndianBom || hasLittleEndianBom

                if (bomRequired) {
                    if (hasBom) {
                        if (hasBigEndianBom != bigEndian) {
                            throw TextDecodingException("UTF-16 BOM changes byte order within one frame")
                        }
                        segment = segment.copyOfRange(2, segment.size)
                    } else if (index == 0) {
                        throw TextDecodingException("UTF-16 text is missing its BOM")
                    }
                } else if (hasBom) {
                    throw TextDecodingException("UTF-16BE encoding must not include a BOM")
                }

                decodeStrict(segment, charset)
            })
        } catch (error: TextDecodingException) {
            Id3TextDecodeResult.InvalidSequence(error.message ?: "Malformed UTF-16 text")
        }
    }

    private fun splitSingleByteStrings(data: ByteArray): List<ByteArray> {
        val result = mutableListOf<ByteArray>()
        var start = 0
        data.forEachIndexed { index, byte ->
            if (byte == 0.toByte()) {
                result += data.copyOfRange(start, index)
                start = index + 1
            }
        }
        if (start < data.size || result.isEmpty()) {
            result += data.copyOfRange(start, data.size)
        }
        return result
    }

    private fun splitUtf16Strings(data: ByteArray): List<ByteArray> {
        if (data.size % 2 != 0) {
            throw TextDecodingException("UTF-16 text has an odd number of bytes")
        }
        val result = mutableListOf<ByteArray>()
        var start = 0
        var offset = 0
        while (offset + 1 < data.size) {
            if (data[offset] == 0.toByte() && data[offset + 1] == 0.toByte()) {
                result += data.copyOfRange(start, offset)
                start = offset + 2
                offset += 2
            } else {
                offset += 2
            }
        }
        if (start < data.size || result.isEmpty()) {
            result += data.copyOfRange(start, data.size)
        }
        return result
    }

    private inline fun decodeSegments(
        segments: List<ByteArray>,
        decode: (ByteArray) -> String
    ): Id3TextDecodeResult {
        return try {
            Id3TextDecodeResult.Decoded(segments.map(decode))
        } catch (error: TextDecodingException) {
            Id3TextDecodeResult.InvalidSequence(error.message ?: "Malformed encoded text")
        }
    }

    private fun decodeStrict(
        bytes: ByteArray,
        charset: java.nio.charset.Charset
    ): String {
        val decoder = charset.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return try {
            decoder.decode(ByteBuffer.wrap(bytes)).toString()
        } catch (error: java.nio.charset.CharacterCodingException) {
            throw TextDecodingException(error.message ?: "Malformed encoded text", error)
        }
    }

    private class TextDecodingException(
        message: String,
        cause: Throwable? = null
    ) : Exception(message, cause)

    private const val ENCODING_ISO_8859_1 = 0
    private const val ENCODING_UTF16_BOM = 1
    private const val ENCODING_UTF16_BE = 2
    private const val ENCODING_UTF8 = 3
}

sealed interface Id3TextDecodeResult {
    data class Decoded(val values: List<String>) : Id3TextDecodeResult
    data class UnsupportedEncoding(val encodingByte: Int, val majorVersion: Int) : Id3TextDecodeResult
    data class InvalidSequence(val reason: String) : Id3TextDecodeResult
}
