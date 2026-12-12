package com.benny882007.mptagrenamer

import android.net.Uri
import android.content.Context
import com.benny882007.mptagrenamer.core.storage.Mp3Document
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SafDocumentIndexStoreTest {

    private val context: Context = RuntimeEnvironment.getApplication()
    private val store = SafDocumentIndexStore(context)

    @After
    fun closeStore() {
        store.close()
        context.deleteDatabase("saf_document_index.db")
    }

    @Test
    fun publishesOnlyCompleteIndexAndKeepsPreviousIndexOnAbandonedScan() {
        val tree = Uri.parse("content://provider/tree/music")
        val firstSession = store.begin(tree)
        store.append(firstSession, 0, document("one.mp3"))
        store.append(firstSession, 1, document("two.mp3", canRename = false))
        assertNull(store.active(tree))

        val firstIndex = store.complete(firstSession)!!
        assertEquals(2, firstIndex.documentCount)
        assertEquals(firstSession, store.active(tree)?.sessionId)

        val abandoned = store.begin(tree)
        store.append(abandoned, 0, document("partial.mp3"))
        assertEquals(firstSession, store.active(tree)?.sessionId)

        store.discardIncompleteSessions()
        assertEquals(firstSession, store.active(tree)?.sessionId)
        assertNull(store.complete(abandoned))
    }

    @Test
    fun pagesPreserveTraversalOrderAndDocumentCapabilities() {
        val tree = Uri.parse("content://provider/tree/music")
        val session = store.begin(tree)
        store.append(session, 0, document("one.mp3"))
        store.append(session, 1, document("two.mp3", canRename = false))
        store.append(session, 2, document("three.mp3"))
        store.complete(session)

        val firstPage = store.page(session, offset = 0, limit = 2)
        val secondPage = store.page(session, offset = 2, limit = 2)

        assertEquals(listOf("one.mp3", "two.mp3"), firstPage.map { it.displayName })
        assertEquals(listOf(true, false), firstPage.map { it.canRename })
        assertEquals(listOf("three.mp3"), secondPage.map { it.displayName })
        assertTrue(store.page(session, offset = 3, limit = 2).isEmpty())
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNonPositivePageSize() {
        store.page("missing", offset = 0, limit = 0)
    }

    private fun document(name: String, canRename: Boolean = true) = Mp3Document(
        uri = Uri.parse("content://provider/document/$name"),
        displayName = name,
        canRename = canRename
    )
}
