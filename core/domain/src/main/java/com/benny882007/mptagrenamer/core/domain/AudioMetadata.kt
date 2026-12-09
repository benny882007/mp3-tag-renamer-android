package com.benny882007.mptagrenamer.core.domain

/**
 * UI-ready metadata values. Resolution and fallback are performed by a separate
 * metadata layer; this model preserves the chosen state and every non-selected
 * candidate with its source provenance.
 */
data class AudioMetadata(
    val artist: MetadataField = MetadataField(),
    val title: MetadataField = MetadataField(),
    val album: MetadataField = MetadataField(),
    val albumArtist: MetadataField = MetadataField(),
    val track: MetadataField = MetadataField(),
    val disc: MetadataField = MetadataField(),
    val year: MetadataField = MetadataField(),
    val genre: MetadataField = MetadataField(),
    val composer: MetadataField = MetadataField()
)

/** The chosen candidate and all remaining candidates in source order. */
data class MetadataField(
    val selected: MetadataFieldState = MetadataFieldState.Absent,
    val alternatives: List<MetadataFieldState> = emptyList()
)

/**
 * Explicit field state. Absent is different from an existing but empty tag field.
 * Decoded values remain a list so ID3v2.4 multi-value frames are not flattened.
 */
sealed interface MetadataFieldState {
    data object Absent : MetadataFieldState

    data class Empty(
        val source: MetadataSource
    ) : MetadataFieldState

    data class Decoded(
        val values: List<String>,
        val source: MetadataSource
    ) : MetadataFieldState {
        init {
            require(values.isNotEmpty()) { "Decoded metadata must contain at least one value" }
        }
    }

    data class Invalid(
        val reason: String,
        val source: MetadataSource
    ) : MetadataFieldState

    data class Unsupported(
        val reason: String,
        val source: MetadataSource
    ) : MetadataFieldState

    /** ID3v1 has no encoding marker; the decoded bytes may represent another legacy code page. */
    data class AmbiguousLegacy(
        val value: String,
        val charsetName: String,
        val source: MetadataSource
    ) : MetadataFieldState
}

/** Location and decoding context for one metadata candidate. */
data class MetadataSource(
    val version: Id3Version,
    val byteOffset: Long,
    val frameId: String? = null,
    val frameIndex: Int? = null,
    val charsetName: String? = null
) {
    init {
        require(byteOffset >= 0) { "Metadata source offset must not be negative" }
        require(frameIndex == null || frameIndex >= 0) { "Frame index must not be negative" }
    }
}

enum class Id3Version {
    V1,
    V2_2,
    V2_3,
    V2_4,
    Unknown
}
