package com.benny882007.mptagrenamer.core.storage

import android.net.Uri

data class Mp3Document(
    val uri: Uri,
    val displayName: String,
    val canRename: Boolean
)

sealed interface RenameResult {
    data class Renamed(val updatedUri: Uri, val actualDisplayName: String) : RenameResult
    data object Unsupported : RenameResult
    data object NameConflict : RenameResult
    data class Failed(val reason: String) : RenameResult
}

/**
 * SAF boundary. Implementations must retain the URI returned by renameDocument;
 * a provider may replace the document URI after a successful rename.
 */
interface DocumentRepository {
    suspend fun listMp3(treeUri: Uri): List<Mp3Document>
    suspend fun rename(documentUri: Uri, newDisplayName: String): RenameResult
}
