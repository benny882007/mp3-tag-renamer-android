package com.benny882007.mptagrenamer.core.metadata

import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * Explicit legacy charset support for ID3v1 fields.
 *
 * ID3v1 has no charset marker. ISO-8859-1 is the format default, but real-world
 * files may contain bytes written in a local code page. The caller must choose
 * the charset; this class never guesses one.
 */
object Id3v1TextDecoder {
    /**
     * Decodes one fixed-width ID3v1 text field.
     *
     * ID3v1 fields are commonly padded with NUL or ASCII space bytes. Padding is
     * removed at the byte level before decoding, preserving all other bytes.
     */
    fun decodeField(
        bytes: ByteArray,
        charset: Charset = Charsets.ISO_8859_1,
        trimPadding: Boolean = true
    ): Id3v1TextDecodeResult {
        val content = if (trimPadding) trimTrailingPadding(bytes) else bytes
        val decoder = charset.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)

        return try {
            Id3v1TextDecodeResult.Decoded(
                decoder.decode(ByteBuffer.wrap(content)).toString(),
                charset.name()
            )
        } catch (error: java.nio.charset.CharacterCodingException) {
            Id3v1TextDecodeResult.InvalidSequence(
                error.message ?: ("Malformed " + charset.name() + " byte sequence"),
                charset.name()
            )
        }
    }

    private fun trimTrailingPadding(bytes: ByteArray): ByteArray {
        var end = bytes.size
        while (end > 0 && (bytes[end - 1] == 0.toByte() || bytes[end - 1] == 0x20.toByte())) {
            end--
        }
        return if (end == bytes.size) bytes else bytes.copyOfRange(0, end)
    }
}

object LegacyCharsetCatalog {
    private val preferredNames = listOf(
        "ISO-8859-1",
        "windows-1250", "windows-1251", "windows-1252", "windows-1253",
        "windows-1254", "windows-1255", "windows-1256", "windows-1257", "windows-1258",
        "KOI8-R", "KOI8-U", "IBM866",
        "Shift_JIS", "windows-31j", "EUC-JP", "GBK", "GB18030", "Big5",
        "EUC-KR", "windows-949", "UTF-8"
    )

    /** Common choices in stable UI order, filtered by runtime availability. */
    fun preferred(): List<Charset> = preferredNames.mapNotNull(::resolve)
        .distinctBy { it.name().lowercase() }

    /**
     * All charsets exposed by the current runtime. Common choices are listed
     * first for usability; remaining charsets are appended alphabetically.
     */
    fun available(): List<Charset> {
        val common = preferred()
        val runtime = Charset.availableCharsets().values.sortedBy { it.name() }
        return (common + runtime).distinctBy { it.name().lowercase() }
    }

    /** Accepts standard Java charset names and aliases; unknown names return null. */
    fun resolve(name: String): Charset? = try {
        Charset.forName(name)
    } catch (_: IllegalArgumentException) {
        null
    }
}

sealed interface Id3v1TextDecodeResult {
    data class Decoded(val value: String, val charsetName: String) : Id3v1TextDecodeResult
    data class InvalidSequence(val reason: String, val charsetName: String) : Id3v1TextDecodeResult
}
