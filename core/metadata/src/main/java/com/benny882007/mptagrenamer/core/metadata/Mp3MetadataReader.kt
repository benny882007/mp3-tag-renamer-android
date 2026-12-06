package com.benny882007.mptagrenamer.core.metadata

import android.net.Uri
import com.benny882007.mptagrenamer.core.domain.AudioMetadata
import com.benny882007.mptagrenamer.core.domain.Id3Version
import java.nio.charset.Charset

/**
 * Read-only metadata boundary. The optional charset is a legacy ID3v1 override;
 * ID3v2 text encoding must always be resolved from each frame's encoding marker.
 */
interface Mp3MetadataReader {
    suspend fun read(
        uri: Uri,
        id3v1LegacyCharset: Charset? = null
    ): MetadataReadResult
}

sealed interface MetadataReadResult {
    data class Success(
        val metadata: AudioMetadata,
        val id3Version: Id3Version
    ) : MetadataReadResult

    data object UnsupportedFile : MetadataReadResult
    data class Failure(val reason: MetadataReadFailure) : MetadataReadResult
}

enum class MetadataReadFailure {
    AccessDenied,
    UnsupportedRandomAccess,
    InvalidMetadata,
    IoError
}
