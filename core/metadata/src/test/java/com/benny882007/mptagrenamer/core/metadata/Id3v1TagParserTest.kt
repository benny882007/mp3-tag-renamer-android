package com.benny882007.mptagrenamer.core.metadata

import java.nio.charset.Charset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Id3v1TagParserTest {
    @Test
    fun parsesFixedWidthId3v1Fields() {
        val bytes = tagBytes().apply {
            putField(3, 30, "Title")
            putField(33, 30, "Artist")
            putField(63, 30, "Album")
            putField(93, 4, "1999")
            putField(97, 30, "Comment")
            this[127] = 17
        }
        val parsed = Id3v1TagParser.parse(bytes) as Id3v1TagParseResult.Parsed
        assertEquals(Id3v1TextDecodeResult.Decoded("Title", "ISO-8859-1"), parsed.tag.title)
        assertEquals(Id3v1TextDecodeResult.Decoded("Artist", "ISO-8859-1"), parsed.tag.artist)
        assertEquals(Id3v1TextDecodeResult.Decoded("Album", "ISO-8859-1"), parsed.tag.album)
        assertEquals(Id3v1TextDecodeResult.Decoded("1999", "ISO-8859-1"), parsed.tag.year)
        assertEquals(Id3v1TextDecodeResult.Decoded("Comment", "ISO-8859-1"), parsed.tag.comment)
        assertEquals(17, parsed.tag.genreIndex)
        assertEquals(null, parsed.tag.track)
    }

    @Test
    fun parsesId3v11TrackAndShorterComment() {
        val bytes = tagBytes()
        bytes[97] = 'N'.code.toByte()
        bytes[98] = 'o'.code.toByte()
        bytes[125] = 0
        bytes[126] = 7
        val parsed = Id3v1TagParser.parse(bytes) as Id3v1TagParseResult.Parsed
        assertEquals(7, parsed.tag.track)
        assertEquals(Id3v1TextDecodeResult.Decoded("No", "ISO-8859-1"), parsed.tag.comment)
    }

    @Test
    fun zeroTrackSeparatorWithoutTrackDoesNotClaimId3v11() {
        val bytes = tagBytes()
        for (index in 97 until 125) bytes[index] = 'C'.code.toByte()
        bytes[125] = 0
        bytes[126] = 0
        val parsed = Id3v1TagParser.parse(bytes) as Id3v1TagParseResult.Parsed
        assertEquals(null, parsed.tag.track)
        assertEquals("C".repeat(28), (parsed.tag.comment as Id3v1TextDecodeResult.Decoded).value)
    }

    @Test
    fun decodesLegacyCodePageWhenExplicitlySelected() {
        val charset = Charset.forName("windows-1251")
        val bytes = tagBytes()
        bytes.putField(3, 30, "Музыка".toByteArray(charset))
        val parsed = Id3v1TagParser.parse(bytes, charset) as Id3v1TagParseResult.Parsed
        assertEquals("Музыка", (parsed.tag.title as Id3v1TextDecodeResult.Decoded).value)
        assertEquals(charset.name(), parsed.tag.charsetName)
    }

    @Test
    fun defaultsToIso88591() {
        val bytes = tagBytes()
        bytes.putField(3, 30, "café".toByteArray(Charsets.ISO_8859_1))
        val parsed = Id3v1TagParser.parse(bytes) as Id3v1TagParseResult.Parsed
        assertEquals("café", (parsed.tag.title as Id3v1TextDecodeResult.Decoded).value)
    }

    @Test
    fun rejectsWrongTrailerLength() {
        assertEquals(Id3v1TagParseResult.InvalidSize(127), Id3v1TagParser.parse(ByteArray(127)))
    }

    @Test
    fun reportsMissingSignature() {
        assertEquals(Id3v1TagParseResult.NotPresent, Id3v1TagParser.parse(ByteArray(128)))
    }

    @Test
    fun preservesUnknownGenreAsUnsignedIndex() {
        val bytes = tagBytes()
        bytes[127] = 255.toByte()
        val parsed = Id3v1TagParser.parse(bytes) as Id3v1TagParseResult.Parsed
        assertEquals(255, parsed.tag.genreIndex)
    }

    private fun tagBytes() = ByteArray(128).apply {
        this[0] = 'T'.code.toByte()
        this[1] = 'A'.code.toByte()
        this[2] = 'G'.code.toByte()
    }

    private fun ByteArray.putField(offset: Int, width: Int, value: String) =
        putField(offset, width, value.toByteArray(Charsets.ISO_8859_1))

    private fun ByteArray.putField(offset: Int, width: Int, value: ByteArray) {
        value.copyInto(this, offset, endIndex = minOf(value.size, width))
    }
}
