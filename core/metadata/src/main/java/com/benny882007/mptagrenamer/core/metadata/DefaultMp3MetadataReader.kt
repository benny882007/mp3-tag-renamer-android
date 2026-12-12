package com.benny882007.mptagrenamer.core.metadata

import java.io.EOFException
import java.io.IOException
import java.nio.charset.Charset

/**
 * Composes the independent ID3v1 reader, ID3v2 structural scanner and supported
 * ID3v2 text-frame reader.
 *
 * Text-frame outcomes retain source order and per-frame diagnostics. This class does
 * not resolve field precedence and does not validate MPEG audio frames. A successful
 * result means both metadata probes completed; it does not by itself prove that the
 * input is a playable MP3 file.
 *
 * The caller retains ownership of [source].
 */
class DefaultMp3MetadataReader : Mp3MetadataReader {

    override suspend fun read(
        source: RandomAccessByteSource,
        id3v1LegacyCharset: Charset?
    ): MetadataReadResult {
        return try {
            val id3v1 = Id3v1TagReader.read(source, id3v1LegacyCharset)
            val id3v2Scan = Id3RawTagScanner.scan(source)
            val apeV2MinimumOffset = (id3v2Scan as? Id3ScanResult.Valid)
                ?.layout
                ?.tagEndOffset
                ?: 0L
            val apeV2 = ApeV2TagScanner.scan(source, minimumOffset = apeV2MinimumOffset)
            val id3v2 = when (id3v2Scan) {
                is Id3ScanResult.Valid -> Id3v2ScanOutcome.Found(
                    layout = id3v2Scan.layout,
                    textFrames = Id3TextFrameReader.read(source, id3v2Scan.layout)
                )
                is Id3ScanResult.NotPresent -> Id3v2ScanOutcome.NotPresent
                is Id3ScanResult.Unsupported -> Id3v2ScanOutcome.Unsupported(id3v2Scan.reason)
                is Id3ScanResult.Rejected -> Id3v2ScanOutcome.Rejected(id3v2Scan.reason)
            }
            MetadataReadResult.Success(
                id3v1 = id3v1,
                id3v2 = id3v2,
                apeV2 = apeV2
            )
        } catch (_: SecurityException) {
            MetadataReadResult.Failure(MetadataReadFailure.AccessDenied)
        } catch (_: EOFException) {
            MetadataReadResult.Failure(MetadataReadFailure.UnexpectedEndOfSource)
        } catch (_: UnsupportedRandomAccessException) {
            MetadataReadResult.Failure(MetadataReadFailure.UnsupportedRandomAccess)
        } catch (_: UnsupportedOperationException) {
            MetadataReadResult.Failure(MetadataReadFailure.UnsupportedRandomAccess)
        } catch (_: IOException) {
            MetadataReadResult.Failure(MetadataReadFailure.IoError)
        }
    }
}
