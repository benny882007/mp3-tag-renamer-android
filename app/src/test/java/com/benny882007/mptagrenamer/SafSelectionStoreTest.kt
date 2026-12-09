package com.benny882007.mptagrenamer

import android.content.Context
import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SafSelectionStoreTest {
    private lateinit var preferences: android.content.SharedPreferences

    @Before
    fun setUp() {
        preferences = RuntimeEnvironment.getApplication().getSharedPreferences(
            "saf-selection-store-test",
            Context.MODE_PRIVATE
        )
        preferences.edit().clear().commit()
    }

    @Test
    fun restoresMultipleFileUrisAndTreeUriFromPreferences() {
        val files = listOf(
            Uri.parse("content://provider/document/first.mp3"),
            Uri.parse("content://provider/document/second.mp3")
        )
        val tree = Uri.parse("content://provider/tree/music")

        val store = SafSelectionStore(preferences)
        store.saveSelectedFileUris(files)
        store.saveTreeUri(tree)

        val restored = SafSelectionStore(preferences)
        assertEquals(files, restored.loadSelectedFileUris())
        assertEquals(tree, restored.loadTreeUri())
    }

    @Test
    fun emptyFileSelectionAndNullTreeClearPreviousValues() {
        val store = SafSelectionStore(preferences)
        store.saveSelectedFileUris(listOf(Uri.parse("content://provider/document/old.mp3")))
        store.saveTreeUri(Uri.parse("content://provider/tree/old"))

        store.saveSelectedFileUris(emptyList())
        store.saveTreeUri(null)

        assertEquals(emptyList<Uri>(), store.loadSelectedFileUris())
        assertEquals(null, store.loadTreeUri())
    }
}
