package com.benny882007.mptagrenamer.core.storage

import java.util.Locale

/**
 * Conservative SAF document type check.
 *
 * The .mp3 suffix is required. A provider may omit MIME metadata or report a
 * generic binary type, but an explicit incompatible MIME type is not accepted.
 */
internal object Mp3DocumentFilter {
    private const val MIME_AUDIO_MPEG = "audio/mpeg"
    private const val MIME_AUDIO_MP3 = "audio/mp3"
    private const val MIME_BINARY = "application/octet-stream"

    fun accepts(displayName: String?, mimeType: String?): Boolean {
        if (displayName.isNullOrBlank()) return false
        if (!displayName.lowercase(Locale.ROOT).endsWith(".mp3")) return false

        val normalizedMime = mimeType?.trim()?.lowercase(Locale.ROOT)
        return normalizedMime.isNullOrEmpty() ||
            normalizedMime == MIME_AUDIO_MPEG ||
            normalizedMime == MIME_AUDIO_MP3 ||
            normalizedMime == MIME_BINARY
    }
}
