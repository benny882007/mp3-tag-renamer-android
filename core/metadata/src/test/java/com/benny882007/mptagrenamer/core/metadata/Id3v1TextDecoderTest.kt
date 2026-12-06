package com.benny882007.mptagrenamer.core.metadata

import java.nio.charset.Charset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Id3v1TextDecoderTest {
    @Test
    fun decodesWindows1251WhenExplicitlySelected() {
        val charset = Charset.forName("windows-1251")
        val bytes = "Привет, мир!".toByteArray(charset) + byteArrayOf(0x20, 0x20)
        assertEquals(
            Id3v1TextDecodeResult.Decoded("Привет, мир!", charset.name()),
            Id3v1TextDecoder.decodeField(bytes, charset)
        )
    }

    @Test
    fun decodesWindows1254WhenExplicitlySelected() {
        val charset = Charset.forName("windows-1254")
        val text = "İstanbul, şarkı, ğ"
        assertEquals(
            Id3v1TextDecodeResult.Decoded(text, charset.name()),
            Id3v1TextDecoder.decodeField(text.toByteArray(charset), charset)
        )
    }

    @Test
    fun keepsIso88591AsTheDefault() {
        val bytes = byteArrayOf(0x63, 0x61, 0x66, 0xe9.toByte())
        assertEquals(
            Id3v1TextDecodeResult.Decoded("café", "ISO-8859-1"),
            Id3v1TextDecoder.decodeField(bytes)
        )
    }

    @Test
    fun trimsOnlyTrailingId3Padding() {
        val bytes = byteArrayOf(0x20, 0x41, 0x20, 0x20, 0)
        assertEquals(
            Id3v1TextDecodeResult.Decoded(" A", "ISO-8859-1"),
            Id3v1TextDecoder.decodeField(bytes)
        )
    }

    @Test
    fun canPreserveTrailingSpacesWhenRequested() {
        val bytes = byteArrayOf(0x41, 0x20)
        assertEquals(
            Id3v1TextDecodeResult.Decoded("A ", "ISO-8859-1"),
            Id3v1TextDecoder.decodeField(bytes, trimPadding = false)
        )
    }

    @Test
    fun charsetCatalogIncludesCommonLegacyCodePagesWhenAvailable() {
        assertNotNull(LegacyCharsetCatalog.resolve("windows-1251"))
        assertNotNull(LegacyCharsetCatalog.resolve("windows-1254"))
        assertTrue(LegacyCharsetCatalog.preferred().any { it.name().equals("windows-1251", true) })
        assertTrue(LegacyCharsetCatalog.preferred().any { it.name().equals("windows-1254", true) })
    }

    @Test
    fun availableCatalogIncludesEveryCharsetExposedByJvm() {
        val availableNames = LegacyCharsetCatalog.available().map { it.name().lowercase() }.toSet()
        val runtimeNames = Charset.availableCharsets().values.map { it.name().lowercase() }.toSet()
        assertTrue(availableNames.containsAll(runtimeNames))
    }

    @Test
    fun availableCatalogHasNoDuplicateCanonicalNames() {
        val names = LegacyCharsetCatalog.available().map { it.name().lowercase() }
        assertEquals(names.size, names.toSet().size)
    }

    @Test
    fun unknownCharsetIsNotSilentlyReplaced() {
        assertEquals(null, LegacyCharsetCatalog.resolve("not-a-real-charset"))
    }

    @Test
    fun emptyFieldDecodesToAnEmptyValue() {
        val result = Id3v1TextDecoder.decodeField(byteArrayOf(0, 0, 0))
        assertEquals(Id3v1TextDecodeResult.Decoded("", "ISO-8859-1"), result)
    }
}
