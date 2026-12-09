package com.benny882007.mptagrenamer

import android.content.Context
import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LegacyCharsetSettingsStoreTest {
    private lateinit var preferences: android.content.SharedPreferences
    private lateinit var store: LegacyCharsetSettingsStore

    @Before
    fun setUp() {
        preferences = RuntimeEnvironment.getApplication().getSharedPreferences(
            "legacy-charset-settings-test",
            Context.MODE_PRIVATE
        )
        preferences.edit().clear().commit()
        store = LegacyCharsetSettingsStore(preferences)
    }

    @Test
    fun profileDefaultIsPersistedAndCanBeCleared() {
        assertNull(store.loadProfileDefaultCharsetName())

        store.saveProfileDefaultCharsetName("windows-1251")
        assertEquals("windows-1251", LegacyCharsetSettingsStore(preferences).loadProfileDefaultCharsetName())

        store.saveProfileDefaultCharsetName(null)
        assertNull(store.loadProfileDefaultCharsetName())
    }

    @Test
    fun perFileOverrideTakesPrecedenceAndClearingItFallsBackToProfile() {
        val first = Uri.parse("content://provider/document/first.mp3")
        val second = Uri.parse("content://provider/document/second.mp3")
        store.saveProfileDefaultCharsetName("windows-1251")
        store.saveFileOverride(first, "windows-1252")

        assertEquals("windows-1252", store.charsetNameFor(first))
        assertEquals("windows-1251", store.charsetNameFor(second))

        store.saveFileOverride(first, null)
        assertEquals("windows-1251", store.charsetNameFor(first))
    }

    @Test(expected = IllegalArgumentException::class)
    fun unknownCharsetCannotBeSaved() {
        store.saveProfileDefaultCharsetName("not-a-real-charset")
    }
}
