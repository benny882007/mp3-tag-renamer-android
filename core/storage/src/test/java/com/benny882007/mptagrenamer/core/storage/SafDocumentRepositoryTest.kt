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
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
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
import kotlinx.coroutines.CancellationException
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
    fun safRandomAccessSourceReadsFromReadOnlyProviderDescriptorAndClosesIt() {
        val file = File.createTempFile("saf-random-access", ".mp3")
        try {
            file.writeBytes(byteArrayOf(0, 1, 2, 3, 4, 5))
            provider.addFile("seekable", "seekable.mp3", "audio/mpeg", ROOT_ID, supportsRename = true)
            provider.documentFiles["seekable"] = file
            val uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, "seekable")

            val source = SafRandomAccessByteSource.open(
                RuntimeEnvironment.getApplication().contentResolver,
                uri
            )
            val descriptor = requireNotNull(provider.lastOpenedDescriptor)
            try {
                assertEquals("r", provider.lastOpenMode)
                assertEquals(6L, source.size)
                assertArrayEquals(byteArrayOf(3, 4), source.read(3, 2))
                assertArrayEquals(byteArrayOf(0, 1), source.read(0, 2))
            } finally {
                source.close()
            }

            assertFalse("Closing the source must close its SAF descriptor", descriptor.fileDescriptor.valid())
            assertThrows(IOException::class.java) { source.read(0, 1) }
        } finally {
            file.delete()
        }
    }

    @Test
    fun forEachMp3PreservesBreadthFirstOrderAndDocumentDetails() = runBlockingTest {
        provider.addDirectory("albums", ROOT_ID)
        provider.addFile("root-song", "root.mp3", "audio/mpeg", ROOT_ID, supportsRename = true)
        provider.addFile("album-song", "album.mp3", "audio/mpeg", "albums", supportsRename = false)

        val streamed = mutableListOf<Mp3Document>()
        repository.forEachMp3(treeUri) { streamed += it }

        val listed = repository.listMp3(treeUri)
        assertEquals(listed, streamed)
        assertEquals(listOf("root.mp3", "album.mp3"), streamed.map { it.displayName })
    }

    @Test
    fun forEachMp3StopsWhenConsumerCancels() = runBlockingTest {
        provider.addFile("first", "first.mp3", "audio/mpeg", ROOT_ID, supportsRename = true)
        provider.addFile("second", "second.mp3", "audio/mpeg", ROOT_ID, supportsRename = true)
        val seen = mutableListOf<String>()

        try {
            repository.forEachMp3(treeUri) { document ->
                seen += document.displayName
                throw CancellationException("consumer stopped")
            }
            throw AssertionError("Expected callback cancellation")
        } catch (_: CancellationException) {
            assertEquals(listOf("first.mp3"), seen)
        }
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
        assertCancellationDeliveredToProvider()
    }

    @Config(sdk = [25])
    @Test
    fun cancellingListMp3CancelsInFlightLegacyContentResolverQuery() {
        assertCancellationDeliveredToProvider()
    }

    private fun assertCancellationDeliveredToProvider() {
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
    fun cyclicDirectoryReferencesDoNotCauseRepeatedTraversal() = runBlockingTest {
        provider.addDirectory("loop", ROOT_ID)
        provider.setParent(ROOT_ID, "loop")

        val documents = repository.listMp3(treeUri)

        assertTrue(documents.isEmpty())
    }

    @Test
    fun inaccessibleNestedDirectoryFailsListingInsteadOfReturningPartialResults() = runBlockingTest {
        provider.addFile("visible-song", "visible.mp3", "audio/mpeg", ROOT_ID, supportsRename = true)
        provider.addDirectory("restricted", ROOT_ID)
        provider.inaccessibleDirectoryIds += "restricted"

        try {
            repository.listMp3(treeUri)
            throw AssertionError("Expected inaccessible child directory to fail the whole listing")
        } catch (expected: SecurityException) {
            assertEquals("restricted", expected.message)
        }
    }

    @Test
    fun cancellationClosesCursorReturnedByNonCooperativeDocumentsProvider() {
        provider.blockChildQuery = true
        val scope = CoroutineScope(Dispatchers.Default)
        val job = scope.launch { repository.listMp3(treeUri) }

        try {
            assertTrue(
                "DocumentsProvider queryChildDocuments did not start",
                provider.childQueryStarted.await(5, TimeUnit.SECONDS)
            )
            job.cancel()
            assertFalse(
                "A provider without CancellationSignal support should remain blocked until released",
                provider.releaseChildQuery.count == 0L
            )
            provider.releaseChildQuery.countDown()
            assertTrue(
                "Cursor returned after cancellation was not closed",
                provider.childCursorClosed.await(5, TimeUnit.SECONDS)
            )
            kotlinx.coroutines.runBlocking { job.join() }
        } finally {
            scope.cancel()
            provider.releaseChildQuery.countDown()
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

    @Test
    fun renameDoesNotCallProviderWhenRenameCapabilityIsAbsent() = runBlockingTest {
        provider.addFile("read-only", "locked.mp3", "audio/mpeg", ROOT_ID, supportsRename = false)
        val uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, "read-only")

        val result = repository.rename(uri, "renamed.mp3")

        assertEquals(RenameResult.Unsupported, result)
        assertEquals(0, provider.renameCalls)
    }

    @Test
    fun invalidRenameNamesAreRejectedBeforeProviderAccess() = runBlockingTest {
        provider.addFile("valid", "valid.mp3", "audio/mpeg", ROOT_ID, supportsRename = true)
        val uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, "valid")

        listOf("", " ", ".", "..", "a/b", "a\\b", "bad\\u0000name").forEach { invalidName ->
            val result = repository.rename(uri, invalidName)
            assertTrue("Expected invalid name to fail: '$invalidName' -> $result", result is RenameResult.Failed)
        }

        assertEquals(0, provider.queryDocumentCalls)
        assertEquals(0, provider.renameCalls)
    }

    @Test
    fun renameMapsProviderAccessDenialToAccessDenied() = runBlockingTest {
        provider.addFile("denied", "before.mp3", "audio/mpeg", ROOT_ID, supportsRename = true)
        provider.renameFailure = SecurityException("permission denied")
        val uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, "denied")

        assertEquals(RenameResult.Failed("Access denied"), repository.rename(uri, "after.mp3"))
    }

    @Test
    fun renameMapsUnsupportedProviderOperationToUnsupported() = runBlockingTest {
        provider.addFile("unsupported", "before.mp3", "audio/mpeg", ROOT_ID, supportsRename = true)
        provider.renameFailure = UnsupportedOperationException("rename is unsupported")
        val uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, "unsupported")

        assertEquals(RenameResult.Unsupported, repository.rename(uri, "after.mp3"))
    }

    @Test
    fun failedProviderRenameIsNotReportedAsUnsupported() = runBlockingTest {
        provider.addFile("failed-id", "before.mp3", "audio/mpeg", ROOT_ID, supportsRename = true)
        provider.renameFailure = IOException("provider operation failed")
        val uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, "failed-id")

        val result = repository.rename(uri, "after.mp3")

        assertTrue("A failed rename must not be reported as unsupported: $result", result is RenameResult.Failed)
    }

    private fun runBlockingTest(block: suspend () -> Unit) {
        kotlinx.coroutines.runBlocking { block() }
    }

    private companion object {
        const val AUTHORITY = "com.benny882007.mptagrenamer.test.documents"
        const val ROOT_ID = "root"
        const val CANCELLATION_AUTHORITY = "com.benny882007.mptagrenamer.test.cancellation"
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

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
        cancellationSignal: CancellationSignal?
    ): Cursor = query(uri, projection, Bundle.EMPTY, cancellationSignal)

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
    var renameFailure: Exception? = null
    var renameCalls: Int = 0
    var queryDocumentCalls: Int = 0
    val inaccessibleDirectoryIds = mutableSetOf<String>()
    var blockChildQuery: Boolean = false
    val childQueryStarted = CountDownLatch(1)
    val releaseChildQuery = CountDownLatch(1)
    val childCursorClosed = CountDownLatch(1)
    val documentFiles = mutableMapOf<String, File>()
    var lastOpenMode: String? = null
    var lastOpenedDescriptor: ParcelFileDescriptor? = null

    override fun onCreate(): Boolean = true

    override fun queryRoots(projection: Array<out String>?): Cursor =
        MatrixCursor(projection ?: emptyArray())

    override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor {
        queryDocumentCalls++
        val entry = entries[documentId] ?: throw FileNotFoundException(documentId)
        return cursor(projection, entry)
    }

    override fun queryChildDocuments(
        parentDocumentId: String,
        projection: Array<out String>?,
        sortOrder: String?
    ): Cursor {
        if (parentDocumentId !in entries) throw FileNotFoundException(parentDocumentId)
        if (parentDocumentId in inaccessibleDirectoryIds) {
            throw SecurityException(parentDocumentId)
        }
        if (blockChildQuery) {
            childQueryStarted.countDown()
            releaseChildQuery.await(5, TimeUnit.SECONDS)
            return TrackingMatrixCursor(projection ?: CHILD_COLUMNS, childCursorClosed).apply {
                entries.values.filter { it.parentId == parentDocumentId }.forEach { entry ->
                    addRow(rowFor(projection ?: CHILD_COLUMNS, entry))
                }
            }
        }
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
    ): ParcelFileDescriptor {
        lastOpenMode = mode
        val file = documentFiles[documentId] ?: throw FileNotFoundException(documentId)
        val descriptorMode = if (mode == "r") {
            ParcelFileDescriptor.MODE_READ_ONLY
        } else {
            ParcelFileDescriptor.MODE_READ_WRITE
        }
        return ParcelFileDescriptor.open(file, descriptorMode).also {
            lastOpenedDescriptor = it
        }
    }

    override fun renameDocument(documentId: String, displayName: String): String {
        renameCalls++
        renameFailure?.let { throw it }
        val entry = entries.remove(documentId) ?: throw FileNotFoundException(documentId)
        val newId = "$documentId-renamed"
        entry.name = if (normalizeRenamedNames) "$displayName (provider)" else displayName
        entries[newId] = entry.copy(id = newId, name = entry.name)
        return newId
    }

    fun setParent(id: String, parentId: String) {
        val entry = entries[id] ?: error("Unknown document: $id")
        entries[id] = entry.copy(parentId = parentId)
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
