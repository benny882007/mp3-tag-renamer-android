package com.benny882007.mptagrenamer.core.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class AudioMetadataTest {
    @Test
    fun fieldsDistinguishAbsentFromPresentButEmpty() {
        val source = MetadataSource(version = Id3Version.V1, byteOffset = 100)

        val metadata = AudioMetadata(
            title = MetadataField(selected = MetadataFieldState.Empty(source))
        )

        assertEquals(MetadataFieldState.Absent, metadata.artist.selected)
        assertEquals(MetadataFieldState.Empty(source), metadata.title.selected)
        assertNotEquals(metadata.artist.selected, metadata.title.selected)
    }

    @Test
    fun decodedMultiValuesAndAlternativeSourcesArePreserved() {
        val v24Source = MetadataSource(
            version = Id3Version.V2_4,
            byteOffset = 42,
            frameId = "TPE1",
            frameIndex = 2,
            charsetName = "UTF-8"
        )
        val v1Source = MetadataSource(
            version = Id3Version.V1,
            byteOffset = 900,
            charsetName = "ISO-8859-1"
        )
        val selected = MetadataFieldState.Decoded(
            values = listOf("Artist One", "Artist Two"),
            source = v24Source
        )
        val alternative = MetadataFieldState.Decoded(
            values = listOf("Legacy Artist"),
            source = v1Source
        )

        val field = MetadataField(
            selected = selected,
            alternatives = listOf(alternative)
        )

        assertEquals(listOf("Artist One", "Artist Two"), (field.selected as MetadataFieldState.Decoded).values)
        assertEquals(v24Source, field.selected.source)
        assertEquals(listOf(alternative), field.alternatives)
    }

    @Test
    fun invalidUnsupportedAndAmbiguousLegacyStatesKeepProvenance() {
        val source = MetadataSource(
            version = Id3Version.V1,
            byteOffset = 128,
            charsetName = "ISO-8859-1"
        )

        assertEquals(
            source,
            MetadataFieldState.Invalid("Malformed byte sequence", source).source
        )
        assertEquals(
            source,
            MetadataFieldState.Unsupported("Unsupported encoding", source).source
        )
        assertEquals(
            "windows-1251",
            MetadataFieldState.AmbiguousLegacy("Тест", "windows-1251", source).charsetName
        )
    }

    @Test
    fun decodedStateRequiresAtLeastOneValue() {
        val source = MetadataSource(Id3Version.V2_4, byteOffset = 10, frameId = "TIT2")

        assertThrows(IllegalArgumentException::class.java) {
            MetadataFieldState.Decoded(emptyList(), source)
        }
    }

    @Test
    fun metadataTextRemainsUnicodeWithoutNormalization() {
        val samples = listOf(
            "Русский",
            "日本語",
            "العربية",
            "עברית",
            "हिन्दी",
            "한국어",
            "Français e\u0301",
            "🎵"
        )

        samples.forEach { sample ->
            val field = MetadataField(
                selected = MetadataFieldState.Decoded(
                    values = listOf(sample),
                    source = MetadataSource(Id3Version.V2_4, byteOffset = 10, frameId = "TIT2")
                )
            )
            assertEquals(sample, (field.selected as MetadataFieldState.Decoded).values.single())
        }
    }
}
