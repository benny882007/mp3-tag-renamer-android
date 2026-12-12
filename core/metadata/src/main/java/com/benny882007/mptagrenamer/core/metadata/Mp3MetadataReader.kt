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
 * A successful read operation reports ID3v1, ID3v2 and APEv2 independently.
 *
 * This result intentionally does not merge fields into AudioMetadata: precedence,
 * per-field fallback and duplicate-frame resolution belong to a separate resolver.
 */
sealed interface MetadataReadResult {
    data class Success(
        val id3v1: Id3v1TagReadResult,
        val id3v2: Id3v2ScanOutcome,
        val apeV2: ApeV2ScanOutcome = ApeV2ScanOutcome.NotPresent
    ) : MetadataReadResult

    /** The input was positively identified as an unsupported file type. */
    data object UnsupportedFile : MetadataReadResult

    /** An operation-level failure prevented reliable access to the source. */
    data class Failure(val reason: MetadataReadFailure) : MetadataReadResult
}

/**
 * ID3v2 scan outcome. A Found result retains the structural layout and ordered,
 * per-frame text decoding outcomes. Non-text frames remain represented by raw ranges
 * in [layout]; no field precedence or metadata merging is performed here.
 */
sealed interface Id3v2ScanOutcome {
    data class Found(
        val layout: Id3RawTagLayout,
        val textFrames: List<Id3TextFrameOutcome>
    ) : Id3v2ScanOutcome
    data object NotPresent : Id3v2ScanOutcome
    data class Unsupported(val reason: String) : Id3v2ScanOutcome
    data class Rejected(val reason: String) : Id3v2ScanOutcome
}

enum class MetadataReadFailure {
    AccessDenied,
    UnexpectedEndOfSource,
    UnsupportedRandomAccess,
    InvalidMetadata,
    IoError
}


/** Independent structural outcome for a trailing APEv2 tag. */
sealed interface ApeV2ScanOutcome {
    data class Found(val layout: ApeV2TagLayout) : ApeV2ScanOutcome
    data object NotPresent : ApeV2ScanOutcome
    data class Unsupported(val reason: String) : ApeV2ScanOutcome
    data class Malformed(val reason: String) : ApeV2ScanOutcome
}

data class ApeV2TagLayout(
    val tagStartOffset: Long,
    val tagEndOffset: Long,
    /** APE size field: item bytes plus 32-byte footer; header is excluded. */
    val tagSize: Long,
    val itemCount: Int,
    val hasHeader: Boolean
)
