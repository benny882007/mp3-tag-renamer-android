package com.benny882007.mptagrenamer.core.storage

import android.content.ContentResolver
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import java.io.FileNotFoundException
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/**
 * SAF tree implementation. Provider queries run on Dispatchers.IO; cancellation is
 * checked between directory queries and rows. No descriptor is retained by this class.
 *
 * API 26 introduced the Bundle-based DocumentsProvider query contract. Use it on
 * Android O and newer; older Android versions still require the legacy query overload.
 * Provider-specific rename failures are not guessed to be name conflicts: providers
 * do not expose one portable conflict exception through DocumentsContract.
 */
class SafDocumentRepository(
    private val contentResolver: ContentResolver
) : DocumentRepository {

    override suspend fun listMp3(treeUri: Uri): List<Mp3Document> {
        val result = ArrayList<Mp3Document>()
        forEachMp3(treeUri) { document -> result += document }
        return result
    }

    /**
     * Streams accepted MP3 documents in breadth-first traversal order.
     *
     * The callback runs on Dispatchers.IO after each directory cursor has been closed.
     * A later provider error can occur after earlier callbacks have run; callers must
     * treat an exception as an incomplete traversal and must not present partial results
     * as a complete listing.
     */
    suspend fun forEachMp3(
        treeUri: Uri,
        onMp3: suspend (Mp3Document) -> Unit
    ) = withContext(Dispatchers.IO) {
        require(DocumentsContract.isTreeUri(treeUri)) { "A SAF tree URI is required" }

        val rootDocumentId = DocumentsContract.getTreeDocumentId(treeUri)
        val pending = ArrayDeque<String>()
        val visited = HashSet<String>()
        pending.addLast(rootDocumentId)

        while (pending.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            val parentId = pending.removeFirst()
            if (!visited.add(parentId)) continue

            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId)
            val cursor = query(childrenUri, CHILD_PROJECTION)
                ?: throw FileNotFoundException("The document provider returned no child cursor")

            val directoryDocuments = cursor.use {
                val idColumn = it.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameColumn = it.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeColumn = it.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val flagsColumn = it.getColumnIndex(DocumentsContract.Document.COLUMN_FLAGS)
                val discovered = ArrayList<Mp3Document>()

                while (it.moveToNext()) {
                    currentCoroutineContext().ensureActive()
                    val documentId = it.getString(idColumn)
                        ?: throw IOException("The document provider returned an empty document ID")
                    val displayName = it.getString(nameColumn)
                    val mimeType = it.getString(mimeColumn)

                    if (mimeType == DocumentsContract.Document.MIME_TYPE_DIR) {
                        pending.addLast(documentId)
                    } else if (Mp3DocumentFilter.accepts(displayName, mimeType)) {
                        val flags = if (flagsColumn >= 0 && !it.isNull(flagsColumn)) {
                            it.getLong(flagsColumn)
                        } else {
                            0L
                        }
                        discovered += Mp3Document(
                            uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, documentId),
                            displayName = displayName!!,
                            canRename = (flags and DocumentsContract.Document.FLAG_SUPPORTS_RENAME.toLong()) != 0L
                        )
                    }
                }
                discovered
            }

            directoryDocuments.forEach { document ->
                currentCoroutineContext().ensureActive()
                onMp3(document)
            }
        }
    }

    override suspend fun rename(documentUri: Uri, newDisplayName: String): RenameResult =
        withContext(Dispatchers.IO) {
            if (!isValidDisplayName(newDisplayName)) {
                return@withContext RenameResult.Failed("Invalid document name")
            }

            try {
                val current = queryDocument(documentUri)
                    ?: return@withContext RenameResult.Failed("Document is no longer available")
                if ((current.flags and DocumentsContract.Document.FLAG_SUPPORTS_RENAME.toLong()) == 0L) {
                    return@withContext RenameResult.Unsupported
                }

                val updatedUri = DocumentsContract.renameDocument(
                    contentResolver,
                    documentUri,
                    newDisplayName
                ) ?: return@withContext RenameResult.Failed("Document provider could not complete rename")

                // A provider may normalize the requested name. Refresh best-effort;
                // never report failure after renameDocument has already succeeded.
                val actualName = try {
                    queryDocument(updatedUri)?.displayName ?: newDisplayName
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    newDisplayName
                }
                RenameResult.Renamed(updatedUri, actualName)
            } catch (error: SecurityException) {
                RenameResult.Failed("Access denied")
            } catch (error: UnsupportedOperationException) {
                RenameResult.Unsupported
            } catch (error: IOException) {
                RenameResult.Failed("Document provider I/O error")
            }
        }

    private suspend fun query(uri: Uri, projection: Array<String>): android.database.Cursor? {
        currentCoroutineContext().ensureActive()
        return suspendCancellableCoroutine { continuation ->
            val signal = android.os.CancellationSignal()
            continuation.invokeOnCancellation { signal.cancel() }

            try {
                val cursor = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    contentResolver.query(uri, projection, android.os.Bundle.EMPTY, signal)
                } else {
                    contentResolver.query(uri, projection, null, null, null, signal)
                }
                continuation.resume(cursor) { _, resource, _ -> resource?.close() }
            } catch (error: Throwable) {
                continuation.resumeWith(Result.failure(error))
            }
        }
    }

    private suspend fun queryDocument(uri: Uri): DocumentInfo? {
        val cursor = query(uri, DOCUMENT_PROJECTION) ?: return null
        cursor.use {
            if (!it.moveToFirst()) return null
            val nameColumn = it.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val flagsColumn = it.getColumnIndex(DocumentsContract.Document.COLUMN_FLAGS)
            return DocumentInfo(
                displayName = it.getString(nameColumn) ?: "",
                flags = if (flagsColumn >= 0 && !it.isNull(flagsColumn)) it.getLong(flagsColumn) else 0L
            )
        }
    }

    private fun isValidDisplayName(name: String): Boolean =
        name.isNotBlank() &&
            name != "." &&
            name != ".." &&
            name.none { it == '/' || it == '\\' || it == '\u0000' }

    private data class DocumentInfo(
        val displayName: String,
        val flags: Long
    )

    private companion object {
        val CHILD_PROJECTION = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_FLAGS
        )
        val DOCUMENT_PROJECTION = arrayOf(
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_FLAGS
        )
    }
}
