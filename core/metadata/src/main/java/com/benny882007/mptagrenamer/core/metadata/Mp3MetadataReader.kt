package com.benny882007.mptagrenamer.core.metadata

import java.nio.charset.Charset

/**
 * Read-only metadata boundary. File access is supplied by storage through a bounded,
 * random-access byte source; this module does not depend on Android Uri or ContentResolver.
 * The optional charset is a legacy ID3v1 override. ID3v2 encoding is per text frame.
 */
interface Mp3MetadataReader {
    suspend fun read(
        source: RandomAccessByteSource,
        id3v1LegacyCharset: Charset? = null
    ): MetadataReadResult
}

/**
 * A successful read operation reports both tag locations independently.
 *
 * This result intentionally does not merge fields into AudioMetadata: precedence,
 * per-field fallback and duplicate-frame resolution belong to a separate resolver.
 */
sealed interface MetadataReadResult {
    data class Success(
        val id3v1: Id3v1TagReadResult,
        val id3v2: Id3v2ScanOutcome
    ) : MetadataReadResult

    /** The input was positively identified as an unsupported file type. */
    data object UnsupportedFile : MetadataReadResult

    /** An operation-level failure prevented reliable access to the source. */
    data class Failure(val reason: MetadataReadFailure) : MetadataReadResult
}

/**
 * Structural ID3v2 scan outcome. A Found layout describes frame ranges, not decoded
 * metadata values; frame parsing/decoding is a later layer.
 */
sealed interface Id3v2ScanOutcome {
    data class Found(val layout: Id3RawTagLayout) : Id3v2ScanOutcome
    data object NotPresent : Id3v2ScanOutcome
    data class Unsupported(val reason: String) : Id3v2ScanOutcome
    data class Rejected(val reason: String) : Id3v2ScanOutcome
}

enum class MetadataReadFailure {
    AccessDenied,
    UnsupportedRandomAccess,
    InvalidMetadata,
    IoError
}
