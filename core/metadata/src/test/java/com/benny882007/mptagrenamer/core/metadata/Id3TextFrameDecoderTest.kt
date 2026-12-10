package com.benny882007.mptagrenamer.core.metadata

import java.nio.charset.StandardCharsets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Id3TextFrameDecoderTest {

    @Test
    fun decodesIso88591ForV22AndV23() {
        val payload = byteArrayOf(0, 0x63, 0x61, 0x66, 0xe9.toByte())
        for (version in listOf(2, 3)) {
            assertEquals(
                Id3TextDecodeResult.Decoded(listOf("café")),
                Id3TextFrameDecoder.decode(payload, version)
            )
        }
    }

    @Test
    fun decodesUtf16WithLittleEndianBomForV23() {
        val text = "Привет"
        val payload = byteArrayOf(1, 0xff.toByte(), 0xfe.toByte()) +
            text.toByteArray(StandardCharsets.UTF_16LE)
        assertEquals(
            Id3TextDecodeResult.Decoded(listOf(text)),
            Id3TextFrameDecoder.decode(payload, 3)
        )
    }

    @Test
    fun ignoresTextAfterTerminatorForV23() {
        val encoded = "Artist".toByteArray(StandardCharsets.UTF_16LE) +
            byteArrayOf(0, 0) +
            "Guest".toByteArray(StandardCharsets.UTF_16LE)
        val payload = byteArrayOf(1, 0xff.toByte(), 0xfe.toByte()) + encoded
        assertEquals(
            Id3TextDecodeResult.Decoded(listOf("Artist")),
            Id3TextFrameDecoder.decode(payload, 3)
        )
    }

    @Test
    fun decodesMultipleUtf8ValuesForV24() {
        val payload = byteArrayOf(3) + "Artist\u0000Guest".toByteArray(StandardCharsets.UTF_8)
        assertEquals(
            Id3TextDecodeResult.Decoded(listOf("Artist", "Guest")),
            Id3TextFrameDecoder.decode(payload, 4)
        )
    }

    @Test
    fun decodesMultipleUtf16ValuesWithOneFrameBomForV24() {
        val encoded = "Исполнитель".toByteArray(StandardCharsets.UTF_16LE) +
            byteArrayOf(0, 0) +
            "Гость 🎵".toByteArray(StandardCharsets.UTF_16LE)
        val payload = byteArrayOf(1, 0xff.toByte(), 0xfe.toByte()) + encoded

        assertEquals(
            Id3TextDecodeResult.Decoded(listOf("Исполнитель", "Гость 🎵")),
            Id3TextFrameDecoder.decode(payload, 4)
        )
    }

    @Test
    fun decodesUtf16BigEndianForV24() {
        val text = "東京"
        val payload = byteArrayOf(2) + text.toByteArray(StandardCharsets.UTF_16BE)
        assertEquals(
            Id3TextDecodeResult.Decoded(listOf(text)),
            Id3TextFrameDecoder.decode(payload, 4)
        )
    }

    @Test
    fun rejectsBomWhenUtf16BeEncodingByteIsUsed() {
        val payload = byteArrayOf(2, 0xfe.toByte(), 0xff.toByte(), 0, 65)
        assertTrue(
            Id3TextFrameDecoder.decode(payload, 4) is Id3TextDecodeResult.InvalidSequence
        )
    }

    @Test
    fun rejectsByteOrderChangeBetweenUtf16Values() {
        val encoded = "A".toByteArray(StandardCharsets.UTF_16LE) +
            byteArrayOf(0, 0, 0xfe.toByte(), 0xff.toByte()) +
            "B".toByteArray(StandardCharsets.UTF_16BE)
        val payload = byteArrayOf(1, 0xff.toByte(), 0xfe.toByte()) + encoded
        assertTrue(
            Id3TextFrameDecoder.decode(payload, 4) is Id3TextDecodeResult.InvalidSequence
        )
    }

    @Test
    fun decodesUtf8ForV24IncludingSupplementaryCharacters() {
        val text = "日本語 🎵"
        val payload = byteArrayOf(3) + text.toByteArray(StandardCharsets.UTF_8)
        assertEquals(
            Id3TextDecodeResult.Decoded(listOf(text)),
            Id3TextFrameDecoder.decode(payload, 4)
        )
    }

    @Test
    fun decodesUnicodeScriptAndCombiningMarkMatrixAsUtf8ForV24() {
        val text = "Русский / café / 東京 / العربية / עברית / é / 🎵"
        val payload = byteArrayOf(3) + text.toByteArray(StandardCharsets.UTF_8)

        assertEquals(
            Id3TextDecodeResult.Decoded(listOf(text)),
            Id3TextFrameDecoder.decode(payload, 4)
        )
    }

    @Test
    fun decodesUnicodeScriptAndSupplementaryCharacterMatrixWithUtf16Bom() {
        val text = "Русский / café / 東京 / العربية / עברית / é / 🎵"
        val cases = listOf(
            Triple(3, byteArrayOf(1, 0xff.toByte(), 0xfe.toByte()) +
                text.toByteArray(StandardCharsets.UTF_16LE), text),
            Triple(4, byteArrayOf(1, 0xfe.toByte(), 0xff.toByte()) +
                text.toByteArray(StandardCharsets.UTF_16BE), text)
        )

        cases.forEach { (version, payload, expected) ->
            assertEquals(
                Id3TextDecodeResult.Decoded(listOf(expected)),
                Id3TextFrameDecoder.decode(payload, version)
            )
        }
    }

    @Test
    fun rejectsUtf8EncodingInV23() {
        val result = Id3TextFrameDecoder.decode(byteArrayOf(3, 65), 3)
        assertEquals(Id3TextDecodeResult.UnsupportedEncoding(3, 3), result)
    }

    @Test
    fun rejectsUtf16BeEncodingInV22() {
        val result = Id3TextFrameDecoder.decode(byteArrayOf(2, 0, 65), 2)
        assertEquals(Id3TextDecodeResult.UnsupportedEncoding(2, 2), result)
    }

    @Test
    fun rejectsUnknownEncodingByte() {
        val result = Id3TextFrameDecoder.decode(byteArrayOf(4, 65), 4)
        assertEquals(Id3TextDecodeResult.UnsupportedEncoding(4, 4), result)
    }

    @Test
    fun reportsMalformedUtf8InsteadOfReplacingIt() {
        val result = Id3TextFrameDecoder.decode(byteArrayOf(3, 0xc3.toByte(), 0x28), 4)
        assertTrue(result is Id3TextDecodeResult.InvalidSequence)
    }

    @Test
    fun reportsMissingUtf16Bom() {
        val result = Id3TextFrameDecoder.decode(byteArrayOf(1, 0, 65), 3)
        assertTrue(result is Id3TextDecodeResult.InvalidSequence)
    }

    @Test
    fun reportsOddLengthUtf16Data() {
        val result = Id3TextFrameDecoder.decode(
            byteArrayOf(1, 0xfe.toByte(), 0xff.toByte(), 0),
            4
        )
        assertTrue(result is Id3TextDecodeResult.InvalidSequence)
    }

    @Test
    fun reportsMissingEncodingMarker() {
        assertTrue(
            Id3TextFrameDecoder.decode(byteArrayOf(), 4) is Id3TextDecodeResult.InvalidSequence
        )
    }
}
