package com.benny882007.mptagrenamer.core.metadata

import com.benny882007.mptagrenamer.core.domain.Id3Version
import com.benny882007.mptagrenamer.core.domain.MetadataFieldState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MetadataResolverTest {

    @Test
    fun id3v2WinsPerFieldAndId3v1FillsOnlyMissingFields() {
        val result = success(
            id3v1 = legacyTag(title = "Legacy title", artist = "Legacy artist"),
            majorVersion = 4,
            frames = listOf(decoded("TIT2", 10, "Modern title"))
        )

        val metadata = MetadataResolver.resolve(result)

        assertDecoded(metadata.title.selected, "Modern title", Id3Version.V2_4, "TIT2")
        assertDecoded(metadata.artist.selected, "Legacy artist", Id3Version.V1, null)
    }

    @Test
    fun explicitEmptyId3v2FieldDoesNotResurrectId3v1Value() {
        val result = success(
            id3v1 = legacyTag(title = "Legacy title"),
            majorVersion = 4,
            frames = listOf(decoded("TIT2", 10, ""))
        )

        val metadata = MetadataResolver.resolve(result)

        assertTrue(metadata.title.selected is MetadataFieldState.Empty)
        assertEquals(1, metadata.title.alternatives.size)
        assertDecoded(metadata.title.alternatives.single(), "Legacy title", Id3Version.V1, null)
    }

    @Test
    fun invalidId3v2CandidateFallsBackButRemainsAnAlternative() {
        val invalid = Id3TextFrameOutcome.Invalid("TIT2", 10, "Invalid UTF-8")
        val result = success(
            id3v1 = legacyTag(title = "Legacy title"),
            majorVersion = 4,
            frames = listOf(invalid)
        )

        val field = MetadataResolver.resolve(result).title

        assertDecoded(field.selected, "Legacy title", Id3Version.V1, null)
        assertEquals(invalid.reason, (field.alternatives.single() as MetadataFieldState.Invalid).reason)
    }

    @Test
    fun unsupportedId3v2CandidateFallsBackToId3v1AndKeepsDiagnostic() {
        val unsupported = Id3TextFrameOutcome.Unsupported("TIT2", 10, "Unsupported encoding")
        val result = success(
            id3v1 = legacyTag(title = "Legacy title"),
            majorVersion = 4,
            frames = listOf(unsupported)
        )

        val field = MetadataResolver.resolve(result).title

        assertDecoded(field.selected, "Legacy title", Id3Version.V1, null)
        assertTrue(field.alternatives.single() is MetadataFieldState.Unsupported)
    }

    @Test
    fun firstDuplicateFrameWinsAndLaterValuesRemainAlternatives() {
        val result = success(
            majorVersion = 4,
            frames = listOf(
                decoded("TIT2", 10, "First"),
                decoded("TIT2", 30, "Second")
            )
        )

        val field = MetadataResolver.resolve(result).title

        assertDecoded(field.selected, "First", Id3Version.V2_4, "TIT2")
        assertDecoded(field.alternatives.single(), "Second", Id3Version.V2_4, "TIT2")
    }

    @Test
    fun id3v24RecordingTimePrecedesDeprecatedYearFrameRegardlessOfOrder() {
        val result = success(
            majorVersion = 4,
            frames = listOf(
                decoded("TYER", 10, "1998"),
                decoded("TDRC", 30, "2024-03")
            )
        )

        assertDecoded(MetadataResolver.resolve(result).year.selected, "2024-03", Id3Version.V2_4, "TDRC")
    }

    @Test
    fun multiValueTextFrameIsNotFlattened() {
        val result = success(
            majorVersion = 4,
            frames = listOf(
                Id3TextFrameOutcome.Decoded(
                    Id3DecodedTextFrame("TPE1", 10, listOf("Artist A", "Artist B"))
                )
            )
        )

        val field = MetadataResolver.resolve(result).artist.selected as MetadataFieldState.Decoded
        assertEquals(listOf("Artist A", "Artist B"), field.values)
    }

    @Test
    fun id3v1NonAsciiDefaultIsMarkedAmbiguousUnlessCharsetWasExplicit() {
        val result = success(id3v1 = legacyTag(title = "Café"))

        val defaultResolved = MetadataResolver.resolve(result).title.selected
        val explicitResolved = MetadataResolver.resolve(
            result,
            id3v1CharsetWasExplicit = true
        ).title.selected

        assertTrue(defaultResolved is MetadataFieldState.AmbiguousLegacy)
        assertDecoded(explicitResolved, "Café", Id3Version.V1, null)
    }

    @Test
    fun id3v1TrackAndGenreIndexResolveToReadableValues() {
        val result = success(id3v1 = legacyTag(track = 7, genreIndex = 17))
        val metadata = MetadataResolver.resolve(result)

        assertDecoded(metadata.track.selected, "7", Id3Version.V1, null)
        assertDecoded(metadata.genre.selected, "Rock", Id3Version.V1, null)
    }

    @Test
    fun id3v22FrameIdsAreMapped() {
        val result = success(
            majorVersion = 2,
            frames = listOf(
                decoded("TT2", 10, "Title"),
                decoded("TP1", 20, "Artist"),
                decoded("TYE", 30, "2001")
            )
        )

        val metadata = MetadataResolver.resolve(result)

        assertDecoded(metadata.title.selected, "Title", Id3Version.V2_2, "TT2")
        assertDecoded(metadata.artist.selected, "Artist", Id3Version.V2_2, "TP1")
        assertDecoded(metadata.year.selected, "2001", Id3Version.V2_2, "TYE")
    }

    @Test
    fun frameIndexPointsToOriginalTagFrameIncludingSkippedNonTextFrames() {
        val rawFrames = listOf(
            Id3RawFrame("APIC", 10, 20, 1, 0, 21),
            Id3RawFrame("TIT2", 21, 31, 2, 0, 33)
        )
        val result = MetadataReadResult.Success(
            id3v1 = Id3v1TagReadResult.NotPresent,
            id3v2 = Id3v2ScanOutcome.Found(
                layout = Id3RawTagLayout(
                    majorVersion = 4,
                    revision = 0,
                    tagSize = 23,
                    tagEndOffset = 33,
                    audioDataStartOffset = 33,
                    frames = rawFrames,
                    paddingStartOffset = null
                ),
                textFrames = listOf(decoded("TIT2", 21, "Title"))
            )
        )

        val selected = MetadataResolver.resolve(result).title.selected as MetadataFieldState.Decoded

        assertEquals(1, selected.source.frameIndex)
        assertEquals(21L, selected.source.byteOffset)
    }

    @Test
    fun diagnosticOutcomesKeepOriginalFrameIndexesAfterSkippedNonTextFrames() {
        val rawFrames = listOf(
            Id3RawFrame("APIC", 10, 20, 1, 0, 21),
            Id3RawFrame("TIT2", 21, 31, 2, 0, 33),
            Id3RawFrame("TPE1", 33, 43, 3, 0, 45)
        )
        val result = MetadataReadResult.Success(
            id3v1 = Id3v1TagReadResult.NotPresent,
            id3v2 = Id3v2ScanOutcome.Found(
                layout = Id3RawTagLayout(
                    majorVersion = 4,
                    revision = 0,
                    tagSize = 35,
                    tagEndOffset = 45,
                    audioDataStartOffset = 45,
                    frames = rawFrames,
                    paddingStartOffset = null
                ),
                textFrames = listOf(
                    Id3TextFrameOutcome.Invalid("TIT2", 21, "Invalid text"),
                    Id3TextFrameOutcome.Unsupported("TPE1", 33, "Unsupported encoding")
                )
            )
        )

        val metadata = MetadataResolver.resolve(result)
        val invalid = metadata.title.selected as MetadataFieldState.Invalid
        val unsupported = metadata.artist.selected as MetadataFieldState.Unsupported

        assertEquals(1, invalid.source.frameIndex)
        assertEquals(2, unsupported.source.frameIndex)
    }

    @Test
    fun invalidFrameRetainsKnownCharsetInFieldProvenance() {
        val result = success(
            majorVersion = 4,
            frames = listOf(
                Id3TextFrameOutcome.Invalid(
                    id = "TIT2",
                    headerOffset = 10,
                    reason = "Malformed UTF-8",
                    charsetName = "UTF-8"
                )
            )
        )

        val invalid = MetadataResolver.resolve(result).title.selected as MetadataFieldState.Invalid

        assertEquals("UTF-8", invalid.source.charsetName)
    }

    @Test
    fun id3v2CharsetIsRetainedInFieldProvenance() {
        val result = success(
            majorVersion = 4,
            frames = listOf(
                Id3TextFrameOutcome.Decoded(
                    Id3DecodedTextFrame("TIT2", 10, listOf("Title"), "UTF-8")
                )
            )
        )

        val field = MetadataResolver.resolve(result).title.selected as MetadataFieldState.Decoded
        assertEquals("UTF-8", field.source.charsetName)
    }

    @Test
    fun absentFieldsRemainAbsentWhenNeitherTagProvidesThem() {
        val metadata = MetadataResolver.resolve(success())

        assertEquals(MetadataFieldState.Absent, metadata.title.selected)
        assertEquals(MetadataFieldState.Absent, metadata.composer.selected)
    }

    @Test
    fun id3v23GenreReferencesAreNormalizedByResolver() {
        val result = success(
            majorVersion = 3,
            frames = listOf(decoded("TCON", 10, "(17)(8)"))
        )

        val genre = MetadataResolver.resolve(result).genre.selected as MetadataFieldState.Decoded

        assertEquals(listOf("Rock", "Jazz"), genre.values)
        assertEquals("TCON", genre.source.frameId)
        assertEquals(10L, genre.source.byteOffset)
    }

    @Test
    fun id3v24GenreNumericStringsAndKeywordsAreNormalizedByResolver() {
        val result = success(
            majorVersion = 4,
            frames = listOf(decoded("TCON", 10, "17", "RX", "CR", "Independent"))
        )

        val genre = MetadataResolver.resolve(result).genre.selected as MetadataFieldState.Decoded

        assertEquals(listOf("Rock", "Remix", "Cover", "Independent"), genre.values)
    }

    private fun success(
        id3v1: Id3v1TagReadResult = Id3v1TagReadResult.NotPresent,
        majorVersion: Int? = null,
        frames: List<Id3TextFrameOutcome> = emptyList()
    ): MetadataReadResult.Success {
        val id3v2 = if (majorVersion == null) {
            Id3v2ScanOutcome.NotPresent
        } else {
            Id3v2ScanOutcome.Found(
                layout = Id3RawTagLayout(
                    majorVersion = majorVersion,
                    revision = 0,
                    tagSize = 0,
                    tagEndOffset = 0,
                    audioDataStartOffset = 0,
                    frames = emptyList(),
                    paddingStartOffset = null
                ),
                textFrames = frames
            )
        }
        return MetadataReadResult.Success(id3v1, id3v2)
    }

    private fun legacyTag(
        title: String = "",
        artist: String = "",
        album: String = "",
        year: String = "",
        track: Int? = null,
        genreIndex: Int = 255
    ): Id3v1TagReadResult = Id3v1TagReadResult.Found(
        tag = Id3v1Tag(
            title = Id3v1TextDecodeResult.Decoded(title, "ISO-8859-1"),
            artist = Id3v1TextDecodeResult.Decoded(artist, "ISO-8859-1"),
            album = Id3v1TextDecodeResult.Decoded(album, "ISO-8859-1"),
            year = Id3v1TextDecodeResult.Decoded(year, "ISO-8859-1"),
            comment = Id3v1TextDecodeResult.Decoded("", "ISO-8859-1"),
            track = track,
            genreIndex = genreIndex,
            charsetName = "ISO-8859-1"
        ),
        offset = 100,
        layout = Id3v1TrailerLayout.CANONICAL
    )

    private fun decoded(id: String, offset: Long, vararg values: String) =
        Id3TextFrameOutcome.Decoded(
            Id3DecodedTextFrame(id, offset, values.toList())
        )

    private fun assertDecoded(
        state: MetadataFieldState,
        expectedValue: String,
        expectedVersion: Id3Version,
        expectedFrameId: String?
    ) {
        val decoded = state as MetadataFieldState.Decoded
        assertEquals(listOf(expectedValue), decoded.values)
        assertEquals(expectedVersion, decoded.source.version)
        assertEquals(expectedFrameId, decoded.source.frameId)
    }
}
