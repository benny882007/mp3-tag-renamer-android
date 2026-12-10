package com.benny882007.mptagrenamer

import android.net.Uri
import com.benny882007.mptagrenamer.core.storage.Mp3Document
import java.nio.charset.Charset

data class SafTreeFileMetadataResult(
    val document: Mp3Document,
    val charsetNameUsed: String?,
    val result: SafMetadataReadResult
)

/**
 * Reads every MP3 emitted by the SAF tree traversal, one document at a time.
 *
 * The repository owns traversal/cursor lifetimes. This service owns no file
 * descriptors and forwards each completed result immediately to the consumer.
 */
class SafTreeMetadataReadService(
    private val forEachMp3: suspend (
        Uri,
        suspend (Mp3Document) -> Unit
    ) -> Unit,
    private val readDocument: suspend (Uri, Charset?) -> SafMetadataReadResult
) {
    suspend fun read(
        treeUri: Uri,
        charsetNameFor: (Uri) -> String?,
        charsetResolver: (String) -> Charset?,
        onResult: suspend (SafTreeFileMetadataResult) -> Unit
    ): Int {
        var processed = 0
        forEachMp3(treeUri) { document ->
            val charsetName = charsetNameFor(document.uri)
            val charset = charsetName?.let(charsetResolver)
            val result = readDocument(document.uri, charset)
            onResult(SafTreeFileMetadataResult(document, charsetName, result))
            processed++
        }
        return processed
    }
}
