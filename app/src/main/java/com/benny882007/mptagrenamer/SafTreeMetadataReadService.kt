package com.benny882007.mptagrenamer

import android.net.Uri
import com.benny882007.mptagrenamer.core.storage.Mp3Document
import com.benny882007.mptagrenamer.core.metadata.MetadataReadFailure
import com.benny882007.mptagrenamer.core.metadata.MetadataReadResult
import java.nio.charset.Charset
import kotlinx.coroutines.CancellationException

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
            var charsetName: String? = null
            val result = try {
                charsetName = charsetNameFor(document.uri)
                val charset = charsetName?.let(charsetResolver)
                readDocument(document.uri, charset)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                SafMetadataReadResult(
                    MetadataReadResult.Failure(classifySafMetadataReadFailure(error)),
                    null
                )
            }
            onResult(SafTreeFileMetadataResult(document, charsetName, result))
            processed++
        }
        return processed
    }
}
