package com.benny882007.mptagrenamer.core.storage

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.DocumentsProvider
import java.io.FileNotFoundException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SafDocumentRepositoryTest {
    private lateinit var provider: InMemoryDocumentsProvider
    private lateinit var repository: SafDocumentRepository
    private lateinit var treeUri: Uri

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication()
        provider = InMemoryDocumentsProvider()
        provider.attachInfo(
            context,
            ProviderInfo().apply {
                authority = AUTHORITY
                exported = true
                grantUriPermissions = true
                readPermission = "android.permission.MANAGE_DOCUMENTS"
                writePermission = "android.permission.MANAGE_DOCUMENTS"
            }
        )
        val resolver = context.contentResolver
        ShadowContentResolver.registerProviderInternal(AUTHORITY, provider)
        repository = SafDocumentRepository(resolver)
        treeUri = DocumentsContract.buildTreeDocumentUri(AUTHORITY, ROOT_ID)
    }

    @Test
    fun listMp3RecursivelyFiltersFilesAndReportsRenameCapability() = runBlockingTest {
        provider.addDirectory("albums", ROOT_ID)
        provider.addFile("song-a", "A.MP3", "audio/mpeg", "albums", supportsRename = true)
        provider.addFile("cover", "cover.jpg", "image/jpeg", "albums", supportsRename = true)
        provider.addFile("song-b", "B.mp3", null, ROOT_ID, supportsRename = false)
        provider.addFile("wrong-mime", "not-audio.mp3", "audio/flac", ROOT_ID, supportsRename = true)

        val rootChildrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, ROOT_ID)
        assertFalse(
            "Regular tree child URI must not request DocumentsProvider manage mode: $rootChildrenUri",
            rootChildrenUri.getBooleanQueryParameter("manage", false)
        )

        val documents = repository.listMp3(treeUri)

        assertEquals(listOf("B.mp3", "A.MP3"), documents.map { it.displayName })
        assertFalse(documents.first { it.displayName == "B.mp3" }.canRename)
        assertTrue(documents.first { it.displayName == "A.MP3" }.canRename)
        assertEquals(
            DocumentsContract.buildDocumentUriUsingTree(treeUri, "song-a"),
            documents.first { it.displayName == "A.MP3" }.uri
        )
    }

    @Config(sdk = [25])
    @Test
    fun legacyQueryOverloadWorksBeforeAndroidO() = runBlockingTest {
        provider.addDirectory("albums", ROOT_ID)
        provider.addFile("legacy-song", "legacy.mp3", "audio/mpeg", "albums", supportsRename = true)

        val documents = repository.listMp3(treeUri)

        assertEquals(listOf("legacy.mp3"), documents.map { it.displayName })
        val result = repository.rename(documents.single().uri, "renamed.mp3")
        assertTrue("Expected a successful legacy-API rename, got: $result", result is RenameResult.Renamed)
        result as RenameResult.Renamed
        assertEquals(
            DocumentsContract.buildDocumentUriUsingTree(treeUri, "legacy-song-renamed"),
            result.updatedUri
        )
    }

    @Test
    fun cancellingListMp3CancelsInFlightContentResolverQuery() {
        val context = RuntimeEnvironment.getApplication()
        val cancellationProvider = CancellationAwareContentProvider()
        cancellationProvider.attachInfo(
            context,
            ProviderInfo().apply {
                authority = CANCELLATION_AUTHORITY
                exported = true
                grantUriPermissions = true
            }
        )
        ShadowContentResolver.registerProviderInternal(CANCELLATION_AUTHORITY, cancellationProvider)
        val cancellationTreeUri = DocumentsContract.buildTreeDocumentUri(CANCELLATION_AUTHORITY, ROOT_ID)
        val cancellationRepository = SafDocumentRepository(context.contentResolver)
        val scope = CoroutineScope(Dispatchers.Default)
        val job = scope.launch { cancellationRepository.listMp3(cancellationTreeUri) }

        try {
            assertTrue("ContentProvider query did not start", cancellationProvider.queryStarted.await(5, TimeUnit.SECONDS))
            job.cancel()
            assertTrue(
                "CancellationSignal was not delivered to ContentProvider",
                cancellationProvider.cancellationObserved.await(5, TimeUnit.SECONDS)
            )
            kotlinx.coroutines.runBlocking { job.join() }
        } finally {
            scope.cancel()
            cancellationProvider.releaseQuery.countDown()
        }
    }

    @Test
    fun cancellationClosesCursorReturnedByNonCooperativeProvider() {
        val context = RuntimeEnvironment.getApplication()
        val nonCooperativeProvider = NonCooperativeContentProvider()
        nonCooperativeProvider.attachInfo(
            context,
            ProviderInfo().apply {
                authority = NON_COOPERATIVE_AUTHORITY
                exported = true
                grantUriPermissions = true
            }
        )
        ShadowContentResolver.registerProviderInternal(NON_COOPERATIVE_AUTHORITY, nonCooperativeProvider)
        val cancellationTreeUri = DocumentsContract.buildTreeDocumentUri(NON_COOPERATIVE_AUTHORITY, ROOT_ID)
        val cancellationRepository = SafDocumentRepository(context.contentResolver)
        val scope = CoroutineScope(Dispatchers.Default)
        val job = scope.launch { cancellationRepository.listMp3(cancellationTreeUri) }

        try {
            assertTrue("ContentProvider query did not start", nonCooperativeProvider.queryStarted.await(5, TimeUnit.SECONDS))
            job.cancel()
            nonCooperativeProvider.releaseQuery.countDown()
            assertTrue(
                "Cursor returned after cancellation was not closed",
                nonCooperativeProvider.cursorClosed.await(5, TimeUnit.SECONDS)
            )
            kotlinx.coroutines.runBlocking { job.join() }
        } finally {
            scope.cancel()
            nonCooperativeProvider.releaseQuery.countDown()
        }
    }

    @Test
    fun renameReturnsProviderUpdatedUriAndActualDisplayName() = runBlockingTest {
        provider.addFile("old-id", "before.mp3", "audio/mpeg", ROOT_ID, supportsRename = true)
        provider.normalizeRenamedNames = true
        val oldUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, "old-id")

        val result = repository.rename(oldUri, "after.mp3")

        assertTrue("Expected a successful rename, got: $result", result is RenameResult.Renamed)
        result as RenameResult.Renamed
        assertEquals(
            "Provider-returned document URI",
            DocumentsContract.buildDocumentUriUsingTree(treeUri, "old-id-renamed"),
            result.updatedUri
        )
        assertEquals(
            "Provider-normalized display name",
            "after.mp3 (provider)",
            result.actualDisplayName
        )
    }

    private fun runBlockingTest(block: suspend () -> Unit) {
        kotlinx.coroutines.runBlocking { block() }
    }

    private companion object {
        const val AUTHORITY = "com.benny882007.mptagrenamer.test.documents"
        const val ROOT_ID = "root"
        const val CANCELLATION_AUTHORITY = "com.benny882007.mptagrenamer.test.cancellation"
        const val NON_COOPERATIVE_AUTHORITY = "com.benny882007.mptagrenamer.test.noncooperative"
    }
}

private class CancellationAwareContentProvider : ContentProvider() {
    val queryStarted = CountDownLatch(1)
    val cancellationObserved = CountDownLatch(1)
    val releaseQuery = CountDownLatch(1)

    override fun onCreate(): Boolean = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        queryArgs: Bundle?,
        cancellationSignal: CancellationSignal?
    ): Cursor {
        cancellationSignal?.setOnCancelListener {
            cancellationObserved.countDown()
            releaseQuery.countDown()
        }
        queryStarted.countDown()
        releaseQuery.await(5, TimeUnit.SECONDS)
        cancellationSignal?.throwIfCanceled()
        return MatrixCursor(projection ?: emptyArray())
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor = MatrixCursor(projection ?: emptyArray())

    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?
    ): Int = 0
}

private class NonCooperativeContentProvider : ContentProvider() {
    val queryStarted = CountDownLatch(1)
    val releaseQuery = CountDownLatch(1)
    val cursorClosed = CountDownLatch(1)

    override fun onCreate(): Boolean = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        queryArgs: Bundle?,
        cancellationSignal: CancellationSignal?
    ): Cursor {
        queryStarted.countDown()
        releaseQuery.await(5, TimeUnit.SECONDS)
        return TrackingMatrixCursor(projection ?: emptyArray(), cursorClosed)
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor = TrackingMatrixCursor(projection ?: emptyArray(), cursorClosed)

    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?
    ): Int = 0
}

private class TrackingMatrixCursor(
    columns: Array<out String>,
    private val cursorClosed: CountDownLatch
) : MatrixCursor(columns) {
    override fun close() {
        super.close()
        cursorClosed.countDown()
    }
}

private class InMemoryDocumentsProvider : DocumentsProvider() {
    private data class Entry(
        val id: String,
        var name: String,
        val mimeType: String,
        val parentId: String?,
        val flags: Long
    )

    private val entries = linkedMapOf(
        "root" to Entry(
            id = "root",
            name = "Root",
            mimeType = Document.MIME_TYPE_DIR,
            parentId = null,
            flags = Document.FLAG_DIR_SUPPORTS_CREATE.toLong()
        )
    )

    var normalizeRenamedNames: Boolean = false

    override fun onCreate(): Boolean = true

    override fun queryRoots(projection: Array<out String>?): Cursor =
        MatrixCursor(projection ?: emptyArray())

    override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor {
        val entry = entries[documentId] ?: throw FileNotFoundException(documentId)
        return cursor(projection, entry)
    }

    override fun queryChildDocuments(
        parentDocumentId: String,
        projection: Array<out String>?,
        sortOrder: String?
    ): Cursor {
        if (parentDocumentId !in entries) throw FileNotFoundException(parentDocumentId)
        return MatrixCursor(projection ?: CHILD_COLUMNS).apply {
            entries.values.filter { it.parentId == parentDocumentId }.forEach { entry ->
                addRow(rowFor(projection ?: CHILD_COLUMNS, entry))
            }
        }
    }

    override fun queryChildDocuments(
        parentDocumentId: String,
        projection: Array<out String>?,
        queryArgs: Bundle?
    ): Cursor = queryChildDocuments(
        parentDocumentId,
        projection,
        queryArgs?.getString(android.content.ContentResolver.QUERY_ARG_SQL_SORT_ORDER)
    )

    override fun isChildDocument(parentDocumentId: String, documentId: String): Boolean {
        var currentParent = entries[documentId]?.parentId
        while (currentParent != null) {
            if (currentParent == parentDocumentId) return true
            currentParent = entries[currentParent]?.parentId
        }
        return false
    }

    override fun openDocument(
        documentId: String,
        mode: String,
        signal: CancellationSignal?
    ): ParcelFileDescriptor = throw FileNotFoundException(documentId)

    override fun renameDocument(documentId: String, displayName: String): String {
        val entry = entries.remove(documentId) ?: throw FileNotFoundException(documentId)
        val newId = "$documentId-renamed"
        entry.name = if (normalizeRenamedNames) "$displayName (provider)" else displayName
        entries[newId] = entry.copy(id = newId, name = entry.name)
        return newId
    }

    fun addDirectory(id: String, parentId: String) {
        entries[id] = Entry(
            id = id,
            name = id,
            mimeType = Document.MIME_TYPE_DIR,
            parentId = parentId,
            flags = Document.FLAG_DIR_SUPPORTS_CREATE.toLong()
        )
    }

    fun addFile(
        id: String,
        name: String,
        mimeType: String?,
        parentId: String,
        supportsRename: Boolean
    ) {
        entries[id] = Entry(
            id = id,
            name = name,
            mimeType = mimeType ?: "application/octet-stream",
            parentId = parentId,
            flags = if (supportsRename) Document.FLAG_SUPPORTS_RENAME.toLong() else 0L
        )
    }

    private fun cursor(projection: Array<out String>?, entry: Entry): Cursor {
        val columns = projection ?: CHILD_COLUMNS
        return MatrixCursor(columns).apply {
            addRow(rowFor(columns, entry))
        }
    }

    private fun rowFor(columns: Array<out String>, entry: Entry): Array<Any?> =
        columns.map { column ->
            when (column) {
                Document.COLUMN_DOCUMENT_ID -> entry.id
                Document.COLUMN_DISPLAY_NAME -> entry.name
                Document.COLUMN_MIME_TYPE -> entry.mimeType
                Document.COLUMN_FLAGS -> entry.flags
                else -> null
            }
        }.toTypedArray()

    private companion object {
        val CHILD_COLUMNS = arrayOf(
            Document.COLUMN_DOCUMENT_ID,
            Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE,
            Document.COLUMN_FLAGS
        )
    }
}
