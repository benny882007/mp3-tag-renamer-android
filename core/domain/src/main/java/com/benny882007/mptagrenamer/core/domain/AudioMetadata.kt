package com.benny882007.mptagrenamer.core.domain

/**
 * Text values are Unicode strings. No language assumption or transliteration is applied.
 * Decoding problems are represented explicitly instead of silently turning into empty values.
 */
data class AudioMetadata(
    val artist: MetadataText? = null,
    val title: MetadataText? = null,
    val album: MetadataText? = null,
    val albumArtist: MetadataText? = null,
    val track: MetadataText? = null,
    val disc: MetadataText? = null,
    val year: MetadataText? = null,
    val genre: MetadataText? = null,
    val composer: MetadataText? = null
)

data class MetadataText(
    val value: String,
    val decodingStatus: DecodingStatus = DecodingStatus.Decoded
)

enum class DecodingStatus {
    Decoded,
    InvalidSequence,
    UnsupportedEncoding,
    AmbiguousLegacyEncoding
}

enum class Id3Version {
    V1,
    V2_2,
    V2_3,
    V2_4,
    Unknown
}
