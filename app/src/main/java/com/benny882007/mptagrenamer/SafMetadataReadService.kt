package com.benny882007.mptagrenamer

import android.content.ContentResolver
import android.net.Uri
import com.benny882007.mptagrenamer.core.domain.AudioMetadata
import com.benny882007.mptagrenamer.core.metadata.DefaultMp3MetadataReader
import com.benny882007.mptagrenamer.core.metadata.MetadataReadFailure
import com.benny882007.mptagrenamer.core.metadata.MetadataReadResult
import com.benny882007.mptagrenamer.core.metadata.MetadataResolver
import com.benny882007.mptagrenamer.core.metadata.Mp3MetadataReader
import com.benny882007.mptagrenamer.core.metadata.RandomAccessByteSource
import com.benny882007.mptagrenamer.core.metadata.UnsupportedRandomAccessException
import com.benny882007.mptagrenamer.core.storage.SafRandomAccessByteSource
import java.io.EOFException
import java.io.IOException
import java.nio.charset.Charset

/**
 * Owns the SAF byte source for exactly one read operation.
 * The source is always closed before this method returns, including on failure/cancellation.
 */
class SafMetadataReadService(
    private val openSource: (Uri) -> RandomAccessByteSource,
    private val reader: Mp3MetadataReader = DefaultMp3MetadataReader()
) {
    constructor(contentResolver: ContentResolver) : this(
        openSource = { uri -> SafRandomAccessByteSource.open(contentResolver, uri) }
    )

    suspend fun read(
        uri: Uri,
        id3v1LegacyCharset: Charset? = null
    ): SafMetadataReadResult {
        val rawResult = try {
            openSource(uri).use { source ->
                reader.read(source, id3v1LegacyCharset)
            }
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

        val metadata = (rawResult as? MetadataReadResult.Success)?.let {
            MetadataResolver.resolve(it, id3v1CharsetWasExplicit = id3v1LegacyCharset != null)
        }
        return SafMetadataReadResult(rawResult, metadata)
    }
}

data class SafMetadataReadResult(
    val raw: MetadataReadResult,
    val metadata: AudioMetadata?
)
