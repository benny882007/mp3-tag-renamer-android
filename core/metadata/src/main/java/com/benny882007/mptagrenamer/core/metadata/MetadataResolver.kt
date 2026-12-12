package com.benny882007.mptagrenamer.core.metadata

import com.benny882007.mptagrenamer.core.domain.AudioMetadata
import com.benny882007.mptagrenamer.core.domain.Id3Version
import com.benny882007.mptagrenamer.core.domain.MetadataField
import com.benny882007.mptagrenamer.core.domain.MetadataFieldState
import com.benny882007.mptagrenamer.core.domain.MetadataSource

/**
 * Resolves independent ID3v1/ID3v2 outcomes into field-level values.
 *
 * Default policy:
 * - ID3v2 candidates precede ID3v1 candidates.
 * - For ID3v2.4 year, TDRC precedes TYER; duplicates retain frame order.
 * - First usable candidate wins. Decoded, Empty and AmbiguousLegacy are usable.
 * - An explicit Empty value stops fallback, so an old ID3v1 value is not resurrected.
 * - Invalid/Unsupported candidates remain in alternatives; a lower-priority usable
 *   value may be selected. If no usable candidate exists, the first diagnostic wins.
 *
 * This resolver does not mutate or discard the raw read result. Unknown frames and
 * tag-level diagnostics remain available in [MetadataReadResult.Success].
 */
object MetadataResolver {

    fun resolve(
        result: MetadataReadResult.Success,
        id3v1CharsetWasExplicit: Boolean = false
    ): AudioMetadata {
        val v2Candidates = collectId3v2(result.id3v2)
        val v1Candidates = collectId3v1(result.id3v1, id3v1CharsetWasExplicit)

        fun field(name: FieldName): MetadataField =
            resolveField(v2Candidates[name].orEmpty() + listOfNotNull(v1Candidates[name]))

        return AudioMetadata(
            artist = field(FieldName.Artist),
            title = field(FieldName.Title),
            album = field(FieldName.Album),
            albumArtist = field(FieldName.AlbumArtist),
            track = field(FieldName.Track),
            disc = field(FieldName.Disc),
            year = field(FieldName.Year),
            genre = field(FieldName.Genre),
            composer = field(FieldName.Composer)
        )
    }

    private fun collectId3v2(
        outcome: Id3v2ScanOutcome
    ): Map<FieldName, List<MetadataFieldState>> {
        if (outcome !is Id3v2ScanOutcome.Found) return emptyMap()

        val version = outcome.layout.majorVersion.toId3Version()
        val candidates = outcome.textFrames.mapNotNull { frame ->
            val frameId: String
            val offset: Long
            val state: MetadataFieldState
            val headerOffset = when (frame) {
                is Id3TextFrameOutcome.Decoded -> frame.frame.headerOffset
                is Id3TextFrameOutcome.DecodedUserText -> return@mapNotNull null
                is Id3TextFrameOutcome.Invalid -> frame.headerOffset
                is Id3TextFrameOutcome.Unsupported -> frame.headerOffset
            }
            val frameIndex = outcome.layout.frames
                .indexOfFirst { it.headerOffset == headerOffset }
                .takeIf { it >= 0 }

            when (frame) {
                is Id3TextFrameOutcome.Decoded -> {
                    frameId = frame.frame.id
                    offset = frame.frame.headerOffset
                    val source = MetadataSource(
                        version = version,
                        byteOffset = offset,
                        frameId = frameId,
                        frameIndex = frameIndex,
                        charsetName = frame.frame.charsetName
                    )
                    val values = if (frameId == "TCO" || frameId == "TCON") {
                        Id3GenreTextNormalizer.normalize(frame.frame.values, outcome.layout.majorVersion)
                    } else {
                        frame.frame.values
                    }
                    state = if (values.isEmpty() || values.all(String::isEmpty)) {
                        MetadataFieldState.Empty(source)
                    } else {
                        MetadataFieldState.Decoded(values, source)
                    }
                }
                is Id3TextFrameOutcome.DecodedUserText -> return@mapNotNull null
                is Id3TextFrameOutcome.Invalid -> {
                    frameId = frame.id
                    offset = frame.headerOffset
                    state = MetadataFieldState.Invalid(
                        reason = frame.reason,
                        source = MetadataSource(
                            version = version,
                            byteOffset = offset,
                            frameId = frameId,
                            frameIndex = frameIndex,
                            charsetName = frame.charsetName
                        )
                    )
                }
                is Id3TextFrameOutcome.Unsupported -> {
                    frameId = frame.id
                    offset = frame.headerOffset
                    state = MetadataFieldState.Unsupported(
                        reason = frame.reason,
                        source = MetadataSource(version, offset, frameId, frameIndex)
                    )
                }
            }

            val field = mapFrameId(frameId) ?: return@mapNotNull null
            Candidate(field, state, framePriority(field, frameId, outcome.layout.majorVersion))
        }

        return candidates
            .groupBy { it.field }
            .mapValues { (field, values) ->
                if (field == FieldName.Year) values.sortedBy { it.priority }.map { it.state }
                else values.map { it.state }
            }
    }

    private fun collectId3v1(
        outcome: Id3v1TagReadResult,
        charsetWasExplicit: Boolean
    ): Map<FieldName, MetadataFieldState> {
        if (outcome !is Id3v1TagReadResult.Found) return emptyMap()

        val tag = outcome.tag
        val source = MetadataSource(
            version = Id3Version.V1,
            byteOffset = outcome.offset,
            charsetName = tag.charsetName
        )
        return buildMap {
            put(FieldName.Title, legacyText(tag.title, source, charsetWasExplicit))
            put(FieldName.Artist, legacyText(tag.artist, source, charsetWasExplicit))
            put(FieldName.Album, legacyText(tag.album, source, charsetWasExplicit))
            put(FieldName.Year, legacyText(tag.year, source, charsetWasExplicit))

            tag.track?.let {
                put(FieldName.Track, MetadataFieldState.Decoded(listOf(it.toString()), source))
            }
            if (tag.genreIndex != 255) {
                val genre = Id3v1GenreCatalog.displayName(tag.genreIndex) ?: tag.genreIndex.toString()
                put(FieldName.Genre, MetadataFieldState.Decoded(listOf(genre), source))
            }
        }
    }

    private fun legacyText(
        decoded: Id3v1TextDecodeResult,
        source: MetadataSource,
        charsetWasExplicit: Boolean
    ): MetadataFieldState = when (decoded) {
        is Id3v1TextDecodeResult.InvalidSequence ->
            MetadataFieldState.Invalid(decoded.reason, source.copy(charsetName = decoded.charsetName))
        is Id3v1TextDecodeResult.Decoded -> {
            val actualSource = source.copy(charsetName = decoded.charsetName)
            when {
                decoded.value.isEmpty() -> MetadataFieldState.Empty(actualSource)
                !charsetWasExplicit && decoded.value.any { it.code > 0x7f } ->
                    MetadataFieldState.AmbiguousLegacy(
                        value = decoded.value,
                        charsetName = decoded.charsetName,
                        source = actualSource
                    )
                else -> MetadataFieldState.Decoded(listOf(decoded.value), actualSource)
            }
        }
    }

    private fun resolveField(candidates: List<MetadataFieldState>): MetadataField {
        if (candidates.isEmpty()) return MetadataField()

        val selectedIndex = candidates.indexOfFirst { candidate ->
            candidate is MetadataFieldState.Decoded ||
                candidate is MetadataFieldState.Empty ||
                candidate is MetadataFieldState.AmbiguousLegacy
        }.takeIf { it >= 0 } ?: 0

        return MetadataField(
            selected = candidates[selectedIndex],
            alternatives = candidates.filterIndexed { index, _ -> index != selectedIndex }
        )
    }

    private fun mapFrameId(id: String): FieldName? = when (id) {
        "TT2", "TIT2" -> FieldName.Title
        "TP1", "TPE1" -> FieldName.Artist
        "TAL", "TALB" -> FieldName.Album
        "TP2", "TPE2" -> FieldName.AlbumArtist
        "TRK", "TRCK" -> FieldName.Track
        "TPA", "TPOS" -> FieldName.Disc
        "TYE", "TYER", "TDRC" -> FieldName.Year
        "TCO", "TCON" -> FieldName.Genre
        "TCM", "TCOM" -> FieldName.Composer
        else -> null
    }

    private fun framePriority(field: FieldName, frameId: String, majorVersion: Int): Int {
        if (field != FieldName.Year) return 0
        return when {
            majorVersion == 4 && frameId == "TDRC" -> 0
            frameId == "TYER" -> 1
            frameId == "TYE" -> 1
            else -> 2
        }
    }

    private fun Int.toId3Version(): Id3Version = when (this) {
        2 -> Id3Version.V2_2
        3 -> Id3Version.V2_3
        4 -> Id3Version.V2_4
        else -> Id3Version.Unknown
    }

    private data class Candidate(
        val field: FieldName,
        val state: MetadataFieldState,
        val priority: Int
    )

    private enum class FieldName {
        Artist,
        Title,
        Album,
        AlbumArtist,
        Track,
        Disc,
        Year,
        Genre,
        Composer
    }
}
