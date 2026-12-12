package com.benny882007.mptagrenamer.core.templates

import com.benny882007.mptagrenamer.core.domain.AudioMetadata
import com.benny882007.mptagrenamer.core.domain.Id3Version
import com.benny882007.mptagrenamer.core.domain.MetadataField
import com.benny882007.mptagrenamer.core.domain.MetadataFieldState
import com.benny882007.mptagrenamer.core.domain.MetadataSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FilenameTemplateRendererTest {

    @Test
    fun rendersKnownFieldsAndPreservesUnicode() {
        val metadata = AudioMetadata(
            artist = decoded("Исполнитель"),
            title = decoded("夜の歌 🎵")
        )

        val result = render("{artist} - {title}", metadata)

        assertEquals("Исполнитель - 夜の歌 🎵", result.value)
        assertTrue(result.missingFields.isEmpty())
        assertTrue(result.warnings.isEmpty())
    }

    @Test
    fun includesOptionalSectionOnlyWhenAllItsFieldsAreAvailable() {
        val metadata = AudioMetadata(
            artist = decoded("Artist"),
            title = decoded("Song"),
            album = decoded("Album"),
            year = decoded("2024")
        )

        val template = "{artist} - {title}[ ({album}, {year})]"
        val included = render(template, metadata)
        val omitted = render(template, metadata.copy(year = absent()))

        assertEquals("Artist - Song (Album, 2024)", included.value)
        assertEquals("Artist - Song", omitted.value)
        assertEquals(1, omitted.omittedOptionalSections)
        assertEquals(listOf(FilenameTemplateField.Year), omitted.missingFields)
    }

    @Test
    fun missingRequiredFieldProducesEmptySegmentAndDiagnostic() {
        val result = render("{artist} - {title}", AudioMetadata(title = decoded("Song")))

        assertEquals(" - Song", result.value)
        assertEquals(listOf(FilenameTemplateField.Artist), result.missingFields)
    }

    @Test
    fun joinsMultiValueFieldsInTheirOriginalOrder() {
        val metadata = AudioMetadata(
            artist = decoded("Artist A", "Artist B"),
            title = decoded("Song")
        )

        assertEquals("Artist A, Artist B - Song", render("{artist} - {title}", metadata).value)
    }

    @Test
    fun rendersAmbiguousLegacyValueButReportsItsCharset() {
        val metadata = AudioMetadata(
            artist = MetadataField(
                MetadataFieldState.AmbiguousLegacy(
                    value = "Исполнитель",
                    charsetName = "windows-1251",
                    source = source()
                )
            )
        )

        val result = render("{artist}", metadata)

        assertEquals("Исполнитель", result.value)
        assertEquals(
            listOf(
                FilenameTemplateWarning.AmbiguousLegacyField(
                    FilenameTemplateField.Artist,
                    "windows-1251"
                )
            ),
            result.warnings
        )
    }

    @Test
    fun invalidAndUnsupportedFieldsAreMissingAndKeepDiagnostics() {
        val metadata = AudioMetadata(
            artist = MetadataField(MetadataFieldState.Invalid("Malformed text", source())),
            title = MetadataField(MetadataFieldState.Unsupported("Unsupported encoding", source()))
        )

        val result = render("{artist}-{title}", metadata)

        assertEquals("-", result.value)
        assertEquals(
            listOf(FilenameTemplateField.Artist, FilenameTemplateField.Title),
            result.missingFields
        )
        assertEquals(
            listOf(
                FilenameTemplateWarning.InvalidField(FilenameTemplateField.Artist, "Malformed text"),
                FilenameTemplateWarning.UnsupportedField(FilenameTemplateField.Title, "Unsupported encoding")
            ),
            result.warnings
        )
    }

    @Test
    fun padsTrackAndDiscNumbersAndPreservesTrackTotal() {
        val metadata = AudioMetadata(
            track = decoded("3/12"),
            disc = decoded("2")
        )

        val result = render("{disc:02}-{track:02}", metadata)

        assertEquals("02-03/12", result.value)
    }

    @Test
    fun preservesNonNumericTrackValueAndReportsSkippedFormatting() {
        val result = render("{track:02}", AudioMetadata(track = decoded("side-A")))

        assertEquals("side-A", result.value)
        assertEquals(
            listOf(
                FilenameTemplateWarning.NumberFormatNotApplied(
                    FilenameTemplateField.Track,
                    "side-A",
                    2
                )
            ),
            result.warnings
        )
    }

    @Test
    fun emptyAndAbsentFieldsAreBothUnavailable() {
        val metadata = AudioMetadata(
            artist = MetadataField(MetadataFieldState.Empty(source())),
            title = absent()
        )

        val result = render("{artist}[ - {title}]", metadata)

        assertEquals("", result.value)
        assertEquals(1, result.omittedOptionalSections)
        assertEquals(
            listOf(FilenameTemplateField.Artist, FilenameTemplateField.Title),
            result.missingFields
        )
        assertTrue(result.isBlank)
    }

    private fun render(source: String, metadata: AudioMetadata): FilenameTemplateRenderResult {
        val template = (FilenameTemplateParser.parse(source) as FilenameTemplateParseResult.Success).template
        return FilenameTemplateRenderer.render(template, metadata)
    }

    private fun decoded(vararg values: String) = MetadataField(
        MetadataFieldState.Decoded(values.toList(), source())
    )

    private fun absent() = MetadataField(MetadataFieldState.Absent)

    private fun source() = MetadataSource(Id3Version.V2_4, 10)
}
