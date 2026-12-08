package com.benny882007.mptagrenamer.core.metadata

import java.nio.charset.Charset

/**
 * Locates and parses the ID3v1 trailer from a caller-owned random-access source.
 *
 * The source is not closed here. I/O failures are deliberately propagated to the
 * caller so the application boundary can classify access and provider failures.
 */
object Id3v1TagReader {
    fun read(
        source: RandomAccessByteSource,
        legacyCharset: Charset? = null
    ): Id3v1TagReadResult =
        when (val location = Id3v1TrailerLocator.locate(source)) {
            is Id3v1TrailerLocationResult.Found -> {
                val bytes = source.read(location.offset, Id3v1TagParser.TAG_SIZE)
                when (val parsed = Id3v1TagParser.parse(bytes, legacyCharset)) {
                    is Id3v1TagParseResult.Parsed -> Id3v1TagReadResult.Found(
                        tag = parsed.tag,
                        offset = location.offset,
                        layout = location.layout
                    )
                    is Id3v1TagParseResult.InvalidSize,
                    Id3v1TagParseResult.NotPresent -> Id3v1TagReadResult.InvalidTrailer
                }
            }
            Id3v1TrailerLocationResult.NotPresent -> Id3v1TagReadResult.NotPresent
            Id3v1TrailerLocationResult.MalformedApeV2 ->
                Id3v1TagReadResult.MalformedApeV2
        }
}

sealed interface Id3v1TagReadResult {
    data class Found(
        val tag: Id3v1Tag,
        val offset: Long,
        val layout: Id3v1TrailerLayout
    ) : Id3v1TagReadResult

    data object NotPresent : Id3v1TagReadResult
    data object MalformedApeV2 : Id3v1TagReadResult

    /** The located trailer changed or failed parser validation between reads. */
    data object InvalidTrailer : Id3v1TagReadResult
}
